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

    /** Round-trip of the last real request pushed through the tunnel, ms.
     * Measured by the health monitor while CONNECTED; null = not measured. */
    private val _latency = MutableStateFlow<Long?>(null)
    val latencyMs: StateFlow<Long?> = _latency.asStateFlow()

    /** True while the health monitor has seen the tunnel answer recently. */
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

    /** Central teardown of the session's background jobs. Every exit path
     *  (disconnect, error, service stop) goes through here so no watchdog
     *  or health loop can outlive its session and wake the radio. */
    private fun stopSessionJobs() {
        watchdog?.cancel()
        watchdog = null
        healthJob?.cancel()
        healthJob = null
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
            _latency.value = null
            _state.value = ConnectionState.CONNECTING
            lastLaunchArgs = mode to profile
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
     * v1.0.22, the "fix the ping display" pass: the latency readout is a true
     * tunnel round trip - one SOCKS5 CONNECT to 1.1.1.1:80 through the local
     * listener ([SocksProbe.connectRttMs]) - no DNS, no TLS, no HTTP body,
     * the number every client calls a TCP ping. The old readout timed the
     * full Cloudflare trace (DNS+TCP+TLS+HTTP) and read 1-4 seconds.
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
    private fun startHealthMonitor(port: Int) {
        healthJob?.cancel()
        _latency.value = null
        val interval = settings.settings.value.healthCheckSecs
        if (interval <= 0) return
        healthJob = scope.launch(Dispatchers.IO) {
            var misses = 0
            var ticks = 0
            var highStreakMs = 0L
            var lastQualityAlertAt = 0L
            var lastSessionBytes = -1L
            var skippedProbes = 0
            while (isActive && _state.value == ConnectionState.CONNECTED) {
                delay(interval * 1000L)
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
                if (trafficAdvanced && misses == 0 && skippedProbes < 2) {
                    skippedProbes++
                    _tunnelAlive.value = true
                    continue
                }
                skippedProbes = 0
                // Real-bytes proof every tick: a bare CONNECT is answered
                // instantly by no-handshake outbounds (Shadowsocks) even
                // when the server is dead, so it can never detect the
                // black hole it exists to catch.
                val rtt = runCatching {
                    SocksProbe.trafficVerifiedMs(port, timeoutMs = 6_000)
                }.getOrNull()
                if (rtt != null) {
                    misses = 0
                    _tunnelAlive.value = true
                    _latency.value = rtt
                    // v1.0.21: every real measurement lands in the ring
                    // buffer the Details sheet draws.
                    com.aethergui.app.core.LatencyHistory.record(rtt)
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
                    // Keep the exit card honest: handshake-via can move the
                    // exit mid-session and the trace tells where we ride now.
                    // v1.1.2 privacy: skipped entirely when the person asked
                    // for no IP lookups - the health logic below still runs.
                    val ipStale = _ip.value == null || _ip.value?.loc.isNullOrBlank()
                    if (settings.settings.value.ipLookup && (ticks % 10 == 0 || ipStale)) {
                        val info = runCatching { IpInfoFetcher.fetchAny(port, timeoutMs = 8_000) }.getOrNull()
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
                        SocksProbe.trafficVerified(port, timeoutMs = 6_000)
                    }.getOrDefault(false)
                    val info = if (alive) {
                        IpInfo(ip = "verified")
                    } else {
                        runCatching { IpInfoFetcher.fetchAny(port, timeoutMs = 8_000) }.getOrNull()
                    }
                    if (info != null && info.ip.isNotBlank()) {
                        misses = 0
                        _tunnelAlive.value = true
                        // v1.1.2 privacy: the probe stays (liveness needs it);
                        // only the display write is gated.
                        if (info.loc.isNotBlank() && settings.settings.value.ipLookup) _ip.value = info
                    } else {
                        misses++
                        _tunnelAlive.value = false
                        AetherProcess.append("[-] health check missed ($misses/2): no answer through the tunnel")
                        if (misses >= 2) {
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
        _latency.value = null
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
                        failXray(detail)
                        return@launch
                    }
                    // Config-invalid / unsupported: relaunching the
                    // identical config only refuses again. Give up
                    // now with the localized reason, never loop.
                    lastLaunchArgs?.second?.let { profile ->
                        unsupportedMessage(profile)?.let { (message, hint) ->
                            failUnsupported(message, hint)
                            return@launch
                        }
                    }
                    if (!s.autoReconnect || lastLaunchArgs == null) {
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
            if (alive != null && alive.ip.isNotBlank()) return@launch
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
