package com.aethergui.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Per-network memory privacy + bookkeeping: salted hashes only, weak
 * identities refused, host addresses masked away, and only a
 * target's own failure demotes it.
 */
class NetworkRouteMemoryTest {

    private val salt = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    private val otherSalt = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210"
    private val now = 1_800_000_000_000L

    private fun wifiParts() = NetworkIdentityHasher.Parts(
        transport = "wifi",
        dnsServers = listOf("192.168.1.1", "8.8.8.8"),
        dhcpServer = "192.168.1.1",
        subnets = listOf("192.168.1.0/24"),
        wifiBand = "5",
        metered = false,
        roaming = false,
    )

    @Test
    fun hashIsDeterministicAndSalted() {
        val hash = NetworkIdentityHasher.hash(salt, wifiParts())
        assertTrue(hash != null && hash.length == 64)
        assertEquals(hash, NetworkIdentityHasher.hash(salt, wifiParts()))
        // Same network, another install: a different key, so common
        // router fingerprints cannot be dictionary-looked-up.
        assertNotEquals(hash, NetworkIdentityHasher.hash(otherSalt, wifiParts()))
        // No raw identity leaks into the key.
        assertTrue(!hash!!.contains("192.168"))
    }

    @Test
    fun canonicalFormIgnoresOrderCaseAndWhitespace() {
        val shuffled = wifiParts().copy(
            transport = " WiFi ",
            dnsServers = listOf("8.8.8.8", "192.168.1.1", "8.8.8.8"),
        )
        assertEquals(
            NetworkIdentityHasher.hash(salt, wifiParts()),
            NetworkIdentityHasher.hash(salt, shuffled),
        )
    }

    @Test
    fun weakOrVpnIdentityIsRefused() {
        // Transport alone, or transport + one part: too many networks
        // would collide into one memory.
        assertNull(
            NetworkIdentityHasher.hash(
                salt,
                NetworkIdentityHasher.Parts(transport = "wifi"),
            ),
        )
        assertNull(
            NetworkIdentityHasher.hash(
                salt,
                NetworkIdentityHasher.Parts(
                    transport = "wifi",
                    subnets = listOf("192.168.1.0/24"),
                ),
            ),
        )
        // Our own tunnel is never "the network".
        assertNull(
            NetworkIdentityHasher.hash(salt, wifiParts().copy(transport = "vpn")),
        )
        // Missing/short salt never hashes unsalted.
        assertNull(NetworkIdentityHasher.hash("", wifiParts()))
        assertNull(NetworkIdentityHasher.hash("abcd", wifiParts()))
    }

    @Test
    fun cellularIdentityUsesOperatorAndDns() {
        val parts = NetworkIdentityHasher.Parts(
            transport = "cellular",
            dnsServers = listOf("10.0.0.1"),
            cellularOperator = "43211",
            subnets = listOf("10.24.0.0/16"),
            metered = true,
            roaming = false,
        )
        assertTrue(NetworkIdentityHasher.isUsable(parts))
        assertTrue(NetworkIdentityHasher.hash(salt, parts) != null)
        // A different operator is a different network memory.
        assertNotEquals(
            NetworkIdentityHasher.hash(salt, parts),
            NetworkIdentityHasher.hash(
                salt, parts.copy(cellularOperator = "43235"),
            ),
        )
    }

    @Test
    fun hostAddressIsMaskedToSubnet() {
        assertEquals(
            "192.168.1.0/24",
            NetworkIdentityHasher.maskedSubnet("192.168.1.37", 24),
        )
        assertEquals(
            "10.0.0.0/8",
            NetworkIdentityHasher.maskedSubnet("10.24.5.6", 8),
        )
        assertEquals(
            "2001:db8:0:0:0:0:0:0/32",
            NetworkIdentityHasher.maskedSubnet("2001:db8:abcd::1", 32),
        )
        assertEquals(
            "fe80:0:0:0:0:0:0:0/64",
            NetworkIdentityHasher.maskedSubnet("fe80::1ff:fe23:4567", 64),
        )
        assertEquals("", NetworkIdentityHasher.maskedSubnet("not-an-ip", 24))
        assertEquals("", NetworkIdentityHasher.maskedSubnet("192.168.1.1", 33))
        assertEquals("", NetworkIdentityHasher.maskedSubnet("999.1.1.1", 24))
    }

    @Test
    fun successAccumulatesAndNewTargetReplaces() {
        var records = emptyMap<String, NetworkRouteMemory.Record>()
        records = NetworkRouteMemoryLogic.recordSuccess(
            records, "hash1", "route:MASQUE|DE", "p1", Method.MASQUE, "DE",
            latencyMs = 800, nowMs = now,
        )
        records = NetworkRouteMemoryLogic.recordSuccess(
            records, "hash1", "route:MASQUE|DE", "p1", Method.MASQUE, "DE",
            latencyMs = 500, nowMs = now + 60_000,
        )
        val record = records.getValue("hash1")
        assertEquals(2, record.successes)
        assertEquals(0, record.consecutiveFailures)
        // EWMA: 0.7*800 + 0.3*500 = 710.
        assertEquals(710, record.ewmaLatencyMs)

        // A different target proves itself: it becomes the memory
        // with clean counters.
        records = NetworkRouteMemoryLogic.recordSuccess(
            records, "hash1", "profile:x1", "x1", Method.VLESS, "",
            latencyMs = 200, nowMs = now + 120_000,
        )
        val replaced = records.getValue("hash1")
        assertEquals("profile:x1", replaced.targetKey)
        assertEquals(1, replaced.successes)
        assertEquals(200, replaced.ewmaLatencyMs)
    }

    @Test
    fun onlyOwnFailureDemotesRememberedTarget() {
        var records = NetworkRouteMemoryLogic.recordSuccess(
            emptyMap(), "hash1", "profile:x1", "x1", Method.VLESS, "",
            latencyMs = 200, nowMs = now,
        )
        // Another config failing on this network says nothing about x1.
        records = NetworkRouteMemoryLogic.recordFailure(
            records, "hash1", "profile:other", now + 1_000,
        )
        assertEquals(0, records.getValue("hash1").consecutiveFailures)

        records = NetworkRouteMemoryLogic.recordFailure(
            records, "hash1", "profile:x1", now + 2_000,
        )
        assertEquals(1, records.getValue("hash1").failures)
        assertEquals(1, records.getValue("hash1").consecutiveFailures)

        // Next success clears the demotion.
        records = NetworkRouteMemoryLogic.recordSuccess(
            records, "hash1", "profile:x1", "x1", Method.VLESS, "",
            latencyMs = null, nowMs = now + 3_000,
        )
        assertEquals(0, records.getValue("hash1").consecutiveFailures)
        assertEquals(2, records.getValue("hash1").successes)
    }

    @Test
    fun latencyEwmaIgnoresUnknownTargetsAndSamples() {
        var records = NetworkRouteMemoryLogic.recordSuccess(
            emptyMap(), "hash1", "profile:x1", "x1", Method.VLESS, "",
            latencyMs = null, nowMs = now,
        )
        assertEquals(-1, records.getValue("hash1").ewmaLatencyMs)
        records = NetworkRouteMemoryLogic.recordLatency(
            records, "hash1", "profile:other", 100, now + 1_000,
        )
        assertEquals(-1, records.getValue("hash1").ewmaLatencyMs)
        records = NetworkRouteMemoryLogic.recordLatency(
            records, "hash1", "profile:x1", 300, now + 2_000,
        )
        assertEquals(300, records.getValue("hash1").ewmaLatencyMs)
        records = NetworkRouteMemoryLogic.recordLatency(
            records, "hash1", "profile:x1", 0, now + 3_000,
        )
        assertEquals(300, records.getValue("hash1").ewmaLatencyMs)
    }

    @Test
    fun pruneCapsNetworksAndExpiresOldRecords() {
        var records = emptyMap<String, NetworkRouteMemory.Record>()
        for (i in 0 until NetworkRouteMemoryLogic.MAX_NETWORKS + 8) {
            records = NetworkRouteMemoryLogic.recordSuccess(
                records, "hash$i", "profile:x$i", "x$i", Method.VLESS, "",
                latencyMs = 100, nowMs = now + i * 1_000L,
            )
        }
        assertEquals(NetworkRouteMemoryLogic.MAX_NETWORKS, records.size)
        // Freshest networks survive.
        assertTrue(records.containsKey("hash${NetworkRouteMemoryLogic.MAX_NETWORKS + 7}"))
        assertTrue(!records.containsKey("hash0"))

        val expired = NetworkRouteMemoryLogic.prune(
            records,
            now + NetworkRouteMemoryLogic.RECORD_TTL_MS + 60_000,
        )
        assertTrue(expired.isEmpty())
    }
}
