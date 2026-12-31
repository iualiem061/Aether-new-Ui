package com.aethergui.app.core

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
}
