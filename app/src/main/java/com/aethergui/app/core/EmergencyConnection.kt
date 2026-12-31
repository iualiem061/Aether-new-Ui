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
    internal fun candidateKey(profile: Profile): String = listOf(
        profile.identityKey(),
        profile.h2.toString(), profile.opener.name, profile.scanMode.name,
        profile.fragment.toString(), profile.ech.name, profile.ipVersion.name,
        profile.xrayFp.name, profile.xrayAlpn,
        profile.xrayInsecure.toString(), profile.xrayAlterId.toString(),
        profile.xrayGrpcMultiMode.toString(),
    ).joinToString("|")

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
            extraArgs = "",
            tlsAdvanced = "",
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
                !resolved.isNullOrBlank() && isPublicIpv4(resolved) -> resolved
                else -> previous?.ipFallbacks?.get(profile.id)?.takeIf { ip ->
                    isPublicIpv4(ip) &&
                        previousById[profile.id]?.xrayAddress?.trim() ==
                        profile.xrayAddress.trim()
                }
            }
            if (!kept.isNullOrBlank()) fallbacks[clean.id] = kept
        }
        return Vault(
            createdAt = nowMs,
            expiresAt = nowMs + VAULT_TTL_MS,
            profiles = cleanPicked,
            ipFallbacks = fallbacks,
            manifestEnvelope = previous?.manifestEnvelope ?: "",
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
                            val ip = withTimeoutOrNull(2_500) {
                                runCatching {
                                    InetAddress.getAllByName(host)
                                        .firstOrNull { it.address.size == 4 }
                                        ?.hostAddress
                                }.getOrNull()
                            }
                            if (!ip.isNullOrBlank() && isPublicIpv4(ip)) {
                                synchronized(resolved) { resolved[profile.id] = ip }
                            }
                        }
                    }
                }.awaitAll()
            }
        }
        val vault = mergeVault(previous, picked, resolved, System.currentTimeMillis())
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

    private fun storeManifestInVault(context: Context, envelopeText: String) {
        val app = context.applicationContext
        val manifest = verifyManifest(envelopeText) ?: return
        val existing = loadVault(app)
        if (existing?.manifestEnvelope == envelopeText) return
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

    data class Diagnosis(
        val outage: Outage = Outage.UNKNOWN,
        val networkValidated: Boolean = false,
        val captivePortal: Boolean = false,
        val dnsOk: Boolean = false,
        val tcpOk: Boolean = false,
        val udpOk: Boolean = false,
        val measured: Boolean = false,
    )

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
     * Lightweight underlay diagnosis. Runs only inside an explicit
     * emergency run, after any live session is paused, so the probes
     * measure the real line. Probes run in parallel and no single
     * host decides: DNS is asked for two mirror names, TCP is dialled
     * to literal public addresses (so a DNS outage cannot masquerade
     * as a TCP outage, and one filtered mirror host cannot either),
     * and UDP gets two resolvers. No identifier is sent.
     */
    private suspend fun diagnose(context: Context): Diagnosis =
        withContext(Dispatchers.IO) {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE)
                as? ConnectivityManager
            // Judge the underlay, not whichever network is "active":
            // a lingering VPN transport must not read as no-network.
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
                val dnsJob = async {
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
                val tcpJob = async {
                    listOf("1.1.1.1", "9.9.9.9").any { ip ->
                        runCatching {
                            Socket().use { socket ->
                                socket.connect(
                                    InetSocketAddress(
                                        InetAddress.getByName(ip), 443,
                                    ),
                                    3_000,
                                )
                                true
                            }
                        }.getOrDefault(false)
                    }
                }
                val udpJob = async {
                    udpDnsWorks("1.1.1.1") || udpDnsWorks("9.9.9.9")
                }
                val dnsOk = dnsJob.await()
                val tcpOk = tcpJob.await()
                val udpOk = udpJob.await()
                Diagnosis(
                    outage = classify(
                        hasNetwork, validated, captive, dnsOk, tcpOk, udpOk,
                    ),
                    networkValidated = validated,
                    captivePortal = captive,
                    dnsOk = dnsOk,
                    tcpOk = tcpOk,
                    udpOk = udpOk,
                    measured = true,
                )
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

    internal fun candidateRank(candidate: EmergencyCandidate, outage: Outage): Int {
        var value = when (candidate.origin) {
            Origin.VAULT -> 0
            Origin.IP_FALLBACK -> 2
            Origin.EXISTING -> 6
            Origin.AETHER_LADDER -> 10
            Origin.MIRROR -> 14
        } + candidate.score
        when (outage) {
            Outage.UDP_DOWN -> {
                if (needsUdp(candidate.profile)) value += 60
                if (candidate.profile.h2) value -= 8
            }
            Outage.DNS_DOWN -> {
                if (candidate.origin == Origin.IP_FALLBACK) value -= 30
                if (candidate.profile.method.xrayFamily &&
                    parseIpv4(candidate.profile.xrayAddress.trim()) == null
                ) {
                    // The core must resolve this name on a line whose
                    // DNS just measured dead.
                    value += 35
                }
                if (!candidate.profile.method.xrayFamily) value -= 5
            }
            Outage.NO_NETWORK, Outage.NO_FOREIGN_ROUTE -> {
                // Nothing measured reachable: the self-bootstrapping
                // families are the remaining hope, stale public
                // configs the least.
                if (isSlowStarter(candidate.profile)) value -= 10
                if (candidate.origin == Origin.MIRROR) value += 10
            }
            else -> if (candidate.profile.h2) value -= 5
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
    ): List<List<EmergencyCandidate>> {
        // Dedupe after ranking, so the best-ranked copy of the same
        // route (fresh vault over mirror twin) is the one kept.
        val pool = candidates
            .sortedBy { candidateRank(it, outage) }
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
                        var cost = candidateRank(candidate, outage)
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
    ): List<EmergencyCandidate> {
        if (outage == Outage.NO_NETWORK || outage == Outage.NO_FOREIGN_ROUTE) {
            return candidates
        }
        val targets = candidates
            .sortedBy { candidateRank(it, outage) }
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
            .take(40)
        if (targets.isEmpty()) return candidates
        val results = mutableMapOf<String, Long?>()
        val gate = Semaphore(12)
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
        // Kill probe cores now; a blocking trace fetch against a dead
        // SOCKS port returns at once instead of riding out its timeout.
        runCatching { ConfigBuilder.cancelProbeProcesses() }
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

            // 3) Diagnose the underlay, then assemble diverse candidates
            // and pre-screen the Xray endpoints on the real line.
            _state.update { it.copy(phase = Phase.DIAGNOSING) }
            val diagnosis = diagnose(app)
            _state.update { it.copy(diagnosis = diagnosis) }

            val assembled = assembleCandidates(app, manifest, mirrorProfiles, diagnosis)
            val candidates = tcpScreen(assembled, diagnosis.outage)
            // A line with nothing measured reachable gets a shorter,
            // honest attempt instead of six waves against a wall.
            val maxWaves = when (diagnosis.outage) {
                Outage.NO_NETWORK, Outage.NO_FOREIGN_ROUTE -> 3
                else -> 6
            }
            val waves = buildWaves(candidates, diagnosis.outage, maxWaves)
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
            // no guessed winner and no home-exit pass. A winner whose
            // real session then fails to connect - or connects to a
            // home/wrong exit - is cleaned up and the next wave races:
            // one proven probe dying in the service must not end the
            // whole emergency attempt.
            var attemptOffset = 0
            for ((waveIndex, wave) in waves.withIndex()) {
                if (ConnectionManager.state.value != ConnectionState.DISCONNECTED) {
                    superseded = true
                    break
                }
                if (System.currentTimeMillis() - runStartedAt > RACE_DEADLINE_MS) {
                    AetherProcess.append(
                        "[-] emergency: overall deadline reached; stopping honestly",
                    )
                    markAttempts(
                        attemptOffset,
                        waves.flatten().size - attemptOffset,
                        AttemptStatus.SKIPPED,
                    )
                    break
                }
                _state.update { it.copy(waveIndex = waveIndex + 1) }
                markAttempts(attemptOffset, wave.size, AttemptStatus.RUNNING)
                val winnerAttempt = withTimeoutOrNull(waveBudgetMs(wave)) {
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
                if (winnerAttempt == null) {
                    markAttempts(attemptOffset, wave.size, AttemptStatus.FAILED)
                    attemptOffset += wave.size
                    continue
                }
                val winner = wave.first {
                    it.profile.id == winnerAttempt.candidate.profile.id
                }
                val winnerIndex = attemptOffset + wave.indexOf(winner)
                markAttempts(attemptOffset, wave.size, AttemptStatus.SKIPPED)
                markOne(winnerIndex, AttemptStatus.PASSED, winnerAttempt.exitCountry)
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
                // Success means the real service reached CONNECTED
                // and its own exit re-verifies foreign - not merely
                // that a proven probe existed.
                val sessionExit = if (started && waitConnected()) {
                    verifySessionExit(winner.expectedCountry)
                } else {
                    null
                }
                if (sessionExit != null) {
                    pendingWinnerId = null
                    pendingWinnerNew = false
                    // The proven route belongs in the vault for the
                    // next emergency, snapshot while it is healthy.
                    try {
                        prepareVault(app)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                    }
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
                        "foreign-exit session; trying the next wave",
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
                // Selection returns to what it was, live or not: a
                // failed winner must not stay the active config.
                ConnectionManager.setActiveProfile(priorProfileId)
                markOne(winnerIndex, AttemptStatus.FAILED, "")
                attemptOffset += wave.size
                _state.update { it.copy(phase = Phase.RACING) }
            }
            if (superseded) {
                markAttempts(
                    attemptOffset,
                    _state.value.attempts.size - attemptOffset,
                    AttemptStatus.SKIPPED,
                )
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
    private const val RACE_DEADLINE_MS = 8L * 60_000L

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
     *  redirects, so a mirror cannot downgrade the bootstrap. */
    private suspend fun fetchBootstrap(
        app: Context,
        url: String,
        connectMs: Int,
        readMs: Int,
    ): String? = try {
        Subscriptions.fetchBody(app, url, connectMs, readMs, requireHttps = true)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        null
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
            storeManifestInVault(app, body.trim())
            AetherProcess.append("[+] emergency: signed manifest verified via mirror")
            return manifest to false
        }
        if (cached != null) {
            AetherProcess.append("[*] emergency: using cached signed manifest")
            return cached to true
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
        limit: Int = 24,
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
                if ((perHost[host] ?: 0) >= 4) continue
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
        val perSource = manifest.sources.map { source ->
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
                        parsed, emptyMap(), null, limit = 8, nowMs = 0,
                    )
                    break
                }
                picked
            }
        }.awaitAll()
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
            val ip = vault.ipFallbacks[raw.id] ?: vault.ipFallbacks[profile.id]
            if (!ip.isNullOrBlank() && isPublicIpv4(ip) &&
                diagnosis.outage == Outage.DNS_DOWN
            ) {
                out += EmergencyCandidate(
                    profile = ipFallbackClone(profile, ip),
                    origin = Origin.IP_FALLBACK,
                    preserveIdentity = false,
                    score = if (vaultStale) 15 else 0,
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
        fun generated(profile: Profile, score: Int = 0) {
            out += EmergencyCandidate(
                profile = profile,
                origin = Origin.AETHER_LADDER,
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
        )
        generated(
            Profile(
                id = UUID.randomUUID().toString(),
                name = "Psiphon · DE",
                method = Method.PSIPHON_ONLY,
                psiphonRegion = "DE",
            ),
            score = 7,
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
