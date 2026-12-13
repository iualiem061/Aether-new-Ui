package com.aethergui.app.core

import android.content.Context
import android.content.Intent
import android.net.VpnService
import androidx.core.content.ContextCompat
import com.aethergui.app.service.AetherSocksService
import com.aethergui.app.service.AetherVpnService
import com.aethergui.app.service.FloatingStatsService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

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

    private val _error = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _error.asStateFlow()

    @Volatile
    var activeMode: TrafficMode? = null
        private set

    private var watchdog: Job? = null
    private var reconnectAttempts = 0
    private var lastLaunchArgs: Pair<TrafficMode, Profile>? = null

    fun init(context: Context, applicationScope: CoroutineScope) {
        if (this::appContext.isInitialized) return
        appContext = context.applicationContext
        scope = applicationScope
        settings = SettingsStore(appContext)
        profiles = ProfileStore(appContext)
        stats = StatsCollector(appContext)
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
     * call again once [vpnPrepared] turns true.
     */
    fun connect(context: Context, mode: TrafficMode? = null): Boolean {
        val profile = activeProfile()
            ?: profiles.profiles.value.firstOrNull()
            ?: profiles.add(Profile(id = "default", name = "MASQUE"))
        val effectiveMode = mode ?: settings.settings.value.defaultMode
        _error.value = null
        setActiveProfile(profile.id)
        return when (effectiveMode) {
            TrafficMode.VPN -> {
                val intent = Intent(context, AetherVpnService::class.java)
                    .setAction(AetherVpnService.ACTION_CONNECT)
                ContextCompat.startForegroundService(context, intent)
                _state.value = ConnectionState.CONNECTING
                true
            }
            TrafficMode.SOCKS -> {
                val intent = Intent(context, AetherSocksService::class.java)
                    .setAction(AetherSocksService.ACTION_CONNECT)
                ContextCompat.startForegroundService(context, intent)
                _state.value = ConnectionState.CONNECTING
                true
            }
        }
    }

    fun disconnect(context: Context) {
        _state.value = ConnectionState.DISCONNECTING
        watchdog?.cancel()
        stopServiceSafe(context, AetherVpnService::class.java, AetherVpnService.ACTION_STOP)
        stopServiceSafe(context, AetherSocksService::class.java, AetherSocksService.ACTION_STOP)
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
        ConnectionState.CONNECTED, ConnectionState.CONNECTING -> disconnect(context)
        else -> connect(context)
    }

    // Called by services --------------------------------------------------------------

    /** Starts the core for the active profile. Returns false when spawn fails. */
    fun launchCore(context: Context, mode: TrafficMode): Boolean {
        val profile = activeProfile() ?: return false
        val s = settings.settings.value
        val args = AetherArgs.build(profile, s, context.filesDir)
        lastLaunchArgs = mode to profile
        val started = AetherProcess.start(context, args)
        if (!started) {
            _error.value = appContext.getString(com.aethergui.app.R.string.error_process_start)
            _state.value = ConnectionState.ERROR
            return false
        }
        activeMode = mode
        _state.value = ConnectionState.CONNECTING
        reconnectAttempts = 0
        if (s.floatingStats) FloatingStatsService.start(appContext)
        startWatchdog()
        return true
    }

    /** The tunnel (or the plain listener) started serving traffic. */
    fun markConnected(port: Int) {
        if (_state.value == ConnectionState.CONNECTED) return
        _state.value = ConnectionState.CONNECTED
        val mode = activeMode ?: settings.settings.value.defaultMode
        stats.start(scope, vpnActive = mode == TrafficMode.VPN, statsPort = port)
        scope.launch {
            delay(1200)
            _ip.value = IpInfoFetcher.fetchWithRetry(appContext, port) ?: IpInfo()
        }
    }

    fun markError(message: String?) {
        _error.value = message
        if (_state.value != ConnectionState.DISCONNECTING) {
            _state.value = ConnectionState.ERROR
        }
    }

    /** Full teardown performed by a service when it is destroyed or told to stop. */
    fun onServiceStopped(mode: TrafficMode, intent: Intent) {
        val stopping = intent.action?.endsWith("STOP") == true
        // 1. Stop the stats sampler BEFORE anything native goes away: the
        //    one-second poller used to call TProxyGetStats() while
        //    TProxyStopService() was tearing the tunnel engine down, and that
        //    native race killed the whole app exactly on disconnect.
        stats.stop()
        StatsBridge.tunnelStats = null
        // 2. Only then stop the core and the rest of the bookkeeping.
        AetherProcess.stop()
        watchdog?.cancel()
        activeMode = null
        _ip.value = null
        if (stopping && _state.value != ConnectionState.ERROR) {
            _state.value = ConnectionState.DISCONNECTED
        } else if (!stopping && _state.value == ConnectionState.CONNECTING) {
            // The service died under us; the watchdog of a restarted service will retry.
            _state.value = ConnectionState.ERROR
        }
        if (settings.settings.value.floatingStats) FloatingStatsService.stop(appContext)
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
                    if (AetherProcess.start(appContext, args)) {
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
        // The log buffer lives in AetherProcess; a marker helps the user see retries.
        AetherProcess.clearLog()
    }
}
