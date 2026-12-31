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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.PortUnreachableException
import java.net.SocketTimeoutException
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
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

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
     *  single blocked host does not block bootstrap. CDN mirrors lead:
     *  raw.githubusercontent.com is the host most often filtered on
     *  the lines this path exists for, so trying it first would burn
     *  the first timeout on the likeliest failure. Mirrors named by a
     *  previously verified (cached) manifest are merged in at fetch
     *  time, so the signed list can rotate hosts without an update. */
    val MANIFEST_MIRRORS = listOf(
        "https://cdn.jsdelivr.net/gh/iualiem061/Aether-new-ui@ui%2Fmap-aurora/emergency-manifest.json",
        "https://cdn.statically.io/gh/iualiem061/Aether-new-ui/ui/map-aurora/emergency-manifest.json",
        "https://raw.githack.com/iualiem061/Aether-new-ui/ui/map-aurora/emergency-manifest.json",
        "https://raw.githubusercontent.com/iualiem061/Aether-new-ui/ui/map-aurora/emergency-manifest.json",
    )

    private val json = Json { ignoreUnknownKeys = true }

    /** A URL the manifest may point at: https, public host, no credentials. */
    internal fun isSafeManifestUrl(raw: String): Boolean {
        if (raw.length > 2_048) return false
        val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (!uri.userInfo.isNullOrEmpty()) return false
        // No privileged-port probing through a signed list: 443, or an
        // unprivileged port a CDN might legitimately serve from.
        if (uri.port != -1 && uri.port != 443 && uri.port < 1024) return false
        val host = uri.host?.lowercase(Locale.US)?.trimEnd('.') ?: return false
        if (host == "localhost" || host.endsWith(".localhost") ||
            host.endsWith(".local") || host.endsWith(".internal") ||
            host.endsWith(".home") || host.endsWith(".lan")
        ) {
            return false
        }
        if (host.contains(':')) return false // no IPv6 literals in manifests
        // A dotted-quad must be a public one, written plainly: leading
        // zeroes are octal to some resolvers (0177.0.0.1 is loopback
        // there), so any padded octet refuses the whole URL.
        if (host.all { it.isDigit() || it == '.' }) return isPublicIpv4(host)
        return ConfigBuilder.isHostname(host)
    }

    /** Strict public dotted-quad: no padding, no private/reserved range.
     *  Used for manifest literals, vault IP fallbacks (a poisoned DNS
     *  answer must never aim a config at the LAN) and mirror endpoints. */
    internal fun isPublicIpv4(raw: String): Boolean {
        val parts = raw.trim().split('.')
        if (parts.size != 4) return false
        val nums = parts.map { part ->
            if (part.isEmpty() || part.length > 3) return false
            if (part.length > 1 && part.startsWith("0")) return false
            part.toIntOrNull() ?: return false
        }
        if (nums.any { it !in 0..255 }) return false
        val (a, b) = nums[0] to nums[1]
        if (a == 0 || a == 10 || a == 127 || a >= 224) return false
        if (a == 100 && b in 64..127) return false // CGNAT
        if (a == 169 && b == 254) return false // link-local
        if (a == 172 && b in 16..31) return false
        if (a == 192 && b == 168) return false
        if (a == 192 && b == 0) return false // IETF special registry
        if (a == 198 && b in 18..19) return false // benchmarking
        if (a == 198 && b == 51) return false // TEST-NET-2
        if (a == 203 && b == 0) return false // TEST-NET-3
        return true
    }

    /** Comma-separated public IPv4s, validated and deduped (max 4). */
    internal fun publicIpList(raw: String): List<String> =
        raw.split(',').map { it.trim() }
            .filter { isPublicIpv4(it) }
            .distinct()
            .take(4)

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
        if (text.length > 262_144) return null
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
        // A manifest dated far in the future is a replay/clock trick,
        // and an effectively-immortal one defeats expiry entirely:
        // the signed validity window is capped at about a year.
        if (manifest.issuedAt > nowMs + 24 * 60 * 60_000L) return null
        if (manifest.expiresAt - manifest.issuedAt > 400L * 24 * 60 * 60_000L) return null
        // Bounded shape: a signed list is trusted for content, not
        // for making the bootstrap fetch hundreds of URLs.
        if (manifest.sources.isEmpty() || manifest.sources.size > 32) return null
        if (manifest.manifestMirrors.size > 16 || manifest.snis.size > 16) return null
        if (manifest.sources.any {
                it.name.length > 80 || it.urls.isEmpty() || it.urls.size > 8
            }
        ) {
            return null
        }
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
        /** Bootstrap hostname -> comma-separated public IPv4s captured
         *  while resolution worked, so a later DNS outage can still
         *  dial a mirror by IP with its real SNI/Host. */
        val bootstrapIps: Map<String, String> = emptyMap(),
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

    private fun vaultKey(forceNew: Boolean = false): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (forceNew) runCatching { keyStore.deleteEntry(VAULT_KEY_ALIAS) }
        if (!forceNew) {
            (keyStore.getEntry(VAULT_KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)
                ?.let { return it.secretKey }
        }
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
     *  config credentials, so it never sits in plaintext JSON. A key
     *  invalidated by a lock-screen change can never decrypt the old
     *  vault again; recreating it once lets a fresh prepare succeed
     *  instead of failing silently forever. */
    private fun encryptVault(plain: ByteArray): ByteArray =
        runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, vaultKey())
            cipher.iv + cipher.doFinal(plain)
        }.getOrElse { failure ->
            // Only an invalidated key justifies recreation: any other
            // failure must not destroy a still-readable old vault.
            val invalidated = generateSequence(failure) { it.cause }
                .any {
                    it.javaClass.name.contains("KeyPermanentlyInvalidated") ||
                        it is java.security.InvalidKeyException
                }
            if (!invalidated) throw failure
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, vaultKey(forceNew = true))
            cipher.iv + cipher.doFinal(plain)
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
     * What makes two emergency candidates the same attempt. Wider than
     * [Profile.identityKey], which does not cover the transport shape:
     * a MASQUE h2 and h3 twin (or two openers, two uTLS fingerprints)
     * are genuinely different routes on a filtered line, and deduping
     * them away throws away exactly the diversity this path needs.
     */
    internal fun candidateKey(profile: Profile): String {
        val material = profile.copy(
            id = "", name = "", favorite = false,
            createdAt = 0, subscriptionId = "",
        ).toString()
        return java.security.MessageDigest.getInstance("SHA-256")
            .digest(material.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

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
        }.distinctBy { candidateKey(it) }
        fun score(profile: Profile): Long {
            var value = 0L
            if (profile.id == activeProfileId) value -= 6_000
            if (profile.favorite) value -= 3_000
            val verdict = health[profile.id]
            value += when {
                verdict == null -> 4_000
                verdict.reachable && verdict.isFresh(nowMs) ->
                    (verdict.latencyMs ?: 2_000).coerceAtMost(3_000)
                // Stale-but-once-reachable still beats never-measured;
                // a fresh DEAD verdict is real evidence against, and
                // must outweigh the favourite/active bonuses above.
                verdict.reachable -> 3_500
                verdict.isFresh(nowMs) -> 12_000
                else -> 5_000
            }
            return value
        }
        val families = usable.groupBy { familyKey(it) }
            .values
            .map { family -> family.sortedBy { score(it) } }
            .sortedBy { family -> family.firstOrNull()?.let { score(it) } ?: Long.MAX_VALUE }
        val out = mutableListOf<Profile>()
        val perHost = mutableMapOf<String, Int>()
        val perEndpoint = mutableMapOf<String, Int>()
        var round = 0
        while (out.size < limit) {
            var added = false
            for (family in families) {
                if (out.size >= limit) break
                val candidate = family.getOrNull(round) ?: continue
                if (candidate.method.xrayFamily) {
                    val host = candidate.xrayAddress.trim().lowercase(Locale.US)
                    val endpoint = "$host:${candidate.xrayPort}"
                    if ((perHost[host] ?: 0) >= 4) continue
                    if ((perEndpoint[endpoint] ?: 0) >= 2) continue
                    perHost[host] = (perHost[host] ?: 0) + 1
                    perEndpoint[endpoint] = (perEndpoint[endpoint] ?: 0) + 1
                }
                out += candidate
                added = true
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
     * Strips the parts of a profile an emergency route must not carry:
     * direct-routing rules and free-form extra args can send traffic
     * out of the real interface or rebind the probe ports, and
     * Zero Trust secrets do not belong on other methods. A profile
     * that needed stripping gets a fresh id, so the proven winner is
     * the sanitized shape that actually ran - never the original
     * profile silently connected in its place. Pure for unit tests.
     */
    internal fun sanitizeForEmergency(profile: Profile): Profile {
        val clean = profile.copy(
            routeDirect = "",
            routeBlock = "",
            extraArgs = "",
            tlsAdvanced = "",
            chainProfileId = "",
            upstreamProxy = "",
            handshakeVia = "",
            peer = "",
            h2Peer = "",
            goolPeer = "",
            wgPeer = "",
            apiAddress = "",
            apiSni = "",
            apiHost = "",
            httpProxyPort = 0,
            torHttpPort = 0,
            psiphonHttpPort = 0,
            zeroTrustTeam = if (profile.method == Method.ZERO_TRUST) profile.zeroTrustTeam else "",
            zeroTrustAccessEmail = if (profile.method == Method.ZERO_TRUST) profile.zeroTrustAccessEmail else "",
            zeroTrustAccessToken = if (profile.method == Method.ZERO_TRUST) profile.zeroTrustAccessToken else "",
            zeroTrustClientId = if (profile.method == Method.ZERO_TRUST) profile.zeroTrustClientId else "",
            zeroTrustClientSecret = if (profile.method == Method.ZERO_TRUST) profile.zeroTrustClientSecret else "",
            zeroTrustGateway = profile.method == Method.ZERO_TRUST && profile.zeroTrustGateway,
        )
        return if (clean == profile) {
            profile
        } else {
            clean.copy(id = UUID.randomUUID().toString(), subscriptionId = "")
        }
    }

    /**
     * Merges a fresh pick into the previous vault. An empty pick
     * (every config deleted, or none usable) never destroys a vault
     * that still holds routes; IP fallbacks survive a refresh whose
     * DNS could not re-resolve them, as long as the profile and its
     * hostname are unchanged, and only public addresses are kept.
     * Pure for unit tests.
     */
    internal fun mergeVault(
        previous: Vault?,
        picked: List<Profile>,
        resolvedFallbacks: Map<String, String>,
        nowMs: Long,
    ): Vault? {
        if (picked.isEmpty()) return previous?.takeIf { it.profiles.isNotEmpty() }
        val previousById = previous?.profiles?.associateBy { it.id } ?: emptyMap()
        val fallbacks = mutableMapOf<String, String>()
        val cleanPicked = picked.map { sanitizeForEmergency(it) }
        for ((profile, clean) in picked.zip(cleanPicked)) {
            val resolved = resolvedFallbacks[profile.id]
            val kept = when {
                !resolved.isNullOrBlank() &&
                    publicIpList(resolved).isNotEmpty() ->
                    publicIpList(resolved).joinToString(",")
                else -> previous?.ipFallbacks?.get(profile.id)?.takeIf { ip ->
                    publicIpList(ip).isNotEmpty() &&
                        previousById[profile.id]?.xrayAddress?.trim() ==
                        profile.xrayAddress.trim()
                }?.let { publicIpList(it).joinToString(",") }
            }
            if (!kept.isNullOrBlank()) fallbacks[clean.id] = kept
        }
        return Vault(
            createdAt = nowMs,
            expiresAt = nowMs + VAULT_TTL_MS,
            profiles = cleanPicked,
            ipFallbacks = fallbacks,
            manifestEnvelope = previous?.manifestEnvelope ?: "",
            bootstrapIps = previous?.bootstrapIps ?: emptyMap(),
        )
    }

    /** Whether a healthy moment should refresh the vault snapshot:
     *  missing, stale, or older than a week. Pure for unit tests. */
    internal fun vaultNeedsRefresh(info: VaultInfo, nowMs: Long): Boolean =
        !info.exists || !info.fresh ||
            nowMs - info.createdAt > 7L * 24 * 60 * 60_000L

    /**
     * Prepares (or refreshes) the offline vault from the configs already
     * on the device. Resolves Xray hostnames now, while DNS is healthy,
     * so the emergency run can dial by IP when DNS is the thing that
     * broke. While a tunnel is expected the app process rides the
     * underlay, so direct resolution would leak config hostnames to
     * the local resolver: it is skipped and previous fallbacks are
     * preserved instead. Returns the stored vault info - the old
     * vault's, honestly, when nothing could be written.
     */
    suspend fun prepareVault(context: Context): VaultInfo = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val picked = selectVaultProfiles(
            ConnectionManager.profiles.profiles.value,
            ProfileTester.health.value,
            ConnectionManager.settings.settings.value.activeProfileId,
        )
        val previous = loadVault(app)
        val tunnelExpected = ConnectionManager.state.value in setOf(
            ConnectionState.CONNECTING, ConnectionState.CONNECTED,
            ConnectionState.DISCONNECTING,
        )
        val resolved = mutableMapOf<String, String>()
        if (!tunnelExpected) {
            val gate = Semaphore(8)
            coroutineScope {
                picked.map { profile ->
                    async {
                        if (!profile.method.xrayFamily) return@async
                        val host = profile.xrayAddress.trim()
                        if (host.isBlank() || parseIpv4(host) != null) return@async
                        gate.withPermit {
                            val ips = withTimeoutOrNull(2_500) {
                                runCatching {
                                    InetAddress.getAllByName(host)
                                        .filter { it.address.size == 4 }
                                        .mapNotNull { it.hostAddress }
                                        .filter { isPublicIpv4(it) }
                                        .distinct()
                                        .take(4)
                                }.getOrDefault(emptyList())
                            } ?: emptyList()
                            if (ips.isNotEmpty()) {
                                synchronized(resolved) {
                                    resolved[profile.id] = ips.joinToString(",")
                                }
                            }
                        }
                    }
                }.awaitAll()
            }
        }
        var vault = mergeVault(previous, picked, resolved, System.currentTimeMillis())
        if (vault != null && !tunnelExpected) {
            // Capture bootstrap mirror addresses while DNS works.
            // Disconnected only: resolving these names directly
            // while a tunnel is expected would leak them locally.
            val cachedManifest = previous?.manifestEnvelope
                ?.takeIf { it.isNotBlank() }?.let { verifyManifest(it) }
            val hosts = (
                MANIFEST_MIRRORS +
                    (cachedManifest?.manifestMirrors ?: emptyList()) +
                    (cachedManifest?.sources?.flatMap { it.urls } ?: emptyList())
                ).mapNotNull { runCatching { URI(it).host }.getOrNull() }
                .map { it.lowercase(Locale.US) }
                .distinct()
                .take(24)
            val captured = vault.bootstrapIps.toMutableMap()
            val gate = Semaphore(8)
            coroutineScope {
                hosts.map { host ->
                    async {
                        gate.withPermit {
                            val ips = withTimeoutOrNull(2_500) {
                                runCatching {
                                    InetAddress.getAllByName(host)
                                        .filter { it.address.size == 4 }
                                        .mapNotNull { it.hostAddress }
                                        .filter { isPublicIpv4(it) }
                                        .distinct()
                                        .take(4)
                                }.getOrDefault(emptyList())
                            } ?: emptyList()
                            if (ips.isNotEmpty()) {
                                synchronized(captured) {
                                    captured[host] = ips.joinToString(",")
                                }
                            }
                        }
                    }
                }.awaitAll()
            }
            if (captured != vault.bootstrapIps) {
                vault = vault.copy(bootstrapIps = captured)
            }
        }
        if (vault != null && vault !== previous) {
            val written = runCatching {
                AtomicFile.writeBytes(
                    File(app.filesDir, VAULT_FILE),
                    encryptVault(json.encodeToString(vault).toByteArray(Charsets.UTF_8)),
                )
            }.getOrDefault(false)
            if (!written) {
                AetherProcess.append("[-] emergency: vault refresh could not be written")
            }
        }
        val info = vaultInfo(app)
        _state.update { it.copy(vault = info) }
        info
    }

    fun loadVault(context: Context): Vault? {
        val file = File(context.applicationContext.filesDir, VAULT_FILE)
        // The atomic writer keeps a .bak of the previous vault; a torn
        // or corrupt main file must fall back to it, not to nothing.
        for (candidate in listOf(file, AtomicFile.backupOf(file))) {
            val vault = runCatching {
                if (!candidate.isFile) return@runCatching null
                val plain = decryptVault(candidate.readBytes())
                    ?: return@runCatching null
                json.decodeFromString<Vault>(String(plain, Charsets.UTF_8))
            }.getOrNull()
            if (vault != null) return vault
        }
        return null
    }

    fun vaultInfo(context: Context): VaultInfo {
        val vault = loadVault(context) ?: return VaultInfo()
        return VaultInfo(
            // A manifest-only vault is bootstrap cache, not a prepared
            // route vault; it must not read as "ready".
            exists = vault.profiles.isNotEmpty(),
            fresh = vault.profiles.isNotEmpty() && vault.isFresh(),
            profileCount = vault.profiles.size,
            createdAt = vault.createdAt,
            expiresAt = vault.expiresAt,
        )
    }

    fun deleteVault(context: Context) {
        val dir = context.applicationContext.filesDir
        // Main, backup and temp alike: deleting the vault must not
        // leave its credentials behind in the .bak copy.
        listOf(
            File(dir, VAULT_FILE),
            AtomicFile.backupOf(File(dir, VAULT_FILE)),
            File(dir, "$VAULT_FILE.tmp"),
        ).forEach { runCatching { it.delete() } }
        _state.update { it.copy(vault = VaultInfo()) }
    }

    @Synchronized
    private fun storeManifestInVault(context: Context, envelopeText: String) {
        val app = context.applicationContext
        val manifest = verifyManifest(envelopeText) ?: return
        val existing = loadVault(app)
        if (existing?.manifestEnvelope == envelopeText) return
        // Anti-rollback: a mirror replaying an older signed manifest
        // must not replace a newer verified one already cached.
        val cachedManifest = existing?.manifestEnvelope
            ?.takeIf { it.isNotBlank() }?.let { verifyManifest(it) }
        if (cachedManifest != null && manifest.issuedAt < cachedManifest.issuedAt) {
            return
        }
        // Cache the verified manifest even before any vault is
        // prepared, so a later offline run still has bootstrap
        // sources. An existing vault keeps its own profile expiry:
        // a fresh manifest must not make stale routes look fresh.
        val vault = existing?.copy(manifestEnvelope = envelopeText) ?: Vault(
            createdAt = System.currentTimeMillis(),
            expiresAt = manifest.expiresAt,
            manifestEnvelope = envelopeText,
        )
        runCatching {
            AtomicFile.writeBytes(
                File(app.filesDir, VAULT_FILE),
                encryptVault(
                    json.encodeToString(vault).toByteArray(Charsets.UTF_8),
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

    /** One measured underlay path. A probe is only "ok" when the
     *  far end answered in the protocol named - a bare UDP send or
     *  a TCP connect to a different port never proves QUIC/443. */
    enum class ProbeKind {
        SYSTEM_DNS,
        UDP_DNS_53,
        TCP_80,
        TCP_443,
        TCP_53,
        TCP_853,
        TLS_443,
        DOH_443,
        DOT_853,
        TCP_IPV6_443,
    }

    data class ProbeResult(
        val kind: ProbeKind,
        val ok: Boolean,
        val detail: String = "",
    )

    /** Destination network a UDP measurement was aimed at. This is
     *  provider-level evidence, not a claim that every ASN prefix or
     *  every host of that provider behaves the same. */
    enum class UdpProvider { CLOUDFLARE, GOOGLE, HETZNER, OTHER, UNKNOWN }

    enum class UdpProbeState {
        /** A valid DNS/STUN response came back from the target. */
        ANSWERED,

        /** ICMP port-unreachable came back: the packet reached a
         *  host/network that refused that port. That is evidence the
         *  path was not silently dropped, not proof a service is
         *  listening there. */
        REACHED,

        /** Nothing came back before the deadline. */
        NO_ANSWER,

        /** The probe itself could not run (for example the STUN
         *  hostname did not resolve), so it proves nothing. */
        INCONCLUSIVE,
    }

    data class UdpProbeResult(
        val provider: UdpProvider,
        val host: String,
        val port: Int,
        val protocol: String,
        val state: UdpProbeState,
        val latencyMs: Long = -1,
    ) {
        val usable: Boolean
            get() = state == UdpProbeState.ANSWERED ||
                state == UdpProbeState.REACHED
    }

    data class UdpProbeTarget(
        val provider: UdpProvider,
        val host: String,
        val port: Int,
    )

    data class Diagnosis(
        val outage: Outage = Outage.UNKNOWN,
        val networkValidated: Boolean = false,
        val captivePortal: Boolean = false,
        val dnsOk: Boolean = false,
        val tcpOk: Boolean = false,
        val udpOk: Boolean = false,
        val measured: Boolean = false,
        val probes: List<ProbeResult> = emptyList(),
        val udpProbes: List<UdpProbeResult> = emptyList(),
        /** TCP ports that accepted a connection, per provider,
         *  from the exhaustive scan. Empty until it finds any. */
        val tcpOpenPorts: Map<UdpProvider, List<Int>> = emptyMap(),
        val portScanComplete: Boolean = false,
    ) {
        fun probeOk(kind: ProbeKind): Boolean? =
            probes.firstOrNull { it.kind == kind }?.ok

        /** Best measured state for one provider/port. An answered
         *  hostname probe beats a reached literal-IP probe. */
        fun udpState(provider: UdpProvider, port: Int): UdpProbeState? =
            udpProbes.filter { it.provider == provider && it.port == port }
                .minByOrNull { it.state.ordinal }?.state

        fun udpUsablePorts(provider: UdpProvider): Set<Int> =
            udpProbes.filter { it.provider == provider && it.usable }
                .map { it.port }.toSet()

        fun udpProviderAnswered(provider: UdpProvider): Boolean =
            udpProbes.any {
                it.provider == provider &&
                    it.state == UdpProbeState.ANSWERED
            }

        fun udpProviderUsable(provider: UdpProvider): Boolean =
            udpProbes.any { it.provider == provider && it.usable }

        fun udpProviderMeasuredDead(provider: UdpProvider): Boolean {
            val rows = udpProbes.filter {
                it.provider == provider &&
                    it.state != UdpProbeState.INCONCLUSIVE
            }
            return rows.isNotEmpty() && rows.none { it.usable }
        }
    }

    /** Pure classification, unit-tested. TCP dead but UDP answering
     *  is a filtered line with a UDP path open (gool/WG country), not
     *  "no foreign route" - the strategy must not write those off. */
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
        tcpOk || udpOk -> Outage.FILTERED
        else -> Outage.NO_FOREIGN_ROUTE
    }

    /**
     * Measured underlay diagnosis. Runs only inside an explicit
     * emergency run, after any live session is paused, so the probes
     * measure the real line. This is a curated matrix, not a port
     * scan: system DNS, UDP DNS/53, TCP 80/443/53/853 to literal
     * public resolvers, a verified TLS handshake on 443, a real DoH
     * query by IP, a real DoT query on 853, and TCP/443 over IPv6.
     * In parallel, a UDP matrix measures Cloudflare, Google,
     * Hetzner and another public network separately on 53, 443,
     * 3478, 19302 and sampled Steam-range ports 27000, 27015,
     * 27100 and 27200, plus the real Cloudflare/Google/Mozilla
     * STUN hostnames. Filtering in Iran is destination- and
     * port-selective, so one UDP DNS result must not speak for
     * every provider or range. Each result names exactly what
     * answered; an ICMP refusal is only "reached", and
     * QUIC/UDP-443 is not claimed from any of these - only a real
     * MASQUE/Hysteria2 candidate carrying traffic proves that
     * path. No identifier is sent.
     */
    private suspend fun diagnose(context: Context): Diagnosis =
        withContext(Dispatchers.IO) {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE)
                as? ConnectivityManager
            val underlays = cm?.allNetworks?.mapNotNull { network ->
                cm.getNetworkCapabilities(network)?.takeIf { caps ->
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                        !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                }
            } ?: emptyList()
            val hasNetwork = underlays.isNotEmpty()
            val validated = underlays.any {
                it.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }
            val captive = !validated && underlays.any {
                it.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
            }
            coroutineScope {
                suspend fun probe(
                    kind: ProbeKind,
                    detail: String,
                    block: suspend () -> Boolean,
                ): ProbeResult {
                    val ok = withTimeoutOrNull(4_500) {
                        runCatching { block() }.getOrDefault(false)
                    } == true
                    return ProbeResult(kind, ok, detail)
                }

                val jobs = listOf(
                    async {
                        probe(ProbeKind.SYSTEM_DNS, "cdn.jsdelivr.net") {
                            listOf("cdn.jsdelivr.net", "raw.githubusercontent.com")
                                .any { host ->
                                    withTimeoutOrNull(3_000) {
                                        runCatching {
                                            InetAddress.getAllByName(host)
                                                .any { it.address.size == 4 }
                                        }.getOrDefault(false)
                                    } == true
                                }
                        }
                    },
                    // Filled from the provider/port UDP matrix below,
                    // so the summary chip and the detailed rows are
                    // the same measurement, never two different ones.
                    async { ProbeResult(ProbeKind.UDP_DNS_53, false, "matrix") },
                    async {
                        probe(ProbeKind.TCP_80, "1.1.1.1:80") {
                            tcpConnects("1.1.1.1", 80) || tcpConnects("8.8.8.8", 80)
                        }
                    },
                    async {
                        probe(ProbeKind.TCP_443, "1.1.1.1:443") {
                            tcpConnects("1.1.1.1", 443) || tcpConnects("9.9.9.9", 443) ||
                                tcpConnects("8.8.8.8", 443)
                        }
                    },
                    async {
                        probe(ProbeKind.TCP_53, "1.1.1.1:53") {
                            tcpConnects("1.1.1.1", 53) || tcpConnects("8.8.8.8", 53)
                        }
                    },
                    async {
                        probe(ProbeKind.TCP_853, "1.1.1.1:853") {
                            tcpConnects("1.1.1.1", 853) || tcpConnects("9.9.9.9", 853) ||
                                tcpConnects("8.8.8.8", 853)
                        }
                    },
                    async {
                        probe(ProbeKind.TLS_443, "cloudflare-dns.com") {
                            tlsHandshakeWorks("1.1.1.1", "cloudflare-dns.com") ||
                                tlsHandshakeWorks("8.8.8.8", "dns.google")
                        }
                    },
                    async {
                        probe(ProbeKind.DOH_443, "1.1.1.1/dns-query") {
                            dohQueryWorks("cloudflare.com", maxEndpoints = 2, connectMs = 1_200, readMs = 1_800) != null
                        }
                    },
                    async {
                        probe(ProbeKind.DOT_853, "1.1.1.1:853") {
                            dotQueryWorks()
                        }
                    },
                    async {
                        probe(ProbeKind.TCP_IPV6_443, "[2606:4700:4700::1111]:443") {
                            tcpConnects("2606:4700:4700::1111", 443) ||
                                tcpConnects("2001:4860:4860::8888", 443) ||
                                tcpConnects("2620:fe::fe", 443)
                        }
                    },
                )
                val udpJobs = udpProbeTargets().map { target ->
                    async { udpProbe(target) }
                }
                val measuredProbes = jobs.awaitAll()
                val udpProbes = udpJobs.awaitAll()
                // UDP summary = any valid DNS answer on UDP/53 in
                // the matrix. STUN answers count for udpOk below
                // (UDP is alive) but are not relabelled as DNS.
                val udpDnsOk = udpProbes.any {
                    it.port == 53 && it.state == UdpProbeState.ANSWERED
                }
                val probes = measuredProbes.map {
                    if (it.kind == ProbeKind.UDP_DNS_53) {
                        it.copy(ok = udpDnsOk, detail = "53")
                    } else {
                        it
                    }
                }
                fun ok(kind: ProbeKind) =
                    probes.firstOrNull { it.kind == kind }?.ok == true
                val dnsOk = ok(ProbeKind.SYSTEM_DNS)
                val udpOk = udpProbes.any {
                    it.state == UdpProbeState.ANSWERED
                }
                val tcpOk = ok(ProbeKind.TCP_443) || ok(ProbeKind.TCP_80) ||
                    ok(ProbeKind.TCP_53) || ok(ProbeKind.TCP_853) ||
                    ok(ProbeKind.TLS_443) || ok(ProbeKind.DOH_443) ||
                    ok(ProbeKind.DOT_853) || ok(ProbeKind.TCP_IPV6_443)
                val diagnosis = Diagnosis(
                    outage = classify(
                        hasNetwork, validated, captive, dnsOk, tcpOk, udpOk,
                    ),
                    networkValidated = validated,
                    captivePortal = captive,
                    dnsOk = dnsOk,
                    tcpOk = tcpOk,
                    udpOk = udpOk,
                    measured = true,
                    probes = probes,
                    udpProbes = udpProbes,
                )
                AetherProcess.append(
                    "[*] emergency diagnosis: " + probes.joinToString(" ") {
                        "${it.kind.name}=${if (it.ok) "ok" else "no"}"
                    },
                )
                AetherProcess.append(
                    "[*] emergency UDP matrix: " +
                        UdpProvider.entries
                            .filter { it != UdpProvider.UNKNOWN }
                            .joinToString(" ") { provider ->
                                provider.name + "[" + udpProbes
                                    .filter { it.provider == provider }
                                    .groupBy { it.port }
                                    .entries.sortedBy { it.key }
                                    .joinToString(",") { (port, rows) ->
                                        val best = rows.minBy { it.state.ordinal }
                                        "$port=${best.state.name.lowercase(Locale.US)}"
                                    } + "]"
                            },
                )
                diagnosis
            }
        }

    private fun tcpConnects(ip: String, port: Int): Boolean = runCatching {
        Socket().use { socket ->
            socket.connect(
                InetSocketAddress(InetAddress.getByName(ip), port),
                2_500,
            )
            true
        }
    }.getOrDefault(false)

    /** Verified TLS handshake to a literal IP with the resolver's
     *  real SNI/hostname - distinguishes "TCP open" from "TLS/SNI
     *  filtered", which a bare connect cannot. */
    private fun tlsHandshakeWorks(ip: String, sni: String): Boolean = runCatching {
        openTlsSocket(ip, 443, sni, 1_500, 1_500).use { true }
    }.getOrDefault(false)

    private fun openTlsSocket(
        ip: String,
        port: Int,
        sni: String,
        connectMs: Int,
        readMs: Int,
    ): SSLSocket {
        val raw = Socket()
        try {
            raw.tcpNoDelay = true
            raw.connect(InetSocketAddress(InetAddress.getByName(ip), port), connectMs)
            raw.soTimeout = readMs
            val ssl = (SSLSocketFactory.getDefault() as SSLSocketFactory)
                .createSocket(raw, sni, port, true) as SSLSocket
            ssl.soTimeout = readMs
            ssl.sslParameters = SSLParameters().apply {
                serverNames = listOf(SNIHostName(sni))
                applicationProtocols = arrayOf("http/1.1")
            }
            ssl.startHandshake()
            val verified = HttpsURLConnection.getDefaultHostnameVerifier()
                .verify(sni, ssl.session)
            if (!verified) throw IllegalStateException("TLS hostname mismatch")
            return ssl
        } catch (t: Throwable) {
            runCatching { raw.close() }
            throw t
        }
    }

    /** One real DNS query over UDP to a public resolver. The answer
     *  must come from that resolver and be a real response (QR set,
     *  rcode 0, at least one answer) - any stray datagram with a
     *  matching txid proves nothing about the UDP path. */
    private fun udpDnsWorks(resolver: String): Boolean = runCatching {
        val txid = (System.nanoTime() and 0xFFFF).toInt()
        val query = buildDnsQuery("cloudflare.com", txid)
        DatagramSocket().use { socket ->
            socket.soTimeout = 2_000
            val target = InetSocketAddress(InetAddress.getByName(resolver), 53)
            socket.send(DatagramPacket(query, query.size, target))
            val buffer = ByteArray(512)
            val packet = DatagramPacket(buffer, buffer.size)
            socket.receive(packet)
            packet.address?.hostAddress == resolver && packet.port == 53 &&
                isValidDnsResponse(buffer, packet.length, txid)
        }
    }.getOrDefault(false)

    /**
     * Curated UDP matrix: four destination networks x the ports
     * that change a routing decision. 27000/27100/27200 sample the
     * Steam range the channel report named and 27015 is its
     * well-known port; sampling three points is not a scan of all
     * 201 ports and the UI says so. Literal IPs keep the matrix
     * working when DNS is dead; the three real STUN hostnames are
     * added because their anycast addresses are not the resolver
     * IPs and only they can return a valid STUN answer.
     * Pure for unit tests.
     */
    internal fun udpProbeTargets(): List<UdpProbeTarget> {
        val hosts = listOf(
            UdpProvider.CLOUDFLARE to "1.1.1.1",
            UdpProvider.GOOGLE to "8.8.8.8",
            // ns1.your-server.de, a Hetzner-operated nameserver.
            UdpProvider.HETZNER to "213.133.98.98",
            UdpProvider.OTHER to "9.9.9.9",
        )
        val ports = listOf(53, 443, 3478, 19302, 27000, 27015, 27100, 27200)
        return hosts.flatMap { (provider, host) ->
            ports.map { port -> UdpProbeTarget(provider, host, port) }
        } + listOf(
            UdpProbeTarget(UdpProvider.CLOUDFLARE, "stun.cloudflare.com", 3478),
            UdpProbeTarget(UdpProvider.CLOUDFLARE, "turn.cloudflare.com", 443),
            UdpProbeTarget(UdpProvider.GOOGLE, "stun.l.google.com", 19302),
            UdpProbeTarget(UdpProvider.OTHER, "stun.services.mozilla.com", 3478),
        )
    }

    /**
     * One UDP measurement. Port 53 carries a real DNS query, every
     * other port a real STUN Binding request, so a service that
     * actually listens there can answer in protocol. A connected
     * socket surfaces ICMP port-unreachable as
     * [PortUnreachableException]: that is recorded as REACHED,
     * never as "open". Silence is NO_ANSWER - filtered, dropped by
     * the host, or no service; UDP cannot distinguish those.
     */
    private fun udpProbe(
        target: UdpProbeTarget,
        timeoutMs: Long = 1_600,
    ): UdpProbeResult {
        val protocol = if (target.port == 53) "DNS" else "STUN"
        val started = System.nanoTime()
        fun result(state: UdpProbeState) = UdpProbeResult(
            provider = target.provider,
            host = target.host,
            port = target.port,
            protocol = protocol,
            state = state,
            latencyMs = (System.nanoTime() - started) / 1_000_000,
        )
        val address = runCatching {
            InetAddress.getByName(target.host)
        }.getOrNull() ?: return result(UdpProbeState.INCONCLUSIVE)
        val txid = (System.nanoTime() and 0xFFFF).toInt()
        val stunTx = ByteArray(12).also { bytes ->
            var seed = System.nanoTime() xor
                (target.host.hashCode().toLong() shl 17) xor
                target.port.toLong()
            for (i in bytes.indices) {
                seed = seed * 6364136223846793005L + 1442695040888963407L
                bytes[i] = (seed ushr 33).toByte()
            }
        }
        val payload = if (target.port == 53) {
            buildDnsQuery("cloudflare.com", txid)
        } else {
            buildStunBindingRequest(stunTx)
        }
        return runCatching {
            DatagramSocket().use { socket ->
                socket.connect(InetSocketAddress(address, target.port))
                val deadline = System.currentTimeMillis() + timeoutMs
                var sends = 0
                while (true) {
                    if (sends < if (timeoutMs > 800) 2 else 1) {
                        socket.send(DatagramPacket(payload, payload.size))
                        sends++
                    }
                    val remaining = deadline - System.currentTimeMillis()
                    if (remaining <= 0) return@use result(UdpProbeState.NO_ANSWER)
                    socket.soTimeout = minOf(remaining, 700L).toInt()
                        .coerceAtLeast(50)
                    val buffer = ByteArray(1024)
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                    } catch (e: SocketTimeoutException) {
                        continue
                    }
                    val fromTarget = packet.address == address &&
                        packet.port == target.port
                    val valid = fromTarget && if (target.port == 53) {
                        isValidDnsResponse(buffer, packet.length, txid)
                    } else {
                        isValidStunResponse(buffer, packet.length, stunTx)
                    }
                    if (valid) return@use result(UdpProbeState.ANSWERED)
                    // A stray or spoofed datagram proves nothing;
                    // keep waiting for the real answer or deadline.
                }
                @Suppress("UNREACHABLE_CODE")
                result(UdpProbeState.NO_ANSWER)
            }
        }.getOrElse { error ->
            if (error is PortUnreachableException) {
                result(UdpProbeState.REACHED)
            } else {
                result(UdpProbeState.NO_ANSWER)
            }
        }
    }

    /** RFC 8489 Binding request: type, length 0, magic cookie,
     *  96-bit transaction id. Pure for unit tests. */
    internal fun buildStunBindingRequest(tx: ByteArray): ByteArray {
        require(tx.size == 12)
        val out = ByteArray(20)
        out[0] = 0x00; out[1] = 0x01 // Binding request
        out[2] = 0x00; out[3] = 0x00 // no attributes
        out[4] = 0x21; out[5] = 0x12; out[6] = 0xA4.toByte(); out[7] = 0x42
        tx.copyInto(out, destinationOffset = 8)
        return out
    }

    /** Binding success response (0x0101) with our cookie and
     *  transaction id. Pure for unit tests. */
    internal fun isValidStunResponse(
        buffer: ByteArray,
        length: Int,
        tx: ByteArray,
    ): Boolean {
        if (length < 20 || tx.size != 12) return false
        if (buffer[0] != 0x01.toByte() || buffer[1] != 0x01.toByte()) {
            return false
        }
        val cookie = listOf(0x21, 0x12, 0xA4, 0x42)
        if (cookie.indices.any { buffer[4 + it] != cookie[it].toByte() }) {
            return false
        }
        return tx.indices.all { buffer[8 + it] == tx[it] }
    }

    /** Pure DNS-response shape check, unit-tested. */
    internal fun isValidDnsResponse(
        buffer: ByteArray,
        length: Int,
        txid: Int,
    ): Boolean {
        if (length < 12 || buffer.size < 12) return false
        val id = ((buffer[0].toInt() and 0xFF) shl 8) or (buffer[1].toInt() and 0xFF)
        if (id != txid) return false
        val flags = ((buffer[2].toInt() and 0xFF) shl 8) or (buffer[3].toInt() and 0xFF)
        if (flags and 0x8000 == 0) return false // QR: must be a response
        if (flags and 0x000F != 0) return false // rcode must be NOERROR
        val answers = ((buffer[6].toInt() and 0xFF) shl 8) or (buffer[7].toInt() and 0xFF)
        return answers > 0
    }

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

    /**
     * Parses A answers from a DNS response, following compression
     * pointers. Pure for unit tests. Only public IPv4 answers are
     * returned - a poisoned answer must never aim bootstrap or a
     * config at the LAN.
     */
    internal fun parseDnsAAnswers(
        buffer: ByteArray,
        length: Int,
        txid: Int,
    ): List<String> {
        if (!isValidDnsResponse(buffer, length, txid)) return emptyList()
        fun u16(offset: Int): Int? =
            if (offset + 1 < length) {
                ((buffer[offset].toInt() and 0xFF) shl 8) or
                    (buffer[offset + 1].toInt() and 0xFF)
            } else {
                null
            }
        fun skipName(start: Int): Int? {
            var offset = start
            var jumps = 0
            while (offset < length) {
                val len = buffer[offset].toInt() and 0xFF
                when {
                    len == 0 -> return offset + 1
                    len and 0xC0 == 0xC0 -> {
                        if (offset + 1 >= length || jumps > 8) return null
                        // A pointer ends the name at this position.
                        return offset + 2
                    }
                    len and 0xC0 != 0 -> return null
                    else -> offset += 1 + len
                }
                jumps++
                if (jumps > 64) return null
            }
            return null
        }
        val questions = u16(4) ?: return emptyList()
        val answers = u16(6) ?: return emptyList()
        var offset = 12
        repeat(questions) {
            offset = skipName(offset) ?: return emptyList()
            offset += 4
            if (offset > length) return emptyList()
        }
        val out = mutableListOf<String>()
        repeat(answers) {
            offset = skipName(offset) ?: return out
            val type = u16(offset) ?: return out
            val rdLength = u16(offset + 8) ?: return out
            val rdata = offset + 10
            if (rdata + rdLength > length) return out
            if (type == 1 && rdLength == 4) {
                val ip = (0 until 4).joinToString(".") {
                    (buffer[rdata + it].toInt() and 0xFF).toString()
                }
                if (isPublicIpv4(ip)) out += ip
            }
            offset = rdata + rdLength
        }
        return out.distinct().take(4)
    }

    private data class DohEndpoint(val ip: String, val sni: String)

    private val DOH_ENDPOINTS = listOf(
        DohEndpoint("1.1.1.1", "cloudflare-dns.com"),
        DohEndpoint("8.8.8.8", "dns.google"),
        DohEndpoint("9.9.9.9", "dns.quad9.net"),
    )

    /**
     * Real DoH query dialled by literal IP with the resolver's SNI,
     * so it works when system DNS is dead or poisoned. Returns the
     * public A answers, or null when no endpoint answered validly.
     */
    private fun dohQueryWorks(
        host: String,
        maxEndpoints: Int = DOH_ENDPOINTS.size,
        connectMs: Int = 2_500,
        readMs: Int = 3_500,
    ): List<String>? {
        if (!ConfigBuilder.isHostname(host)) return null
        for (endpoint in DOH_ENDPOINTS.take(maxEndpoints)) {
            val answers = runCatching {
                val txid = (System.nanoTime() and 0xFFFF).toInt()
                val query = buildDnsQuery(host, txid)
                openTlsSocket(endpoint.ip, 443, endpoint.sni, connectMs, readMs).use { ssl ->
                    val request = "POST /dns-query HTTP/1.1\r\n" +
                        "Host: ${endpoint.sni}\r\n" +
                        "Content-Type: application/dns-message\r\n" +
                        "Accept: application/dns-message\r\n" +
                        "Content-Length: ${query.size}\r\n" +
                        "Connection: close\r\n\r\n"
                    ssl.outputStream.apply {
                        write(request.toByteArray(Charsets.US_ASCII))
                        write(query)
                        flush()
                    }
                    val input = BufferedInputStream(ssl.inputStream)
                    val status = readAsciiLine(input) ?: return@use null
                    val code = status.split(' ').getOrNull(1)?.toIntOrNull()
                    if (code !in 200..299) return@use null
                    val headers = readHttpHeaders(input)
                    val body = when {
                        headers["transfer-encoding"]?.contains("chunked", true) == true ->
                            readChunkedBody(input)
                        headers["content-length"]?.toLongOrNull() != null ->
                            readExactlyBody(
                                input,
                                headers.getValue("content-length").toLong(),
                            )
                        else -> readCappedBody(input, 65_536)
                    }
                    parseDnsAAnswers(body, body.size, txid)
                        .takeIf { it.isNotEmpty() }
                }
            }.getOrNull()
            if (!answers.isNullOrEmpty()) return answers
        }
        return null
    }

    /** Real DoT query on TCP/853 with verified TLS. */
    private fun dotQueryWorks(): Boolean {
        for (endpoint in DOH_ENDPOINTS) {
            val ok = runCatching {
                val txid = (System.nanoTime() and 0xFFFF).toInt()
                val query = buildDnsQuery("cloudflare.com", txid)
                openTlsSocket(endpoint.ip, 853, endpoint.sni, 1_200, 1_800).use { ssl ->
                    ssl.outputStream.apply {
                        write((query.size shr 8) and 0xFF)
                        write(query.size and 0xFF)
                        write(query)
                        flush()
                    }
                    val input = ssl.inputStream
                    val hi = input.read()
                    val lo = input.read()
                    if (hi < 0 || lo < 0) return@use false
                    val size = (hi shl 8) or lo
                    if (size !in 12..4096) return@use false
                    val body = readExactlyBody(input, size.toLong())
                    parseDnsAAnswers(body, body.size, txid).isNotEmpty()
                }
            }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    private fun readAsciiLine(input: InputStream): String? {
        val buf = ByteArrayOutputStream()
        while (buf.size() < 8192) {
            val b = input.read()
            if (b < 0) {
                return if (buf.size() == 0) null
                else buf.toString("US-ASCII").trimEnd('\r')
            }
            if (b == '\n'.code) return buf.toString("US-ASCII").trimEnd('\r')
            buf.write(b)
        }
        throw IllegalStateException("response line too long")
    }

    private fun readHttpHeaders(input: InputStream): Map<String, String> {
        val headers = mutableMapOf<String, String>()
        while (true) {
            val line = readAsciiLine(input) ?: break
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) {
                headers[line.substring(0, colon).trim().lowercase(Locale.US)] =
                    line.substring(colon + 1).trim()
            }
            if (headers.size > 100) break
        }
        return headers
    }

    private fun readExactlyBody(input: InputStream, count: Long): ByteArray {
        if (count < 0 || count > 8L * 1024 * 1024) {
            throw IllegalStateException("body too large")
        }
        val out = ByteArrayOutputStream(count.toInt().coerceAtLeast(0))
        val buffer = ByteArray(16 * 1024)
        var remaining = count
        while (remaining > 0) {
            val n = input.read(
                buffer, 0, minOf(buffer.size.toLong(), remaining).toInt(),
            )
            if (n < 0) throw IllegalStateException("truncated body")
            out.write(buffer, 0, n)
            remaining -= n
        }
        return out.toByteArray()
    }

    private fun readCappedBody(input: InputStream, cap: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > cap) throw IllegalStateException("body too large")
        }
        return out.toByteArray()
    }

    private fun readChunkedBody(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        while (true) {
            val sizeLine = readAsciiLine(input)
                ?: throw IllegalStateException("truncated chunk")
            val size = sizeLine.substringBefore(';').trim().toIntOrNull(16)
                ?: throw IllegalStateException("bad chunk size")
            if (size == 0) {
                while (true) {
                    val trailer = readAsciiLine(input)
                    if (trailer.isNullOrEmpty()) break
                }
                break
            }
            out.write(readExactlyBody(input, size.toLong()))
            if (out.size() > 8 * 1024 * 1024) {
                throw IllegalStateException("body too large")
            }
            readAsciiLine(input)
        }
        return out.toByteArray()
    }

    // ------------------------------------------------------- port scan --

    /**
     * Every port 1..65535, useful ones first: the ports configs
     * actually use, the Steam range, common VPN/game/media ports,
     * then the rest ascending. No cap - prioritisation only
     * decides what is measured first while the race runs.
     * Pure for unit tests.
     */
    internal fun prioritizedPorts(): List<Int> {
        val priority = listOf(
            443, 80, 53, 853, 3478, 19302, 27015, 8443, 2053, 2083,
            2087, 2096, 8080, 8880, 5222, 5223, 5228, 5060, 5061,
            1194, 51820, 4500, 500, 1701, 1723, 1812, 123, 161,
            162, 514, 3479, 5349, 19303, 19304, 19305, 8000, 8001,
            9000, 9443, 10443, 11443, 12443, 14443, 16443, 18443,
            20443, 22443, 24443, 26443, 28443, 30443, 32443, 34443,
            36443, 38443, 40443, 42443, 44443, 46443, 48443, 50443,
            52443, 54443, 56443, 58443, 60443, 62443, 64443,
        ) + (27000..27200).toList() + (1024..2047).toList()
        val unique = priority.distinct()
        val seen = unique.toSet()
        return unique + (1..65535).filter { it !in seen }
    }

    private data class ScanTarget(
        val provider: UdpProvider,
        val host: String,
        val address: InetAddress,
    )

    /**
     * Exhaustive TCP+UDP scan of every port against one host per
     * provider network, running beside the race so connecting
     * never waits for it. Safeguards: a hard probe-rate cap
     * (lower on battery saver / thermal pressure), adaptive
     * concurrency and timeouts, small batches, and cancellation
     * that closes in-flight sockets by abandoning the batch.
     * Findings merge into the live diagnosis, so later race
     * passes rank and adapt by measured open ports.
     */
    private suspend fun runPortScan(app: Context, base: Diagnosis) {
        val targets = listOf(
            UdpProvider.CLOUDFLARE to "1.1.1.1",
            UdpProvider.GOOGLE to "8.8.8.8",
            UdpProvider.HETZNER to "213.133.98.98",
            UdpProvider.OTHER to "9.9.9.9",
        ).mapNotNull { (provider, host) ->
            runCatching { InetAddress.getByName(host) }.getOrNull()
                ?.let { ScanTarget(provider, host, it) }
        }
        if (targets.isEmpty()) return
        val ports = prioritizedPorts()
        val total = ports.size.toLong() * targets.size * 2
        var scanned = 0L
        val tcpOpen = mutableMapOf<UdpProvider, MutableList<Int>>()
        val udpFound = mutableListOf<UdpProbeResult>()
        var concurrency = 64
        var tcpTimeoutMs = 350
        val startedAt = System.currentTimeMillis()
        _state.update {
            it.copy(
                portScan = PortScanProgress(
                    phase = PortScanPhase.RUNNING,
                    total = total,
                ),
            )
        }
        try {
            for (batch in ports.chunked(128)) {
                val batchStarted = System.currentTimeMillis()
                BatteryGuard.refresh(app)
                val throttled = BatteryGuard.active.value ||
                    thermalThrottled(app)
                val rateCap = if (throttled) 500 else 1600
                if (throttled) concurrency = minOf(concurrency, 32)
                val probesInBatch = batch.size * targets.size * 2
                coroutineScope {
                    val semaphore = Semaphore(concurrency)
                    val tcpJobs = batch.flatMap { port ->
                        targets.map { target ->
                            async(Dispatchers.IO) {
                                semaphore.withPermit {
                                    if (tcpConnectsTo(
                                            target.address, port,
                                            tcpTimeoutMs,
                                        )
                                    ) {
                                        target.provider to port
                                    } else {
                                        null
                                    }
                                }
                            }
                        }
                    }
                    val udpJobs = batch.flatMap { port ->
                        targets.map { target ->
                            async(Dispatchers.IO) {
                                semaphore.withPermit {
                                    udpProbe(
                                        UdpProbeTarget(
                                            target.provider,
                                            target.host,
                                            port,
                                        ),
                                        timeoutMs = 500,
                                    )
                                }
                            }
                        }
                    }
                    tcpJobs.awaitAll().filterNotNull().forEach {
                        (provider, port) ->
                        tcpOpen.getOrPut(provider) { mutableListOf() }
                            .add(port)
                    }
                    udpFound += udpJobs.awaitAll()
                        .filter { it.usable }
                }
                scanned += probesInBatch
                // Adapt: batches that finish fast with answers can
                // widen; slow batches narrow and shorten timeouts
                // so dead ranges do not stall the scan.
                val elapsed = System.currentTimeMillis() - batchStarted
                concurrency = when {
                    throttled -> 32
                    elapsed < 400 -> minOf(128, concurrency + 16)
                    elapsed > 1_500 -> maxOf(32, concurrency - 16)
                    else -> concurrency
                }
                tcpTimeoutMs = when {
                    elapsed > 1_500 -> maxOf(200, tcpTimeoutMs - 50)
                    elapsed < 400 -> minOf(600, tcpTimeoutMs + 50)
                    else -> tcpTimeoutMs
                }
                val merged = mergeScanFindings(
                    base, tcpOpen, udpFound,
                    complete = scanned >= total,
                )
                latestDiagnosis = merged
                val rate = if (elapsed > 0) {
                    (probesInBatch * 1000 / elapsed).toInt()
                } else {
                    rateCap
                }
                _state.update { state ->
                    state.copy(
                        diagnosis = merged,
                        portScan = PortScanProgress(
                            phase = PortScanPhase.RUNNING,
                            scanned = scanned,
                            total = total,
                            tcpOpenCount = tcpOpen.values
                                .sumOf { it.size },
                            udpAnsweredCount = udpFound.count {
                                it.state == UdpProbeState.ANSWERED
                            },
                            udpReachedCount = udpFound.count {
                                it.state == UdpProbeState.REACHED
                            },
                            ratePerSec = minOf(rate, rateCap),
                            throttled = throttled,
                        ),
                    )
                }
                // Rate pacing: never exceed the cap even when the
                // network answers instantly.
                val minBatchMs = probesInBatch * 1000L / rateCap
                val spent = System.currentTimeMillis() - batchStarted
                if (spent < minBatchMs) delay(minBatchMs - spent)
            }
            val merged = mergeScanFindings(
                base, tcpOpen, udpFound, complete = true,
            )
            latestDiagnosis = merged
            _state.update { state ->
                state.copy(
                    diagnosis = merged,
                    portScan = state.portScan.copy(
                        phase = PortScanPhase.DONE,
                        scanned = total,
                        throttled = false,
                    ),
                )
            }
            AetherProcess.append(
                "[*] emergency port scan done in " +
                    "${(System.currentTimeMillis() - startedAt) / 1000}s: " +
                    "tcpOpen=${tcpOpen.values.sumOf { it.size }} " +
                    "udpAnswered=${udpFound.count {
                        it.state == UdpProbeState.ANSWERED
                    }} udpReached=${udpFound.count {
                        it.state == UdpProbeState.REACHED
                    }}",
            )
        } catch (e: CancellationException) {
            _state.update { state ->
                if (state.portScan.phase == PortScanPhase.RUNNING) {
                    state.copy(
                        portScan = state.portScan.copy(
                            phase = PortScanPhase.CANCELLED,
                        ),
                    )
                } else {
                    state
                }
            }
            throw e
        }
    }

    private fun mergeScanFindings(
        base: Diagnosis,
        tcpOpen: Map<UdpProvider, List<Int>>,
        udpFound: List<UdpProbeResult>,
        complete: Boolean,
    ): Diagnosis {
        val byKey = base.udpProbes.associateBy {
            Triple(it.provider, it.host, it.port)
        }.toMutableMap()
        udpFound.forEach {
            byKey[Triple(it.provider, it.host, it.port)] = it
        }
        return base.copy(
            udpProbes = byKey.values.toList(),
            tcpOpenPorts = tcpOpen.mapValues { it.value.sorted() },
            portScanComplete = complete,
            udpOk = base.udpOk || udpFound.any {
                it.state == UdpProbeState.ANSWERED
            },
        )
    }

    private fun thermalThrottled(context: Context): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 29) return false
        val pm = context.getSystemService(Context.POWER_SERVICE)
            as? android.os.PowerManager ?: return false
        return runCatching {
            pm.currentThermalStatus >=
                android.os.PowerManager.THERMAL_STATUS_SEVERE
        }.getOrDefault(false)
    }

    private fun tcpConnectsTo(
        address: InetAddress,
        port: Int,
        timeoutMs: Int,
    ): Boolean = runCatching {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(address, port), timeoutMs)
            true
        }
    }.getOrDefault(false)


    // ------------------------------------------------------------ candidates --

    enum class Origin { VAULT, EXISTING, MIRROR, AETHER_LADDER, IP_FALLBACK }

    data class EmergencyCandidate(
        val profile: Profile,
        val origin: Origin,
        val expectedCountry: String = "",
        val preserveIdentity: Boolean = true,
        /** Extra rank from evidence: TCP pre-screen, stale vault,
         *  source order. Negative is better. */
        val score: Int = 0,
    )

    /**
     * IP-fallback clone: dial the address captured while DNS was
     * healthy, keep the original hostname as SNI/Host so TLS and the
     * CDN still see the right name. Pure for unit tests.
     */
    fun ipFallbackClone(profile: Profile, ip: String): Profile {
        val host = profile.xrayAddress.trim()
        return sanitizeForEmergency(
            profile.copy(
                id = UUID.randomUUID().toString(),
                name = profile.name.ifBlank { profile.method.methodLabel } + " · IP",
                xrayAddress = ip,
                xraySni = profile.xraySni.ifBlank { host },
                xrayHost = profile.xrayHost.ifBlank { host },
                favorite = false,
                subscriptionId = "",
            ),
        )
    }

    internal fun needsUdp(profile: Profile): Boolean = when (profile.method) {
        Method.HYSTERIA2, Method.WG, Method.GOOL, Method.GOOL_CLASSIC -> true
        Method.MASQUE, Method.MIM, Method.TOR, Method.PSIPHON,
        Method.TOR_REVERSE, Method.PSIPHON_REVERSE,
        Method.ZERO_TRUST -> !profile.h2
        // Tor-only and Psiphon-only are TCP-carried on their main port.
        Method.TOR_ONLY, Method.PSIPHON_ONLY,
        Method.VLESS, Method.TROJAN, Method.VMESS, Method.SS -> false
    }

    /** Slow-bootstrapping families: they must start in the first wave,
     *  in parallel with fast candidates, or their minutes-long
     *  bootstrap only begins after every fast wave has already failed. */
    internal fun isSlowStarter(profile: Profile): Boolean =
        profile.method in setOf(
            Method.TOR, Method.TOR_ONLY, Method.TOR_REVERSE,
            Method.PSIPHON, Method.PSIPHON_ONLY, Method.PSIPHON_REVERSE,
        )

    /** Auxiliary proxy port a probe binds, if any (hard wave clash). */
    private fun auxPort(profile: Profile): Int = when (profile.method) {
        Method.TOR -> AetherArgs.TOR_PROXY_PORT
        Method.PSIPHON -> AetherArgs.PSIPHON_PROXY_PORT
        else -> 0
    }

    /**
     * Which destination network a profile dials, as far as can be
     * known offline. Aether-family methods ride Cloudflare WARP.
     * Xray destinations are classified by hostname and by the
     * providers' well-known published prefixes; Hetzner has no
     * official range feed, so its list is the large announced
     * blocks and a miss stays UNKNOWN rather than guessing. This
     * only orders candidates - the race still decides by real
     * traffic. Pure for unit tests.
     */
    internal fun providerForProfile(profile: Profile): UdpProvider =
        when (profile.method) {
            Method.MASQUE, Method.MIM, Method.GOOL, Method.GOOL_CLASSIC,
            Method.WG, Method.ZERO_TRUST -> UdpProvider.CLOUDFLARE
            Method.TOR, Method.TOR_ONLY, Method.TOR_REVERSE,
            Method.PSIPHON, Method.PSIPHON_ONLY,
            Method.PSIPHON_REVERSE -> UdpProvider.UNKNOWN
            else -> classifyDestination(
                listOf(profile.xrayAddress, profile.xraySni, profile.xrayHost)
                    .joinToString(" "),
            )
        }

    private fun ipv4ToLong(host: String): Long? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        var value = 0L
        for (part in parts) {
            val n = part.toIntOrNull() ?: return null
            if (n !in 0..255) return null
            value = (value shl 8) or n.toLong()
        }
        return value
    }

    internal fun classifyDestination(raw: String): UdpProvider {
        val text = raw.trim().lowercase(Locale.US)
        if (text.isEmpty()) return UdpProvider.UNKNOWN
        if ("cloudflare" in text || "warp" in text) {
            return UdpProvider.CLOUDFLARE
        }
        if ("google" in text || "gstatic" in text || "youtube" in text) {
            return UdpProvider.GOOGLE
        }
        if ("hetzner" in text || "your-server.de" in text ||
            "clients.your-server" in text
        ) {
            return UdpProvider.HETZNER
        }
        val ip = text.split(' ', ',', ';')
            .firstNotNullOfOrNull { ipv4ToLong(it.trim().trim('[', ']')) }
            ?: return UdpProvider.UNKNOWN
        fun inCidr(base: String, bits: Int): Boolean {
            val network = ipv4ToLong(base) ?: return false
            val mask = if (bits == 0) 0L else
                (0xFFFFFFFFL shl (32 - bits)) and 0xFFFFFFFFL
            return (ip and mask) == (network and mask)
        }
        // Cloudflare's published edge ranges (cloudflare.com/ips).
        val cloudflare = listOf(
            "173.245.48.0" to 20, "103.21.244.0" to 22,
            "103.22.200.0" to 22, "103.31.4.0" to 22,
            "141.101.64.0" to 18, "108.162.192.0" to 18,
            "190.93.240.0" to 20, "188.114.96.0" to 20,
            "197.234.240.0" to 22, "198.41.128.0" to 17,
            "162.158.0.0" to 15, "104.16.0.0" to 13,
            "104.24.0.0" to 14, "172.64.0.0" to 13,
            "131.0.72.0" to 22, "1.1.1.0" to 24, "1.0.0.0" to 24,
        )
        if (cloudflare.any { (base, bits) -> inCidr(base, bits) }) {
            return UdpProvider.CLOUDFLARE
        }
        val google = listOf(
            "8.8.8.0" to 24, "8.8.4.0" to 24, "74.125.0.0" to 16,
            "142.250.0.0" to 15, "172.217.0.0" to 16,
            "216.58.192.0" to 19, "173.194.0.0" to 16,
        )
        if (google.any { (base, bits) -> inCidr(base, bits) }) {
            return UdpProvider.GOOGLE
        }
        // Large Hetzner AS24940 blocks. Deliberately conservative:
        // a wrong "Hetzner" label would rank by the wrong matrix
        // row, while UNKNOWN simply gets no provider adjustment.
        val hetzner = listOf(
            "5.9.0.0" to 16, "88.99.0.0" to 16, "95.216.0.0" to 15,
            "116.202.0.0" to 16, "128.140.0.0" to 17,
            "135.181.0.0" to 16, "142.132.0.0" to 15,
            "157.90.0.0" to 16, "159.69.0.0" to 16,
            "162.55.0.0" to 16, "167.235.0.0" to 16,
            "168.119.0.0" to 16, "176.9.0.0" to 16,
            "178.63.0.0" to 16, "188.40.0.0" to 16,
            "195.201.0.0" to 16, "213.133.96.0" to 19,
            "49.12.0.0" to 16, "65.108.0.0" to 16,
            "65.109.0.0" to 16, "78.46.0.0" to 15,
            "138.201.0.0" to 16, "144.76.0.0" to 16,
            "148.251.0.0" to 16, "157.180.0.0" to 16,
            "159.195.0.0" to 16, "167.233.0.0" to 16,
            "176.28.0.0" to 15, "180.235.0.0" to 16,
            "185.12.0.0" to 16, "188.34.0.0" to 15,
            "213.239.192.0" to 18,
        )
        if (hetzner.any { (base, bits) -> inCidr(base, bits) }) {
            return UdpProvider.HETZNER
        }
        return UdpProvider.OTHER
    }

    /** Port ranges inside a Hysteria2 hopping spec. Pure. */
    internal fun portSpecRanges(spec: String): List<IntRange> =
        XrayConfig.normalizePortSpec(spec)
            .split(',')
            .filter { it.isNotEmpty() }
            .mapNotNull { part ->
                if ('-' in part) {
                    val lo = part.substringBefore('-').toIntOrNull()
                    val hi = part.substringAfter('-').toIntOrNull()
                    if (lo != null && hi != null && lo <= hi) lo..hi else null
                } else {
                    part.toIntOrNull()?.let { it..it }
                }
            }

    /**
     * Use the measured matrix where the protocol/server allows:
     * a Hysteria2 server that already hops over a range may be
     * narrowed to the part of ITS OWN range that measured usable
     * (27015 first, then the sampled Steam range, then any usable
     * sampled port). A fixed-port config is never moved to a port
     * its server does not listen on, and MASQUE/WireGuard endpoint
     * ports belong to the core scan, not to us. Pure for tests.
     */
    internal fun adaptCandidateForUdp(
        candidate: EmergencyCandidate,
        diagnosis: Diagnosis,
    ): EmergencyCandidate {
        val profile = candidate.profile
        if (profile.method != Method.HYSTERIA2 ||
            diagnosis.udpProbes.isEmpty()
        ) {
            return candidate
        }
        val ranges = portSpecRanges(profile.xrayPorts)
        if (ranges.isEmpty()) return candidate
        val provider = providerForProfile(profile)
        val usable = diagnosis.udpUsablePorts(provider)
            .ifEmpty {
                if (provider == UdpProvider.UNKNOWN ||
                    provider == UdpProvider.OTHER
                ) {
                    diagnosis.udpProbes.filter { it.usable }
                        .map { it.port }.toSet()
                } else {
                    emptySet()
                }
            }
        if (usable.isEmpty()) return candidate
        fun inHop(port: Int) = ranges.any { port in it }
        val adapted = when {
            27015 in usable && inHop(27015) ->
                profile.copy(xrayPort = 27015, xrayPorts = "")
            usable.any { it in 27000..27200 } &&
                ranges.any { it.first <= 27200 && it.last >= 27000 } -> {
                val lo = maxOf(27000, ranges.minOf { it.first })
                val hi = minOf(27200, ranges.maxOf { it.last })
                // Only narrow when the whole Steam window lies
                // inside one server range; a hop set that merely
                // touches the window keeps its original shape.
                if (ranges.any { lo >= it.first && hi <= it.last } && lo < hi) {
                    profile.copy(xrayPort = lo, xrayPorts = "$lo-$hi")
                } else {
                    profile
                }
            }
            else -> {
                val inside = usable.filter { inHop(it) }.sorted()
                when {
                    inside.size == 1 ->
                        profile.copy(xrayPort = inside.first(), xrayPorts = "")
                    inside.size > 1 -> profile.copy(
                        xrayPort = inside.first(),
                        xrayPorts = inside.joinToString(","),
                    )
                    else -> profile
                }
            }
        }
        return if (adapted == profile) candidate
        else candidate.copy(profile = adapted)
    }

    /** UDP matrix contribution to a candidate's rank. Negative is
     *  better. Pure for unit tests. */
    internal fun udpRankAdjustment(
        profile: Profile,
        diagnosis: Diagnosis,
    ): Int {
        if (!needsUdp(profile) || diagnosis.udpProbes.isEmpty()) return 0
        val provider = providerForProfile(profile)
        val anyUsable = diagnosis.udpProbes.any { it.usable }
        var value = 0
        // Exact destination port, where the profile has one.
        val exactPort = when (profile.method) {
            Method.HYSTERIA2 -> profile.xrayPort
            Method.MASQUE, Method.MIM, Method.ZERO_TRUST ->
                if (profile.h2) null else 443
            else -> null
        }
        if (exactPort != null && provider != UdpProvider.UNKNOWN) {
            when (diagnosis.udpState(provider, exactPort)) {
                UdpProbeState.ANSWERED -> value -= 35
                UdpProbeState.REACHED -> value -= 18
                UdpProbeState.NO_ANSWER -> if (anyUsable) value += 30
                else -> Unit
            }
        }
        // Hopping range evidence beats a single-port guess.
        if (profile.method == Method.HYSTERIA2) {
            val ranges = portSpecRanges(profile.xrayPorts)
            val usable = diagnosis.udpUsablePorts(provider)
            val steamUsable = usable.any { it in 27000..27200 }
            val hopSteam = ranges.any {
                it.first <= 27200 && it.last >= 27000
            }
            when {
                steamUsable && hopSteam -> value -= 34
                usable.any { port -> ranges.any { port in it } } ->
                    value -= 26
                profile.xrayPort in 27000..27200 && steamUsable ->
                    value -= 30
                ranges.isNotEmpty() && anyUsable &&
                    usable.none { port -> ranges.any { port in it } } ->
                    value += 16
            }
        }
        // Provider-level evidence: a provider that answered
        // somewhere is a better UDP bet than one silent everywhere
        // while others answered - the exact pattern in the report
        // (Cloudflare/Google/Hetzner cut, other destinations open).
        if (provider != UdpProvider.UNKNOWN) {
            when {
                diagnosis.udpProviderAnswered(provider) -> value -= 12
                diagnosis.udpProviderUsable(provider) -> value -= 6
                diagnosis.udpProviderMeasuredDead(provider) &&
                    diagnosis.udpProbes.any {
                        it.provider != provider && it.usable
                    } -> value += 22
            }
        }
        return value
    }

    internal fun candidateRank(
        candidate: EmergencyCandidate,
        outage: Outage,
        diagnosis: Diagnosis = Diagnosis(outage = outage),
    ): Int {
        var value = when (candidate.origin) {
            Origin.VAULT -> 0
            Origin.IP_FALLBACK -> 2
            Origin.EXISTING -> 6
            Origin.AETHER_LADDER -> 10
            Origin.MIRROR -> 14
        } + candidate.score
        val profile = candidate.profile
        when (outage) {
            Outage.UDP_DOWN -> {
                // Only UDP DNS/53 measured dead. QUIC/443 and other
                // UDP ports may still answer, so UDP routes are
                // deprioritised, not buried: TCP first, Hysteria2
                // and MASQUE-H3 still race in the rolling pool.
                if (needsUdp(profile)) {
                    value += if (profile.method == Method.HYSTERIA2) 28 else 38
                }
                if (profile.h2) value -= 10
            }
            Outage.DNS_DOWN -> {
                if (candidate.origin == Origin.IP_FALLBACK) value -= 30
                if (profile.method.xrayFamily &&
                    parseIpv4(profile.xrayAddress.trim()) == null
                ) {
                    value += if (diagnosis.probeOk(ProbeKind.DOH_443) == true) 18 else 35
                }
                if (!profile.method.xrayFamily) value -= 5
            }
            Outage.NO_NETWORK, Outage.NO_FOREIGN_ROUTE -> {
                if (isSlowStarter(profile)) value -= 10
                if (candidate.origin == Origin.MIRROR) value += 10
            }
            else -> if (profile.h2) value -= 5
        }
        if (diagnosis.measured) {
            // Port evidence: a config on a port that measured open
            // beats one on a port that measured shut. The server
            // port is the config's own - ports are never invented.
            if (profile.method.xrayFamily) {
                val port = profile.xrayPort
                val tcp443 = diagnosis.probeOk(ProbeKind.TCP_443)
                when {
                    port == 80 && diagnosis.probeOk(ProbeKind.TCP_80) == true &&
                        tcp443 == false -> value -= 28
                    port == 853 && diagnosis.probeOk(ProbeKind.TCP_853) == true &&
                        tcp443 == false -> value -= 28
                    port == 53 && diagnosis.probeOk(ProbeKind.TCP_53) == true &&
                        tcp443 == false -> value -= 18
                    port == 443 && tcp443 == false -> value += 28
                    port in setOf(8443, 2053, 2083, 2087, 2096) &&
                        tcp443 == false -> value -= 8
                }
                if (profile.method == Method.HYSTERIA2 &&
                    XrayConfig.normalizePortSpec(profile.xrayPorts).isNotEmpty()
                ) {
                    value -= 10
                }
                if (profile.xraySecurity == XraySecurity.NONE) value += 6
                if (profile.xrayInsecure) value += 6
                // TLS/SNI evidence: bare TCP open but verified TLS
                // shut suggests SNI filtering. REALITY camouflage
                // and plain transports get a relative lift; ordinary
                // TLS transports are deprioritised, not dropped.
                if (diagnosis.probeOk(ProbeKind.TCP_443) == true &&
                    diagnosis.probeOk(ProbeKind.TLS_443) == false
                ) {
                    when {
                        profile.xraySecurity == XraySecurity.REALITY -> value -= 8
                        profile.xraySecurity == XraySecurity.NONE -> value -= 4
                        profile.xrayTransport in setOf(
                            XrayTransport.WS, XrayTransport.XHTTP,
                            XrayTransport.HTTPUPGRADE, XrayTransport.GRPC,
                        ) -> value += 12
                        else -> value += 8
                    }
                }
            }
            val ipv6 = diagnosis.probeOk(ProbeKind.TCP_IPV6_443)
            if (ipv6 == false && profile.ipVersion == IpVersion.V6) value += 35
            if (ipv6 == true && profile.ipVersion != IpVersion.V4) value -= 5
            if (diagnosis.probeOk(ProbeKind.DOH_443) == true &&
                candidate.origin == Origin.MIRROR
            ) {
                value -= 4
            }
            value += udpRankAdjustment(profile, diagnosis)
            if (profile.method.xrayFamily &&
                !needsUdp(profile)
            ) {
                val provider = providerForProfile(profile)
                val open = diagnosis.tcpOpenPorts[provider].orEmpty()
                when {
                    profile.xrayPort in open -> value -= 30
                    diagnosis.portScanComplete &&
                        provider != UdpProvider.UNKNOWN &&
                        open.isNotEmpty() -> value += 18
                }
            }
        }
        return value
    }

    /**
     * Orders candidates for the measured outage and packs them into
     * diverse waves of three. Packing is greedy with penalties rather
     * than hard family exclusion: a wave prefers different origins,
     * families, methods and server hosts, so one dead family, one
     * dead host or one stale source cannot fill a wave - and fresh
     * mirror/ladder candidates are reached in the first waves
     * instead of sitting behind fifteen vault entries. The first
     * wave reserves a slot for a slow starter (Tor/Psiphon) so its
     * bootstrap overlaps the fast attempts. The only hard rule is
     * the Tor/Psiphon auxiliary-port clash. Pure for unit tests.
     */
    fun buildWaves(
        candidates: List<EmergencyCandidate>,
        outage: Outage,
        maxWaves: Int = 6,
        diagnosis: Diagnosis = Diagnosis(outage = outage),
    ): List<List<EmergencyCandidate>> {
        // Dedupe after ranking, so the best-ranked copy of the same
        // route (fresh vault over mirror twin) is the one kept.
        val pool = candidates
            .map { adaptCandidateForUdp(it, diagnosis) }
            .sortedBy { candidateRank(it, outage, diagnosis) }
            .distinctBy { candidateKey(it.profile) }
            .toMutableList()
        val waves = mutableListOf<List<EmergencyCandidate>>()
        while (pool.isNotEmpty() && waves.size < maxWaves) {
            val wave = mutableListOf<EmergencyCandidate>()
            while (wave.size < 3 && pool.isNotEmpty()) {
                val reserveSlow = waves.isEmpty() && wave.size == 2 &&
                    wave.none { isSlowStarter(it.profile) } &&
                    pool.any { isSlowStarter(it.profile) }
                val pick = pool
                    .filter { candidate ->
                        auxPort(candidate.profile) == 0 ||
                            wave.none { auxPort(it.profile) == auxPort(candidate.profile) }
                    }
                    .filter { !reserveSlow || isSlowStarter(it.profile) }
                    .minByOrNull { candidate ->
                        var cost = candidateRank(candidate, outage, diagnosis)
                        for (other in wave) {
                            if (familyKey(other.profile) == familyKey(candidate.profile)) cost += 35
                            if (other.profile.method == candidate.profile.method) cost += 18
                            if (other.origin == candidate.origin) cost += 12
                            val host = candidate.profile.xrayAddress.trim().lowercase(Locale.US)
                            if (host.isNotEmpty() &&
                                host == other.profile.xrayAddress.trim().lowercase(Locale.US)
                            ) {
                                cost += 30
                            }
                        }
                        cost
                    } ?: break
                wave += pick
                pool.remove(pick)
            }
            if (wave.isEmpty()) break
            waves += wave
        }
        return waves
    }

    /**
     * Diverse rolling-race order: the wave packing flattened, so
     * the first three already span origins/families/hosts and hold
     * a slow starter, and every refill keeps that diversity instead
     * of draining one family. Pure for unit tests.
     */
    internal fun buildRaceOrder(
        candidates: List<EmergencyCandidate>,
        diagnosis: Diagnosis,
        maxCandidates: Int = 30,
    ): List<EmergencyCandidate> =
        buildWaves(
            candidates,
            diagnosis.outage,
            maxWaves = (maxCandidates + 2) / 3,
            diagnosis = diagnosis,
        ).flatten().take(maxCandidates)

    /**
     * How long one wave may run: the slowest candidate's own probe
     * budget plus confirming-trace and cleanup margin. A shorter
     * wave budget would kill Tor/Psiphon/Aether candidates before
     * the deadline their own probe was given. Pure for unit tests.
     */
    internal fun waveBudgetMs(wave: List<EmergencyCandidate>): Long =
        (wave.maxOfOrNull { ConfigBuilder.budgetSecs(it.profile) } ?: 60) * 1_000L + 25_000L

    /**
     * Folds TCP pre-screen results into candidate scores. A measured
     * answer is strong evidence the endpoint is reachable on this
     * line; no answer deprioritises but never drops the candidate
     * (a server may refuse a bare dial yet carry the real protocol,
     * and the screen itself can lose packets). Pure for unit tests.
     */
    internal fun applyTcpScreen(
        candidates: List<EmergencyCandidate>,
        rttByProfileId: Map<String, Long?>,
    ): List<EmergencyCandidate> = candidates.map { candidate ->
        if (candidate.profile.id !in rttByProfileId) {
            candidate
        } else {
            val rtt = rttByProfileId[candidate.profile.id]
            val delta = if (rtt != null) {
                -20 + (rtt / 100).toInt().coerceAtMost(15)
            } else {
                40
            }
            candidate.copy(score = candidate.score + delta)
        }
    }

    /**
     * Short parallel TCP dial to Xray endpoints on the underlay,
     * after diagnosis and before racing, so dead public configs do
     * not eat whole probe waves. This reveals the device IP to the
     * config server - the same dial the probe core itself is about
     * to make - and nothing else. Skipped when there is no network
     * to measure, for UDP-carried Hysteria2, and for hostnames when
     * DNS measured dead (the IP-fallback clones are dialled instead).
     */
    private suspend fun tcpScreen(
        candidates: List<EmergencyCandidate>,
        outage: Outage,
        diagnosis: Diagnosis = Diagnosis(outage = outage),
    ): List<EmergencyCandidate> {
        if (outage == Outage.NO_NETWORK || outage == Outage.NO_FOREIGN_ROUTE) {
            return candidates
        }
        val ranked = candidates
            .sortedBy { candidateRank(it, outage, diagnosis) }
            .filter { candidate ->
                val profile = candidate.profile
                profile.method.xrayFamily &&
                    profile.method != Method.HYSTERIA2 &&
                    profile.xrayPort in 1..65535 &&
                    profile.xrayAddress.isNotBlank() &&
                    (outage != Outage.DNS_DOWN ||
                        parseIpv4(profile.xrayAddress.trim()) != null)
            }
            .distinctBy { it.profile.id }
        val targets = (
            ranked.filter { it.origin == Origin.MIRROR }.take(30) +
                ranked.filter { it.origin == Origin.VAULT }.take(20) +
                ranked.filter { it.origin == Origin.EXISTING }.take(20) +
                ranked.filter { it.origin == Origin.IP_FALLBACK }.take(10) +
                ranked
            ).distinctBy { it.profile.id }.take(80)
        if (targets.isEmpty()) return candidates
        val results = mutableMapOf<String, Long?>()
        val gate = Semaphore(16)
        coroutineScope {
            targets.map { candidate ->
                async(Dispatchers.IO) {
                    gate.withPermit {
                        val profile = candidate.profile
                        val started = System.nanoTime()
                        val rtt = runCatching {
                            Socket().use { socket ->
                                socket.connect(
                                    InetSocketAddress(
                                        profile.xrayAddress.trim(),
                                        profile.xrayPort,
                                    ),
                                    2_500,
                                )
                                (System.nanoTime() - started) / 1_000_000
                            }
                        }.getOrNull()
                        synchronized(results) { results[profile.id] = rtt }
                    }
                }
            }.awaitAll()
        }
        val answered = results.values.count { it != null }
        AetherProcess.append(
            "[*] emergency: TCP pre-screen $answered/${results.size} endpoints answered",
        )
        return applyTcpScreen(candidates, results)
    }

    // ----------------------------------------------------------------- state --

    enum class Phase {
        IDLE, FETCHING_MANIFEST, DIAGNOSING, RACING, CONNECTING, SCANNING,
        SUCCEEDED, FAILED, CANCELLED,
    }

    enum class AttemptStatus { PENDING, RUNNING, PASSED, FAILED, SKIPPED }

    data class Attempt(
        val label: String,
        val origin: Origin,
        val status: AttemptStatus = AttemptStatus.PENDING,
        val exitCountry: String = "",
        /** Method/transport/port evidence, e.g. "VLESS · WS · TLS · 443". */
        val detail: String = "",
    )

    enum class PortScanPhase { IDLE, RUNNING, DONE, CANCELLED }

    data class PortScanProgress(
        val phase: PortScanPhase = PortScanPhase.IDLE,
        /** Probes finished (TCP + UDP, all providers). */
        val scanned: Long = 0,
        /** 65535 ports x 4 providers x TCP+UDP. */
        val total: Long = 65535L * 4 * 2,
        val tcpOpenCount: Int = 0,
        val udpAnsweredCount: Int = 0,
        val udpReachedCount: Int = 0,
        val ratePerSec: Int = 0,
        val throttled: Boolean = false,
    ) {
        val fraction: Float
            get() = if (total <= 0) 0f
            else (scanned.toFloat() / total).coerceIn(0f, 1f)
    }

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
        val portScan: PortScanProgress = PortScanProgress(),
    ) {
        val running: Boolean
            get() = phase in setOf(
                Phase.FETCHING_MANIFEST, Phase.DIAGNOSING,
                Phase.RACING, Phase.CONNECTING, Phase.SCANNING,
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
    private var scanJob: Job? = null

    @Volatile
    private var latestDiagnosis: Diagnosis = Diagnosis()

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
        // Kill probe cores now; a blocking trace fetch against a dead
        // SOCKS port returns at once instead of riding out its timeout.
        runCatching { ConfigBuilder.cancelProbeProcesses() }
        scanJob?.cancel()
        job?.cancel()
    }

    /** Stops only the exhaustive port scan; the race continues
     *  with whatever evidence was already measured. */
    fun cancelPortScan() {
        scanJob?.cancel()
        _state.update {
            it.copy(
                portScan = it.portScan.copy(
                    phase = PortScanPhase.CANCELLED,
                ),
            )
        }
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
        val runStartedAt = System.currentTimeMillis()
        val priorState = ConnectionManager.state.value
        val priorLive = priorState == ConnectionState.CONNECTED ||
            priorState == ConnectionState.CONNECTING
        val priorMode = ConnectionManager.activeMode
            ?: ConnectionManager.settings.settings.value.defaultMode
        val priorProfileId = ConnectionManager.settings.settings.value.activeProfileId
        var paused = false
        var superseded = false
        // A winner stored but not yet holding as a session: cancelled
        // or crashed runs must not leave it behind as junk/active.
        var pendingWinnerId: String? = null
        var pendingWinnerNew = false
        try {
            _state.value = EmergencyState(
                phase = Phase.FETCHING_MANIFEST,
                vault = vaultInfo(app),
            )
            ProfileTester.cancel()
            // A still-healthy tunnel is the moment to refresh a stale
            // vault snapshot, before it is needed offline.
            if (priorState == ConnectionState.CONNECTED &&
                vaultNeedsRefresh(_state.value.vault, System.currentTimeMillis())
            ) {
                try {
                    prepareVault(app)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                }
            }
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

            // 2) Pause the session that was live when the run started:
            // probe cores must not loop into the VPN or collide with
            // its auxiliary ports. A session the person started
            // themselves during bootstrap is theirs - never pause it.
            val nowState = ConnectionManager.state.value
            if (!priorLive && nowState != ConnectionState.DISCONNECTED &&
                priorState == ConnectionState.DISCONNECTED
            ) {
                superseded = true
            } else if (priorLive || nowState == ConnectionState.DISCONNECTING ||
                (priorState != ConnectionState.DISCONNECTED && Engines.running())
            ) {
                AetherProcess.append(
                    "[*] emergency: pausing the current session to race routes",
                )
                ProfileTester.cancel()
                paused = true
                ConnectionManager.disconnect(app)
                if (!waitDisconnected()) {
                    AetherProcess.append(
                        "[-] emergency: previous session did not stop; " +
                            "refusing to race probe cores against it",
                    )
                    settleFailure(app, priorLive, priorMode, priorProfileId, paused)
                    return
                }
            }
            if (superseded) {
                _state.update { it.copy(phase = Phase.FAILED, busy = true) }
                return
            }
            var manifestNow = manifest
            var mirrorNow = mirrorProfiles
            if (paused && (manifestNow == null || mirrorNow.isEmpty())) {
                // The first fetch rode a possibly zombie tunnel and
                // failed closed. Now the underlay is free: retry the
                // signed bootstrap directly / by IP before racing.
                val retry = fetchManifest(app)
                if (retry.first != null) {
                    manifestNow = retry.first
                    mirrorNow = fetchMirrorCandidates(app, retry.first!!)
                    _state.update {
                        it.copy(
                            manifestVerified = true,
                            manifestFromCache = retry.second,
                            mirrorCandidateCount = mirrorNow.size,
                        )
                    }
                }
            }

            // 3) Diagnose the underlay, then assemble diverse candidates
            // and pre-screen the Xray endpoints on the real line.
            _state.update { it.copy(phase = Phase.DIAGNOSING) }
            val diagnosis = diagnose(app)
            latestDiagnosis = diagnosis
            _state.update { it.copy(diagnosis = diagnosis) }
            // Exhaustive port scan beside the race: every port,
            // prioritised, rate/battery capped, cancellable on
            // its own. Findings merge into the live diagnosis and
            // re-rank later race passes.
            scanJob?.cancel()
            scanJob = scope.launch { runPortScan(app, diagnosis) }

            val assembled = assembleCandidates(app, manifestNow, mirrorNow, diagnosis)
            val candidates = tcpScreen(assembled, diagnosis.outage, diagnosis)
            // Rolling race over a diverse ordered pool. A line with
            // nothing measured reachable gets a shorter honest pool;
            // otherwise up to thirty routes actually race, refilling
            // each lane as soon as a candidate fails.
            val maxCandidates = when (diagnosis.outage) {
                Outage.NO_NETWORK, Outage.NO_FOREIGN_ROUTE -> 12
                else -> 30
            }
            val raceOrder = buildRaceOrder(candidates, diagnosis, maxCandidates)
            if (raceOrder.isEmpty()) {
                settleFailure(app, priorLive, priorMode, priorProfileId, paused)
                return
            }
            var attemptIndexById = raceOrder.mapIndexed { index, candidate ->
                candidate.profile.id to index
            }.toMap()
            _state.update {
                it.copy(
                    phase = Phase.RACING,
                    waveIndex = 0,
                    waveCount = raceOrder.size,
                    attempts = raceOrder.map { candidate ->
                        Attempt(
                            label = candidate.profile.name
                                .ifBlank { candidate.profile.method.methodLabel },
                            origin = candidate.origin,
                            detail = attemptDetail(candidate.profile),
                        )
                    },
                )
            }

            // 4) Rolling race. A winner must carry real traffic
            // twice to a foreign exit (ConfigBuilder's gate); there
            // is no guessed winner and no home-exit pass. A winner
            // whose real session then fails is cleaned up and the
            // remaining pool races again - candidates cancelled only
            // because that winner stopped the race are not failures.
            var remaining = raceOrder
            var scanSecondPassDone = false
            while (remaining.isNotEmpty() || !scanSecondPassDone) {
                if (remaining.isEmpty()) {
                    // First pool exhausted while the scan is still
                    // measuring: wait for the full matrix, then race
                    // once more ranked/adapted by every open port.
                    if (scanJob?.isActive == true) {
                        _state.update { it.copy(phase = Phase.SCANNING) }
                        scanJob?.join()
                    }
                    scanSecondPassDone = true
                    val full = latestDiagnosis
                    remaining = buildRaceOrder(
                        candidates, full, maxCandidates,
                    )
                    attemptIndexById = remaining.mapIndexed {
                        index, candidate ->
                        candidate.profile.id to index
                    }.toMap()
                    if (remaining.isEmpty()) break
                    _state.update {
                        it.copy(
                            phase = Phase.RACING,
                            waveIndex = 0,
                            waveCount = remaining.size,
                            attempts = remaining.map { candidate ->
                                Attempt(
                                    label = candidate.profile.name
                                        .ifBlank {
                                            candidate.profile.method
                                                .methodLabel
                                        },
                                    origin = candidate.origin,
                                    detail = attemptDetail(
                                        candidate.profile,
                                    ),
                                )
                            },
                        )
                    }
                    continue
                }
                // Re-rank what is left by scan findings so far.
                remaining = remaining
                    .map { adaptCandidateForUdp(it, latestDiagnosis) }
                    .sortedBy {
                        candidateRank(
                            it, latestDiagnosis.outage, latestDiagnosis,
                        )
                    }

                if (ConnectionManager.state.value != ConnectionState.DISCONNECTED) {
                    superseded = true
                    break
                }
                val elapsed = System.currentTimeMillis() - runStartedAt
                if (elapsed > RACE_DEADLINE_MS) {
                    AetherProcess.append(
                        "[-] emergency: overall deadline reached; stopping honestly",
                    )
                    markPendingSkipped()
                    break
                }
                val outcome = ConfigBuilder.raceRolling(
                    app,
                    remaining.map { candidate ->
                        ConfigBuilder.Candidate(
                            profile = candidate.profile,
                            expectedCountry = candidate.expectedCountry,
                            requireForeign = true,
                            preserveIdentity = candidate.preserveIdentity,
                        )
                    },
                    maxConcurrent = 3,
                    deadlineMs = RACE_DEADLINE_MS - elapsed,
                ) { candidate, status, exitCountry ->
                    val index = attemptIndexById[candidate.profile.id]
                    if (index != null) {
                        markOne(
                            index,
                            when (status) {
                                ConfigBuilder.Status.RUNNING -> AttemptStatus.RUNNING
                                ConfigBuilder.Status.PASSED -> AttemptStatus.PASSED
                                ConfigBuilder.Status.FAILED -> AttemptStatus.FAILED
                                ConfigBuilder.Status.PENDING -> AttemptStatus.PENDING
                            },
                            exitCountry,
                        )
                        _state.update { state ->
                            state.copy(
                                waveIndex = state.attempts.count {
                                    it.status == AttemptStatus.FAILED ||
                                        it.status == AttemptStatus.PASSED ||
                                        it.status == AttemptStatus.RUNNING
                                },
                            )
                        }
                    }
                }
                val winnerAttempt = outcome.winner
                if (winnerAttempt == null) {
                    markPendingSkipped()
                    remaining = emptyList()
                    continue
                }
                val winner = remaining.first {
                    it.profile.id == winnerAttempt.candidate.profile.id
                }
                val winnerIndex = attemptIndexById.getValue(winner.profile.id)
                // Cancelled racers return to waiting: they were not
                // proven dead, only stopped by the winner.
                outcome.cancelledIds.forEach { id ->
                    attemptIndexById[id]?.let { markOne(it, AttemptStatus.PENDING, "") }
                }
                _state.update { it.copy(phase = Phase.CONNECTING) }
                val (stored, newlyAdded) = storeWinner(winner.profile)
                pendingWinnerId = stored.id
                pendingWinnerNew = newlyAdded
                ConnectionManager.setActiveProfile(stored.id)
                AetherProcess.append(
                    "[+] emergency: ${stored.name} proven " +
                        "(exit ${winnerAttempt.exitCountry}) - connecting",
                )
                val started = ConnectionManager.connect(app, priorMode)
                val sessionExit = if (started && waitConnected()) {
                    verifySessionExit(winner.expectedCountry)
                } else {
                    null
                }
                if (sessionExit != null) {
                    pendingWinnerId = null
                    pendingWinnerNew = false
                    try {
                        prepareVault(app)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                    }
                    scanJob?.cancel()
                    _state.update {
                        it.copy(
                            phase = Phase.SUCCEEDED,
                            winnerName = stored.name,
                            exitCountry = sessionExit,
                        )
                    }
                    return
                }
                AetherProcess.append(
                    "[-] emergency: ${stored.name} did not hold as a real " +
                        "foreign-exit session; racing the remaining routes",
                )
                if (ConnectionManager.state.value != ConnectionState.DISCONNECTED) {
                    ConnectionManager.disconnect(app)
                    waitDisconnected()
                }
                if (newlyAdded) {
                    runCatching { ConnectionManager.profiles.delete(stored.id) }
                }
                pendingWinnerId = null
                pendingWinnerNew = false
                ConnectionManager.setActiveProfile(priorProfileId)
                markOne(winnerIndex, AttemptStatus.FAILED, "")
                remaining = remaining.filter { candidate ->
                    candidate.profile.id != winner.profile.id &&
                        candidate.profile.id !in outcome.failedIds
                }
                _state.update { it.copy(phase = Phase.RACING) }
            }
            scanJob?.cancel()
            if (superseded) {
                markPendingSkipped()
                _state.update { it.copy(phase = Phase.FAILED, busy = true) }
            } else {
                settleFailure(app, priorLive, priorMode, priorProfileId, paused)
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                runCatching { ConfigBuilder.cancelProbeProcesses() }
                if (_state.value.phase == Phase.CONNECTING &&
                    ConnectionManager.state.value != ConnectionState.DISCONNECTED
                ) {
                    ConnectionManager.disconnect(app)
                    waitDisconnected()
                }
                if (pendingWinnerNew) {
                    pendingWinnerId?.let { id ->
                        runCatching { ConnectionManager.profiles.delete(id) }
                    }
                }
                if (pendingWinnerId != null) {
                    ConnectionManager.setActiveProfile(priorProfileId)
                }
                val restored = restorePrior(
                    app, priorLive, priorMode, priorProfileId, paused,
                    verifyMs = 30_000L,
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
            if (pendingWinnerNew) {
                pendingWinnerId?.let { id ->
                    runCatching { ConnectionManager.profiles.delete(id) }
                }
            }
            if (pendingWinnerId != null &&
                ConnectionManager.state.value == ConnectionState.DISCONNECTED
            ) {
                ConnectionManager.setActiveProfile(priorProfileId)
            }
            settleFailure(app, priorLive, priorMode, priorProfileId, paused)
        }
    }

    /** Whole-run racing deadline: past this, remaining waves are
     *  marked skipped and the failure settles honestly instead of
     *  burning the battery against a dead line indefinitely. */
    private const val RACE_DEADLINE_MS = 20L * 60_000L

    /**
     * Re-reads the real session's exit through its SOCKS port. The
     * country, upper-cased, when it is foreign (and the pinned one,
     * when pinned); null when it is home, wrong, or unmeasurable
     * after two provider-ladder attempts.
     */
    private suspend fun verifySessionExit(expectedCountry: String): String? {
        val port = ConnectionManager.settings.settings.value.socksPort
        repeat(2) { attempt ->
            val info = IpInfoFetcher.fetchAny(port, timeoutMs = 8_000)
            val loc = info?.loc?.trim()?.uppercase(Locale.US).orEmpty()
            if (info != null && info.ip.isNotBlank() && loc.isNotBlank()) {
                val expected = expectedCountry.trim().uppercase(Locale.US)
                return if (loc != ConfigBuilder.HOME_COUNTRY &&
                    (expected.isEmpty() || loc == expected)
                ) {
                    loc
                } else {
                    null
                }
            }
            if (attempt == 0) delay(1_500)
        }
        return null
    }

    /**
     * Stores the proven winner. An existing profile is reused only
     * when it is still exactly the shape that was proven; a vault
     * snapshot whose saved twin has since been edited must not
     * connect the edited, unproven shape under the winner's name.
     * Returns the stored profile and whether it was newly added
     * (so a failed session can clean it up).
     */
    private fun storeWinner(profile: Profile): Pair<Profile, Boolean> {
        val existing = ConnectionManager.profiles.byId(profile.id)
        return if (existing != null &&
            candidateKey(existing) == candidateKey(profile)
        ) {
            existing to false
        } else if (existing != null) {
            ConnectionManager.profiles.add(
                profile.copy(id = UUID.randomUUID().toString()),
            ) to true
        } else {
            ConnectionManager.profiles.add(profile) to true
        }
    }

    private suspend fun settleFailure(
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

    /**
     * Restores the paused previous session and verifies it actually
     * reaches CONNECTED before claiming so. A profile deleted since
     * the run started is not restored by quietly connecting whatever
     * profile happens to be first.
     */
    private suspend fun restorePrior(
        app: Context,
        priorLive: Boolean,
        priorMode: TrafficMode,
        priorProfileId: String?,
        paused: Boolean,
        verifyMs: Long = 90_000L,
    ): Boolean {
        if (!priorLive || !paused) return false
        if (ConnectionManager.state.value != ConnectionState.DISCONNECTED) return false
        if (priorProfileId == null ||
            ConnectionManager.profiles.byId(priorProfileId) == null
        ) {
            AetherProcess.append(
                "[-] emergency: previous profile no longer exists; not restoring",
            )
            return false
        }
        ConnectionManager.setActiveProfile(priorProfileId)
        AetherProcess.append("[*] emergency: restoring the previous connection")
        if (!ConnectionManager.connect(app, priorMode)) return false
        return waitConnected(verifyMs)
    }

    private suspend fun waitConnected(timeoutMs: Long = 150_000L): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            when (ConnectionManager.state.value) {
                ConnectionState.CONNECTED -> return true
                ConnectionState.ERROR, ConnectionState.DISCONNECTED -> return false
                else -> delay(500)
            }
        }
        return ConnectionManager.state.value == ConnectionState.CONNECTED
    }

    private suspend fun waitDisconnected(): Boolean {
        val deadline = System.currentTimeMillis() + 20_000L
        while (System.currentTimeMillis() < deadline) {
            if (ConnectionManager.state.value == ConnectionState.DISCONNECTED &&
                !Engines.running()
            ) {
                return true
            }
            delay(250)
        }
        return ConnectionManager.state.value == ConnectionState.DISCONNECTED &&
            !Engines.running()
    }

    /** Method/transport/port evidence for one attempt row. Proper
     *  names and numbers only, identical in every language. */
    internal fun attemptDetail(profile: Profile): String {
        val parts = mutableListOf(profile.method.methodLabel)
        if (profile.method.xrayFamily) {
            parts += profile.xrayTransport.name
            parts += profile.xraySecurity.name
            val hop = XrayConfig.normalizePortSpec(profile.xrayPorts)
            parts += if (hop.isNotEmpty()) "UDP $hop" else profile.xrayPort.toString()
        } else {
            if (profile.method.masqueCarrier) {
                parts += if (profile.h2) "H2" else "H3"
            }
            if (profile.fragment) parts += "fragment"
            if (profile.ech == Ech.AUTO) parts += "ECH"
            if (profile.opener != Opener.AUTO) parts += profile.opener.name
            if (profile.sni.isNotBlank()) parts += profile.sni
        }
        return parts.joinToString(" · ")
    }

    private fun markPendingSkipped() {
        _state.update { state ->
            state.copy(
                attempts = state.attempts.map { attempt ->
                    if (attempt.status == AttemptStatus.PENDING ||
                        attempt.status == AttemptStatus.RUNNING
                    ) {
                        attempt.copy(status = AttemptStatus.SKIPPED)
                    } else {
                        attempt
                    }
                },
            )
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

    /** Bootstrap fetch that never swallows cancellation: a cancelled
     *  run must stop fetching, not walk the remaining mirrors and
     *  then pause the person's session anyway. HTTPS-only, including
     *  redirects, so a mirror cannot downgrade the bootstrap.
     *
     *  When the ordinary fetch fails while disconnected - the DNS
     *  outage shape - it falls back to resolving the mirror host
     *  through DoH-by-IP (or the vault's captured addresses) and
     *  dialling that IP with the host's real SNI/Host and verified
     *  certificate. While a tunnel is expected there is NO direct
     *  fallback: the fetch rides the tunnel or fails closed. */
    private suspend fun fetchBootstrap(
        app: Context,
        url: String,
        connectMs: Int,
        readMs: Int,
    ): String? {
        val direct = try {
            Subscriptions.fetchBody(app, url, connectMs, readMs, requireHttps = true)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
        if (!direct.isNullOrBlank()) {
            rememberBootstrapIps(app, url)
            return direct
        }
        val tunnelExpected = ConnectionManager.state.value in setOf(
            ConnectionState.CONNECTING, ConnectionState.CONNECTED,
            ConnectionState.DISCONNECTING,
        )
        if (tunnelExpected || !isSafeManifestUrl(url)) return null
        return try {
            withContext(Dispatchers.IO) {
                fetchHttpsByIp(app, url, connectMs, readMs)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    /** Captures a bootstrap host's current public addresses into
     *  the encrypted vault after a successful disconnected fetch. */
    private fun rememberBootstrapIps(app: Context, url: String) {
        if (ConnectionManager.state.value in setOf(
                ConnectionState.CONNECTING, ConnectionState.CONNECTED,
                ConnectionState.DISCONNECTING,
            )
        ) {
            return
        }
        val host = runCatching { URI(url).host }.getOrNull()
            ?.lowercase(Locale.US) ?: return
        if (parseIpv4(host) != null) return
        val ips = runCatching {
            InetAddress.getAllByName(host)
                .filter { it.address.size == 4 }
                .mapNotNull { it.hostAddress }
                .filter { isPublicIpv4(it) }
                .distinct()
                .take(4)
        }.getOrDefault(emptyList())
        if (ips.isEmpty()) return
        storeBootstrapIps(app, host, ips)
    }

    @Synchronized
    private fun storeBootstrapIps(app: Context, host: String, ips: List<String>) {
        val clean = ips.filter { isPublicIpv4(it) }.distinct().take(4)
        if (clean.isEmpty()) return
        val existing = loadVault(app)
        val merged = (existing?.bootstrapIps ?: emptyMap()).toMutableMap()
        val value = clean.joinToString(",")
        if (merged[host] == value) return
        merged[host] = value
        val vault = existing?.copy(bootstrapIps = merged) ?: Vault(
            createdAt = System.currentTimeMillis(),
            expiresAt = System.currentTimeMillis() + VAULT_TTL_MS,
            bootstrapIps = merged,
        )
        runCatching {
            AtomicFile.writeBytes(
                File(app.filesDir, VAULT_FILE),
                encryptVault(json.encodeToString(vault).toByteArray(Charsets.UTF_8)),
            )
        }
    }

    /**
     * HTTPS GET dialled to a resolved IP with the original host as
     * SNI/Host and full certificate hostname verification.
     * Redirects are followed only to safe HTTPS URLs, resolving
     * each new host the same DNS-independent way.
     */
    private fun fetchHttpsByIp(
        app: Context,
        startUrl: String,
        connectMs: Int,
        readMs: Int,
    ): String? {
        var current = startUrl
        repeat(5) {
            if (!isSafeManifestUrl(current)) return null
            val uri = URI(current)
            val host = uri.host?.lowercase(Locale.US) ?: return null
            val port = if (uri.port == -1) 443 else uri.port
            val cached = loadVault(app)?.bootstrapIps?.get(host)
                ?.let { publicIpList(it) } ?: emptyList()
            val resolved = if (parseIpv4(host) != null) {
                listOf(host).filter { isPublicIpv4(it) }
            } else {
                (cached + (dohQueryWorks(host) ?: emptyList()))
                    .distinct().take(4)
            }
            if (resolved.isEmpty()) return null
            var redirect: String? = null
            var body: String? = null
            for (ip in resolved) {
                val result = runCatching {
                    openTlsSocket(ip, port, host, connectMs, readMs).use { ssl ->
                        val path = buildString {
                            append(uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/")
                            uri.rawQuery?.let { append('?').append(it) }
                        }
                        val hostHeader = if (uri.port == -1) host else "$host:${uri.port}"
                        val request = "GET $path HTTP/1.1\r\n" +
                            "Host: $hostHeader\r\n" +
                            "User-Agent: AetherGUI emergency bootstrap\r\n" +
                            "Accept: text/plain, */*\r\n" +
                            "Accept-Encoding: identity\r\n" +
                            "Cache-Control: no-cache\r\n" +
                            "Connection: close\r\n\r\n"
                        ssl.outputStream.apply {
                            write(request.toByteArray(Charsets.US_ASCII))
                            flush()
                        }
                        val input = BufferedInputStream(ssl.inputStream)
                        val status = readAsciiLine(input)
                            ?: throw IllegalStateException("empty response")
                        val code = status.split(' ').getOrNull(1)?.toIntOrNull()
                            ?: throw IllegalStateException("bad response")
                        val headers = readHttpHeaders(input)
                        when {
                            code in 301..308 -> {
                                val location = headers["location"]
                                    ?: throw IllegalStateException("redirect without location")
                                "REDIRECT:" + uri.resolve(location.trim()).toString()
                            }
                            code in 200..299 -> {
                                val bytes = when {
                                    headers["transfer-encoding"]
                                        ?.contains("chunked", true) == true ->
                                        readChunkedBody(input)
                                    headers["content-length"]?.toLongOrNull() != null ->
                                        readExactlyBody(
                                            input,
                                            headers.getValue("content-length").toLong(),
                                        )
                                    else -> readCappedBody(input, 8 * 1024 * 1024)
                                }
                                String(bytes, Charsets.UTF_8)
                            }
                            else -> throw IllegalStateException("HTTP $code")
                        }
                    }
                }.getOrNull()
                if (result != null) {
                    storeBootstrapIps(app, host, resolved)
                    if (result.startsWith("REDIRECT:")) {
                        redirect = result.removePrefix("REDIRECT:")
                    } else {
                        body = result
                    }
                    break
                }
            }
            if (body != null) return body
            current = redirect ?: return null
        }
        return null
    }

    /** Mirror order for one run: built-ins first, then any mirrors a
     *  previously verified manifest named (signed rotation), deduped.
     *  Pure for unit tests. */
    internal fun manifestMirrorOrder(cached: Manifest?): List<String> =
        (MANIFEST_MIRRORS + (cached?.manifestMirrors ?: emptyList()))
            .filter { isSafeManifestUrl(it) }
            .distinct()

    /** Tries each manifest mirror inside an overall deadline; falls
     *  back to the vault's cached verified envelope. Returns manifest
     *  to fromCache. Sequential on purpose: disconnected, each mirror
     *  tried sees the device IP, so no more are contacted than needed. */
    private suspend fun fetchManifest(app: Context): Pair<Manifest?, Boolean> {
        val cachedEnvelope = loadVault(app)?.manifestEnvelope.orEmpty()
        val cached = cachedEnvelope.takeIf { it.isNotBlank() }
            ?.let { verifyManifest(it) }
        val deadline = System.currentTimeMillis() + 30_000L
        for (url in manifestMirrorOrder(cached)) {
            if (System.currentTimeMillis() > deadline) break
            val body = fetchBootstrap(app, url, 4_000, 6_000) ?: continue
            val manifest = verifyManifest(body) ?: continue
            if (cached != null && manifest.issuedAt < cached.issuedAt) continue
            storeManifestInVault(app, body.trim())
            AetherProcess.append("[+] emergency: signed manifest verified via mirror")
            return manifest to false
        }
        if (cached != null) {
            AetherProcess.append("[*] emergency: using cached signed manifest")
            return cached to true
        }
        // Last resort for a fresh install with every mirror blocked:
        // the signed envelope bundled in the APK. Same verification,
        // same expiry; it only carries the source list.
        val bundled = runCatching {
            app.assets.open("emergency-manifest.json")
                .bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull()?.let { verifyManifest(it) }
        if (bundled != null) {
            AetherProcess.append("[*] emergency: using bundled signed manifest")
            return bundled to true
        }
        return null to false
    }

    /**
     * A public config endpoint the emergency path may dial: a public
     * hostname or public IPv4. Mirror lists are untrusted input; a
     * config pointing at the LAN, loopback or a local name would aim
     * the probe (and its credentials) at the person's own network.
     * Pure for unit tests.
     */
    internal fun isPublicXrayEndpoint(profile: Profile): Boolean {
        val host = profile.xrayAddress.trim().trim('[', ']').trimEnd('.')
            .lowercase(Locale.US)
        if (host.isBlank() || host.contains(':')) return false
        if (host.all { it.isDigit() || it == '.' }) return isPublicIpv4(host)
        if (host == "localhost" || host.endsWith(".localhost") ||
            host.endsWith(".local") || host.endsWith(".internal") ||
            host.endsWith(".home") || host.endsWith(".lan")
        ) {
            return false
        }
        return ConfigBuilder.isHostname(host)
    }

    /**
     * Diverse mirror pick across sources: round-robin by source so
     * one list cannot fill the pool, capped per server host and per
     * host:port so dozens of UUIDs on one dead endpoint count once.
     * Pure for unit tests.
     */
    internal fun selectMirrorCandidates(
        perSource: List<List<Profile>>,
        limit: Int = 48,
    ): List<Profile> {
        val out = mutableListOf<Profile>()
        val seen = mutableSetOf<String>()
        val perHost = mutableMapOf<String, Int>()
        val perEndpoint = mutableMapOf<String, Int>()
        var round = 0
        val maxRound = perSource.maxOfOrNull { it.size } ?: 0
        while (out.size < limit && round < maxRound) {
            for (source in perSource) {
                if (out.size >= limit) break
                val profile = source.getOrNull(round) ?: continue
                val host = profile.xrayAddress.trim().lowercase(Locale.US)
                val endpoint = "$host:${profile.xrayPort}"
                if (!seen.add(candidateKey(profile))) continue
                if ((perHost[host] ?: 0) >= 6) continue
                if ((perEndpoint[endpoint] ?: 0) >= 2) continue
                perHost[host] = (perHost[host] ?: 0) + 1
                perEndpoint[endpoint] = (perEndpoint[endpoint] ?: 0) + 1
                out += profile
            }
            // A round where every entry was capped/deduped does not
            // end the pick: later entries in a source may differ.
            round++
        }
        return out
    }

    /**
     * Fetches public configs from the manifest's sources in parallel
     * (each source's mirror URLs in order). Sequential fetching of
     * six sources could burn minutes before the first candidate
     * races; the hosts are the same few CDNs either way. The
     * manifest signature authenticates the source list, not the
     * public configs themselves; every candidate still has to prove
     * real foreign-exit traffic before it can win, and the sheet
     * warns against sensitive accounts on public configs.
     */
    private suspend fun fetchMirrorCandidates(
        app: Context,
        manifest: Manifest,
    ): List<Profile> = coroutineScope {
        val jobs = manifest.sources.map { source ->
            async {
                var picked: List<Profile> = emptyList()
                for (url in source.urls) {
                    val body = fetchBootstrap(app, url, 5_000, 12_000)
                        ?: continue
                    val parsed = Subscriptions.parseSubscriptionBody(body)
                        .filter { profile ->
                            profile.xrayAddress.isNotBlank() &&
                                profile.xrayPort in 1..65535 &&
                                profile.xrayId.isNotBlank() &&
                                profile.method != Method.ZERO_TRUST &&
                                isPublicXrayEndpoint(profile) &&
                                XrayConfig.unsupportedReason(profile) == null
                        }
                    if (parsed.isEmpty()) continue
                    picked = selectVaultProfiles(
                        parsed, emptyMap(), null, limit = 16, nowMs = 0,
                    )
                    break
                }
                picked
            }
        }
        val completed = withTimeoutOrNull(45_000L) { jobs.awaitAll() }
        val perSource = completed ?: jobs.map { job ->
            if (job.isCompleted && job.getCompletionExceptionOrNull() == null) {
                runCatching { job.await() }.getOrDefault(emptyList())
            } else {
                job.cancel()
                emptyList()
            }
        }
        selectMirrorCandidates(perSource)
    }

    private fun assembleCandidates(
        app: Context,
        manifest: Manifest?,
        mirrorProfiles: List<Profile>,
        diagnosis: Diagnosis,
    ): List<EmergencyCandidate> {
        val out = mutableListOf<EmergencyCandidate>()
        val vault = loadVault(app)
        // A stale vault is deprioritised, not discarded: its routes
        // may be the only ones left, and the race itself is the proof.
        val vaultStale = vault != null && !vault.isFresh()
        val existingIds = ConnectionManager.profiles.profiles.value
            .map { it.id }.toSet()

        vault?.profiles?.forEach { raw ->
            val profile = sanitizeForEmergency(raw)
            out += EmergencyCandidate(
                profile = profile,
                origin = Origin.VAULT,
                preserveIdentity = true,
                score = if (vaultStale) 25 else 0,
            )
            val ips = publicIpList(
                vault.ipFallbacks[raw.id] ?: vault.ipFallbacks[profile.id] ?: "",
            )
            // IP clones race even when system DNS answered: an
            // answer can be poisoned. They lead on DNS-down and
            // sit behind the hostname route otherwise.
            ips.take(3).forEachIndexed { index, ip ->
                out += EmergencyCandidate(
                    profile = ipFallbackClone(profile, ip),
                    origin = Origin.IP_FALLBACK,
                    preserveIdentity = false,
                    score = (if (vaultStale) 15 else 0) +
                        (if (diagnosis.outage == Outage.DNS_DOWN) 0 else 18) +
                        index * 3,
                )
            }
        }

        val allProfiles = ConnectionManager.profiles.profiles.value
        val existing = selectVaultProfiles(
            allProfiles,
            ProfileTester.health.value,
            ConnectionManager.settings.settings.value.activeProfileId,
            limit = 16,
        ).toMutableList()
        // The active config is always a candidate, even when family
        // round-robin crowded it out of the diverse pick.
        val activeId = ConnectionManager.settings.settings.value.activeProfileId
        allProfiles.firstOrNull { it.id == activeId }
            ?.takeIf { active ->
                active.method != Method.ZERO_TRUST &&
                    (!active.method.xrayFamily ||
                        (active.xrayAddress.isNotBlank() &&
                            active.xrayPort in 1..65535 &&
                            active.xrayId.isNotBlank() &&
                            XrayConfig.unsupportedReason(active) == null))
            }
            ?.let { active ->
                if (existing.none { it.id == active.id }) existing.add(0, active)
            }
        existing.forEach { profile ->
            if (out.none { it.profile.id == profile.id }) {
                out += EmergencyCandidate(
                    profile = sanitizeForEmergency(profile),
                    origin = Origin.EXISTING,
                )
            }
        }

        // Aether ladder: proven routes and the curated foreign ladder,
        // plus diagnosis-shaped variants - TCP-carried shapes and SNI
        // diversity for whitelist lines, opener variants when UDP
        // still answers, bridges-first Tor as the slow last resort.
        // Generated candidates that lose leave no identity behind.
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
        val snis = (manifest?.snis?.filter { ConfigBuilder.isHostname(it) }
            ?.takeIf { it.isNotEmpty() }
            ?: listOf("chatgpt.com", "www.cloudflare.com", "chess.com"))
            .take(3)
        fun generated(
            profile: Profile,
            score: Int = 0,
            expectedCountry: String = "",
        ) {
            out += EmergencyCandidate(
                profile = profile,
                origin = Origin.AETHER_LADDER,
                expectedCountry = expectedCountry,
                preserveIdentity = false,
                score = score,
            )
        }
        snis.forEachIndexed { index, sni ->
            generated(
                Profile(
                    id = UUID.randomUUID().toString(),
                    name = "MASQUE · H2 · $sni",
                    method = Method.MASQUE,
                    sni = sni,
                    h2 = true,
                    exitLoc = "!IR",
                ),
                score = index * 4,
            )
        }
        generated(
            Profile(
                id = UUID.randomUUID().toString(),
                name = "MiM · H2 · ${snis.first()}",
                method = Method.MIM,
                sni = snis.first(),
                h2 = true,
                exitLoc = "!IR",
            ),
            score = 3,
        )
        if (diagnosis.outage != Outage.UDP_DOWN) {
            generated(
                Profile(
                    id = UUID.randomUUID().toString(),
                    name = "MASQUE · STUN · ${snis.first()}",
                    method = Method.MASQUE,
                    sni = snis.first(),
                    opener = Opener.STUN,
                    exitLoc = "!IR",
                ),
                score = 6,
            )
            generated(
                Profile(
                    id = UUID.randomUUID().toString(),
                    name = "WireGuard",
                    method = Method.WG,
                ),
                score = 8,
            )
        }
        generated(
            Profile(
                id = UUID.randomUUID().toString(),
                name = "Psiphon · NL",
                method = Method.PSIPHON_ONLY,
                psiphonRegion = "NL",
            ),
            expectedCountry = "NL",
        )
        generated(
            Profile(
                id = UUID.randomUUID().toString(),
                name = "Psiphon · DE",
                method = Method.PSIPHON_ONLY,
                psiphonRegion = "DE",
            ),
            score = 7,
            expectedCountry = "DE",
        )
        generated(
            Profile(
                id = UUID.randomUUID().toString(),
                name = "Tor",
                method = Method.TOR_ONLY,
                torBridges = TorBridges.AUTO,
            ),
            score = 2,
        )
        generated(
            Profile(
                id = UUID.randomUUID().toString(),
                name = "Tor · bridges",
                method = Method.TOR_ONLY,
                torBridges = TorBridges.BRIDGES_FIRST,
            ),
            score = 12,
        )

        // Broader diagnosis-shaped variants from capabilities the
        // core already has. Nothing here invents a server, bridge,
        // relay domain or credential: MASQUE/MiM opener, fragment
        // and ECH shapes; classic gool; Tor/Psiphon chained and
        // reverse shapes; more Psiphon regions. The rolling race
        // decides by real traffic, so a variant that does not fit
        // this line simply fails its probe.
        generated(
            Profile(
                id = UUID.randomUUID().toString(),
                name = "MASQUE · H3 · ${snis.first()}",
                method = Method.MASQUE,
                sni = snis.first(),
                exitLoc = "!IR",
            ),
            score = 5,
        )
        generated(
            Profile(
                id = UUID.randomUUID().toString(),
                name = "MASQUE · QUIC v2 · ${snis.first()}",
                method = Method.MASQUE,
                sni = snis.first(),
                opener = Opener.QUIC_V2,
                exitLoc = "!IR",
            ),
            score = 9,
        )
        generated(
            Profile(
                id = UUID.randomUUID().toString(),
                name = "MASQUE · H2 fragment · ${snis.first()}",
                method = Method.MASQUE,
                sni = snis.first(),
                h2 = true,
                fragment = true,
                exitLoc = "!IR",
            ),
            score = 7,
        )
        generated(
            Profile(
                id = UUID.randomUUID().toString(),
                name = "MASQUE · H2 ECH · ${snis.first()}",
                method = Method.MASQUE,
                sni = snis.first(),
                h2 = true,
                ech = Ech.AUTO,
                exitLoc = "!IR",
            ),
            score = 11,
        )
        generated(
            Profile(
                id = UUID.randomUUID().toString(),
                name = "MiM · H3 · ${snis.first()}",
                method = Method.MIM,
                sni = snis.first(),
                exitLoc = "!IR",
            ),
            score = 10,
        )
        generated(
            Profile(
                id = UUID.randomUUID().toString(),
                name = "gool classic",
                method = Method.GOOL_CLASSIC,
            ),
            score = 13,
        )
        generated(
            Profile(
                id = UUID.randomUUID().toString(),
                name = "Psiphon · FR",
                method = Method.PSIPHON_ONLY,
                psiphonRegion = "FR",
            ),
            score = 14,
            expectedCountry = "FR",
        )
        generated(
            Profile(
                id = UUID.randomUUID().toString(),
                name = "Psiphon · GB",
                method = Method.PSIPHON_ONLY,
                psiphonRegion = "GB",
            ),
            score = 18,
            expectedCountry = "GB",
        )
        generated(
            Profile(
                id = UUID.randomUUID().toString(),
                name = "Tor reverse",
                method = Method.TOR_REVERSE,
                h2 = true,
                torBridges = TorBridges.AUTO,
            ),
            score = 22,
        )
        generated(
            Profile(
                id = UUID.randomUUID().toString(),
                name = "Psiphon reverse",
                method = Method.PSIPHON_REVERSE,
                h2 = true,
            ),
            score = 23,
        )

        generated(
            Profile(
                id = UUID.randomUUID().toString(),
                name = "MASQUE · H2 noise · ${snis.first()}",
                method = Method.MASQUE,
                sni = snis.first(),
                h2 = true,
                noize = Noize.GFW,
                exitLoc = "!IR",
            ),
            score = 15,
        )
        generated(
            Profile(
                id = UUID.randomUUID().toString(),
                name = "MASQUE · thorough scan · ${snis.first()}",
                method = Method.MASQUE,
                sni = snis.first(),
                scanMode = ScanMode.THOROUGH,
                exitLoc = "!IR",
            ),
            score = 19,
        )
        generated(
            Profile(
                id = UUID.randomUUID().toString(),
                name = "MASQUE · IPv6 · ${snis.first()}",
                method = Method.MASQUE,
                sni = snis.first(),
                ipVersion = IpVersion.BOTH,
                exitLoc = "!IR",
            ),
            score = 21,
        )

        mirrorProfiles.forEachIndexed { index, profile ->
            if (profile.id !in existingIds) {
                out += EmergencyCandidate(
                    profile = sanitizeForEmergency(
                        profile.copy(
                            name = profile.name.ifBlank {
                                ConfigBuilder.defaultName(profile, "")
                            },
                            chainProfileId = "",
                            favorite = false,
                            subscriptionId = "",
                        ),
                    ),
                    origin = Origin.MIRROR,
                    preserveIdentity = false,
                    score = index / 4,
                )
            }
        }
        return out
    }
}
