package com.aethergui.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Priority 4/5: leak-shield honesty states + sanitized bug reports.
 *
 * Shield: unknown must never read as protected, SOCKS is partial,
 * DNS/IPv6/kill-switch stay unproven, whitelist-empty is exposed.
 * Redactor: adversarial samples - every secret shape the cores and
 * share links produce must be gone, while benign log facts survive.
 */
class LeakShieldBugReportTest {

    private fun input(
        state: ConnectionState = ConnectionState.CONNECTED,
        mode: TrafficMode? = TrafficMode.VPN,
        exit: IpInfo? = IpInfo(ip = "104.28.0.1", loc = "DE", warp = "on"),
        origin: IpInfo? = IpInfo(ip = "5.0.0.1", loc = "IR"),
        ipLookup: Boolean = true,
        splitMode: SplitMode = SplitMode.BLACKLIST,
        splitCount: Int = 0,
        smartBypass: Boolean = false,
        routeDirectCount: Int = 0,
        dns: String = "1.1.1.1,8.8.8.8",
    ) = LeakShield.Input(
        connectionState = state,
        mode = mode,
        exitIp = exit,
        originIp = origin,
        ipLookupEnabled = ipLookup,
        splitMode = splitMode,
        splitPackageCount = splitCount,
        smartIranianBypass = smartBypass,
        routeDirectCount = routeDirectCount,
        dnsServersRaw = dns,
    )

    // ------------------------------------------------------ shield --

    @Test
    fun measuredDifferentExitProvesIpRowOnlyNeverOverall() {
        val report = LeakShield.evaluate(input())
        assertEquals(
            LeakShield.ShieldState.PROVEN,
            report.row(LeakShield.RowKind.IP).state,
        )
        assertEquals(
            LeakShield.Reason.IP_MEASURED_DIFFERENT,
            report.row(LeakShield.RowKind.IP).reason,
        )
        assertEquals("DE", report.row(LeakShield.RowKind.IP).exitCountry)
        // DNS / IPv6 / kill switch are configured, not proven, so the
        // overall verdict must not claim blanket protection.
        assertEquals(LeakShield.ShieldState.PARTIAL, report.overall)
        assertEquals(
            LeakShield.ShieldState.UNKNOWN,
            report.row(LeakShield.RowKind.DNS).state,
        )
        assertEquals(
            LeakShield.ShieldState.UNKNOWN,
            report.row(LeakShield.RowKind.IPV6).state,
        )
        assertEquals(
            LeakShield.ShieldState.UNKNOWN,
            report.row(LeakShield.RowKind.KILL_SWITCH).state,
        )
        assertEquals(
            LeakShield.Reason.KILL_SWITCH_ANDROID_OWNED,
            report.row(LeakShield.RowKind.KILL_SWITCH).reason,
        )
        assertEquals(
            LeakShield.ShieldState.PROVEN,
            report.row(LeakShield.RowKind.SPLIT).state,
        )
    }

    @Test
    fun sameExitAndDirectIsExposed() {
        val report = LeakShield.evaluate(
            input(exit = IpInfo(ip = "5.0.0.1", loc = "IR")),
        )
        assertEquals(LeakShield.ShieldState.EXPOSED, report.overall)
        assertEquals(
            LeakShield.ShieldState.EXPOSED,
            report.row(LeakShield.RowKind.IP).state,
        )
    }

    @Test
    fun unmeasuredAndLookupOffAreUnknownNotProtected() {
        val unmeasured = LeakShield.evaluate(input(origin = null))
        assertEquals(LeakShield.ShieldState.UNKNOWN, unmeasured.overall)
        assertEquals(
            LeakShield.Reason.IP_NOT_MEASURED,
            unmeasured.row(LeakShield.RowKind.IP).reason,
        )
        val lookupOff = LeakShield.evaluate(
            input(ipLookup = false, exit = IpInfo(), origin = null),
        )
        assertEquals(LeakShield.ShieldState.UNKNOWN, lookupOff.overall)
        assertEquals(
            LeakShield.Reason.IP_LOOKUP_OFF,
            lookupOff.row(LeakShield.RowKind.IP).reason,
        )
    }

    @Test
    fun disconnectedIsUnknownEverywhereExceptKillSwitchNote() {
        val report = LeakShield.evaluate(
            input(state = ConnectionState.DISCONNECTED, mode = null),
        )
        assertEquals(LeakShield.ShieldState.UNKNOWN, report.overall)
        assertEquals(
            LeakShield.Reason.NOT_CONNECTED,
            report.row(LeakShield.RowKind.IP).reason,
        )
        assertEquals(
            LeakShield.Reason.KILL_SWITCH_ANDROID_OWNED,
            report.row(LeakShield.RowKind.KILL_SWITCH).reason,
        )
    }

    @Test
    fun socksIsPartialOnEveryTrafficRow() {
        val report = LeakShield.evaluate(input(mode = TrafficMode.SOCKS))
        assertEquals(LeakShield.ShieldState.PARTIAL, report.overall)
        listOf(
            LeakShield.RowKind.IP,
            LeakShield.RowKind.DNS,
            LeakShield.RowKind.IPV6,
        ).forEach { kind ->
            assertEquals(LeakShield.ShieldState.PARTIAL, report.row(kind).state)
            assertEquals(
                LeakShield.Reason.SOCKS_ONLY_PROXY_APPS,
                report.row(kind).reason,
            )
        }
    }

    @Test
    fun splitBypassAndRouteDirectMakeIpPartial() {
        val split = LeakShield.evaluate(input(splitCount = 3))
        assertEquals(LeakShield.ShieldState.PARTIAL, split.overall)
        assertEquals(
            LeakShield.ShieldState.PARTIAL,
            split.row(LeakShield.RowKind.IP).state,
        )
        assertEquals(3, split.row(LeakShield.RowKind.SPLIT).bypassCount)

        // --route-direct bypass was invisible to the old badge.
        val routed = LeakShield.evaluate(input(routeDirectCount = 2))
        assertEquals(LeakShield.ShieldState.PARTIAL, routed.overall)
        assertEquals(
            LeakShield.ShieldState.PARTIAL,
            routed.row(LeakShield.RowKind.SPLIT).state,
        )
        assertEquals(2, routed.row(LeakShield.RowKind.SPLIT).routeDirectCount)

        val smart = LeakShield.evaluate(input(smartBypass = true))
        assertEquals(LeakShield.ShieldState.PARTIAL, smart.overall)
    }

    @Test
    fun whitelistEmptyIsExposedWhitelistChosenIsPartial() {
        val empty = LeakShield.evaluate(
            input(splitMode = SplitMode.WHITELIST, splitCount = 0),
        )
        assertEquals(LeakShield.ShieldState.EXPOSED, empty.overall)
        assertEquals(
            LeakShield.Reason.WHITELIST_EMPTY,
            empty.row(LeakShield.RowKind.IP).reason,
        )
        val chosen = LeakShield.evaluate(
            input(splitMode = SplitMode.WHITELIST, splitCount = 2),
        )
        assertEquals(LeakShield.ShieldState.PARTIAL, chosen.overall)
        assertEquals(
            LeakShield.Reason.SPLIT_WHITELIST,
            chosen.row(LeakShield.RowKind.SPLIT).reason,
        )
    }

    @Test
    fun dnsRowShowsSanitizedBuilderList() {
        val report = LeakShield.evaluate(
            input(dns = "dns.google, 9.9.9.9, not-an-ip"),
        )
        assertEquals(
            listOf("9.9.9.9"),
            report.row(LeakShield.RowKind.DNS).dnsServers,
        )
        val fallback = LeakShield.evaluate(input(dns = ""))
        assertEquals(
            listOf(TunnelLeakGuard.FALLBACK_DNS),
            fallback.row(LeakShield.RowKind.DNS).dnsServers,
        )
    }

    @Test
    fun routeDirectCounting() {
        assertEquals(0, LeakShield.routeDirectCount(""))
        assertEquals(3, LeakShield.routeDirectCount("a.com, 10.0.0.0/8;port:25"))
    }

    // ---------------------------------------------------- redactor --

    private fun assertGone(secret: String, text: String) {
        assertFalse(
            LogRedactor.redact(text).contains(secret),
            "secret survived redaction: $secret in ${LogRedactor.redact(text)}",
        )
    }

    @Test
    fun configLinksAreRemovedWhole() {
        val uuid = "123e4567-e89b-12d3-a456-426614174000"
        assertGone(uuid, "import vless://$uuid@evil.example.com:443?security=reality&pbk=AbCdEfGhIjKlMnOpQrStUvWxYz0123456789abcd#name")
        assertGone("hunter2", "trojan://hunter2@node.example.net:8443?sni=cdn.example.org")
        assertGone("eyJ2IjoiMiIsInBzIjoi", "vmess://eyJ2IjoiMiIsInBzIjoieCIsImFkZCI6ImV2aWwuZXhhbXBsZS5jb20ifQ==")
        assertGone("YWVzLTI1Ni1nY206cGFzc3dvcmQ", "ss://YWVzLTI1Ni1nY206cGFzc3dvcmQ@1.2.3.4:8388#x")
        assertGone("obfspass", "hysteria2://obfspass@hy.example.com:443?obfs=salamander&obfs-password=obfspass")
        assertGone("user:pass", "socks5://user:pass@proxy.example.com:1080")
        val out = LogRedactor.redact("got vless://$uuid@h.example.com:443 ok")
        assertTrue(out.contains(LogRedactor.CONFIG))
        assertTrue(out.startsWith("got "))
        assertTrue(out.endsWith(" ok"))
    }

    @Test
    fun urlsAndSubscriptionTokensAreRemoved() {
        assertGone("SECRETTOKEN123", "fetch https://sub.example.com/api/v1/client/subscribe?token=SECRETTOKEN123 failed")
        assertGone("sub.example.com", "GET https://sub.example.com/path?x=1")
        assertTrue(
            LogRedactor.redact("see https://example.com/a?b=c now")
                .contains(LogRedactor.URL),
        )
    }

    @Test
    fun secretKeyValuesInEveryShape() {
        assertGone("hunter2", "password=hunter2 retry")
        assertGone("hunter2", "password: hunter2")
        assertGone("hunter2", "the password is hunter2 ok")
        assertGone("hunter2", """{"password":"hunter2","port":443}""")
        assertGone("abc123token", "token = abc123token")
        assertGone("sk-live-123456", "api_key: sk-live-123456")
        assertGone("AbCdEfGhIjKlMnOpQrStUv", "pbk=AbCdEfGhIjKlMnOpQrStUv sid=0123abcd")
        assertGone("0123abcd", "sid=0123abcd")
        assertGone("mysecretvalue", "Authorization: Bearer mysecretvalue")
        assertGone("session=xyz", "Cookie: session=xyz; theme=dark")
        assertGone("dXNlcjpwYXNz", "Authorization: Basic dXNlcjpwYXNz")
    }

    @Test
    fun uuidsIpsHostsEmailsAreRemoved() {
        assertGone("123e4567-e89b-12d3-a456-426614174000", "id 123e4567-e89b-12d3-a456-426614174000 dial")
        assertGone("185.220.101.4", "gateway 185.220.101.4:443 selected")
        assertGone("2606:4700:4700::1111", "dns [2606:4700:4700::1111]:53")
        // No partial prefix may survive either.
        assertGone("2606:4700", "dns [2606:4700:4700::1111]:53")
        assertGone("fe80::1", "iface fe80::1%wlan0 up")
        assertGone("node42.provider.example.com", "dial node42.provider.example.com failed")
        assertGone("user@example.com", "account user@example.com expired")
        // Private LAN addresses go too; loopback stays readable.
        assertGone("192.168.1.50", "peer 192.168.1.50 unreachable")
        assertTrue(
            LogRedactor.redact("exposing socks5 on 127.0.0.1:1819")
                .contains("127.0.0.1:1819"),
        )
    }

    @Test
    fun hostKeyValuesAndTimestamps() {
        assertGone("node42", "sni=node42 host: singlelabel endpoint=10.0.0.9:443")
        assertGone("singlelabel", "host: singlelabel")
        // Clock times are not IPv6 addresses.
        assertEquals(
            "[12:30:45] tunnel up",
            LogRedactor.redact("[12:30:45] tunnel up"),
        )
        assertEquals(
            "the server is down",
            LogRedactor.redact("the server is down"),
        )
    }

    @Test
    fun longOpaqueBlobsAreRemoved() {
        assertGone(
            "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789abcd",
            "reality key AbCdEfGhIjKlMnOpQrStUvWxYz0123456789abcd loaded",
        )
        assertGone(
            "0123456789abcdef0123456789abcdef01234567",
            "hash 0123456789abcdef0123456789abcdef01234567 seen",
        )
    }

    @Test
    fun benignLogFactsSurvive() {
        val line = "[+] tunnel up method=MASQUE version 1.2.5 port 1819 retry 2"
        assertEquals(line, LogRedactor.redact(line))
        val stack = "    at com.aethergui.app.core.ConnectionManager.connect(ConnectionManager.kt:42)"
        assertTrue(LogRedactor.redact(stack).contains("com.aethergui.app"))
        assertTrue(LogRedactor.redact(stack).contains("ConnectionManager.kt"))
        val persian = "اتصال برقرار شد؛ خطای شبکه رخ داد"
        assertEquals(persian, LogRedactor.redact(persian))
    }

    @Test
    fun persianTextAroundSecretsSurvives() {
        val out = LogRedactor.redact("خطا: password=hunter2 در سرور node.example.com")
        assertFalse(out.contains("hunter2"))
        assertFalse(out.contains("node.example.com"))
        assertTrue(out.contains("خطا"))
    }

    // ----------------------------------------------------- builder --

    @Test
    fun builderRedactsByDefaultAndSaysSo() {
        val report = BugReportBuilder.build(
            summary = BugReportSummary(
                appVersionName = "1.2.5",
                appVersionCode = 42,
                connectionState = "CONNECTED",
                method = "VLESS",
                exitCountry = "DE",
            ),
            device = BugReportDevice("Xiaomi", "POCO C75", "14", 34),
            logLines = listOf(
                "dial vless://123e4567-e89b-12d3-a456-426614174000@evil.example.com:443",
                "gateway 185.220.101.4 selected",
            ),
            crashReport = "exception: java.lang.IllegalStateException password=hunter2",
        )
        assertTrue(report.contains("redaction: ON"))
        assertFalse(report.contains("123e4567"))
        assertFalse(report.contains("evil.example.com"))
        assertFalse(report.contains("185.220.101.4"))
        assertFalse(report.contains("hunter2"))
        // Safe summary facts are present.
        assertTrue(report.contains("1.2.5 (42)"))
        assertTrue(report.contains("POCO C75"))
        assertTrue(report.contains("exit country: DE"))
    }

    @Test
    fun builderUnredactedWarnsInHeader() {
        val report = BugReportBuilder.build(
            summary = BugReportSummary(),
            device = BugReportDevice(),
            logLines = listOf("gateway 185.220.101.4"),
            redact = false,
        )
        assertTrue(report.contains("redaction: OFF"))
        assertTrue(report.contains("185.220.101.4"))
    }

    @Test
    fun builderCapsLogTail() {
        val lines = (1..500).map { "line $it" }
        val report = BugReportBuilder.build(
            summary = BugReportSummary(),
            device = BugReportDevice(),
            logLines = lines,
            maxLogLines = 10,
        )
        assertTrue(report.contains("last 10 lines"))
        assertTrue(report.contains("line 500"))
        assertFalse(report.contains("line 490\n"))
    }
}
