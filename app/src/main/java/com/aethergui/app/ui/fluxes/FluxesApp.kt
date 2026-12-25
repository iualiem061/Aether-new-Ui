package com.aethergui.app.ui.fluxes

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.Countries
import com.aethergui.app.core.Profile
import com.aethergui.app.core.ProfileTester
import com.aethergui.app.core.ThemeMode
import com.aethergui.app.core.TrafficMode
import com.aethergui.app.core.methodLabel
import com.aethergui.app.ui.LocalVpnGate
import com.aethergui.app.ui.components.Flag
import com.aethergui.app.ui.screens.LogsScreen
import com.aethergui.app.ui.screens.ProfilesScreen
import com.aethergui.app.ui.screens.SettingsScreen
import com.aethergui.app.util.Format
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.max

/**
 * FLUXES × minimal slice: Home + floating pill nav + Servers wired to the
 * real ConnectionManager state, Activity/Settings in the same language.
 * The previous screens stay reachable (profile management, full settings,
 * logs) until this design passes on-device judgement; routing back is the
 * one call site in MainActivity.
 */
private enum class FluxTab(val label: String, val icon: ImageVector) {
    HOME("خانه", Icons.Rounded.Home),
    SERVERS("سرورها", Icons.Rounded.Dns),
    ACTIVITY("فعالیت", Icons.Rounded.ShowChart),
    SETTINGS("تنظیمات", Icons.Rounded.Settings),
}

private enum class FluxOverlay { PROFILES, FULL_SETTINGS, LOGS }

@Composable
fun FluxesApp() {
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    val state by ConnectionManager.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val vpnGate = LocalVpnGate.current
    var tab by rememberSaveable { mutableStateOf(FluxTab.HOME) }
    var overlay by rememberSaveable { mutableStateOf<FluxOverlay?>(null) }
    val snackbar = remember { SnackbarHostState() }

    // Connect/disconnect earcons follow the real state transitions.
    var previousState by remember { mutableStateOf(state) }
    LaunchedEffect(state) {
        if (state == ConnectionState.CONNECTED && previousState != ConnectionState.CONNECTED) {
            FluxSounds.connect(context, settings.uiSounds)
        } else if (state == ConnectionState.DISCONNECTED &&
            (previousState == ConnectionState.CONNECTED || previousState == ConnectionState.DISCONNECTING)
        ) {
            FluxSounds.disconnect(context, settings.uiSounds)
        }
        previousState = state
    }

    // Preserve the old shell's connect-on-open behaviour.
    var autoConnectDone by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (autoConnectDone) return@LaunchedEffect
        autoConnectDone = true
        if (settings.autoConnectOpen &&
            ConnectionManager.activeProfile() != null &&
            (state == ConnectionState.DISCONNECTED || state == ConnectionState.ERROR)
        ) {
            vpnGate { ConnectionManager.connect(context) }
        }
    }

    FluxesTheme(themeMode = settings.themeMode) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            val flux = LocalFlux.current
            Box(
                Modifier
                    .fillMaxSize()
                    .background(flux.bg)
                    .statusBarsPadding(),
            ) {
                if (overlay != null) {
                    BackHandler { overlay = null }
                    Column(Modifier.fillMaxSize()) {
                        OverlayHeader(
                            title = when (overlay) {
                                FluxOverlay.PROFILES -> "مدیریت کانفیگ‌ها"
                                FluxOverlay.FULL_SETTINGS -> "تنظیمات کامل"
                                FluxOverlay.LOGS -> "لاگ‌ها"
                                null -> ""
                            },
                            onBack = { overlay = null },
                        )
                        Box(Modifier.weight(1f)) {
                            when (overlay) {
                                FluxOverlay.PROFILES -> ProfilesScreen(snackbar = snackbar)
                                FluxOverlay.FULL_SETTINGS -> SettingsScreen(snackbar = snackbar)
                                FluxOverlay.LOGS -> LogsScreen()
                                null -> Unit
                            }
                        }
                    }
                } else {
                    AnimatedContent(
                        targetState = tab,
                        transitionSpec = {
                            val forward = targetState.ordinal > initialState.ordinal
                            val sign = if (forward) -1 else 1
                            (fadeIn(tween(220)) + slideInHorizontally(tween(280)) { it / 6 * sign }) togetherWith
                                (fadeOut(tween(140)) + slideOutHorizontally(tween(220)) { -it / 6 * sign })
                        },
                        label = "flux-tab",
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 104.dp),
                    ) { current ->
                        when (current) {
                            FluxTab.HOME -> FluxHome(onOpenServers = { tab = FluxTab.SERVERS })
                            FluxTab.SERVERS -> FluxServers(onManage = { overlay = FluxOverlay.PROFILES })
                            FluxTab.ACTIVITY -> FluxActivity(onOpenLogs = { overlay = FluxOverlay.LOGS })
                            FluxTab.SETTINGS -> FluxSettings(onFullSettings = { overlay = FluxOverlay.FULL_SETTINGS })
                        }
                    }
                    FluxNavBar(
                        current = tab,
                        connected = state == ConnectionState.CONNECTED,
                        onSelect = { tab = it },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                    )
                }
                SnackbarHost(
                    snackbar,
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 112.dp),
                )
            }
        }
    }
}

@Composable
private fun OverlayHeader(title: String, onBack: () -> Unit) {
    val flux = LocalFlux.current
    val view = LocalView.current
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(flux.surface)
                .border(1.dp, flux.hairline, CircleShape)
                .clickable {
                    FluxSounds.tap(view, settings.uiSounds)
                    onBack()
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.ChevronLeft, contentDescription = "بازگشت", tint = flux.ink, modifier = Modifier.graphicsLayer { scaleX = -1f })
        }
        Spacer(Modifier.width(12.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = flux.ink)
    }
}

@Composable
private fun FluxNavBar(
    current: FluxTab,
    connected: Boolean,
    onSelect: (FluxTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val flux = LocalFlux.current
    val view = LocalView.current
    val haptics = LocalHapticFeedback.current
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(flux.surface.copy(alpha = 0.94f))
            .border(1.dp, flux.hairline, RoundedCornerShape(50))
            .padding(6.dp),
    ) {
        val itemWidth = maxWidth / FluxTab.entries.size
        // RTL: first tab sits at the right edge, so the pill travels leftwards.
        val pillX by animateDpAsState(
            targetValue = itemWidth * (FluxTab.entries.size - 1 - current.ordinal),
            animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
            label = "nav-pill",
        )
        Box(
            Modifier
                .offset(x = pillX)
                .width(itemWidth)
                .height(58.dp)
                .clip(RoundedCornerShape(50))
                .background(flux.surface2),
        )
        Row(Modifier.fillMaxWidth()) {
            FluxTab.entries.forEach { tab ->
                val selected = tab == current
                val tint by animateColorAsState(
                    if (selected) flux.blue else flux.muted,
                    tween(220),
                    label = "nav-tint",
                )
                val iconScale by animateFloatAsState(
                    if (selected) 1.12f else 1f,
                    spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
                    label = "nav-icon",
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .width(itemWidth)
                        .height(58.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            FluxSounds.tap(view, settings.uiSounds)
                            if (settings.hapticFeedback) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            onSelect(tab)
                        },
                ) {
                    Box(contentAlignment = Alignment.TopEnd) {
                        Icon(
                            tab.icon,
                            contentDescription = tab.label,
                            tint = tint,
                            modifier = Modifier
                                .size(24.dp)
                                .graphicsLayer { scaleX = iconScale; scaleY = iconScale },
                        )
                        if (tab == FluxTab.HOME && connected) {
                            Box(
                                Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(flux.green),
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(tab.label, fontSize = 11.sp, color = tint, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

/* ---------- shared pieces ---------- */

@Composable
private fun MicroLabel(text: String, color: Color = LocalFlux.current.muted) {
    Text(
        text = text.uppercase(Locale.US),
        fontFamily = monoFamily(),
        fontSize = 10.sp,
        letterSpacing = 1.6.sp,
        color = color,
    )
}

@Composable
private fun FluxCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val flux = LocalFlux.current
    val view = LocalView.current
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    var base = modifier
        .clip(RoundedCornerShape(26.dp))
        .background(flux.surface)
        .border(1.dp, flux.hairline, RoundedCornerShape(26.dp))
    if (onClick != null) {
        base = base.clickable {
            FluxSounds.tap(view, settings.uiSounds)
            onClick()
        }
    }
    Column(base.padding(18.dp), content = content)
}


@Composable
private fun Chip(text: String, dot: Color? = null, filled: Boolean = false) {
    val flux = LocalFlux.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (filled) flux.green.copy(alpha = 0.16f) else flux.surface2)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        if (dot != null) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, fontSize = 12.sp, color = flux.ink, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun Segmented(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val flux = LocalFlux.current
    val view = LocalView.current
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    BoxWithConstraints(
        modifier
            .clip(RoundedCornerShape(50))
            .background(flux.surface2)
            .padding(4.dp),
    ) {
        val itemWidth = maxWidth / labels.size
        val pillX by animateDpAsState(
            targetValue = itemWidth * (labels.size - 1 - selected),
            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
            label = "segmented-pill",
        )
        Box(
            Modifier
                .offset(x = pillX)
                .width(itemWidth)
                .height(38.dp)
                .clip(RoundedCornerShape(50))
                .background(flux.surface)
                .border(1.dp, flux.hairline, RoundedCornerShape(50)),
        )
        Row(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { index, label ->
                Box(
                    Modifier
                        .width(itemWidth)
                        .height(38.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            FluxSounds.tap(view, settings.uiSounds)
                            onSelect(index)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        fontSize = 13.sp,
                        fontWeight = if (index == selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (index == selected) flux.ink else flux.muted,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun AnimatedSpeed(bytesPerSecond: Double, fontSize: Int = 34) {
    val flux = LocalFlux.current
    val formatted = Format.speed(bytesPerSecond)
    val unit = formatted.substringAfter(' ', "B/s")
    val animated by animateFloatAsState(
        targetValue = bytesPerSecond.toFloat(),
        animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessLow),
        label = "speed-number",
    )
    val number = Format.speed(animated.toDouble()).substringBefore(' ')
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            number,
            fontFamily = monoFamily(),
            fontWeight = FontWeight.Bold,
            fontSize = fontSize.sp,
            color = flux.ink,
            maxLines = 1,
        )
        Spacer(Modifier.width(5.dp))
        Text(unit, fontFamily = monoFamily(), fontSize = 13.sp, color = flux.muted, modifier = Modifier.padding(bottom = 5.dp))
    }
}

@Composable
private fun BarChart(values: List<Double>, color: Color, modifier: Modifier = Modifier, bars: Int = 18) {
    val flux = LocalFlux.current
    val tail = values.takeLast(bars)
    val padded = List(bars - tail.size) { 0.0 } + tail
    val peak = max(padded.maxOrNull() ?: 0.0, 1.0)
    Row(
        modifier.height(44.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        padded.forEachIndexed { index, value ->
            val fraction by animateFloatAsState(
                targetValue = (value / peak).toFloat().coerceIn(0.04f, 1f),
                animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                label = "bar-$index",
            )
            Box(
                Modifier
                    .weight(1f)
                    .height((44 * fraction).dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (index >= bars - 3 && value > 0) color else flux.muted.copy(alpha = 0.35f)),
            )
        }
    }
}

@Composable
private fun SignalBars(latencyMs: Long?) {
    val flux = LocalFlux.current
    val level = when {
        latencyMs == null -> 0
        latencyMs < 90 -> 4
        latencyMs < 160 -> 3
        latencyMs < 280 -> 2
        else -> 1
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        (1..4).forEach { i ->
            Box(
                Modifier
                    .width(4.dp)
                    .height((5 + i * 3.5).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (i <= level) flux.green else flux.muted.copy(alpha = 0.3f)),
            )
        }
    }
}

private fun Profile.countryCode(): String =
    exitLoc.ifBlank { psiphonRegion }.trim().uppercase(Locale.US)

private fun Profile.subtitle(): String {
    val host = peer.ifBlank { xrayAddress }.ifBlank { sni }
    return listOf(methodLabel, host).filter { it.isNotBlank() }.joinToString("  ·  ")
}

/* ---------- Home ---------- */

@Composable
private fun FluxHome(onOpenServers: () -> Unit) {
    val flux = LocalFlux.current
    val context = LocalContext.current
    val view = LocalView.current
    val haptics = LocalHapticFeedback.current
    val vpnGate = LocalVpnGate.current
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    val state by ConnectionManager.state.collectAsStateWithLifecycle()
    val ip by ConnectionManager.ipInfo.collectAsStateWithLifecycle()
    val latency by ConnectionManager.latencyMs.collectAsStateWithLifecycle()
    val speeds by ConnectionManager.stats.speeds.collectAsStateWithLifecycle()
    val session by ConnectionManager.stats.session.collectAsStateWithLifecycle()
    val profiles by ConnectionManager.profiles.profiles.collectAsStateWithLifecycle()
    val lastError by ConnectionManager.lastError.collectAsStateWithLifecycle()
    val active = profiles.firstOrNull { it.id == settings.activeProfileId }
    val connected = state == ConnectionState.CONNECTED
    val busy = state == ConnectionState.CONNECTING || state == ConnectionState.DISCONNECTING
    val latest = speeds.lastOrNull()

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(connected) {
        while (connected) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val sessionMillis = if (connected && session.startedAt > 0) now - session.startedAt else 0L

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(top = 10.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Wordmark row
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                "AETHER",
                fontFamily = groteskFamily(),
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                letterSpacing = 3.sp,
                color = flux.ink,
            )
            Spacer(Modifier.weight(1f))
            Chip("VPN CLIENT")
            Spacer(Modifier.width(8.dp))
            val darkNow = flux.dark
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(flux.surface)
                    .border(1.dp, flux.hairline, CircleShape)
                    .clickable {
                        FluxSounds.tap(view, settings.uiSounds)
                        ConnectionManager.settings.update {
                            it.copy(themeMode = if (darkNow) ThemeMode.LIGHT else ThemeMode.DARK)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (darkNow) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = "تم روشن/تیره",
                    tint = flux.ink,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        // Hero status card
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(34.dp))
                .background(flux.surface)
                .border(1.dp, flux.hairline, RoundedCornerShape(34.dp)),
        ) {
            // Soft blue field behind the blob, stronger while connected.
            val glowAlpha by animateFloatAsState(
                if (connected) 0.30f else 0.10f,
                tween(600),
                label = "hero-glow",
            )
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .offset(x = (-70).dp, y = (-90).dp)
                    .size(260.dp)
                    .clip(CircleShape)
                    .background(flux.blue.copy(alpha = glowAlpha)),
            )
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ShowChart, contentDescription = null, tint = flux.muted, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("وضعیت", fontSize = 13.sp, color = flux.muted, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    when (state) {
                        ConnectionState.CONNECTED -> Chip("در حال اجرا", dot = flux.green, filled = true)
                        ConnectionState.CONNECTING -> Chip("در حال اتصال", dot = flux.amber)
                        ConnectionState.DISCONNECTING -> Chip("در حال قطع", dot = flux.amber)
                        ConnectionState.ERROR -> Chip("خطا", dot = flux.red)
                        ConnectionState.DISCONNECTED -> Chip("غیرفعال", dot = flux.muted)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        MicroLabel("VPN STATUS")
                        Spacer(Modifier.height(4.dp))
                        AnimatedContent(
                            targetState = state,
                            transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(160)) },
                            label = "hero-status",
                        ) { current ->
                            Text(
                                when (current) {
                                    ConnectionState.CONNECTED -> "متصل"
                                    ConnectionState.CONNECTING -> "در حال اتصال…"
                                    ConnectionState.DISCONNECTING -> "در حال قطع…"
                                    ConnectionState.ERROR -> "اتصال ناموفق"
                                    ConnectionState.DISCONNECTED -> "متصل نیستی"
                                },
                                style = MaterialTheme.typography.displayLarge,
                                color = flux.ink,
                                maxLines = 2,
                            )
                        }
                        if (!connected && !busy) {
                            Text(
                                "برای اتصال، یک سرور انتخاب کن.",
                                fontSize = 13.sp,
                                color = flux.muted,
                            )
                        }
                    }
                    BlobButton(
                        state = state,
                        onClick = {
                            FluxSounds.tap(view, settings.uiSounds)
                            if (settings.hapticFeedback) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            when (state) {
                                ConnectionState.CONNECTED, ConnectionState.CONNECTING ->
                                    ConnectionManager.disconnect(context)
                                else -> vpnGate {
                                    ConnectionManager.connect(context, settings.defaultMode)
                                }
                            }
                        },
                    )
                }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BarChart(
                        values = speeds.map { it.rxPerSec + it.txPerSec },
                        color = flux.blue,
                        modifier = Modifier.weight(1f),
                        bars = 26,
                    )
                    Spacer(Modifier.width(12.dp))
                    Chip(Format.duration(sessionMillis), dot = if (connected) flux.green else flux.muted)
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val country = active?.countryCode().orEmpty()
                    Chip(
                        text = if (country.isNotBlank()) Countries.displayName(country) else "خودکار",
                        dot = flux.blue,
                    )
                    Chip(active?.methodLabel ?: "MASQUE", dot = flux.muted)
                    Chip(Format.speed(latest?.rxPerSec ?: 0.0))
                }
            }
        }

        if (state == ConnectionState.ERROR && !lastError.isNullOrBlank()) {
            FluxCard(Modifier.fillMaxWidth()) {
                MicroLabel("ERROR", color = flux.red)
                Spacer(Modifier.height(6.dp))
                Text(lastError.orEmpty(), fontSize = 13.sp, color = flux.ink)
            }
        }

        // Selected server row
        FluxCard(Modifier.fillMaxWidth(), onClick = onOpenServers) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Flag(
                    code = active?.countryCode().orEmpty(),
                    modifier = Modifier.size(50.dp).clip(CircleShape),
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        active?.name ?: "سرور پیش‌فرض",
                        style = MaterialTheme.typography.titleMedium,
                        color = flux.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        active?.subtitle()?.ifBlank { "MASQUE" } ?: "MASQUE",
                        fontFamily = monoFamily(),
                        fontSize = 12.sp,
                        color = flux.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                SignalBars(if (connected) latency else null)
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Rounded.ChevronLeft, contentDescription = null, tint = flux.muted)
            }
        }

        // Download / upload
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
            FluxCard(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ArrowDownward, contentDescription = null, tint = flux.blue, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("دانلود", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = flux.ink)
                }
                MicroLabel("DOWNLOAD")
                Spacer(Modifier.height(8.dp))
                AnimatedSpeed(latest?.rxPerSec ?: 0.0)
                Text("مجموع  ${Format.bytes(session.rx)}", fontSize = 12.sp, color = flux.muted)
                Spacer(Modifier.height(10.dp))
                BarChart(speeds.map { it.rxPerSec }, flux.blue, Modifier.fillMaxWidth())
            }
            FluxCard(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ArrowUpward, contentDescription = null, tint = flux.green, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("آپلود", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = flux.ink)
                }
                MicroLabel("UPLOAD")
                Spacer(Modifier.height(8.dp))
                AnimatedSpeed(latest?.txPerSec ?: 0.0)
                Text("مجموع  ${Format.bytes(session.tx)}", fontSize = 12.sp, color = flux.muted)
                Spacer(Modifier.height(10.dp))
                BarChart(speeds.map { it.txPerSec }, flux.green, Modifier.fillMaxWidth())
            }
        }

        // Location / ping
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
            FluxCard(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Place, contentDescription = null, tint = flux.muted, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("موقعیت", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = flux.ink)
                }
                MicroLabel("LOCATION")
                Spacer(Modifier.height(10.dp))
                val locCode = ip?.loc?.ifBlank { null } ?: active?.countryCode().orEmpty()
                Text(
                    if (locCode.isNotBlank()) Countries.displayName(locCode) else "—",
                    style = MaterialTheme.typography.headlineMedium,
                    color = flux.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOf(locCode, ip?.colo.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "پس از اتصال مشخص می‌شود" },
                    fontFamily = monoFamily(),
                    fontSize = 12.sp,
                    color = flux.muted,
                )
            }
            FluxCard(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Speed, contentDescription = null, tint = flux.muted, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("پینگ", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = flux.ink)
                }
                MicroLabel("PING")
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    val animatedPing by animateFloatAsState(
                        targetValue = (latency ?: 0L).toFloat(),
                        animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessLow),
                        label = "ping-number",
                    )
                    Text(
                        if (latency != null) animatedPing.toInt().toString() else "—",
                        fontFamily = monoFamily(),
                        fontWeight = FontWeight.Bold,
                        fontSize = 40.sp,
                        color = flux.ink,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("ms", fontFamily = monoFamily(), fontSize = 13.sp, color = flux.muted, modifier = Modifier.padding(bottom = 7.dp))
                }
                val ping = latency
                val quality = when {
                    ping == null -> "نامشخص"
                    ping < 90 -> "عالی"
                    ping < 160 -> "خوب"
                    ping < 280 -> "متوسط"
                    else -> "ضعیف"
                }
                Chip(quality, dot = if (ping != null && ping < 160) flux.green else flux.amber)
            }
        }

        // Connection rows
        FluxCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Shield, contentDescription = null, tint = flux.blue, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("آدرس IP", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = flux.ink)
                    MicroLabel("IP ADDRESS")
                }
                Text(
                    ip?.ip?.ifBlank { "—" } ?: "—",
                    fontFamily = monoFamily(),
                    fontSize = 14.sp,
                    color = flux.ink,
                )
            }
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(flux.hairline))
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, tint = flux.muted, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("حالت اتصال", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = flux.ink)
                    MicroLabel("MODE")
                }
            }
            Spacer(Modifier.height(10.dp))
            Segmented(
                labels = listOf("VPN", "SOCKS"),
                selected = if (settings.defaultMode == TrafficMode.VPN) 0 else 1,
                onSelect = { index ->
                    ConnectionManager.settings.update {
                        it.copy(defaultMode = if (index == 0) TrafficMode.VPN else TrafficMode.SOCKS)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun BlobButton(state: ConnectionState, onClick: () -> Unit) {
    val flux = LocalFlux.current
    val connected = state == ConnectionState.CONNECTED
    val busy = state == ConnectionState.CONNECTING || state == ConnectionState.DISCONNECTING
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // The blob morphs: rounder and calmer connected, squarer to invite a tap.
    val corner by animateFloatAsState(
        targetValue = if (connected) 46f else 34f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
        label = "blob-corner",
    )
    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.92f
            busy -> 0.97f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "blob-scale",
    )
    val bg by animateColorAsState(
        targetValue = when {
            connected -> flux.ink
            state == ConnectionState.ERROR -> flux.red
            else -> flux.blue
        },
        animationSpec = tween(450),
        label = "blob-bg",
    )
    val fg = if (connected) flux.bg else Color.White
    Box(
        Modifier
            .size(112.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                rotationZ = if (connected) 4f else -3f
            }
            .clip(RoundedCornerShape(percent = corner.toInt()))
            .background(bg)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        when {
            busy -> CircularProgressIndicator(color = fg, strokeWidth = 3.dp, modifier = Modifier.size(38.dp))
            connected -> Icon(Icons.Rounded.Stop, contentDescription = "قطع اتصال", tint = fg, modifier = Modifier.size(42.dp))
            else -> Icon(Icons.Rounded.PlayArrow, contentDescription = "اتصال", tint = fg, modifier = Modifier.size(48.dp))
        }
    }
}

/* ---------- Servers ---------- */

@Composable
private fun ScreenHeader(micro: String, title: String, subtitle: String, action: @Composable (() -> Unit)? = null) {
    val flux = LocalFlux.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            MicroLabel(micro)
            Text(title, style = MaterialTheme.typography.headlineLarge, color = flux.ink)
            Text(subtitle, fontSize = 13.sp, color = flux.muted)
        }
        action?.invoke()
    }
}

@Composable
private fun FluxServers(onManage: () -> Unit) {
    val flux = LocalFlux.current
    val context = LocalContext.current
    val view = LocalView.current
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    val state by ConnectionManager.state.collectAsStateWithLifecycle()
    val profiles by ConnectionManager.profiles.profiles.collectAsStateWithLifecycle()
    val health by ProfileTester.health.collectAsStateWithLifecycle()
    val liveLatency by ConnectionManager.latencyMs.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(0) } // 0 all, 1 favourites

    val visible = profiles
        .filter { filter == 0 || it.favorite }
        .filter {
            query.isBlank() ||
                it.name.contains(query, ignoreCase = true) ||
                it.methodLabel.contains(query, ignoreCase = true) ||
                it.countryCode().contains(query, ignoreCase = true)
        }
        .sortedWith(compareByDescending<Profile> { it.favorite }.thenBy { it.name.lowercase() })

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp)
            .padding(top = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenHeader("SELECT SERVER", "سرورها", "انتخاب سریع‌ترین اتصال") {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(flux.surface)
                    .border(1.dp, flux.hairline, CircleShape)
                    .clickable {
                        FluxSounds.tap(view, settings.uiSounds)
                        onManage()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Tune, contentDescription = "مدیریت کانفیگ‌ها", tint = flux.ink, modifier = Modifier.size(20.dp))
            }
        }

        // Search
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .background(flux.surface)
                .border(1.dp, flux.hairline, RoundedCornerShape(50))
                .padding(horizontal = 16.dp, vertical = 13.dp),
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = flux.muted, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text("جستجوی سرور یا پروتکل…", fontSize = 14.sp, color = flux.muted)
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 14.sp, color = flux.ink),
                    cursorBrush = SolidColor(flux.blue),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Segmented(
            labels = listOf("همه", "علاقه‌مندی‌ها"),
            selected = filter,
            onSelect = { filter = it },
            modifier = Modifier.fillMaxWidth(),
        )

        if (visible.isEmpty()) {
            FluxCard(Modifier.fillMaxWidth()) {
                Text(
                    if (profiles.isEmpty()) "هنوز سروری نیست" else "سروری پیدا نشد",
                    style = MaterialTheme.typography.titleMedium,
                    color = flux.ink,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (profiles.isEmpty()) {
                        "با اولین اتصال، سرور پیش‌فرض MASQUE ساخته می‌شود؛ برای افزودن یا وارد کردن کانفیگ، دکمه مدیریت بالای صفحه را بزن."
                    } else {
                        "جستجو یا فیلتر را تغییر بده."
                    },
                    fontSize = 13.sp,
                    color = flux.muted,
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(visible, key = { it.id }) { profile ->
                    val selected = profile.id == settings.activeProfileId
                    val latencyMs = if (selected && state == ConnectionState.CONNECTED) {
                        liveLatency ?: health[profile.id]?.latencyMs
                    } else {
                        health[profile.id]?.latencyMs
                    }
                    val borderColor by animateColorAsState(
                        if (selected) flux.blue else flux.hairline,
                        tween(260),
                        label = "server-border",
                    )
                    val rowBg by animateColorAsState(
                        if (selected) flux.blue.copy(alpha = if (flux.dark) 0.16f else 0.07f) else flux.surface,
                        tween(260),
                        label = "server-bg",
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(rowBg)
                            .border(1.dp, borderColor, RoundedCornerShape(24.dp))
                            .clickable {
                                FluxSounds.tap(view, settings.uiSounds)
                                if (state == ConnectionState.CONNECTED && !selected) {
                                    ConnectionManager.switchProfile(context, profile.id)
                                } else {
                                    ConnectionManager.setActiveProfile(profile.id)
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Flag(code = profile.countryCode(), modifier = Modifier.size(46.dp).clip(CircleShape))
                        Spacer(Modifier.width(13.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    profile.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = flux.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (profile.favorite) {
                                    Spacer(Modifier.width(6.dp))
                                    Icon(Icons.Rounded.Star, contentDescription = null, tint = flux.amber, modifier = Modifier.size(15.dp))
                                }
                            }
                            Text(
                                profile.subtitle().ifBlank { profile.methodLabel },
                                fontFamily = monoFamily(),
                                fontSize = 12.sp,
                                color = flux.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            SignalBars(latencyMs)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                latencyMs?.let { "$it ms" } ?: "— ms",
                                fontFamily = monoFamily(),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (latencyMs != null) flux.ink else flux.muted,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Box(
                            Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(if (selected) flux.blue else Color.Transparent)
                                .border(1.5.dp, if (selected) flux.blue else flux.hairline, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
            Text(
                "${visible.size} سرور",
                fontFamily = monoFamily(),
                fontSize = 12.sp,
                color = flux.muted,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
    }
}

/* ---------- Activity ---------- */

@Composable
private fun FluxActivity(onOpenLogs: () -> Unit) {
    val flux = LocalFlux.current
    val session by ConnectionManager.stats.session.collectAsStateWithLifecycle()
    val speeds by ConnectionManager.stats.speeds.collectAsStateWithLifecycle()
    val days by ConnectionManager.stats.days.collectAsStateWithLifecycle()
    val state by ConnectionManager.state.collectAsStateWithLifecycle()
    val today = days.lastOrNull()
    val week = days.takeLast(7)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(top = 10.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenHeader("ACTIVITY", "فعالیت", "مصرف و سرعت همین دستگاه")

        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
            FluxCard(Modifier.weight(1f)) {
                MicroLabel("SESSION")
                Spacer(Modifier.height(8.dp))
                Text(
                    Format.bytes(session.rx + session.tx),
                    fontFamily = monoFamily(),
                    fontWeight = FontWeight.Bold,
                    fontSize = 28.sp,
                    color = flux.ink,
                    maxLines = 1,
                )
                Text("جلسه فعلی", fontSize = 12.sp, color = flux.muted)
                Spacer(Modifier.height(8.dp))
                Chip(if (state == ConnectionState.CONNECTED) "در حال اجرا" else "غیرفعال", dot = if (state == ConnectionState.CONNECTED) flux.green else flux.muted)
            }
            FluxCard(Modifier.weight(1f)) {
                MicroLabel("TODAY")
                Spacer(Modifier.height(8.dp))
                Text(
                    Format.bytes((today?.rx ?: 0) + (today?.tx ?: 0)),
                    fontFamily = monoFamily(),
                    fontWeight = FontWeight.Bold,
                    fontSize = 28.sp,
                    color = flux.ink,
                    maxLines = 1,
                )
                Text("مصرف امروز", fontSize = 12.sp, color = flux.muted)
                Spacer(Modifier.height(8.dp))
                Chip("↓ ${Format.bytes(today?.rx ?: 0)}")
            }
        }

        FluxCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("سرعت لحظه‌ای", style = MaterialTheme.typography.titleMedium, color = flux.ink)
                    MicroLabel("LIVE SPEED")
                }
                AnimatedSpeed(speeds.lastOrNull()?.let { it.rxPerSec + it.txPerSec } ?: 0.0, fontSize = 24)
            }
            Spacer(Modifier.height(14.dp))
            BarChart(speeds.map { it.rxPerSec + it.txPerSec }, flux.blue, Modifier.fillMaxWidth(), bars = 28)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("اوج دانلود ${Format.speed(session.peakRx)}")
                Chip("اوج آپلود ${Format.speed(session.peakTx)}")
            }
        }

        FluxCard(Modifier.fillMaxWidth()) {
            Text("هفت روز اخیر", style = MaterialTheme.typography.titleMedium, color = flux.ink)
            MicroLabel("LAST 7 DAYS")
            Spacer(Modifier.height(16.dp))
            if (week.isEmpty()) {
                Text("هنوز داده‌ای ثبت نشده؛ بعد از اولین اتصال اینجا پر می‌شود.", fontSize = 13.sp, color = flux.muted)
            } else {
                BarChart(week.map { (it.rx + it.tx).toDouble() }, flux.ink, Modifier.fillMaxWidth(), bars = 7)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    week.forEach { day ->
                        Text(
                            day.day.takeLast(5),
                            fontFamily = monoFamily(),
                            fontSize = 10.sp,
                            color = flux.muted,
                        )
                    }
                }
            }
        }

        FluxCard(Modifier.fillMaxWidth(), onClick = onOpenLogs) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Rounded.Article, contentDescription = null, tint = flux.blue, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("لاگ اتصال", style = MaterialTheme.typography.titleMedium, color = flux.ink)
                    MicroLabel("CONNECTION LOG")
                }
                Icon(Icons.Rounded.ChevronLeft, contentDescription = null, tint = flux.muted)
            }
        }
    }
}

/* ---------- Settings ---------- */

@Composable
private fun FluxSettings(onFullSettings: () -> Unit) {
    val flux = LocalFlux.current
    val context = LocalContext.current
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    val versionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "—"
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(top = 10.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenHeader("SETTINGS", "تنظیمات", "ظاهر، صدا و رفتار اتصال")

        FluxCard(Modifier.fillMaxWidth()) {
            Text("تم", style = MaterialTheme.typography.titleMedium, color = flux.ink)
            MicroLabel("APPEARANCE")
            Spacer(Modifier.height(12.dp))
            Segmented(
                labels = listOf("سیستم", "روشن", "تیره"),
                selected = when (settings.themeMode) {
                    ThemeMode.SYSTEM -> 0
                    ThemeMode.LIGHT -> 1
                    ThemeMode.DARK -> 2
                },
                onSelect = { index ->
                    ConnectionManager.settings.update {
                        it.copy(
                            themeMode = when (index) {
                                1 -> ThemeMode.LIGHT
                                2 -> ThemeMode.DARK
                                else -> ThemeMode.SYSTEM
                            },
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            Text("روشن برای روز، تیره برای شب؛ روی «سیستم» با تم گوشی عوض می‌شود.", fontSize = 12.sp, color = flux.muted)
        }

        FluxCard(Modifier.fillMaxWidth()) {
            ToggleRow(
                title = "افکت صدای دکمه‌ها",
                micro = "INTERFACE SOUNDS",
                checked = settings.uiSounds,
                onChecked = { value -> ConnectionManager.settings.update { it.copy(uiSounds = value) } },
            )
            HairlineDivider()
            ToggleRow(
                title = "بازخورد لمسی",
                micro = "HAPTICS",
                checked = settings.hapticFeedback,
                onChecked = { value -> ConnectionManager.settings.update { it.copy(hapticFeedback = value) } },
            )
            HairlineDivider()
            ToggleRow(
                title = "اتصال مجدد خودکار",
                micro = "AUTO RECONNECT",
                checked = settings.autoReconnect,
                onChecked = { value -> ConnectionManager.settings.update { it.copy(autoReconnect = value) } },
            )
            HairlineDivider()
            ToggleRow(
                title = "اتصال هنگام باز شدن اپ",
                micro = "CONNECT ON OPEN",
                checked = settings.autoConnectOpen,
                onChecked = { value -> ConnectionManager.settings.update { it.copy(autoConnectOpen = value) } },
            )
            HairlineDivider()
            ToggleRow(
                title = "روشن ماندن صفحه هنگام اتصال",
                micro = "KEEP SCREEN ON",
                checked = settings.keepScreenOn,
                onChecked = { value -> ConnectionManager.settings.update { it.copy(keepScreenOn = value) } },
            )
        }

        FluxCard(Modifier.fillMaxWidth(), onClick = onFullSettings) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Tune, contentDescription = null, tint = flux.blue, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("همه تنظیمات", style = MaterialTheme.typography.titleMedium, color = flux.ink)
                    Text("پروتکل، DNS، حریم خصوصی و بقیه گزینه‌ها", fontSize = 12.sp, color = flux.muted)
                }
                Icon(Icons.Rounded.ChevronLeft, contentDescription = null, tint = flux.muted)
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        ) {
            Text("AETHER", fontFamily = groteskFamily(), fontWeight = FontWeight.Bold, letterSpacing = 2.sp, color = flux.muted)
            Spacer(Modifier.weight(1f))
            Text("v$versionName", fontFamily = monoFamily(), fontSize = 12.sp, color = flux.muted)
        }
    }
}

@Composable
private fun HairlineDivider() {
    val flux = LocalFlux.current
    Spacer(Modifier.height(6.dp))
    Box(Modifier.fillMaxWidth().height(1.dp).background(flux.hairline))
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun ToggleRow(title: String, micro: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    val flux = LocalFlux.current
    val view = LocalView.current
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = flux.ink)
            MicroLabel(micro)
        }
        Switch(
            checked = checked,
            onCheckedChange = { value ->
                FluxSounds.tap(view, settings.uiSounds)
                onChecked(value)
            },
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = flux.blue,
                uncheckedThumbColor = flux.surface,
                uncheckedTrackColor = flux.surface2,
                uncheckedBorderColor = flux.hairline,
            ),
        )
    }
}
