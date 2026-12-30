package com.aethergui.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Priority 6: the composite config health score must never lie - no
 * number without enough evidence, TCP-only capped and labelled, tunnel
 * proof only from real tunnel outcomes, failures actually costing.
 */
class ConfigHealthScoreTest {

    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L
    private val day = 24 * hour

    private fun tcp(at: Long, ms: Long?) = ConfigHealthScore.TcpSample(
        at = at,
        latencyMs = ms,
        state = when {
            ms == null -> ProfileTester.HealthState.DEAD.name
            ms <= ProfileTester.THRESHOLD_OK_MS -> ProfileTester.HealthState.OK.name
            ms <= ProfileTester.THRESHOLD_SLOW_MS -> ProfileTester.HealthState.SLOW.name
            else -> ProfileTester.HealthState.VERY_SLOW.name
        },
    )

    private fun journal(
        tcp: List<ConfigHealthScore.TcpSample> = emptyList(),
        tunnel: List<ConfigHealthScore.TunnelOutcome> = emptyList(),
    ) = ConfigHealthScore.EvidenceJournal("p1", tcp, tunnel)

    @Test
    fun noEvidenceNoScore() {
        val r = ConfigHealthScore.score(null, now)
        assertNull(r.score)
        assertEquals(ConfigHealthScore.Grade.INSUFFICIENT, r.grade)
        assertEquals(ConfigHealthScore.Evidence.NONE, r.evidence)
        assertTrue(ConfigHealthScore.Reason.NOT_ENOUGH_DATA in r.reasons)
    }

    @Test
    fun singleFastDialIsNotAScore() {
        val r = ConfigHealthScore.score(journal(tcp = listOf(tcp(now - hour, 40))), now)
        assertNull(r.score, "one fast TCP dial must not become a health score")
        assertEquals(ConfigHealthScore.Evidence.TCP_ONLY, r.evidence)
    }

    @Test
    fun singleDeadDialIsNotZero() {
        val r = ConfigHealthScore.score(journal(tcp = listOf(tcp(now - hour, null))), now)
        assertNull(r.score, "one dead dial is an anecdote, not a 0")
    }

    @Test
    fun unknownAndUnsupportedNeverScore() {
        val unknown = ConfigHealthScore.score(
            journal(
                tcp = listOf(
                    ConfigHealthScore.TcpSample(
                        now - hour, null, ProfileTester.HealthState.UNKNOWN.name,
                    ),
                ),
            ),
            now,
        )
        assertNull(unknown.score)
        assertEquals(ConfigHealthScore.Evidence.NONE, unknown.evidence)

        val unsupported = ConfigHealthScore.score(
            journal(
                tcp = listOf(
                    ConfigHealthScore.TcpSample(
                        now - hour, null, ProfileTester.HealthState.UNSUPPORTED.name,
                    ),
                ),
            ),
            now,
        )
        assertNull(unsupported.score)
        assertEquals(ConfigHealthScore.Evidence.UNSUPPORTED, unsupported.evidence)
        assertTrue(ConfigHealthScore.Reason.UNSUPPORTED_CONFIG in unsupported.reasons)
    }

    @Test
    fun staleEvidenceDoesNotScore() {
        val old = (1..5).map { tcp(now - 8 * day - it * hour, 50) }
        val r = ConfigHealthScore.score(journal(tcp = old), now)
        assertNull(r.score, "week-old dials describe history, not health")
        assertTrue(ConfigHealthScore.Reason.STALE_EVIDENCE in r.reasons)
    }

    @Test
    fun tcpOnlyIsCappedAndLabelled() {
        val dials = (1..6).map { tcp(now - it * hour, 45) }
        val r = ConfigHealthScore.score(journal(tcp = dials), now)
        assertNotNull(r.score)
        assertTrue(
            r.score <= ConfigHealthScore.TCP_ONLY_CAP,
            "TCP-only must stay below the top band, was ${r.score}",
        )
        assertEquals(ConfigHealthScore.Evidence.TCP_ONLY, r.evidence)
        assertTrue(ConfigHealthScore.Reason.TCP_ONLY_NOT_TUNNEL_PROVEN in r.reasons)
        assertNull(r.breakdown.tunnel, "no tunnel data, no tunnel component")
    }

    @Test
    fun tunnelProvenCanReachExcellent() {
        val dials = (1..4).map { tcp(now - it * hour, 60) }
        val tunnel = (1..3).map {
            ConfigHealthScore.TunnelOutcome(now - it * hour, proven = true, latencyMs = 70)
        }
        val r = ConfigHealthScore.score(journal(dials, tunnel), now)
        assertNotNull(r.score)
        assertEquals(ConfigHealthScore.Evidence.TUNNEL_PROVEN, r.evidence)
        assertTrue(r.score >= 85, "proven + fast + stable should excel, was ${r.score}")
        assertEquals(ConfigHealthScore.Grade.EXCELLENT, r.grade)
        assertEquals(ConfigHealthScore.Confidence.HIGH, r.confidence)
    }

    @Test
    fun failureAfterProofIsMixedAndCosts() {
        val dials = (1..4).map { tcp(now - it * hour, 60) }
        val proven = listOf(
            ConfigHealthScore.TunnelOutcome(now - 3 * hour, proven = true, latencyMs = 70),
            ConfigHealthScore.TunnelOutcome(now - 2 * hour, proven = true, latencyMs = 70),
        )
        val clean = ConfigHealthScore.score(journal(dials, proven), now)
        val mixed = ConfigHealthScore.score(
            journal(
                dials,
                proven + ConfigHealthScore.TunnelOutcome(now - hour, proven = false),
            ),
            now,
        )
        assertEquals(ConfigHealthScore.Evidence.TUNNEL_MIXED, mixed.evidence)
        assertTrue(
            ConfigHealthScore.Reason.TUNNEL_FAILED_SINCE_PROOF in mixed.reasons,
        )
        assertTrue(
            (mixed.score ?: 100) < (clean.score ?: 0),
            "a failure after proof must cost points",
        )
    }

    @Test
    fun tunnelNeverProvenScoresLowNotNull() {
        val tunnel = (1..3).map {
            ConfigHealthScore.TunnelOutcome(now - it * hour, proven = false)
        }
        val r = ConfigHealthScore.score(journal(tunnel = tunnel), now)
        assertNotNull(r.score, "repeated real failures ARE evidence")
        assertEquals(ConfigHealthScore.Evidence.TUNNEL_FAILED, r.evidence)
        assertEquals(ConfigHealthScore.Grade.POOR, r.grade)
        assertTrue(r.score < 50)
    }

    @Test
    fun repeatedDeadDialsScorePoor() {
        val dials = (1..4).map { tcp(now - it * hour, null) }
        val r = ConfigHealthScore.score(journal(tcp = dials), now)
        assertNotNull(r.score)
        assertEquals(ConfigHealthScore.Grade.POOR, r.grade)
        assertTrue(ConfigHealthScore.Reason.REPEATED_TCP_FAILURES in r.reasons)
        assertEquals(4, r.breakdown.tcpFailures)
    }

    @Test
    fun unstableHistoryScoresBelowStable() {
        val stable = (1..6).map { tcp(now - it * hour, 100) }
        val swingy = listOf(40L, 900L, 50L, 800L, 45L, 950L)
            .mapIndexed { i, ms -> tcp(now - (i + 1) * hour, ms) }
        val a = ConfigHealthScore.score(journal(tcp = stable), now)
        val b = ConfigHealthScore.score(journal(tcp = swingy), now)
        assertNotNull(a.score)
        assertNotNull(b.score)
        assertTrue(b.score < a.score, "swingy ${b.score} must trail stable ${a.score}")
        assertTrue(
            (b.breakdown.stability ?: 100) < (a.breakdown.stability ?: 0),
        )
    }

    @Test
    fun slowConfigScoresBelowFastConfig() {
        val fast = (1..4).map { tcp(now - it * hour, 60) }
        val slow = (1..4).map { tcp(now - it * hour, 290) }
        val a = ConfigHealthScore.score(journal(tcp = fast), now)
        val b = ConfigHealthScore.score(journal(tcp = slow), now)
        assertTrue((b.score ?: 100) < (a.score ?: 0))
        assertEquals(290L, b.breakdown.medianLatencyMs)
    }

    @Test
    fun latencyAnchorsAreMonotonic() {
        val points = listOf(0L, 80L, 150L, 300L, 600L, 1_000L, 2_000L, 5_000L)
            .map { ConfigHealthScore.latencyPoints(it) }
        assertEquals(points.sortedDescending(), points)
        assertEquals(100, points.first())
        assertTrue(points.last() <= 5)
    }

    @Test
    fun verySlowAnswerIsNotAFailure() {
        // Only no-answer counts as failure: a config that answers at
        // 450 ms every time has zero failures, however slow it is.
        val dials = (1..4).map { tcp(now - it * hour, 450) }
        val r = ConfigHealthScore.score(journal(tcp = dials), now)
        assertNotNull(r.score)
        assertEquals(0, r.breakdown.tcpFailures)
        assertEquals(450L, r.breakdown.medianLatencyMs)
        // Legacy DEAD that kept its number answered too.
        val legacy = (1..4).map {
            ConfigHealthScore.TcpSample(
                now - it * hour, 450, ProfileTester.HealthState.DEAD.name,
            )
        }
        val legacyScore = ConfigHealthScore.score(journal(tcp = legacy), now)
        assertEquals(0, legacyScore.breakdown.tcpFailures)
    }

    @Test
    fun recentEvidenceOutweighsOldEvidence() {
        // Same counts, opposite order: failures long ago + answers
        // now must score above answers long ago + failures now.
        val recovered = journal(
            tcp = listOf(
                tcp(now - 6 * day, null), tcp(now - 6 * day + hour, null),
                tcp(now - 6 * day + 2 * hour, null),
                tcp(now - 2 * hour, 80), tcp(now - hour, 80), tcp(now, 80),
            ),
        )
        val died = journal(
            tcp = listOf(
                tcp(now - 6 * day, 80), tcp(now - 6 * day + hour, 80),
                tcp(now - 6 * day + 2 * hour, 80),
                tcp(now - 2 * hour, null), tcp(now - hour, null), tcp(now, null),
            ),
        )
        val a = ConfigHealthScore.score(recovered, now)
        val b = ConfigHealthScore.score(died, now)
        assertNotNull(a.score)
        assertNotNull(b.score)
        assertTrue(
            a.score > b.score,
            "recovered ${a.score} must outscore died ${b.score}",
        )
        assertTrue(
            (a.breakdown.stability ?: 0) > (b.breakdown.stability ?: 100),
        )
    }

    @Test
    fun futureStampsAreIgnored() {
        val dials = (1..4).map { tcp(now + it * hour, 40) }
        val r = ConfigHealthScore.score(journal(tcp = dials), now)
        assertNull(r.score, "evidence from the future is not evidence")
    }
}
