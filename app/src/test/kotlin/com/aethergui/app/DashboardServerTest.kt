package com.aethergui.app

import java.io.ByteArrayInputStream
import java.io.File
import java.net.InetAddress
import java.util.zip.GZIPInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Lazy dashboard flags: the initial HTML must not embed/parse all
 * 250 flag SVGs, the /flags/<cc>.svg route must accept only the
 * exact shape (auth/Host guards run before routing in handle()),
 * served SVGs must scale into the approved 40x28 / 34x24 CSS box,
 * and gzip must only be used when the client actually accepts it.
 * Pure JVM: the socket/Android shell around these decisions is thin.
 */
class DashboardServerTest {

    @Test
    fun flagCodeAcceptsOnlyExactFlagPaths() {
        assertEquals("nl", DashboardServer.flagCode("/flags/nl.svg"))
        assertEquals("eu", DashboardServer.flagCode("/flags/eu.svg"))
        // Traversal / shape escapes must never reach assets.
        assertNull(DashboardServer.flagCode("/flags/../dashboard/index.html"))
        assertNull(DashboardServer.flagCode("/flags/%2e%2e/nl.svg"))
        assertNull(DashboardServer.flagCode("/flags/NL.svg"))
        assertNull(DashboardServer.flagCode("/flags/nld.svg"))
        assertNull(DashboardServer.flagCode("/flags/n.svg"))
        assertNull(DashboardServer.flagCode("/flags/nl.svg/extra"))
        assertNull(DashboardServer.flagCode("/flags/nl.png"))
        assertNull(DashboardServer.flagCode("/api"))
        assertNull(DashboardServer.flagCode(null))
    }

    @Test
    fun logoAssetAcceptsOnlyExactLogoPaths() {
        assertEquals("dashboard/logo.png", DashboardServer.logoAsset("/logo.png"))
        assertEquals(
            "dashboard/logo-dark.png",
            DashboardServer.logoAsset("/logo-dark.png"),
        )
        assertNull(DashboardServer.logoAsset("/dashboard/logo.png"))
        assertNull(DashboardServer.logoAsset("/logo.png/extra"))
        assertNull(DashboardServer.logoAsset("/../logo.png"))
        assertNull(DashboardServer.logoAsset(null))
    }

    @Test
    fun acceptsGzipHonoursAdvertisementAndRefusal() {
        assertTrue(DashboardServer.acceptsGzip("gzip"))
        assertTrue(DashboardServer.acceptsGzip("gzip, deflate, br"))
        assertTrue(DashboardServer.acceptsGzip("deflate, GZIP;q=0.8"))
        assertFalse(DashboardServer.acceptsGzip(null))
        assertFalse(DashboardServer.acceptsGzip(""))
        assertFalse(DashboardServer.acceptsGzip("deflate, br"))
        assertFalse(DashboardServer.acceptsGzip("gzip;q=0"))
        assertFalse(DashboardServer.acceptsGzip("gzip; q=0, deflate"))
        // A token merely containing gzip is not gzip.
        assertFalse(DashboardServer.acceptsGzip("xgzip"))
    }

    @Test
    fun gzipRoundTrips() {
        val raw = "<svg>پرچم</svg>".repeat(200).toByteArray(Charsets.UTF_8)
        val gz = DashboardServer.gzip(raw)
        assertTrue(gz.size < raw.size)
        val back = GZIPInputStream(ByteArrayInputStream(gz)).use { it.readBytes() }
        assertTrue(raw.contentEquals(back))
    }

    @Test
    fun normalizeSynthesizesViewBoxAndDropsRootSize() {
        // The 124 width/height-only source flags (e.g. fr.svg).
        val fr = """<svg xmlns="http://www.w3.org/2000/svg" width="900" height="600">""" +
            """<path fill="#CE1126" d="M0 0h900v600H0"/></svg>"""
        val out = DashboardServer.normalizeFlagSvg(fr)
        assertTrue(out.startsWith("""<svg viewBox="0 0 900 600" """), out)
        assertFalse(out.contains("width="), out)
        assertFalse(out.contains("height="), out)
        assertTrue(out.contains("""d="M0 0h900v600H0""""), out)
    }

    @Test
    fun normalizeKeepsExistingViewBoxAndInnerSizes() {
        val nl = """<svg xmlns="http://www.w3.org/2000/svg" width="900" height="600" """ +
            """viewBox="0 0 9 6"><rect width="9" height="6"/></svg>"""
        val out = DashboardServer.normalizeFlagSvg(nl)
        assertTrue(out.contains("""viewBox="0 0 9 6""""), out)
        assertFalse(out.contains("""width="900""""), out)
        assertFalse(out.contains("""height="600""""), out)
        // Inner element sizes are artwork, not the root box.
        assertTrue(out.contains("""<rect width="9" height="6"/>"""), out)
    }

    @Test
    fun authorizedStillGuardsEveryRoute() {
        assertTrue(DashboardServer.authorized("tok", null, "tok"))
        assertTrue(DashboardServer.authorized(null, "aether_dash=tok; x=1", "tok"))
        assertFalse(DashboardServer.authorized(null, null, "tok"))
        assertFalse(DashboardServer.authorized("nope", "aether_dash=nope", "tok"))
        assertFalse(DashboardServer.authorized("", "", ""))
    }

    @Test
    fun initialHtmlEmbedsNoFlagsAndKeepsApprovedSizes() {
        // Unit tests run from the app module dir (or repo root in CI
        // variants); find the asset either way, skip only if absent.
        val candidates = listOf(
            File("src/main/assets/dashboard/index.html"),
            File("app/src/main/assets/dashboard/index.html"),
        )
        val file = candidates.firstOrNull { it.isFile } ?: return
        val html = file.readText()
        assertFalse(html.contains("__AETHER_FLAGS"), "inline flag map is back")
        assertFalse(html.contains("data:image/svg+xml"), "inline flag data URI is back")
        assertTrue(html.contains("__AETHER_FLAG_CODES"), "valid-codes list missing")
        assertTrue(
            html.contains("src:`flags/\${r.toLowerCase()}.svg`"),
            "lazy per-flag src missing",
        )
        // Approved look: 40x28 cards, 34x24 dropdown, eager rows.
        assertTrue(html.contains("width:40px!important;height:28px!important"))
        assertTrue(html.contains("width:34px!important"))
        assertTrue(html.contains("""loading:"eager""""))
        // The whole point: an order of magnitude smaller than the
        // ~5 MB all-flags-inline page.
        assertTrue(
            file.length() < 1_000_000,
            "dashboard html grew back to ${file.length()} bytes",
        )
    }

    @Test
    fun latencyRefusesNonPublicTargetsAndBadPorts() {
        // SSRF guard: loopback/LAN/CGNAT/reserved never get dialed.
        for (ip in listOf("127.0.0.1", "10.0.0.5", "192.168.1.1", "172.16.0.9",
            "169.254.1.1", "100.64.0.1", "198.51.100.7", "224.0.0.1", "::1")) {
            assertFalse(
                DashboardServer.isPublicAddress(InetAddress.getByName(ip)), ip,
            )
        }
        assertTrue(DashboardServer.isPublicAddress(InetAddress.getByName("1.1.1.1")))
        assertTrue(DashboardServer.isPublicAddress(InetAddress.getByName("8.8.8.8")))
        // Bad target: honest JSON, no invented ms.
        assertTrue(DashboardServer.tcpLatencyJson("", 443).contains("bad_target"))
        assertTrue(DashboardServer.tcpLatencyJson("1.1.1.1", 0).contains("bad_target"))
        assertTrue(DashboardServer.tcpLatencyJson("127.0.0.1", 443).contains("not_public"))
    }

    @Test
    fun dashboardHtmlHasRealLatencyButtonNotFakePing() {
        val candidates = listOf(
            File("src/main/assets/dashboard/index.html"),
            File("app/src/main/assets/dashboard/index.html"),
        )
        val file = candidates.firstOrNull { it.isFile } ?: return
        val html = file.readText()
        assertTrue(html.contains("/latency?host="), "latency endpoint call missing")
        assertTrue(html.contains("تست تأخیر TCP"), "FA TCP latency label missing")
        assertTrue(html.contains("Test TCP latency"), "EN TCP latency label missing")
        assertTrue(html.contains("prefers-reduced-motion"), "reduced motion missing")
    }
}
