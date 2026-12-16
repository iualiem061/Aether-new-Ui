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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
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

    private lateinit var scope: CoroutineScope
    private lateinit var appContext: Context

    private val _state = MutableStateFlow(ConnectionState.DISCONNECTED)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _ip = MutableStateFlow<IpInfo?>(null)
    val ipInfo: StateFlow<IpInfo?> = _ip.asStateFlow()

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

    private var watchdog: Job? = null
    private var healthJob: Job? = null
    private var reconnectAttempts = 0
    private var lastLaunchArgs: Pair<TrafficMode, Profile>? = null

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
        installNetworkMonitor()
    }

    fun activeProfile(): Profile? =
        profiles.byId(settings.settings.value.activeProfileId)

    fun setActiveProfile(id: String?) {
        settings.setActiveProfile(id)
    }

    /** True when VpnService consent has already been granted. */
    fun vpnPrepared(context: Context): Boolean = VpnService.prepare(context) == null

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
            val profile = activeProfile()
                ?: profiles.profiles.value.firstOrNull()
                ?: profiles.add(Profile(id = "default", name = "MASQUE"))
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
                        appContext.getString(com.aethergui.app.R.string.error_exit_unsupported),
                        appContext.getString(hintRes),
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
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (t: Throwable) {
                context.startService(intent)
            }
            _state.value = ConnectionState.CONNECTING
            true
        }.getOrDefault(false)
    }

    fun disconnect(context: Context) {
        _state.value = ConnectionState.DISCONNECTING
        watchdog?.cancel()
        stopServiceSafe(context, AetherVpnService::class.java, AetherVpnService.ACTION_STOP)
        stopServiceSafe(context, AetherSocksService::class.java, AetherSocksService.ACTION_STOP)
        // Belt-and-braces: if a service never reports back (process death on a
        // vendor ROM, a wedged native stop), settle the UI instead of spinning
        // in "Disconnecting" forever. Traffic is already cut by then because
        // the services close their interface the moment they receive the stop.
        scope.launch(Dispatchers.IO) {
            delay(6_000)
            if (_state.value == ConnectionState.DISCONNECTING) {
                // Escalate: kill the core, then try to rip the services down
                // too - a stop intent that never got delivered would otherwise
                // leave a live VPN interface routing into a dead tunnel.
                AetherProcess.stop()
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

    // Called by services --------------------------------------------------------------

    /** Starts the core for the active profile. Returns false when spawn fails.
     *  [override] relaunches with a modified profile (the H2 fallback) without
     *  touching the stored one; the watchdog then keeps retrying that variant. */
    fun launchCore(context: Context, mode: TrafficMode, override: Profile? = null): Boolean = runCatching {
        val profile = override ?: activeProfile() ?: return false
        val s = settings.settings.value
        // Pre-flight, PattNG's checkSessionPorts + reapStale: a port held by
        // an ORPHANED core was just cleared by the reaper. A still-live holder
        // is usually OUR previous core winding down from a just-finished
        // disconnect (its kill is async and takes up to ~3s), so busy is a
        // logged hint, not a verdict: the core dies on bind, the watchdog
        // relaunches it with backoff until the port frees, and the user never
        // sees a false error from a fast off-then-on tap.
        AetherProcess.reapStale(context)
        if (!AetherProcess.portFree(s.socksPort)) {
            AetherProcess.append("[-] SOCKS port ${s.socksPort} busy; previous core may still be closing")
        }
        val args = AetherArgs.build(profile, s, context.filesDir)
        lastLaunchArgs = mode to profile
        val started = AetherProcess.start(context, args, AetherArgs.envFor(s))
        if (!started) {
            _error.value = appContext.getString(com.aethergui.app.R.string.error_process_start)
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
        val mode = activeMode ?: settings.settings.value.defaultMode
        stats.start(scope, vpnActive = mode == TrafficMode.VPN, statsPort = port)
        startHealthMonitor(port)
        scope.launch {
            delay(1200)
            val tunneled = IpInfoFetcher.fetchWithRetry(appContext, port)
            _ip.value = tunneled ?: IpInfo()
            // The leak badge only means something in VPN mode: with plain
            // SOCKS the device traffic is not tunneled at all, and showing
            // "protected" there would be wrong.
            if (mode != TrafficMode.VPN) {
                _ipProtected.value = null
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
                if (wantForeign && tunneled.loc == "IR" && foreignGuardAttempts < 2) {
                    foreignGuardAttempts++
                    AetherProcess.append(
                        "[-] exit landed in IR; Cloudflare anchors a WARP egress to the client's " +
                            "own country, so plain WARP never reads foreign here. " +
                            "Rescanning for a foreign gateway (try $foreignGuardAttempts/2)",
                    )
                    _ip.value = null
                    _ipProtected.value = null
                    _state.value = ConnectionState.CONNECTING
                    val relaunch = lastLaunchArgs
                    scope.launch(Dispatchers.IO) {
                        AetherProcess.stop()
                        val relaunchArgs = relaunch ?: return@launch
                        AetherArgs.clearLastConn(appContext.filesDir, relaunchArgs.second.id)
                        val args = AetherArgs.build(relaunchArgs.second, settings.settings.value, appContext.filesDir)
                        if (AetherProcess.start(appContext, args, AetherArgs.envFor(settings.settings.value))) {
                            ConnectionManager.appendReconnectLog()
                        }
                    }
                    return@launch
                }
                if (wantForeign && tunneled.loc == "IR") {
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
                _ipProtected.value = when {
                    direct == null || direct.ip.isBlank() -> null
                    else -> tunneled.ip != direct.ip
                }
            } else {
                _ipProtected.value = null
            }
        }
    }

    // Live health monitor (v1.0.11) ------------------------------------------

    /**
     * "Connected" now means the tunnel answered a REAL request recently:
     * every [Settings.healthCheckSecs] a Cloudflare trace is pushed through
     * the SOCKS port and its round trip becomes the latency readout on the
     * home screen. Two misses in a row mean the tunnel died while the process
     * lived (the black-hole case): the core is restarted through the
     * watchdog when auto-reconnect is on, or the failure is surfaced when not.
     */
    private fun startHealthMonitor(port: Int) {
        healthJob?.cancel()
        _latency.value = null
        val interval = settings.settings.value.healthCheckSecs
        if (interval <= 0) return
        healthJob = scope.launch(Dispatchers.IO) {
            var misses = 0
            while (isActive && _state.value == ConnectionState.CONNECTED) {
                delay(interval * 1000L)
                if (_state.value != ConnectionState.CONNECTED) break
                val t0 = SystemClock.elapsedRealtime()
                val info = runCatching { IpInfoFetcher.fetchAny(port, timeoutMs = 8_000) }.getOrNull()
                if (info != null && info.ip.isNotBlank()) {
                    misses = 0
                    _tunnelAlive.value = true
                    _latency.value = SystemClock.elapsedRealtime() - t0
                    // Keep the exit card honest: handshake-via can move the
                    // exit mid-session and the trace tells where we ride now.
                    if (info.loc.isNotBlank()) _ip.value = info
                } else {
                    misses++
                    _tunnelAlive.value = false
                    AetherProcess.append("[-] health check missed ($misses/2): no answer through the tunnel")
                    if (misses >= 2) {
                        if (settings.settings.value.autoReconnect && lastLaunchArgs != null) {
                            AetherProcess.append("[-] tunnel stopped carrying traffic; restarting the core")
                            AetherProcess.stop()
                            _state.value = ConnectionState.CONNECTING
                        } else {
                            markError(appContext.getString(com.aethergui.app.R.string.error_tunnel_dead))
                        }
                        return@launch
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
        healthJob?.cancel()
        healthJob = null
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
        StatsBridge.tunnelStats = null
        runCatching { stats.stop() }
        watchdog?.cancel()
        healthJob?.cancel()
        healthJob = null
        activeMode = null
        _ip.value = null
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
        scope.launch(Dispatchers.IO) {
            AetherProcess.stop()
        }
    }

    // Watchdog ------------------------------------------------------------------------

    private fun startWatchdog() {
        watchdog?.cancel()
        watchdog = scope.launch {
            val s = settings.settings.value
            while (isActive) {
                delay(2000)
                val current = _state.value
                if (current != ConnectionState.CONNECTING && current != ConnectionState.CONNECTED) continue
                val running = AetherProcess.isRunning
                if (!running) {
                    if (!s.autoReconnect || lastLaunchArgs == null) {
                        markError(appContext.getString(com.aethergui.app.R.string.error_generic))
                        return@launch
                    }
                    reconnectAttempts++
                    val backoff = (1000L shl (reconnectAttempts - 1).coerceAtMost(6)).coerceAtMost(60_000L)
                    delay(backoff)
                    val (mode, profile) = lastLaunchArgs ?: continue
                    val args = AetherArgs.build(profile, settings.settings.value, appContext.filesDir)
                    if (AetherProcess.start(appContext, args, AetherArgs.envFor(settings.settings.value))) {
                        _state.value = ConnectionState.CONNECTING
                        appendReconnectLog()
                    }
                } else if (reconnectAttempts > 0) {
                    // Give a stable run a clean slate again.
                    if (AetherProcess.phase.value == CorePhase.READY) reconnectAttempts = 0
                }
            }
        }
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
            if (!AetherProcess.isRunning) return@launch // watchdog already owns it
            val port = settings.settings.value.socksPort
            val alive = runCatching { IpInfoFetcher.fetchAny(port, timeoutMs = 5_000) }.getOrNull()
            if (alive != null && alive.ip.isNotBlank()) return@launch
            if (!settings.settings.value.autoReconnect || lastLaunchArgs == null) {
                markError(appContext.getString(com.aethergui.app.R.string.error_network_switch))
                return@launch
            }
            AetherProcess.append("[-] network changed and the tunnel stopped answering; restarting the core")
            AetherProcess.stop()
            _state.value = ConnectionState.CONNECTING
            // The watchdog sees isRunning == false and relaunches with backoff.
        }
    }
}
