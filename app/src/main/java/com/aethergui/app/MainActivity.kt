package com.aethergui.app

import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.ui.LocalVpnGate
import com.aethergui.app.ui.VpnGate
import com.aethergui.app.ui.components.InstagramIcon
import com.aethergui.app.ui.motion.softAppear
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

            // v1.1.4: the screenshot-block privacy switch - FLAG_SECURE makes
            // the screen capture black and hides the app from the recents
            // preview. Applied live: flipping the switch moves the flag.
            DisposableEffect(settings.privacyScreen) {
                val window = this@MainActivity.window
                if (settings.privacyScreen) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
                onDispose { }
            }

            // v1.1.4: the Instagram page the user asked for - shown once per
            // install, right after the tree is up. Either button (follow or
            // later) marks it seen; the About section keeps its permanent
            // Instagram row for everyone who wants it later.
            var showInstaPage by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                val prefs = getSharedPreferences("settings", MODE_PRIVATE)
                if (!prefs.getBoolean("insta_page_seen", false)) {
                    showInstaPage = true
                }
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
                    // Inside the theme host so the page inherits the palette.
                    if (showInstaPage) {
                        InstagramFollowPage(
                            onFollow = {
                                markInstaPageSeen()
                                showInstaPage = false
                                runCatching {
                                    startActivity(
                                        Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse("https://instagram.com/aliem061"),
                                        ),
                                    )
                                }
                            },
                            onDismiss = {
                                markInstaPageSeen()
                                showInstaPage = false
                            },
                        )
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

    /** The Instagram page never comes back once either button is tapped. */
    private fun markInstaPageSeen() {
        getSharedPreferences("settings", MODE_PRIVATE)
            .edit()
            .putBoolean("insta_page_seen", true)
            .apply()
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

/**
 * v1.1.4: the one-time Instagram follow page (the user's «صفحه‌ی دنبال کردن
 * صفحه اینستاگرام»). The brand gradient ring, the invitation, and exactly
 * two honest buttons - follow opens instagram.com/aliem061, later closes
 * the page forever. A soft rise answers the open; nothing here writes
 * anything to disk except the seen flag itself.
 */
@Composable
private fun InstagramFollowPage(
    onFollow: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 28.dp)
                    .softAppear(rise = 12.dp),
            ) {
                // The Instagram gradient ring - the one brand colour the app
                // paints by name, kept inside the ring only.
                Box(
                    Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    Color(0xFFF58529),
                                    Color(0xFFDD2A7B),
                                    Color(0xFF8134AF),
                                    Color(0xFF515BD4),
                                ),
                            ),
                        )
                        .padding(3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = InstagramIcon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.insta_page_title),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.insta_page_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = onFollow,
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFDD2A7B),
                        contentColor = Color.White,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                ) {
                    Icon(
                        imageVector = InstagramIcon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(text = stringResource(R.string.insta_follow))
                }
                TextButton(onClick = onDismiss) {
                    Text(
                        text = stringResource(R.string.insta_later),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
