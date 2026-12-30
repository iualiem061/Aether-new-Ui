package com.aethergui.app.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Composite per-config health score (priority 6).
 *
 * Why this exists: until now a config only ever carried ONE verdict -
 * [ProfileTester.ProfileHealth], the latest TCP handshake bucket
 * (OK <= 150 ms / SLOW <= 300 ms / VERY_SLOW beyond, DEAD only when
 * nothing answered). [LatencyHistory] and [HealthLog]
 * are real tunnel data, but they are GLOBAL (the live session, whichever
 * profile that was), never attributed to a profile id. So there was no
 * honest way to say "this config is usually good" - only "its endpoint
 * answered a TCP dial once".
 *
 * This file adds the missing per-profile evidence journal and a pure,
 * unit-tested scoring function over it. The honesty rules, in order:
 *
 *  1. A TCP handshake is NOT a tunnel. Evidence is labelled
 *     ([Evidence.TCP_ONLY] vs [Evidence.TUNNEL_PROVEN] / [Evidence.TUNNEL_MIXED]
 *     / [Evidence.TUNNEL_FAILED]) and a TCP-only config is capped below the
 *     top band no matter how fast the dial was - it has never carried a
 *     real byte for us.
 *  2. Insufficient data shows NO number. One fast dial, one dead dial, a
 *     stale verdict, an UNKNOWN (no fixed endpoint) or an UNSUPPORTED
 *     config all yield `score == null` with [Grade.INSUFFICIENT]; the UI
 *     must word that as "not enough evidence yet", never as 0 or 50.
 *  3. Tunnel proof means real bytes: a [TunnelOutcome] with
 *     `proven = true` may only be recorded where the app already demands
 *     real HTTP/TLS bytes through the tunnel (the CONNECTED gate /
 *     [SocksProbe.trafficVerified] health tick), never from a bare
 *     SOCKS CONNECT or a TCP dial. Failures are the matching misses
 *     (gate timeout, health monitor declaring the tunnel dead).
 *  4. Every component is exposed in [Breakdown] so the UI can show WHY,
 *     and [Reason] codes (not prose) let the UI localise the explanation.
 *
 * Integration hooks (deliberately not wired here - shared files):
 *  - `ConfigHealthStore.init(context)` beside `ProfileTester.init` in
 *    ConnectionManager init.
 *  - `ConfigHealthStore.recordTcp(verdict)` where ProfileTester records
 *    verdicts (batch `record(...)` and `testSingle`).
 *  - `ConfigHealthStore.recordTunnel(activeProfileId, proven = true, rttMs)`
 *    ONCE per session at the first real-bytes proof (markConnected /
 *    first successful health tick), and `proven = false` when the connect
 *    gate fails or the health monitor gives up - not on every tick, or a
 *    long session would drown the history.
 *  - `ConfigHealthStore.forget(id)` on profile deletion and
 *    `clearMemory()` in PrivacySweep.wipe, mirroring ProfileTester.
 */
object ConfigHealthScore {

    /** Evidence older than this no longer scores at all (public endpoints churn). */
    const val EVIDENCE_WINDOW_MS = 7L * 24 * 3_600_000L

    /** TCP-only ceiling: fast dials alone can never read "excellent". */
    const val TCP_ONLY_CAP = 74

    /** Minimum TCP dials before a TCP-only number may be shown. */
    const val MIN_TCP_SAMPLES = 3

    /** One TCP dial verdict, as measured by [ProfileTester]. */
    @Serializable
    data class TcpSample(
        val at: Long,
        /** Null only when nothing answered. A slow answer keeps its
         *  number and is never counted as a failure. */
        val latencyMs: Long? = null,
        /** [ProfileTester.HealthState] name; UNKNOWN/UNSUPPORTED never score. */
        val state: String = ProfileTester.HealthState.UNKNOWN.name,
        /** [ProfileTester.ProbeRoute] name the dial rode; "" for
         *  samples recorded before routes existed. */
        val route: String = "",
    )

    /** One real-tunnel outcome for this profile. See honesty rule 3 above. */
    @Serializable
    data class TunnelOutcome(
        val at: Long,
        /** True only when real bytes came back through the tunnel. */
        val proven: Boolean,
        /** Real through-tunnel round trip, when measured. */
        val latencyMs: Long? = null,
    )

    /** Everything known about one profile, newest last, capped by the store. */
    @Serializable
    data class EvidenceJournal(
        val profileId: String,
        val tcp: List<TcpSample> = emptyList(),
        val tunnel: List<TunnelOutcome> = emptyList(),
    )

    /** What kind of proof backs the score - the label the UI must show. */
    enum class Evidence {
        /** Nothing measured (or everything stale). */
        NONE,

        /** Only TCP handshakes; the tunnel itself was never proven. */
        TCP_ONLY,

        /** Real bytes through the tunnel, and no failure since. */
        TUNNEL_PROVEN,

        /** Proven before, but a tunnel failure came after the last proof. */
        TUNNEL_MIXED,

        /** Tunnel attempts on record, none ever proven. */
        TUNNEL_FAILED,

        /** The core refuses this config outright; never dialled, never scored. */
        UNSUPPORTED,
    }

    enum class Grade { EXCELLENT, GOOD, FAIR, POOR, INSUFFICIENT }

    enum class Confidence { NONE, LOW, MEDIUM, HIGH }

    /** Localisable explanation codes; the UI owns the words. */
    enum class Reason {
        NOT_ENOUGH_DATA,
        STALE_EVIDENCE,
        UNSUPPORTED_CONFIG,
        TCP_ONLY_NOT_TUNNEL_PROVEN,
        TUNNEL_PROVEN_RECENTLY,
        TUNNEL_FAILED_SINCE_PROOF,
        TUNNEL_NEVER_PROVEN,
        LOW_LATENCY,
        HIGH_LATENCY,
        STABLE_HISTORY,
        UNSTABLE_HISTORY,
        REPEATED_TCP_FAILURES,
    }

    /** Component scores, each 0..100, null when that input has no data. */
    data class Breakdown(
        val latency: Int?,
        val stability: Int?,
        val tunnel: Int?,
        /** Median of the latencies that fed [latency], for display. */
        val medianLatencyMs: Long?,
        val tcpSamples: Int,
        val tcpFailures: Int,
        val tunnelSuccesses: Int,
        val tunnelFailures: Int,
    )

    data class Result(
        /** 0..100, or null when the evidence cannot honestly carry a number. */
        val score: Int?,
        val grade: Grade,
        val evidence: Evidence,
        val confidence: Confidence,
        val breakdown: Breakdown,
        val reasons: List<Reason>,
        /** Newest evidence stamp considered, 0 when there is none. */
        val lastEvidenceAt: Long,
    ) {
        val hasScore: Boolean get() = score != null
    }

    // ------------------------------------------------------------- scoring

    /**
     * Pure score over one profile's journal. Weights: latency 40,
     * stability/history 30, tunnel proof 30, with honest priors for
     * missing components (see below) - then the TCP-only cap and the
     * insufficient-data gate are applied, in that order of honesty.
     */
    fun score(journal: EvidenceJournal?, nowMs: Long): Result {
        val empty = Breakdown(null, null, null, null, 0, 0, 0, 0)
        if (journal == null) {
            return Result(
                null, Grade.INSUFFICIENT, Evidence.NONE, Confidence.NONE,
                empty, listOf(Reason.NOT_ENOUGH_DATA), 0,
            )
        }

        val floor = nowMs - EVIDENCE_WINDOW_MS
        val tcpAll = journal.tcp.filter { it.at in floor..nowMs }
        val tunnel = journal.tunnel.filter { it.at in floor..nowMs }
            .sortedBy { it.at }
        val lastAt = maxOf(
            tcpAll.maxOfOrNull { it.at } ?: 0L,
            tunnel.maxOfOrNull { it.at } ?: 0L,
            journal.tcp.maxOfOrNull { it.at } ?: 0L,
            journal.tunnel.maxOfOrNull { it.at } ?: 0L,
        )

        // UNSUPPORTED is a verdict about the config, not a measurement:
        // if the newest TCP word is "the core refuses this", never score.
        val newestTcp = journal.tcp.maxByOrNull { it.at }
        if (newestTcp?.state == ProfileTester.HealthState.UNSUPPORTED.name &&
            tunnel.none { it.proven }
        ) {
            return Result(
                null, Grade.INSUFFICIENT, Evidence.UNSUPPORTED, Confidence.NONE,
                empty.copy(tcpSamples = tcpAll.size),
                listOf(Reason.UNSUPPORTED_CONFIG), lastAt,
            )
        }

        // Only dials that actually happened count: OK/SLOW/VERY_SLOW
        // answered with a number; DEAD is a no-answer. UNKNOWN (no
        // endpoint) is not evidence. Failure means ONLY no-answer -
        // a VERY_SLOW answer (or a legacy DEAD that kept its number)
        // is reachable evidence, never a failure.
        val dials = tcpAll.filter {
            it.state == ProfileTester.HealthState.OK.name ||
                it.state == ProfileTester.HealthState.SLOW.name ||
                it.state == ProfileTester.HealthState.VERY_SLOW.name ||
                it.state == ProfileTester.HealthState.DEAD.name
        }.sortedBy { it.at }
        val tcpFailures = dials.count { it.latencyMs == null }
        val tcpLatencies = dials.mapNotNull { it.latencyMs }.filter { it > 0 }
        val tunnelSuccesses = tunnel.count { it.proven }
        val tunnelFailures = tunnel.size - tunnelSuccesses
        val tunnelLatencies = tunnel.filter { it.proven }
            .mapNotNull { it.latencyMs }.filter { it > 0 }

        val evidence = when {
            tunnelSuccesses > 0 && tunnel.lastOrNull()?.proven == true ->
                Evidence.TUNNEL_PROVEN
            tunnelSuccesses > 0 -> Evidence.TUNNEL_MIXED
            tunnelFailures > 0 -> Evidence.TUNNEL_FAILED
            dials.isNotEmpty() -> Evidence.TCP_ONLY
            else -> Evidence.NONE
        }

        // Latency: prefer real through-tunnel round trips when they exist;
        // TCP dial times only describe the handshake, so they are the
        // fallback, and the evidence label says which one fed the number.
        val latencyPool = if (tunnelLatencies.isNotEmpty()) tunnelLatencies else tcpLatencies
        val median = medianOf(latencyPool)
        val latencyScore = median?.let { latencyPoints(it) }

        // Stability: RECENCY-WEIGHTED dial success rate (24 h
        // half-life, so last week's dead dials cannot bury a config
        // that answers now, and yesterday's success cannot cover a
        // config that stopped answering), discounted by jitter
        // (median absolute deviation relative to the median) so a
        // config that swings 40 ms -> 900 ms cannot pose as steady.
        val stabilityScore = if (dials.isEmpty()) {
            null
        } else {
            val successRate = recencyWeightedRate(dials, nowMs) { it.latencyMs != null }
            val jitterPenalty = jitterPenalty(tcpLatencies)
            (successRate * 100.0 - jitterPenalty).roundToInt().coerceIn(0, 100)
        }

        // Tunnel: Laplace-smoothed, recency-weighted proof rate (same
        // 24 h half-life), so 1/1 is promising but not perfect and 0/1
        // is bad but not a death sentence; a trailing run of failures
        // after the last proof costs extra.
        val tunnelScore = if (tunnel.isEmpty()) {
            null
        } else {
            val weightedTotal = tunnel.sumOf { recencyWeight(it.at, nowMs) }
            val weightedProven = tunnel.filter { it.proven }
                .sumOf { recencyWeight(it.at, nowMs) }
            val smoothed = (weightedProven + 1.0) / (weightedTotal + 2.0)
            val trailingFailures = tunnel.takeLastWhile { !it.proven }.size
            (smoothed * 100.0 - trailingFailures * 8.0).roundToInt().coerceIn(0, 100)
        }

        val breakdown = Breakdown(
            latency = latencyScore,
            stability = stabilityScore,
            tunnel = tunnelScore,
            medianLatencyMs = median,
            tcpSamples = dials.size,
            tcpFailures = tcpFailures,
            tunnelSuccesses = tunnelSuccesses,
            tunnelFailures = tunnelFailures,
        )

        // Insufficient-data gate: a number needs either a real tunnel
        // outcome or a small history of dials. One dial - fast or dead -
        // is an anecdote, and stale-only evidence is history, not health.
        val enough = tunnel.isNotEmpty() || dials.size >= MIN_TCP_SAMPLES
        if (!enough) {
            val staleOnly = dials.isEmpty() && tunnel.isEmpty() && lastAt > 0
            return Result(
                null, Grade.INSUFFICIENT, evidence, Confidence.NONE, breakdown,
                listOf(if (staleOnly) Reason.STALE_EVIDENCE else Reason.NOT_ENOUGH_DATA),
                lastAt,
            )
        }

        // Fixed weights (latency 40 / stability 30 / tunnel 30) with
        // honest priors for missing components instead of renormalising:
        // renormalising would let a slow-but-steady TCP-only config tie
        // a fast one at the cap, and would let one tunnel proof with no
        // dials pose as excellent. Priors: unproven tunnel = 35 (the
        // cap then also applies), unknown stability = 50, and latency
        // with attempts but no measured number (all dials dead) = 0 -
        // that is measured failure, not missing data. The Breakdown
        // still reports the raw components as null where there is no
        // data; priors only feed the composite.
        val latencyEffective = latencyScore
            ?: if (dials.isNotEmpty() || tunnel.isNotEmpty()) 0 else 50
        val stabilityEffective = stabilityScore ?: 50
        val tunnelEffective = tunnelScore ?: 35
        var value = (
            latencyEffective * 40.0 +
                stabilityEffective * 30.0 +
                tunnelEffective * 30.0
            ) / 100.0
        if (evidence == Evidence.TCP_ONLY) value = minOf(value, TCP_ONLY_CAP.toDouble())
        val finalScore = value.roundToInt().coerceIn(0, 100)

        val grade = when {
            finalScore >= 85 -> Grade.EXCELLENT
            finalScore >= 70 -> Grade.GOOD
            finalScore >= 50 -> Grade.FAIR
            else -> Grade.POOR
        }
        val confidence = when {
            tunnelSuccesses >= 3 && dials.size >= 3 -> Confidence.HIGH
            tunnel.isNotEmpty() && dials.size >= MIN_TCP_SAMPLES -> Confidence.MEDIUM
            tunnelSuccesses >= 2 || dials.size >= 6 -> Confidence.MEDIUM
            else -> Confidence.LOW
        }

        val reasons = buildList {
            when (evidence) {
                Evidence.TCP_ONLY -> add(Reason.TCP_ONLY_NOT_TUNNEL_PROVEN)
                Evidence.TUNNEL_PROVEN -> add(Reason.TUNNEL_PROVEN_RECENTLY)
                Evidence.TUNNEL_MIXED -> add(Reason.TUNNEL_FAILED_SINCE_PROOF)
                Evidence.TUNNEL_FAILED -> add(Reason.TUNNEL_NEVER_PROVEN)
                else -> Unit
            }
            median?.let {
                if (it <= ProfileTester.THRESHOLD_OK_MS) add(Reason.LOW_LATENCY)
                if (it > ProfileTester.THRESHOLD_SLOW_MS) add(Reason.HIGH_LATENCY)
            }
            stabilityScore?.let {
                if (it >= 85) add(Reason.STABLE_HISTORY)
                if (it < 55) add(Reason.UNSTABLE_HISTORY)
            }
            if (tcpFailures >= 2 && tcpFailures * 2 >= dials.size) {
                add(Reason.REPEATED_TCP_FAILURES)
            }
        }

        return Result(finalScore, grade, evidence, confidence, breakdown, reasons, lastAt)
    }

    /** Convenience: score straight from the store's journal map. */
    fun scoreFor(
        profileId: String,
        journals: Map<String, EvidenceJournal>,
        nowMs: Long = System.currentTimeMillis(),
    ): Result = score(journals[profileId], nowMs)

    // ------------------------------------------------------------ the maths

    /**
     * Latency -> 0..100, piecewise-linear through honest anchors aligned
     * with [ProfileTester] buckets: 80 ms is excellent, the OK ceiling
     * (150 ms) still strong, the SLOW ceiling (300 ms) middling, and
     * beyond a second the config is barely usable whatever else is true.
     */
    fun latencyPoints(ms: Long): Int {
        val anchors = listOf(
            0L to 100.0, 80L to 100.0, 150L to 85.0, 300L to 60.0,
            600L to 35.0, 1_000L to 15.0, 2_000L to 5.0,
        )
        if (ms <= anchors.first().first) return 100
        for (i in 1 until anchors.size) {
            val (x1, y1) = anchors[i]
            if (ms <= x1) {
                val (x0, y0) = anchors[i - 1]
                val t = (ms - x0).toDouble() / (x1 - x0).toDouble()
                return (y0 + t * (y1 - y0)).roundToInt().coerceIn(0, 100)
            }
        }
        return 5
    }

    /** Median the shared [DelayMeasure] way: rounded, minimum 1. */
    private fun medianOf(values: List<Long>): Long? =
        DelayMeasure.medianMs(values.map { it.toDouble() })

    /** Recency half-life for stability/tunnel evidence. */
    const val RECENCY_HALF_LIFE_MS = 24L * 3_600_000L

    /** 1.0 now, 0.5 a half-life ago, decaying from there. */
    internal fun recencyWeight(atMs: Long, nowMs: Long): Double {
        val age = (nowMs - atMs).coerceAtLeast(0L).toDouble()
        return Math.pow(0.5, age / RECENCY_HALF_LIFE_MS.toDouble())
    }

    /** Recency-weighted share of [samples] satisfying [ok], 0..1. */
    private fun recencyWeightedRate(
        samples: List<TcpSample>,
        nowMs: Long,
        ok: (TcpSample) -> Boolean,
    ): Double {
        val total = samples.sumOf { recencyWeight(it.at, nowMs) }
        if (total <= 0.0) return 0.0
        return samples.filter(ok).sumOf { recencyWeight(it.at, nowMs) } / total
    }

    /** 0..35 points off for swingy dial times (MAD / median). */
    private fun jitterPenalty(latencies: List<Long>): Double {
        if (latencies.size < 3) return 0.0
        val median = medianOf(latencies) ?: return 0.0
        if (median <= 0) return 0.0
        val mad = medianOf(latencies.map { abs(it - median) }) ?: return 0.0
        val ratio = mad.toDouble() / median.toDouble()
        return (ratio * 70.0).coerceIn(0.0, 35.0)
    }
}

/**
 * The persisted per-profile evidence journal feeding [ConfigHealthScore].
 * Same storage contract as [ProfileTester]: one JSON document in filesDir
 * through [AtomicFile], zero-trace mode keeps it in memory only, samples
 * capped so a 500-config public list cannot grow it without bound.
 */
object ConfigHealthStore {

    /** Per-profile caps: enough history to judge stability, never a diary. */
    const val MAX_TCP_SAMPLES = 24
    const val MAX_TUNNEL_OUTCOMES = 24

    private const val FILE = "config_health_evidence.json"
    private val json = Json { ignoreUnknownKeys = true }

    private val _journals =
        MutableStateFlow<Map<String, ConfigHealthScore.EvidenceJournal>>(emptyMap())
    val journals: StateFlow<Map<String, ConfigHealthScore.EvidenceJournal>> =
        _journals.asStateFlow()

    private var filesDir: String? = null

    /** Loads the persisted journals; call once at app start. */
    fun init(context: Context) {
        filesDir = context.filesDir.absolutePath
        runCatching {
            val stored = AtomicFile.readDecoded(File(filesDir, FILE)) {
                json.decodeFromString<List<ConfigHealthScore.EvidenceJournal>>(it)
            }
            if (stored != null) {
                _journals.value = stored.associateBy { it.profileId }
            }
        }
    }

    private fun persist() {
        if (PrivacySweep.zeroTrace()) return
        // Snapshot now, encode+write on the coalescing writer: the
        // batch tester records one verdict per endpoint and used to
        // rewrite the whole journal file for every single one.
        val snapshot = _journals.value.values.toList()
        val dir = filesDir ?: return
        AsyncFileWriter.schedule("config-health") {
            if (PrivacySweep.zeroTrace()) return@schedule
            runCatching {
                AtomicFile.write(File(dir, FILE), json.encodeToString(snapshot))
            }
        }
    }

    /** Privacy wipe: drop the in-memory journals (mirrors ProfileTester). */
    fun clearMemory() {
        _journals.value = emptyMap()
    }

    /** Drops a deleted profile's journal. */
    fun forget(profileId: String) {
        _journals.update { it - profileId }
        persist()
    }

    /** Bulk forget in one persist (subscription removal). */
    fun forgetMany(ids: Set<String>) {
        if (ids.isEmpty()) return
        _journals.update { it - ids }
        persist()
    }

    /**
     * One [ProfileTester] verdict joins the history. UNKNOWN verdicts are
     * recorded too (they explain "no endpoint to dial"), but the scorer
     * never counts them as evidence.
     */
    fun recordTcp(verdict: ProfileTester.ProfileHealth) {
        recordTcp(
            profileId = verdict.profileId,
            sample = ConfigHealthScore.TcpSample(
                at = if (verdict.testedAt > 0) verdict.testedAt else System.currentTimeMillis(),
                latencyMs = verdict.latencyMs,
                state = verdict.state,
                route = verdict.route,
            ),
        )
    }

    fun recordTcp(profileId: String, sample: ConfigHealthScore.TcpSample) {
        if (profileId.isBlank()) return
        _journals.update { current ->
            val journal = current[profileId]
                ?: ConfigHealthScore.EvidenceJournal(profileId)
            val tcp = (journal.tcp + sample)
                .sortedBy { it.at }
                .takeLast(MAX_TCP_SAMPLES)
            current + (profileId to journal.copy(tcp = tcp))
        }
        persist()
    }

    /**
     * One real-tunnel outcome. Callers must honour honesty rule 3 in
     * [ConfigHealthScore]: `proven = true` only after real bytes came
     * back through the tunnel, once per session - not per health tick.
     */
    fun recordTunnel(
        profileId: String,
        proven: Boolean,
        latencyMs: Long? = null,
        atMs: Long = System.currentTimeMillis(),
    ) {
        if (profileId.isBlank()) return
        _journals.update { current ->
            val journal = current[profileId]
                ?: ConfigHealthScore.EvidenceJournal(profileId)
            val tunnel = (journal.tunnel + ConfigHealthScore.TunnelOutcome(atMs, proven, latencyMs))
                .sortedBy { it.at }
                .takeLast(MAX_TUNNEL_OUTCOMES)
            current + (profileId to journal.copy(tunnel = tunnel))
        }
        persist()
    }

    /** Current score for one profile, straight from the live journals. */
    fun scoreFor(
        profileId: String,
        nowMs: Long = System.currentTimeMillis(),
    ): ConfigHealthScore.Result =
        ConfigHealthScore.scoreFor(profileId, _journals.value, nowMs)
}
