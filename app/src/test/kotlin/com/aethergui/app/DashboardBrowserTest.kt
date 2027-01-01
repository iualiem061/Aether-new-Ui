package com.aethergui.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Internal-browser pure logic: address/search resolution, the
 * token-hiding address display, and the fail-closed proxy gate.
 * The one unforgivable bug here is a page loading directly while
 * the UI claims proxy mode, so every unproven state must block.
 */
class DashboardBrowserTest {

    private val port = 45678

    @Test
    fun resolveInputNavigatesHostLikeInput() {
        assertEquals("https://example.com", InternalBrowserLogic.resolveInput("example.com"))
        assertEquals(
            "https://sub.example.co.uk/path?q=1",
            InternalBrowserLogic.resolveInput("sub.example.co.uk/path?q=1"),
        )
        assertEquals(
            "https://example.com:8443/a",
            InternalBrowserLogic.resolveInput("example.com:8443/a"),
        )
        assertEquals(
            "https://example.com/a",
            InternalBrowserLogic.resolveInput("https://example.com/a"),
        )
        // Loopback / IP literals are usually plain-http services.
        assertEquals(
            "http://127.0.0.1:8080/x",
            InternalBrowserLogic.resolveInput("127.0.0.1:8080/x"),
        )
        assertEquals(
            "http://localhost:3000",
            InternalBrowserLogic.resolveInput("localhost:3000"),
        )
        assertEquals(
            "http://192.168.1.1",
            InternalBrowserLogic.resolveInput("192.168.1.1"),
        )
    }

    @Test
    fun resolveInputSearchesEverythingElse() {
        assertEquals(
            "https://duckduckgo.com/?q=hello+world",
            InternalBrowserLogic.resolveInput("hello world"),
        )
        assertEquals(
            "https://duckduckgo.com/?q=example",
            InternalBrowserLogic.resolveInput("example"),
        )
        assertTrue(
            InternalBrowserLogic.resolveInput("فیلترشکن")!!
                .startsWith("https://duckduckgo.com/?q="),
        )
        assertNull(InternalBrowserLogic.resolveInput("   "))
        assertNull(InternalBrowserLogic.resolveInput("ftp://example.com"))
        assertNull(InternalBrowserLogic.resolveInput("file:///etc/passwd"))
    }

    @Test
    fun displayAddressNeverShowsDashboardToken() {
        assertEquals(
            "127.0.0.1:$port",
            InternalBrowserLogic.displayAddress(
                "http://127.0.0.1:$port/?t=secret-token", port,
            ),
        )
        assertEquals("", InternalBrowserLogic.displayAddress("aether://newtab/", port))
        assertEquals("", InternalBrowserLogic.displayAddress("about:blank", port))
        assertEquals("", InternalBrowserLogic.displayAddress(null, port))
        assertEquals(
            "https://example.com/a?b=c",
            InternalBrowserLogic.displayAddress("https://example.com/a?b=c", port),
        )
    }

    @Test
    fun dashboardUrlIsExactLoopbackAndPort() {
        assertTrue(
            InternalBrowserLogic.isDashboardUrl("http://127.0.0.1:$port/?t=x", port),
        )
        assertFalse(
            InternalBrowserLogic.isDashboardUrl("http://127.0.0.1:9999/", port),
        )
        assertFalse(
            InternalBrowserLogic.isDashboardUrl("https://127.0.0.1:$port/", port),
        )
        assertFalse(
            InternalBrowserLogic.isDashboardUrl("http://example.com:$port/", port),
        )
        assertFalse(InternalBrowserLogic.isDashboardUrl("http://127.0.0.1:$port/", 0))
    }

    @Test
    fun proxyStateIsActiveOnlyWhenFullyProven() {
        fun state(
            proxyMode: Boolean = true,
            feature: Boolean = true,
            connected: Boolean = true,
            answers: Boolean = true,
            applied: Boolean = true,
            applying: Boolean = false,
        ) = InternalBrowserLogic.proxyState(
            proxyMode, feature, connected, answers, applied, applying,
        )

        assertEquals(InternalBrowserLogic.ProxyState.PROXY_ACTIVE, state())
        // Every missing proof blocks; none falls back to direct.
        assertEquals(InternalBrowserLogic.ProxyState.PROXY_BLOCKED, state(connected = false))
        assertEquals(InternalBrowserLogic.ProxyState.PROXY_BLOCKED, state(answers = false))
        assertEquals(InternalBrowserLogic.ProxyState.PROXY_BLOCKED, state(applied = false))
        assertEquals(
            InternalBrowserLogic.ProxyState.PROXY_UNSUPPORTED, state(feature = false),
        )
        assertEquals(InternalBrowserLogic.ProxyState.APPLYING, state(applying = true))
        // Direct only by explicit user choice.
        assertEquals(InternalBrowserLogic.ProxyState.DIRECT, state(proxyMode = false))
        assertEquals(
            InternalBrowserLogic.ProxyState.APPLYING,
            state(proxyMode = false, applying = true),
        )
    }

    @Test
    fun requestGateFailsClosedAndProtectsLoopback() {
        val blocked = InternalBrowserLogic.ProxyState.PROXY_BLOCKED
        val active = InternalBrowserLogic.ProxyState.PROXY_ACTIVE
        val direct = InternalBrowserLogic.ProxyState.DIRECT

        // Dashboard always loads (it is loopback and bypassed).
        assertFalse(
            InternalBrowserLogic.shouldBlockRequest(
                blocked, "http://127.0.0.1:$port/api?path=index.json", port,
            ),
        )
        // External blocked until proven, allowed once proven/direct.
        assertTrue(
            InternalBrowserLogic.shouldBlockRequest(
                blocked, "https://example.com/", port,
            ),
        )
        assertTrue(
            InternalBrowserLogic.shouldBlockRequest(
                InternalBrowserLogic.ProxyState.APPLYING,
                "https://example.com/app.js", port,
            ),
        )
        assertTrue(
            InternalBrowserLogic.shouldBlockRequest(
                InternalBrowserLogic.ProxyState.PROXY_UNSUPPORTED,
                "https://example.com/", port,
            ),
        )
        assertFalse(
            InternalBrowserLogic.shouldBlockRequest(
                active, "https://example.com/", port,
            ),
        )
        assertFalse(
            InternalBrowserLogic.shouldBlockRequest(
                direct, "https://example.com/", port,
            ),
        )
        // Other loopback services are unreachable from web tabs in
        // every mode.
        for (state in listOf(blocked, active, direct)) {
            assertTrue(
                InternalBrowserLogic.shouldBlockRequest(
                    state, "http://127.0.0.1:9999/admin", port,
                ),
            )
            assertTrue(
                InternalBrowserLogic.shouldBlockRequest(
                    state, "http://localhost:8080/", port,
                ),
            )
        }
        // Non-http(s) is navigation policy's job, not the gate's.
        assertFalse(
            InternalBrowserLogic.shouldBlockRequest(blocked, "data:text/html,x", port),
        )
    }
}
