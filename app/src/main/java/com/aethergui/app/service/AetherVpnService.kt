package com.aethergui.app.service

import com.aethergui.app.core.localized

import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import com.aethergui.app.R
import com.aethergui.app.core.AetherProcess
import com.aethergui.app.core.AutoTuning
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.DnsPrefetch
import com.aethergui.app.core.Engines
import com.aethergui.app.core.LatencyHistory
import com.aethergui.app.core.LinkMonitor
import com.aethergui.app.core.masqueCarrier
import com.aethergui.app.core.Method
import com.aethergui.app.core.NetworkAdvisor
import com.aethergui.app.core.NetworkRouteMemory
import com.aethergui.app.core.Settings
import com.aethergui.app.core.SplitMode
import com.aethergui.app.core.StatsBridge
import com.aethergui.app.core.TunnelEngine
import com.aethergui.app.core.TrafficMode
import com.aethergui.app.core.xrayFamily
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/**
 * Full-device VPN mode. The service owns the TUN interface, hands its file
 * descriptor to the hev-socks5-tunnel engine and starts the aether core as a
 * local SOCKS5 server. The core process is excluded from the tunnel through
 * addDisallowedApplication(own package) so its upstream sockets reach the real
 * network instead of looping back into the VPN.
 *
 * Disconnect-path design ("the app crashed / would not disconnect"):
 * the stop intent cuts traffic IMMEDIATELY - the TUN descriptor is closed and
 * the service stops itself on the main thread, so Android revokes the VPN
 * right away. Everything slow (native engine teardown, core kill) happens
 * afterwards on the engine thread, watchdog-guarded in [TunnelEngine], and
 * can never block or kill the UI.
 */
class AetherVpnService : VpnService() {

    private var tun: ParcelFileDescriptor? = null
    // v1.1.1: the scope carries its own CoroutineExceptionHandler - a throw in
    // any background loop (notification ticker, settings watch, ready wait)
    // is recorded in files/crash and the session keeps running, instead of
    // the default-handler exitProcess(2) that produced the "keeps stopping"
    // dialog on the launcher with the app closed.
    private val serviceScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, throwable ->
            runCatching { com.aethergui.app.core.CrashGuard.record("vpn-service", throwable) }
        },
    )
    @Volatile private var started = false
    @Volatile private var stopping = false

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                // The stop intent is delivered with startForegroundService(), so
                // the system expects startForeground() to run on this start
                // BEFORE the service stops. Skipping it made Android kill the
                // whole app about five seconds after a disconnect.
                // v1.1.1: startForegroundCompat can no longer throw (see it) -
                // the old silent runCatching swallow left the FGS contract
                // unfulfilled and the system still posted the five-second
                // RemoteServiceException with the app closed.
                startForegroundCompat()
                stopEverything()
                return START_NOT_STICKY
            }
            ACTION_CONNECT, null -> {
                // Any surprise inside the connect path used to kill the whole
                // app ("pressed connect and it threw me out"). Now it lands in
                // the error banner + the Logs crash report instead.
                if (!started) {
                    runCatching { startTunnel() }.getOrElse { t ->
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

    private fun startTunnel() {
        started = true
        stopping = false
        val profile = ConnectionManager.activeProfile()
        if (profile == null) {
            ConnectionManager.markError(localized().getString(R.string.error_no_profile))
            stopEverything()
            return
        }
        startForegroundCompat()
        // v1.0.16: the shade starts telling the truth from second one - the
        // phase line ticks while the core warms up, the stats line takes over
        // the moment the tunnel answers.
        startLiveNotification()
        val settings = ConnectionManager.settings.settings.value
        // Auto MTU/buffer plan from measured evidence, computed
        // BEFORE the TUN exists (underlay caps still describe the
        // real network) and before the core launches (Xray renders
        // its policy buffer from the published plan). An explicit
        // user MTU is respected verbatim; see AutoTuning.
        val plan = AutoTuning.plan(
            settingsMtu = settings.tunMtu,
            mtuExplicit = settings.tunMtuExplicit,
            evidence = gatherTuningEvidence(),
        )
        AutoTuning.publishPlan(plan)
        AetherProcess.append(
            "[+] auto-tuning: mtu=${plan.mtu} rx=${plan.rxBufferBytes / 1024}KB tx=${plan.txBufferBytes / 1024}KB shared=${plan.hevTcpBufferBytes / 1024}KB (${plan.reason})",
        )
        val fd = establishTunnel(settings, plan.mtu)
        if (fd == null) {
            ConnectionManager.markError(localized().getString(R.string.error_vpn_permission))
            stopEverything()
            return
        }
        tun = fd
        val socksPort = settings.socksPort

        // 1. Core first so the SOCKS5 listener exists while packets start flowing.
        val coreOk = ConnectionManager.launchCore(this, TrafficMode.VPN)
        if (!coreOk) {
            stopEverything()
            return
        }

        // 2. tun2socks engine on the TUN descriptor + the ready wait, both on
        // the IO coroutine. TunnelEngine serializes every native call FIFO on
        // its own thread, so a fast connect -> disconnect -> connect cycle can
        // never interleave the three calls, and the main thread never blocks.
        val config = writeTunnelConfig(socksPort, plan)
        serviceScope.launch(Dispatchers.IO) {
            if (stopping || !started) return@launch
            val engine = TunnelEngine.start(config.absolutePath, fd.fd)
            if (!engine.ok) {
                // v1.0.15: keep the native complaint for the Logs screen, then
                // tell the person WHICH half is broken: an offline phone reads
                // exactly like an engine crash without this.
                AetherProcess.append("[-] tun2socks engine failed: ${engine.reason ?: "unknown"}")
                val offline = !LinkMonitor.isOnline(this@AetherVpnService)
                val hintRes = if (offline) R.string.hint_no_internet else R.string.hint_engine_local
                ConnectionManager.markError(
                    localized().getString(R.string.error_tunnel_start),
                    getString(hintRes),
                )
                stopEverything()
                return@launch
            }
            if (stopping || !started) {
                // Torn down while the start was queued; undo immediately.
                TunnelEngine.shutdown()
                return@launch
            }
            // Registered once; TunnelEngine.stats() returns null by itself once
            // the engine stops, so the sampler can never race the teardown.
            StatsBridge.tunnelStats = { TunnelEngine.stats() }

            // 3. Wait for the core to report a working listener.
            val deadline = System.currentTimeMillis() + READY_TIMEOUT_MS
            var deadMillis = 0L
            var lastTick = System.currentTimeMillis()
            while (isActive && System.currentTimeMillis() < deadline) {
                val now = System.currentTimeMillis()
                if (stopping || !started) return@launch
                if (!Engines.running()) {
                    // The watchdog restarts the core, but if it keeps dying
                    // (bad manual endpoint) tell the user instead of spinning
                    // in "Connecting" forever. v1.0.18: first give the core's
                    // own endpoint scan one chance - a pinned --peer skips
                    // that scan, so a dead pin otherwise fails forever.
                    deadMillis += now - lastTick
                    if (deadMillis > 45_000L) {
                        if (ConnectionManager.tryPeerFallback(this@AetherVpnService, TrafficMode.VPN)) {
                            deadMillis = 0L
                        } else {
                            ConnectionManager.markError(localized().getString(R.string.error_endpoint_dead))
                            stopEverything()
                            return@launch
                        }
                    }
                } else {
                    deadMillis = 0
                }
                lastTick = now
                // The core told us exactly why it cannot come up (startup
                // timeout, no usable gateway): show that instead of guessing.
                // One honest retry first: on a UDP-blocked line the HTTP/3 scan
                // finds no gateway at all, while the same tunnel over HTTP/2
                // (TCP) still connects - so retry once with h2 before failing.
                when (Engines.fatal()) {
                    AetherProcess.CoreFatal.PSIPHON -> {
                        // The psiphon companion itself failed; the h2 retry is a
                        // masque move and would only burn time here.
                        ConnectionManager.markError(localized().getString(R.string.error_psiphon))
                        stopEverything()
                        return@launch
                    }
                    AetherProcess.CoreFatal.EXIT_POLICY -> {
                        // v1.0.18: the exit policy cannot be satisfied on this
                        // line (the chosen NAT64 is down, the helper cannot hand
                        // out the asked country). Stop instead of looping and
                        // say what this method can actually reach.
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
                        if (ConnectionManager.tryPeerFallback(this@AetherVpnService, TrafficMode.VPN)) {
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
                                    this@AetherVpnService,
                                    TrafficMode.VPN,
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
                            // v1.0.18 fix: this used to return even after a
                            // successful relaunch, killing the watch loop while
                            // the h2 tunnel was coming up - the UI then sat on
                            // "Connecting" with a live tunnel. Keep watching.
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
                if (ConnectionManager.state.value == ConnectionState.ERROR) {
                    // Core gave up (startup timeout / no usable gateway).
                    // Keep the VPN from blackholing traffic: tear down too.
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
                        startLiveNotification()
                        // Warm Xray's DNS cache + DoH connection for
                        // the names apps ask for first. Xray family
                        // only: the aether core has no internal
                        // resolver cache to warm, so prefetching there
                        // would be traffic for nothing. Starts only
                        // after the real-traffic gate, so every query
                        // provably rides the tunnel (DnsPrefetch is
                        // loopback-SOCKS-only and fail-closed).
                        if (profile.method.xrayFamily) startDnsPrefetch(socksPort)
                        return@launch
                    }
                    Engines.Gate.TIMED_OUT -> {
                        AetherProcess.append(
                            "[-] xray traffic verification timed out; " +
                                "the outbound never dialed through",
                        )
                        val offline = !LinkMonitor.isOnline(this@AetherVpnService)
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
            // Deadline hit without a listener: surface it instead of leaving
            // the UI spinning in "Connecting" forever.
            if (isActive && !stopping && started) {
                val offline = !LinkMonitor.isOnline(this@AetherVpnService)
                val hintRes = if (offline) R.string.hint_no_internet else R.string.hint_slow_line
                ConnectionManager.markError(
                    localized().getString(R.string.error_connect_timeout),
                    getString(hintRes),
                )
                stopEverything()
            }
        }
    }

    /**
     * v1.0.16: one live job now drives the status text for BOTH halves of the
     * session - while CONNECTING it follows the core's own phases every few
     * seconds (so the shade shows real progress, not a frozen "connecting"),
     * and once the tunnel is up it carries the live numbers (or the honest
     * "internet is offline" line when the link drops mid-session and alerts
     * are on). Plain text only, no emoji, per the original request.
     */
    private var liveNotifJob: kotlinx.coroutines.Job? = null

    // v1.1.0: the settings watcher - the moment the "speed display" switch
    // flips in Settings, the shade republishes instantly instead of waiting
    // for the next tick of the live loop. This is what makes the switch
    // actually DO something the person can see.
    private var settingsWatchJob: kotlinx.coroutines.Job? = null

    private fun startLiveNotification() {
        liveNotifJob?.cancel()
        liveNotifJob = serviceScope.launch(Dispatchers.IO) {
            while (isActive && started && !stopping) {
                val connected = ConnectionManager.state.value == ConnectionState.CONNECTED
                // v1.0.20: the state alone decides - NotificationStats.content
                // composes the chip, phase, speed row and verdict for the
                // custom notification view.
                updateNotification(
                    if (connected) NotificationHelper.STATE_CONNECTED else NotificationHelper.STATE_CONNECTING,
                )
                // v1.0.20: while connected the line ticks EVERY second - the
                // user asked for a real live speed readout outside the app,
                // and one notify() per second on an existing notification is
                // exactly what the system expects a metering service to do.
                if (connected) {
                    // v1.1.2: the widget pack was removed at the creator's
                    // request; the loop is notification-only now.
                    // Battery: 1 s while the screen is on (the shade may
                    // be watched), 5 s with it off - nobody reads a
                    // per-second speed on a dark screen.
                    val interactive = runCatching {
                        getSystemService(android.os.PowerManager::class.java)?.isInteractive
                    }.getOrNull() ?: true
                    delay(if (interactive) 1_000 else 5_000)
                } else {
                    delay(3_000)
                }
            }
        }
        settingsWatchJob?.cancel()
        settingsWatchJob = serviceScope.launch(Dispatchers.IO) {
            ConnectionManager.settings.settings.collect {
                if (started && !stopping) {
                    val up = ConnectionManager.state.value == ConnectionState.CONNECTED
                    updateNotification(
                        if (up) NotificationHelper.STATE_CONNECTED else NotificationHelper.STATE_CONNECTING,
                    )
                }
            }
        }
    }

    private fun establishTunnel(settings: Settings, mtu: Int): ParcelFileDescriptor? {
        return runCatching {
            val builder = Builder()
                .setSession(localized().getString(R.string.app_name))
                // The AutoTuning plan's MTU (explicit user value or
                // evidence-derived), identical to the hev yaml's.
                .setMtu(mtu.coerceIn(576, 9000))
                .addAddress("198.18.0.1", 32)
            // Optional LAN access (Windscribe-style, default off): private
            // IPv4 ranges stay on the local network; everything else and
            // all IPv6 remain fail-closed inside the tunnel.
            com.aethergui.app.core.LanBypass.routes(settings.allowLanTraffic)
                .forEach { (addr, prefix) -> builder.addRoute(addr, prefix) }
            // IPv6 inside the tunnel too, or v6 traffic leaks around it.
            // Fail CLOSED: this used to sit in runCatching, so a builder
            // rejection silently produced a v4-only tunnel with every
            // IPv6 flow going direct while the UI said "Protected".
            // Refusing the connect is honest; leaking is not.
            builder.addAddress("fc00::1", 64)
            builder.addRoute("::", 0)
            // DNS: only IP literals reach the builder (it rejects
            // hostnames), and the list is never empty - an all-invalid
            // setting used to leave the tunnel with no resolver at all.
            var dnsAdded = 0
            com.aethergui.app.core.TunnelLeakGuard
                .sanitizeDnsServers(settings.dnsServers)
                .forEach { server ->
                    runCatching { builder.addDnsServer(server) }
                        .onSuccess { dnsAdded++ }
                }
            if (dnsAdded == 0) {
                // Even the fallback was refused: fail closed rather
                // than let resolution escape to the system resolver.
                builder.addDnsServer(com.aethergui.app.core.TunnelLeakGuard.FALLBACK_DNS)
            }
            // Leak protection: the tun already routes ALL of v4 and v6, and
            // the platform's allow-bypass default is "off" (setAllowBypass is
            // a hidden API; its default is exactly the kill-switch we want),
            // so no app can bind its sockets around this VPN.
            when (settings.splitMode) {
                SplitMode.BLACKLIST -> {
                    // Exclude this app so the core's own sockets bypass the tunnel.
                    builder.addDisallowedApplication(packageName)
                    settings.splitPackages.forEach { runCatching { builder.addDisallowedApplication(it) } }
                }
                SplitMode.WHITELIST -> {
                    // Whitelist and disallowed may never be mixed: Builder()
                    // rejects the mix and establish() fails for every profile.
                    // The own package simply stays OUT of the allowed list, so
                    // the core keeps its direct sockets without the conflict.
                    settings.splitPackages.forEach { runCatching { builder.addAllowedApplication(it) } }
                }
            }
            builder.establish()
        }.getOrNull()
    }

    private fun totalRamBytes(): Long = runCatching {
        val am = getSystemService(android.app.ActivityManager::class.java)
        val info = android.app.ActivityManager.MemoryInfo()
        am?.getMemoryInfo(info)
        info.totalMem
    }.getOrDefault(0L)

    private fun writeTunnelConfig(socksPort: Int, plan: AutoTuning.Plan): File {
        val file = File(cacheDir, "tunnel.yaml")
        file.writeText(
            buildHevTunnelYaml(socksPort, plan.mtu, plan.hevTcpBufferBytes),
        )
        return file
    }

    /**
     * Measured evidence for [AutoTuning], gathered while the TUN does
     * not exist yet so the underlay caps describe the real network.
     * Every source is optional; absence degrades to the old defaults,
     * never to a guess. RTT priority: this network's persisted EWMA
     * (real tunnel samples) > last session's latency median > the
     * advisor's direct-TCP median. The advisor's path MTU is used
     * only when it measured the same transport the phone is on now.
     */
    private fun gatherTuningEvidence(): AutoTuning.Evidence {
        val caps = underlayCaps()
        val transport = when {
            caps == null -> AutoTuning.Transport.UNKNOWN
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ->
                AutoTuning.Transport.WIFI
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) ->
                AutoTuning.Transport.CELLULAR
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) ->
                AutoTuning.Transport.ETHERNET
            else -> AutoTuning.Transport.UNKNOWN
        }
        val advisor = NetworkAdvisor.state.value
        val advisorSameTransport = advisor.fingerprint?.networkType
            ?.equals(transport.name, ignoreCase = true) == true
        val routeRtt = runCatching {
            NetworkRouteMemory.recordFor(NetworkRouteMemory.currentNetworkHash(this))
                ?.ewmaLatencyMs?.takeIf { it > 0 }
        }.getOrNull()
        val session = ConnectionManager.stats.session.value
        val sessionPeak = maxOf(session.peakRx, session.peakTx).takeIf { it > 0.0 }
        return AutoTuning.Evidence(
            transport = transport,
            metered = caps?.let {
                !it.hasCapability(
                    android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED,
                )
            },
            rttMs = routeRtt
                ?: AutoTuning.medianRttMs(LatencyHistory.samples.value)
                ?: advisor.fingerprint?.tcpMs?.takeIf { it > 0 },
            peakBytesPerSec = listOfNotNull(sessionPeak, AutoTuning.peakBytesPerSec())
                .maxOrNull(),
            peakDownBytesPerSec = listOfNotNull(
                session.peakRx.takeIf { it > 0.0 }, AutoTuning.peakDownBytesPerSec(),
            ).maxOrNull(),
            peakUpBytesPerSec = listOfNotNull(
                session.peakTx.takeIf { it > 0.0 }, AutoTuning.peakUpBytesPerSec(),
            ).maxOrNull(),
            linkDownKbps = caps?.linkDownstreamBandwidthKbps?.takeIf { it > 0 },
            linkUpKbps = caps?.linkUpstreamBandwidthKbps?.takeIf { it > 0 },
            advisorOptimalMtu = advisor.mtu?.optimal
                ?.takeIf { it > 0 && advisorSameTransport },
            totalRamBytes = totalRamBytes(),
        )
    }

    /** Caps of the real underlay network (never our own VPN transport). */
    private fun underlayCaps(): android.net.NetworkCapabilities? = runCatching {
        val cm = getSystemService(android.net.ConnectivityManager::class.java)
            ?: return@runCatching null
        cm.allNetworks
            .mapNotNull { network ->
                val caps = runCatching { cm.getNetworkCapabilities(network) }
                    .getOrNull() ?: return@mapNotNull null
                if (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)) {
                    return@mapNotNull null
                }
                if (!caps.hasCapability(
                        android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET,
                    )
                ) {
                    return@mapNotNull null
                }
                caps to caps.hasCapability(
                    android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED,
                )
            }
            .sortedByDescending { it.second }
            .firstOrNull()?.first
    }.getOrNull()

    // DNS cache/DoH warming (DnsPrefetch): once at connect, then a
    // refresh well inside typical TTLs so the cache and the DoH
    // connection stay warm for the whole session. Cancelled with
    // everything else on stop; queries are loopback-SOCKS-only, so a
    // refresh racing a teardown fails closed inside the dead proxy.
    private var dnsPrefetchJob: kotlinx.coroutines.Job? = null

    private fun startDnsPrefetch(socksPort: Int) {
        dnsPrefetchJob?.cancel()
        dnsPrefetchJob = serviceScope.launch(Dispatchers.IO) {
            var first = true
            while (isActive && started && !stopping) {
                val warmed = DnsPrefetch.prefetch(socksPort)
                if (first) {
                    first = false
                    AetherProcess.append(
                        "[+] dns prefetch: $warmed/${DnsPrefetch.DOMAINS.size} " +
                            "names warmed in-tunnel",
                    )
                }
                delay(DNS_PREFETCH_REFRESH_MS)
            }
        }
    }

    private fun startForegroundCompat() {
        // v1.1.1: this MUST never throw. The stop intent (and the connect one)
        // arrives via startForegroundService(); if startForeground() never ran,
        // Android posts RemoteServiceException / ForegroundServiceDidNotStart-
        // InTimeException about five seconds later - the "Aether keeps
        // stopping" dialog that appeared on the launcher with the app closed.
        // The full build (RemoteViews, stats) is tried first; a failure falls
        // back to the plainest notification the platform allows, which honors
        // the contract on every OEM skin.
        try {
            NotificationHelper.ensureChannels(this)
            NotificationHelper.resetDedupe()
            val notification = NotificationHelper.build(
                this,
                NotificationHelper.STATE_CONNECTING,
                AetherVpnService::class.java,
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
            runCatching { com.aethergui.app.core.CrashGuard.record("vpn-startForeground", t) }
        }
    }

    private fun postForeground(notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NotificationHelper.NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NotificationHelper.NOTIF_ID, notification)
        }
    }

    private fun updateNotification(state: Int) {
        // v1.1.1: NotificationHelper.build sits INSIDE the guard now - this
        // runs every 1-3 s for the whole session, and one OEM-side build
        // failure used to escape into the (then unguarded) scope and kill
        // the process with the app closed.
        runCatching {
            val notification = NotificationHelper.buildIfChanged(this, state, AetherVpnService::class.java)
                ?: return@runCatching
            val nm = getSystemService(android.app.NotificationManager::class.java)
            nm?.notify(NotificationHelper.NOTIF_ID, notification)
        }.onFailure {
            runCatching { com.aethergui.app.core.CrashGuard.record("vpn-notif", it) }
        }
    }

    /**
     * Idempotent: the stop path can be entered twice (stop intent, onRevoke,
     * onDestroy). Traffic is cut on the main thread immediately; the slow
     * parts run afterwards off-main and can never wedge the UI.
     */
    private fun stopEverything() {
        if (stopping) return
        stopping = true
        started = false
        liveNotifJob?.cancel()
        liveNotifJob = null
        settingsWatchJob?.cancel()
        settingsWatchJob = null
        dnsPrefetchJob?.cancel()
        dnsPrefetchJob = null
        // 1. Cut the stats source and stop the sampler first; the join is
        //    bounded inside StatsCollector so this returns almost at once.
        StatsBridge.tunnelStats = null
        runCatching { ConnectionManager.stats.stop() }
        // 2. Close the TUN descriptor NOW. Packet flow into the engine stops
        //    instantly, and closing the fd is what wakes the engine's tun
        //    reader so the native stop can actually return. Waiting to close
        //    it until after TProxyStopService() is how the teardown hung.
        val fd = tun
        tun = null
        runCatching { fd?.close() }
        // 3. Finalize the service right away. Android revokes the VPN with
        //    the service, so the tunnel is down for real even while the
        //    native engine is still being freed.
        stopForegroundCompat()
        stopSelf()
        // 4. UI bookkeeping now; the slow core kill happens after the engine
        //    teardown (or its watchdog) on the engine thread.
        ConnectionManager.onServiceStopped(TrafficMode.VPN)
        TunnelEngine.shutdown {
            ConnectionManager.afterEngineTeardown()
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    override fun onRevoke() {
        stopEverything()
        super.onRevoke()
    }

    override fun onDestroy() {
        if (started) stopEverything()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_CONNECT = "com.aethergui.app.vpn.CONNECT"
        const val ACTION_STOP = "com.aethergui.app.vpn.STOP"

        /** How long the tunnel may take to come up before we surface an error. */
        // Psiphon can legitimately take a few minutes on a hard line, so the
        // GUI window is wide; the loop still ends early on every core fatal
        // (startup timeout, no usable gateway, psiphon not installed).
        private const val READY_TIMEOUT_MS = 300_000L

        /** DNS cache/DoH refresh cadence while connected. */
        private const val DNS_PREFETCH_REFRESH_MS = 240_000L
    }
}

/**
 * hev per-flow TCP buffer by device RAM. The buffer is a throughput
 * ceiling (buffer / RTT): the old 512 KB tier capped a 200 ms public
 * exit near 20 Mbps per flow no matter how fast the config was, and
 * it sat BELOW Xray's 1 MB policy buffer, so hev was the bottleneck
 * on exactly the POCO-class phones this targets. 1 MB now matches
 * Xray's bufferSize on every phone with >=3 GB RAM; only genuinely
 * low-RAM devices keep 512 KB. Pure so the tiers are unit-testable.
 * (hev may still cap this at its lwIP compile-time TCP_SND_BUF -
 * that value is inside the bundled native library and cannot be
 * raised from config; the yaml at least stops being the limit.)
 */
internal fun tcpBufferBytesForRam(totalMemBytes: Long): Int = when {
    totalMemBytes >= 3L * 1024 * 1024 * 1024 -> 1_048_576
    totalMemBytes > 0 -> 524_288
    else -> 1_048_576
}

/**
 * hev task stack must hold the per-flow TCP buffer plus the task's
 * own frame: upstream sizes it 20480 + tcp-buffer-size (their
 * default 86016 = 20480 + 65536). The old fixed 282624 was sized
 * for a 256 KB buffer while the yaml asked for 512 KB-1 MB.
 */
internal fun hevTaskStackBytes(tcpBufferBytes: Int): Int = 20_480 + tcpBufferBytes

/** The hev-socks5-tunnel yaml. Pure so MTU/buffer/stack are testable. */
internal fun buildHevTunnelYaml(socksPort: Int, tunMtu: Int, tcpBufferBytes: Int): String {
    val mtu = tunMtu.coerceIn(576, 9000)
    return """
        tunnel:
          name: tun0
          mtu: $mtu
          ipv4: 198.18.0.1
          ipv6: 'fc00::1'
        socks5:
          address: 127.0.0.1
          port: $socksPort
          udp: 'udp'
        misc:
          log-level: warn
          task-stack-size: ${hevTaskStackBytes(tcpBufferBytes)}
          tcp-buffer-size: $tcpBufferBytes
          udp-recv-buffer-size: 2097152
          # UDP splice depth: upstream default is 10 x 1500 B = 15 KB
          # in flight, which throttles QUIC/WireGuard upload bursts;
          # 128 buffers (~192 KB) keeps the pipe full on high-RTT exits.
          udp-copy-buffer-nums: 128
          # Long-lived app flows (Telegram MTProto, calls, push)
          # must survive idle gaps: generous read/write timeouts
          # instead of the engine defaults reaping them.
          tcp-read-write-timeout: 300000
          udp-read-write-timeout: 120000
        """.trimIndent()
}
