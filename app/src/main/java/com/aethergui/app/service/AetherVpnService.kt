package com.aethergui.app.service

import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import com.aethergui.app.R
import com.aethergui.app.core.AetherProcess
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.CorePhase
import com.aethergui.app.core.Settings
import com.aethergui.app.core.SplitMode
import com.aethergui.app.core.StatsBridge
import com.aethergui.app.core.TrafficMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.amnezia.awg.hevtunnel.TProxyService
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Full-device VPN mode. The service owns the TUN interface, hands its file
 * descriptor to the hev-socks5-tunnel engine and starts the aether core as a
 * local SOCKS5 server. The core process is excluded from the tunnel through
 * addDisallowedApplication(own package) so its upstream sockets reach the real
 * network instead of looping back into the VPN.
 */
class AetherVpnService : VpnService() {

    private var tun: ParcelFileDescriptor? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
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
                runCatching { startForegroundCompat() }
                stopEverything()
                return START_NOT_STICKY
            }
            ACTION_CONNECT, null -> {
                if (!started) startTunnel()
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
            ConnectionManager.markError(getString(R.string.error_no_profile))
            stopEverything()
            return
        }
        startForegroundCompat()
        val settings = ConnectionManager.settings.settings.value
        val fd = establishTunnel(settings)
        if (fd == null) {
            ConnectionManager.markError(getString(R.string.error_vpn_permission))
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

        // 2. tun2socks engine on the TUN descriptor.
        val config = writeTunnelConfig(socksPort)
        serviceScope.launch(Dispatchers.IO) {
            runCatching { TProxyService.TProxyStartService(config.absolutePath, fd.fd) }
            StatsBridge.tunnelStats = {
                runCatching { TProxyService.TProxyGetStats() }.getOrNull()
            }
            // 3. Wait for the core to report a working listener.
            val deadline = System.currentTimeMillis() + 300_000L
            while (isActive && System.currentTimeMillis() < deadline) {
                if (stopping || !started) break
                if (!AetherProcess.isRunning) {
                    // Watchdog in ConnectionManager restarts the core; tunnel stays up.
                    delay(2000)
                    continue
                }
                if (ConnectionManager.state.value == ConnectionState.ERROR) break
                if (proxyOpen(socksPort) && AetherProcess.phase.value == CorePhase.READY) {
                    ConnectionManager.markConnected(socksPort)
                    break
                }
                delay(1000)
            }
        }
    }

    private fun establishTunnel(settings: Settings): ParcelFileDescriptor? {
        return runCatching {
            val builder = Builder()
                .setSession(getString(R.string.app_name))
                .setMtu(TUN_MTU)
                .addAddress("198.18.0.1", 32)
                .addRoute("0.0.0.0", 0)
            runCatching {
                builder.addAddress("fc00::1", 64)
                builder.addRoute("::", 0)
            }
            settings.dnsServers.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
                .forEach { runCatching { builder.addDnsServer(it) } }
            // Exclude this app so the core's own sockets bypass the tunnel.
            builder.addDisallowedApplication(packageName)
            when (settings.splitMode) {
                SplitMode.BLACKLIST ->
                    settings.splitPackages.forEach { runCatching { builder.addDisallowedApplication(it) } }
                SplitMode.WHITELIST -> {
                    settings.splitPackages.forEach { runCatching { builder.addAllowedApplication(it) } }
                }
            }
            builder.establish()
        }.getOrNull()
    }

    private fun writeTunnelConfig(socksPort: Int): File {
        val file = File(cacheDir, "tunnel.yaml")
        file.writeText(
            """
            tunnel:
              name: tun0
              mtu: $TUN_MTU
              ipv4: 198.18.0.1
              ipv6: 'fc00::1'
            socks5:
              address: 127.0.0.1
              port: $socksPort
              udp: 'udp'
            misc:
              log-level: warn
              task-stack-size: 86016
              tcp-buffer-size: 65536
              udp-recv-buffer-size: 524288
            """.trimIndent(),
        )
        return file
    }

    private fun proxyOpen(port: Int): Boolean = runCatching {
        Socket().use { s ->
            s.connect(InetSocketAddress("127.0.0.1", port), 800)
            true
        }
    }.getOrDefault(false)

    private fun startForegroundCompat() {
        val notification = NotificationHelper.build(
            this,
            NotificationHelper.STATE_CONNECTING,
            getString(R.string.notif_connecting),
            AetherVpnService::class.java,
        )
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

    /** Idempotent: the stop path can be entered twice (stop intent + onRevoke). */
    private fun stopEverything() {
        if (stopping) return
        stopping = true
        started = false
        // 1. Detach the stats bridge and stop the sampler FIRST. The one-second
        //    poller used to keep calling TProxyGetStats() while
        //    TProxyStopService() was tearing the engine down; that native race
        //    took the whole app process down exactly on disconnect.
        StatsBridge.tunnelStats = null
        runCatching { ConnectionManager.stats.stop() }
        // 2. Stop the packet engine, then close the descriptor it reads.
        runCatching { TProxyService.TProxyStopService() }
        tun?.let { fd -> runCatching { fd.close() } }
        tun = null
        // 3. Stop the core and notify the manager.
        ConnectionManager.onServiceStopped(TrafficMode.VPN, Intent(ACTION_STOP))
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
        private const val TUN_MTU = 8500
    }
}
