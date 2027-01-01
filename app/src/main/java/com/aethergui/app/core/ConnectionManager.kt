package com.aethergui.app.core

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.aethergui.app.service.AetherSocksService
import com.aethergui.app.service.AetherVpnService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

/**
 * Central orchestrator shared by the UI, the tile, boot receiver and Tasker.
 * The VPN service drives the tunnel; the SOCKS service drives the plain proxy.
 * Both report back here, and a watchdog restarts the core when it dies while
 * auto reconnect is enabled.
 */
object ConnectionManager {

    lateinit var settings: SettingsStore
        private set
    lateinit var profiles: ProfileStore
        private set
    lateinit var stats: StatsCollector
        private set

    /** v1.0.21, Feature A: the subscription list, same lifecycle as profiles. */
    lateinit var subscriptions: Subscriptions.SubscriptionStore
        private set

    private lateinit var scope: CoroutineScope
    private lateinit var appContext: Context

    private val _state = MutableStateFlow(ConnectionState.DISCONNECTED)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _ip = MutableStateFlow<IpInfo?>(null)
    val ipInfo: StateFlow<IpInfo?> = _ip.asStateFlow()

    /**
     * The DIRECT (non-tunneled) address probe - the route card's origin.
     * Only ever filled from a real direct lookup (the same probe the leak
     * check compares against); null/blank means the origin location is
     * honestly unknown and the UI says "this device" instead of guessing
     * a country. Cleared with the session, never persisted.
     */
    private val _originIp = MutableStateFlow<IpInfo?>(null)
    val originIpInfo: StateFlow<IpInfo?> = _originIp.asStateFlow()

    /** True when the tunneled exit differs from the direct (real) address.
     * False = leak detected. Null = not verified yet. */
    private val _ipProtected = MutableStateFlow<Boolean?>(null)
    val ipProtected: StateFlow<Boolean?> = _ipProtected.asStateFlow()

    /**
     * Tunnel round-trip delay, ms: the health monitor's TLS-hello
     * median through the tunnel ([SocksProbe.tunnelRttMs]), measured
     * separately from the boolean traffic proof. Null = not measured
     * or the last measurement missed - a stale number is cleared on
     * miss, never left posing as current. [latencyMeasuredAtMs] is
     * when the shown number was measured.
     */
    private val _latency = MutableStateFlow<Long?>(null)
    val latencyMs: StateFlow<Long?> = _latency.asStateFlow()

    private val _latencyMeasuredAt = MutableStateFlow<Long?>(null)
    val latencyMeasuredAtMs: StateFlow<Long?> = _latencyMeasuredAt.asStateFlow()

    /** Clears the latency readout and its timestamp together. */
    private fun clearLatency() {
        _latency.value = null
        _latencyMeasuredAt.value = null
    }

    /** True while the health monitor has seen the tunnel answer recently.
     *  This boolean proof is separate from [latencyMs]: the tunnel can
     *  be proven alive with no current latency number, and vice versa
     *  a number alone never proves traffic. */
    private val _tunnelAlive = MutableStateFlow(false)
    val tunnelAlive: StateFlow<Boolean> = _tunnelAlive.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _error.asStateFlow()

    /** v1.0.15: the one-line actionable hint shown under the error banner.
     *  Answers "what do I do now?" - e.g. "your internet is offline" under
     *  an engine-start failure, so nobody has to guess whether the line or
     *  the phone was at fault. */
    private val _errorHint = MutableStateFlow<String?>(null)
    val errorHint: StateFlow<String?> = _errorHint.asStateFlow()

    /**
     * One-tap best-connection + auto-failover (priorities 1-2): the
     * last computed planner chain, for the UI highlight. Only a
     * measured candidate is ever in it ([BestConnectionPlanner]);
     * an empty plan carries the reason instead of a guessed pick.
     * The UI hook is: call [planBestConnection] when showing the
     * button, highlight only when `plan.highlightable`, and call
     * [connectBest] on tap.
     */
    private val _bestPlan = MutableStateFlow(BestConnectionPlanner.Plan())
    val bestPlan: StateFlow<BestConnectionPlanner.Plan> = _bestPlan.asStateFlow()

    /** Live failover episode snapshot for the UI (attempt, cooldown). */
    private val _failoverState =
        MutableStateFlow(AutoFailoverMachine.Snapshot())
    val failoverState: StateFlow<AutoFailoverMachine.Snapshot> =
        _failoverState.asStateFlow()

    @Volatile
    var activeMode: TrafficMode? = null
        private set

    /**
     * Session generation: bumped by every fresh connect/disconnect. The
     * services tear down asynchronously (native engine stop, core kill on
     * IO), so a teardown belonging to the PREVIOUS session can land after
     * a fast VPN<->SOCKS switch or reconnect has already started a new
     * core - and used to kill that fresh session ("proxy mode does not
     * work", "connected briefly then dropped"). Stale callbacks check
     * this generation / the active mode before touching shared state.
     */
    @Volatile
    var sessionGeneration: Long = 0L
        private set

    fun isCurrentGeneration(generation: Long): Boolean =
        generation == sessionGeneration

    private var watchdog: Job? = null
    private var healthJob: Job? = null

    // Per-config limit enforcement (ConfigLimits): one 1 s watch for
    // the live session's profile, only while that profile actually
    // carries a limit. [limitLiveUsedBytes] is the authoritative
    // spent total (persisted used + this session's rx+tx deltas);
    // it is persisted every ~15 s and on every session exit path
    // (disconnect / switch / error / service stop, via stopSessionJobs
    // and switchProfile), so a hard kill loses at most one interval.
    private var limitJob: Job? = null
    private val limitLock = Any()
    private var limitProfileId: String? = null
    private var limitLiveUsedBytes: Long = 0L
    private var limitLastSessionBytes: Long = 0L
    private var limitLastPersistAtMs: Long = 0L
    private var limitSnapshotValidityHours: Double = 0.0
    private var limitSnapshotVolumeBytes: Long = 0L
    private var limitSnapshotStartedAt: Long = 0L
    private var reconnectAttempts = 0
    private var lastLaunchArgs: Pair<TrafficMode, Profile>? = null

    /** v1.0.21: debounce guard of the quick switcher - two fast taps must
     *  never build two core restarts. */
    private var lastSwitchAt = 0L

    /** Foreign-exit guard attempts this session (AetherST's MIM guard). */
    private var foreignGuardAttempts = 0

    /** Guards the network-switch core restart (AetherST's debounce). */
    private val lastNetRestart = AtomicLong(0)
    private var netMonitorInstalled = false

    // One-tap / auto-failover episode state. The machine owns the
    // decisions (visited set, cooldowns, caps, circuit breaker);
    // these fields are only the execution context it decides over.
    // Guarded by failoverLock where mutated from several reporters
    // (service error, watchdog, health monitor, deadline timer) -
    // the machine itself makes duplicate reports inert.
    private val failoverMachine = AutoFailoverMachine()
    private val failoverLock = Any()
    private var failoverChain: Map<String, BestConnectionPlanner.Candidate> =
        emptyMap()
    private var failoverMode: TrafficMode? = null
    private var failoverNetworkHash: String? = null
    private var failoverJob: Job? = null
    private var raceJob: Job? = null

    /** Next measured candidate kept prepared behind the live route. */
    private val _readyBackup =
        MutableStateFlow<BestConnectionPlanner.Candidate?>(null)
    val readyBackup: StateFlow<BestConnectionPlanner.Candidate?> =
        _readyBackup.asStateFlow()

    private fun updateReadyBackup(
        candidates: List<BestConnectionPlanner.Candidate>,
        liveTargetKey: String?,
        liveProfileId: String?,
    ) {
        _readyBackup.value =
            PerformanceEngine.readyBackup(candidates, liveTargetKey, liveProfileId)
    }
    private var failoverDeadlineJob: Job? = null

    /** A failover relaunch is scheduled: service teardown landing in
     *  the meantime must not settle the UI to DISCONNECTED. */
    @Volatile
    private var failoverPendingRelaunch = false

    /** connect() called by the failover/one-tap path itself, not the
     *  user - it must not cancel the episode it is launching. */
    @Volatile
    private var failoverInternalConnect = false

    /** The last gate-verified target, for memory latency/failure
     *  attribution even when no failover episode is armed. */
    private var lastConnectedTargetKey: String? = null
    private var lastConnectedProfileId: String? = null
    private var lastConnectedNetworkHash: String? = null
    private var lastMemorySuccessAtMs: Long = 0

    /** Config-health tunnel outcomes: last recorded (profile, proven,
     *  at) so one proof/failure episode can never double-count when
     *  several reporters (gate, health monitor, failover, markError)
     *  describe the same event within a minute. */
    private var lastHealthOutcomeProfileId: String? = null
    private var lastHealthOutcomeProven: Boolean? = null
    private var lastHealthOutcomeAtMs: Long = 0

    /**
     * Records ONE config-health tunnel outcome. [proven] may only be
     * true after real bytes crossed the tunnel (the CONNECTED gate);
     * failures are gate timeouts, health loss and candidate failures -
     * never unsupported configs, missing consent or launch plumbing.
     * Same profile + same verdict inside 60 s is the same episode
     * reported twice and is dropped.
     */
    private fun recordHealthTunnel(
        profileId: String?,
        proven: Boolean,
        latencyMs: Long? = null,
    ) {
        if (profileId.isNullOrBlank()) return
        val now = nowMs()
        synchronized(failoverLock) {
            if (profileId == lastHealthOutcomeProfileId &&
                proven == lastHealthOutcomeProven &&
                now - lastHealthOutcomeAtMs < 60_000L
            ) {
                return
            }
            lastHealthOutcomeProfileId = profileId
            lastHealthOutcomeProven = proven
            lastHealthOutcomeAtMs = now
        }
        runCatching {
            ConfigHealthStore.recordTunnel(profileId, proven, latencyMs, now)
        }
    }

    fun init(context: Context, applicationScope: CoroutineScope) {
        if (this::appContext.isInitialized) return
        appContext = context.applicationContext
        scope = applicationScope
        settings = SettingsStore(appContext)
        profiles = ProfileStore(appContext)
        stats = StatsCollector(appContext)
        subscriptions = Subscriptions.SubscriptionStore(appContext)
        // v1.0.21: restore the batch tester's last verdicts before any list
        // that badges them renders.
        ProfileTester.init(appContext)
        // Per-config health evidence journal (TCP samples + real tunnel
        // outcomes; zero-trace keeps it in memory only).
        ConfigHealthStore.init(appContext)
        // Per-network best-route memory (salted hashes only, no SSID,
        // no location permission - see NetworkRouteMemory).
        NetworkRouteMemory.init(appContext)
        // After a sudden exit (crash, swipe-away, vendor kill) an orphaned
        // core may still hold the SOCKS port and the identity files; clear it
        // before the first connect ever runs.
        scope.launch(Dispatchers.IO) { runCatching { AetherProcess.reapStale(appContext) } }
        // v1.0.17: each profile owns a private identity directory now; move
        // the shared legacy registration into the ACTIVE profile's directory
        // so the upgrade keeps the user's existing registration. Runs inline
        // (a few file copies) so it is guaranteed done before any connect.
        runCatching { AetherArgs.migrateLegacyIdentity(appContext.filesDir, settings.settings.value.activeProfileId) }
        // v1.0.15: start listening for real-link changes (offline / captive
        // portal) so the home card and the connect path can speak the truth.
        LinkMonitor.start(appContext)
        // v1.0.23: the battery watch behind the ambient-motion saver - the
        // aurora and the wave go still when the phone cannot afford drawing.
        BatteryGuard.install(appContext)
        // v1.0.23, the resume-on-link option: when the internet returns from
        // an outage and the last session died with an error, reconnect once
        // (only when auto-reconnect is on AND the user opted in - a manual
        // disconnect or a clean idle state never surprise-connects).
        scope.launch {
            var previous: LinkQuality? = null
            LinkMonitor.quality.collect { quality ->
                val before = previous
                previous = quality
                val s = settings.settings.value
                if (s.resumeOnLink && s.autoReconnect &&
                    before == LinkQuality.OFFLINE && quality != LinkQuality.OFFLINE &&
                    _state.value == ConnectionState.ERROR
                ) {
                    AetherProcess.append("[+] internet is back; reconnecting the failed session")
                    connect(appContext)
                }
            }
        }
        // Daily data limit: judge today's real counters against the cap
        // on every stats tick AND every settings change (lowering the cap
        // below today's usage warns immediately, not at the next connect).
        // DataUsageLimit dedupes to one notification per threshold per day.
        scope.launch {
            combine(stats.days, settings.settings) { days, current -> days to current }
                .collect { (days, current) ->
                    runCatching { DataUsageLimit.checkAndNotify(appContext, current, days) }
                }
        }
        installNetworkMonitor()
        // Clean options: scheduled subscription refresh (tunnel only),
        // auto-disconnect timer, Wi-Fi/mobile network rule.
        CleanOptionsEngine.start(appContext, scope)
    }

    fun activeProfile(): Profile? =
        profiles.byId(settings.settings.value.activeProfileId)

    /**
     * Localized (error, hint) when [profile] is a plaintext public
     * VLESS/Trojan config the bundled Xray core refuses at load
     * (no supported config/env re-allows it - see
     * [XrayConfig.unsupportedReason]); null when it may connect.
     * Every connect path checks this BEFORE a service/core starts,
     * so the user gets the real reason instead of a restart loop
     * behind a "Connecting" spinner.
     */
    private fun unsupportedMessage(profile: Profile): Pair<String, String>? {
        val reason = XrayConfig.unsupportedReason(profile) ?: return null
        val localized = appContext.localized()
        val errorRes = when (reason) {
            XrayConfig.UnsupportedReason.PLAIN_VLESS_PUBLIC ->
                com.aethergui.app.R.string.error_xray_plain_vless
            XrayConfig.UnsupportedReason.PLAIN_TROJAN_PUBLIC ->
                com.aethergui.app.R.string.error_xray_plain_trojan
        }
        return localized.getString(errorRes) to
            localized.getString(com.aethergui.app.R.string.hint_xray_plain)
    }

    /** Localized (error, hint) for a per-config limit verdict. */
    private fun limitMessage(
        reason: ConfigLimits.BlockReason,
    ): Pair<String, String> {
        val localized = appContext.localized()
        return when (reason) {
            ConfigLimits.BlockReason.EXPIRED ->
                localized.getString(
                    com.aethergui.app.R.string.error_config_expired,
                ) to localized.getString(
                    com.aethergui.app.R.string.hint_config_expired,
                )
            ConfigLimits.BlockReason.VOLUME_EXHAUSTED ->
                localized.getString(
                    com.aethergui.app.R.string.error_config_volume_exhausted,
                ) to localized.getString(
                    com.aethergui.app.R.string.hint_config_volume_exhausted,
                )
        }
    }

    /**
     * Localized (error, hint) when [profile]'s own expiry/volume
     * limit already forbids connecting; null when it may connect.
     * Every connect path checks this BEFORE a service/core starts,
     * exactly like [unsupportedMessage].
     */
    private fun limitBlockedMessage(profile: Profile): Pair<String, String>? =
        ConfigLimits.blockReason(profile, nowMs())?.let { limitMessage(it) }

    /** stats.session rx+tx right now; 0 before stats exist. */
    private fun sessionBytesNow(): Long = runCatching {
        stats.session.value.let { it.rx + it.tx }
    }.getOrDefault(0L)

    /**
     * Starts (or re-affirms) the limit watch for [profile]'s session.
     * A different profile finalizes the previous watch first (its
     * spent bytes persist), so a mid-session switch can never charge
     * the new config for the old one's traffic or lose the old one's
     * accounting. [rebaseSession] is for markConnected, where
     * stats.start just reset the session counters to zero.
     */
    private fun startLimitWatch(profile: Profile, rebaseSession: Boolean = false) {
        synchronized(limitLock) {
            if (!ConfigLimits.hasLimit(profile)) {
                if (limitProfileId != null) finalizeLimitWatchLocked()
                return
            }
            if (limitProfileId == profile.id && limitJob?.isActive == true) {
                // Same session re-affirmed (fallback relaunch, gate
                // re-verified): capture the delta since the last tick
                // before any counter rebase, keep the live total.
                captureLimitDeltaLocked()
                if (rebaseSession) limitLastSessionBytes = sessionBytesNow()
                adoptLimitSnapshotLocked(profile)
                return
            }
            if (limitProfileId != null) finalizeLimitWatchLocked()
            limitProfileId = profile.id
            limitLiveUsedBytes = profile.limitUsedBytes.coerceAtLeast(0L)
            limitLastSessionBytes = sessionBytesNow()
            limitLastPersistAtMs = nowMs()
            adoptLimitSnapshotLocked(profile)
            // A duration with no start stamp (imported/hand-written
            // JSON) starts its clock at this first connect instead
            // of reading as expired or never expiring.
            if (profile.validityHours > 0.0 && profile.limitStartedAt <= 0L) {
                val startedAt = nowMs()
                limitSnapshotStartedAt = startedAt
                profiles.byId(profile.id)?.let { fresh ->
                    profiles.replace(
                        fresh.copy(
                            limitStartedAt = startedAt,
                            limitUsedBytes = limitLiveUsedBytes,
                        ),
                    )
                }
            }
            limitJob?.cancel()
            limitJob = scope.launch {
                while (isActive) {
                    delay(1_000L)
                    val reached = tickLimitWatch()
                    if (reached != null) {
                        onLimitReached(reached.first, reached.second)
                        return@launch
                    }
                    synchronized(limitLock) {
                        if (limitProfileId == null) return@launch
                    }
                }
            }
        }
    }

    private fun adoptLimitSnapshotLocked(profile: Profile) {
        limitSnapshotValidityHours = profile.validityHours
        limitSnapshotVolumeBytes = profile.volumeLimitBytes
        limitSnapshotStartedAt = profile.limitStartedAt
    }

    /** Adds the session-counter delta since the last reading. */
    private fun captureLimitDeltaLocked() {
        val sessionBytes = sessionBytesNow()
        limitLiveUsedBytes += ConfigLimits.sessionDelta(
            limitLastSessionBytes,
            sessionBytes,
        )
        limitLastSessionBytes = sessionBytes
    }

    /** Persists the live spent total when it moved past the stored one. */
    private fun persistLimitUsedLocked(fresh: Profile) {
        if (limitLiveUsedBytes > fresh.limitUsedBytes) {
            profiles.replace(fresh.copy(limitUsedBytes = limitLiveUsedBytes))
            limitLastPersistAtMs = nowMs()
        }
    }

    /**
     * One watch tick. Returns (profile, reason) when a limit is
     * reached - the spent total is already persisted and the watch
     * cleared, the caller disconnects. Null keeps watching (or the
     * watch ended because the session/profile went away).
     */
    private fun tickLimitWatch(): Pair<Profile, ConfigLimits.BlockReason>? {
        synchronized(limitLock) {
            val id = limitProfileId ?: return null
            val fresh = profiles.byId(id)
            if (fresh == null || !ConfigLimits.hasLimit(fresh)) {
                // Deleted, or edited back to unlimited mid-session:
                // enforcement ends, accounting persists as far as it got.
                if (fresh != null) {
                    captureLimitDeltaLocked()
                    persistLimitUsedLocked(fresh)
                }
                clearLimitWatchLocked()
                return null
            }
            // Edited mid-session: adopt the new limit values. A volume
            // change is a renewal (the editor already reset the stored
            // used bytes, so the live total follows it); a validity-only
            // change preserves spending, so never drop below the live
            // total for the editor's slightly older stored value.
            if (fresh.validityHours != limitSnapshotValidityHours ||
                fresh.volumeLimitBytes != limitSnapshotVolumeBytes ||
                fresh.limitStartedAt != limitSnapshotStartedAt
            ) {
                if (fresh.volumeLimitBytes != limitSnapshotVolumeBytes) {
                    limitLiveUsedBytes = fresh.limitUsedBytes.coerceAtLeast(0L)
                    limitLastSessionBytes = sessionBytesNow()
                } else {
                    captureLimitDeltaLocked()
                    limitLiveUsedBytes = maxOf(
                        limitLiveUsedBytes,
                        fresh.limitUsedBytes.coerceAtLeast(0L),
                    )
                }
                adoptLimitSnapshotLocked(fresh)
            } else {
                captureLimitDeltaLocked()
            }
            val reason = ConfigLimits.blockReason(
                fresh,
                nowMs(),
                usedBytes = limitLiveUsedBytes,
            )
            if (reason != null) {
                persistLimitUsedLocked(fresh)
                clearLimitWatchLocked()
                return fresh to reason
            }
            if (_state.value != ConnectionState.CONNECTING &&
                _state.value != ConnectionState.CONNECTED
            ) {
                // The session ended without a finalize path noticing
                // (defensive; disconnect/error/service-stop all do).
                persistLimitUsedLocked(fresh)
                clearLimitWatchLocked()
                return null
            }
            if (nowMs() - limitLastPersistAtMs >= 15_000L) {
                persistLimitUsedLocked(fresh)
            }
            return null
        }
    }

    private fun clearLimitWatchLocked() {
        limitJob?.cancel()
        limitJob = null
        limitProfileId = null
    }

    /**
     * Ends the watch, persisting the spent total first. Called from
     * every session exit (via [stopSessionJobs]) and before a
     * mid-session switch. Idempotent. An editor volume renewal that
     * landed since the last tick is never overwritten by the old
     * session's total.
     */
    private fun finalizeLimitWatch() {
        synchronized(limitLock) { finalizeLimitWatchLocked() }
    }

    private fun finalizeLimitWatchLocked() {
        val id = limitProfileId ?: run {
            limitJob?.cancel()
            limitJob = null
            return
        }
        val fresh = profiles.byId(id)
        if (fresh != null &&
            fresh.volumeLimitBytes == limitSnapshotVolumeBytes
        ) {
            captureLimitDeltaLocked()
            persistLimitUsedLocked(fresh)
        }
        clearLimitWatchLocked()
    }

    /** A limit was reached mid-session: cut the tunnel, say why. */
    private fun onLimitReached(
        profile: Profile,
        reason: ConfigLimits.BlockReason,
    ) {
        AetherProcess.append(
            "[-] config limit reached (${profile.name}): $reason; disconnecting",
        )
        val (message, hint) = limitMessage(reason)
        // Same shape as the health monitor's dead-tunnel cut:
        // disconnect tears the service/TUN down (and cancels any
        // failover episode so nothing resurrects the session), then
        // the error banner names the reason.
        disconnect(appContext)
        markError(message, hint)
    }

    fun setActiveProfile(id: String?) {
        settings.setActiveProfile(id)
    }

    /**
     * The ONE entry point for "the user picked this config" (list rows,
     * pick-fastest, editor save, advisor apply). While a session is live
     * the pick must actually SWITCH the core - the old setActiveProfile
     * only moved the badge, so the UI showed the new config active while
     * traffic kept riding the old one ("selected but nothing changed").
     * Disconnected, it is selection only, exactly like switchProfile.
     */
    fun selectProfile(context: Context, id: String): Boolean =
        if (_state.value == ConnectionState.CONNECTED ||
            _state.value == ConnectionState.CONNECTING
        ) {
            switchProfile(context, id)
        } else {
            setActiveProfile(id)
            true
        }

    // One-tap best connection + auto-failover -------------------------------

    /**
     * Builds the unified measured chain for THIS network: remembered
     * traffic proof first, then traffic-proven advisor routes, then
     * fresh TCP-measured Xray configs ([BestConnectionPlanner] owns
     * the honesty tiers). Safe to call for the UI highlight; only a
     * highlightable plan may be presented as "best".
     */
    fun planBestConnection(): BestConnectionPlanner.Plan {
        val plan = runCatching {
            val networkHash = NetworkRouteMemory.currentNetworkHash(appContext)
            val record = NetworkRouteMemory.recordFor(networkHash)
            fun evidence(
                targetKey: String, profileId: String, methodName: String,
                successes: Int, consecutiveFailures: Int,
                lastSuccessAtMs: Long, ewmaLatencyMs: Long,
                sample: PerformanceEngine.RouteSample?,
            ): BestConnectionPlanner.RememberedEvidence? {
                val method = runCatching { Method.valueOf(methodName) }.getOrNull()
                    ?: return null
                return BestConnectionPlanner.RememberedEvidence(
                    targetKey, profileId, method, successes,
                    consecutiveFailures, lastSuccessAtMs, ewmaLatencyMs, sample,
                )
            }
            val remembered = record?.let {
                evidence(
                    it.targetKey, it.profileId, it.method, it.successes,
                    it.consecutiveFailures, it.lastSuccessAtMs, it.ewmaLatencyMs,
                    it.routes[it.targetKey]?.sample(),
                )
            }
            val rememberedRoutes = record?.routes?.values?.mapNotNull { st ->
                evidence(
                    st.targetKey, st.profileId, st.method, st.successes,
                    st.consecutiveFailures, st.lastSuccessAtMs,
                    st.ewmaLatencyMs, st.sample(),
                )
            }.orEmpty()
            BestConnectionPlanner.plan(
                BestConnectionPlanner.Inputs(
                    profiles = profiles.profiles.value,
                    routes = Availability.routes.value,
                    health = ProfileTester.health.value,
                    activeProfileId = settings.settings.value.activeProfileId,
                    remembered = remembered,
                    rememberedRoutes = rememberedRoutes,
                ),
            )
        }.getOrDefault(
            BestConnectionPlanner.Plan(
                emptyReason = BestConnectionPlanner.EmptyReason.NO_MEASURED_EVIDENCE,
            ),
        )
        _bestPlan.value = plan
        return plan
    }

    /**
     * The one-tap entry point. Launches the planner's best measured
     * candidate and arms the failover chain behind it: if the attempt
     * errors, times out, dies twice, or later loses health, the next
     * measured candidate launches after its cooldown, bounded by the
     * machine's attempt cap - Aether routes and Xray configs fail
     * over into each other. Nothing measured = [OneTapOutcome.NoEvidence]
     * and nothing launches; there is no guessed fallback pick.
     */
    fun connectBest(
        context: Context,
        forceRestart: Boolean = false,
    ): OneTapOutcome {
        val measuredPlan = planBestConnection()
        // Per-config limits: an expired/exhausted config never enters
        // the race or the failover chain, however well it measured.
        val plan = measuredPlan.copy(
            candidates = measuredPlan.candidates.filter {
                ConfigLimits.blockReason(it.profile, nowMs()) == null
            },
        )
        val best = plan.best ?: return OneTapOutcome.NoEvidence(plan)
        val mode = activeMode ?: settings.settings.value.defaultMode
        if (mode == TrafficMode.VPN && !vpnPrepared(context)) {
            // Burning the chain on a missing consent dialog would
            // record false failures against good candidates.
            return OneTapOutcome.NeedsVpnConsent(plan)
        }
        if (!forceRestart && _state.value == ConnectionState.CONNECTED &&
            _tunnelAlive.value &&
            activeProfile()?.id == best.profile.id &&
            !best.requiresProfileUpsert
        ) {
            // Already on the best measured target: no reconnect, but
            // still arm the chain behind it for a later health loss.
            synchronized(failoverLock) {
                failoverChain = plan.candidates.associateBy { it.targetKey }
                failoverMode = mode
                failoverNetworkHash =
                    NetworkRouteMemory.currentNetworkHash(appContext)
                failoverMachine.start(
                    plan.candidates.map {
                        AutoFailoverMachine.CandidateRef(
                            targetKey = it.targetKey,
                            profileId = it.profile.id,
                            attemptTimeoutMs = it.attemptTimeoutMs,
                        )
                    },
                    nowMs(),
                    userInitiated = true,
                )
                failoverMachine.onConnected(best.targetKey, nowMs())
            }
            publishFailoverState()
            updateReadyBackup(plan.candidates, best.targetKey, best.profile.id)
            return OneTapOutcome.Started(plan, best, alreadyConnected = true)
        }
        val wave = PerformanceEngine.raceWave(plan.candidates)
        if (_state.value == ConnectionState.DISCONNECTED &&
            wave.size >= 2 && !Engines.running()
        ) {
            _state.value = ConnectionState.CONNECTING
            _error.value = null
            _errorHint.value = null
            AetherProcess.append(
                "[+] connection race: ${wave.size} measured candidates in parallel",
            )
            raceJob?.cancel()
            raceJob = scope.launch(Dispatchers.IO) {
                val winnerAttempt = runCatching {
                    kotlinx.coroutines.withTimeoutOrNull(35_000L) {
                        ConfigBuilder.raceExisting(
                            appContext,
                            wave.map { candidate ->
                                ConfigBuilder.Candidate(
                                    profile = candidate.profile,
                                    expectedCountry = candidate.exitCountry,
                                )
                            },
                        )
                    }
                }.getOrNull()
                if (_state.value != ConnectionState.CONNECTING) return@launch
                val winner = winnerAttempt?.let { attempt ->
                    wave.firstOrNull { it.profile.id == attempt.candidate.profile.id }
                } ?: best
                if (winnerAttempt != null) {
                    AetherProcess.append(
                        "[+] connection race winner: ${winner.targetKey} " +
                            "(${winnerAttempt.connectMs} ms to real traffic)",
                    )
                } else {
                    AetherProcess.append(
                        "[-] connection race: no winner in window; sequential chain",
                    )
                }
                val ordered = listOf(winner) +
                    plan.candidates.filter { it.targetKey != winner.targetKey }
                val orderedPlan = plan.copy(candidates = ordered)
                _bestPlan.value = orderedPlan
                updateReadyBackup(ordered, winner.targetKey, winner.profile.id)
                val raceDecision = synchronized(failoverLock) {
                    failoverChain = ordered.associateBy { it.targetKey }
                    failoverMode = mode
                    failoverNetworkHash =
                        NetworkRouteMemory.currentNetworkHash(appContext)
                    failoverMachine.start(
                        ordered.map {
                            AutoFailoverMachine.CandidateRef(
                                it.targetKey, it.profile.id, it.attemptTimeoutMs,
                            )
                        },
                        nowMs(), userInitiated = true,
                    )
                }
                publishFailoverState()
                if (raceDecision is AutoFailoverMachine.Decision.Launch &&
                    _state.value == ConnectionState.CONNECTING
                ) {
                    withContext(Dispatchers.Main) {
                        launchFailoverCandidate(winner, mode, viaService = true, forceService = true)
                    }
                }
            }
            return OneTapOutcome.Started(plan, best)
        }
        updateReadyBackup(plan.candidates, best.targetKey, best.profile.id)
        val decision = synchronized(failoverLock) {
            failoverChain = plan.candidates.associateBy { it.targetKey }
            failoverMode = mode
            failoverNetworkHash =
                NetworkRouteMemory.currentNetworkHash(appContext)
            failoverMachine.start(
                plan.candidates.map {
                    AutoFailoverMachine.CandidateRef(
                        targetKey = it.targetKey,
                        profileId = it.profile.id,
                        attemptTimeoutMs = it.attemptTimeoutMs,
                    )
                },
                nowMs(),
                userInitiated = true,
            )
        }
        publishFailoverState()
        return when (decision) {
            is AutoFailoverMachine.Decision.Launch -> {
                AetherProcess.append(
                    "[+] best connection: ${best.targetKey} " +
                        "(${best.evidence}, ${best.measuredMs ?: -1} ms measured), " +
                        "${plan.candidates.size} measured candidate(s) in chain",
                )
                launchFailoverCandidate(best, mode, viaService = true)
                OneTapOutcome.Started(plan, best)
            }
            else -> OneTapOutcome.NoEvidence(plan)
        }
    }

    private fun publishFailoverState() {
        _failoverState.value = failoverMachine.snapshot()
    }

    /** True while a failover episode owns the session. */
    private fun failoverActive(): Boolean = failoverMachine.isActive()

    private fun currentFailoverCandidate(): BestConnectionPlanner.Candidate? =
        failoverMachine.currentTargetKey()?.let { failoverChain[it] }

    /** User intent (manual connect/switch/disconnect) ends the episode. */
    private fun cancelFailover() {
        synchronized(failoverLock) {
            if (!failoverMachine.isActive() && !failoverPendingRelaunch) {
                // A finished episode (exhausted/stopped) must not keep
                // its status on the Home card after manual intent.
                if (failoverMachine.snapshot().phase ==
                    AutoFailoverMachine.Phase.EXHAUSTED
                ) {
                    failoverMachine.userStop()
                    failoverChain = emptyMap()
                    publishFailoverState()
                }
                return
            }
            failoverMachine.userStop()
            failoverPendingRelaunch = false
            failoverChain = emptyMap()
        }
        failoverJob?.cancel()
        failoverJob = null
        raceJob?.cancel()
        raceJob = null
        _readyBackup.value = null
        failoverDeadlineJob?.cancel()
        failoverDeadlineJob = null
        publishFailoverState()
    }

    /**
     * Launches one chain candidate through the normal service path
     * (TUN, watchdog, CONNECTED gate all stay the existing ones) and
     * arms its attempt deadline. A route candidate first persists
     * the applied profile, exactly like the Home suggestion apply.
     */
    private fun launchFailoverCandidate(
        candidate: BestConnectionPlanner.Candidate,
        mode: TrafficMode,
        viaService: Boolean,
        forceService: Boolean = false,
    ) {
        if (candidate.requiresProfileUpsert) {
            profiles.upsert(candidate.profile)
        }
        setActiveProfile(candidate.profile.id)
        _error.value = null
        _errorHint.value = null
        armFailoverDeadline(candidate)
        if (viaService && (forceService ||
                (_state.value != ConnectionState.CONNECTED &&
                    _state.value != ConnectionState.CONNECTING))
        ) {
            if (forceService) _state.value = ConnectionState.CONNECTING
            failoverInternalConnect = true
            val started = try {
                connect(appContext, mode)
            } finally {
                failoverInternalConnect = false
            }
            if (!started && _state.value != ConnectionState.CONNECTING &&
                failoverMachine.currentTargetKey() == candidate.targetKey &&
                failoverMachine.snapshot().phase ==
                AutoFailoverMachine.Phase.TRYING
            ) {
                // connect() refused before a service started and no
                // markError advanced the chain: count it honestly.
                handleFailoverFailure(
                    candidate.targetKey,
                    AutoFailoverMachine.FailureKind.LAUNCH_FAILED,
                )
            }
        } else {
            // A session is live (or winding down): full reconnect so
            // the TUN/service always belong to the new candidate. A
            // core-only swap under a dying service is how fake
            // "connected" states happen; the brief drop is honest.
            scheduleFailoverRelaunch(candidate, mode, delayMs = 1_000)
        }
    }

    private fun armFailoverDeadline(candidate: BestConnectionPlanner.Candidate) {
        failoverDeadlineJob?.cancel()
        val episode = failoverMachine.snapshot().episodeId
        failoverDeadlineJob = scope.launch {
            delay(candidate.attemptTimeoutMs)
            if (failoverMachine.snapshot().episodeId != episode) return@launch
            if (_state.value != ConnectionState.CONNECTING) return@launch
            // Neither connected nor errored inside the attempt window:
            // the machine turns the tick into a failover step.
            val decision = synchronized(failoverLock) {
                failoverMachine.onTick(nowMs())
            }
            publishFailoverState()
            handleFailoverDecision(
                decision,
                failedTargetKey = candidate.targetKey,
                kind = AutoFailoverMachine.FailureKind.TRAFFIC_TIMEOUT,
            )
        }
    }

    /**
     * Reports a failure of the current candidate. Returns true when
     * the failover chain handled it (next candidate scheduled, or a
     * duplicate report of an already-replaced target) and the caller
     * must NOT surface a terminal error; false when the chain is
     * exhausted/absent and the caller owns the honest error.
     */
    private fun handleFailoverFailure(
        targetKey: String,
        kind: AutoFailoverMachine.FailureKind,
    ): Boolean {
        val decision = synchronized(failoverLock) {
            failoverMachine.onFailure(targetKey, kind, nowMs())
        }
        publishFailoverState()
        return handleFailoverDecision(decision, targetKey, kind)
    }

    private fun handleFailoverDecision(
        decision: AutoFailoverMachine.Decision,
        failedTargetKey: String,
        kind: AutoFailoverMachine.FailureKind,
    ): Boolean = when (decision) {
        is AutoFailoverMachine.Decision.Launch -> {
            // The failed target's memory verdict: only its own
            // failure demotes it on this network.
            NetworkRouteMemory.recordFailure(
                failoverNetworkHash, failedTargetKey,
            )
            recordFailoverHealthFailure(failedTargetKey, kind)
            val next = failoverChain[decision.candidate.targetKey]
            if (next == null) {
                false
            } else {
                AetherProcess.append(
                    "[-] failover: $failedTargetKey failed ($kind); " +
                        "next measured candidate ${next.targetKey} " +
                        "(attempt ${decision.attempt})",
                )
                _error.value = null
                _errorHint.value = null
                _state.value = ConnectionState.CONNECTING
                // Ready backup: candidate/profile/evidence were prepared
                // while the live route was healthy, so no cooldown wait.
                val waitMs = if (_readyBackup.value?.targetKey == next.targetKey) 0L
                    else (decision.notBeforeMs - nowMs()).coerceAtLeast(0)
                scheduleFailoverRelaunch(
                    next,
                    failoverMode ?: settings.settings.value.defaultMode,
                    delayMs = waitMs,
                    episode = decision.episodeId,
                )
                true
            }
        }
        is AutoFailoverMachine.Decision.GiveUp -> {
            NetworkRouteMemory.recordFailure(
                failoverNetworkHash, failedTargetKey,
            )
            recordFailoverHealthFailure(failedTargetKey, kind)
            AetherProcess.append(
                "[-] failover: chain exhausted (${decision.reason}); " +
                    "surfacing the original error",
            )
            synchronized(failoverLock) {
                failoverPendingRelaunch = false
                failoverChain = emptyMap()
            }
            failoverDeadlineJob?.cancel()
            publishFailoverState()
            false
        }
        is AutoFailoverMachine.Decision.None -> {
            // Duplicate/stale report while the chain is already
            // walking: handled. No episode at all: not ours.
            failoverActive() || failoverPendingRelaunch
        }
        is AutoFailoverMachine.Decision.RetrySame -> true
        is AutoFailoverMachine.Decision.Wait -> true
    }

    /** One config-health failure for a failover candidate that really
     *  tried and failed to carry traffic. Unsupported configs and
     *  launch plumbing are not tunnel failures and never count. */
    private fun recordFailoverHealthFailure(
        failedTargetKey: String,
        kind: AutoFailoverMachine.FailureKind,
    ) {
        if (kind == AutoFailoverMachine.FailureKind.UNSUPPORTED ||
            kind == AutoFailoverMachine.FailureKind.LAUNCH_FAILED
        ) {
            return
        }
        recordHealthTunnel(failoverChain[failedTargetKey]?.profile?.id, proven = false)
    }

    /**
     * Teardown + reconnect for the next candidate, after its
     * cooldown. The old service/TUN are stopped first and the new
     * candidate goes through [connect] so the service, watchdog and
     * traffic gate are the ordinary ones. Generation guards keep the
     * old teardown from killing the new core.
     */
    private fun scheduleFailoverRelaunch(
        candidate: BestConnectionPlanner.Candidate,
        mode: TrafficMode,
        delayMs: Long,
        episode: Long = failoverMachine.snapshot().episodeId,
    ) {
        synchronized(failoverLock) { failoverPendingRelaunch = true }
        failoverJob?.cancel()
        failoverJob = scope.launch(Dispatchers.IO) {
            // Stop the session jobs and the owning service now; the
            // core kill is ordered before the reconnect in this same
            // coroutine so it can never land on the new core.
            stopSessionJobs()
            val owner = activeMode ?: mode
            when (owner) {
                TrafficMode.VPN -> stopServiceSafe(
                    appContext,
                    AetherVpnService::class.java,
                    AetherVpnService.ACTION_STOP,
                )
                TrafficMode.SOCKS -> stopServiceSafe(
                    appContext,
                    AetherSocksService::class.java,
                    AetherSocksService.ACTION_STOP,
                )
            }
            Engines.stop()
            if (delayMs > 0) delay(delayMs)
            val stillOurs = synchronized(failoverLock) {
                failoverPendingRelaunch &&
                    failoverMachine.markLaunched(
                        candidate.targetKey, episode, nowMs(),
                    )
            }
            publishFailoverState()
            if (!stillOurs) return@launch
            synchronized(failoverLock) { failoverPendingRelaunch = false }
            withContext(Dispatchers.Main) {
                launchFailoverCandidate(
                    candidate, mode, viaService = true, forceService = true,
                )
            }
        }
    }

    /**
     * The CONNECTED gate passed: real traffic crossed this target on
     * the current network. That is the only event allowed to write a
     * per-network memory success, and it closes the failover attempt
     * as connected (the chain stays armed for a later health loss).
     */
    private fun noteTrafficProven(profile: Profile) {
        val candidate = currentFailoverCandidate()
            ?.takeIf { it.profile.id == profile.id }
        val targetKey = candidate?.targetKey
            ?: BestConnectionPlanner.profileTargetKey(profile.id)
        val networkHash = NetworkRouteMemory.currentNetworkHash(appContext)
            ?: failoverNetworkHash
        if (candidate != null) {
            synchronized(failoverLock) {
                failoverMachine.onConnected(candidate.targetKey, nowMs())
                failoverNetworkHash = networkHash
            }
            failoverDeadlineJob?.cancel()
            publishFailoverState()
        }
        val repeatProof = targetKey == lastConnectedTargetKey &&
            networkHash == lastConnectedNetworkHash &&
            nowMs() - lastMemorySuccessAtMs < 10 * 60_000L
        lastConnectedTargetKey = targetKey
        lastConnectedProfileId = profile.id
        lastConnectedNetworkHash = networkHash
        if (repeatProof) return
        lastMemorySuccessAtMs = nowMs()
        // Config health: this gate pass is the one tunnel proof for
        // the session (the repeat-proof guard above is what makes it
        // once, not per health tick). Latency rides along only when
        // a real round trip has already been measured.
        recordHealthTunnel(profile.id, proven = true, latencyMs = _latency.value)
        NetworkRouteMemory.recordSuccess(
            networkHash = networkHash,
            targetKey = targetKey,
            profileId = profile.id,
            method = profile.method,
            exit = profileExit(profile),
        )
    }

    /** Exit country a profile's route fields pin, "" when none. */
    private fun profileExit(profile: Profile): String = when (profile.method) {
        Method.MASQUE, Method.MIM -> profile.handshakeVia
        Method.GOOL -> profile.nat64
        Method.PSIPHON, Method.PSIPHON_ONLY -> profile.psiphonRegion
        // Tor-only (circuit) and Zero Trust (organization gateway)
        // decide their own exit; no pinned country to remember.
        Method.TOR_ONLY, Method.ZERO_TRUST, Method.TOR_REVERSE, Method.PSIPHON_REVERSE -> ""
        else -> ""
    }.trim().uppercase(java.util.Locale.US)

    /** Central teardown of the session's background jobs. Every exit path
     *  (disconnect, error, service stop) goes through here so no watchdog
     *  or health loop can outlive its session and wake the radio. */
    private fun stopSessionJobs() {
        watchdog?.cancel()
        watchdog = null
        healthJob?.cancel()
        healthJob = null
        // Per-config limits: every session exit (disconnect, error,
        // service stop, failover relaunch) persists the spent bytes
        // here, so no path can drop the accounting.
        finalizeLimitWatch()
    }

    /**
     * v1.1.2 privacy (PrivacySweep): erase the usage stats in memory and on
     * disk. The lateinit guard keeps the sweep safe at any lifecycle point.
     */
    fun purgeUsageStats() {
        runCatching { stats.clearAll() }
    }

    /**
     * True when VpnService consent has already been granted.
     * v1.1.1: VpnService.prepare() is a binder call that rethrows from the
     * system server while ConnectivityService restarts (boot, package update,
     * MIUI background trim) - an unguarded call here killed the widget
     * repaint and the boot receiver. "Unknown" now reads as NOT prepared,
     * which every caller treats as the safe hand-off.
     */
    fun vpnPrepared(context: Context): Boolean =
        runCatching { VpnService.prepare(context) == null }.getOrDefault(false)

    /**
     * Entry point. In VPN mode the request goes to [AetherVpnService]; if the
     * one-time consent dialog is still missing, the caller should show it and
     * call again once [vpnPrepared] turns true. Every failure mode is turned
     * into a user-facing error: nothing here may throw, because a throw from
     * a Compose click handler takes the whole app down ("the app threw me
     * out on connect").
     */
    fun connect(context: Context, mode: TrafficMode? = null): Boolean {
        // A manual connect is fresh user intent and ends any failover
        // episode; the one-tap/failover path flags its own calls.
        if (!failoverInternalConnect) cancelFailover()
        return runCatching {
            // No default-profile seeding: silently inventing a "MASQUE"
            // profile made a fresh install connect with settings the user
            // never chose. No profile at all is an honest, actionable
            // error; an existing-but-unselected profile is still picked.
            val profile = activeProfile()
                ?: profiles.profiles.value.firstOrNull()
            if (profile == null) {
                markError(appContext.localized().getString(com.aethergui.app.R.string.error_no_profile))
                return false
            }
            // Unsupported plaintext public config: honest error now,
            // no service, no CONNECTING, no watchdog retry loop.
            unsupportedMessage(profile)?.let { (message, hint) ->
                setActiveProfile(profile.id)
                AetherProcess.append(
                    "[-] connect refused: unsupported plaintext " +
                        "${profile.method.methodLabel} config " +
                        "(${profile.xrayAddress}:${profile.xrayPort})",
                )
                markError(message, hint)
                return false
            }
            // Per-config expiry/volume limit: honest error now, no
            // service, no CONNECTING - same gate as unsupported above.
            limitBlockedMessage(profile)?.let { (message, hint) ->
                setActiveProfile(profile.id)
                AetherProcess.append(
                    "[-] connect refused: config limit reached " +
                        "(${profile.name})",
                )
                markError(message, hint)
                return false
            }
            val effectiveMode = mode ?: settings.settings.value.defaultMode
            // v1.0.15: refresh the Iranian bypass list first, so a newly
            // installed local app is never tunneled by accident.
            runCatching { SmartBypass.syncIfEnabled(context) }
            _error.value = null
            _errorHint.value = null
            foreignGuardAttempts = 0
            AetherProcess.h2FallbackTried = false
            AetherProcess.peerFallbackTried = false
            setActiveProfile(profile.id)
            // v1.0.19: an honest stop only when EVERY positive pick is a
            // country the method can never reach - a pre-v1.0.18 pick or a
            // restored backup, the kind of allow-list the core would loop on
            // forever. The picker now lists all countries (badged with the
            // protocol that reaches them), so a mixed list such as "DE,FR"
            // stays legal: --exit-loc tries each country until one answers,
            // and it settles on the reachable one.
            val rawLoc = profile.exitLoc.trim()
            if (rawLoc.isNotEmpty() && !rawLoc.startsWith("!") && profile.method.routeFamily) {
                val allowed = Countries.exitChoices(profile.method)
                val positives = rawLoc.split(',')
                    .map { it.trim().uppercase(java.util.Locale.US) }
                    .filter { it.length == 2 }
                val anyReachable = positives.any { it == "IR" || it in allowed }
                if (positives.isNotEmpty() && !anyReachable) {
                    val hintRes = if (profile.method == Method.GOOL) {
                        com.aethergui.app.R.string.hint_exit_unsupported_gool
                    } else {
                        com.aethergui.app.R.string.hint_exit_unsupported_masque
                    }
                    markError(
                        appContext.localized().getString(com.aethergui.app.R.string.error_exit_unsupported),
                        appContext.localized().getString(hintRes),
                    )
                    return false
                }
            }
            val intent = when (effectiveMode) {
                TrafficMode.VPN ->
                    Intent(context, AetherVpnService::class.java)
                        .setAction(AetherVpnService.ACTION_CONNECT)
                TrafficMode.SOCKS ->
                    Intent(context, AetherSocksService::class.java)
                        .setAction(AetherSocksService.ACTION_CONNECT)
            }
            // startForegroundService throws on some OEM ROMs when the app was
            // just backgrounded (floating bubble, tile). A plain startService
            // still reaches a service that is already alive, which is exactly
            // the "connect while a previous session is winding down" case.
            // Claim the session BEFORE the service starts: a late teardown
            // of the previous session (other mode's service stop, async
            // engine kill) must already see the new mode/generation and
            // leave this session alone. launchCore re-affirms activeMode.
            sessionGeneration++
            activeMode = effectiveMode
            _state.value = ConnectionState.CONNECTING
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (t: Throwable) {
                context.startService(intent)
            }
            true
        }.getOrDefault(false)
    }

    fun disconnect(context: Context) {
        // The user ended the session: no failover relaunch may
        // resurrect it, whatever timer or callback is still pending.
        cancelFailover()
        val generation = ++sessionGeneration
        _state.value = ConnectionState.DISCONNECTING
        stopSessionJobs()
        // Stop only the service that owns this session. Stopping BOTH
        // created the idle service just to stop it, and its
        // onServiceStopped/afterEngineTeardown then raced the next
        // connect - the classic VPN->SOCKS switch that died seconds in.
        // Unknown owner (error before launch) still stops both.
        when (activeMode) {
            TrafficMode.VPN ->
                stopServiceSafe(context, AetherVpnService::class.java, AetherVpnService.ACTION_STOP)
            TrafficMode.SOCKS ->
                stopServiceSafe(context, AetherSocksService::class.java, AetherSocksService.ACTION_STOP)
            null -> {
                stopServiceSafe(context, AetherVpnService::class.java, AetherVpnService.ACTION_STOP)
                stopServiceSafe(context, AetherSocksService::class.java, AetherSocksService.ACTION_STOP)
            }
        }
        // Belt-and-braces: if a service never reports back (process death on a
        // vendor ROM, a wedged native stop), settle the UI instead of spinning
        // in "Disconnecting" forever. Traffic is already cut by then because
        // the services close their interface the moment they receive the stop.
        scope.launch(Dispatchers.IO) {
            delay(6_000)
            if (isCurrentGeneration(generation) &&
                _state.value == ConnectionState.DISCONNECTING
            ) {
                // Escalate: kill the core, then try to rip the services down
                // too - a stop intent that never got delivered would otherwise
                // leave a live VPN interface routing into a dead tunnel.
                AetherProcess.stop()
                Engines.stop()
                runCatching { context.stopService(Intent(context, AetherVpnService::class.java)) }
                runCatching { context.stopService(Intent(context, AetherSocksService::class.java)) }
                activeMode = null
                _state.value = ConnectionState.DISCONNECTED
            }
        }
    }

    /**
     * The stop intent is delivered with startForegroundService() while the app
     * is visible, but the very same call can arrive from the quick-settings
     * tile or automation while the app is in the background - there Android
     * throws ForegroundServiceStartNotAllowedException, which used to kill the
     * whole process. Fall back to plain startService() in that case; if even
     * that is refused the service stops itself on destroy.
     */
    private fun stopServiceSafe(context: Context, cls: Class<*>, action: String) {
        val intent = Intent(context, cls).setAction(action)
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (t: Throwable) {
            try {
                context.startService(intent)
            } catch (_: Throwable) {
                // Process is gone; nothing more we can do.
            }
        }
    }

    fun toggle(context: Context) = when (_state.value) {
        ConnectionState.CONNECTED, ConnectionState.CONNECTING,
        ConnectionState.DISCONNECTING,
        -> disconnect(context)
        else -> connect(context)
    }

    /** How long a mid-session switch may wait for the new core before the
     *  honest timeout error lands (longer than the connect deadline guard on
     *  the aether scan path; the watchdog keeps owning retries). */
    private const val SWITCH_DEBOUNCE_MS = 900L
    private const val SWITCH_READY_TIMEOUT_MS = 150_000L

    // v1.1.0: the quality alert's thresholds - a ping above the chosen
    // level for three straight minutes says so once, quietly, then goes
    // quiet for half an hour (see startHealthMonitor). v1.1.7: the ping level
    // moved to the Connection & stability picker (healthPingMs); the streak
    // window and the cooldown stay tuned constants.
    private const val QUALITY_STREAK_MS = 180_000L
    private const val QUALITY_ALERT_COOLDOWN_MS = 30 * 60_000L

    private fun nowMs(): Long = System.currentTimeMillis()

    /**
     * v1.0.21, Feature B: the quick switcher's engine. Disconnected, it only
     * selects the profile - connecting stays the user's explicit move. In a
     * live session it swaps the core mid-flight through the SAME relaunch
     * mechanics the watchdog and the peer fallback use (Engines.stop +
     * Engines.relaunch): Engines.start picks the right core from the new
     * profile's method family, so a VLESS -> MASQUE switch is as legal as a
     * VLESS -> VLESS one. Stats, the session clock and the notification keep
     * running - the SOCKS port and the tun do not move; only the core behind
     * them changes, and the ready-watch below re-arms the health monitor the
     * moment the new core answers.
     */
    fun switchProfile(context: Context, id: String): Boolean = runCatching {
        val profile = profiles.byId(id) ?: return@runCatching false
        val now = SystemClock.elapsedRealtime()
        if (now - lastSwitchAt < SWITCH_DEBOUNCE_MS) return@runCatching false
        lastSwitchAt = now
        if (_state.value == ConnectionState.CONNECTED ||
            _state.value == ConnectionState.CONNECTING
        ) {
            // Unsupported plaintext public config: refuse the switch
            // and KEEP the live session - tearing a working tunnel
            // down for a config the core will refuse is the worst
            // outcome. The reason rides the error banner; the state
            // stays honestly CONNECTED/CONNECTING on the old profile.
            unsupportedMessage(profile)?.let { (message, hint) ->
                AetherProcess.append(
                    "[-] switch refused: unsupported plaintext " +
                        "${profile.method.methodLabel} config " +
                        "(${profile.xrayAddress}:${profile.xrayPort}); " +
                        "keeping the current session",
                )
                _error.value = message
                _errorHint.value = hint
                return@runCatching false
            }
            // Per-config limit: same refusal shape - an expired or
            // exhausted config never tears a working tunnel down.
            limitBlockedMessage(profile)?.let { (message, hint) ->
                AetherProcess.append(
                    "[-] switch refused: config limit reached " +
                        "(${profile.name}); keeping the current session",
                )
                _error.value = message
                _errorHint.value = hint
                return@runCatching false
            }
            // A manual pick overrides any failover episode.
            cancelFailover()
            // Persist the outgoing config's spent bytes before the
            // switch; the new config's watch starts below. The
            // session counters keep running across a switch, so the
            // new watch baselines on the current rx+tx and only
            // counts deltas from here.
            finalizeLimitWatch()
            val mode = activeMode ?: settings.settings.value.defaultMode
            setActiveProfile(id)
            _error.value = null
            _errorHint.value = null
            AetherProcess.h2FallbackTried = false
            AetherProcess.peerFallbackTried = false
            foreignGuardAttempts = 0
            _ip.value = null
            _originIp.value = null
            _ipProtected.value = null
            clearLatency()
            _state.value = ConnectionState.CONNECTING
            lastLaunchArgs = mode to profile
            // Per-config limits: watch the switched-to config from
            // here (expiry during the switch warm-up cuts it too).
            startLimitWatch(profile)
            // The old core's monitor must not judge the new core's warm-up
            // as a dead tunnel while the switch is in flight.
            healthJob?.cancel()
            healthJob = null
            scope.launch(Dispatchers.IO) {
                // v1.1.1: guarded - a throw out of this block used to hit the
                // (then unguarded) app scope and hard-exit the process.
                runCatching {
                    Engines.stop()
                    // A switched-to profile starts with a clean instant-exit
                    // streak; the watchdog's own relaunches must not reset it.
                    if (Engines.relaunch(appContext, profile, resetXrayStreak = true)) {
                        appendReconnectLog()
                        // The same CONNECTED gate the services use: MASQUE
                        // greeting+READY as before, Xray only once real
                        // traffic crossed its outbound.
                        val port = settings.settings.value.socksPort
                        val deadline = System.currentTimeMillis() + SWITCH_READY_TIMEOUT_MS
                        while (System.currentTimeMillis() < deadline) {
                            if (_state.value != ConnectionState.CONNECTING) {
                                // A disconnect landed mid-switch; stop watching.
                                return@launch
                            }
                            Engines.xrayFatalError()?.let { detail ->
                                markError(xrayErrorMessage(detail))
                                return@launch
                            }
                            val gate = Engines.connectedGate(port)
                            // The traffic probe can block for seconds; a
                            // disconnect inside it must not be resurrected.
                            if (_state.value != ConnectionState.CONNECTING) return@launch
                            when (gate) {
                                Engines.Gate.READY -> {
                                    _state.value = ConnectionState.CONNECTED
                                    _tunnelAlive.value = true
                                    // Gate-verified traffic: this target
                                    // is now proven on this network.
                                    noteTrafficProven(profile)
                                    startHealthMonitor(port)
                                    return@launch
                                }
                                Engines.Gate.TIMED_OUT -> {
                                    AetherProcess.append(
                                        "[-] xray traffic verification timed out; " +
                                            "the outbound never dialed through",
                                    )
                                    markError(
                                        appContext.localized().getString(
                                            com.aethergui.app.R.string.error_connect_timeout,
                                        ) + xrayDetailSuffix(),
                                    )
                                    return@launch
                                }
                                Engines.Gate.WAITING -> {}
                            }
                            delay(1000)
                        }
                        markError(appContext.localized().getString(com.aethergui.app.R.string.error_connect_timeout))
                    } else {
                        markError(appContext.localized().getString(com.aethergui.app.R.string.error_process_start))
                    }
                }.onFailure {
                    markError(it.message ?: it.javaClass.simpleName)
                    runCatching { CrashGuard.record("switch-profile", it) }
                }
            }
        } else {
            // DISCONNECTED/ERROR: selection only, no surprise connect.
            cancelFailover()
            setActiveProfile(id)
        }
        true
    }.getOrDefault(false)

    // Called by services --------------------------------------------------------------

    /** Starts the core for the active profile. Returns false when spawn fails.
     *  [override] relaunches with a modified profile (the H2 fallback) without
     *  touching the stored one; the watchdog then keeps retrying that variant. */
    fun launchCore(context: Context, mode: TrafficMode, override: Profile? = null): Boolean = runCatching {
        // Never seed a default profile here either: a core launch with no
        // profile is the same honest error connect() reports.
        val profile = override ?: activeProfile() ?: run {
            markError(appContext.localized().getString(com.aethergui.app.R.string.error_no_profile))
            return false
        }
        // Same unsupported gate as connect(), for service-driven and
        // fallback launches that never passed through connect().
        unsupportedMessage(profile)?.let { (message, hint) ->
            AetherProcess.append(
                "[-] launch refused: unsupported plaintext " +
                    "${profile.method.methodLabel} config " +
                    "(${profile.xrayAddress}:${profile.xrayPort})",
            )
            markError(message, hint)
            return false
        }
        // Same per-config limit gate as connect(), for service-driven
        // and fallback launches that never passed through connect().
        // A live session's own relaunch is judged on the persisted
        // total; the watch's live total is at most one persist
        // interval ahead and cuts the session itself when reached.
        limitBlockedMessage(profile)?.let { (message, hint) ->
            AetherProcess.append(
                "[-] launch refused: config limit reached (${profile.name})",
            )
            markError(message, hint)
            return false
        }
        val s = settings.settings.value
        // Pre-flight, PattNG's checkSessionPorts + reapStale: a port held by
        // an ORPHANED core was just cleared by the reaper. A still-live holder
        // is usually OUR previous core winding down from a just-finished
        // disconnect (its kill is async and takes up to ~3s). v1.0.23: the
        // busy port now gets a bounded grace wait here (and a proper process
        // reap inside AetherProcess.start), so the fresh core never spawns
        // into a port that is about to be freed - no more bind-death churn.
        AetherProcess.reapStale(context, alsoBinary = XrayProcess.corePath(context))
        if (!AetherProcess.portFree(s.socksPort)) {
            // v1.0.23 deep fix (the user's log): "SOCKS port busy; previous core
            // may still be closing" used to be only a hint - the fresh core then
            // died on its bind, the watchdog relaunched it again and again, and
            // a fast off-then-on tap burned restarts. The kill is async, so give
            // the dying holder a SHORT bounded grace on the calling thread (the
            // services call this from onStartCommand - stay far under any ANR
            // budget), then fail honestly instead of looping.
            AetherProcess.append(
                "[-] SOCKS port ${s.socksPort} busy; waiting for the previous core to release it",
            )
            val deadline = System.currentTimeMillis() + 2_000
            while (System.currentTimeMillis() < deadline) {
                Thread.sleep(100)
                if (AetherProcess.portFree(s.socksPort)) break
            }
            if (!AetherProcess.portFree(s.socksPort)) {
                // Still held after the grace period: the holder is a stranger
                // (another app, a wedged process we cannot touch). Kill our own
                // engines once more, give it one more second, then report.
                Engines.stop()
                Thread.sleep(1_000)
                if (!AetherProcess.portFree(s.socksPort)) {
                    AetherProcess.append(
                        "[-] SOCKS port ${s.socksPort} still held; cannot start",
                    )
                    _error.value = appContext.localized().getString(com.aethergui.app.R.string.error_port_busy)
                    _state.value = ConnectionState.ERROR
                    return false
                }
            }
            AetherProcess.append("[+] SOCKS port ${s.socksPort} is free; starting")
        }
        lastLaunchArgs = mode to profile
        // A fresh launch has no measured round trip yet; yesterday's
        // latency must never be attributed to this attempt's proof.
        clearLatency()
        // v1.0.20: the engine pick lives in Engines - Xray family or aether -
        // so both services and the watchdog stay core-agnostic.
        val started = Engines.start(context, mode, profile)
        if (!started) {
            _error.value = appContext.localized().getString(com.aethergui.app.R.string.error_process_start)
            _state.value = ConnectionState.ERROR
            return false
        }
        activeMode = mode
        _state.value = ConnectionState.CONNECTING
        reconnectAttempts = 0
        // Per-config limits: enforce from the launch, so an expiry
        // during a long scan/connect warm-up still cuts the session.
        startLimitWatch(profile)
        // v1.0.16: the floating speed bubble is retired - the status
        // notification carries the live line instead.
        startWatchdog()
        true
    }.getOrDefault(false)

    /**
     * v1.0.18: one automatic retry that drops a pinned --peer which never
     * verified, so the core's own endpoint scan can look for a live one. A
     * forced peer skips that scan ("probe skipped" in the logs), so a dead
     * pin otherwise fails every reconnect with the same dead profiles. One
     * shot per session via [AetherProcess.peerFallbackTried]; returns true
     * when the relaunch was started.
     */
    fun tryPeerFallback(context: Context, mode: TrafficMode): Boolean {
        if (AetherProcess.peerFallbackTried) return false
        val current = activeProfile() ?: return false
        if (current.peer.isBlank()) return false
        AetherProcess.peerFallbackTried = true
        AetherProcess.append(
            "[-] pinned endpoint ${current.peer} never verified; retrying once with the " +
                "automatic scan (clear the profile's endpoint field to pin one again)",
        )
        _error.value = null
        _errorHint.value = null
        return launchCore(context, mode, current.copy(peer = ""))
    }

    /** The tunnel (or the plain listener) started serving traffic. */
    fun markConnected(port: Int) {
        if (_state.value == ConnectionState.CONNECTED) return
        _state.value = ConnectionState.CONNECTED
        _tunnelAlive.value = true
        // The gate that led here verified real traffic: record the
        // per-network proof and close the failover attempt. A manual
        // session records its profile the same way, which is how an
        // Xray config earns traffic-proven tier on this network.
        activeProfile()?.let { noteTrafficProven(it) }
        // A fresh session re-measures both ends of the route; yesterday's
        // origin must never pose as today's.
        _originIp.value = null
        // v1.0.21: a fresh session opens a fresh latency page - the previous
        // session's samples stay readable until this moment (Details sheet).
        com.aethergui.app.core.LatencyHistory.onSessionStart()
        // v1.1.0: the health journal opens a new session event, and the
        // (throttled) support reminder gets its "third successful connect"
        // tick. Both are fire-and-forget on the app scope.
        scope.launch {
            runCatching { HealthLog.onConnected(appContext) }
            runCatching { com.aethergui.app.service.SupportNotifier.onConnected(appContext) }
        }
        val mode = activeMode ?: settings.settings.value.defaultMode
        stats.start(scope, vpnActive = mode == TrafficMode.VPN, statsPort = port)
        // Per-config limits: stats.start just reset the session
        // counters, so rebase the watch's delta tracking on them
        // (and start the watch if this session somehow skipped
        // launchCore/switchProfile).
        activeProfile()?.let { startLimitWatch(it, rebaseSession = true) }
        startHealthMonitor(port)
        scope.launch {
            delay(1200)
            // v1.1.2 privacy: with the exit-IP display off, no third-party IP
            // service is asked at all - neither through the tunnel nor (never
            // anyway now) directly. The home card stays quiet; the tunnel is
            // completely unaffected.
            if (!settings.settings.value.ipLookup) {
                _ip.value = IpInfo()
                _originIp.value = null
                _ipProtected.value = null
                return@launch
            }
            val tunneled = IpInfoFetcher.fetchWithRetry(appContext, port)
            _ip.value = tunneled ?: IpInfo()
            // The leak badge only means something in VPN mode: with plain
            // SOCKS the device traffic is not tunneled at all, and showing
            // "protected" there would be wrong. The route origin is still
            // real in SOCKS mode, though - a direct probe IS this device's
            // own address there - so measure it for the route card.
            if (mode != TrafficMode.VPN) {
                _ipProtected.value = null
                _originIp.value = IpInfoFetcher.fetchDirect()
                return@launch
            }
            if (tunneled != null && tunneled.ip.isNotBlank()) {
                // Foreign-exit guard (AetherST's MIM guard): the user asked for a
                // non-Iran exit but Cloudflare landed the session on an Iranian
                // datacenter. Drop the cached gateway and rescan fresh, bounded
                // to two rounds so a foreign-exit-only network cannot loop.
                // Only the route family (masque/gool/mim) carries an exit
                // policy; tor and psiphon pick their own exit and a rescan
                // could never move it.
                val wantForeign = activeProfile()?.exitLoc?.trim()
                    ?.let { it.isNotBlank() && !it.equals("IR", ignoreCase = true) } == true &&
                    activeProfile()?.method?.routeFamily == true
                // v1.1.4: the static-IP promise outranks the foreign-exit guard.
                // Dropping the cached gateway to rescan is exactly how the exit
                // address starts wandering, so with the switch on the pinned
                // tunnel is kept and the guard says so in the log instead.
                val guardBlockedByStaticIp = wantForeign &&
                    tunneled.loc == "IR" &&
                    settings.settings.value.staticIp
                if (guardBlockedByStaticIp) {
                    AetherProcess.append(
                        "[-] exit landed in IR; the static-IP switch keeps the pinned " +
                            "gateway instead of rescanning (a rescan is how the exit " +
                            "address changes). Turn the switch off to let the " +
                            "foreign-exit guard try again.",
                    )
                }
                if (wantForeign && tunneled.loc == "IR" &&
                    foreignGuardAttempts < 2 && !guardBlockedByStaticIp
                ) {
                    foreignGuardAttempts++
                    AetherProcess.append(
                        "[-] exit landed in IR; Cloudflare anchors a WARP egress to the client's " +
                            "own country, so plain WARP never reads foreign here. " +
                            "Rescanning for a foreign gateway (try $foreignGuardAttempts/2)",
                    )
                    _ip.value = null
                    _originIp.value = null
                    _ipProtected.value = null
                    _state.value = ConnectionState.CONNECTING
                    val relaunch = lastLaunchArgs
                    scope.launch(Dispatchers.IO) {
                        runCatching {
                            Engines.stop()
                            val relaunchArgs = relaunch ?: return@launch
                            AetherArgs.clearLastConn(appContext.filesDir, relaunchArgs.second.id)
                            if (Engines.relaunch(appContext, relaunchArgs.second)) {
                                ConnectionManager.appendReconnectLog()
                            }
                        }.onFailure {
                            runCatching { CrashGuard.record("foreign-exit-relaunch", it) }
                        }
                    }
                    return@launch
                }
                if (wantForeign && tunneled.loc == "IR" && !guardBlockedByStaticIp) {
                    // All rescans exhausted: keep this tunnel instead of looping,
                    // and tell the user WHY the exit still reads Iranian and
                    // what actually moves it abroad.
                    AetherProcess.append(
                        "[-] no foreign exit found: Cloudflare geolocates the WARP egress to " +
                            "your own country. Use Psiphon (foreign exit by design), gool " +
                            "(NAT64 exit), or handshake-via to move it abroad.",
                    )
                }
                // Leak check: compare the tunneled exit against the real
                // address. The app itself is excluded from the VPN (the core
                // needs to reach the network), so a direct probe from here
                // reports the REAL ip; if both match the tunnel is not
                // carrying our traffic. One retry absorbs a flaky network.
                val direct = IpInfoFetcher.fetchDirect() ?: IpInfoFetcher.fetchDirect()
                // The same real direct probe is the route card's origin:
                // its loc is measured, never assumed. A blank loc (bare-IP
                // fallback) leaves the origin honestly unknown.
                _originIp.value = direct
                // With split tunneling active, apps outside the tunnel
                // see the real IP by design: the device is only
                // PARTIALLY protected, so the badge is withheld (null)
                // instead of claiming "Protected" for the whole phone.
                val s = settings.settings.value
                val verdict = TunnelLeakGuard.verdict(
                    mode = mode,
                    tunneledIp = tunneled.ip,
                    directIp = direct?.ip,
                    splitActive = TunnelLeakGuard.splitActive(s.splitMode, s.splitPackages.size),
                )
                if (verdict == TunnelLeakGuard.Verdict.PARTIAL) {
                    AetherProcess.append(
                        "[*] leak check: tunnel exit differs from the real address, " +
                            "but split tunneling lets some apps bypass by design; " +
                            "those apps see the real IP",
                    )
                }
                _ipProtected.value = when (verdict) {
                    TunnelLeakGuard.Verdict.PROTECTED -> true
                    TunnelLeakGuard.Verdict.LEAKING -> false
                    TunnelLeakGuard.Verdict.PARTIAL,
                    TunnelLeakGuard.Verdict.UNKNOWN -> null
                }
            } else {
                _ipProtected.value = null
                // Exit unmeasured, but the origin can still be real.
                _originIp.value = IpInfoFetcher.fetchDirect()
            }
        }
    }

    // Live health monitor (v1.0.11) ------------------------------------------

    /**
     * "Connected" now means the tunnel answered a REAL request recently.
     *
     * Proof and latency are separate measurements: [SocksProbe.trafficVerified]
     * is the boolean real-bytes proof that decides alive/dead, and
     * [SocksProbe.tunnelRttMs] (TLS-hello median, warm-up excluded) is
     * the delay number. A proof miss - or a latency miss - clears the
     * shown latency and its timestamp instead of leaving a stale
     * number on screen.
     *
     * The heavier trace still runs, but on its own slow cadence (every 4th
     * healthy tick) because that is what keeps the EXIT CARD honest, not the
     * latency; and it doubles as the safety net before a miss is counted - a
     * network that blocks 1.1.1.1:80 at the exit would otherwise restart a
     * perfectly healthy session. Two real misses in a row still mean the
     * tunnel died while the process lived (the black-hole case): the core is
     * restarted through the watchdog when auto-reconnect is on, or the
     * failure is surfaced when not.
     */
    private fun batteryPercent(): Double? = runCatching {
        val intent = appContext.registerReceiver(
            null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED),
        ) ?: return null
        val level = intent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) null else level * 100.0 / scale
    }.getOrNull()

    private fun startHealthMonitor(port: Int) {
        healthJob?.cancel()
        clearLatency()
        val interval = settings.settings.value.healthCheckSecs
        if (interval <= 0) return
        healthJob = scope.launch(Dispatchers.IO) {
            var misses = 0
            var ticks = 0
            var highStreakMs = 0L
            var lastQualityAlertAt = 0L
            var lastSessionBytes = -1L
            var skippedProbes = 0
            var appMisses = 0
            // Tick of the last exit-location fetch made because the
            // shown location was stale/missing. Far past, so the first
            // stale tick fetches immediately; retries then throttle.
            var lastStaleExitFetchTick = -100
            var stableTicks = 0
            var previousRtt: Long? = null
            var nextDelayMs = interval * 1000L
            var maxTrafficSkips = 2
            val batteryStartPct = batteryPercent()
            val batteryStartAtMs = nowMs()
            while (isActive && _state.value == ConnectionState.CONNECTED) {
                delay(nextDelayMs)
                if (_state.value != ConnectionState.CONNECTED) break
                ticks++
                // Battery: real traffic counters advancing through the
                // tunnel ARE liveness proof - no probe bytes needed.
                // While traffic flows, probe at most every 3rd tick (the
                // latency readout still refreshes regularly); an idle
                // tunnel probes every tick exactly as before, so the
                // black-hole detection window never widens when it
                // matters. A miss resets the skip immediately.
                val sessionBytes = runCatching {
                    stats.session.value.let { it.rx + it.tx }
                }.getOrDefault(-1L)
                val trafficAdvanced = lastSessionBytes >= 0 &&
                    sessionBytes > lastSessionBytes
                lastSessionBytes = sessionBytes
                if (trafficAdvanced && misses == 0 &&
                    skippedProbes < maxTrafficSkips
                ) {
                    skippedProbes++
                    stableTicks++
                    _tunnelAlive.value = true
                    val plan = PerformanceEngine.healthPlan(
                        trafficAdvanced = true, misses = misses,
                        rttMs = previousRtt,
                        highPingMs = settings.settings.value.healthPingMs.toLong(),
                        stableTicks = stableTicks,
                        batterySaver = BatteryGuard.active.value,
                    )
                    maxTrafficSkips = plan.maxTrafficSkips
                    nextDelayMs = (interval * 1000L * plan.intervalMultiplier)
                        .toLong().coerceIn(5_000L, 180_000L)
                    continue
                }
                skippedProbes = 0
                // Real-bytes proof every tick, as a BOOLEAN: a bare
                // CONNECT is answered instantly by no-handshake
                // outbounds (Shadowsocks) even when the server is
                // dead, so it can never detect the black hole it
                // exists to catch.
                val proven = runCatching {
                    SocksProbe.trafficVerified(port, timeoutMs = 4_000)
                }.getOrDefault(false)
                if (proven) {
                    misses = 0
                    _tunnelAlive.value = true
                    // Latency on its own: TLS-hello median. A miss
                    // clears the readout (proof stays alive - the
                    // tunnel carried bytes, it just has no current
                    // delay number).
                    val rtt = runCatching {
                        SocksProbe.tunnelRttMs(port)
                    }.getOrNull()
                    if (rtt != null) {
                        _latency.value = rtt
                        _latencyMeasuredAt.value = nowMs()
                    } else {
                        clearLatency()
                    }
                    // Advisory app-level check, slow cadence, LOG ONLY:
                    // a UDP/Telegram probe miss must never kill or
                    // fail over a tunnel that just proved real HTTP
                    // bytes (v1.2.9 regression: healthy gool core
                    // stopped, exit 143, connect felt slow/dead).
                    if (ticks % 8 == 0 && Engines.active == Engines.Kind.XRAY) {
                        val appOk = runCatching {
                            SocksProbe.appLevelVerified(port, timeoutMs = 3_000)
                        }.getOrDefault(false)
                        if (appOk) {
                            appMisses = 0
                        } else if (++appMisses == 1) {
                            AetherProcess.append(
                                "[-] advisory: UDP/DNS or Telegram DC slow " +
                                    "through this config (tunnel kept; HTTP proof ok)",
                            )
                        }
                    }
                    if (rtt != null) {
                        // v1.0.21: every real measurement lands in the ring
                        // buffer the Details sheet draws.
                        com.aethergui.app.core.LatencyHistory.record(rtt)
                        // The same real RTT feeds the per-network memory
                        // EWMA (persist-throttled inside the store), so a
                        // remembered target carries a measured latency.
                        val throughputBps = runCatching {
                            stats.speeds.value.lastOrNull()?.let {
                                ((it.rxPerSec + it.txPerSec) * 8).toLong()
                            }
                        }.getOrNull()
                        val elapsedHours =
                            (nowMs() - batteryStartAtMs) / 3_600_000.0
                        val batteryNow = batteryPercent()
                        val batteryRate = if (batteryStartPct != null &&
                            batteryNow != null && elapsedHours >= 0.25 &&
                            batteryNow < batteryStartPct
                        ) {
                            (batteryStartPct - batteryNow) / elapsedHours
                        } else null
                        lastConnectedTargetKey?.let { target ->
                            NetworkRouteMemory.recordSample(
                                lastConnectedNetworkHash, target, rtt,
                                PerformanceEngine.jitter(previousRtt, rtt),
                                throughputBps, batteryRate,
                            )
                        }
                        previousRtt = rtt
                        // v1.1.0: ... and into the 5-minute buckets of the
                        // health journal the Stats card and the Pulse widget
                        // read from.
                        runCatching { HealthLog.recordPing(appContext, rtt) }
                        // v1.1.0: the quality alert - a persistently high ping
                        // (above 400 ms for 3 straight minutes) says so once,
                        // quietly, at most every 30 minutes, only while the
                        // user's "connection quality alerts" switch is on.
                        // v1.1.7: the threshold is the Connection & stability
                        // picker now, read fresh every tick so a change steers
                        // the LIVE session without a reconnect.
                        if (rtt > settings.settings.value.healthPingMs) {
                            highStreakMs += interval * 1000L
                            if (highStreakMs >= QUALITY_STREAK_MS &&
                                nowMs() - lastQualityAlertAt >= QUALITY_ALERT_COOLDOWN_MS &&
                                settings.settings.value.healthAlerts
                            ) {
                                lastQualityAlertAt = nowMs()
                                highStreakMs = 0
                                runCatching {
                                    com.aethergui.app.service.NotificationHelper
                                        .healthAlert(appContext, rtt)
                                }
                            }
                        } else {
                            highStreakMs = 0
                        }
                    }
                    stableTicks++
                    run {
                        val plan = PerformanceEngine.healthPlan(
                            trafficAdvanced = trafficAdvanced, misses = misses,
                            rttMs = rtt,
                            highPingMs = settings.settings.value.healthPingMs.toLong(),
                            stableTicks = stableTicks,
                            batterySaver = BatteryGuard.active.value,
                        )
                        maxTrafficSkips = plan.maxTrafficSkips
                        nextDelayMs = (interval * 1000L * plan.intervalMultiplier)
                            .toLong().coerceIn(5_000L, 180_000L)
                    }
                    if (ticks % 10 == 0) {
                        val fresh = planBestConnection()
                        updateReadyBackup(
                            fresh.candidates, lastConnectedTargetKey,
                            lastConnectedProfileId,
                        )
                    }
                    // Keep the exit card honest: handshake-via can move the
                    // exit mid-session and the trace tells where we ride now.
                    // v1.1.2 privacy: skipped entirely when the person asked
                    // for no IP lookups - the health logic below still runs.
                    val ipStale = _ip.value == null || _ip.value?.loc.isNullOrBlank()
                    // Battery: a stale/missing exit location used to
                    // refetch on EVERY health tick (a 4 s network call
                    // each interval) until one answered. Retry at most
                    // every 4th tick instead; the regular every-10th
                    // refresh of a known location is unchanged.
                    val staleRetryDue = ipStale &&
                        ticks - lastStaleExitFetchTick >= 4
                    if (settings.settings.value.ipLookup &&
                        (ticks % 10 == 0 || staleRetryDue)
                    ) {
                        if (ipStale) lastStaleExitFetchTick = ticks
                        val info = runCatching { IpInfoFetcher.fetchAny(port, timeoutMs = 4_000) }.getOrNull()
                        if (info != null && info.ip.isNotBlank() && info.loc.isNotBlank()) _ip.value = info
                    }
                } else {
                    // The cheap probe missed - a slower, domain-form proof
                    // decides whether the miss is real before anything is
                    // counted or restarted. Public/free Xray servers are
                    // slow and some exits cannot reach 1.1.1.1:80 at all,
                    // while real browsing through them works; restarting
                    // the core on that evidence alone produced the
                    // "connects, then drops a minute later" loop. The
                    // domain CONNECT resolves at the exit (never local
                    // DNS) and gets a generous window for a slow server.
                    val alive = runCatching {
                        SocksProbe.trafficVerified(port, timeoutMs = 3_000)
                    }.getOrDefault(false)
                    val info = if (alive) {
                        IpInfo(ip = "verified")
                    } else {
                        runCatching { IpInfoFetcher.fetchAny(port, timeoutMs = 4_000) }.getOrNull()
                    }
                    if (info != null && info.ip.isNotBlank()) {
                        misses = 0
                        _tunnelAlive.value = true
                        // Alive by fallback proof, but no latency was
                        // measured this tick: clear the stale number.
                        clearLatency()
                        // v1.1.2 privacy: the probe stays (liveness needs it);
                        // only the display write is gated.
                        if (info.loc.isNotBlank() && settings.settings.value.ipLookup) _ip.value = info
                    } else {
                        misses++
                        stableTicks = 0
                        maxTrafficSkips = 0
                        nextDelayMs = (interval * 500L).coerceAtLeast(5_000L)
                        _tunnelAlive.value = false
                        clearLatency()
                        AetherProcess.append("[-] health check missed ($misses/2): no answer through the tunnel")
                        if (misses >= 2) {
                            // Auto-failover first: a one-tap session
                            // whose tunnel stopped carrying traffic
                            // walks to the next measured candidate
                            // instead of relaunching the black hole.
                            // Only with auto-reconnect on - the same
                            // consent the restart below already needs.
                            val failoverTarget = currentFailoverCandidate()
                                ?.targetKey
                            if (settings.settings.value.autoReconnect &&
                                failoverTarget != null &&
                                handleFailoverFailure(
                                    failoverTarget,
                                    AutoFailoverMachine.FailureKind.HEALTH_LOST,
                                )
                            ) {
                                return@launch
                            }
                            // No chain handled it: the dead target's
                            // memory verdict still demotes it here.
                            // (An exhausted chain already recorded it.)
                            if (failoverTarget == null ||
                                !settings.settings.value.autoReconnect
                            ) {
                                lastConnectedTargetKey?.let { target ->
                                    NetworkRouteMemory.recordFailure(
                                        lastConnectedNetworkHash, target,
                                    )
                                }
                                // One health failure for the tunnel
                                // that stopped carrying traffic; the
                                // failover path records its own, and
                                // the 60 s dedupe absorbs the markError
                                // that may follow below.
                                recordHealthTunnel(
                                    lastConnectedProfileId,
                                    proven = false,
                                )
                            }
                            if (settings.settings.value.autoReconnect && lastLaunchArgs != null) {
                                AetherProcess.append("[-] tunnel stopped carrying traffic; restarting the core")
                                // Engines.stop(), not AetherProcess.stop():
                                // an Xray session's dead core is Xray, and
                                // stopping only aether left it holding the
                                // SOCKS port while the watchdog relaunched
                                // into the same black hole.
                                Engines.stop()
                                _state.value = ConnectionState.CONNECTING
                            } else {
                                // Tear the TUN/service down too: leaving
                                // them up blackholes all device traffic
                                // behind the ERROR banner.
                                val msg = appContext.localized()
                                    .getString(com.aethergui.app.R.string.error_tunnel_dead)
                                disconnect(appContext)
                                markError(msg)
                            }
                            return@launch
                        }
                    }
                }
            }
        }
    }

    fun markError(message: String?) {
        markError(message, null)
    }

    /** v1.0.15: an error plus the one-line "what now" hint under it. */
    fun markError(message: String?, hint: String?) {
        // Auto-failover intercept: while a one-tap attempt is trying,
        // a connect error (service deadline, fatal verdict, gate
        // timeout) is a candidate failure, not the session's end.
        // The next measured candidate launches after its cooldown
        // and this error is suppressed; only an exhausted chain lets
        // the original error surface. DISCONNECTING is excluded so a
        // user disconnect can never be resurrected by a late error.
        if (_state.value == ConnectionState.CONNECTING) {
            val target = currentFailoverCandidate()?.targetKey
            if (target != null &&
                failoverMachine.snapshot().phase ==
                AutoFailoverMachine.Phase.TRYING &&
                handleFailoverFailure(
                    target,
                    AutoFailoverMachine.FailureKind.ATTEMPT_ERROR,
                )
            ) {
                return
            }
        }
        // A terminal error out of CONNECTING is a failed attempt to
        // carry traffic (gate timeout, core verdict): one config-health
        // failure for the active profile. Errors in any other state
        // (no profile, consent, unsupported-before-launch, user
        // disconnect) are not tunnel failures and never count; the
        // failover intercept above already recorded its candidates,
        // and the dedupe absorbs any double report.
        if (_state.value == ConnectionState.CONNECTING) {
            activeProfile()
                ?.takeIf { unsupportedMessage(it) == null }
                ?.let { recordHealthTunnel(it.id, proven = false) }
        }
        _error.value = message
        _errorHint.value = hint
        // Terminal for the session's loops: the watchdog must not keep
        // waking every 2 s behind an error banner nobody can retry from
        // (a fresh connect starts a fresh watchdog in launchCore).
        stopSessionJobs()
        _tunnelAlive.value = false
        if (_state.value != ConnectionState.DISCONNECTING) {
            _state.value = ConnectionState.ERROR
        }
    }

    /**
     * Bookkeeping when a service finished its stop. Runs on the main thread
     * and must be fast: the heavy parts (core kill) live in
     * [afterEngineTeardown]. An earlier ERROR stays visible so the user can
     * read what went wrong; every other state settles to DISCONNECTED.
     */
    fun onServiceStopped(mode: TrafficMode) {
        // Late stop of the PREVIOUS session's service (the other mode)
        // landing after a fast switch/reconnect already claimed a new
        // session: it must not cancel the new watchdog/health monitor,
        // clear the new activeMode or settle the UI to DISCONNECTED
        // under a live core. The owning service's own stop still runs
        // the full bookkeeping below.
        // A failover relaunch is already scheduled behind its
        // cooldown: this teardown is the old candidate leaving, not
        // the session ending. Keep CONNECTING and the episode; the
        // relaunch reconnects through the ordinary service path.
        if (failoverPendingRelaunch && mode == (failoverMode ?: mode)) {
            StatsBridge.tunnelStats = null
            runCatching { stats.stop() }
            AetherProcess.append(
                "[-] service stopped; failover relaunch pending",
            )
            return
        }
        val owner = activeMode
        if (owner != null && owner != mode &&
            (_state.value == ConnectionState.CONNECTING ||
                _state.value == ConnectionState.CONNECTED)
        ) {
            AetherProcess.append(
                "[-] ignoring late $mode service stop; $owner session is live",
            )
            return
        }
        StatsBridge.tunnelStats = null
        runCatching { stats.stop() }
        stopSessionJobs()
        // v1.1.0: the session event closes with the banner's own reason when
        // the stop was a failure, so the health timeline can count drops.
        scope.launch {
            runCatching { HealthLog.onDisconnected(appContext, _error.value) }
        }
        activeMode = null
        _ip.value = null
        _originIp.value = null
        _ipProtected.value = null
        clearLatency()
        _tunnelAlive.value = false
        foreignGuardAttempts = 0
        if (_state.value != ConnectionState.ERROR) {
            _state.value = ConnectionState.DISCONNECTED
        }
    }

    /**
     * The slow tail of a teardown, run after the native engine is freed (or
     * its watchdog fired): kill the core process off-main so its 3s wait can
     * never freeze the UI.
     */
    fun afterEngineTeardown() {
        val generation = sessionGeneration
        scope.launch(Dispatchers.IO) {
            // A fresh connect claimed a new generation while the old
            // engine was being freed: its core is NOT ours to kill.
            // launchCore/Engines.start already stopped the previous
            // engine before spawning, so skipping loses nothing.
            if (!isCurrentGeneration(generation) &&
                (_state.value == ConnectionState.CONNECTING ||
                    _state.value == ConnectionState.CONNECTED)
            ) {
                AetherProcess.append(
                    "[-] skipping stale engine teardown; a new session is live",
                )
                return@launch
            }
            Engines.stop()
        }
    }

    // Watchdog ------------------------------------------------------------------------

    /** Xray relaunches allowed before the watchdog gives up with the last
     *  log line. The instant-exit cap in XrayProcess usually trips first;
     *  this bounds slower flapping (dies at 15-30 s, every time) too. The
     *  aether/MASQUE path keeps its unbounded auto-reconnect as before. */
    private const val MAX_XRAY_RECONNECTS = 5

    private fun startWatchdog() {
        watchdog?.cancel()
        watchdog = scope.launch {
            val s = settings.settings.value
            // True after THIS watchdog relaunched the core (health restart,
            // network switch, process death): nobody else re-checks the
            // CONNECTED gate then - the service loop already finished - so
            // the watchdog owns re-verifying before CONNECTED returns.
            var awaitingGate = false
            // Saw CONNECTED in this watchdog's life: a later CONNECTING with
            // the core running is a mid-session relaunch nobody else gates
            // (the foreign-exit rescan) - but only for aether, whose gate
            // cannot time out; an Xray switch stays owned by its own loop.
            var sawConnected = false
            while (isActive) {
                // Battery: a stable CONNECTED session only needs a slow
                // liveness glance (the health monitor owns traffic proof);
                // CONNECTING / gate-awaiting keeps the tight 2 s cadence
                // so relaunches and gate verdicts stay prompt.
                val stableConnected = _state.value == ConnectionState.CONNECTED &&
                    !awaitingGate && Engines.stable()
                delay(if (stableConnected) 5_000 else 2_000)
                val current = _state.value
                // Terminal states end the watchdog outright instead of
                // polling forever behind a settled UI.
                if (current == ConnectionState.ERROR ||
                    current == ConnectionState.DISCONNECTED
                ) {
                    return@launch
                }
                if (current != ConnectionState.CONNECTING && current != ConnectionState.CONNECTED) continue
                if (current == ConnectionState.CONNECTED) {
                    awaitingGate = false
                    sawConnected = true
                }
                if (sawConnected && current == ConnectionState.CONNECTING &&
                    Engines.active == Engines.Kind.AETHER
                ) {
                    awaitingGate = true
                }
                val running = Engines.running()
                if (!running) {
                    // Instant-exit cap: Xray died immediately several runs
                    // in a row (bad config/fields). Relaunching again only
                    // loops; surface its last log line and tear down.
                    Engines.xrayFatalError()?.let { detail ->
                        // Failover: the instant-exit cap is this
                        // candidate's verdict; walk the chain instead
                        // of ending the session on it.
                        val target = currentFailoverCandidate()?.targetKey
                        if (target != null &&
                            failoverMachine.snapshot().phase ==
                            AutoFailoverMachine.Phase.TRYING &&
                            handleFailoverFailure(
                                target,
                                AutoFailoverMachine.FailureKind.CORE_DIED,
                            )
                        ) {
                            return@launch
                        }
                        failXray(detail)
                        return@launch
                    }
                    // Config-invalid / unsupported: relaunching the
                    // identical config only refuses again. Give up
                    // now with the localized reason, never loop.
                    lastLaunchArgs?.second?.let { profile ->
                        unsupportedMessage(profile)?.let { (message, hint) ->
                            val target =
                                currentFailoverCandidate()?.targetKey
                            if (target != null &&
                                failoverMachine.snapshot().phase ==
                                AutoFailoverMachine.Phase.TRYING &&
                                handleFailoverFailure(
                                    target,
                                    AutoFailoverMachine.FailureKind.UNSUPPORTED,
                                )
                            ) {
                                return@launch
                            }
                            failUnsupported(message, hint)
                            return@launch
                        }
                    }
                    // Failover core-death accounting: one same-target
                    // relaunch for a bare process death, the second
                    // death walks the chain. Without an episode this
                    // is inert and the watchdog behaves as before.
                    var failoverRetrySame = false
                    val tryingTarget = currentFailoverCandidate()?.targetKey
                        ?.takeIf {
                            failoverMachine.snapshot().phase ==
                                AutoFailoverMachine.Phase.TRYING
                        }
                    if (tryingTarget != null) {
                        val decision = synchronized(failoverLock) {
                            failoverMachine.onCoreDeath(tryingTarget, nowMs())
                        }
                        publishFailoverState()
                        when (decision) {
                            is AutoFailoverMachine.Decision.RetrySame ->
                                failoverRetrySame = true
                            is AutoFailoverMachine.Decision.Launch,
                            is AutoFailoverMachine.Decision.GiveUp,
                            -> {
                                if (handleFailoverDecision(
                                        decision,
                                        tryingTarget,
                                        AutoFailoverMachine.FailureKind.CORE_DIED,
                                    )
                                ) {
                                    return@launch
                                }
                                // Exhausted: fall through to the
                                // ordinary terminal error below.
                            }
                            else -> {}
                        }
                    }
                    if ((!s.autoReconnect && !failoverRetrySame) ||
                        lastLaunchArgs == null
                    ) {
                        markError(
                            appContext.localized().getString(com.aethergui.app.R.string.error_generic) +
                                xrayDetailSuffix(),
                        )
                        return@launch
                    }
                    reconnectAttempts++
                    if (Engines.active == Engines.Kind.XRAY &&
                        reconnectAttempts > MAX_XRAY_RECONNECTS
                    ) {
                        failXray(
                            Engines.xrayErrorDetail()
                                ?: "xray died $reconnectAttempts times in a row",
                        )
                        return@launch
                    }
                    // v1.1.7: the exponential ladder is capped by the new
                    // Connection & stability picker ("بیشینه صبر بین تلاش‌های
                    // اتصال دوباره") - read fresh at every relaunch so a
                    // change steers the very next attempt, live run included.
                    val backoff = (1000L shl (reconnectAttempts - 1).coerceAtMost(6))
                        .coerceAtMost(settings.settings.value.reconnectMaxSecs * 1000L)
                    delay(backoff)
                    // An error/disconnect during the backoff must not be
                    // resurrected by a relaunch nobody asked for anymore.
                    val afterBackoff = _state.value
                    if (afterBackoff != ConnectionState.CONNECTING &&
                        afterBackoff != ConnectionState.CONNECTED
                    ) {
                        continue
                    }
                    val (mode, profile) = lastLaunchArgs ?: continue
                    // v1.1.1: guarded - the watchdog loops every 2 s in the app
                    // scope (auto-reconnect on by default); one throw out of
                    // Engines.relaunch (disk full, config write failure) used
                    // to kill the whole process in the background.
                    runCatching {
                        if (Engines.relaunch(appContext, profile)) {
                            _state.value = ConnectionState.CONNECTING
                            awaitingGate = true
                            appendReconnectLog()
                        }
                    }.onFailure {
                        runCatching { CrashGuard.record("watchdog-relaunch", it) }
                    }
                } else {
                    // Give a stable run a clean slate again. For Xray,
                    // stable means traffic-verified and long-lived - alive
                    // alone used to reset the counter every tick, so an
                    // instant-exit loop never accumulated attempts.
                    if (reconnectAttempts > 0 && Engines.stable()) reconnectAttempts = 0
                    if (awaitingGate && current == ConnectionState.CONNECTING) {
                        val port = settings.settings.value.socksPort
                        // Blocking probe (Xray traffic verification can take
                        // seconds against a dead server): keep it off the
                        // app scope's dispatcher.
                        val gate = withContext(Dispatchers.IO) { Engines.connectedGate(port) }
                        if (_state.value == ConnectionState.CONNECTING) {
                            when (gate) {
                                Engines.Gate.READY -> {
                                    awaitingGate = false
                                    markConnected(port)
                                }
                                Engines.Gate.TIMED_OUT -> {
                                    AetherProcess.append(
                                        "[-] xray traffic verification timed out after " +
                                            "relaunch; the outbound never dialed through",
                                    )
                                    val target =
                                        currentFailoverCandidate()?.targetKey
                                    if (target != null &&
                                        failoverMachine.snapshot().phase ==
                                        AutoFailoverMachine.Phase.TRYING &&
                                        handleFailoverFailure(
                                            target,
                                            AutoFailoverMachine.FailureKind
                                                .TRAFFIC_TIMEOUT,
                                        )
                                    ) {
                                        return@launch
                                    }
                                    failXray(
                                        Engines.xrayErrorDetail()
                                            ?: appContext.localized().getString(
                                                com.aethergui.app.R.string.error_connect_timeout,
                                            ),
                                    )
                                    return@launch
                                }
                                Engines.Gate.WAITING -> {}
                            }
                        }
                    }
                }
            }
        }
    }

    /** Generic banner + Xray's own last log line: the line is what tells
     *  the user WHICH server field is wrong, so it rides along verbatim. */
    private fun xrayErrorMessage(detail: String): String =
        appContext.localized().getString(com.aethergui.app.R.string.error_generic) + "\n" + detail

    /** "\n<last xray log line>" when Xray said anything, else empty. */
    private fun xrayDetailSuffix(): String =
        Engines.xrayErrorDetail()?.let { "\n$it" } ?: ""

    /**
     * Xray gave up (instant-exit cap or restart cap): surface the last log
     * line, stop both engines and tear the services down so no TUN keeps
     * routing into a dead core. The ERROR state survives onServiceStopped.
     */
    private fun failXray(detail: String) {
        AetherProcess.append("[-] xray kept dying; giving up instead of restart-looping: $detail")
        markError(xrayErrorMessage(detail))
        Engines.stop()
        stopServiceSafe(appContext, AetherVpnService::class.java, AetherVpnService.ACTION_STOP)
        stopServiceSafe(appContext, AetherSocksService::class.java, AetherSocksService.ACTION_STOP)
    }

    /** Unsupported plaintext config reached the watchdog: same
     *  teardown as [failXray], with the localized reason as-is. */
    private fun failUnsupported(message: String, hint: String) {
        AetherProcess.append("[-] unsupported config; giving up instead of restart-looping")
        markError(message, hint)
        Engines.stop()
        stopServiceSafe(appContext, AetherVpnService::class.java, AetherVpnService.ACTION_STOP)
        stopServiceSafe(appContext, AetherSocksService::class.java, AetherSocksService.ACTION_STOP)
    }

    private fun appendReconnectLog() {
        // The log buffer lives in AetherProcess; a marker helps the user see
        // retries. v1.0.19: this used to call clearLog(), so every reconnect
        // WIPED the whole core history right when a person would want to read
        // it - the marker the comment promised is what actually happens now.
        AetherProcess.append("[-] watchdog: relaunching the core (reconnect)")
    }

    // Network switch recovery (AetherST's NetworkCallback pattern) ---------

    /**
     * The core often survives a wifi <-> cellular switch as a process while
     * its tunnel is dead: the watchdog only restarts dead PROCESSES, so the
     * app used to sit "Connected" on a black hole until the user noticed.
     *
     * On every network that gains INTERNET capability, when we are currently
     * CONNECTED, push one real trace request through the tunnel; only when it
     * fails is the core killed and the existing watchdog asked to relaunch it
     * (auto-reconnect off = honest ERROR instead). Debounced so a flapping
     * radio can never restart-loop the core.
     */
    private fun installNetworkMonitor() {
        if (netMonitorInstalled) return
        netMonitorInstalled = true
        runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    runCatching { maybeRecoverAfterNetworkSwitch() }
                }
            })
        }
    }

    private fun maybeRecoverAfterNetworkSwitch() {
        val now = SystemClock.elapsedRealtime()
        // Flapping radios (metro wifi, elevator cellular) must not thrash
        // the core: at most one recovery attempt per 15 s.
        if (now - lastNetRestart.get() < 15_000L) return
        lastNetRestart.set(now)
        scope.launch(Dispatchers.IO) {
            // Settle: the system needs a moment to validate the new network.
            delay(2_500)
            if (_state.value != ConnectionState.CONNECTED) return@launch
            if (!Engines.running()) return@launch // watchdog already owns it
            val port = settings.settings.value.socksPort
            val alive = runCatching { IpInfoFetcher.fetchAny(port, timeoutMs = 5_000) }.getOrNull()
            if (alive != null && alive.ip.isNotBlank()) {
                // The tunnel carried traffic on the NEW network too:
                // that is a per-network proof for this network.
                activeProfile()?.let { noteTrafficProven(it) }
                return@launch
            }
            // Failover episode on a dead tunnel after a network
            // switch: the old chain's evidence belongs to the old
            // network. Invalidate it and replan against the new
            // network's remembered best; no measured candidate there
            // falls through to the ordinary same-core restart.
            if (settings.settings.value.autoReconnect && failoverActive()) {
                synchronized(failoverLock) {
                    failoverMachine.networkChanged()
                    failoverChain = emptyMap()
                    failoverPendingRelaunch = false
                }
                failoverJob?.cancel()
                failoverDeadlineJob?.cancel()
                publishFailoverState()
                AetherProcess.append(
                    "[-] network changed; replanning best connection " +
                        "for the new network",
                )
                val outcome = withContext(Dispatchers.Main) {
                    connectBest(appContext, forceRestart = true)
                }
                if (outcome is OneTapOutcome.Started) return@launch
            }
            if (!settings.settings.value.autoReconnect || lastLaunchArgs == null) {
                markError(appContext.localized().getString(com.aethergui.app.R.string.error_network_switch))
                return@launch
            }
            AetherProcess.append("[-] network changed and the tunnel stopped answering; restarting the core")
            Engines.stop()
            _state.value = ConnectionState.CONNECTING
            // The watchdog sees isRunning == false and relaunches with backoff.
        }
    }
}
