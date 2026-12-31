package com.aethergui.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * v1.0.21: pure-JVM tests for the subscription parser - the honest-import
 * promise is that a provider body can never crash or half-apply.
 */
class SubscriptionsTest {

    private val vlessLink =
        "vless://b831381d-6324-4d53-ad4f-8cda48b30811@example.com:443?encryption=none&security=tls&sni=cdn.example.com&type=tcp#MyNode"

    private val trojanLink =
        "trojan://pass123@server9.example.org:8443?security=tls&sni=s9.example.org#Trojan9"

    @Test
    fun parsesRawMultiLineList() {
        val body = listOf("# a comment", "", vlessLink, trojanLink, "not a link").joinToString("\n")
        val parsed = Subscriptions.parseSubscriptionBody(body)
        assertEquals(2, parsed.size)
        assertEquals(Method.VLESS, parsed[0].method)
        assertEquals("example.com", parsed[0].xrayAddress)
        assertEquals(443, parsed[0].xrayPort)
        assertEquals("MyNode", parsed[0].name)
        assertEquals(Method.TROJAN, parsed[1].method)
    }

    @Test
    fun parsesBase64WrappedBody() {
        val body = java.util.Base64.getEncoder()
            .encodeToString(listOf(vlessLink, trojanLink).joinToString("\n").toByteArray(Charsets.UTF_8))
        val parsed = Subscriptions.parseSubscriptionBody(body)
        assertEquals(2, parsed.size)
    }

    @Test
    fun refusesGarbageWithoutThrowing() {
        assertEquals(0, Subscriptions.parseSubscriptionBody("hello world this is not a link").size)
        assertEquals(0, Subscriptions.parseSubscriptionBody("").size)
    }

    @Test
    fun failedLinesAreCountedHonestly() {
        val body = listOf(vlessLink, "junk", "more junk").joinToString("\n")
        assertEquals(2, Subscriptions.countFailedLines(body))
    }

    @Test
    fun extractsLinksGluedToCaptions() {
        // Free-source bodies paste Telegram captions straight onto links.
        val body = listOf(
            "کانفیگ جدید$trojanLink",
            "prefix $vlessLink suffix",
            "junk with no link",
        ).joinToString("\n")
        val parsed = Subscriptions.parseSubscriptionBody(body)
        assertEquals(2, parsed.size)
        assertEquals(1, Subscriptions.countFailedLines(body))
    }

    @Test
    fun parsesWrappedBase64Body() {
        val encoded = java.util.Base64.getMimeEncoder()
            .encodeToString(listOf(vlessLink, trojanLink).joinToString("\n").toByteArray(Charsets.UTF_8))
        assertTrue(encoded.contains("\r\n") || encoded.contains("\n") || encoded.length < 76)
        assertEquals(2, Subscriptions.parseSubscriptionBody(encoded).size)
    }

    @Test
    fun parsesMixedBodyWithBase64BlockAndHeaderUrl() {
        // Header line carrying a URL stands the whole-body base64 decode
        // down; the base64 block line must still expand.
        val block = java.util.Base64.getEncoder()
            .encodeToString(listOf(vlessLink, trojanLink).joinToString("\n").toByteArray(Charsets.UTF_8))
        val body = "# source https://example.com/list\n" + block
        val parsed = Subscriptions.parseSubscriptionBody(body)
        assertEquals(2, parsed.size)
    }

    @Test
    fun dedupeKeyIgnoresNameOnlyChanges() {
        val a = Subscriptions.parseSubscriptionBody(vlessLink).single()
        val b = a.copy(name = "Renamed node")
        assertEquals(Subscriptions.dedupeKey(a), Subscriptions.dedupeKey(b))
        val c = a.copy(xrayPort = 8443)
        assertTrue(Subscriptions.dedupeKey(a) != Subscriptions.dedupeKey(c))
    }
}

/** The latency thresholds are a product decision - lock them down. */
class ProfileThresholdsTest {

    @Test
    fun bucketsFollowTheThresholds() {
        assertEquals(ProfileTester.HealthState.OK, ProfileTester.bucket(1))
        assertEquals(ProfileTester.HealthState.OK, ProfileTester.bucket(150))
        assertEquals(ProfileTester.HealthState.SLOW, ProfileTester.bucket(151))
        assertEquals(ProfileTester.HealthState.SLOW, ProfileTester.bucket(300))
        assertEquals(ProfileTester.HealthState.VERY_SLOW, ProfileTester.bucket(301))
    }
}

/** The ring buffer keeps the last 60 real samples and resets per session. */
class LatencyHistoryTest {

    @Test
    fun capsAtSixtySamples() {
        LatencyHistory.onSessionStart()
        repeat(75) { LatencyHistory.record((it + 1).toLong()) }
        assertEquals(60, LatencyHistory.samples.value.size)
        assertEquals(75L, LatencyHistory.current())
        assertEquals(16L, LatencyHistory.min())
    }

    @Test
    fun ignoresNonPositiveStamps() {
        LatencyHistory.onSessionStart()
        LatencyHistory.record(0)
        LatencyHistory.record(-5)
        assertEquals(0, LatencyHistory.samples.value.size)
    }

    @Test
    fun sessionStartClearsThePage() {
        LatencyHistory.onSessionStart()
        LatencyHistory.record(120)
        LatencyHistory.record(140)
        LatencyHistory.onSessionStart()
        assertEquals(0, LatencyHistory.samples.value.size)
    }
}

class ManualRepositoryTest {
    @Test
    fun githubBlobBecomesRaw() {
        val c = Subscriptions.candidateSubscriptionUrls(
            "https://github.com/owner/repo/blob/main/sub.txt",
        )
        assertEquals("https://raw.githubusercontent.com/owner/repo/main/sub.txt", c.first())
    }

    @Test
    fun clashYamlAutoDetected() {
        val yaml = """
            proxies:
              - name: node1
                type: vless
                server: example.com
                port: 443
                uuid: 11111111-2222-3333-4444-555555555555
                network: ws
                tls: true
                servername: example.com
                ws-opts:
                  path: /ws
                  headers:
                    Host: cdn.example.com
              - name: node2
                type: ss
                server: 203.0.113.7
                port: 8388
                cipher: aes-256-gcm
                password: secret
            proxy-groups:
              - name: auto
                type: select
        """.trimIndent()
        val parsed = Subscriptions.parseSubscriptionBody(yaml)
        assertEquals(2, parsed.size)
    }

    @Test
    fun parsesSubscriptionUserInfoHeader() {
        val info = Subscriptions.parseUserInfo(
            "upload=100; download=200; total=1000; expire=1893456000",
        )
        assertEquals(100L, info?.uploadBytes)
        assertEquals(200L, info?.downloadBytes)
        assertEquals(1000L, info?.totalBytes)
        assertEquals(1893456000L, info?.expireAtSec)
        assertEquals(
            700L,
            Subscriptions.Subscription(
                id = "s", name = "n", url = "https://example.com",
                uploadBytes = 100, downloadBytes = 200, totalBytes = 1000,
            ).remainingBytes,
        )
        assertEquals(null, Subscriptions.parseUserInfo(null))
        assertEquals(null, Subscriptions.parseUserInfo("garbage"))
    }
}
