package com.aethergui.app.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.telephony.TelephonyManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Priority 3: per-network best-route memory, privacy-safe.
 *
 * "On the home wifi MASQUE|DE carried traffic; on this SIM the VLESS
 * config did." That memory is what lets the planner
 * ([BestConnectionPlanner]) put the right target first when the
 * person returns to a network - but a network identity is sensitive:
 * an SSID/BSSID history is a location history. So:
 *
 *  - the Android adapter NEVER reads the SSID or BSSID and needs NO
 *    location permission (no ACCESS_FINE_LOCATION, no nearby-wifi
 *    permission). Identity is built only from facts the platform
 *    hands any app: transport type, the network's DNS resolvers,
 *    DHCP server, search domain, masked subnet prefixes, cellular
 *    operator code and the wifi band;
 *  - raw identity parts are never stored. They are canonicalised and
 *    hashed with SHA-256 under a per-install random salt kept in
 *    private storage, so the persisted file holds only opaque
 *    64-hex keys - and the same network hashes differently on
 *    another install, defeating dictionary lookups of common
 *    home-router fingerprints (192.168.1.0/24 + ISP DNS);
 *  - a weak identity (transport plus fewer than two distinguishing
 *    parts) is refused outright: too many different networks would
 *    collide into one memory. Even a strong identity can collide
 *    (two branches of one ISP with identical router setups), which
 *    is why a remembered target is only a preference inside the
 *    proven-evidence chain with failover behind it, never a claim;
 *  - only gate-verified traffic writes a success (ConnectionManager
 *    records from markConnected, after the real-traffic gate), and
 *    only real failures write a failure - never a user disconnect;
 *  - zero-trace mode keeps everything in memory and writes nothing,
 *    mirroring [Availability]; [clearMemory] / [clearPersisted] are
 *    the hooks for the privacy sweep.
 *
 * Records are capped and pruned (LRU, 90 days) so the file stays a
 * small preference cache, not a network diary.
 */
object NetworkIdentityHasher {

    /**
     * The identity facts, already free of SSID/BSSID by construction:
     * there is deliberately no field that could carry them.
     */
    data class Parts(
        /** "wifi" / "cellular" / "ethernet" / "" when unknown. */
        val transport: String = "",
        val dnsServers: List<String> = emptyList(),
        val dhcpServer: String = "",
        /** Masked prefixes like "192.168.1.0/24"; host bits never kept. */
        val subnets: List<String> = emptyList(),
        val searchDomain: String = "",
        /** MCC+MNC of the serving cellular operator, "" otherwise. */
        val cellularOperator: String = "",
        /** "2.4" / "5" / "6" GHz band, "" when unknown. */
        val wifiBand: String = "",
        val metered: Boolean? = null,
        val roaming: Boolean? = null,
    )

    /**
     * Distinguishing parts beyond the transport. Below two, different
     * networks collide too easily to remember anything against them.
     */
    fun strength(parts: Parts): Int {
        var score = 0
        if (parts.dnsServers.any { it.isNotBlank() }) score++
        if (parts.dhcpServer.isNotBlank()) score++
        if (parts.subnets.any { it.isNotBlank() }) score++
        if (parts.searchDomain.isNotBlank()) score++
        if (parts.cellularOperator.isNotBlank()) score++
        return score
    }

    fun isUsable(parts: Parts): Boolean =
        parts.transport.isNotBlank() && parts.transport != "vpn" && strength(parts) >= 2

    /** Canonical form: order/case/whitespace can never split a network. */
    fun canonical(parts: Parts): String {
        fun norm(value: String) = value.trim().lowercase(Locale.US)
        fun normList(values: List<String>) =
            values.map(::norm).filter { it.isNotEmpty() }.distinct().sorted()
                .joinToString(",")
        return listOf(
            "t=" + norm(parts.transport),
            "dns=" + normList(parts.dnsServers),
            "dhcp=" + norm(parts.dhcpServer),
            "sub=" + normList(parts.subnets),
            "dom=" + norm(parts.searchDomain),
            "op=" + norm(parts.cellularOperator),
            "band=" + norm(parts.wifiBand),
            "metered=" + (parts.metered?.toString() ?: ""),
            "roaming=" + (parts.roaming?.toString() ?: ""),
        ).joinToString(";")
    }

    /**
     * Salted SHA-256 of the canonical identity, or null when the
     * identity is too weak or the salt is missing/short. The salt is
     * per-install random hex; without it the hash of a common router
     * fingerprint would be guessable offline.
     */
    fun hash(saltHex: String, parts: Parts): String? {
        if (!isUsable(parts)) return null
        val salt = saltHex.trim().lowercase(Locale.US)
        if (salt.length < 32 || salt.any { it !in '0'..'9' && it !in 'a'..'f' }) return null
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$salt|${canonical(parts)}".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Masks a host address to its subnet prefix: "192.168.1.37" /24 ->
     * "192.168.1.0/24". The device's own host address is never part of
     * the identity. Returns "" for unparseable input.
     */
    fun maskedSubnet(address: String, prefixLength: Int): String {
        val host = address.trim().substringBefore('%')
        return if (host.contains(':')) {
            maskedSubnetV6(host, prefixLength)
        } else {
            maskedSubnetV4(host, prefixLength)
        }
    }

    private fun maskedSubnetV4(host: String, prefixLength: Int): String {
        if (prefixLength !in 0..32) return ""
        val octets = host.split('.').map { it.toIntOrNull() ?: return "" }
        if (octets.size != 4 || octets.any { it !in 0..255 }) return ""
        var value = 0L
        octets.forEach { value = (value shl 8) or it.toLong() }
        val mask = if (prefixLength == 0) 0L else (0xFFFF_FFFFL shl (32 - prefixLength)) and 0xFFFF_FFFFL
        val masked = value and mask
        val parts = (3 downTo 0).map { ((masked shr (it * 8)) and 0xFF).toString() }
        return parts.joinToString(".") + "/" + prefixLength
    }

    private fun maskedSubnetV6(host: String, prefixLength: Int): String {
        if (prefixLength !in 0..128) return ""
        val groups = expandV6(host) ?: return ""
        val masked = groups.mapIndexed { index, group ->
            val bitsBefore = index * 16
            when {
                prefixLength >= bitsBefore + 16 -> group
                prefixLength <= bitsBefore -> 0
                else -> {
                    val keep = prefixLength - bitsBefore
                    group and ((0xFFFF shl (16 - keep)) and 0xFFFF)
                }
            }
        }
        return masked.joinToString(":") { it.toString(16) } + "/" + prefixLength
    }

    private fun expandV6(host: String): List<Int>? {
        val halves = host.lowercase(Locale.US).split("::")
        if (halves.size > 2) return null
        fun parse(side: String): List<Int>? {
            if (side.isEmpty()) return emptyList()
            val out = mutableListOf<Int>()
            for (piece in side.split(':')) {
                if (piece.contains('.')) {
                    // Embedded IPv4 tail, e.g. ::ffff:192.0.2.1
                    val octets = piece.split('.').map { it.toIntOrNull() ?: return null }
                    if (octets.size != 4 || octets.any { it !in 0..255 }) return null
                    out += (octets[0] shl 8) or octets[1]
                    out += (octets[2] shl 8) or octets[3]
                } else {
                    val value = piece.toIntOrNull(16) ?: return null
                    if (value !in 0..0xFFFF) return null
                    out += value
                }
            }
            return out
        }
        val left = parse(halves[0]) ?: return null
        if (halves.size == 1) return left.takeIf { it.size == 8 }
        val right = parse(halves[1]) ?: return null
        val missing = 8 - left.size - right.size
        if (missing < 1) return null
        return left + List(missing) { 0 } + right
    }
}

/** Pure record bookkeeping: merge, latency EWMA, pruning. */
object NetworkRouteMemoryLogic {

    const val MAX_NETWORKS = 32
    const val RECORD_TTL_MS = 90L * 24 * 60 * 60 * 1000
    const val EWMA_ALPHA = 0.3


    private fun routesWith(
        existing: NetworkRouteMemory.Record?,
        stats: NetworkRouteMemory.RouteStats,
    ): Map<String, NetworkRouteMemory.RouteStats> {
        val merged = LinkedHashMap(existing?.routes.orEmpty())
        // Seed from the legacy single-target record on first upgrade.
        if (merged.isEmpty() && existing != null && existing.targetKey.isNotBlank()) {
            merged[existing.targetKey] = NetworkRouteMemory.RouteStats(
                targetKey = existing.targetKey, profileId = existing.profileId,
                method = existing.method, exit = existing.exit,
                successes = existing.successes, failures = existing.failures,
                consecutiveFailures = existing.consecutiveFailures,
                lastSuccessAtMs = existing.lastSuccessAtMs,
                lastFailureAtMs = existing.lastFailureAtMs,
                ewmaLatencyMs = existing.ewmaLatencyMs,
                updatedAtMs = existing.updatedAtMs,
            )
        }
        merged[stats.targetKey] = stats
        return merged.values.sortedByDescending { it.updatedAtMs }
            .take(24).associateBy { it.targetKey }
    }

    private fun statsFor(
        existing: NetworkRouteMemory.Record?,
        targetKey: String, profileId: String, method: String, exit: String,
    ): NetworkRouteMemory.RouteStats =
        existing?.routes?.get(targetKey) ?: NetworkRouteMemory.RouteStats(
            targetKey = targetKey, profileId = profileId, method = method, exit = exit,
        )

    fun recordSuccess(
        records: Map<String, NetworkRouteMemory.Record>,
        networkHash: String,
        targetKey: String,
        profileId: String,
        method: Method,
        exit: String,
        latencyMs: Long?,
        nowMs: Long,
    ): Map<String, NetworkRouteMemory.Record> {
        val existing = records[networkHash]
        val sameTarget = existing != null && existing.targetKey == targetKey &&
            existing.profileId == profileId
        val base = if (sameTarget) {
            existing
        } else {
            // A different target proved itself on this network: it
            // becomes the remembered best with its own clean counters.
            NetworkRouteMemory.Record(
                networkHash = networkHash,
                targetKey = targetKey,
                profileId = profileId,
                method = method.name,
                exit = exit,
            )
        }
        val updated = base.copy(
            method = method.name,
            exit = exit,
            successes = base.successes + 1,
            consecutiveFailures = 0,
            lastSuccessAtMs = nowMs,
            ewmaLatencyMs = ewma(base.ewmaLatencyMs, latencyMs),
            updatedAtMs = nowMs,
            routes = routesWith(existing, statsFor(existing, targetKey, profileId, method.name, exit).let { st ->
                st.copy(
                    profileId = profileId, method = method.name, exit = exit,
                    successes = st.successes + 1, consecutiveFailures = 0,
                    lastSuccessAtMs = nowMs,
                    ewmaLatencyMs = ewma(st.ewmaLatencyMs, latencyMs),
                    updatedAtMs = nowMs,
                )
            }),
        )
        return prune(records + (networkHash to updated), nowMs)
    }

    fun recordFailure(
        records: Map<String, NetworkRouteMemory.Record>,
        networkHash: String,
        targetKey: String,
        nowMs: Long,
    ): Map<String, NetworkRouteMemory.Record> {
        val existing = records[networkHash] ?: return records
        val known = existing.routes[targetKey]
            ?: existing.takeIf { it.targetKey == targetKey }?.let {
                statsFor(existing, targetKey, it.profileId, it.method, it.exit)
            } ?: return records
        val stats = known.copy(
            failures = known.failures + 1,
            consecutiveFailures = known.consecutiveFailures + 1,
            lastFailureAtMs = nowMs, updatedAtMs = nowMs,
        )
        val legacy = existing.targetKey == targetKey
        val updated = existing.copy(
            failures = if (legacy) existing.failures + 1 else existing.failures,
            consecutiveFailures = if (legacy) existing.consecutiveFailures + 1 else existing.consecutiveFailures,
            lastFailureAtMs = if (legacy) nowMs else existing.lastFailureAtMs,
            updatedAtMs = nowMs,
            routes = routesWith(existing, stats),
        )
        return prune(records + (networkHash to updated), nowMs)
    }

    /** Health-monitor sample: RTT/jitter/throughput/battery EWMA per route. */
    fun recordSample(
        records: Map<String, NetworkRouteMemory.Record>,
        networkHash: String,
        targetKey: String,
        latencyMs: Long,
        jitterMs: Long?,
        throughputBps: Long?,
        batteryPctPerHour: Double?,
        nowMs: Long,
    ): Map<String, NetworkRouteMemory.Record> {
        if (latencyMs <= 0) return records
        val existing = records[networkHash] ?: return records
        val known = existing.routes[targetKey]
            ?: existing.takeIf { it.targetKey == targetKey }?.let {
                statsFor(existing, targetKey, it.profileId, it.method, it.exit)
            } ?: return records
        val stats = known.copy(
            ewmaLatencyMs = ewma(known.ewmaLatencyMs, latencyMs),
            ewmaJitterMs = PerformanceEngine.ewmaLong(known.ewmaJitterMs, jitterMs),
            ewmaThroughputBps = PerformanceEngine.ewmaLong(
                known.ewmaThroughputBps, throughputBps?.takeIf { it > 0 }),
            ewmaBatteryPctPerHour = PerformanceEngine.ewmaDouble(
                known.ewmaBatteryPctPerHour, batteryPctPerHour),
            updatedAtMs = nowMs,
        )
        val legacy = existing.targetKey == targetKey
        val updated = existing.copy(
            ewmaLatencyMs = if (legacy) ewma(existing.ewmaLatencyMs, latencyMs) else existing.ewmaLatencyMs,
            updatedAtMs = nowMs,
            routes = routesWith(existing, stats),
        )
        return records + (networkHash to updated)
    }

    fun recordLatency(
        records: Map<String, NetworkRouteMemory.Record>,
        networkHash: String,
        targetKey: String,
        latencyMs: Long,
        nowMs: Long,
    ): Map<String, NetworkRouteMemory.Record> =
        recordSample(records, networkHash, targetKey, latencyMs, null, null, null, nowMs)

    fun ewma(previousMs: Long, sampleMs: Long?): Long = when {
        sampleMs == null || sampleMs <= 0 -> previousMs
        previousMs <= 0 -> sampleMs
        else -> ((1 - EWMA_ALPHA) * previousMs + EWMA_ALPHA * sampleMs).roundToLong()
            .coerceAtLeast(1)
    }

    /** Drops expired records and caps the cache to the freshest networks. */
    fun prune(
        records: Map<String, NetworkRouteMemory.Record>,
        nowMs: Long,
    ): Map<String, NetworkRouteMemory.Record> = records.values
        .filter { nowMs - it.updatedAtMs <= RECORD_TTL_MS }
        .sortedByDescending { it.updatedAtMs }
        .take(MAX_NETWORKS)
        .associateBy { it.networkHash }
}

/**
 * Android adapter + persistence for [NetworkRouteMemoryLogic].
 * Identity is read from the underlay network only (never the VPN
 * transport, never SSID/BSSID, no location permission).
 */
object NetworkRouteMemory {

    @Serializable
    data class Record(
        /** Salted hash key; the raw identity is never stored. */
        val networkHash: String,
        val targetKey: String,
        val profileId: String,
        val method: String,
        val exit: String = "",
        val successes: Int = 0,
        val failures: Int = 0,
        val consecutiveFailures: Int = 0,
        val lastSuccessAtMs: Long = 0,
        val lastFailureAtMs: Long = 0,
        val ewmaLatencyMs: Long = -1,
        val updatedAtMs: Long = 0,
        /** Every route measured on this network, keyed by targetKey.
         *  The legacy fields above mirror the current best for older
         *  readers; ranking reads this map. */
        val routes: Map<String, RouteStats> = emptyMap(),
    )

    @Serializable
    data class RouteStats(
        val targetKey: String,
        val profileId: String,
        val method: String,
        val exit: String = "",
        val successes: Int = 0,
        val failures: Int = 0,
        val consecutiveFailures: Int = 0,
        val lastSuccessAtMs: Long = 0,
        val lastFailureAtMs: Long = 0,
        val ewmaLatencyMs: Long = -1,
        val ewmaJitterMs: Long = -1,
        val ewmaThroughputBps: Long = -1,
        val ewmaBatteryPctPerHour: Double = -1.0,
        val updatedAtMs: Long = 0,
    ) {
        fun sample() = PerformanceEngine.RouteSample(
            successes, failures, consecutiveFailures, ewmaLatencyMs,
            ewmaJitterMs, ewmaThroughputBps, ewmaBatteryPctPerHour,
            lastSuccessAtMs, updatedAtMs,
        )
    }

    private val json = Json { ignoreUnknownKeys = true }
    private const val FILE = "network_route_memory.json"
    private const val SALT_FILE = "network_route_memory.salt"

    /** Latency EWMA hits the disk at most this often. */
    private const val LATENCY_PERSIST_MIN_MS = 5 * 60_000L

    private val _records = MutableStateFlow<Map<String, Record>>(emptyMap())
    val records: StateFlow<Map<String, Record>> = _records.asStateFlow()

    private var filesDir: File? = null
    private var saltHex: String = ""
    private var lastLatencyPersistAtMs: Long = 0

    @Synchronized
    fun init(context: Context) {
        if (filesDir != null) return
        filesDir = context.filesDir
        saltHex = loadOrCreateSalt()
        val dir = filesDir ?: return
        val stored = AtomicFile.readDecoded(File(dir, FILE)) {
            json.decodeFromString<List<Record>>(it)
        } ?: emptyList()
        _records.value = NetworkRouteMemoryLogic.prune(
            stored.associateBy { it.networkHash },
            System.currentTimeMillis(),
        )
    }

    private fun loadOrCreateSalt(): String {
        val dir = filesDir ?: return ""
        val file = File(dir, SALT_FILE)
        runCatching {
            if (file.exists()) {
                val existing = file.readText().trim()
                if (existing.length >= 32) return existing
            }
        }
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        val salt = bytes.joinToString("") { "%02x".format(it) }
        // Zero-trace: the salt lives for this process only and the
        // records below are never persisted either.
        if (!PrivacySweep.zeroTrace()) {
            runCatching { AtomicFile.write(file, salt) }
        }
        return salt
    }

    private fun persist() {
        if (PrivacySweep.zeroTrace()) return
        val dir = filesDir ?: return
        runCatching {
            AtomicFile.write(
                File(dir, FILE),
                json.encodeToString(_records.value.values.toList()),
            )
        }
    }

    /** Privacy-sweep hook: drop the in-memory cache. */
    @Synchronized
    fun clearMemory() {
        _records.value = emptyMap()
    }

    /** Privacy-sweep hook: erase records AND salt from disk. */
    @Synchronized
    fun clearPersisted() {
        _records.value = emptyMap()
        val dir = filesDir ?: return
        runCatching { File(dir, FILE).delete() }
        runCatching { AtomicFile.backupOf(File(dir, FILE)).delete() }
        runCatching { File(dir, SALT_FILE).delete() }
        runCatching { AtomicFile.backupOf(File(dir, SALT_FILE)).delete() }
        saltHex = loadOrCreateSalt()
    }

    fun recordFor(networkHash: String?): Record? =
        networkHash?.let { _records.value[it] }

    @Synchronized
    fun recordSuccess(
        networkHash: String?,
        targetKey: String,
        profileId: String,
        method: Method,
        exit: String,
        latencyMs: Long? = null,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val hash = networkHash ?: return
        _records.value = NetworkRouteMemoryLogic.recordSuccess(
            _records.value, hash, targetKey, profileId, method, exit, latencyMs, nowMs,
        )
        persist()
    }

    @Synchronized
    fun recordFailure(
        networkHash: String?,
        targetKey: String,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val hash = networkHash ?: return
        val before = _records.value
        _records.value = NetworkRouteMemoryLogic.recordFailure(
            before, hash, targetKey, nowMs,
        )
        if (_records.value != before) persist()
    }

    @Synchronized
    fun recordLatency(
        networkHash: String?,
        targetKey: String,
        latencyMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ) = recordSample(networkHash, targetKey, latencyMs, null, null, null, nowMs)

    @Synchronized
    fun recordSample(
        networkHash: String?,
        targetKey: String,
        latencyMs: Long,
        jitterMs: Long?,
        throughputBps: Long?,
        batteryPctPerHour: Double?,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val hash = networkHash ?: return
        val before = _records.value
        _records.value = NetworkRouteMemoryLogic.recordSample(
            before, hash, targetKey, latencyMs, jitterMs,
            throughputBps, batteryPctPerHour, nowMs,
        )
        // The health monitor ticks every ~30 s; the EWMA updates in
        // memory each tick but only reaches disk every few minutes.
        if (_records.value != before &&
            nowMs - lastLatencyPersistAtMs >= LATENCY_PERSIST_MIN_MS
        ) {
            lastLatencyPersistAtMs = nowMs
            persist()
        }
    }

    /** Salted hash of the current underlay network, null when unusable. */
    fun currentNetworkHash(context: Context): String? {
        val parts = currentIdentityParts(context) ?: return null
        if (saltHex.isBlank()) {
            // init() normally ran at app start; never hash unsalted.
            init(context)
        }
        return NetworkIdentityHasher.hash(saltHex, parts)
    }

    /**
     * Identity facts of the underlay network. The VPN transport is
     * skipped (our own tunnel must not become the "network"), SSID and
     * BSSID are never read, and nothing here needs a location or
     * phone-state permission - every call is runCatching-guarded and
     * simply yields fewer parts when the platform withholds it.
     */
    fun currentIdentityParts(context: Context): NetworkIdentityHasher.Parts? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE)
            as? ConnectivityManager ?: return null
        val candidates = runCatching { cm.allNetworks.toList() }.getOrDefault(emptyList())
        val underlay = candidates
            .mapNotNull { network ->
                val caps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull()
                    ?: return@mapNotNull null
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    return@mapNotNull null
                }
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                    return@mapNotNull null
                }
                val validated =
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                Triple(network, caps, validated)
            }
            .sortedByDescending { it.third }
            .firstOrNull() ?: return null
        val (network, caps, _) = underlay
        val transport = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
            else -> ""
        }
        if (transport.isBlank()) return null
        val link: LinkProperties? =
            runCatching { cm.getLinkProperties(network) }.getOrNull()
        val subnets = link?.linkAddresses.orEmpty().mapNotNull { address ->
            NetworkIdentityHasher.maskedSubnet(
                address.address?.hostAddress ?: return@mapNotNull null,
                address.prefixLength,
            ).takeIf { it.isNotBlank() }
        }
        val dhcp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { link?.dhcpServerAddress?.hostAddress }.getOrNull() ?: ""
        } else {
            ""
        }
        return NetworkIdentityHasher.Parts(
            transport = transport,
            dnsServers = link?.dnsServers.orEmpty()
                .mapNotNull { it.hostAddress },
            dhcpServer = dhcp,
            subnets = subnets,
            searchDomain = runCatching { link?.domains }.getOrNull() ?: "",
            cellularOperator = if (transport == "cellular") {
                cellularOperator(context)
            } else {
                ""
            },
            wifiBand = if (transport == "wifi") wifiBand(context, caps) else "",
            metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
            roaming = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING),
        )
    }

    private fun cellularOperator(context: Context): String = runCatching {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE)
            as? TelephonyManager ?: return ""
        // MCC+MNC only; no phone-state permission is requested and a
        // withheld value simply weakens the identity.
        tm.networkOperator.orEmpty()
    }.getOrDefault("")

    private fun wifiBand(context: Context, caps: NetworkCapabilities): String {
        // Frequency only - SSID/BSSID are never touched, so no
        // location permission is involved in reading the band.
        val frequency = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val info = caps.transportInfo as? android.net.wifi.WifiInfo
                info?.frequency ?: -1
            } else {
                @Suppress("DEPRECATION")
                val wifi = context.applicationContext
                    .getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                wifi?.connectionInfo?.frequency ?: -1
            }
        }.getOrDefault(-1)
        return when (frequency) {
            in 2400..2500 -> "2.4"
            in 4900..5900 -> "5"
            in 5900..7125 -> "6"
            else -> ""
        }
    }
}
