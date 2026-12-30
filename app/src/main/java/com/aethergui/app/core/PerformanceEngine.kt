package com.aethergui.app.core

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToLong

/**
 * Pure performance decisions shared by connection racing, ready-backup
 * selection, per-network ranking and adaptive health probing.
 *
 * Nothing here invents a measurement: every score is a deterministic
 * combination of samples the app really observed (gate proof, RTT,
 * jitter, throughput, failures and battery drain). Missing samples stay
 * neutral instead of being treated as fast.
 */
object PerformanceEngine {

    data class RouteSample(
        val successes: Int = 0,
        val failures: Int = 0,
        val consecutiveFailures: Int = 0,
        val ewmaLatencyMs: Long = -1,
        val ewmaJitterMs: Long = -1,
        val ewmaThroughputBps: Long = -1,
        /** Percent of battery per hour while this route was live; -1 unknown. */
        val ewmaBatteryPctPerHour: Double = -1.0,
        val lastSuccessAtMs: Long = 0,
        val updatedAtMs: Long = 0,
    )

    /** Lower is better. Unknown metrics contribute a neutral penalty. */
    fun routeScore(sample: RouteSample, nowMs: Long): Double {
        val attempts = sample.successes + sample.failures
        val successRate = if (attempts == 0) 0.5
            else sample.successes.toDouble() / attempts.toDouble()
        val latency = if (sample.ewmaLatencyMs > 0) sample.ewmaLatencyMs.toDouble() else 900.0
        val jitter = if (sample.ewmaJitterMs >= 0) sample.ewmaJitterMs.toDouble() else 120.0
        // Throughput is a tie-breaker, never a substitute for proof:
        // log scale so 100 Mbps does not erase a 2 s latency.
        val throughputBonus = if (sample.ewmaThroughputBps > 0) {
            ln(1.0 + sample.ewmaThroughputBps / 1_000_000.0) * 45.0
        } else 0.0
        val batteryPenalty = if (sample.ewmaBatteryPctPerHour >= 0) {
            sample.ewmaBatteryPctPerHour.coerceAtMost(30.0) * 8.0
        } else 40.0
        val ageHours = if (sample.lastSuccessAtMs > 0) {
            ((nowMs - sample.lastSuccessAtMs).coerceAtLeast(0) / 3_600_000.0)
        } else 24.0 * 14
        val freshnessPenalty = ln(1.0 + ageHours) * 18.0
        return latency + jitter * 1.7 +
            (1.0 - successRate) * 1_800.0 +
            sample.consecutiveFailures * 900.0 +
            batteryPenalty + freshnessPenalty - throughputBonus
    }

    fun ewmaLong(previous: Long, sample: Long?, alpha: Double = 0.3): Long = when {
        sample == null || sample < 0 -> previous
        previous < 0 -> sample
        else -> ((1 - alpha) * previous + alpha * sample).roundToLong().coerceAtLeast(0)
    }

    fun ewmaDouble(previous: Double, sample: Double?, alpha: Double = 0.3): Double = when {
        sample == null || sample < 0 || sample.isNaN() -> previous
        previous < 0 -> sample
        else -> (1 - alpha) * previous + alpha * sample
    }

    fun jitter(previousRttMs: Long?, rttMs: Long): Long? =
        previousRttMs?.takeIf { it > 0 && rttMs > 0 }?.let { abs(rttMs - it) }

    /**
     * Candidates worth racing at once: at most three, one per profile
     * identity (parallel cores sharing an identity directory would race
     * each other, not the network), slow warm-up families excluded from
     * the parallel wave and left to the sequential failover chain.
     */
    fun raceWave(candidates: List<BestConnectionPlanner.Candidate>): List<BestConnectionPlanner.Candidate> =
        candidates.asSequence()
            .filter { it.profile.method !in setOf(
                Method.TOR, Method.TOR_ONLY, Method.TOR_REVERSE,
                Method.PSIPHON, Method.PSIPHON_ONLY, Method.PSIPHON_REVERSE,
                Method.ZERO_TRUST,
            ) }
            .distinctBy { it.profile.id }
            .take(3)
            .toList()

    /** First distinct candidate behind the live one: the ready backup. */
    fun readyBackup(
        candidates: List<BestConnectionPlanner.Candidate>,
        liveTargetKey: String?,
        liveProfileId: String?,
    ): BestConnectionPlanner.Candidate? = candidates.firstOrNull {
        it.targetKey != liveTargetKey && it.profile.id != liveProfileId
    }

    enum class HealthCadence { RELAXED, NORMAL, URGENT }

    data class HealthPlan(
        val cadence: HealthCadence,
        /** Multiplier over the user's configured interval. */
        val intervalMultiplier: Double,
        /** Real-traffic ticks that may skip an active probe. */
        val maxTrafficSkips: Int,
    )

    /**
     * Adaptive probing: flowing real traffic is liveness proof, so a
     * stable busy tunnel probes rarely; an idle or degrading tunnel
     * probes at/above the configured cadence so black-hole detection
     * never widens when it matters.
     */
    fun healthPlan(
        trafficAdvanced: Boolean,
        misses: Int,
        rttMs: Long?,
        highPingMs: Long,
        stableTicks: Int,
        batterySaver: Boolean,
    ): HealthPlan = when {
        misses > 0 -> HealthPlan(HealthCadence.URGENT, 0.5, 0)
        rttMs != null && highPingMs > 0 && rttMs > highPingMs ->
            HealthPlan(HealthCadence.URGENT, 0.5, 0)
        trafficAdvanced && stableTicks >= 3 ->
            HealthPlan(
                HealthCadence.RELAXED,
                if (batterySaver) 3.0 else 2.0,
                if (batterySaver) 5 else 3,
            )
        trafficAdvanced -> HealthPlan(HealthCadence.NORMAL, 1.0, 2)
        else -> HealthPlan(HealthCadence.NORMAL, 1.0, 0)
    }
}
