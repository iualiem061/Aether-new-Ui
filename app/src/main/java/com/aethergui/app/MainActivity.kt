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
                        // FLUXES slice: new shell; revert to AppRoot() to restore the old UI.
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

/**
 * v1.1.7, the page the user asked to feel «خلاقانه، حرفه‌ای، انیمیشن‌دار»:
 * the Instagram invite as a small cinematic moment, every beat riding the
 * ONE frame-capped clock (so it stays as light as everything else):
 *
 *  - a living conic border: a 2dp ring around the card slowly rotating
 *    through the four brand hues (one sweepGradient circle, rotated);
 *  - the hero band breathes with two soft white blooms drifting on coprime
 *    laps behind the coin;
 *  - the coin: a white coin with the glyph, wrapped in a ring whose alpha
 *    breathes, crossed by a slow specular sweep (the "glass shine");
 *  - the follow button carries the same gradient plus its own travelling
 *    light; the chips and texts still arrive one beat after another.
 *
 * Reduced motion freezes every lap exactly like the tide did; the texts,
 * the handle pill and the daily rhythm in [InstaPageRhythm] are untouched.
 */
@Composable
private fun InstagramFollowPage(
    onFollow: () -> Unit,
    onDismiss: () -> Unit,
) {
    val igColors = listOf(
        Color(0xFFF58529),
        Color(0xFFDD2A7B),
        Color(0xFF8134AF),
        Color(0xFF515BD4),
    )
    val igGradient = Brush.linearGradient(igColors)
    val scheme = MaterialTheme.colorScheme
    val reduced = rememberReducedMotion()
    val tier = rememberDeviceTier()

    // ONE capped clock drives every lap on this page (14s border spin, 11s
    // + 16s bloom drift, 3.2s coin breath, 2.6s shine sweep) - the same
    // lightness contract as every other ambient loop since v1.1.6.
    val ms = rememberCappedElapsed(fps = tier.ambientFps, active = !reduced)
    fun phase(lap: Long): Float = if (lap <= 0L || ms <= 0L) 0f else (ms % lap).toFloat() / lap
    val spin = phase(14_000L) * 360f
    val blobA = phase(11_000L)
    val blobB = phase(16_000L)
    val coinBreath = 0.5f - 0.5f * cos(phase(3_200L) * 2f * Math.PI.toFloat())
    val shine = phase(2_600L)

    Dialog(onDismissRequest = onDismiss) {
        // The living border: the rotating conic sweep, a 2dp gap ahead of
        // the card's own surface, so only the rim carries the light.
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(32.dp))
                .drawBehind {
                    rotate(spin) {
                        drawCircle(
                            brush = Brush.sweepGradient(igColors + igColors.first()),
                            radius = size.width * 1.6f,
                            center = center,
                        )
                    }
                }
                .padding(2.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(30.dp),
                color = scheme.surfaceContainerLow,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .softAppear(rise = 14.dp),
                ) {
                    // The hero: the brand band with two soft white blooms
                    // drifting behind the coin - depth, not decoration.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                            .background(igGradient)
                            .drawBehind {
                                val ax = center.x + sin(blobA * 2f * Math.PI.toFloat()) * size.width * 0.30f
                                val by = center.y + cos(blobA * 2f * Math.PI.toFloat()) * size.height * 0.22f
                                val bx = center.x + sin(blobB * 2f * Math.PI.toFloat() + 1.7f) * size.width * 0.34f
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        listOf(Color.White.copy(alpha = 0.22f), Color.Transparent),
                                        center = Offset(ax, by),
                                        radius = size.width * 0.42f,
                                    ),
                                    radius = size.width * 0.42f,
                                    center = Offset(ax, by),
                                )
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        listOf(Color.White.copy(alpha = 0.16f), Color.Transparent),
                                        center = Offset(bx, center.y * 0.8f),
                                        radius = size.width * 0.5f,
                                    ),
                                    radius = size.width * 0.5f,
                                    center = Offset(bx, center.y * 0.8f),
                                )
                            }
                            .padding(vertical = 26.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            // The coin: breathing ring + a slow glass shine,
                            // everything clipped to the circle.
                            Box(
                                modifier = Modifier
                                    .size(92.dp)
                                    .clip(CircleShape)
                                    .drawBehind {
                                        drawCircle(
                                            color = Color.White.copy(alpha = 0.24f + 0.16f * coinBreath),
                                            style = Stroke(width = 2.5.dp.toPx()),
                                        )
                                        rotate(28f) {
                                            val bandW = size.width * 0.34f
                                            drawRect(
                                                brush = Brush.linearGradient(
                                                    listOf(
                                                        Color.Transparent,
                                                        Color.White.copy(alpha = 0.40f),
                                                        Color.Transparent,
                                                    ),
                                                    start = Offset(size.width * (shine * 2.6f - 0.8f), 0f),
                                                    end = Offset(size.width * (shine * 2.6f - 0.8f) + bandW, 0f),
                                                ),
                                                topLeft = Offset(0f, -size.height * 0.5f),
                                                size = Size(bandW, size.height * 2f),
                                            )
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(74.dp)
                                        .clip(CircleShape)
                                        .background(Color.White),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = InstagramIcon,
                                        contentDescription = null,
                                        tint = Color(0xFFDD2A7B),
                                        modifier = Modifier.size(40.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White.copy(alpha = 0.20f))
                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AlternateEmail,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp),
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "aliem061",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                    fontFamily = FontFamily(Font(R.font.jetbrains_mono)),
                                )
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.insta_page_title),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = scheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 20.dp, start = 22.dp, end = 22.dp)
                            .softAppear(delayMillis = 90, rise = 8.dp),
                    )
                    Text(
                        text = stringResource(R.string.insta_page_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 7.dp, start = 22.dp, end = 22.dp)
                            .softAppear(delayMillis = 150, rise = 8.dp),
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .padding(top = 16.dp)
                            .softAppear(delayMillis = 210, rise = 8.dp),
                    ) {
                        InstaChip(
                            icon = Icons.Rounded.Newspaper,
                            label = stringResource(R.string.insta_chip_news),
                            modifier = Modifier.weight(1f),
                        )
                        InstaChip(
                            icon = Icons.Rounded.School,
                            label = stringResource(R.string.insta_chip_guides),
                            modifier = Modifier.weight(1f),
                        )
                        InstaChip(
                            icon = Icons.Rounded.SupportAgent,
                            label = stringResource(R.string.insta_chip_support),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    // The follow button: the gradient plus its own travelling
                    // light, pressed softly like everything else in the app.
                    val followInteraction = remember { MutableInteractionSource() }
                    Button(
                        onClick = onFollow,
                        shape = RoundedCornerShape(26.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Transparent,
                            contentColor = Color.White,
                        ),
                        interactionSource = followInteraction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .padding(top = 20.dp)
                            .height(52.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .drawBehind {
                                drawRoundRect(
                                    brush = igGradient,
                                    cornerRadius = CornerRadius(26.dp.toPx()),
                                )
                                rotate(22f) {
                                    val bandW = size.width * 0.30f
                                    val x = size.width * (shine * 3.2f - 1.1f)
                                    drawRect(
                                        brush = Brush.linearGradient(
                                            listOf(
                                                Color.Transparent,
                                                Color.White.copy(alpha = 0.30f),
                                                Color.Transparent,
                                            ),
                                            start = Offset(x, 0f),
                                            end = Offset(x + bandW, 0f),
                                        ),
                                        topLeft = Offset(0f, -size.height * 0.6f),
                                        size = Size(bandW, size.height * 2.2f),
                                    )
                                }
                            }
                            .softPressed(followInteraction)
                            .softAppear(delayMillis = 280, rise = 8.dp),
                    ) {
                        Icon(
                            imageVector = InstagramIcon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(text = stringResource(R.string.insta_follow))
                    }
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.softAppear(delayMillis = 340, rise = 6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.insta_later),
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
}

/** One honest chip in the invite row: icon + label on a quiet container. */
@Composable
private fun InstaChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 6.dp, vertical = 9.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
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
