package com.aethergui.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Accurate-delay plan: one warm-up (excluded) + three measured,
 * median reported, rounded, minimum 1 ms; slow-but-answered is
 * VERY_SLOW reachable, only no-answer is DEAD; badges expire after
 * 30 minutes; ranking never mixes direct and via-tunnel numbers.
 * Pure logic only - no dial, no IP test.
 */
class DelayMeasureTest {

    private fun ms(value: Long) = value * 1_000_000L

    // ------------------------------------------------------------ median --

    @Test
    fun medianIsRoundedWithMinimumOne() {
        assertEquals(110L, DelayMeasure.medianMs(listOf(100.0, 120.0, 110.0)))
        // Even count: mean of the middle pair, rounded - not truncated.
        assertEquals(101L, DelayMeasure.medianMs(listOf(100.0, 101.0)))
        assertEquals(100L, DelayMeasure.medianMs(listOf(99.6, 100.2)))
        // A real round trip is never "0 ms".
        assertEquals(1L, DelayMeasure.medianMs(listOf(0.2)))
        assertEquals(1L, DelayMeasure.medianMs(listOf(0.0, 0.4, 0.49)))
        assertEquals(1L, DelayMeasure.medianMsFromNanos(listOf(400_000L)))
        assertNull(DelayMeasure.medianMs(emptyList()))
        assertNull(DelayMeasure.medianMs(listOf(-5.0)))
        assertNull(DelayMeasure.medianMsFromNanos(emptyList()))
    }

    @Test
    fun warmupIsExcludedFromTheMedian() {
        val attempts = ArrayDeque(listOf(ms(1), ms(100), ms(120), ms(110)))
        var calls = 0
        val result = DelayMeasure.sampleMedianMs {
            calls++
            attempts.removeFirst()
        }
        // The lucky 1 ms warm-up must not drag the median down.
        assertEquals(110L, result)
        assertEquals(DelayMeasure.WARMUP + DelayMeasure.SAMPLES, calls)
    }

    @Test
    fun warmupSuccessAloneIsNoAnswer() {
        val attempts = ArrayDeque<Long?>(listOf(ms(40), null, null, null))
        assertNull(DelayMeasure.sampleMedianMs { attempts.removeFirst() })
    }

    @Test
    fun partialAnswersMedianOfAnswered() {
        val attempts = ArrayDeque<Long?>(listOf(null, ms(90), null, ms(130)))
        assertEquals(110L, DelayMeasure.sampleMedianMs { attempts.removeFirst() })
    }

    @Test
    fun oneOfThreeAnsweringIsLossNotCleanMedian() {
        val attempts = ArrayDeque<Long?>(listOf(null, ms(40), null, null))
        assertNull(DelayMeasure.sampleMedianMs { attempts.removeFirst() })
    }

    @Test
    fun cancellationPropagates() {
        assertFailsWith<kotlinx.coroutines.CancellationException> {
            DelayMeasure.sampleMedianMs {
                throw kotlinx.coroutines.CancellationException("stop")
            }
        }
    }

    // ------------------------------------------------- buckets / badges --

    @Test
    fun verySlowIsReachableDeadIsNoAnswer() {
        assertEquals(ProfileTester.HealthState.OK, ProfileTester.bucket(150))
        assertEquals(ProfileTester.HealthState.SLOW, ProfileTester.bucket(300))
        assertEquals(ProfileTester.HealthState.VERY_SLOW, ProfileTester.bucket(301))
        assertEquals(ProfileTester.HealthState.VERY_SLOW, ProfileTester.bucket(5_000))

        val verySlow = ProfileTester.ProfileHealth(
            "a", 450, ProfileTester.HealthState.VERY_SLOW.name,
            testedAt = 1_000L, route = ProfileTester.ProbeRoute.DIRECT.name,
        )
        assertTrue(verySlow.reachable)
        val dead = verySlow.copy(
            latencyMs = null, state = ProfileTester.HealthState.DEAD.name,
        )
        assertTrue(!dead.reachable)
    }

    @Test
    fun persistedBadgesExpireAfterThirtyMinutes() {
        val now = 10_000_000_000L
        fun verdict(id: String, testedAt: Long) = ProfileTester.ProfileHealth(
            id, 80, ProfileTester.HealthState.OK.name, testedAt,
            ProfileTester.ProbeRoute.DIRECT.name,
        )
        val health = mapOf(
            "fresh" to verdict("fresh", now - 60_000),
            "edge" to verdict("edge", now - ProfileTester.STALE_AFTER_MS),
            "expired" to verdict("expired", now - ProfileTester.STALE_AFTER_MS - 1),
            "future" to verdict("future", now + 60_000),
            "untested" to verdict("untested", 0L),
        )
        assertEquals(
            setOf("fresh", "edge"),
            ProfileTester.pruneExpired(health, now).keys,
        )
        assertTrue(health.getValue("edge").isFresh(now))
        assertTrue(!health.getValue("expired").isFresh(now))
    }

    @Test
    fun legacyDeadWithNumberNormalizesToVerySlow() {
        val legacy = ProfileTester.ProfileHealth(
            "a", 350, ProfileTester.HealthState.DEAD.name, testedAt = 1_000L,
        )
        assertTrue(legacy.reachable, "it answered; the old label lied")
        assertEquals(
            ProfileTester.HealthState.VERY_SLOW,
            legacy.normalized().healthState,
        )
    }

    @Test
    fun parallelismNeverExceedsTwelve() {
        assertEquals(1, ProfileTester.parallelismFor(0))
        assertEquals(6, ProfileTester.parallelismFor(6))
        assertEquals(12, ProfileTester.parallelismFor(7))
        assertEquals(12, ProfileTester.parallelismFor(60))
        assertEquals(12, ProfileTester.parallelismFor(5_000))
    }

    // ------------------------------------------------------------ ranking --

    private fun profile(id: String) = Profile(id = id, name = id, method = Method.VLESS)

    private fun verdict(
        id: String,
        ms: Long?,
        state: ProfileTester.HealthState,
        route: ProfileTester.ProbeRoute,
        at: Long,
    ) = ProfileTester.ProfileHealth(id, ms, state.name, at, route.name)

    @Test
    fun rankingNeverMixesRoutes() {
        val now = 10_000_000_000L
        val profiles = listOf(profile("d1"), profile("d2"), profile("t1"))
        // A full direct batch vs one faster via-tunnel verdict: the
        // via-tunnel number is a different quantity and must not win.
        val directBatch = mapOf(
            "d1" to verdict("d1", 120, ProfileTester.HealthState.OK, ProfileTester.ProbeRoute.DIRECT, now),
            "d2" to verdict("d2", 200, ProfileTester.HealthState.SLOW, ProfileTester.ProbeRoute.DIRECT, now),
            "t1" to verdict("t1", 40, ProfileTester.HealthState.OK, ProfileTester.ProbeRoute.VIA_TUNNEL, now),
        )
        assertEquals(
            listOf("d1", "d2"),
            ProfileTester.rankCandidates(profiles, directBatch, nowMs = now).map { it.id },
        )
        // And the mirror: a via-tunnel batch outranks a stray direct.
        val tunnelBatch = mapOf(
            "d1" to verdict("d1", 40, ProfileTester.HealthState.OK, ProfileTester.ProbeRoute.DIRECT, now),
            "d2" to verdict("d2", 200, ProfileTester.HealthState.SLOW, ProfileTester.ProbeRoute.VIA_TUNNEL, now),
            "t1" to verdict("t1", 120, ProfileTester.HealthState.OK, ProfileTester.ProbeRoute.VIA_TUNNEL, now),
        )
        assertEquals(
            listOf("t1", "d2"),
            ProfileTester.rankCandidates(profiles, tunnelBatch, nowMs = now).map { it.id },
        )
    }

    @Test
    fun verySlowRanksLastButStillRanks() {
        val now = 10_000_000_000L
        val profiles = listOf(profile("slow"), profile("very"))
        val health = mapOf(
            "slow" to verdict("slow", 290, ProfileTester.HealthState.SLOW, ProfileTester.ProbeRoute.DIRECT, now),
            "very" to verdict("very", 450, ProfileTester.HealthState.VERY_SLOW, ProfileTester.ProbeRoute.DIRECT, now),
        )
        assertEquals(
            listOf("slow", "very"),
            ProfileTester.rankCandidates(profiles, health, nowMs = now).map { it.id },
        )
        // Alone, a very-slow answer is still a pickable config.
        assertEquals(
            "very",
            ProfileTester.fastestProfile(
                listOf(profile("very")),
                mapOf("very" to health.getValue("very")),
                nowMs = now,
            )?.id,
        )
    }

    // ------------------------------------------------------- literal check --

    @Test
    fun ipLiteralCheckNeverResolvesNames() {
        assertEquals(4, SocksProbe.ipLiteralBytes("203.0.113.7")?.size)
        assertEquals(16, SocksProbe.ipLiteralBytes("2001:db8::1")?.size)
        assertNull(SocksProbe.ipLiteralBytes("cdn.example.com"))
        assertNull(SocksProbe.ipLiteralBytes("999.1.1.1"))
        assertNull(SocksProbe.ipLiteralBytes("01.2.3.4"))
    }

    @Test
    fun liveTunnelLatencyNeverRanksAsTcp() {
        val now = 10_000_000_000L
        val profiles = listOf(profile("live"), profile("tcp"))
        val health = mapOf(
            "live" to verdict("live", 30, ProfileTester.HealthState.OK, ProfileTester.ProbeRoute.LIVE_TUNNEL, now),
            "tcp" to verdict("tcp", 120, ProfileTester.HealthState.OK, ProfileTester.ProbeRoute.DIRECT, now),
        )
        assertEquals(listOf("tcp"), ProfileTester.rankCandidates(profiles, health, nowMs = now).map { it.id })
    }

    @Test
    fun speedFormatIsDecimalAndPromotes() {
        assertEquals("1.0 MB/s", com.aethergui.app.util.Format.speed(1_000_000.0))
        assertEquals("1.0 MB/s", com.aethergui.app.util.Format.speed(999_600.0))
        assertEquals("0 B/s", com.aethergui.app.util.Format.speed(0.0))
    }

    @Test
    fun speedTestPingStartsNullNotZero() {
        assertNull(SpeedTest.State().pingMs)
    }
}
