package com.aethergui.app.service

import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.aethergui.app.R
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.CorePhase
import com.aethergui.app.core.TrafficMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Plain SOCKS5 mode: runs the core as a foreground service without a VPN
 * interface. With "serve on network" enabled the listener binds 0.0.0.0 so
 * hotspot clients can reach it (phone-to-phone sharing).
 */
class AetherSocksService : LifecycleService() {

    @Volatile private var started = false
    @Volatile private var stopping = false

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
                runCatching { startForegroundCompat() }
                stopEverything()
                return START_NOT_STICKY
            }
            ACTION_CONNECT, null -> {
                if (!started) startProxy()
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
            ConnectionManager.markError(getString(R.string.error_no_profile))
            stopEverything()
            return
        }
        startForegroundCompat()

        val socksPort = ConnectionManager.settings.settings.value.socksPort
        if (!ConnectionManager.launchCore(this, TrafficMode.SOCKS)) {
            stopEverything()
            return
        }
        lifecycleScope.launch(Dispatchers.IO) {
            val deadline = System.currentTimeMillis() + 300_000L
            while (isActive && System.currentTimeMillis() < deadline) {
                if (!com.aethergui.app.core.AetherProcess.isRunning) {
                    delay(2000)
                    continue
                }
                if (proxyOpen(socksPort) && com.aethergui.app.core.AetherProcess.phase.value == CorePhase.READY) {
                    ConnectionManager.markConnected(socksPort)
                    updateNotification(
                        getString(R.string.notif_connected),
                        NotificationHelper.STATE_CONNECTED,
                    )
                    break
                }
                delay(1000)
            }
        }
    }

    private fun updateNotification(text: String, state: Int) {
        val notification = NotificationHelper.build(this, state, text, AetherSocksService::class.java)
        val nm = getSystemService(android.app.NotificationManager::class.java)
        runCatching { nm.notify(NotificationHelper.NOTIF_ID, notification) }
    }

    private fun proxyOpen(port: Int): Boolean = runCatching {
        Socket().use { s ->
            s.connect(InetSocketAddress("127.0.0.1", port), 800)
            true
        }
    }.getOrDefault(false)

    private fun startForegroundCompat() {
        val notification = NotificationHelper.build(
            this, NotificationHelper.STATE_CONNECTING,
            getString(R.string.notif_connecting), AetherSocksService::class.java,
        )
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
        started = false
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
