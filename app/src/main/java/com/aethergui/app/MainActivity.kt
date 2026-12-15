package com.aethergui.app

import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.aethergui.app.core.ConnectionManager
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
            CompositionLocalProvider(LocalVpnGate provides vpnGate) {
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
