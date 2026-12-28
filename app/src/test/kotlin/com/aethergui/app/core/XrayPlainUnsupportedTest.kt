package com.aethergui.app.core

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Plaintext public VLESS/Trojan vs the bundled Xray v26.11.9: since
 * v26.7.11 the core refuses these at config load and no supported
 * config/env re-allows them, so they are marked unsupported before
 * connect, skipped by the batch tester, and a config-invalid log
 * line is immediately fatal instead of a watchdog retry loop. The
 * error detail must be the real "Failed to start" line, never a
 * deprecation warning.
 */
class XrayPlainUnsupportedTest {

    private val uuid = "b831381d-6324-4d53-ad4f-8cda48b30811"

    private fun reason(link: String) =
        XrayConfig.unsupportedReason(XrayConfig.parseLink(link)!!)

    // ------------------------------------------------- the reported shape ----

    @Test
    fun plainVlessWsPublicIpPort80IsUnsupported() {
        assertEquals(
            XrayConfig.UnsupportedReason.PLAIN_VLESS_PUBLIC,
            reason("vless://$uuid@203.0.113.7:80?encryption=none&security=none&type=ws&host=cdn.example.com&path=%2Fws#free"),
        )
        // Absent security/encryption is the same plaintext shape.
        assertEquals(
            XrayConfig.UnsupportedReason.PLAIN_VLESS_PUBLIC,
            reason("vless://$uuid@vpn.example.com:80?type=ws&path=%2Fws#free"),
        )
        assertEquals(
            XrayConfig.UnsupportedReason.PLAIN_VLESS_PUBLIC,
            reason("vless://$uuid@vpn.example.com:443?encryption=auto&security=none#free"),
        )
    }

    @Test
    fun encryptedVlessShapesStaySupported() {
        assertNull(reason("vless://$uuid@vpn.example.com:443?security=tls&sni=vpn.example.com#a"))
        // AUTO + sni upgrades to TLS, AUTO + pbk to REALITY.
        assertNull(reason("vless://$uuid@vpn.example.com:443?sni=vpn.example.com#a"))
        assertNull(reason("vless://$uuid@vpn.example.com:443?security=reality&sni=www.microsoft.com&pbk=KEY&sid=ab#a"))
        // VLESS Encryption is real encryption even without TLS.
        assertNull(
            reason(
                "vless://$uuid@203.0.113.7:80?security=none&type=ws" +
                    "&encryption=mlkem768x25519plus.native.0rtt.KEY#a",
            ),
        )
    }

    @Test
    fun plainTrojanPublicIsUnsupportedButAutoTrojanIsTls() {
        assertEquals(
            XrayConfig.UnsupportedReason.PLAIN_TROJAN_PUBLIC,
            reason("trojan://pw@tr.example.com:80?security=none&type=ws&path=%2Fws#t"),
        )
        // No security= at all: Trojan is TLS by design (renderer upgrades).
        assertNull(reason("trojan://pw@tr.example.com:443#t"))
        assertNull(reason("trojan://pw@tr.example.com:443?security=tls#t"))
    }

    @Test
    fun selfEncryptingProtocolsAreNotFlagged() {
        val vmess = java.util.Base64.getEncoder().encodeToString(
            """{"v":"2","ps":"n","add":"203.0.113.7","port":"80","id":"$uuid","scy":"auto","net":"ws","tls":""}"""
                .toByteArray(Charsets.UTF_8),
        )
        assertNull(reason("vmess://$vmess"))
        assertNull(reason("ss://aes-256-gcm:pw@203.0.113.7:8388#s"))
        assertNull(reason("hysteria2://pw@hy.example.com:443#h"))
    }

    // ------------------------------------------------- private exemption ----

    @Test
    fun privateAndLocalAddressesStaySupported() {
        for (host in listOf(
            "192.168.1.10", "10.0.0.5", "172.16.0.9", "172.31.255.1",
            "127.0.0.1", "169.254.1.1", "[::1]", "[fd00::1]", "[fe80::1]",
            "[::ffff:192.168.1.10]", "nas", "localhost", "router.lan",
            "server.local", "box.internal", "host.home.arpa",
        )) {
            assertNull(
                reason("vless://$uuid@$host:80?security=none&type=ws#lan"),
                "$host must keep the private/local exemption",
            )
        }
    }

    @Test
    fun publicAddressesAreNotExempt() {
        for (host in listOf(
            "8.8.8.8", "172.32.0.1", "192.169.1.1", "11.0.0.1",
            // CGNAT is NOT private to the core since v26.10.31.
            "100.64.0.1",
            "[2001:db8::1]", "vpn.example.com", "example.co.uk",
        )) {
            assertEquals(
                XrayConfig.UnsupportedReason.PLAIN_VLESS_PUBLIC,
                reason("vless://$uuid@$host:80?security=none&type=ws#pub"),
                "$host is public",
            )
        }
    }

    // ------------------------------------------------- chain hop ----

    @Test
    fun unsupportedHopIsDroppedFromConfig() {
        val main = XrayConfig.parseLink(
            "vless://$uuid@vpn.example.com:443?security=tls&sni=vpn.example.com#main",
        )!!
        val plainHop = XrayConfig.parseLink(
            "vless://$uuid@203.0.113.7:80?security=none&type=ws#hop",
        )!!
        val doc = XrayConfig.config(main, 10808, bindAll = false, hop = plainHop)
        val outbounds = doc["outbounds"]!!.jsonArray
        val tags = outbounds.map { it.jsonObject["tag"]!!.jsonPrimitive.content }
        assertFalse("hop" in tags, "plain public hop must not poison the config")
        assertNull(outbounds[0].jsonObject["proxySettings"])

        // A private plaintext hop is legal and still chains.
        val lanHop = XrayConfig.parseLink(
            "vless://$uuid@192.168.1.10:80?security=none&type=ws#hop",
        )!!
        val chained = XrayConfig.config(main, 10808, bindAll = false, hop = lanHop)
        val chainedTags = chained["outbounds"]!!.jsonArray
            .map { it.jsonObject["tag"]!!.jsonPrimitive.content }
        assertTrue("hop" in chainedTags)
    }

    // ------------------------------------------------- batch skip ----

    @Test
    fun batchTesterSkipsUnsupportedWithoutDialling() = runBlocking {
        val plain = XrayConfig.parseLink(
            "vless://$uuid@203.0.113.7:80?security=none&type=ws#free",
        )!!
        val verdict = ProfileTester.testOne(plain, isLiveActive = false, liveLatencyMs = null)
        assertEquals(ProfileTester.HealthState.UNSUPPORTED, verdict.healthState)
        assertNull(verdict.latencyMs, "no invented TCP number")
    }

    // ------------------------------------------------- log classification ----

    @Test
    fun deprecationWarningsAreNeverFatal() {
        val hostWarning = "2026/12/28 10:00:00.000000 [Warning] common/errors: " +
            "This feature \"host\" in \"headers\" is deprecated, will be removed soon " +
            "and being migrated to independent \"host\"."
        val wsWarning = "2026/12/28 10:00:00.000000 [Warning] common/errors: " +
            "The feature WebSocket transport (with ALPN http/1.1, etc.) is deprecated, " +
            "not recommended for using and might be removed."
        for (line in listOf(hostWarning, wsWarning)) {
            assertTrue(XrayProcess.isDeprecationWarning(line))
            assertFalse(XrayProcess.looksFatal(line), "warning must not become the error: $line")
            assertFalse(XrayProcess.isFailedLine(line))
            assertFalse(XrayProcess.isConfigInvalidLine(line))
        }
    }

    @Test
    fun failedToStartLineIsTheRealVerdictAndConfigInvalid() {
        val failed = "Failed to start: main: failed to load config files: " +
            "[/data/cache/xray-config.json] > infra/conf: failed to build outbound " +
            "config with tag proxy > infra/conf: vless without TLS or other " +
            "encryption is prohibited unless the server address is a private IP or domain"
        assertTrue(XrayProcess.isFailedLine(failed))
        assertTrue(XrayProcess.isConfigInvalidLine(failed))
        assertTrue(XrayProcess.looksFatal(failed))
        assertFalse(XrayProcess.isDeprecationWarning(failed))
    }

    @Test
    fun dialErrorsAreFatalButNotConfigInvalid() {
        val dial = "2026/12/28 10:00:01.000000 [Error] [123] " +
            "transport/internet/websocket: failed to dial to 203.0.113.7:443 > " +
            "context deadline exceeded"
        assertTrue(XrayProcess.looksFatal(dial))
        assertFalse(XrayProcess.isConfigInvalidLine(dial), "dial errors may heal; keep reconnect")
        assertFalse(XrayProcess.isFailedLine(dial))
    }
}
