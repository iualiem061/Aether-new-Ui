package com.aethergui.app.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.security.KeyFactory
import java.security.KeyStore
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.Locale
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Separate emergency-connection path. It is deliberately not part of the
 * normal connect button, Fast config, presets, or failover: nothing here
 * runs until the person opens the emergency sheet and starts it.
 *
 * What it can honestly do:
 *  - fetch a small bootstrap manifest from several mirrors and verify its
 *    ECDSA signature against a public key pinned in the app, so a mirror
 *    can withhold the manifest but cannot rewrite the source list;
 *  - keep an offline, Keystore-encrypted vault prepared while the network
 *    is healthy (diverse saved configs plus resolved-IP fallbacks);
 *  - classify the outage (DNS / UDP / TCP / no validated network) and
 *    order diverse candidates accordingly;
 *  - race candidates in waves through the real cores and connect only a
 *    winner that carried two real HTTPS traces to a foreign exit.
 *
 * What it cannot do: create international egress when none exists. In a
 * complete national-network cut with no reachable foreign relay, every
 * candidate fails and the sheet says so. Bootstrap fetches made while
 * disconnected necessarily show the device IP to the mirror; fetches made
 * while a tunnel is live go through that tunnel or fail closed (the
 * [Subscriptions.fetchBody] rule), and no identifier is sent either way.
 */
object EmergencyConnection {

    // ------------------------------------------------------------- manifest --

    @Serializable
    data class ManifestSource(
        val name: String,
        val urls: List<String> = emptyList(),
    )

    @Serializable
    data class Manifest(
        val version: Int = 1,
        val issuedAt: Long = 0,
        val expiresAt: Long = 0,
        /** Mirror URLs of this same signed manifest. */
        val manifestMirrors: List<String> = emptyList(),
        val sources: List<ManifestSource> = emptyList(),
        val snis: List<String> = emptyList(),
    )

    @Serializable
    private data class ManifestEnvelope(
        /** Exact signed bytes (UTF-8 JSON of [Manifest]). */
        val payloadJson: String,
        /** Base64 ECDSA-with-SHA256 signature over payloadJson. */
        val signature: String,
    )

    /**
     * Pinned P-256 public key (X.509 DER, base64). The matching private
     * key lives outside the repository with the release signing material;
     * tools/emergency_manifest.py re-signs emergency-manifest.json.
     */
    const val MANIFEST_PUBLIC_KEY_B64 =
        "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE+4T972UjixEVPdpFBahWj4lRZds5Z2ds+qZXYmX7uSVB0++cHrZV6uHe6ogDfzzxnOvoMsxlvCanCUXn2M79Qg=="

    /** Built-in manifest mirrors: one repository, several CDNs, so a
     *  single blocked host does not block bootstrap. */
    val MANIFEST_MIRRORS = listOf(
        "https://raw.githubusercontent.com/iualiem061/Aether-new-ui/ui/map-aurora/emergency-manifest.json",
        "https://cdn.statically.io/gh/iualiem061/Aether-new-ui/ui/map-aurora/emergency-manifest.json",
        "https://raw.githack.com/iualiem061/Aether-new-ui/ui/map-aurora/emergency-manifest.json",
        "https://cdn.jsdelivr.net/gh/iualiem061/Aether-new-ui@ui%2Fmap-aurora/emergency-manifest.json",
    )

    private val json = Json { ignoreUnknownKeys = true }

    /** A URL the manifest may point at: https, public host, no credentials. */
    internal fun isSafeManifestUrl(raw: String): Boolean {
        val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (!uri.userInfo.isNullOrEmpty()) return false
        val host = uri.host?.lowercase(Locale.US) ?: return false
        if (host == "localhost" || host.endsWith(".local")) return false
        // Literal private / loopback / CGNAT / link-local addresses are
        // refused: a manifest must never aim the fetcher at the LAN.
        val literal = parseIpv4(host)
        if (literal != null) {
            val (a, b) = literal
            if (a == 0 || a == 10 || a == 127 || a >= 224) return false
            if (a == 100 && b in 64..127) return false
            if (a == 169 && b == 254) return false
            if (a == 172 && b in 16..31) return false
            if (a == 192 && b == 168) return false
        }
        if (host.contains(':')) return false // no IPv6 literals in manifests
        return host.contains('.')
    }

    private fun parseIpv4(host: String): Pair<Int, Int>? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val nums = parts.map { it.toIntOrNull() ?: return null }
        if (nums.any { it !in 0..255 }) return null
        return nums[0] to nums[1]
    }

    /**
     * Verifies a signed manifest envelope. Null on any problem: bad
     * signature, expired, future-dated, unknown version, or unsafe URLs.
     * Pure apart from the clock input, so it is unit-tested directly.
     */
    fun verifyManifest(
        text: String,
        nowMs: Long = System.currentTimeMillis(),
        publicKeyB64: String = MANIFEST_PUBLIC_KEY_B64,
    ): Manifest? = runCatching {
        val envelope = json.decodeFromString<ManifestEnvelope>(text.trim())
        val keyBytes = Base64.getDecoder().decode(publicKeyB64)
        val publicKey = KeyFactory.getInstance("EC")
            .generatePublic(X509EncodedKeySpec(keyBytes))
        val verifier = Signature.getInstance("SHA256withECDSA")
        verifier.initVerify(publicKey)
        verifier.update(envelope.payloadJson.toByteArray(Charsets.UTF_8))
        val signature = Base64.getDecoder().decode(envelope.signature)
        if (!verifier.verify(signature)) return null
        val manifest = json.decodeFromString<Manifest>(envelope.payloadJson)
        if (manifest.version != 1) return null
        if (manifest.issuedAt <= 0 || manifest.expiresAt <= manifest.issuedAt) return null
        if (nowMs > manifest.expiresAt) return null
        // A manifest dated far in the future is a replay/clock trick.
        if (manifest.issuedAt > nowMs + 24 * 60 * 60_000L) return null
        if (manifest.sources.isEmpty()) return null
        val urls = manifest.manifestMirrors +
            manifest.sources.flatMap { it.urls }
        if (urls.isEmpty() || urls.any { !isSafeManifestUrl(it) }) return null
        if (manifest.snis.any { !ConfigBuilder.isHostname(it) }) return null
        manifest
    }.getOrNull()

    // ---------------------------------------------------------------- vault --

    @Serializable
    data class Vault(
        val createdAt: Long = 0,
        val expiresAt: Long = 0,
        val profiles: List<Profile> = emptyList(),
        /** profileId -> resolved IPv4 captured while DNS was healthy. */
        val ipFallbacks: Map<String, String> = emptyMap(),
        /** Last verified signed manifest envelope, for offline reuse. */
        val manifestEnvelope: String = "",
    ) {
        fun isFresh(nowMs: Long = System.currentTimeMillis()): Boolean =
            createdAt > 0 && nowMs in createdAt..expiresAt
    }

    data class VaultInfo(
        val exists: Boolean = false,
        val fresh: Boolean = false,
        val profileCount: Int = 0,
        val createdAt: Long = 0,
        val expiresAt: Long = 0,
    )

    private const val VAULT_FILE = "emergency_vault.bin"
    private const val VAULT_KEY_ALIAS = "aether-emergency-vault"
    const val VAULT_TTL_MS = 30L * 24 * 60 * 60_000L
    const val VAULT_MAX_PROFILES = 32

    private fun vaultKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry(VAULT_KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)
            ?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore",
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                VAULT_KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    /** AES-256-GCM under a Keystore key; IV prepended. The vault holds
     *  config credentials, so it never sits in plaintext JSON. */
    private fun encryptVault(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, vaultKey())
        return cipher.iv + cipher.doFinal(plain)
    }

    private fun decryptVault(bytes: ByteArray): ByteArray? = runCatching {
        if (bytes.size <= 12) return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE, vaultKey(),
            GCMParameterSpec(128, bytes.copyOfRange(0, 12)),
        )
        cipher.doFinal(bytes.copyOfRange(12, bytes.size))
    }.getOrNull()

    /**
     * Diverse vault pick: round-robin across method/transport/security
     * families so one blocked family cannot fill the whole vault, with
     * favourites and fresh measured health first inside each family.
     * Zero Trust is excluded: organisation tokens expire and do not
     * belong in a long-lived snapshot. Pure for unit tests.
     */
    fun selectVaultProfiles(
        profiles: List<Profile>,
        health: Map<String, ProfileTester.ProfileHealth>,
        activeProfileId: String?,
        limit: Int = VAULT_MAX_PROFILES,
        nowMs: Long = System.currentTimeMillis(),
    ): List<Profile> {
        val usable = profiles.filter { profile ->
            profile.method != Method.ZERO_TRUST &&
                (!profile.method.xrayFamily ||
                    (profile.xrayAddress.isNotBlank() &&
                        profile.xrayPort in 1..65535 &&
                        profile.xrayId.isNotBlank() &&
                        XrayConfig.unsupportedReason(profile) == null))
        }.distinctBy { it.identityKey() }
        fun score(profile: Profile): Long {
            var value = 0L
            if (profile.id == activeProfileId) value -= 10_000
            if (profile.favorite) value -= 5_000
            val verdict = health[profile.id]
            if (verdict != null && verdict.reachable && verdict.isFresh(nowMs)) {
                value += (verdict.latencyMs ?: 2_000).coerceAtMost(4_000)
            } else {
                value += 4_000
            }
            return value
        }
        val families = usable.groupBy { familyKey(it) }
            .values
            .map { family -> family.sortedBy { score(it) } }
            .sortedBy { family -> family.firstOrNull()?.let { score(it) } ?: Long.MAX_VALUE }
        val out = mutableListOf<Profile>()
        var round = 0
        while (out.size < limit) {
            var added = false
            for (family in families) {
                if (out.size >= limit) break
                family.getOrNull(round)?.let {
                    out += it
                    added = true
                }
            }
            if (!added) break
            round++
        }
        return out
    }

    /** Diversity family: method, and for Xray also transport/security. */
    internal fun familyKey(profile: Profile): String =
        if (profile.method.xrayFamily) {
            "${profile.method}|${profile.xrayTransport}|${profile.xraySecurity}"
        } else {
            "${profile.method}|h2=${profile.h2}"
        }

    /**
     * Prepares (or refreshes) the offline vault from the configs already
     * on the device. Resolves Xray hostnames now, while DNS is healthy,
     * so the emergency run can dial by IP when DNS is the thing that
     * broke. Returns the stored vault info.
     */
    suspend fun prepareVault(context: Context): VaultInfo = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val picked = selectVaultProfiles(
            ConnectionManager.profiles.profiles.value,
            ProfileTester.health.value,
            ConnectionManager.settings.settings.value.activeProfileId,
        )
        val fallbacks = mutableMapOf<String, String>()
        for (profile in picked) {
            if (!profile.method.xrayFamily) continue
            val host = profile.xrayAddress.trim()
            if (host.isBlank() || parseIpv4(host) != null) continue
            val resolved = withTimeoutOrNull(3_000) {
                runCatching {
                    InetAddress.getAllByName(host)
                        .firstOrNull { it.address.size == 4 }
                        ?.hostAddress
                }.getOrNull()
            }
            if (!resolved.isNullOrBlank()) fallbacks[profile.id] = resolved
        }
        val now = System.currentTimeMillis()
        val previous = loadVault(app)
        val vault = Vault(
            createdAt = now,
            expiresAt = now + VAULT_TTL_MS,
            profiles = picked,
            ipFallbacks = fallbacks,
            manifestEnvelope = previous?.manifestEnvelope ?: "",
        )
        runCatching {
            AtomicFile.writeBytes(
                File(app.filesDir, VAULT_FILE),
                encryptVault(json.encodeToString(vault).toByteArray(Charsets.UTF_8)),
            )
        }
        val info = vaultInfo(app)
        _state.update { it.copy(vault = info) }
        info
    }

    fun loadVault(context: Context): Vault? = runCatching {
        val file = File(context.applicationContext.filesDir, VAULT_FILE)
        if (!file.isFile) return null
        val plain = decryptVault(file.readBytes()) ?: return null
        json.decodeFromString<Vault>(String(plain, Charsets.UTF_8))
    }.getOrNull()

    fun vaultInfo(context: Context): VaultInfo {
        val vault = loadVault(context) ?: return VaultInfo()
        return VaultInfo(
            exists = true,
            fresh = vault.isFresh(),
            profileCount = vault.profiles.size,
            createdAt = vault.createdAt,
            expiresAt = vault.expiresAt,
        )
    }

    fun deleteVault(context: Context) {
        runCatching {
            File(context.applicationContext.filesDir, VAULT_FILE).delete()
        }
        _state.update { it.copy(vault = VaultInfo()) }
    }

    private fun storeManifestInVault(context: Context, envelopeText: String) {
        val app = context.applicationContext
        val vault = loadVault(app) ?: return
        if (vault.manifestEnvelope == envelopeText) return
        runCatching {
            AtomicFile.writeBytes(
                File(app.filesDir, VAULT_FILE),
                encryptVault(
                    json.encodeToString(vault.copy(manifestEnvelope = envelopeText))
                        .toByteArray(Charsets.UTF_8),
                ),
            )
        }
    }

    // ------------------------------------------------------------- diagnosis --

    enum class Outage {
        /** Nothing measured yet. */
        UNKNOWN,

        /** Network looks validated; failure is likely filtering. */
        FILTERED,

        /** System DNS does not answer. */
        DNS_DOWN,

        /** UDP does not answer; TCP paths are the hope. */
        UDP_DOWN,

        /** No validated network / captive portal. */
        NO_NETWORK,

        /** DNS and TCP to a mirror both fail: likely no foreign route. */
        NO_FOREIGN_ROUTE,
    }

    data class Diagnosis(
        val outage: Outage = Outage.UNKNOWN,
        val networkValidated: Boolean = false,
        val captivePortal: Boolean = false,
        val dnsOk: Boolean = false,
        val tcpOk: Boolean = false,
        val udpOk: Boolean = false,
        val measured: Boolean = false,
    )

    /** Pure classification, unit-tested. */
    fun classify(
        hasNetwork: Boolean,
        validated: Boolean,
        captive: Boolean,
        dnsOk: Boolean,
        tcpOk: Boolean,
        udpOk: Boolean,
    ): Outage = when {
        !hasNetwork || captive -> Outage.NO_NETWORK
        !dnsOk && !tcpOk && !udpOk -> Outage.NO_FOREIGN_ROUTE
        !dnsOk -> Outage.DNS_DOWN
        !udpOk && tcpOk -> Outage.UDP_DOWN
        validated && tcpOk -> Outage.FILTERED
        !tcpOk -> Outage.NO_FOREIGN_ROUTE
        else -> Outage.FILTERED
    }

    /**
     * Lightweight underlay diagnosis. Runs only inside an explicit
     * emergency run, after any live session is paused, so the probes
     * measure the real line. They contact one mirror host and one public
     * resolver; no identifier is sent.
     */
    private suspend fun diagnose(context: Context): Diagnosis =
        withContext(Dispatchers.IO) {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE)
                as? ConnectivityManager
            val network = cm?.activeNetwork
            val caps = network?.let { cm.getNetworkCapabilities(it) }
            val hasNetwork = caps?.hasCapability(
                NetworkCapabilities.NET_CAPABILITY_INTERNET,
            ) == true &&
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN).not()
            val validated = caps?.hasCapability(
                NetworkCapabilities.NET_CAPABILITY_VALIDATED,
            ) == true
            val captive = caps?.hasCapability(
                NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL,
            ) == true
            val mirrorHost = "raw.githubusercontent.com"
            val resolved = withTimeoutOrNull(4_000) {
                runCatching {
                    InetAddress.getAllByName(mirrorHost)
                        .firstOrNull { it.address.size == 4 }
                }.getOrNull()
            }
            val dnsOk = resolved != null
            val tcpOk = if (resolved != null) {
                runCatching {
                    Socket().use { socket ->
                        socket.connect(InetSocketAddress(resolved, 443), 4_000)
                        true
                    }
                }.getOrDefault(false)
            } else {
                false
            }
            val udpOk = udpDnsWorks()
            Diagnosis(
                outage = classify(hasNetwork, validated, captive, dnsOk, tcpOk, udpOk),
                networkValidated = validated,
                captivePortal = captive,
                dnsOk = dnsOk,
                tcpOk = tcpOk,
                udpOk = udpOk,
                measured = true,
            )
        }

    /** One real DNS query over UDP to a public resolver. */
    private fun udpDnsWorks(): Boolean = runCatching {
        val txid = (System.nanoTime() and 0xFFFF).toInt()
        val query = buildDnsQuery("cloudflare.com", txid)
        DatagramSocket().use { socket ->
            socket.soTimeout = 2_500
            val target = InetSocketAddress(InetAddress.getByName("1.1.1.1"), 53)
            socket.send(DatagramPacket(query, query.size, target))
            val buffer = ByteArray(512)
            val packet = DatagramPacket(buffer, buffer.size)
            socket.receive(packet)
            packet.length >= 12 &&
                ((buffer[0].toInt() and 0xFF) shl 8 or (buffer[1].toInt() and 0xFF)) == txid
        }
    }.getOrDefault(false)

    private fun buildDnsQuery(name: String, txid: Int): ByteArray {
        val out = mutableListOf<Byte>()
        out += (txid shr 8).toByte(); out += txid.toByte()
        out += 0x01; out += 0x00 // recursion desired
        out += 0; out += 1 // one question
        out += 0; out += 0; out += 0; out += 0; out += 0; out += 0
        for (label in name.split('.')) {
            out += label.length.toByte()
            label.forEach { out += it.code.toByte() }
        }
        out += 0
        out += 0; out += 1 // A
        out += 0; out += 1 // IN
        return out.toByteArray()
    }

    // ------------------------------------------------------------ candidates --

    enum class Origin { VAULT, EXISTING, MIRROR, AETHER_LADDER, IP_FALLBACK }

    data class EmergencyCandidate(
        val profile: Profile,
        val origin: Origin,
        val expectedCountry: String = "",
        val preserveIdentity: Boolean = true,
    )

    /**
     * IP-fallback clone: dial the address captured while DNS was
     * healthy, keep the original hostname as SNI/Host so TLS and the
     * CDN still see the right name. Pure for unit tests.
     */
    fun ipFallbackClone(profile: Profile, ip: String): Profile {
        val host = profile.xrayAddress.trim()
        return profile.copy(
            id = UUID.randomUUID().toString(),
            name = profile.name.ifBlank { profile.method.methodLabel } + " · IP",
            xrayAddress = ip,
            xraySni = profile.xraySni.ifBlank { host },
            xrayHost = profile.xrayHost.ifBlank { host },
            favorite = false,
            subscriptionId = "",
        )
    }

    private fun needsUdp(profile: Profile): Boolean = when (profile.method) {
        Method.HYSTERIA2, Method.WG, Method.GOOL, Method.GOOL_CLASSIC -> true
        Method.MASQUE, Method.MIM, Method.TOR, Method.PSIPHON,
        Method.ZERO_TRUST -> !profile.h2
        else -> false
    }

    /**
     * Orders candidates for the measured outage and packs them into
     * diverse waves of three. No wave holds two candidates that share
     * the Tor/Psiphon auxiliary proxy port, and no wave is one family
     * repeated. Pure for unit tests.
     */
    fun buildWaves(
        candidates: List<EmergencyCandidate>,
        outage: Outage,
        maxWaves: Int = 5,
    ): List<List<EmergencyCandidate>> {
        val deduped = candidates.distinctBy { it.profile.identityKey() }
        fun rank(candidate: EmergencyCandidate): Int {
            var value = when (candidate.origin) {
                Origin.VAULT -> 0
                Origin.EXISTING -> 10
                Origin.AETHER_LADDER -> 20
                Origin.MIRROR -> 30
                Origin.IP_FALLBACK -> 5
            }
            when (outage) {
                Outage.UDP_DOWN -> if (needsUdp(candidate.profile)) value += 100
                Outage.DNS_DOWN -> {
                    if (candidate.origin == Origin.IP_FALLBACK) value -= 50
                    if (candidate.profile.method.xrayFamily &&
                        parseIpv4(candidate.profile.xrayAddress.trim()) == null
                    ) {
                        value += 60
                    }
                }
                else -> {}
            }
            // TCP-carried Aether methods are the classic whitelist path.
            if (candidate.profile.h2) value -= 5
            return value
        }
        val ordered = deduped.sortedBy { rank(it) }.toMutableList()
        val waves = mutableListOf<List<EmergencyCandidate>>()
        while (ordered.isNotEmpty() && waves.size < maxWaves) {
            val wave = mutableListOf<EmergencyCandidate>()
            val iterator = ordered.iterator()
            while (iterator.hasNext() && wave.size < 3) {
                val candidate = iterator.next()
                val auxClash = wave.any { other ->
                    (candidate.profile.method == Method.TOR &&
                        other.profile.method == Method.TOR) ||
                        (candidate.profile.method == Method.PSIPHON &&
                            other.profile.method == Method.PSIPHON)
                }
                val familyRepeat = wave.any {
                    familyKey(it.profile) == familyKey(candidate.profile)
                }
                if (auxClash || familyRepeat) continue
                wave += candidate
                iterator.remove()
            }
            if (wave.isEmpty()) break
            waves += wave
        }
        return waves
    }

    // ----------------------------------------------------------------- state --

    enum class Phase {
        IDLE, FETCHING_MANIFEST, DIAGNOSING, RACING, CONNECTING,
        SUCCEEDED, FAILED, CANCELLED,
    }

    enum class AttemptStatus { PENDING, RUNNING, PASSED, FAILED, SKIPPED }

    data class Attempt(
        val label: String,
        val origin: Origin,
        val status: AttemptStatus = AttemptStatus.PENDING,
        val exitCountry: String = "",
    )

    data class EmergencyState(
        val phase: Phase = Phase.IDLE,
        val vault: VaultInfo = VaultInfo(),
        val diagnosis: Diagnosis = Diagnosis(),
        val manifestVerified: Boolean = false,
        val manifestFromCache: Boolean = false,
        val mirrorCandidateCount: Int = 0,
        val waveIndex: Int = 0,
        val waveCount: Int = 0,
        val attempts: List<Attempt> = emptyList(),
        val winnerName: String = "",
        val exitCountry: String = "",
        val restoredPrevious: Boolean = false,
        val busy: Boolean = false,
    ) {
        val running: Boolean
            get() = phase in setOf(
                Phase.FETCHING_MANIFEST, Phase.DIAGNOSING,
                Phase.RACING, Phase.CONNECTING,
            )
    }

    private val _state = MutableStateFlow(EmergencyState())
    val state: StateFlow<EmergencyState> = _state.asStateFlow()

    val isRunning: Boolean get() = job?.isActive == true

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO +
            kotlinx.coroutines.CoroutineExceptionHandler { _, throwable ->
                runCatching { CrashGuard.record("emergency-connection", throwable) }
            },
    )
    private var job: Job? = null

    fun refreshVaultInfo(context: Context) {
        if (!isRunning) {
            _state.update { it.copy(vault = vaultInfo(context)) }
        }
    }

    fun reset() {
        if (!isRunning) {
            _state.value = EmergencyState(vault = _state.value.vault)
        }
    }

    fun cancel() {
        job?.cancel()
    }

    /**
     * Starts one explicit emergency run. The sheet gates VPN consent
     * before calling this when the target mode is VPN.
     */
    fun start(context: Context) {
        if (isRunning) return
        if (ConfigBuilder.isRunning || NetworkAdvisor.isRunning) {
            _state.update { it.copy(phase = Phase.FAILED, busy = true) }
            return
        }
        val app = context.applicationContext
        job = scope.launch { runEmergency(app) }
    }

    private suspend fun runEmergency(app: Context) {
        val priorState = ConnectionManager.state.value
        val priorLive = priorState == ConnectionState.CONNECTED ||
            priorState == ConnectionState.CONNECTING
        val priorMode = ConnectionManager.activeMode
            ?: ConnectionManager.settings.settings.value.defaultMode
        val priorProfileId = ConnectionManager.settings.settings.value.activeProfileId
        var paused = false
        var superseded = false
        try {
            _state.value = EmergencyState(
                phase = Phase.FETCHING_MANIFEST,
                vault = vaultInfo(app),
            )
            // 1) Bootstrap while any live tunnel can still carry the
            // fetch fail-closed; disconnected, the mirror sees the
            // device IP (stated in the sheet) and nothing else.
            val (manifest, fromCache) = fetchManifest(app)
            val mirrorProfiles = if (manifest != null) {
                fetchMirrorCandidates(app, manifest)
            } else {
                emptyList()
            }
            _state.update {
                it.copy(
                    manifestVerified = manifest != null,
                    manifestFromCache = fromCache,
                    mirrorCandidateCount = mirrorProfiles.size,
                )
            }

            // 2) Pause a live session: probe cores must not loop into
            // the VPN or collide with its auxiliary ports.
            if (priorLive || Engines.running() ||
                ConnectionManager.state.value == ConnectionState.DISCONNECTING
            ) {
                AetherProcess.append(
                    "[*] emergency: pausing the current session to race routes",
                )
                ProfileTester.cancel()
                ConnectionManager.disconnect(app)
                paused = true
                waitDisconnected()
            }

            // 3) Diagnose the underlay, then assemble diverse candidates.
            _state.update { it.copy(phase = Phase.DIAGNOSING) }
            val diagnosis = diagnose(app)
            _state.update { it.copy(diagnosis = diagnosis) }

            val candidates = assembleCandidates(app, manifest, mirrorProfiles, diagnosis)
            val waves = buildWaves(candidates, diagnosis.outage)
            if (waves.isEmpty()) {
                settleFailure(app, priorLive, priorMode, priorProfileId, paused)
                return
            }
            _state.update {
                it.copy(
                    phase = Phase.RACING,
                    waveCount = waves.size,
                    attempts = waves.flatten().map { candidate ->
                        Attempt(
                            label = candidate.profile.name
                                .ifBlank { candidate.profile.method.methodLabel },
                            origin = candidate.origin,
                        )
                    },
                )
            }

            // 4) Race wave by wave. A winner must carry real traffic
            // twice to a foreign exit (ConfigBuilder's gate); there is
            // no guessed winner and no home-exit pass.
            var attemptOffset = 0
            for ((waveIndex, wave) in waves.withIndex()) {
                if (ConnectionManager.state.value != ConnectionState.DISCONNECTED) {
                    // The person connected something themselves.
                    superseded = true
                    break
                }
                _state.update { it.copy(waveIndex = waveIndex + 1) }
                markAttempts(attemptOffset, wave.size, AttemptStatus.RUNNING)
                val budgetMs = waveBudgetMs(wave)
                val winnerAttempt = withTimeoutOrNull(budgetMs) {
                    ConfigBuilder.raceExisting(
                        app,
                        wave.map { candidate ->
                            ConfigBuilder.Candidate(
                                profile = candidate.profile,
                                expectedCountry = candidate.expectedCountry,
                                requireForeign = true,
                                preserveIdentity = candidate.preserveIdentity,
                            )
                        },
                    )
                }
                if (winnerAttempt != null) {
                    val winner = wave.first {
                        it.profile.id == winnerAttempt.candidate.profile.id
                    }
                    markAttempts(attemptOffset, wave.size, AttemptStatus.SKIPPED)
                    markOne(
                        attemptOffset + wave.indexOf(winner),
                        AttemptStatus.PASSED,
                        winnerAttempt.exitCountry,
                    )
                    _state.update { it.copy(phase = Phase.CONNECTING) }
                    val stored = storeWinner(winner.profile)
                    ConnectionManager.setActiveProfile(stored.id)
                    AetherProcess.append(
                        "[+] emergency: ${stored.name} proven " +
                            "(exit ${winnerAttempt.exitCountry}) - connecting",
                    )
                    val started = ConnectionManager.connect(app, priorMode)
                    // Success means the real service reached CONNECTED,
                    // not merely that a proven probe existed.
                    val connected = started && waitConnected()
                    if (connected) {
                        _state.update {
                            it.copy(
                                phase = Phase.SUCCEEDED,
                                winnerName = stored.name,
                                exitCountry = winnerAttempt.exitCountry,
                            )
                        }
                    } else {
                        if (ConnectionManager.state.value !=
                            ConnectionState.DISCONNECTED
                        ) {
                            ConnectionManager.disconnect(app)
                            waitDisconnected()
                        }
                        settleFailure(
                            app, priorLive, priorMode, priorProfileId, paused,
                        )
                    }
                    return
                }
                markAttempts(attemptOffset, wave.size, AttemptStatus.FAILED)
                attemptOffset += wave.size
            }
            if (superseded) {
                _state.update { it.copy(phase = Phase.FAILED, busy = true) }
            } else {
                settleFailure(app, priorLive, priorMode, priorProfileId, paused)
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                if (_state.value.phase == Phase.CONNECTING &&
                    ConnectionManager.state.value != ConnectionState.DISCONNECTED
                ) {
                    ConnectionManager.disconnect(app)
                    waitDisconnected()
                }
                val restored = restorePrior(
                    app, priorLive, priorMode, priorProfileId, paused,
                )
                _state.update {
                    it.copy(
                        phase = Phase.CANCELLED,
                        restoredPrevious = restored,
                        attempts = it.attempts.map { attempt ->
                            if (attempt.status == AttemptStatus.RUNNING) {
                                attempt.copy(status = AttemptStatus.FAILED)
                            } else {
                                attempt
                            }
                        },
                    )
                }
            }
            throw e
        } catch (t: Throwable) {
            runCatching { CrashGuard.record("emergency-connection", t) }
            settleFailure(app, priorLive, priorMode, priorProfileId, paused)
        }
    }

    private fun waveBudgetMs(wave: List<EmergencyCandidate>): Long {
        val slow = wave.any {
            it.profile.method in setOf(
                Method.TOR, Method.TOR_ONLY, Method.TOR_REVERSE,
                Method.PSIPHON, Method.PSIPHON_ONLY, Method.PSIPHON_REVERSE,
            )
        }
        return if (slow) 110_000L else 55_000L
    }

    private fun storeWinner(profile: Profile): Profile {
        val existing = ConnectionManager.profiles.byId(profile.id)
        return if (existing != null) {
            existing
        } else {
            ConnectionManager.profiles.add(
                profile.copy(favorite = profile.favorite),
            )
        }
    }

    private fun settleFailure(
        app: Context,
        priorLive: Boolean,
        priorMode: TrafficMode,
        priorProfileId: String?,
        paused: Boolean,
    ) {
        val restored = restorePrior(app, priorLive, priorMode, priorProfileId, paused)
        _state.update {
            it.copy(phase = Phase.FAILED, restoredPrevious = restored)
        }
    }

    private fun restorePrior(
        app: Context,
        priorLive: Boolean,
        priorMode: TrafficMode,
        priorProfileId: String?,
        paused: Boolean,
    ): Boolean {
        if (!priorLive || !paused) return false
        if (ConnectionManager.state.value != ConnectionState.DISCONNECTED) return false
        priorProfileId?.let { ConnectionManager.setActiveProfile(it) }
        AetherProcess.append("[*] emergency: restoring the previous connection")
        ConnectionManager.connect(app, priorMode)
        return true
    }

    private suspend fun waitConnected(): Boolean {
        val deadline = System.currentTimeMillis() + 150_000L
        while (System.currentTimeMillis() < deadline) {
            when (ConnectionManager.state.value) {
                ConnectionState.CONNECTED -> return true
                ConnectionState.ERROR, ConnectionState.DISCONNECTED -> return false
                else -> delay(500)
            }
        }
        return ConnectionManager.state.value == ConnectionState.CONNECTED
    }

    private suspend fun waitDisconnected() {
        val deadline = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < deadline) {
            if (ConnectionManager.state.value == ConnectionState.DISCONNECTED &&
                !Engines.running()
            ) {
                return
            }
            delay(250)
        }
    }

    private fun markAttempts(from: Int, count: Int, status: AttemptStatus) {
        _state.update { state ->
            state.copy(
                attempts = state.attempts.mapIndexed { index, attempt ->
                    if (index in from until from + count &&
                        attempt.status != AttemptStatus.PASSED
                    ) {
                        attempt.copy(status = status)
                    } else {
                        attempt
                    }
                },
            )
        }
    }

    private fun markOne(index: Int, status: AttemptStatus, exitCountry: String) {
        _state.update { state ->
            state.copy(
                attempts = state.attempts.mapIndexed { i, attempt ->
                    if (i == index) {
                        attempt.copy(status = status, exitCountry = exitCountry)
                    } else {
                        attempt
                    }
                },
            )
        }
    }

    // -------------------------------------------------------------- bootstrap --

    /** Tries each manifest mirror; falls back to the vault's cached
     *  verified envelope. Returns manifest to fromCache. */
    private suspend fun fetchManifest(app: Context): Pair<Manifest?, Boolean> {
        for (url in MANIFEST_MIRRORS) {
            val body = runCatching {
                Subscriptions.fetchBody(app, url, 6_000, 10_000)
            }.getOrNull() ?: continue
            val manifest = verifyManifest(body) ?: continue
            storeManifestInVault(app, body.trim())
            AetherProcess.append("[+] emergency: signed manifest verified via mirror")
            return manifest to false
        }
        val cached = loadVault(app)?.manifestEnvelope.orEmpty()
        if (cached.isNotBlank()) {
            verifyManifest(cached)?.let {
                AetherProcess.append("[*] emergency: using cached signed manifest")
                return it to true
            }
        }
        return null to false
    }

    /**
     * Fetches public configs from the manifest's sources (each source's
     * mirror URLs in order) until enough diverse candidates exist. The
     * manifest signature authenticates the source list, not the public
     * configs themselves; every candidate still has to prove real
     * foreign-exit traffic before it can win, and the sheet warns
     * against sensitive accounts on public configs.
     */
    private suspend fun fetchMirrorCandidates(
        app: Context,
        manifest: Manifest,
    ): List<Profile> {
        val collected = mutableListOf<Profile>()
        for (source in manifest.sources) {
            if (collected.size >= 24) break
            for (url in source.urls) {
                val body = runCatching {
                    Subscriptions.fetchBody(app, url, 6_000, 15_000)
                }.getOrNull() ?: continue
                val parsed = Subscriptions.parseSubscriptionBody(body)
                    .filter { profile ->
                        profile.xrayAddress.isNotBlank() &&
                            profile.xrayPort in 1..65535 &&
                            profile.xrayId.isNotBlank() &&
                            XrayConfig.unsupportedReason(profile) == null
                    }
                if (parsed.isEmpty()) continue
                collected += selectVaultProfiles(
                    parsed, emptyMap(), null, limit = 8, nowMs = 0,
                )
                break
            }
        }
        return collected.distinctBy { it.identityKey() }.take(24)
    }

    private fun assembleCandidates(
        app: Context,
        manifest: Manifest?,
        mirrorProfiles: List<Profile>,
        diagnosis: Diagnosis,
    ): List<EmergencyCandidate> {
        val out = mutableListOf<EmergencyCandidate>()
        val vault = loadVault(app)?.takeIf { it.isFresh() }
        val existingIds = ConnectionManager.profiles.profiles.value
            .map { it.id }.toSet()

        vault?.profiles?.forEach { profile ->
            out += EmergencyCandidate(
                profile = profile,
                origin = Origin.VAULT,
                preserveIdentity = true,
            )
            val ip = vault.ipFallbacks[profile.id]
            if (!ip.isNullOrBlank() && diagnosis.outage == Outage.DNS_DOWN) {
                out += EmergencyCandidate(
                    profile = ipFallbackClone(profile, ip),
                    origin = Origin.IP_FALLBACK,
                    preserveIdentity = false,
                )
            }
        }

        val existing = selectVaultProfiles(
            ConnectionManager.profiles.profiles.value,
            ProfileTester.health.value,
            ConnectionManager.settings.settings.value.activeProfileId,
            limit = 16,
        )
        existing.forEach { profile ->
            if (out.none { it.profile.id == profile.id }) {
                out += EmergencyCandidate(profile, Origin.EXISTING)
            }
        }

        // Aether ladder: proven routes and the curated foreign ladder,
        // plus explicit TCP-carried and Psiphon/Tor-only shapes for
        // whitelist lines. Generated candidates that lose leave no
        // identity behind (preserveIdentity = false).
        val ladder = ConfigBuilder.autoCandidates(
            "",
            Availability.routes.value,
            System.currentTimeMillis(),
        )
        ladder.forEach { candidate ->
            out += EmergencyCandidate(
                profile = candidate.profile,
                origin = Origin.AETHER_LADDER,
                expectedCountry = candidate.expectedCountry,
                preserveIdentity = false,
            )
        }
        val snis = manifest?.snis?.takeIf { it.isNotEmpty() }
            ?: listOf("chatgpt.com", "www.cloudflare.com")
        out += EmergencyCandidate(
            profile = Profile(
                id = UUID.randomUUID().toString(),
                name = "MASQUE · H2 · ${snis.first()}",
                method = Method.MASQUE,
                sni = snis.first(),
                h2 = true,
                exitLoc = "!IR",
            ),
            origin = Origin.AETHER_LADDER,
            preserveIdentity = false,
        )
        out += EmergencyCandidate(
            profile = Profile(
                id = UUID.randomUUID().toString(),
                name = "Psiphon · NL",
                method = Method.PSIPHON_ONLY,
                psiphonRegion = "NL",
            ),
            origin = Origin.AETHER_LADDER,
            preserveIdentity = false,
        )
        out += EmergencyCandidate(
            profile = Profile(
                id = UUID.randomUUID().toString(),
                name = "Tor",
                method = Method.TOR_ONLY,
                torBridges = TorBridges.AUTO,
            ),
            origin = Origin.AETHER_LADDER,
            preserveIdentity = false,
        )

        mirrorProfiles.forEach { profile ->
            if (profile.id !in existingIds) {
                out += EmergencyCandidate(
                    profile = profile.copy(
                        name = profile.name.ifBlank {
                            ConfigBuilder.defaultName(profile, "")
                        },
                    ),
                    origin = Origin.MIRROR,
                    preserveIdentity = false,
                )
            }
        }
        return out
    }
}
