package com.aethergui.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Auto-failover state machine: visited-set anti-loop, exponential
 * cooldown, attempt cap, deadline, circuit breaker, stale-event
 * inertness and the stable-session reset.
 */
class AutoFailoverTest {

    private fun ref(key: String, timeoutMs: Long = 60_000) =
        AutoFailoverMachine.CandidateRef(key, "p-$key", timeoutMs)

    private fun machine(
        config: AutoFailoverMachine.Config = AutoFailoverMachine.Config(),
    ) = AutoFailoverMachine(config)

    private fun launchOf(
        decision: AutoFailoverMachine.Decision,
    ): AutoFailoverMachine.Decision.Launch =
        decision as AutoFailoverMachine.Decision.Launch

    @Test
    fun failureWalksChainBehindCooldown() {
        val m = machine()
        val first = launchOf(m.start(listOf(ref("a"), ref("b")), 0, true))
        assertEquals("a", first.candidate.targetKey)
        assertEquals(1, first.attempt)

        val second = launchOf(
            m.onFailure("a", AutoFailoverMachine.FailureKind.ATTEMPT_ERROR, 10_000),
        )
        assertEquals("b", second.candidate.targetKey)
        assertEquals(2, second.attempt)
        assertEquals(13_000, second.notBeforeMs)
        assertEquals(
            AutoFailoverMachine.Phase.COOLING_DOWN,
            m.snapshot().phase,
        )

        assertTrue(m.markLaunched("b", second.episodeId, 13_000))
        assertEquals(AutoFailoverMachine.Phase.TRYING, m.snapshot().phase)
        m.onConnected("b", 20_000)
        assertEquals(AutoFailoverMachine.Phase.CONNECTED, m.snapshot().phase)
        assertEquals(setOf("a", "b"), m.snapshot().visitedTargetKeys)
    }

    @Test
    fun visitedTargetsAreNeverRetriedInEpisode() {
        val m = machine()
        m.start(listOf(ref("a"), ref("b"), ref("a")), 0, true)
        launchOf(m.onFailure("a", AutoFailoverMachine.FailureKind.CORE_DIED, 1_000))
        m.markLaunched("b", m.snapshot().episodeId, 4_000)
        val giveUp = m.onFailure(
            "b", AutoFailoverMachine.FailureKind.CORE_DIED, 5_000,
        )
        assertEquals(
            AutoFailoverMachine.Decision.GiveUp(
                AutoFailoverMachine.GiveUpReason.NO_MORE_CANDIDATES,
            ),
            giveUp,
        )
        assertEquals(AutoFailoverMachine.Phase.EXHAUSTED, m.snapshot().phase)
    }

    @Test
    fun attemptCapBoundsLongChains() {
        val m = machine(AutoFailoverMachine.Config(maxAttempts = 3))
        m.start((1..6).map { ref("c$it") }, 0, true)
        var now = 0L
        repeat(2) { step ->
            val decision = launchOf(
                m.onFailure(
                    "c${step + 1}",
                    AutoFailoverMachine.FailureKind.ATTEMPT_ERROR,
                    now,
                ),
            )
            now = decision.notBeforeMs
            assertTrue(m.markLaunched(decision.candidate.targetKey, decision.episodeId, now))
        }
        val giveUp = m.onFailure(
            "c3", AutoFailoverMachine.FailureKind.ATTEMPT_ERROR, now + 1_000,
        )
        assertEquals(
            AutoFailoverMachine.Decision.GiveUp(
                AutoFailoverMachine.GiveUpReason.MAX_ATTEMPTS,
            ),
            giveUp,
        )
    }

    @Test
    fun cooldownDoublesAndCaps() {
        val m = machine(
            AutoFailoverMachine.Config(
                maxAttempts = 6,
                baseCooldownMs = 3_000,
                maxCooldownMs = 10_000,
            ),
        )
        m.start((1..6).map { ref("c$it") }, 0, true)
        val expected = listOf(3_000L, 6_000L, 10_000L, 10_000L)
        var now = 0L
        for ((index, cooldown) in expected.withIndex()) {
            val decision = launchOf(
                m.onFailure(
                    "c${index + 1}",
                    AutoFailoverMachine.FailureKind.TRAFFIC_TIMEOUT,
                    now,
                ),
            )
            assertEquals(now + cooldown, decision.notBeforeMs)
            now = decision.notBeforeMs
            assertTrue(
                m.markLaunched(decision.candidate.targetKey, decision.episodeId, now),
            )
        }
    }

    @Test
    fun coreDeathRetriesSameOnceThenWalks() {
        val m = machine()
        m.start(listOf(ref("a"), ref("b")), 0, true)
        val retry = m.onCoreDeath("a", 5_000)
        assertTrue(retry is AutoFailoverMachine.Decision.RetrySame)
        assertEquals(AutoFailoverMachine.Phase.TRYING, m.snapshot().phase)

        val next = launchOf(m.onCoreDeath("a", 9_000))
        assertEquals("b", next.candidate.targetKey)
    }

    @Test
    fun deadlineTickFailsOverAndCooldownTickLaunches() {
        val m = machine()
        m.start(listOf(ref("a", timeoutMs = 30_000), ref("b")), 0, true)
        assertEquals(AutoFailoverMachine.Decision.None, m.onTick(29_999))
        val next = launchOf(m.onTick(30_000))
        assertEquals("b", next.candidate.targetKey)
        assertEquals(33_000, next.notBeforeMs)
        assertTrue(m.onTick(32_999) is AutoFailoverMachine.Decision.Wait)
        val launched = launchOf(m.onTick(33_000))
        assertEquals("b", launched.candidate.targetKey)
        assertEquals(AutoFailoverMachine.Phase.TRYING, m.snapshot().phase)
    }

    @Test
    fun staleAndDuplicateEventsAreInert() {
        val m = machine()
        m.start(listOf(ref("a"), ref("b")), 0, true)
        // Unknown target, then the real failure, then duplicates of it
        // from the other reporters (watchdog/health/service).
        assertEquals(
            AutoFailoverMachine.Decision.None,
            m.onFailure("zzz", AutoFailoverMachine.FailureKind.CORE_DIED, 1_000),
        )
        launchOf(m.onFailure("a", AutoFailoverMachine.FailureKind.CORE_DIED, 1_000))
        assertEquals(
            AutoFailoverMachine.Decision.None,
            m.onFailure("a", AutoFailoverMachine.FailureKind.ATTEMPT_ERROR, 1_100),
        )
        assertEquals(
            AutoFailoverMachine.Decision.None,
            m.onCoreDeath("a", 1_200),
        )
        assertEquals("b", m.snapshot().currentTargetKey)
        assertEquals(2, m.snapshot().attempt)
    }

    @Test
    fun userStopInvalidatesPendingLaunch() {
        val m = machine()
        m.start(listOf(ref("a"), ref("b")), 0, true)
        val next = launchOf(
            m.onFailure("a", AutoFailoverMachine.FailureKind.HEALTH_LOST, 1_000),
        )
        m.userStop()
        assertFalse(m.markLaunched("b", next.episodeId, 4_000))
        assertEquals(
            AutoFailoverMachine.Decision.None,
            m.onFailure("b", AutoFailoverMachine.FailureKind.CORE_DIED, 5_000),
        )
        assertFalse(m.isActive())
    }

    @Test
    fun circuitBreakerStopsAutomaticEpisodesButNotUserTap() {
        val m = machine(
            AutoFailoverMachine.Config(
                maxEpisodesPerWindow = 2,
                circuitWindowMs = 600_000,
                circuitCooldownMs = 300_000,
            ),
        )
        m.start(listOf(ref("a")), 0, userInitiated = false)
        m.userStop()
        m.start(listOf(ref("a")), 10_000, userInitiated = false)
        m.userStop()
        val blocked = m.start(listOf(ref("a")), 20_000, userInitiated = false)
        assertTrue(blocked is AutoFailoverMachine.Decision.Wait)
        assertEquals(320_000, (blocked as AutoFailoverMachine.Decision.Wait).untilMs)

        // Explicit user intent still launches, bounded per episode.
        val user = m.start(listOf(ref("a")), 30_000, userInitiated = true)
        assertTrue(user is AutoFailoverMachine.Decision.Launch)
    }

    @Test
    fun stableSessionHealthLossStartsFreshRound() {
        val m = machine(
            AutoFailoverMachine.Config(stableResetMs = 600_000),
        )
        m.start(listOf(ref("a"), ref("b")), 0, true)
        m.onConnected("a", 10_000)
        // Ten stable minutes later the tunnel dies: b launches, and
        // a is excluded for this round only.
        val next = launchOf(
            m.onFailure(
                "a",
                AutoFailoverMachine.FailureKind.HEALTH_LOST,
                10_000 + 600_000,
            ),
        )
        assertEquals("b", next.candidate.targetKey)
        assertEquals(setOf("a", "b"), m.snapshot().visitedTargetKeys)
        m.markLaunched("b", next.episodeId, next.notBeforeMs)
        m.onConnected("b", next.notBeforeMs + 5_000)
        // b also stable, then dies: a is eligible again in the new round.
        val back = launchOf(
            m.onFailure(
                "b",
                AutoFailoverMachine.FailureKind.HEALTH_LOST,
                next.notBeforeMs + 5_000 + 600_000,
            ),
        )
        assertEquals("a", back.candidate.targetKey)
    }

    @Test
    fun unstableHealthLossKeepsVisitedSet() {
        val m = machine()
        m.start(listOf(ref("a"), ref("b")), 0, true)
        m.onConnected("a", 10_000)
        val next = launchOf(
            m.onFailure("a", AutoFailoverMachine.FailureKind.HEALTH_LOST, 70_000),
        )
        assertEquals("b", next.candidate.targetKey)
        m.markLaunched("b", next.episodeId, next.notBeforeMs)
        val giveUp = m.onFailure(
            "b", AutoFailoverMachine.FailureKind.HEALTH_LOST, next.notBeforeMs + 1_000,
        )
        assertTrue(giveUp is AutoFailoverMachine.Decision.GiveUp)
    }

    @Test
    fun networkChangeInvalidatesEpisode() {
        val m = machine()
        m.start(listOf(ref("a"), ref("b")), 0, true)
        assertTrue(m.networkChanged())
        assertFalse(m.isActive())
        assertEquals(
            AutoFailoverMachine.Decision.None,
            m.onFailure("a", AutoFailoverMachine.FailureKind.CORE_DIED, 1_000),
        )
        assertFalse(m.networkChanged())
    }

    @Test
    fun emptyChainGivesUpHonestly() {
        val m = machine()
        assertEquals(
            AutoFailoverMachine.Decision.GiveUp(
                AutoFailoverMachine.GiveUpReason.NO_CANDIDATES,
            ),
            m.start(emptyList(), 0, true),
        )
    }
}
