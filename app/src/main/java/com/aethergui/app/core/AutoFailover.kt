package com.aethergui.app.core

/**
 * Priority 2: the real auto-failover state machine.
 *
 * The watchdog alone only ever relaunched the SAME profile: a dead
 * public config was restarted until its cap, a black-holed Aether
 * route forever. This machine owns the episode-level decision -
 * "this target failed, what launches next, and when do we stop" -
 * across the planner's unified chain ([BestConnectionPlanner]):
 * Aether routes and Xray configs fail over into each other.
 *
 * Anti-loop contract, all enforced here rather than by callers:
 *  - a target is tried at most once per episode (visited set); the
 *    single exception is one same-target watchdog relaunch after a
 *    bare process death ([onCoreDeath]), because one crash can be
 *    transient while a second death is a verdict;
 *  - attempts are capped ([Config.maxAttempts]) even when the chain
 *    is longer;
 *  - candidates launch behind an exponential cooldown, so a chain of
 *    instant failures cannot thrash the radio or the TUN;
 *  - every attempt has a deadline ([onTick] / the caller's timer):
 *    a candidate that neither connects nor errors still fails over;
 *  - episodes are circuit-broken: repeated automatic episodes inside
 *    a window stop launching until the circuit cooldown passes. A
 *    fresh user tap ([start] with userInitiated) is explicit intent
 *    and bypasses the circuit, still bounded per episode;
 *  - stale events are inert: a failure for a target that is no
 *    longer current (the service, watchdog, health monitor and
 *    deadline timer can all report the same death) changes nothing,
 *    and [userStop] / [networkChanged] invalidate the episode so a
 *    late callback can never resurrect a session the user ended;
 *  - a long stable connection earns a fresh episode: health loss
 *    after [Config.stableResetMs] connected resets the visited set
 *    (the just-died target stays excluded for that round), so a
 *    route that worked all day is not permanently burned by one
 *    evening failure, and the chain can still walk.
 *
 * Pure logic with injected time; ConnectionManager executes the
 * returned [Decision]s against the real services/engines.
 */
class AutoFailoverMachine(
    private val config: Config = Config(),
) {
    data class Config(
        val maxAttempts: Int = 4,
        val baseCooldownMs: Long = 3_000,
        val maxCooldownMs: Long = 30_000,
        /** Connected at least this long = stable; health loss re-arms. */
        val stableResetMs: Long = 10 * 60_000L,
        val circuitWindowMs: Long = 10 * 60_000L,
        val maxEpisodesPerWindow: Int = 3,
        val circuitCooldownMs: Long = 5 * 60_000L,
    )

    /** One chain entry as the machine sees it; the caller maps back. */
    data class CandidateRef(
        val targetKey: String,
        val profileId: String,
        val attemptTimeoutMs: Long,
    )

    enum class Phase { IDLE, TRYING, CONNECTED, COOLING_DOWN, EXHAUSTED, STOPPED }

    enum class FailureKind {
        CORE_DIED,
        TRAFFIC_TIMEOUT,
        HEALTH_LOST,
        ATTEMPT_ERROR,
        UNSUPPORTED,
        LAUNCH_FAILED,
    }

    enum class GiveUpReason {
        NO_CANDIDATES,
        MAX_ATTEMPTS,
        NO_MORE_CANDIDATES,
        CIRCUIT_OPEN,
    }

    sealed interface Decision {
        /** Launch [candidate] at/after [notBeforeMs] (cooldown gate). */
        data class Launch(
            val candidate: CandidateRef,
            val attempt: Int,
            val episodeId: Long,
            val notBeforeMs: Long,
        ) : Decision

        /** One same-target relaunch after a bare process death. */
        data class RetrySame(val candidate: CandidateRef, val episodeId: Long) : Decision

        /** Nothing launches until [untilMs] (circuit breaker). */
        data class Wait(val untilMs: Long, val reason: GiveUpReason) : Decision

        /** The episode is over; surface the original error honestly. */
        data class GiveUp(val reason: GiveUpReason) : Decision

        /** Stale/duplicate event, or nothing to do. */
        data object None : Decision
    }

    data class Snapshot(
        val phase: Phase = Phase.IDLE,
        val episodeId: Long = 0,
        val attempt: Int = 0,
        val maxAttempts: Int = 4,
        val currentTargetKey: String? = null,
        val visitedTargetKeys: Set<String> = emptySet(),
        val cooldownUntilMs: Long = 0,
        val attemptDeadlineMs: Long = 0,
        val connectedSinceMs: Long = 0,
        val giveUpReason: GiveUpReason? = null,
    )

    private var phase: Phase = Phase.IDLE
    private var episodeId: Long = 0
    private var chain: List<CandidateRef> = emptyList()
    private var current: CandidateRef? = null
    private var attempt: Int = 0
    private val visited = linkedSetOf<String>()
    private var cooldownUntilMs: Long = 0
    private var attemptDeadlineMs: Long = 0
    private var connectedSinceMs: Long = 0
    private var coreDeathsThisAttempt: Int = 0
    private var giveUpReason: GiveUpReason? = null
    private val episodeStartsMs = ArrayDeque<Long>()
    private var circuitOpenUntilMs: Long = 0

    @Synchronized
    fun snapshot(): Snapshot = Snapshot(
        phase = phase,
        episodeId = episodeId,
        attempt = attempt,
        maxAttempts = config.maxAttempts,
        currentTargetKey = current?.targetKey,
        visitedTargetKeys = visited.toSet(),
        cooldownUntilMs = cooldownUntilMs,
        attemptDeadlineMs = attemptDeadlineMs,
        connectedSinceMs = connectedSinceMs,
        giveUpReason = giveUpReason,
    )

    /** True while an episode owns the session (trying, cooling, or up). */
    @Synchronized
    fun isActive(): Boolean =
        phase == Phase.TRYING || phase == Phase.COOLING_DOWN || phase == Phase.CONNECTED

    @Synchronized
    fun currentTargetKey(): String? = current?.targetKey

    /**
     * Starts a fresh episode over [chain] (planner order). The first
     * candidate launches immediately; its deadline starts now, so the
     * caller must launch promptly or report the failure.
     */
    @Synchronized
    fun start(
        chain: List<CandidateRef>,
        nowMs: Long,
        userInitiated: Boolean,
    ): Decision {
        val distinct = chain.distinctBy { it.targetKey }
        if (distinct.isEmpty()) {
            phase = Phase.EXHAUSTED
            giveUpReason = GiveUpReason.NO_CANDIDATES
            return Decision.GiveUp(GiveUpReason.NO_CANDIDATES)
        }
        if (!userInitiated) {
            pruneEpisodes(nowMs)
            if (nowMs < circuitOpenUntilMs ||
                episodeStartsMs.size >= config.maxEpisodesPerWindow
            ) {
                if (circuitOpenUntilMs <= nowMs) {
                    circuitOpenUntilMs = nowMs + config.circuitCooldownMs
                }
                return Decision.Wait(circuitOpenUntilMs, GiveUpReason.CIRCUIT_OPEN)
            }
        }
        episodeStartsMs.addLast(nowMs)
        pruneEpisodes(nowMs)
        episodeId++
        this.chain = distinct
        visited.clear()
        attempt = 1
        giveUpReason = null
        connectedSinceMs = 0
        val first = distinct.first()
        beginAttempt(first, nowMs)
        return Decision.Launch(first, attempt, episodeId, notBeforeMs = nowMs)
    }

    /** The current attempt carried gate-verified traffic. */
    @Synchronized
    fun onConnected(targetKey: String, nowMs: Long): Decision {
        if (phase != Phase.TRYING || current?.targetKey != targetKey) {
            return Decision.None
        }
        phase = Phase.CONNECTED
        connectedSinceMs = nowMs
        attemptDeadlineMs = 0
        coreDeathsThisAttempt = 0
        return Decision.None
    }

    /**
     * A bare process death while trying: the watchdog may relaunch the
     * same target once. A second death is a failure verdict and walks
     * the chain like any other failure.
     */
    @Synchronized
    fun onCoreDeath(targetKey: String, nowMs: Long): Decision {
        if (phase != Phase.TRYING || current?.targetKey != targetKey) {
            return Decision.None
        }
        coreDeathsThisAttempt++
        if (coreDeathsThisAttempt <= 1) {
            // The relaunch gets a fresh attempt window.
            attemptDeadlineMs = nowMs + (current?.attemptTimeoutMs ?: 0)
            return Decision.RetrySame(current!!, episodeId)
        }
        return failCurrent(FailureKind.CORE_DIED, nowMs)
    }

    /**
     * The current target failed: connect error, traffic timeout,
     * health loss while connected, unsupported config, launch error.
     * Duplicate/stale reports for an already-replaced target are inert.
     */
    @Synchronized
    fun onFailure(targetKey: String, kind: FailureKind, nowMs: Long): Decision {
        val cur = current ?: return Decision.None
        if (cur.targetKey != targetKey) return Decision.None
        if (phase != Phase.TRYING && phase != Phase.CONNECTED) return Decision.None
        return failCurrent(kind, nowMs)
    }

    /**
     * Timer entry point: an attempt past its deadline fails over even
     * when nothing reported an error; a finished cooldown launches.
     */
    @Synchronized
    fun onTick(nowMs: Long): Decision = when {
        phase == Phase.TRYING && attemptDeadlineMs > 0 && nowMs >= attemptDeadlineMs ->
            failCurrent(FailureKind.TRAFFIC_TIMEOUT, nowMs)
        phase == Phase.COOLING_DOWN && nowMs >= cooldownUntilMs -> {
            val next = current ?: return Decision.None
            beginAttempt(next, nowMs)
            Decision.Launch(next, attempt, episodeId, notBeforeMs = nowMs)
        }
        phase == Phase.COOLING_DOWN ->
            Decision.Wait(cooldownUntilMs, GiveUpReason.NO_MORE_CANDIDATES)
        else -> Decision.None
    }

    /**
     * The caller is actually launching the cooling-down candidate now
     * (its cooldown elapsed in the caller's scheduler). Returns false
     * when the episode moved on meanwhile - do not launch.
     */
    @Synchronized
    fun markLaunched(targetKey: String, episode: Long, nowMs: Long): Boolean {
        if (episode != episodeId) return false
        val cur = current ?: return false
        if (cur.targetKey != targetKey) return false
        if (phase != Phase.COOLING_DOWN && phase != Phase.TRYING) return false
        beginAttempt(cur, nowMs)
        return true
    }

    /** The user ended the session: invalidate everything pending. */
    @Synchronized
    fun userStop() {
        episodeId++
        phase = Phase.STOPPED
        current = null
        chain = emptyList()
        attemptDeadlineMs = 0
        cooldownUntilMs = 0
        connectedSinceMs = 0
    }

    /**
     * The underlay network changed: evidence and memory belong to the
     * old network, so the episode ends and the caller replans against
     * the new network's remembered best instead of walking a stale
     * chain. Returns true when an episode was actually invalidated.
     */
    @Synchronized
    fun networkChanged(): Boolean {
        if (!isActive()) return false
        episodeId++
        phase = Phase.IDLE
        current = null
        chain = emptyList()
        visited.clear()
        attempt = 0
        attemptDeadlineMs = 0
        cooldownUntilMs = 0
        connectedSinceMs = 0
        return true
    }

    // ---------------------------------------------------------------

    private fun beginAttempt(candidate: CandidateRef, nowMs: Long) {
        current = candidate
        visited += candidate.targetKey
        phase = Phase.TRYING
        cooldownUntilMs = 0
        connectedSinceMs = 0
        coreDeathsThisAttempt = 0
        attemptDeadlineMs = nowMs + candidate.attemptTimeoutMs
    }

    private fun failCurrent(kind: FailureKind, nowMs: Long): Decision {
        val failed = current ?: return Decision.None
        val wasStable = phase == Phase.CONNECTED &&
            connectedSinceMs > 0 && nowMs - connectedSinceMs >= config.stableResetMs
        connectedSinceMs = 0
        attemptDeadlineMs = 0
        if (wasStable) {
            // A long-lived session died: fresh round over the same
            // chain, with only the just-died target excluded. The
            // episode id moves so stale timers from the old round
            // cannot fire into the new one.
            episodeId++
            visited.clear()
            visited += failed.targetKey
            attempt = 1
        }
        val next = chain.firstOrNull { it.targetKey !in visited }
        if (next == null) {
            phase = Phase.EXHAUSTED
            giveUpReason = GiveUpReason.NO_MORE_CANDIDATES
            current = null
            return Decision.GiveUp(GiveUpReason.NO_MORE_CANDIDATES)
        }
        if (!wasStable && attempt >= config.maxAttempts) {
            phase = Phase.EXHAUSTED
            giveUpReason = GiveUpReason.MAX_ATTEMPTS
            current = null
            return Decision.GiveUp(GiveUpReason.MAX_ATTEMPTS)
        }
        attempt++
        // Exponential cooldown between candidates: 3 s, 6 s, 12 s...
        // capped. Unsupported/launch failures still cool down - the
        // TUN/service teardown needs the time anyway.
        val shift = (attempt - 2).coerceIn(0, 10)
        val cooldown = (config.baseCooldownMs shl shift)
            .coerceAtMost(config.maxCooldownMs)
        current = next
        visited += next.targetKey
        phase = Phase.COOLING_DOWN
        cooldownUntilMs = nowMs + cooldown
        coreDeathsThisAttempt = 0
        return Decision.Launch(next, attempt, episodeId, notBeforeMs = cooldownUntilMs)
    }

    private fun pruneEpisodes(nowMs: Long) {
        while (episodeStartsMs.isNotEmpty() &&
            nowMs - episodeStartsMs.first() > config.circuitWindowMs
        ) {
            episodeStartsMs.removeFirst()
        }
    }
}
