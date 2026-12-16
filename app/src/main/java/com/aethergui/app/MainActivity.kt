package com.aethergui.app

import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.ui.LocalVpnGate
import com.aethergui.app.ui.VpnGate
import com.aethergui.app.ui.theme.AetherThemeHost

/**
 * Single activity. Owns the one-time VpnService consent flow and the theme
 * host; everything else lives in Compose. The biometric app lock was removed
 * in v1.0.13 on request - the app opens straight into the UI.
 */
class MainActivity : AppCompatActivity() {

    private var pendingConnect: (() -> Unit)? = null

    private val vpnConsentLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val onReady = pendingConnect
            pendingConnect = null
            if (result.resultCode == RESULT_OK) onReady?.invoke()
        }

    /**
     * v1.0.20 fix: the speed line in the shade never showed for anyone on
     * Android 13+ who (or whose ROM) had quietly refused POST_NOTIFICATIONS -
     * the system hides the whole app's notifications, service one included,
     * while the tunnel itself keeps working. Ask ONCE per install, politely,
     * at startup; the settings screen keeps a permanent deep-link row after
     * that (channels cannot be re-promoted programmatically).
     */
    private val notifPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private fun maybeAskForNotifications() {
        if (android.os.Build.VERSION.SDK_INT < 33) return
        val prefs = getSharedPreferences("settings", MODE_PRIVATE)
        if (prefs.getBoolean("notif_prompted", false)) return
        if (com.aethergui.app.service.NotificationHelper.areEnabled(this)) {
            // Granted (or a pre-13 ROM): never ask, but remember it so an
            // OEM revocation later still gets the settings row, not a popup.
            prefs.edit().putBoolean("notif_prompted", true).apply()
            return
        }
        prefs.edit().putBoolean("notif_prompted", true).apply()
        runCatching {
            notifPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    /** Runs [onReady] once VPN consent is in place. */
    private val vpnGate: VpnGate = { onReady ->
        val prepare = VpnService.prepare(this)
        if (prepare == null) {
            onReady()
        } else {
            pendingConnect = onReady
            runCatching { vpnConsentLauncher.launch(prepare) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
            val state by ConnectionManager.state.collectAsStateWithLifecycle()

            // v1.0.16: the whole type scale rides the manual font-size slider,
            // on top of the system font scale (85%..130% in 5% steps).
            val base = LocalDensity.current
            val scaledDensity = remember(settings.fontScalePct, base) {
                Density(base.density, base.fontScale * (settings.fontScalePct / 100f))
            }

            // v1.0.15: keep the display awake while the tunnel is up when the
            // person asked for it; released the moment it drops.
            DisposableEffect(state, settings.keepScreenOn) {
                val window = this@MainActivity.window
                if (state == ConnectionState.CONNECTED && settings.keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                onDispose { }
            }

            CompositionLocalProvider(
                LocalVpnGate provides vpnGate,
                LocalDensity provides scaledDensity,
            ) {
                AetherThemeHost(
                    themeMode = settings.themeMode,
                    accent = settings.accent,
                    dynamicColor = settings.dynamicColor,
                    amoled = settings.amoled,
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        com.aethergui.app.ui.AppRoot()
                    }
                }
            }
        }
        maybeAutoConnect(intent)
        maybeAskForNotifications()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        maybeAutoConnect(intent)
    }

    /** Handles tile handoff and aethergui://connect deep links. */
    private fun maybeAutoConnect(intent: Intent?) {
        val wantsConnect = intent?.getBooleanExtra("connect", false) == true ||
            intent?.data?.host == "connect"
        if (!wantsConnect) return
        if (ConnectionManager.state.value != com.aethergui.app.core.ConnectionState.DISCONNECTED &&
            ConnectionManager.state.value != com.aethergui.app.core.ConnectionState.ERROR
        ) {
            return
        }
        // Give the compose tree a beat, then run through the consent gate.
        lifecycleScope.launchWhenResumed {
            vpnGate { ConnectionManager.connect(this@MainActivity) }
        }
    }
}
