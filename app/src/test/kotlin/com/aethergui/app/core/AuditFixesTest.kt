package com.aethergui.app.core

import com.aethergui.app.DashboardServer
import com.aethergui.app.service.tcpBufferBytesForRam
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audit-round regressions: proof cache identity, fail-closed fetch
 * policy, dashboard token auth, hev buffer tiers, async writer.
 */
class AuditFixesTest {

    @Test fun proofCacheIsKeyedByConfigIdentityNotJustPort() {
        val cache = SocksProbe.ProofCache()
        cache.bind("config-a")
        cache.record(1819, true, 1_000)
        assertEquals(true, cache.cached(1819, 2_000, 8_000, 0))
        // Same port, different config: the old proof must not pose.
        cache.bind("config-b")
        assertNull(cache.cached(1819, 2_000, 8_000, 0))
        // Stop clears identity: nothing is proven.
        cache.bind("config-b")
        cache.record(1819, true, 2_000)
        cache.bind("")
        assertNull(cache.cached(1819, 2_500, 8_000, 0))
        // Expiry still applies under the same identity.
        cache.bind("config-c")
        cache.record(1819, true, 1_000)
        assertNull(cache.cached(1819, 20_000, 8_000, 0))
        // Failure verdicts cache briefly, then recheck.
        cache.record(1819, false, 1_000)
        assertEquals(false, cache.cached(1819, 2_000, 30_000, 3_000))
        assertNull(cache.cached(1819, 5_000, 30_000, 3_000))
        // A different port never hits.
        cache.record(1819, true, 1_000)
        assertNull(cache.cached(9999, 1_500, 8_000, 0))
    }

    @Test fun profileIdentityKeyTracksWhatItDials() {
        val base = Profile(
            id = "1", name = "NL", method = Method.VLESS,
            xrayAddress = "nl.example.com", xrayPort = 443, xrayId = "uuid-1",
        )
        // Rename / favourite / new id: same dialled identity.
        assertEquals(
            base.identityKey(),
            base.copy(id = "2", name = "renamed", favorite = true).identityKey(),
        )
        // Different server or credential: different identity.
        assertTrue(base.identityKey() != base.copy(xrayAddress = "de.example.com").identityKey())
        assertTrue(base.identityKey() != base.copy(xrayId = "uuid-2").identityKey())
        assertTrue(base.identityKey() != base.copy(method = Method.TROJAN).identityKey())
        // The hash never contains the raw secret.
        assertFalse(base.identityKey().contains("uuid-1"))
    }

    @Test fun fetchFailsClosedWhileTunnelExpected() {
        for (state in listOf(
            ConnectionState.CONNECTED,
            ConnectionState.CONNECTING,
            ConnectionState.DISCONNECTING,
        )) {
            assertTrue(Subscriptions.tunnelExpected(state))
            assertFalse(Subscriptions.directFetchAllowed(state))
        }
        for (state in listOf(ConnectionState.DISCONNECTED, ConnectionState.ERROR)) {
            assertFalse(Subscriptions.tunnelExpected(state))
            assertTrue(Subscriptions.directFetchAllowed(state))
        }
    }

    @Test fun dashboardTokenAuth() {
        val token = "0123456789abcdef0123456789abcdef0123456789abcdef"
        assertTrue(DashboardServer.authorized(token, null, token))
        assertTrue(DashboardServer.authorized(null, "aether_dash=$token", token))
        assertTrue(
            DashboardServer.authorized(null, "other=1; aether_dash=$token", token),
        )
        assertFalse(DashboardServer.authorized(null, null, token))
        assertFalse(DashboardServer.authorized("wrong", null, token))
        assertFalse(DashboardServer.authorized(null, "aether_dash=wrong", token))
        assertFalse(DashboardServer.authorized(token, null, ""))
    }

    @Test fun hevTcpBufferTiers() {
        val gb = 1024L * 1024 * 1024
        assertEquals(1_048_576, tcpBufferBytesForRam(8 * gb))
        assertEquals(1_048_576, tcpBufferBytesForRam(6 * gb))
        // POCO-class 4 GB phones get the full 1 MB matching Xray's
        // policy buffer; hev must not be the bottleneck below it.
        assertEquals(1_048_576, tcpBufferBytesForRam(4 * gb))
        assertEquals(524_288, tcpBufferBytesForRam(2 * gb))
        assertEquals(1_048_576, tcpBufferBytesForRam(0))
        // Never the old 256 KB ceiling again.
        assertTrue(tcpBufferBytesForRam(2 * gb) > 262_144)
    }

    @Test fun asyncWriterCoalescesAndLands() {
        val runs = java.util.concurrent.CopyOnWriteArrayList<Int>()
        repeat(50) { i ->
            AsyncFileWriter.schedule("audit-test") { runs += i }
        }
        assertTrue(AsyncFileWriter.awaitIdle(5_000))
        // Latest write wins; the burst collapsed (never 50 rewrites).
        assertEquals(49, runs.last())
        assertTrue("coalesced, ran ${runs.size}", runs.size < 50)
    }
}
