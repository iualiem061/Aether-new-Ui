package com.aethergui.app.core

import java.io.File
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Emergency path honesty gates: signed-manifest verification, diverse
 * vault/wave selection, IP fallback shape, and outage classification.
 * The real tunnel race is exercised on device, never faked here.
 */
class EmergencyConnectionTest {

    private val now = 1_800_000_000_000L

    private fun signedEnvelope(
        payloadJson: String,
        keyPair: java.security.KeyPair,
    ): String {
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(keyPair.private)
        signer.update(payloadJson.toByteArray(Charsets.UTF_8))
        val signature = Base64.getEncoder().encodeToString(signer.sign())
        return """{"payloadJson":${jsonString(payloadJson)},"signature":"$signature"}"""
    }

    private fun jsonString(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private fun keyPair(): java.security.KeyPair =
        KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()

    private fun payload(
        expiresAt: Long = now + 86_400_000,
        sourceUrl: String = "https://example.com/configs.txt",
    ): String =
        """{"version":1,"issuedAt":$now,"expiresAt":$expiresAt,""" +
            """"manifestMirrors":["https://example.com/manifest.json"],""" +
            """"sources":[{"name":"test","urls":["$sourceUrl"]}],""" +
            """"snis":["chatgpt.com"]}"""

    @Test
    fun signedManifestVerifiesAndTamperingFails() {
        val pair = keyPair()
        val publicB64 = Base64.getEncoder().encodeToString(pair.public.encoded)
        val envelope = signedEnvelope(payload(), pair)
        val manifest = EmergencyConnection.verifyManifest(envelope, now, publicB64)
        assertNotNull(manifest)
        assertEquals(1, manifest.sources.size)
        // Rewrite the source list after signing: signature must refuse.
        val tampered = envelope.replace("example.com", "evil.example.com")
        assertNull(EmergencyConnection.verifyManifest(tampered, now, publicB64))
        // A different key must refuse too.
        val otherB64 = Base64.getEncoder().encodeToString(keyPair().public.encoded)
        assertNull(EmergencyConnection.verifyManifest(envelope, now, otherB64))
    }

    @Test
    fun expiredAndUnsafeManifestsAreRefused() {
        val pair = keyPair()
        val publicB64 = Base64.getEncoder().encodeToString(pair.public.encoded)
        assertNull(
            EmergencyConnection.verifyManifest(
                signedEnvelope(payload(expiresAt = now - 1), pair), now, publicB64,
            ),
        )
        assertNull(
            EmergencyConnection.verifyManifest(
                signedEnvelope(payload(sourceUrl = "https://192.168.1.1/configs.txt"), pair),
                now, publicB64,
            ),
        )
        assertNull(
            EmergencyConnection.verifyManifest(
                signedEnvelope(payload(sourceUrl = "http://example.com/configs.txt"), pair),
                now, publicB64,
            ),
        )
    }

    @Test
    fun manifestUrlGuardRefusesPrivateAndCredentialUrls() {
        assertTrue(EmergencyConnection.isSafeManifestUrl("https://cdn.example.com/a.txt"))
        assertTrue(!EmergencyConnection.isSafeManifestUrl("https://127.0.0.1/a.txt"))
        assertTrue(!EmergencyConnection.isSafeManifestUrl("https://100.64.0.1/a.txt"))
        assertTrue(!EmergencyConnection.isSafeManifestUrl("https://user:pass@example.com/a.txt"))
        assertTrue(!EmergencyConnection.isSafeManifestUrl("https://localhost/a.txt"))
    }

    private fun xray(
        id: String,
        method: Method = Method.VLESS,
        transport: XrayTransport = XrayTransport.TCP,
        address: String = "cdn.example.com",
    ) = Profile(
        id = id,
        name = id,
        method = method,
        xrayAddress = address,
        xrayPort = 443,
        xrayId = "00000000-0000-0000-0000-000000000001",
        xrayTransport = transport,
        xraySecurity = XraySecurity.TLS,
        xraySni = "cdn.example.com",
    )

    @Test
    fun vaultSelectionIsDiverseAndExcludesZeroTrust() {
        val profiles = listOf(
            xray("v1"), xray("v2"), xray("v3"),
            xray("t1", Method.TROJAN),
            Profile(id = "g1", name = "gool", method = Method.GOOL),
            Profile(id = "m1", name = "masque", method = Method.MASQUE),
            Profile(id = "z1", name = "zt", method = Method.ZERO_TRUST),
        )
        val picked = EmergencyConnection.selectVaultProfiles(
            profiles, emptyMap(), activeProfileId = null, limit = 4, nowMs = now,
        )
        assertEquals(4, picked.size)
        assertTrue(picked.none { it.method == Method.ZERO_TRUST })
        val families = picked.map { EmergencyConnection.familyKey(it) }
        assertEquals(families.size, families.toSet().size)
    }

    @Test
    fun wavesAreDiverseAndUdpDownPrefersTcp() {
        val candidates = listOf(
            EmergencyConnection.EmergencyCandidate(
                Profile(id = "g", name = "gool", method = Method.GOOL),
                EmergencyConnection.Origin.AETHER_LADDER,
            ),
            EmergencyConnection.EmergencyCandidate(
                Profile(id = "m2", name = "masque h2", method = Method.MASQUE, h2 = true),
                EmergencyConnection.Origin.AETHER_LADDER,
            ),
            EmergencyConnection.EmergencyCandidate(
                xray("v"), EmergencyConnection.Origin.MIRROR,
            ),
            EmergencyConnection.EmergencyCandidate(
                Profile(id = "p", name = "psiphon", method = Method.PSIPHON_ONLY),
                EmergencyConnection.Origin.AETHER_LADDER,
            ),
        )
        val waves = EmergencyConnection.buildWaves(
            candidates, EmergencyConnection.Outage.UDP_DOWN,
        )
        assertTrue(waves.isNotEmpty())
        assertTrue(waves.all { it.size <= 3 })
        // gool needs UDP: it must not lead the first wave when UDP is down.
        assertTrue(waves.first().none { it.profile.id == "g" })
        val families = waves.first().map { EmergencyConnection.familyKey(it.profile) }
        assertEquals(families.size, families.toSet().size)
    }

    @Test
    fun ipFallbackCloneKeepsHostnameAsSniAndHost() {
        val original = xray("v").copy(xraySni = "", xrayHost = "")
        val clone = EmergencyConnection.ipFallbackClone(original, "203.0.113.9")
        assertEquals("203.0.113.9", clone.xrayAddress)
        assertEquals("cdn.example.com", clone.xraySni)
        assertEquals("cdn.example.com", clone.xrayHost)
        assertTrue(clone.id != original.id)
    }

    @Test
    fun outageClassificationIsHonest() {
        assertEquals(
            EmergencyConnection.Outage.NO_NETWORK,
            EmergencyConnection.classify(
                hasNetwork = false, validated = false, captive = false,
                dnsOk = false, tcpOk = false, udpOk = false,
            ),
        )
        assertEquals(
            EmergencyConnection.Outage.NO_FOREIGN_ROUTE,
            EmergencyConnection.classify(
                hasNetwork = true, validated = false, captive = false,
                dnsOk = false, tcpOk = false, udpOk = false,
            ),
        )
        assertEquals(
            EmergencyConnection.Outage.DNS_DOWN,
            EmergencyConnection.classify(
                hasNetwork = true, validated = true, captive = false,
                dnsOk = false, tcpOk = false, udpOk = true,
            ),
        )
        assertEquals(
            EmergencyConnection.Outage.UDP_DOWN,
            EmergencyConnection.classify(
                hasNetwork = true, validated = true, captive = false,
                dnsOk = true, tcpOk = true, udpOk = false,
            ),
        )
        assertEquals(
            EmergencyConnection.Outage.FILTERED,
            EmergencyConnection.classify(
                hasNetwork = true, validated = true, captive = false,
                dnsOk = true, tcpOk = true, udpOk = true,
            ),
        )
    }

    @Test
    fun manifestUrlGuardRefusesLocalhostTricksAndPaddedIps() {
        assertTrue(!EmergencyConnection.isSafeManifestUrl("https://localhost./a.txt"))
        assertTrue(!EmergencyConnection.isSafeManifestUrl("https://foo.localhost/a.txt"))
        assertTrue(!EmergencyConnection.isSafeManifestUrl("https://0177.0.0.1/a.txt"))
        assertTrue(!EmergencyConnection.isSafeManifestUrl("https://2130706433/a.txt"))
        assertTrue(!EmergencyConnection.isSafeManifestUrl("https://example.com:22/a.txt"))
        assertTrue(EmergencyConnection.isSafeManifestUrl("https://example.com:8443/a.txt"))
        assertTrue(EmergencyConnection.isSafeManifestUrl("https://8.8.8.8/a.txt"))
        assertTrue(!EmergencyConnection.isPublicIpv4("192.168.0.1"))
        assertTrue(!EmergencyConnection.isPublicIpv4("100.64.0.1"))
        assertTrue(!EmergencyConnection.isPublicIpv4("203.0.113.9"))
        assertTrue(EmergencyConnection.isPublicIpv4("8.8.4.4"))
    }

    @Test
    fun manifestCapsAndImmortalManifestsAreRefused() {
        val pair = keyPair()
        val publicB64 = Base64.getEncoder().encodeToString(pair.public.encoded)
        val immortal = payload(expiresAt = now + 500L * 86_400_000)
        assertNull(
            EmergencyConnection.verifyManifest(
                signedEnvelope(immortal, pair), now, publicB64,
            ),
        )
        val manySources = (1..40).joinToString(",") {
            """{"name":"s$it","urls":["https://example.com/$it.txt"]}"""
        }
        val bloated = """{"version":1,"issuedAt":$now,""" +
            """"expiresAt":${now + 86_400_000},"manifestMirrors":[],""" +
            """"sources":[$manySources],"snis":[]}"""
        assertNull(
            EmergencyConnection.verifyManifest(
                signedEnvelope(bloated, pair), now, publicB64,
            ),
        )
    }

    @Test
    fun candidateKeyKeepsTransportTwinsDistinct() {
        val h3 = Profile(id = "a", name = "m", method = Method.MASQUE, sni = "chatgpt.com")
        val h2 = h3.copy(id = "b", h2 = true)
        assertTrue(
            EmergencyConnection.candidateKey(h3) !=
                EmergencyConnection.candidateKey(h2),
        )
        val picked = EmergencyConnection.selectVaultProfiles(
            listOf(h3, h2), emptyMap(), activeProfileId = null, limit = 4, nowMs = now,
        )
        assertEquals(2, picked.size)
    }

    @Test
    fun freshDeadHealthLosesToUnknown() {
        val dead = xray("dead")
        val unknown = xray("unknown", address = "other.example.com")
        val health = mapOf(
            "dead" to ProfileTester.ProfileHealth(
                profileId = "dead",
                latencyMs = null,
                state = ProfileTester.HealthState.DEAD.name,
                testedAt = now,
            ),
        )
        val picked = EmergencyConnection.selectVaultProfiles(
            listOf(dead, unknown), health, activeProfileId = null, limit = 1, nowMs = now,
        )
        assertEquals("unknown", picked.first().id)
    }

    @Test
    fun sanitizeStripsDirectRoutingAndSecretsWithFreshId() {
        val dirty = Profile(
            id = "keep-me", name = "m", method = Method.MASQUE,
            routeDirect = "example.com", extraArgs = "--bind 0.0.0.0:1",
            httpProxyPort = 8080, zeroTrustAccessToken = "secret",
        )
        val clean = EmergencyConnection.sanitizeForEmergency(dirty)
        assertEquals("", clean.routeDirect)
        assertEquals("", clean.extraArgs)
        assertEquals(0, clean.httpProxyPort)
        assertEquals("", clean.zeroTrustAccessToken)
        assertTrue(clean.id != dirty.id)
        val alreadyClean = Profile(id = "same", name = "m", method = Method.MASQUE)
        assertEquals(
            "same",
            EmergencyConnection.sanitizeForEmergency(alreadyClean).id,
        )
    }

    @Test
    fun mergeVaultNeverDestroysAndPreservesFallbacks() {
        val profile = xray("v")
        val previous = EmergencyConnection.Vault(
            createdAt = now - 1_000,
            expiresAt = now + 1_000,
            profiles = listOf(profile),
            ipFallbacks = mapOf("v" to "8.8.8.8"),
            manifestEnvelope = "cached",
        )
        // Empty pick: previous vault survives untouched.
        assertEquals(
            previous,
            EmergencyConnection.mergeVault(previous, emptyList(), emptyMap(), now),
        )
        // Refresh with no new resolution: fallback and manifest kept.
        val refreshed = EmergencyConnection.mergeVault(
            previous, listOf(profile), emptyMap(), now,
        )
        assertNotNull(refreshed)
        assertEquals("8.8.8.8", refreshed.ipFallbacks["v"])
        assertEquals("cached", refreshed.manifestEnvelope)
        // A poisoned/private resolution is never stored.
        val poisoned = EmergencyConnection.mergeVault(
            null, listOf(profile), mapOf("v" to "192.168.1.5"), now,
        )
        assertNotNull(poisoned)
        assertTrue(poisoned.ipFallbacks.isEmpty())
        // Hostname changed: the old fallback no longer belongs to it.
        val moved = EmergencyConnection.mergeVault(
            previous,
            listOf(profile.copy(xrayAddress = "moved.example.com")),
            emptyMap(),
            now,
        )
        assertNotNull(moved)
        assertTrue(moved.ipFallbacks.isEmpty())
    }

    @Test
    fun vaultRefreshDecision() {
        val fresh = EmergencyConnection.VaultInfo(
            exists = true, fresh = true, profileCount = 3,
            createdAt = now, expiresAt = now + 1_000,
        )
        assertTrue(!EmergencyConnection.vaultNeedsRefresh(fresh, now))
        assertTrue(
            EmergencyConnection.vaultNeedsRefresh(
                fresh.copy(createdAt = now - 8L * 86_400_000), now,
            ),
        )
        assertTrue(
            EmergencyConnection.vaultNeedsRefresh(
                EmergencyConnection.VaultInfo(), now,
            ),
        )
    }

    @Test
    fun wavesReachMirrorAndSlowStarterInFirstWave() {
        val candidates = mutableListOf<EmergencyConnection.EmergencyCandidate>()
        repeat(12) { i ->
            candidates += EmergencyConnection.EmergencyCandidate(
                xray("vault$i", address = "vault$i.example.com"),
                EmergencyConnection.Origin.VAULT,
            )
        }
        candidates += EmergencyConnection.EmergencyCandidate(
            xray("mirror", Method.TROJAN, address = "mirror.example.com"),
            EmergencyConnection.Origin.MIRROR,
        )
        candidates += EmergencyConnection.EmergencyCandidate(
            Profile(id = "psi", name = "psiphon", method = Method.PSIPHON_ONLY),
            EmergencyConnection.Origin.AETHER_LADDER,
        )
        val waves = EmergencyConnection.buildWaves(
            candidates, EmergencyConnection.Outage.FILTERED,
        )
        val first = waves.first()
        assertTrue(first.any { it.origin == EmergencyConnection.Origin.MIRROR })
        assertTrue(first.any { it.profile.id == "psi" })
        assertTrue(waves.size <= 6)
        assertTrue(waves.flatten().size <= 18)
    }

    @Test
    fun wavesDedupeKeepsBestOriginAndAvoidsSameHost() {
        val vaultCopy = EmergencyConnection.EmergencyCandidate(
            xray("a"), EmergencyConnection.Origin.VAULT,
        )
        val mirrorTwin = EmergencyConnection.EmergencyCandidate(
            xray("b"), EmergencyConnection.Origin.MIRROR,
        )
        val sameHost = EmergencyConnection.EmergencyCandidate(
            xray("c", Method.TROJAN), EmergencyConnection.Origin.MIRROR,
        )
        val waves = EmergencyConnection.buildWaves(
            listOf(mirrorTwin, sameHost, vaultCopy),
            EmergencyConnection.Outage.FILTERED,
        )
        val flat = waves.flatten()
        assertEquals(2, flat.size)
        assertTrue(flat.any { it.origin == EmergencyConnection.Origin.VAULT })
    }

    @Test
    fun dnsDownPrefersIpFallbackAndWaveBudgetCoversSlow() {
        val hostname = EmergencyConnection.EmergencyCandidate(
            xray("host"), EmergencyConnection.Origin.VAULT,
        )
        val ip = EmergencyConnection.EmergencyCandidate(
            EmergencyConnection.ipFallbackClone(xray("host2"), "8.8.8.8"),
            EmergencyConnection.Origin.IP_FALLBACK,
        )
        assertTrue(
            EmergencyConnection.candidateRank(
                ip, EmergencyConnection.Outage.DNS_DOWN,
            ) < EmergencyConnection.candidateRank(
                hostname, EmergencyConnection.Outage.DNS_DOWN,
            ),
        )
        val slowWave = listOf(
            EmergencyConnection.EmergencyCandidate(
                Profile(id = "p", name = "p", method = Method.PSIPHON_ONLY),
                EmergencyConnection.Origin.AETHER_LADDER,
            ),
        )
        assertTrue(
            EmergencyConnection.waveBudgetMs(slowWave) >
                ConfigBuilder.budgetSecs(slowWave.first().profile) * 1_000L,
        )
    }

    @Test
    fun tcpScreenScoresAnsweredAboveSilent() {
        val answered = EmergencyConnection.EmergencyCandidate(
            xray("a"), EmergencyConnection.Origin.MIRROR,
        )
        val silent = EmergencyConnection.EmergencyCandidate(
            xray("b", address = "b.example.com"),
            EmergencyConnection.Origin.MIRROR,
        )
        val scored = EmergencyConnection.applyTcpScreen(
            listOf(answered, silent), mapOf("a" to 120L, "b" to null),
        )
        assertTrue(scored[0].score < 0)
        assertTrue(scored[1].score > 0)
    }

    @Test
    fun mirrorSelectionCapsHostsAndRefusesLanEndpoints() {
        assertTrue(
            !EmergencyConnection.isPublicXrayEndpoint(
                xray("lan", address = "192.168.1.10"),
            ),
        )
        assertTrue(
            !EmergencyConnection.isPublicXrayEndpoint(
                xray("local", address = "router.local"),
            ),
        )
        assertTrue(
            EmergencyConnection.isPublicXrayEndpoint(
                xray("pub", address = "cdn.example.com"),
            ),
        )
        val oneHost = (1..10).map { i ->
            xray("h$i").copy(xrayId = "00000000-0000-0000-0000-%012d".format(i))
        }
        val other = listOf(xray("o1", address = "other.example.com"))
        val picked = EmergencyConnection.selectMirrorCandidates(
            listOf(oneHost, other), limit = 24,
        )
        assertTrue(picked.count { it.xrayAddress == "cdn.example.com" } <= 6)
        assertTrue(picked.any { it.id == "o1" })
    }

    @Test
    fun dnsResponseShapeIsChecked() {
        val txid = 0x1234
        val good = ByteArray(32)
        good[0] = 0x12; good[1] = 0x34
        good[2] = 0x81.toByte(); good[3] = 0x80.toByte()
        good[7] = 1 // one answer
        assertTrue(EmergencyConnection.isValidDnsResponse(good, 32, txid))
        val query = good.copyOf()
        query[2] = 0x01 // QR clear: a query, not a response
        assertTrue(!EmergencyConnection.isValidDnsResponse(query, 32, txid))
        val noAnswers = good.copyOf()
        noAnswers[7] = 0
        assertTrue(!EmergencyConnection.isValidDnsResponse(noAnswers, 32, txid))
        assertTrue(!EmergencyConnection.isValidDnsResponse(good, 32, 0x9999))
    }

    @Test
    fun tcpDownUdpUpIsFilteredNotNoRoute() {
        assertEquals(
            EmergencyConnection.Outage.FILTERED,
            EmergencyConnection.classify(
                hasNetwork = true, validated = true, captive = false,
                dnsOk = true, tcpOk = false, udpOk = true,
            ),
        )
    }

    @Test
    fun manifestMirrorOrderMergesSignedRotation() {
        val cached = EmergencyConnection.Manifest(
            version = 1, issuedAt = now, expiresAt = now + 1_000,
            manifestMirrors = listOf(
                "https://mirror.example.com/manifest.json",
                "https://192.168.0.1/manifest.json",
                EmergencyConnection.MANIFEST_MIRRORS.first(),
            ),
            sources = listOf(
                EmergencyConnection.ManifestSource(
                    "s", listOf("https://example.com/c.txt"),
                ),
            ),
        )
        val order = EmergencyConnection.manifestMirrorOrder(cached)
        assertTrue(order.contains("https://mirror.example.com/manifest.json"))
        assertTrue(order.none { it.contains("192.168") })
        assertEquals(order.size, order.distinct().size)
    }

    @Test
    fun shippedManifestVerifiesAgainstPinnedKey() {
        val file = listOf(
            File("../emergency-manifest.json"),
            File("emergency-manifest.json"),
        ).firstOrNull { it.isFile }
        assertNotNull(file)
        val manifest = EmergencyConnection.verifyManifest(file.readText())
        assertNotNull(manifest)
        assertTrue(manifest.sources.size >= 13)
        val bundled = java.io.File(
            "src/main/assets/emergency-manifest.json",
        ).readText()
        assertTrue(
            bundled.trim() == file.readText().trim(),
            "bundled asset must match the shipped manifest",
        )
        assertTrue(manifest.sources.all { it.urls.size >= 4 })
        assertTrue(manifest.expiresAt > System.currentTimeMillis())
    }

    @Test
    fun dnsAAnswersAreParsedAndPrivateAnswersRefused() {
        val txid = 0x2222
        val response = mutableListOf<Byte>()
        fun u16(v: Int) {
            response += (v shr 8).toByte(); response += v.toByte()
        }
        u16(txid); u16(0x8180); u16(1); u16(2); u16(0); u16(0)
        // Question: example.com A IN
        response += 7; "example".forEach { response += it.code.toByte() }
        response += 3; "com".forEach { response += it.code.toByte() }
        response += 0; u16(1); u16(1)
        // Answer 1: pointer to question, A 8.8.8.8
        response += 0xC0.toByte(); response += 12
        u16(1); u16(1); u16(0); u16(60); u16(4)
        listOf(8, 8, 8, 8).forEach { response += it.toByte() }
        // Answer 2: pointer, A 192.168.1.1 (must be refused)
        response += 0xC0.toByte(); response += 12
        u16(1); u16(1); u16(0); u16(60); u16(4)
        listOf(192, 168, 1, 1).forEach { response += it.toByte() }
        val bytes = response.toByteArray()
        assertEquals(
            listOf("8.8.8.8"),
            EmergencyConnection.parseDnsAAnswers(bytes, bytes.size, txid),
        )
        assertEquals(
            listOf("8.8.8.8", "1.1.1.1"),
            EmergencyConnection.publicIpList("8.8.8.8,192.168.1.1,1.1.1.1,8.8.8.8"),
        )
    }

    @Test
    fun measuredPortsAndTlsShapeRanking() {
        val diagnosis = EmergencyConnection.Diagnosis(
            outage = EmergencyConnection.Outage.FILTERED,
            dnsOk = true, tcpOk = true, udpOk = true, measured = true,
            probes = listOf(
                EmergencyConnection.ProbeResult(
                    EmergencyConnection.ProbeKind.TCP_443, false,
                ),
                EmergencyConnection.ProbeResult(
                    EmergencyConnection.ProbeKind.TCP_80, true,
                ),
                EmergencyConnection.ProbeResult(
                    EmergencyConnection.ProbeKind.TCP_853, true,
                ),
                EmergencyConnection.ProbeResult(
                    EmergencyConnection.ProbeKind.TLS_443, false,
                ),
            ),
        )
        fun candidate(profile: Profile) = EmergencyConnection.EmergencyCandidate(
            profile, EmergencyConnection.Origin.MIRROR,
        )
        val on443 = EmergencyConnection.candidateRank(
            candidate(xray("a")), diagnosis.outage, diagnosis,
        )
        val on80 = EmergencyConnection.candidateRank(
            candidate(xray("b").copy(xrayPort = 80)), diagnosis.outage, diagnosis,
        )
        val on853 = EmergencyConnection.candidateRank(
            candidate(xray("c").copy(xrayPort = 853)), diagnosis.outage, diagnosis,
        )
        assertTrue(on80 < on443)
        assertTrue(on853 < on443)

        val tlsDiagnosis = diagnosis.copy(
            probes = listOf(
                EmergencyConnection.ProbeResult(
                    EmergencyConnection.ProbeKind.TCP_443, true,
                ),
                EmergencyConnection.ProbeResult(
                    EmergencyConnection.ProbeKind.TLS_443, false,
                ),
            ),
        )
        val reality = EmergencyConnection.candidateRank(
            candidate(
                xray("r").copy(xraySecurity = XraySecurity.REALITY),
            ),
            tlsDiagnosis.outage, tlsDiagnosis,
        )
        val wsTls = EmergencyConnection.candidateRank(
            candidate(xray("w", transport = XrayTransport.WS)),
            tlsDiagnosis.outage, tlsDiagnosis,
        )
        assertTrue(reality < wsTls)
    }

    @Test
    fun rollingRaceOrderReachesThirtyDiverseCandidates() {
        val candidates = (1..40).map { i ->
            EmergencyConnection.EmergencyCandidate(
                xray("v$i", address = "host$i.example.com")
                    .copy(xrayId = "00000000-0000-0000-0000-%012d".format(i)),
                EmergencyConnection.Origin.MIRROR,
            )
        } + EmergencyConnection.EmergencyCandidate(
            Profile(id = "tor", name = "Tor", method = Method.TOR_ONLY),
            EmergencyConnection.Origin.AETHER_LADDER,
        )
        val order = EmergencyConnection.buildRaceOrder(
            candidates,
            EmergencyConnection.Diagnosis(
                outage = EmergencyConnection.Outage.FILTERED, measured = true,
            ),
            maxCandidates = 30,
        )
        assertEquals(30, order.size)
        assertTrue(order.take(3).any { it.profile.method == Method.TOR_ONLY })
    }

    @Test
    fun udpMatrixCoversProvidersAndSteamRange() {
        val targets = EmergencyConnection.udpProbeTargets()
        val providers = targets.map { it.provider }.toSet()
        assertTrue(
            providers.containsAll(
                listOf(
                    EmergencyConnection.UdpProvider.CLOUDFLARE,
                    EmergencyConnection.UdpProvider.GOOGLE,
                    EmergencyConnection.UdpProvider.HETZNER,
                    EmergencyConnection.UdpProvider.OTHER,
                ),
            ),
        )
        for (provider in providers) {
            val ports = targets.filter { it.provider == provider }
                .map { it.port }.toSet()
            assertTrue(
                ports.containsAll(
                    listOf(53, 443, 27000, 27015, 27100, 27200),
                ),
            )
        }
        assertTrue(targets.any { it.host == "stun.cloudflare.com" })
        assertTrue(targets.any { it.host == "stun.l.google.com" })
    }

    @Test
    fun stunProbePacketsValidate() {
        val tx = ByteArray(12) { it.toByte() }
        val request = EmergencyConnection.buildStunBindingRequest(tx)
        assertEquals(20, request.size)
        val response = request.copyOf()
        response[0] = 0x01; response[1] = 0x01
        assertTrue(
            EmergencyConnection.isValidStunResponse(response, 20, tx),
        )
        val wrongTx = ByteArray(12) { (it + 1).toByte() }
        assertTrue(
            !EmergencyConnection.isValidStunResponse(response, 20, wrongTx),
        )
        assertTrue(
            !EmergencyConnection.isValidStunResponse(request, 20, tx),
        )
    }

    @Test
    fun destinationClassificationByProvider() {
        assertEquals(
            EmergencyConnection.UdpProvider.CLOUDFLARE,
            EmergencyConnection.classifyDestination("104.16.1.2"),
        )
        assertEquals(
            EmergencyConnection.UdpProvider.GOOGLE,
            EmergencyConnection.classifyDestination("8.8.8.8"),
        )
        assertEquals(
            EmergencyConnection.UdpProvider.HETZNER,
            EmergencyConnection.classifyDestination("95.216.10.20"),
        )
        assertEquals(
            EmergencyConnection.UdpProvider.HETZNER,
            EmergencyConnection.classifyDestination("server.your-server.de"),
        )
        assertEquals(
            EmergencyConnection.UdpProvider.OTHER,
            EmergencyConnection.classifyDestination("9.9.9.9"),
        )
        assertEquals(
            EmergencyConnection.UdpProvider.UNKNOWN,
            EmergencyConnection.classifyDestination("host.example.com"),
        )
        assertEquals(
            EmergencyConnection.UdpProvider.CLOUDFLARE,
            EmergencyConnection.providerForProfile(
                Profile(id = "m", name = "m", method = Method.MASQUE),
            ),
        )
    }

    private fun udpDiagnosis(
        vararg rows: EmergencyConnection.UdpProbeResult,
    ) = EmergencyConnection.Diagnosis(
        outage = EmergencyConnection.Outage.FILTERED,
        measured = true,
        udpProbes = rows.toList(),
    )

    private fun udpRow(
        provider: EmergencyConnection.UdpProvider,
        port: Int,
        state: EmergencyConnection.UdpProbeState,
    ) = EmergencyConnection.UdpProbeResult(
        provider, "host", port, "STUN", state,
    )

    @Test
    fun udpMatrixRanksOpenProviderAndSteamRangeFirst() {
        // Report pattern: Cloudflare/Google/Hetzner silent, another
        // destination answers, Steam range reached.
        val diagnosis = udpDiagnosis(
            udpRow(
                EmergencyConnection.UdpProvider.CLOUDFLARE, 443,
                EmergencyConnection.UdpProbeState.NO_ANSWER,
            ),
            udpRow(
                EmergencyConnection.UdpProvider.HETZNER, 443,
                EmergencyConnection.UdpProbeState.NO_ANSWER,
            ),
            udpRow(
                EmergencyConnection.UdpProvider.HETZNER, 27015,
                EmergencyConnection.UdpProbeState.REACHED,
            ),
            udpRow(
                EmergencyConnection.UdpProvider.OTHER, 53,
                EmergencyConnection.UdpProbeState.ANSWERED,
            ),
            udpRow(
                EmergencyConnection.UdpProvider.OTHER, 27015,
                EmergencyConnection.UdpProbeState.REACHED,
            ),
        )
        fun candidate(profile: Profile) =
            EmergencyConnection.EmergencyCandidate(
                profile, EmergencyConnection.Origin.MIRROR,
            )
        val masque = EmergencyConnection.candidateRank(
            candidate(
                Profile(id = "m", name = "m", method = Method.MASQUE),
            ),
            diagnosis.outage, diagnosis,
        )
        val masqueH2 = EmergencyConnection.candidateRank(
            candidate(
                Profile(
                    id = "m2", name = "m2", method = Method.MASQUE,
                    h2 = true,
                ),
            ),
            diagnosis.outage, diagnosis,
        )
        assertTrue(masqueH2 < masque)
        val hySteam = xray("hy", address = "95.216.10.20").copy(
            method = Method.HYSTERIA2, xrayPort = 20000,
            xrayPorts = "20000-30000",
        )
        val hy443 = xray("hy2", address = "95.216.10.20").copy(
            method = Method.HYSTERIA2, xrayPort = 443, xrayPorts = "",
        )
        assertTrue(
            EmergencyConnection.candidateRank(
                candidate(hySteam), diagnosis.outage, diagnosis,
            ) < EmergencyConnection.candidateRank(
                candidate(hy443), diagnosis.outage, diagnosis,
            ),
        )
    }

    @Test
    fun hysteriaHopNarrowsOnlyInsideItsOwnRange() {
        val diagnosis = udpDiagnosis(
            udpRow(
                EmergencyConnection.UdpProvider.HETZNER, 27015,
                EmergencyConnection.UdpProbeState.REACHED,
            ),
        )
        fun candidate(profile: Profile) =
            EmergencyConnection.EmergencyCandidate(
                profile, EmergencyConnection.Origin.MIRROR,
            )
        val wide = xray("hy", address = "95.216.10.20").copy(
            method = Method.HYSTERIA2, xrayPort = 20000,
            xrayPorts = "20000-30000",
        )
        val adapted = EmergencyConnection.adaptCandidateForUdp(
            candidate(wide), diagnosis,
        ).profile
        assertEquals(27015, adapted.xrayPort)
        assertEquals("", adapted.xrayPorts)
        // A hop range that does not include 27015 is untouched:
        // the server does not listen there.
        val narrow = wide.copy(xrayPort = 443, xrayPorts = "443,8443")
        val untouched = EmergencyConnection.adaptCandidateForUdp(
            candidate(narrow), diagnosis,
        ).profile
        assertEquals("443,8443", untouched.xrayPorts)
        assertEquals(443, untouched.xrayPort)
        // Fixed-port Hysteria2 is never moved.
        val fixed = wide.copy(xrayPort = 443, xrayPorts = "")
        assertEquals(
            443,
            EmergencyConnection.adaptCandidateForUdp(
                candidate(fixed), diagnosis,
            ).profile.xrayPort,
        )
    }

    @Test
    fun portScanCoversEveryPortPrioritised() {
        val ports = EmergencyConnection.prioritizedPorts()
        assertEquals(65535, ports.size)
        assertEquals(65535, ports.toSet().size)
        assertEquals(1, ports.min())
        assertEquals(65535, ports.max())
        // Useful and Steam ports are measured long before the
        // exhaustive tail.
        assertTrue(ports.indexOf(443) < 5)
        assertTrue(ports.indexOf(27015) < 100)
        assertTrue(ports.indexOf(27000) < 500)
        assertTrue(ports.indexOf(27200) < 500)
        val progress = EmergencyConnection.PortScanProgress(
            scanned = 262140, total = 524280,
        )
        assertEquals(0.5f, progress.fraction, 0.001f)
    }

    @Test
    fun scannedOpenTcpPortRanksCandidateFirst() {
        val diagnosis = EmergencyConnection.Diagnosis(
            outage = EmergencyConnection.Outage.FILTERED,
            measured = true,
            tcpOpenPorts = mapOf(
                EmergencyConnection.UdpProvider.HETZNER to
                    listOf(27015, 8443),
            ),
            portScanComplete = true,
        )
        fun candidate(profile: Profile) =
            EmergencyConnection.EmergencyCandidate(
                profile, EmergencyConnection.Origin.MIRROR,
            )
        val open = xray("a", address = "95.216.10.20")
            .copy(xrayPort = 27015)
        val shut = xray("b", address = "95.216.10.20")
            .copy(xrayPort = 443)
        assertTrue(
            EmergencyConnection.candidateRank(
                candidate(open), diagnosis.outage, diagnosis,
            ) < EmergencyConnection.candidateRank(
                candidate(shut), diagnosis.outage, diagnosis,
            ),
        )
    }

    @Test
    fun hysteriaPortHoppingIsPreservedAndRendered() {
        val parsed = XrayConfig.parseLink(
            "hysteria2://secret@hy.example.com:20000-30000/?sni=hy.example.com#hy",
        )
        assertNotNull(parsed)
        assertEquals(20000, parsed.xrayPort)
        assertEquals("20000-30000", parsed.xrayPorts)
        val rendered = XrayConfig.configJson(parsed, 1819, false)
        assertTrue(rendered.contains("udpHop"))
        assertTrue(rendered.contains("20000-30000"))
        assertTrue(XrayConfig.shareLink(parsed).contains("mport=20000-30000"))

        val mport = XrayConfig.parseLink(
            "hysteria2://secret@hy.example.com:443/?mport=443,8443&sni=hy.example.com#hy",
        )
        assertNotNull(mport)
        assertEquals("443,8443", mport.xrayPorts)
        assertEquals("", XrayConfig.normalizePortSpec("443,99999"))
        assertEquals("", XrayConfig.normalizePortSpec("443"))
    }
}
