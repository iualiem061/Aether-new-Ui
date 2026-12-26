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
import android.content.Intent
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Build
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.core.ConfigWorkshop
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.Countries
import com.aethergui.app.core.Profile
import com.aethergui.app.core.PanelClient
import com.aethergui.app.core.ProfileTester
import com.aethergui.app.core.SniPresets
import com.aethergui.app.core.SniProbe
import com.aethergui.app.core.SpeedTest
import com.aethergui.app.core.Subscriptions
import com.aethergui.app.core.ThemeMode
import com.aethergui.app.core.TrafficMode
import com.aethergui.app.core.methodLabel
import com.aethergui.app.ui.LocalVpnGate
import com.aethergui.app.ui.components.Flag
import com.aethergui.app.ui.screens.LogsScreen
import com.aethergui.app.ui.screens.ProfilesScreen
import com.aethergui.app.ui.screens.SettingsScreen
import com.aethergui.app.util.Format
import com.aethergui.app.util.Qr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.max
import androidx.compose.ui.unit.IntOffset

/**
 * FLUXES × minimal slice: Home + floating pill nav + Servers wired to the
 * real ConnectionManager state, Activity/Settings in the same language.
 * The previous screens stay reachable (profile management, full settings,
 * logs) until this design passes on-device judgement; routing back is the
 * one call site in MainActivity.
 */
internal enum class FluxTab(val label: String, val icon: ImageVector) {
    HOME("خانه", Icons.Rounded.Home),
    SERVERS("سرورها", Icons.Rounded.Dns),
    TOOLS("ابزار", Icons.Rounded.Build),
    SETTINGS("تنظیمات", Icons.Rounded.Settings),
}

/** Tolerant saved-tab restore: preview-1 saved ACTIVITY (now TOOLS). */
internal fun fluxTabFromName(name: String): FluxTab =
    runCatching { FluxTab.valueOf(name) }
        .getOrElse { if (name == "ACTIVITY") FluxTab.TOOLS else FluxTab.HOME }

private enum class FluxOverlay { PROFILES, FULL_SETTINGS, LOGS, IMPORT, BUILDER, PANEL, SNI, ACTIVITY, SPEED }

@Composable
fun FluxesApp() {
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    val state by ConnectionManager.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val vpnGate = LocalVpnGate.current
    // Save tab/overlay by NAME with a tolerant restore: preview-1 saved a
    // FluxTab.ACTIVITY that no longer exists in preview-2 (renamed TOOLS),
    // and default enum deserialization of stale saved state can throw on
    // restore. Unknown names fall back instead of crashing the launch.
    var tab by rememberSaveable<FluxTab>(
        key = "flux-tab-v2",
        stateSaver = Saver<FluxTab, String>(
            save = { it.name },
            restore = { name -> fluxTabFromName(name) },
        ),
    ) { mutableStateOf(FluxTab.HOME) }
    var overlay by rememberSaveable<FluxOverlay?>(
        key = "flux-overlay-v2",
        stateSaver = Saver<FluxOverlay?, String>(
            save = { it?.name ?: "" },
            restore = { name -> runCatching { FluxOverlay.valueOf(name) }.getOrNull() },
        ),
    ) { mutableStateOf<FluxOverlay?>(null) }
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

    // MainActivity already wraps FluxesTheme; a second nested theme here
    // doubled the color animations and scheme/typography rebuilds on the
    // first frame.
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
                                FluxOverlay.IMPORT -> "وارد کردن کانفیگ"
                                FluxOverlay.BUILDER -> "ساخت کانفیگ MASQUE"
                                FluxOverlay.PANEL -> "صدور با پنل"
                                FluxOverlay.SNI -> "جعل SNI"
                                FluxOverlay.ACTIVITY -> "فعالیت"
                                FluxOverlay.SPEED -> "تست سرعت"
                                null -> ""
                            },
                            onBack = { overlay = null },
                        )
                        Box(Modifier.weight(1f)) {
                            when (overlay) {
                                FluxOverlay.PROFILES -> ProfilesScreen(snackbar = snackbar, embedded = true)
                                FluxOverlay.FULL_SETTINGS -> SettingsScreen(snackbar = snackbar, embedded = true)
                                FluxOverlay.LOGS -> LogsScreen(embedded = true)
                                FluxOverlay.IMPORT -> FluxImport()
                                FluxOverlay.BUILDER -> FluxMasqueBuilder()
                                FluxOverlay.PANEL -> FluxPanelIssue()
                                FluxOverlay.SNI -> FluxSniLab()
                                FluxOverlay.ACTIVITY -> FluxActivity(onOpenLogs = { overlay = FluxOverlay.LOGS }, embedded = true)
                                FluxOverlay.SPEED -> FluxSpeedTest()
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
                            FluxTab.SERVERS -> FluxServers(
                                onManage = { overlay = FluxOverlay.PROFILES },
                                onImport = { overlay = FluxOverlay.IMPORT },
                            )
                            FluxTab.TOOLS -> FluxTools(onOpen = { overlay = it })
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
    // New navigation in the approved board language: a slim floating pill,
    // hairline border, icon over micro-label, selected tab in blue on a soft
    // blue wash that glides between tabs. Modifier.offset is layout-direction
    // aware and the pill starts at the start edge (right in RTL), so travel
    // is ordinal * itemWidth — the old (size-1-ordinal) math parked the
    // indicator on Settings while Home was selected.
    val flux = LocalFlux.current
    val view = LocalView.current
    val haptics = LocalHapticFeedback.current
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    val layoutDirection = LocalLayoutDirection.current
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(flux.surface)
            .border(1.dp, flux.hairline, RoundedCornerShape(50))
            .padding(horizontal = 6.dp, vertical = 5.dp),
    ) {
        val itemWidth = maxWidth / FluxTab.entries.size
        val pillX by animateDpAsState(
            targetValue = itemWidth * current.ordinal,
            animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
            label = "nav-pill",
        )
        Box(
            Modifier
                .offset { IntOffset(if (layoutDirection == LayoutDirection.Rtl) -pillX.roundToPx() else pillX.roundToPx(), 0) }
                .width(itemWidth)
                .height(52.dp)
                .clip(RoundedCornerShape(50))
                .background(flux.blue.copy(alpha = if (flux.dark) 0.20f else 0.10f)),
        )
        Row(Modifier.fillMaxWidth()) {
            FluxTab.entries.forEach { tab ->
                val selected = tab == current
                val tint by animateColorAsState(
                    if (selected) flux.blue else flux.muted,
                    tween(200),
                    label = "nav-tint",
                )
                val iconScale by animateFloatAsState(
                    if (selected) 1.10f else 1f,
                    spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
                    label = "nav-icon",
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .width(itemWidth)
                        .height(52.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            if (!selected) FluxSounds.tab(view, settings.uiSounds)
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
                                .size(22.dp)
                                .graphicsLayer { scaleX = iconScale; scaleY = iconScale },
                        )
                        if (tab == FluxTab.HOME && connected) {
                            Box(
                                Modifier
                                    .offset(x = 3.dp, y = (-2).dp)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(flux.green)
                                    .border(1.5.dp, flux.surface, CircleShape),
                            )
                        }
                    }
                    Spacer(Modifier.height(1.dp))
                    Text(
                        tab.label,
                        fontSize = 11.sp,
                        color = tint,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                    )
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
        .clip(RoundedCornerShape(24.dp))
        .background(flux.surface)
        .border(1.dp, flux.hairline, RoundedCornerShape(24.dp))
    if (onClick != null) {
        base = base.clickable {
            FluxSounds.tap(view, settings.uiSounds)
            onClick()
        }
    }
    Column(base.padding(16.dp), content = content)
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
    val layoutDirection = LocalLayoutDirection.current
    BoxWithConstraints(
        modifier
            .clip(RoundedCornerShape(50))
            .background(flux.surface2)
            .padding(4.dp),
    ) {
        val itemWidth = maxWidth / labels.size
        val pillX by animateDpAsState(
            targetValue = itemWidth * selected,
            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
            label = "segmented-pill",
        )
        Box(
            Modifier
                .offset { IntOffset(if (layoutDirection == LayoutDirection.Rtl) -pillX.roundToPx() else pillX.roundToPx(), 0) }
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
    val animated by animateFloatAsState(
        targetValue = bytesPerSecond.toFloat(),
        animationSpec = tween(350),
        label = "speed-number",
    )
    val formattedAnimated = Format.speed(animated.toDouble())
    val number = formattedAnimated.substringBefore(' ')
    val unit = formattedAnimated.substringAfter(' ', "B/s")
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

/**
 * Text that shrinks to fit its card instead of truncating: measures the
 * string at the largest size and steps down until it fits the available
 * width (never below [minFontSize], where wrapping takes over). This is the
 * adaptive sizing the on-device screenshot asked for — "United States"
 * must never render as "United St...".
 */
@Composable
private fun AutoFitText(
    text: String,
    maxFontSize: Int,
    minFontSize: Int,
    color: Color,
    modifier: Modifier = Modifier,
    fontFamily: FontFamily? = null,
    fontWeight: FontWeight = FontWeight.Normal,
    maxLines: Int = 1,
) {
    // NOTE: this must NOT be built on BoxWithConstraints/SubcomposeLayout.
    // Home and Activity place AutoFitText inside Modifier.height(
    // IntrinsicSize.Max) rows, and Compose throws IllegalStateException
    // ("Asking for intrinsic measurements of SubcomposeLayout layouts is
    // not supported") the moment the row queries intrinsic height through
    // a BoxWithConstraints — that was the preview-fluxes-2 launch crash
    // ("Aether keeps stopping" before any tap). A plain Text supports
    // intrinsic measurement; we learn the real width from onSizeChanged
    // and cache the fitted size so the 1Hz speed tick does not re-measure.
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    var widthPx by remember { mutableIntStateOf(0) }
    val size = remember(text, widthPx, maxFontSize, minFontSize, fontFamily, fontWeight, maxLines, density.fontScale) {
        if (widthPx <= 0) {
            maxFontSize
        } else {
            var candidate = maxFontSize
            while (candidate > minFontSize) {
                val layout = measurer.measure(
                    text = text,
                    style = TextStyle(
                        fontSize = candidate.sp,
                        fontFamily = fontFamily,
                        fontWeight = fontWeight,
                    ),
                    maxLines = maxLines,
                    constraints = Constraints(maxWidth = widthPx),
                )
                if (!layout.hasVisualOverflow) break
                candidate -= 2
            }
            candidate
        }
    }
    Text(
        text = text,
        fontSize = size.sp,
        lineHeight = (size * 1.25f).sp,
        fontFamily = fontFamily,
        fontWeight = fontWeight,
        color = color,
        maxLines = maxLines,
        softWrap = true,
        modifier = modifier.onSizeChanged { widthPx = it.width },
    )
}

/**
 * Monochrome bar chart on a single Canvas. The old version ran one spring
 * animation state per bar (26 + 18 + 18 concurrent animations on Home),
 * which kept the whole screen recomposing; drawing is now one cheap pass
 * per data update.
 */
@Composable
private fun BarChart(values: List<Double>, color: Color, modifier: Modifier = Modifier, bars: Int = 18) {
    val flux = LocalFlux.current
    val tail = values.takeLast(bars)
    val padded = List(bars - tail.size) { 0.0 } + tail
    val peak = max(padded.maxOrNull() ?: 0.0, 1.0)
    val dim = flux.muted.copy(alpha = 0.35f)
    Canvas(modifier.height(44.dp)) {
        val gap = 3.dp.toPx()
        val barWidth = ((size.width - gap * (bars - 1)) / bars).coerceAtLeast(0f)
        padded.forEachIndexed { index, value ->
            val fraction = ((value.takeIf { it.isFinite() } ?: 0.0) / peak).toFloat().coerceIn(0.10f, 1f)
            val barHeight = size.height * fraction
            // RTL: newest bar at the start (right) edge.
            val x = size.width - (index + 1) * barWidth - index * gap
            drawRoundRect(
                color = if (index >= bars - 3 && value > 0) color else dim,
                topLeft = Offset(x, size.height - barHeight),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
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
    return listOf(countryCode(), methodLabel, host).filter { it.isNotBlank() }.joinToString("  ·  ")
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

    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(connected) {
        while (connected) {
            now = SystemClock.elapsedRealtime()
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
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val country = active?.countryCode().orEmpty()
                    Chip(
                        text = if (country.isNotBlank()) Countries.displayNameFa(country) else "خودکار",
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
                        maxLines = 2,
                        softWrap = true,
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

        // Download / upload — equal-height cards that grow with their text.
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
        ) {
            FluxCard(Modifier.weight(1f).fillMaxHeight()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ArrowDownward, contentDescription = null, tint = flux.blue, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("دانلود", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = flux.ink)
                }
                MicroLabel("DOWNLOAD")
                Spacer(Modifier.height(8.dp))
                AnimatedSpeed(latest?.rxPerSec ?: 0.0)
                Text("مجموع  ${Format.bytes(session.rx)} · اوج ${Format.speed(session.peakRx)}", fontSize = 12.sp, color = flux.muted, softWrap = true)
                Spacer(Modifier.height(10.dp))
                BarChart(speeds.map { it.rxPerSec }, flux.blue, Modifier.fillMaxWidth())
            }
            FluxCard(Modifier.weight(1f).fillMaxHeight()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ArrowUpward, contentDescription = null, tint = flux.green, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("آپلود", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = flux.ink)
                }
                MicroLabel("UPLOAD")
                Spacer(Modifier.height(8.dp))
                AnimatedSpeed(latest?.txPerSec ?: 0.0)
                Text("مجموع  ${Format.bytes(session.tx)} · اوج ${Format.speed(session.peakTx)}", fontSize = 12.sp, color = flux.muted, softWrap = true)
                Spacer(Modifier.height(10.dp))
                BarChart(speeds.map { it.txPerSec }, flux.green, Modifier.fillMaxWidth())
            }
        }

        // Location / ping — equal-height cards that grow with their text.
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
        ) {
            FluxCard(Modifier.weight(1f).fillMaxHeight()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Place, contentDescription = null, tint = flux.muted, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("موقعیت", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = flux.ink)
                }
                MicroLabel("LOCATION")
                Spacer(Modifier.height(10.dp))
                val locCode = ip?.loc?.ifBlank { null } ?: active?.countryCode().orEmpty()
                AutoFitText(
                    text = if (locCode.isNotBlank()) Countries.displayNameFa(locCode) else "—",
                    maxFontSize = 26,
                    minFontSize = 15,
                    color = flux.ink,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    listOf(locCode, ip?.colo.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "پس از اتصال مشخص می‌شود" },
                    fontFamily = monoFamily(),
                    fontSize = 12.sp,
                    color = flux.muted,
                )
            }
            FluxCard(Modifier.weight(1f).fillMaxHeight()) {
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
                        fontSize = if (latency != null) 40.sp else 30.sp,
                        color = if (latency != null) flux.ink else flux.muted,
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("ms", fontFamily = monoFamily(), fontSize = 13.sp, color = flux.muted, modifier = Modifier.padding(bottom = 7.dp))
                }
                val ping = latency
                val quality = when {
                    ping == null && connected -> "در حال سنجش"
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
                AutoFitText(
                    text = ip?.ip?.ifBlank { "—" } ?: "—",
                    maxFontSize = 15,
                    minFontSize = 11,
                    color = flux.ink,
                    fontFamily = monoFamily(),
                    maxLines = 1,
                    modifier = Modifier.weight(1f, fill = false),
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
private fun FluxServers(onManage: () -> Unit, onImport: () -> Unit) {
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

    val visible = remember(profiles, query, filter) { profiles
        .filter { filter == 0 || it.favorite }
        .filter {
            query.isBlank() ||
                it.name.contains(query, ignoreCase = true) ||
                it.methodLabel.contains(query, ignoreCase = true) ||
                it.countryCode().contains(query, ignoreCase = true)
        }
        .sortedWith(compareByDescending<Profile> { it.favorite }.thenBy { it.name.lowercase() }) }

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp)
            .padding(top = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenHeader("SELECT SERVER", "سرورها", "انتخاب سریع‌ترین اتصال") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(flux.ink)
                    .clickable { FluxSounds.tap(view, settings.uiSounds); onImport() },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Add, contentDescription = "وارد کردن کانفیگ", tint = flux.bg, modifier = Modifier.size(22.dp)) }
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
                                    maxLines = 2,
                                    softWrap = true,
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
                        Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(64.dp)) {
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
private fun FluxActivity(onOpenLogs: () -> Unit, embedded: Boolean = false) {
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
        if (!embedded) ScreenHeader("ACTIVITY", "فعالیت", "مصرف و سرعت همین دستگاه")

        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
        ) {
            FluxCard(Modifier.weight(1f).fillMaxHeight()) {
                MicroLabel("SESSION")
                Spacer(Modifier.height(8.dp))
                AutoFitText(
                    text = Format.bytes(session.rx + session.tx),
                    maxFontSize = 28,
                    minFontSize = 16,
                    color = flux.ink,
                    fontFamily = monoFamily(),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("جلسه فعلی", fontSize = 12.sp, color = flux.muted)
                Spacer(Modifier.height(8.dp))
                Chip(if (state == ConnectionState.CONNECTED) "در حال اجرا" else "غیرفعال", dot = if (state == ConnectionState.CONNECTED) flux.green else flux.muted)
            }
            FluxCard(Modifier.weight(1f).fillMaxHeight()) {
                MicroLabel("TODAY")
                Spacer(Modifier.height(8.dp))
                AutoFitText(
                    text = Format.bytes((today?.rx ?: 0) + (today?.tx ?: 0)),
                    maxFontSize = 28,
                    minFontSize = 16,
                    color = flux.ink,
                    fontFamily = monoFamily(),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth(),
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                previewSound = true,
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

        FluxCard(Modifier.fillMaxWidth(), onClick = onFullSettings) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("درباره و اینستاگرام", style = MaterialTheme.typography.titleMedium, color = flux.ink)
                    Text("@aliem061 · اخبار، آموزش و پشتیبانی", fontFamily = monoFamily(), fontSize = 12.sp, color = flux.muted)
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
private fun ToggleRow(title: String, micro: String, checked: Boolean, previewSound: Boolean = false, onChecked: (Boolean) -> Unit) {
    val flux = LocalFlux.current
    val view = LocalView.current
    val context = LocalContext.current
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
                if (previewSound && value) FluxSounds.connect(context, true)
                else FluxSounds.tap(view, settings.uiSounds)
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

/* ---------- Tools (board tab) ---------- */

@Composable
private fun FluxTools(onOpen: (FluxOverlay) -> Unit) {
    val flux = LocalFlux.current
    val state by ConnectionManager.state.collectAsStateWithLifecycle()
    val session by ConnectionManager.stats.session.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp).padding(top = 10.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenHeader("TOOLS", "ابزار", "ساخت، وارد کردن و آزمایش اتصال")
        FluxCard(Modifier.fillMaxWidth()) {
            MicroLabel("SESSION")
            Spacer(Modifier.height(6.dp))
            AutoFitText(
                Format.bytes(session.rx + session.tx), 30, 18, flux.ink,
                fontFamily = monoFamily(), fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                if (state == ConnectionState.CONNECTED) "جلسه فعلی در حال اجراست" else "مصرف جلسه فعلی",
                fontSize = 12.sp, color = flux.muted,
            )
        }
        ToolRow("ساخت کانفیگ MASQUE", "CONFIG WORKSHOP", "برای v2rayNG، Hiddify، Clash و بقیه") { onOpen(FluxOverlay.BUILDER) }
        ToolRow("وارد کردن اشتراک یا کانفیگ", "SUBSCRIPTIONS", "لینک اشتراک، base64 یا لینک‌های vless/trojan/vmess/ss") { onOpen(FluxOverlay.IMPORT) }
        ToolRow("جعل SNI", "SNI SPOOFING", "ماسک، fragment+ECH و تست زنده SNI") { onOpen(FluxOverlay.SNI) }
        ToolRow("صدور با محدودیت از پنل", "PANEL ISSUE", "Marzban و 3x-ui با حجم، مدت و سقف دستگاه واقعی") { onOpen(FluxOverlay.PANEL) }
        ToolRow("تست سرعت", "SPEED TEST", "پینگ، دانلود و آپلود از مسیر فعلی") { onOpen(FluxOverlay.SPEED) }
        ToolRow("فعالیت و مصرف", "ACTIVITY", "جلسه، امروز و هفت روز اخیر") { onOpen(FluxOverlay.ACTIVITY) }
        ToolRow("لاگ اتصال", "CONNECTION LOG", "رویدادهای موتور و خطاها") { onOpen(FluxOverlay.LOGS) }
        ToolRow("همه تنظیمات", "SETTINGS", "پروتکل، DNS، حریم خصوصی و بقیه گزینه‌ها") { onOpen(FluxOverlay.FULL_SETTINGS) }
        Text(
            "رتبه پیشنهادی اتصال: MASQUE بدون خروج اجباری سریع‌ترین شروع را دارد؛ اگر UDP بسته بود MASQUE روی h2+fragment، برای خروج خارجی GOOL هلند و بعد MASQUE از آلمان، و در خط خیلی بسته Psiphon ترکیه. نتیجه واقعی به خط تو بستگی دارد.",
            fontSize = 12.sp, color = flux.muted,
        )
    }
}

@Composable
private fun ToolRow(title: String, micro: String, subtitle: String, onClick: () -> Unit) {
    val flux = LocalFlux.current
    FluxCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = flux.ink)
                MicroLabel(micro)
                Text(subtitle, fontSize = 12.sp, color = flux.muted)
            }
            Icon(Icons.Rounded.ChevronLeft, contentDescription = null, tint = flux.muted)
        }
    }
}

@Composable
private fun FluxTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "",
    singleLine: Boolean = true,
    password: Boolean = false,
    minLines: Int = 1,
) {
    val flux = LocalFlux.current
    Column {
        MicroLabel(label)
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(flux.surface2).border(1.dp, flux.hairline, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            if (value.isEmpty() && placeholder.isNotEmpty()) {
                Text(placeholder, fontSize = 13.sp, color = flux.muted)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                minLines = minLines,
                visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                textStyle = TextStyle(fontSize = 14.sp, color = flux.ink, fontFamily = monoFamily()),
                cursorBrush = SolidColor(flux.blue),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun FluxButton(text: String, enabled: Boolean = true, primary: Boolean = true, onClick: () -> Unit) {
    val flux = LocalFlux.current
    val view = LocalView.current
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (primary && enabled) flux.ink else flux.surface2)
            .border(1.dp, flux.hairline, RoundedCornerShape(50))
            .clickable(enabled = enabled) { FluxSounds.tap(view, settings.uiSounds); onClick() }
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            color = if (primary && enabled) flux.bg else flux.muted,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceChips(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    val flux = LocalFlux.current
    Column {
        MicroLabel(label)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, text) ->
                val active = value == selected
                Box(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(if (active) flux.blue.copy(alpha = if (flux.dark) 0.22f else 0.12f) else flux.surface2)
                        .border(1.dp, if (active) flux.blue else flux.hairline, RoundedCornerShape(50))
                        .clickable { onSelect(value) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(text, fontSize = 12.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal, color = if (active) flux.blue else flux.ink)
                }
            }
        }
    }
}

@Composable
private fun OutputActions(output: String, fileName: String, onMessage: (String) -> Unit) {
    val flux = LocalFlux.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showQr by remember(output) { mutableStateOf(false) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(output) }
            }.isSuccess
            onMessage(if (ok) "فایل ذخیره شد." else "ذخیره فایل ناموفق بود.")
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FluxButton("کپی") { clipboard.setText(AnnotatedString(output)); onMessage("کپی شد؛ مراقب کلید خصوصی باش.") }
            FluxButton("اشتراک‌گذاری", primary = false) {
                runCatching {
                    context.startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, output),
                            "اشتراک‌گذاری کانفیگ",
                        ),
                    )
                }
            }
            if (output.length <= 1800) FluxButton("QR", primary = false) { showQr = !showQr }
            FluxButton("ذخیره فایل", primary = false) { saver.launch(fileName) }
        }
        if (showQr) {
            val bitmap = remember(output) { Qr.bitmap(output) }
            if (bitmap != null) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Image(
                        bitmap.asImageBitmap(), contentDescription = "QR کانفیگ",
                        modifier = Modifier.size(220.dp).clip(RoundedCornerShape(16.dp))
                            .background(Color.White).padding(10.dp),
                    )
                }
            } else Text("ساخت QR برای این خروجی ممکن نشد.", fontSize = 12.sp, color = flux.muted)
        }
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(flux.surface2)
                .border(1.dp, flux.hairline, RoundedCornerShape(16.dp)).padding(12.dp),
        ) {
            Text(output, fontFamily = monoFamily(), fontSize = 11.sp, color = flux.ink)
        }
    }
}

@Composable
private fun FluxImport() {
    val flux = LocalFlux.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val subscriptions by ConnectionManager.subscriptions.subscriptions.collectAsStateWithLifecycle()
    var input by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    fun importNow() {
        val text = input.trim()
        if (text.isBlank() || busy) return
        if (text.length > 8_000_000) {
            message = "متن ورودی بیش از حد بزرگ است (حداکثر ۸ مگابایت)."
            return
        }
        busy = true; message = "در حال وارد کردن…"
        scope.launch {
            // Parse + apply + disk write off the main thread: a large
            // subscription parsed on main is an ANR/OOM force-close.
            val result = runCatching { withContext(Dispatchers.Default) {
                if (Subscriptions.looksLikeSubscriptionUrl(text)) {
                    val url = Subscriptions.normalizeUrl(text) ?: error("لینک اشتراک معتبر نیست")
                    val body = Subscriptions.fetchBody(url)
                    val report = Subscriptions.parseReport(body)
                    if (report.profiles.isEmpty()) {
                        error(
                            when (report.formatError) {
                                "clash" -> "ارائه‌دهنده فرمت Clash فرستاد؛ لینک اشتراک v2ray را وارد کن."
                                "html" -> "ارائه‌دهنده صفحه وب فرستاد؛ لینک را بررسی کن یا اول با MASQUE وصل شو."
                                "json" -> "فرمت JSON این اشتراک پشتیبانی نمی‌شود؛ خروجی v2ray بگیر."
                                else -> "هیچ کانفیگ معتبری در اشتراک پیدا نشد."
                            },
                        )
                    }
                    val name = runCatching { java.net.URI(url).host }.getOrNull()?.ifBlank { null } ?: "Subscription"
                    val sub = ConnectionManager.subscriptions.add(name, url)
                    val res = Subscriptions.applySubscriptionBody(ConnectionManager.profiles, sub.id, body)
                    ConnectionManager.subscriptions.markRefreshed(sub.id)
                    "اشتراک وارد شد: ${res.added} جدید، ${res.updated} به‌روزشده" +
                        if (res.failedLines > 0) "، ${res.failedLines} خط نامعتبر رد شد." else "."
                } else {
                    val report = Subscriptions.parseReport(text)
                    if (report.profiles.isEmpty()) {
                        error(
                            when (report.formatError) {
                                "clash" -> "این متن فرمت Clash است؛ خروجی v2ray را وارد کن."
                                "html" -> "این متن صفحه وب است، نه کانفیگ."
                                else -> "کانفیگ معتبری پیدا نشد؛ لینک اشتراک یا لینک vless/trojan/vmess/ss را بچسبان."
                            },
                        )
                    }
                    ConnectionManager.profiles.replaceAll(
                        ConnectionManager.profiles.profiles.value + report.profiles,
                    )
                    "${report.profiles.size} کانفیگ وارد شد" +
                        if (report.failedLines > 0) "؛ ${report.failedLines} خط نامعتبر رد شد." else "."
                }
            } }
            busy = false
            message = result.getOrElse { "وارد کردن ناموفق بود: ${it.message ?: "خطای شبکه"}؛ اگر دامنه فیلتر است اول وصل شو." }
            if (result.isSuccess) input = ""
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        FluxCard(Modifier.fillMaxWidth()) {
            Text("لینک اشتراک یا کانفیگ", style = MaterialTheme.typography.titleMedium, color = flux.ink)
            MicroLabel("IMPORT")
            Spacer(Modifier.height(8.dp))
            Text("لینک اشتراک، متن base64 یا چند لینک vless/trojan/vmess/ss/hysteria2 را بچسبان.", fontSize = 12.sp, color = flux.muted)
            Spacer(Modifier.height(12.dp))
            FluxTextField("INPUT", input, { input = it }, "https://… یا vless://…", singleLine = false, minLines = 4)
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FluxButton(if (busy) "در حال دریافت…" else "وارد کن", enabled = !busy) { importNow() }
                FluxButton("چسباندن از کلیپ‌بورد", primary = false) {
                    input = clipboard.getText()?.toString().orEmpty()
                }
            }
            if (message.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(message, fontSize = 13.sp, color = flux.ink)
            }
        }
        if (subscriptions.isNotEmpty()) {
            FluxCard(Modifier.fillMaxWidth()) {
                Text("اشتراک‌های ذخیره‌شده", style = MaterialTheme.typography.titleMedium, color = flux.ink)
                MicroLabel("SAVED")
                subscriptions.forEach { sub ->
                    HairlineDivider()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(sub.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = flux.ink)
                            Text(sub.url, fontFamily = monoFamily(), fontSize = 11.sp, color = flux.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        FluxButton("تازه‌سازی", primary = false) {
                            if (!busy) {
                                busy = true; message = "در حال تازه‌سازی ${sub.name}…"
                                scope.launch {
                                    val r = runCatching {
                                        withContext(Dispatchers.Default) {
                                            val body = Subscriptions.fetchBody(sub.url)
                                            Subscriptions.applySubscriptionBody(ConnectionManager.profiles, sub.id, body)
                                        }
                                    }
                                    busy = false
                                    message = r.fold(
                                        onSuccess = { res ->
                                            if (res.error == null) {
                                                ConnectionManager.subscriptions.markRefreshed(sub.id)
                                                "تازه شد: ${res.added} جدید، ${res.updated} به‌روزشده، ${res.removed} حذف‌شده."
                                            } else "تازه‌سازی ناموفق بود؛ کانفیگ معتبری برنگشت."
                                        },
                                        onFailure = { "تازه‌سازی ناموفق بود: ${it.message ?: "خطای شبکه"}" },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        FluxButton("حذف", primary = false) {
                            val ids = ConnectionManager.profiles.profiles.value
                                .filter { it.subscriptionId == sub.id }.map { it.id }.toSet()
                            ConnectionManager.profiles.replaceAll(
                                ConnectionManager.profiles.profiles.value.filterNot { it.id in ids },
                            )
                            ConnectionManager.subscriptions.remove(sub.id)
                            message = "اشتراک حذف شد."
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FluxMasqueBuilder() {
    val flux = LocalFlux.current
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf<ConfigWorkshop.WarpKey?>(null) }
    var keyJson by remember { mutableStateOf("") }
    var client by rememberSaveable { mutableStateOf(ConfigWorkshop.Client.HIDDIFY.name) }
    var transport by rememberSaveable { mutableStateOf("h2") }
    var endpoint by rememberSaveable { mutableStateOf("official4") }
    var port by rememberSaveable { mutableStateOf("443") }
    var sni by rememberSaveable { mutableStateOf("chatgpt.com") }
    var dns by rememberSaveable { mutableStateOf("1.1.1.1, 8.8.8.8") }
    var count by rememberSaveable { mutableStateOf("1") }
    var name by rememberSaveable { mutableStateOf("Aether MASQUE") }
    var fragment by rememberSaveable { mutableStateOf(false) }
    var includeIpv6 by rememberSaveable { mutableStateOf(true) }
    var output by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    fun options() = ConfigWorkshop.Options(
        client = runCatching { ConfigWorkshop.Client.valueOf(client) }.getOrDefault(ConfigWorkshop.Client.HIDDIFY),
        transport = transport, endpoint = endpoint, port = port.toIntOrNull() ?: 443,
        sni = sni.trim(), dns = dns.trim(), fragment = fragment,
        count = count.toIntOrNull() ?: 1, name = name.trim(), includeIpv6 = includeIpv6,
    )

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        FluxCard(Modifier.fillMaxWidth()) {
            Text("۱ · کلید WARP", style = MaterialTheme.typography.titleMedium, color = flux.ink)
            MicroLabel("KEY")
            Spacer(Modifier.height(8.dp))
            Text(
                "ساخت خودکار از API عمومی Masque-Generator کلید می‌گیرد؛ اپراتور آن API از نظر فنی می‌تواند کلید را ببیند. برای اعتماد کمتر، JSON کلید خودت (usque) را بچسبان. کلید در اپ ذخیره نمی‌شود.",
                fontSize = 12.sp, color = flux.muted,
            )
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FluxButton(if (busy) "در حال ساخت کلید…" else "ساخت کلید جدید", enabled = !busy) {
                    busy = true; message = "در حال گرفتن کلید…"
                    scope.launch {
                        val r = runCatching { withContext(Dispatchers.IO) { ConfigWorkshop.fetchKey() } }
                        busy = false
                        r.fold(
                            onSuccess = { key = it; output = ""; message = "کلید آماده است؛ حالا خروجی را بساز." },
                            onFailure = { message = "ساخت کلید ناموفق بود: ${it.message ?: "خطای شبکه"}؛ چند دقیقه بعد دوباره امتحان کن یا JSON بچسبان." },
                        )
                    }
                }
                if (key != null) Chip("کلید آماده", dot = flux.green, filled = true)
            }
            Spacer(Modifier.height(12.dp))
            FluxTextField("KEY JSON", keyJson, { keyJson = it }, "{\"private_key\":…}", singleLine = false, minLines = 3)
            Spacer(Modifier.height(10.dp))
            FluxButton("استفاده از این JSON", primary = false) {
                val parsed = ConfigWorkshop.parseKeyJson(keyJson)
                if (parsed == null) message = "JSON کلید کامل نیست؛ private_key، endpoint public key و IPv4 لازم است."
                else { key = parsed; keyJson = ""; output = ""; message = "کلید خوانده شد." }
            }
        }

        FluxCard(Modifier.fillMaxWidth()) {
            Text("۲ · تنظیمات", style = MaterialTheme.typography.titleMedium, color = flux.ink)
            MicroLabel("OPTIONS")
            Spacer(Modifier.height(12.dp))
            ChoiceChips("CLIENT", ConfigWorkshop.Client.entries.map { it.name to it.label }, client) { client = it }
            Spacer(Modifier.height(12.dp))
            ChoiceChips("TRANSPORT", listOf("h2" to "H2 · TCP", "h3" to "H3 · QUIC"), transport) { transport = it }
            Spacer(Modifier.height(12.dp))
            ChoiceChips("ENDPOINT", ConfigWorkshop.ENDPOINTS, endpoint) { endpoint = it }
            Spacer(Modifier.height(12.dp))
            ChoiceChips("PORT", ConfigWorkshop.PORTS.map { it.toString() to it.toString() }, port) { port = it }
            Spacer(Modifier.height(12.dp))
            FluxTextField("SNI", sni, { sni = it }, "chatgpt.com")
            Spacer(Modifier.height(8.dp))
            ChoiceChips(
                "SNI PRESETS",
                listOf("chatgpt.com", "www.cloudflare.com", "chess.com", "discord.com").map { it to it },
                sni,
            ) { sni = it }
            Spacer(Modifier.height(12.dp))
            FluxTextField("DNS", dns, { dns = it }, "1.1.1.1, 8.8.8.8")
            Spacer(Modifier.height(12.dp))
            FluxTextField("NAME", name, { name = it }, "Aether MASQUE")
            Spacer(Modifier.height(12.dp))
            ChoiceChips("COUNT", listOf("1", "3", "5", "10").map { it to it }, count) { count = it }
            HairlineDivider()
            ToggleRow("Fragment / noise", "MASKING", fragment) { fragment = it }
            HairlineDivider()
            ToggleRow("شامل IPv6 تونل", "INCLUDE IPV6", includeIpv6) { includeIpv6 = it }
        }

        FluxCard(Modifier.fillMaxWidth()) {
            Text("۳ · خروجی", style = MaterialTheme.typography.titleMedium, color = flux.ink)
            MicroLabel("OUTPUT")
            Spacer(Modifier.height(8.dp))
            Text(
                "کلید WARP محدودیت حجم/مدت/دستگاه ندارد و نمی‌تواند داشته باشد؛ برای سقف واقعی از «صدور با پنل» استفاده کن. قالب‌ها بر پایه Masque-Generator (MIT) بازنویسی شده‌اند.",
                fontSize = 12.sp, color = flux.muted,
            )
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FluxButton("ساخت خروجی", enabled = key != null) {
                    val k = key ?: return@FluxButton
                    output = runCatching { ConfigWorkshop.build(k, options()) }
                        .getOrElse { message = "ساخت خروجی ناموفق بود: ${it.message}"; "" }
                    if (output.isNotBlank()) message = "خروجی آماده است."
                }
                FluxButton("افزودن به سرورهای Aether", primary = false) {
                    val profile = ConfigWorkshop.aetherProfile(options(), name)
                    val added = ConnectionManager.profiles.add(profile)
                    ConnectionManager.setActiveProfile(added.id)
                    message = "به سرورها اضافه و انتخاب شد. توجه: Aether هویت خودش را می‌سازد و کلید بالا داخل پروفایل ذخیره نمی‌شود."
                }
            }
            if (message.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(message, fontSize = 13.sp, color = flux.ink)
            }
            if (output.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                val ext = options().client.ext
                OutputActions(output, "aether-masque.$ext") { message = it }
            }
        }
    }
}

@Composable
private fun FluxPanelIssue() {
    val flux = LocalFlux.current
    val scope = rememberCoroutineScope()
    var type by rememberSaveable { mutableStateOf(PanelClient.PanelType.MARZBAN.name) }
    var baseUrl by rememberSaveable { mutableStateOf("") }
    var adminUser by rememberSaveable { mutableStateOf("") }
    var adminPassword by remember { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var days by rememberSaveable { mutableStateOf("30") }
    var volumeGb by rememberSaveable { mutableStateOf("50") }
    var deviceLimit by rememberSaveable { mutableStateOf("2") }
    var inboundId by rememberSaveable { mutableStateOf("0") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var issued by remember { mutableStateOf<PanelClient.Issued?>(null) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        FluxCard(Modifier.fillMaxWidth()) {
            Text("صدور کاربر با سقف واقعی", style = MaterialTheme.typography.titleMedium, color = flux.ink)
            MicroLabel("PANEL")
            Spacer(Modifier.height(8.dp))
            Text("رمز مدیر فقط برای همین درخواست در حافظه می‌ماند و ذخیره نمی‌شود. روی http رمز در مسیر دیده می‌شود؛ https امن‌تر است.", fontSize = 12.sp, color = flux.muted)
            Spacer(Modifier.height(12.dp))
            ChoiceChips("TYPE", PanelClient.PanelType.entries.map { it.name to it.label }, type) { type = it }
            Spacer(Modifier.height(12.dp))
            FluxTextField("PANEL URL", baseUrl, { baseUrl = it }, "https://panel.example.com")
            Spacer(Modifier.height(12.dp))
            FluxTextField("ADMIN USER", adminUser, { adminUser = it })
            Spacer(Modifier.height(12.dp))
            FluxTextField("ADMIN PASSWORD", adminPassword, { adminPassword = it }, password = true)
            Spacer(Modifier.height(12.dp))
            FluxTextField("USERNAME", username, { username = it }, "user1")
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { FluxTextField("DAYS", days, { days = it.filter(Char::isDigit) }) }
                Box(Modifier.weight(1f)) { FluxTextField("VOLUME GB", volumeGb, { volumeGb = it.filter(Char::isDigit) }) }
                Box(Modifier.weight(1f)) { FluxTextField("DEVICES", deviceLimit, { deviceLimit = it.filter(Char::isDigit) }) }
            }
            Spacer(Modifier.height(12.dp))
            FluxTextField("INBOUND ID · 3X-UI", inboundId, { inboundId = it.filter(Char::isDigit) }, "0 = خودکار")
            Spacer(Modifier.height(14.dp))
            FluxButton(if (busy) "در حال صدور…" else "صدور کانفیگ", enabled = !busy) {
                busy = true; message = "در حال ارتباط با پنل…"; issued = null
                val req = PanelClient.IssueRequest(
                    type = runCatching { PanelClient.PanelType.valueOf(type) }.getOrDefault(PanelClient.PanelType.MARZBAN),
                    baseUrl = baseUrl.trim(), adminUser = adminUser.trim(), adminPassword = adminPassword,
                    username = username.trim(), days = days.toIntOrNull() ?: 0,
                    volumeGb = volumeGb.toIntOrNull() ?: 0, deviceLimit = deviceLimit.toIntOrNull() ?: 0,
                    inboundId = inboundId.toIntOrNull() ?: 0,
                )
                scope.launch {
                    val r = runCatching { withContext(Dispatchers.IO) { PanelClient.issue(req) } }
                    busy = false; adminPassword = ""
                    r.fold(
                        onSuccess = { issued = it; message = "کاربر ${it.username} ساخته شد." },
                        onFailure = { message = "صدور ناموفق بود: ${it.message ?: "خطای پنل"}" },
                    )
                }
            }
            if (message.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(message, fontSize = 13.sp, color = flux.ink)
            }
        }
        issued?.let { result ->
            val text = listOf(result.subscriptionUrl, result.link).filter { it.isNotBlank() }.joinToString("\n")
            FluxCard(Modifier.fillMaxWidth()) {
                Text("نتیجه", style = MaterialTheme.typography.titleMedium, color = flux.ink)
                MicroLabel("ISSUED")
                if (result.note.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(result.note, fontSize = 12.sp, color = flux.muted)
                }
                Spacer(Modifier.height(12.dp))
                OutputActions(text, "aether-panel-config.txt") { message = it }
            }
        }
    }
}

@Composable
private fun FluxSniLab() {
    val flux = LocalFlux.current
    val scope = rememberCoroutineScope()
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    val profiles by ConnectionManager.profiles.profiles.collectAsStateWithLifecycle()
    val state by ConnectionManager.state.collectAsStateWithLifecycle()
    val active = profiles.firstOrNull { it.id == settings.activeProfileId } ?: profiles.firstOrNull()
    var sni by remember(active?.id) { mutableStateOf(active?.sni?.ifBlank { "chatgpt.com" } ?: "chatgpt.com") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    fun applyMode(mode: SniProbe.Mode) {
        val profile = active ?: run { message = "اول یک سرور بساز یا انتخاب کن."; return }
        if (mode == SniProbe.Mode.REAL) {
            message = if (SniProbe.rootLikelyPresent()) {
                "روت دیده شد، اما موتور تزریق بسته هنوز داخل اپ نیست؛ این گزینه را فعالِ دروغین نمی‌کنیم."
            } else {
                "جعل واقعی SNI به تزریق بسته و روت نیاز دارد و روی این گوشی در دسترس نیست؛ ماسک یا fragment+ECH را استفاده کن."
            }
            return
        }
        ConnectionManager.profiles.replace(SniProbe.apply(profile, mode, sni))
        message = when (mode) {
            SniProbe.Mode.OFF -> "SNI خاموش شد."
            SniProbe.Mode.MASK -> "ماسک SNI روی سرور فعال اعمال شد."
            SniProbe.Mode.FRAGMENT_ECH -> "Fragment + ECH + noise روی سرور فعال اعمال شد."
            SniProbe.Mode.REAL -> ""
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        FluxCard(Modifier.fillMaxWidth()) {
            Text("حالت فعلی", style = MaterialTheme.typography.titleMedium, color = flux.ink)
            MicroLabel("SNI MODE")
            Spacer(Modifier.height(8.dp))
            Text(
                active?.let { "${it.name} · ${SniProbe.modeOf(it)}" } ?: "سروری انتخاب نشده",
                fontSize = 13.sp, color = flux.muted,
            )
            Spacer(Modifier.height(12.dp))
            FluxTextField("SNI", sni, { sni = it }, "chatgpt.com")
            Spacer(Modifier.height(10.dp))
            ChoiceChips(
                "PRESETS",
                SniPresets.DOMAINS.take(8).map { it.domain to it.domain },
                sni,
            ) { sni = it }
            Spacer(Modifier.height(14.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FluxButton(if (busy) "در حال تست…" else "تست زنده SNI", enabled = !busy) {
                    busy = true
                    message = if (state == ConnectionState.CONNECTED) {
                        "توجه: VPN روشن است و تست ممکن است از داخل تونل رد شود؛ برای نتیجه واقعی اول قطع کن."
                    } else "در حال تست…"
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { SniProbe.probe(sni) }
                        busy = false
                        message = if (r.passed) "SNI ${r.sni} رد شد · ${r.millis} ms ${r.detail}"
                        else "SNI ${r.sni} رد نشد · ${r.detail}"
                    }
                }
                FluxButton("ماسک", primary = false) { applyMode(SniProbe.Mode.MASK) }
                FluxButton("Fragment+ECH", primary = false) { applyMode(SniProbe.Mode.FRAGMENT_ECH) }
                FluxButton("خاموش", primary = false) { applyMode(SniProbe.Mode.OFF) }
                FluxButton("جعل واقعی", primary = false) { applyMode(SniProbe.Mode.REAL) }
            }
            if (message.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(message, fontSize = 13.sp, color = flux.ink)
            }
        }
        FluxCard(Modifier.fillMaxWidth()) {
            Text("سطح‌ها", style = MaterialTheme.typography.titleMedium, color = flux.ink)
            MicroLabel("TIERS")
            Spacer(Modifier.height(8.dp))
            Text("۱) ماسک: SNI مجاز روی handshake. ۲) Fragment+ECH+noise: بدون روت و مقاوم‌تر. ۳) جعل واقعی ClientHello: نیازمند روت و موتور native؛ تا وقتی موتور نیست، دکمه‌اش فقط توضیح می‌دهد.", fontSize = 12.sp, color = flux.muted)
        }
    }
}

@Composable
private fun FluxSpeedTest() {
    val flux = LocalFlux.current
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    val state by SpeedTest.state.collectAsStateWithLifecycle()
    val running = state.phase == SpeedTest.Phase.PING || state.phase == SpeedTest.Phase.DOWNLOAD || state.phase == SpeedTest.Phase.UPLOAD
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        FluxCard(Modifier.fillMaxWidth()) {
            MicroLabel("LIVE")
            Spacer(Modifier.height(8.dp))
            AnimatedSpeed(if (running) state.liveBps else state.downBps, fontSize = 40)
            Text(
                when (state.phase) {
                    SpeedTest.Phase.IDLE -> "آماده تست از مسیر فعلی"
                    SpeedTest.Phase.PING -> "در حال سنجش پینگ…"
                    SpeedTest.Phase.DOWNLOAD -> "در حال دانلود…"
                    SpeedTest.Phase.UPLOAD -> "در حال آپلود…"
                    SpeedTest.Phase.DONE -> "تست کامل شد"
                    SpeedTest.Phase.FAILED -> "تست ناموفق بود: ${state.error ?: ""}"
                },
                fontSize = 13.sp, color = flux.muted,
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.height(IntrinsicSize.Max)) {
                FluxCard(Modifier.weight(1f).fillMaxHeight()) {
                    MicroLabel("PING")
                    Text(if (state.pingMs > 0) "${state.pingMs} ms" else "—", fontFamily = monoFamily(), fontWeight = FontWeight.Bold, fontSize = 22.sp, color = flux.ink)
                }
                FluxCard(Modifier.weight(1f).fillMaxHeight()) {
                    MicroLabel("DOWNLOAD")
                    Text(Format.speed(state.downBps), fontFamily = monoFamily(), fontWeight = FontWeight.Bold, fontSize = 18.sp, color = flux.ink)
                }
                FluxCard(Modifier.weight(1f).fillMaxHeight()) {
                    MicroLabel("UPLOAD")
                    Text(Format.speed(state.upBps), fontFamily = monoFamily(), fontWeight = FontWeight.Bold, fontSize = 18.sp, color = flux.ink)
                }
            }
            Spacer(Modifier.height(14.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FluxButton(if (running) "در حال تست…" else "شروع تست", enabled = !running) {
                    SpeedTest.start(settings.defaultMode, settings.socksPort)
                }
                if (running) FluxButton("توقف", primary = false) { SpeedTest.cancel() }
            }
        }
    }
}
