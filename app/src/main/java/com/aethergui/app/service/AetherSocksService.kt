package com.aethergui.app.service

import com.aethergui.app.core.localized

import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.aethergui.app.R
import com.aethergui.app.core.AetherProcess
import com.aethergui.app.core.AutoTuning
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.Engines
import com.aethergui.app.core.Method
import com.aethergui.app.core.masqueCarrier
import com.aethergui.app.core.LinkMonitor
import com.aethergui.app.core.TrafficMode
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Plain SOCKS5 mode: runs the core as a foreground service without a VPN
 * interface. With "serve on network" enabled the listener binds 0.0.0.0 so
 * hotspot clients can reach it (phone-to-phone sharing).
 */
class AetherSocksService : LifecycleService() {

    @Volatile private var started = false
    @Volatile private var stopping = false
    // v1.1.1: the scope carries its own CoroutineExceptionHandler - a throw in
    // any background loop is recorded in files/crash and the session keeps
    // running instead of the default-handler exitProcess(2) that produced the
    // "keeps stopping" dialog on the launcher with the app closed.
    private val serviceScope = kotlinx.coroutines.CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, throwable ->
            runCatching { com.aethergui.app.core.CrashGuard.record("socks-service", throwable) }
        },
    )
    private var liveNotifJob: kotlinx.coroutines.Job? = null

    /** The ready-wait loop of the current start. Cancelled on stop and
     *  before a new start: this service instance is reused across a fast
     *  disconnect->connect, and the previous session's loop (its
     *  stopping/started flags reset by the new start) otherwise kept
     *  watching - and could markError/stopEverything under the fresh
     *  SOCKS session. */
    private var readyJob: kotlinx.coroutines.Job? = null

    // v1.1.0: the settings watcher - the moment the "speed display" switch
    // flips in Settings, the shade republishes instantly instead of waiting
    // for the next tick of the live loop.
    private var settingsWatchJob: kotlinx.coroutines.Job? = null

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> {
                // The stop intent arrives via startForegroundService(), so the
                // service must call startForeground() once on this start before
                // stopping, or the system kills the app five seconds later.
                // v1.1.1: startForegroundCompat can no longer throw - the old
                // silent swallow left the FGS contract unfulfilled and the
                // system still posted RemoteServiceException five seconds later.
                startForegroundCompat()
                stopEverything()
                return START_NOT_STICKY
            }
            ACTION_CONNECT, null -> {
                // v1.1.1: the same runCatching guard as the VPN twin - a throw
                // out of onStartCommand is an instant process death on any ROM.
                if (!started) {
                    runCatching { startProxy() }.getOrElse { t ->
                        runCatching {
                            ConnectionManager.markError(t.message ?: t.javaClass.simpleName)
                        }
                        stopEverything()
                    }
                }
                return START_STICKY
            }
        }
        return START_STICKY
    }

    private fun startProxy() {
        started = true
        stopping = false
        val profile = ConnectionManager.activeProfile()
        if (profile == null) {
            ConnectionManager.markError(localized().getString(R.string.error_no_profile))
            stopEverything()
            return
        }
        startForegroundCompat()
        // v1.0.16: the plain-SOCKS shade carries the same live line as the VPN
        // one - the core's phase while warming up, then ping/down/up/exit.
        // In v1.0.15 this mode never showed a single number.
        startLiveNotification()

        val settings = ConnectionManager.settings.settings.value
        // SOCKS mode gets the same measured directional plan as VPN
        // (RAM/link/RTT/peaks), published before the core renders its
        // buffers; cleared on stop so no stale plan leaks across modes.
        val plan = AutoTuning.plan(
            settingsMtu = settings.tunMtu,
            mtuExplicit = settings.tunMtuExplicit,
            evidence = TuningEvidence.gather(this),
            bufferPreset = settings.tcpBufferPreset,
        )
        AutoTuning.publishPlan(plan)
        AetherProcess.append(
            "[+] auto-tuning: rx=${plan.rxBufferBytes / 1024}KB tx=${plan.txBufferBytes / 1024}KB shared=${plan.hevTcpBufferBytes / 1024}KB (${plan.reason})",
        )
        val socksPort = settings.socksPort
        if (!ConnectionManager.launchCore(this, TrafficMode.SOCKS)) {
            stopEverything()
            return
        }
        readyJob?.cancel()
        val generation = ConnectionManager.sessionGeneration
        readyJob = lifecycleScope.launch(Dispatchers.IO) {
            val deadline = System.currentTimeMillis() + 300_000L
            var deadMillis = 0L
            while (isActive && System.currentTimeMillis() < deadline) {
                if (!ConnectionManager.isCurrentGeneration(generation)) return@launch
                // Same honest retry as the VPN path: a UDP-blocked line kills
                // every HTTP/3 candidate, so fall back to the TCP transport
                // once before surfacing the core's reason.
                when (Engines.fatal()) {
                    AetherProcess.CoreFatal.PSIPHON -> {
                        ConnectionManager.markError(localized().getString(R.string.error_psiphon))
                        stopEverything()
                        return@launch
                    }
                    AetherProcess.CoreFatal.EXIT_POLICY -> {
                        // v1.0.18: the exit policy cannot be satisfied on this
                        // line. Stop instead of looping and say what this
                        // method can actually reach.
                        val hintRes =
                            if (ConnectionManager.activeProfile()?.method == com.aethergui.app.core.Method.GOOL) {
                                R.string.hint_exit_policy_gool
                            } else {
                                R.string.hint_exit_policy_masque
                            }
                        ConnectionManager.markError(
                            localized().getString(R.string.error_exit_policy),
                            getString(hintRes),
                        )
                        stopEverything()
                        return@launch
                    }
                    AetherProcess.CoreFatal.STARTUP_TIMEOUT,
                    AetherProcess.CoreFatal.NO_GATEWAY -> {
                        val current = ConnectionManager.activeProfile()
                        if (ConnectionManager.tryPeerFallback(this@AetherSocksService, TrafficMode.SOCKS)) {
                            // Relaunched with the automatic scan; fatal resets
                            // on start() and the loop keeps watching.
                        } else if (!AetherProcess.h2FallbackTried &&
                            ConnectionManager.settings.settings.value.autoH2Fallback &&
                            current != null && current.method.masqueCarrier && !current.h2
                        ) {
                            AetherProcess.h2FallbackTried = true
                            AetherProcess.append(
                                "[-] no HTTP/3 gateway on this line; retrying with HTTP/2 (TCP)"
                            )
                            if (!ConnectionManager.launchCore(
                                    this@AetherSocksService,
                                    TrafficMode.SOCKS,
                                    current.copy(
                                        h2 = true,
                                        // v1.0.18: never re-pin an endpoint that
                                        // already failed its peer-fallback round.
                                        peer = if (AetherProcess.peerFallbackTried) "" else current.peer,
                                    ),
                                )
                            ) {
                                ConnectionManager.markError(localized().getString(R.string.error_no_gateway))
                                stopEverything()
                                return@launch
                            }
                        } else {
                            val msgRes = if (AetherProcess.fatal.value == AetherProcess.CoreFatal.STARTUP_TIMEOUT) {
                                R.string.error_startup_timeout
                            } else {
                                R.string.error_no_gateway
                            }
                            ConnectionManager.markError(getString(msgRes))
                            stopEverything()
                            return@launch
                        }
                    }
                    AetherProcess.CoreFatal.NONE -> {}
                }
                if (ConnectionManager.state.value == com.aethergui.app.core.ConnectionState.ERROR) {
                    stopEverything()
                    return@launch
                }
                // Xray instant-exit cap: surface its last log line now
                // instead of watching the watchdog restart-loop it.
                Engines.xrayFatalError()?.let { detail ->
                    ConnectionManager.markError(localized().getString(R.string.error_generic) + "\n" + detail)
                    stopEverything()
                    return@launch
                }
                if (!Engines.running()) {
                    // v1.0.18: a pinned endpoint that keeps killing the core
                    // gets one automatic scan retry, then the honest error at
                    // the deadline (the VPN path shows it at 45 s).
                    deadMillis += 2000
                    if (deadMillis > 45_000L &&
                        ConnectionManager.tryPeerFallback(this@AetherSocksService, TrafficMode.SOCKS)
                    ) {
                        deadMillis = 0L
                    }
                    delay(2000)
                    continue
                } else {
                    deadMillis = 0
                }
                // The CONNECTED gate: MASQUE greeting+READY unchanged;
                // Xray only once real traffic crossed its outbound, with
                // a bounded verification window before an honest timeout.
                val gate = Engines.connectedGate(socksPort)
                // The traffic probe can block for seconds; a disconnect
                // inside it must not be resurrected as CONNECTED.
                if (stopping || !started) return@launch
                when (gate) {
                    Engines.Gate.READY -> {
                        ConnectionManager.markConnected(socksPort)
                        updateNotification(NotificationHelper.STATE_CONNECTED)
                        break
                    }
                    Engines.Gate.TIMED_OUT -> {
                        AetherProcess.append(
                            "[-] xray traffic verification timed out; " +
                                "the outbound never dialed through",
                        )
                        val offline = !LinkMonitor.isOnline(this@AetherSocksService)
                        val hintRes = if (offline) R.string.hint_no_internet else R.string.hint_slow_line
                        ConnectionManager.markError(
                            localized().getString(R.string.error_connect_timeout) +
                                (Engines.xrayErrorDetail()?.let { "\n$it" } ?: ""),
                            getString(hintRes),
                        )
                        stopEverything()
                        return@launch
                    }
                    Engines.Gate.WAITING -> {}
                }
                delay(250)
            }
            // Deadline hit without a serving listener: surface it instead
            // of leaving the UI spinning in "Connecting" forever with the
            // foreground service still up (the VPN twin always did this;
            // this loop used to just fall off the end silently).
            if (isActive && !stopping && started &&
                ConnectionManager.state.value !=
                com.aethergui.app.core.ConnectionState.CONNECTED
            ) {
                if (ConnectionManager.state.value !=
                    com.aethergui.app.core.ConnectionState.ERROR
                ) {
                    val offline = !LinkMonitor.isOnline(this@AetherSocksService)
                    val hintRes = if (offline) R.string.hint_no_internet else R.string.hint_slow_line
                    ConnectionManager.markError(
                        localized().getString(R.string.error_connect_timeout) +
                            (Engines.xrayErrorDetail()?.let { "\n$it" } ?: ""),
                        getString(hintRes),
                    )
                }
                stopEverything()
            }
        }
    }

    private fun updateNotification(state: Int) {
        // v1.1.1: NotificationHelper.build sits INSIDE the guard now - this
        // runs every 1-3 s for the whole session; one OEM-side build failure
        // used to escape into the scope and kill the process.
        runCatching {
            val notification = NotificationHelper.buildIfChanged(this, state, AetherSocksService::class.java)
                ?: return@runCatching
            val nm = getSystemService(android.app.NotificationManager::class.java)
            nm?.notify(NotificationHelper.NOTIF_ID, notification)
        }.onFailure {
            runCatching { com.aethergui.app.core.CrashGuard.record("socks-notif", it) }
        }
    }

    /**
     * v1.0.16: the shared live ticker - phase text while the core warms up,
     * the stats line once the listener answers. Stops with the service.
     */
    private fun startLiveNotification() {
        liveNotifJob?.cancel()
        liveNotifJob = serviceScope.launch(Dispatchers.IO) {
            while (isActive && started && !stopping) {
                val connected = ConnectionManager.state.value == com.aethergui.app.core.ConnectionState.CONNECTED
                // v1.0.20: the state alone decides - NotificationStats.content
                // composes the chip, phase, speed row and verdict for the
                // custom notification view.
                updateNotification(
                    if (connected) NotificationHelper.STATE_CONNECTED else NotificationHelper.STATE_CONNECTING,
                )
                if (connected) {
                    // v1.1.2: the widget pack was removed at the creator's
                    // request; the loop is notification-only now.
                    // Battery: 5 s cadence with the screen off.
                    val interactive = runCatching {
                        getSystemService(android.os.PowerManager::class.java)?.isInteractive
                    }.getOrNull() ?: true
                    kotlinx.coroutines.delay(if (interactive) 1_000 else 5_000)
                } else {
                    kotlinx.coroutines.delay(3_000)
                }
            }
        }
        settingsWatchJob?.cancel()
        settingsWatchJob = serviceScope.launch(Dispatchers.IO) {
            ConnectionManager.settings.settings.collect {
                if (started && !stopping) {
                    val up = ConnectionManager.state.value == com.aethergui.app.core.ConnectionState.CONNECTED
                    updateNotification(
                        if (up) NotificationHelper.STATE_CONNECTED else NotificationHelper.STATE_CONNECTING,
                    )
                }
            }
        }
    }

    private fun startForegroundCompat() {
        // v1.1.1: this MUST never throw - the stop and connect intents arrive
        // via startForegroundService(); a missed startForeground() becomes a
        // system RemoteServiceException five seconds later (the "keeps
        // stopping" dialog with the app closed). Full build first, then the
        // plainest notification that honors the contract on any OEM skin.
        try {
            NotificationHelper.ensureChannels(this)
            NotificationHelper.resetDedupe()
            val notification = NotificationHelper.build(
                this, NotificationHelper.STATE_CONNECTING, AetherSocksService::class.java,
            )
            postForeground(notification)
        } catch (t: Throwable) {
            runCatching {
                androidx.core.app.NotificationCompat.Builder(this, NotificationHelper.CHANNEL_STATUS)
                    .setSmallIcon(R.drawable.ic_aether_glyph)
                    .setContentTitle(localized().getString(R.string.app_name))
                    .setOngoing(true)
                    .build()
            }.getOrNull()?.let { minimal -> runCatching { postForeground(minimal) } }
            runCatching { com.aethergui.app.core.CrashGuard.record("socks-startForeground", t) }
        }
    }

    private fun postForeground(notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NotificationHelper.NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NotificationHelper.NOTIF_ID, notification)
        }
    }

    /** Idempotent: stop can be requested by intent and by destroy. */
    private fun stopEverything() {
        if (stopping) return
        stopping = true
        AutoTuning.clearPlan()
        started = false
        readyJob?.cancel()
        readyJob = null
        liveNotifJob?.cancel()
        settingsWatchJob?.cancel()
        ConnectionManager.onServiceStopped(TrafficMode.SOCKS)
        ConnectionManager.afterEngineTeardown()
        stopForegroundCompat()
        stopSelf()
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    override fun onDestroy() {
        if (started) stopEverything()
        super.onDestroy()
    }

    companion object {
        const val ACTION_CONNECT = "com.aethergui.app.socks.CONNECT"
        const val ACTION_STOP = "com.aethergui.app.socks.STOP"
    }
}
