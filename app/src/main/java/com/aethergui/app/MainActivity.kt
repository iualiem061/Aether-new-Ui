package com.aethergui.app

import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.SupportAgent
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.ui.LocalVpnGate
import com.aethergui.app.ui.VpnGate
import com.aethergui.app.ui.components.InstagramIcon
import com.aethergui.app.ui.motion.rememberCappedElapsed
import com.aethergui.app.ui.motion.rememberDeviceTier
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.motion.softAppear
import com.aethergui.app.ui.motion.softPressed
import com.aethergui.app.ui.motion.ambientFps
import com.aethergui.app.ui.theme.AetherThemeHost
import kotlin.math.cos
import kotlin.math.sin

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

            // v1.1.5: the Instagram page is a rhythm, not a one-time gate -
            // it opens on every app entry while today's count is under the
            // daily cap (three shows a day, counted per calendar day so the
            // schedule survives restarts). Either button just closes it; the
            // rhythm, not the user, decides when it returns.
            var showInstaPage by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                // Let the first frame land before the dialog window competes
                // with it; fast open is the priority.
                kotlinx.coroutines.delay(700)
                val prefs = getSharedPreferences("settings", MODE_PRIVATE)
                if (InstaPageRhythm.mayShowToday(prefs)) {
                    InstaPageRhythm.countShow(prefs)
                    showInstaPage = true
                }
            }

            CompositionLocalProvider(
                LocalVpnGate provides vpnGate,
                LocalDensity provides scaledDensity,
            ) {
                // FLUXES is the app theme now (the old aurora host and its
                // perpetual ambient animations are gone from the entry path).
                val darkBars = when (settings.themeMode) {
                    com.aethergui.app.core.ThemeMode.SYSTEM ->
                        androidx.compose.foundation.isSystemInDarkTheme()
                    com.aethergui.app.core.ThemeMode.LIGHT -> false
                    com.aethergui.app.core.ThemeMode.DARK -> true
                }
                val view = androidx.compose.ui.platform.LocalView.current
                LaunchedEffect(darkBars) {
                    val window = (view.context as? android.app.Activity)?.window
                        ?: return@LaunchedEffect
                    val controller = androidx.core.view.WindowCompat
                        .getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = !darkBars
                    controller.isAppearanceLightNavigationBars = !darkBars
                }
                com.aethergui.app.ui.fluxes.FluxesTheme(themeMode = settings.themeMode) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        com.aethergui.app.ui.fluxes.FluxesApp()
                    }
                    // Inside the theme host so the page inherits the palette.
                    if (showInstaPage) {
                        InstagramFollowPage(
                            onFollow = {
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
                                showInstaPage = false
                            },
                        )
                    }
                }
            }
        }
        maybeAutoConnect(intent)
        // Notification permission prompt after the first frame, not on it.
        window.decorView.post { maybeAskForNotifications() }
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

/**
 * Instagram invite in the FLUXES-minimal language: monochrome card, hairline
 * border, mono handle as the hero, numbered rows, ink pill follow button.
 * One spring entrance, zero perpetual animation. The daily rhythm in
 * [InstaPageRhythm] and the aliem061 handle/URL are unchanged.
 */
@Composable
private fun InstagramFollowPage(
    onFollow: () -> Unit,
    onDismiss: () -> Unit,
) {
    val flux = com.aethergui.app.ui.fluxes.LocalFlux.current
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    val view = androidx.compose.ui.platform.LocalView.current
    val igGradient = Brush.horizontalGradient(
        listOf(Color(0xFFF58529), Color(0xFFDD2A7B), Color(0xFF8134AF), Color(0xFF515BD4)),
    )
    Dialog(onDismissRequest = onDismiss) {
        CompositionLocalProvider(
            androidx.compose.ui.platform.LocalLayoutDirection provides
                androidx.compose.ui.unit.LayoutDirection.Rtl,
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = flux.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, flux.hairline, RoundedCornerShape(28.dp))
                    .softAppear(rise = 14.dp),
            ) {
                Column(Modifier.fillMaxWidth()) {
                    // The only brand colour: a 3dp gradient hairline.
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(igGradient),
                    )
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp, vertical = 20.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "INSTAGRAM",
                                    fontFamily = com.aethergui.app.ui.fluxes.monoFamily(),
                                    fontSize = 10.sp,
                                    letterSpacing = 1.6.sp,
                                    color = flux.muted,
                                )
                                Text(
                                    "اینستاگرام",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = flux.ink,
                                )
                            }
                            Box(
                                Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(flux.ink),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = InstagramIcon,
                                    contentDescription = null,
                                    tint = flux.bg,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(
                            "@aliem061",
                            fontFamily = com.aethergui.app.ui.fluxes.monoFamily(),
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                            fontSize = 28.sp,
                            color = flux.ink,
                            maxLines = 1,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.insta_page_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = flux.ink,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            stringResource(R.string.insta_page_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = flux.muted,
                        )
                        Spacer(Modifier.height(16.dp))
                        val rows = listOf(
                            "01" to stringResource(R.string.insta_chip_news),
                            "02" to stringResource(R.string.insta_chip_guides),
                            "03" to stringResource(R.string.insta_chip_support),
                        )
                        rows.forEachIndexed { index, (number, label) ->
                            if (index > 0) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(1.dp)
                                        .background(flux.hairline),
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 11.dp),
                            ) {
                                Text(
                                    number,
                                    fontFamily = com.aethergui.app.ui.fluxes.monoFamily(),
                                    fontSize = 12.sp,
                                    color = flux.muted,
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = flux.ink,
                                )
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        Button(
                            onClick = {
                                com.aethergui.app.ui.fluxes.FluxSounds
                                    .tap(view, settings.uiSounds)
                                onFollow()
                            },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = flux.ink,
                                contentColor = flux.bg,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                        ) {
                            Icon(
                                imageVector = InstagramIcon,
                                contentDescription = null,
                                modifier = Modifier.size(19.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(R.string.insta_follow),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                        ) {
                            Text(
                                stringResource(R.string.insta_later),
                                color = flux.muted,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * v1.1.5: the daily show counter for the Instagram page. One show is
 * counted per app entry, at most three per calendar day - the page comes
 * back with every fresh entry while today's count is under the cap, and a
 * new day key resets it at midnight local time. Nothing else is stored;
 * the old once-per-install seen flag is simply ignored.
 */
private object InstaPageRhythm {
    private const val DAILY_CAP = 3
    private const val KEY_DATE = "insta_shows_date"
    private const val KEY_COUNT = "insta_shows_count"

    /** True while today's counted shows are under the daily cap. */
    fun mayShowToday(prefs: SharedPreferences): Boolean = todayCount(prefs) < DAILY_CAP

    /** Counts one show for today. */
    fun countShow(prefs: SharedPreferences) {
        prefs.edit()
            .putString(KEY_DATE, todayKey())
            .putInt(KEY_COUNT, todayCount(prefs) + 1)
            .apply()
    }

    private fun todayCount(prefs: SharedPreferences): Int =
        if (prefs.getString(KEY_DATE, null) == todayKey()) prefs.getInt(KEY_COUNT, 0) else 0

    private fun todayKey(): String =
        java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
}
