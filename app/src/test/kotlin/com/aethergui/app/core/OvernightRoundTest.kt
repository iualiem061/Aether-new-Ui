package com.aethergui.app.core

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * v1.2.6 overnight round: pick-fastest honesty (no-answer never ranks, no stale),
 * atomic store persistence, the probe's overall deadline arithmetic,
 * and the narrowed mux / DoH-first DNS tuning. Pure logic only.
 */
class OvernightRoundTest {

    private fun profile(id: String) = Profile(id = id, name = id, method = Method.VLESS)

    private fun health(
        id: String,
        ms: Long?,
        state: ProfileTester.HealthState,
        testedAt: Long,
    ) = ProfileTester.ProfileHealth(id, ms, state.name, testedAt, ProfileTester.ProbeRoute.DIRECT.name)

    // ------------------------------------------------------- ranking --

    @Test
    fun verySlowRanksAfterSlowButStillRanks() {
        val now = 1_000_000_000L
        val verySlow = profile("very")
        val slow = profile("slow")
        val verdicts = mapOf(
            // >300 ms answered: VERY_SLOW with its real number. It
            // ranks after an honest SLOW, but alone it is still a
            // pickable config - only a no-answer is DEAD.
            "very" to health("very", 350, ProfileTester.HealthState.VERY_SLOW, now),
            "slow" to health("slow", 290, ProfileTester.HealthState.SLOW, now),
        )
        assertEquals(
            listOf("slow", "very"),
            ProfileTester.rankCandidates(listOf(verySlow, slow), verdicts, nowMs = now).map { it.id },
        )
        assertEquals(
            "very",
            ProfileTester.fastestProfile(
                listOf(verySlow),
                mapOf("very" to health("very", 350, ProfileTester.HealthState.VERY_SLOW, now)),
                nowMs = now,
            )?.id,
        )
        // A true no-answer still picks nothing.
        assertNull(
            ProfileTester.fastestProfile(
                listOf(verySlow),
                mapOf("very" to health("very", null, ProfileTester.HealthState.DEAD, now)),
                nowMs = now,
            ),
        )
    }

    @Test
    fun staleVerdictsAreExcludedFromRanking() {
        val now = 1_000_000_000L
        val staleFast = profile("stale")
        val freshSlow = profile("fresh")
        val verdicts = mapOf(
            "stale" to health(
                "stale", 40, ProfileTester.HealthState.OK,
                now - ProfileTester.STALE_AFTER_MS - 1,
            ),
            "fresh" to health("fresh", 200, ProfileTester.HealthState.SLOW, now - 60_000),
        )
        assertEquals(
            "fresh",
            ProfileTester.fastestProfile(listOf(staleFast, freshSlow), verdicts, nowMs = now)?.id,
        )
        // Exactly at the boundary still counts; untested (0) never does.
        val edge = mapOf(
            "stale" to health(
                "stale", 40, ProfileTester.HealthState.OK,
                now - ProfileTester.STALE_AFTER_MS,
            ),
        )
        assertEquals(
            "stale",
            ProfileTester.fastestProfile(listOf(staleFast), edge, nowMs = now)?.id,
        )
        val untested = mapOf(
            "stale" to health("stale", 40, ProfileTester.HealthState.OK, 0L),
        )
        assertNull(ProfileTester.fastestProfile(listOf(staleFast), untested, nowMs = now))
    }

    // ---------------------------------------------------- atomic store --

    @Test
    fun atomicWriteKeepsBackupAndSurvivesCorruption() {
        val dir = Files.createTempDirectory("atomic-test").toFile()
        try {
            val file = File(dir, "profiles.json")
            assertTrue(AtomicFile.write(file, "[\"one\"]"))
            assertEquals("[\"one\"]", file.readText())
            assertTrue(AtomicFile.write(file, "[\"two\"]"))
            assertEquals("[\"two\"]", file.readText())
            // Previous document preserved as backup; no temp left behind.
            assertEquals("[\"one\"]", AtomicFile.backupOf(file).readText())
            assertFalse(File(dir, "profiles.json.tmp").exists())
            // Torn/corrupt main file falls back to the backup document.
            file.writeText("[\"torn")
            val decoded = AtomicFile.readDecoded(file) { text ->
                check(text.endsWith("]")) { "corrupt" }
                text
            }
            assertEquals("[\"one\"]", decoded)
            // Both corrupt -> null, never a fabricated document.
            AtomicFile.backupOf(file).writeText("junk")
            assertNull(
                AtomicFile.readDecoded(file) { text ->
                    check(text.endsWith("]")) { "corrupt" }
                    text
                },
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    // --------------------------------------------------------- probe --

    @Test
    fun probeDeadlineArithmetic() {
        val start = 5_000_000_000L
        val deadline = start + 6_000_000_000L // +6 s
        assertEquals(6_000, SocksProbe.remainingMs(deadline, start))
        assertEquals(1_500, SocksProbe.remainingMs(deadline, start + 4_500_000_000L))
        assertTrue(SocksProbe.remainingMs(deadline, deadline + 1) <= 0)
    }

    @Test
    fun clientHelloIsWellFormed() {
        val hello = SocksProbe.clientHello("www.cloudflare.com")
        // TLS record: handshake (0x16), version 0x0301, length covers rest.
        assertEquals(0x16, hello[0].toInt() and 0xFF)
        assertEquals(0x03, hello[1].toInt() and 0xFF)
        val recordLen = ((hello[3].toInt() and 0xFF) shl 8) or (hello[4].toInt() and 0xFF)
        assertEquals(hello.size - 5, recordLen)
        // Handshake header: ClientHello (0x01) + 3-byte length.
        assertEquals(0x01, hello[5].toInt() and 0xFF)
        val hsLen = ((hello[6].toInt() and 0xFF) shl 16) or
            ((hello[7].toInt() and 0xFF) shl 8) or (hello[8].toInt() and 0xFF)
        assertEquals(hello.size - 9, hsLen)
        // SNI hostname rides inside verbatim.
        assertTrue(String(hello, Charsets.US_ASCII).contains("www.cloudflare.com"))
    }

    // ------------------------------------------------------ mux / DNS --

    @Test
    fun muxOnlyInsideTlsOrReality() {
        val tlsWs = Profile(
            id = "a", name = "a", method = Method.VLESS,
            xrayTransport = XrayTransport.WS, xraySecurity = XraySecurity.TLS,
            xrayAddress = "cdn.example.com", xrayPort = 443,
        )
        assertTrue(XrayConfig.muxEligible(tlsWs))
        val plainWs = tlsWs.copy(id = "b", xraySecurity = XraySecurity.NONE)
        assertFalse(XrayConfig.muxEligible(plainWs))
        val realityWs = tlsWs.copy(id = "c", xraySecurity = XraySecurity.REALITY)
        assertTrue(XrayConfig.muxEligible(realityWs))

        val mux = XrayConfig.config(tlsWs, 10808, bindAll = false)["outbounds"]!!
            .jsonArray[0].jsonObject["mux"]!!.jsonObject
        assertEquals("reject", mux["xudpProxyUDP443"]!!.jsonPrimitive.content)
    }

    @Test
    fun dnsIsDohFirstWithTcpFallback() {
        val p = Profile(
            id = "a", name = "a", method = Method.VLESS,
            xrayTransport = XrayTransport.WS, xraySecurity = XraySecurity.TLS,
            xrayAddress = "cdn.example.com", xrayPort = 443,
        )
        val servers = XrayConfig.config(p, 10808, bindAll = false)["dns"]!!
            .jsonObject["servers"]!!.jsonArray
            .map { it.jsonObject["address"]!!.jsonPrimitive.content }
        assertEquals(
            listOf(
                "https://1.1.1.1/dns-query",
                "https://8.8.8.8/dns-query",
                "tcp://1.1.1.1",
                "udp://1.1.1.1",
            ),
            servers,
        )
    }
}
