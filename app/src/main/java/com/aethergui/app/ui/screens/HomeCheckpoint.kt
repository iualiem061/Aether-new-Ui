package com.aethergui.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aethergui.app.R
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.Countries
import com.aethergui.app.core.Profile
import com.aethergui.app.core.SpeedSample
import com.aethergui.app.core.TrafficMode
import com.aethergui.app.core.methodLabel
import com.aethergui.app.ui.components.MethodAvatar
import com.aethergui.app.ui.motion.DigitRoll
import com.aethergui.app.ui.motion.livelyBurst
import com.aethergui.app.ui.motion.motionSpec
import com.aethergui.app.ui.motion.rememberAnimatedFloatState
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.motion.rememberSoftBreathing
import com.aethergui.app.ui.motion.rememberSoftBreathingState
import com.aethergui.app.ui.motion.softAppear
import com.aethergui.app.ui.motion.softPopOnChange
import com.aethergui.app.ui.motion.softPressed
import com.aethergui.app.util.Format
import kotlin.math.log10

/**
 * Approved creative Home (2026-12-27 board), real inventory elements only.
 * Anti-regression rules from the user: no compressed cards/text (every card
 * has a min height, Persian labels wrap instead of truncating), no heavy
 * blur or infinite animations (static Canvas shapes, remembered data), and
 * the nav selection is derived from the real tab state in AppRoot.
 */
object HomeTokens {
    val Accent = Color(0xFF0B6BFF)
    val Mint = Color(0xFF22C55E)
    val Danger = Color(0xFFE5484D)
}

private fun ink(dark: Boolean) = if (dark) Color(0xFFF5F7FA) else Color(0xFF0B0D10)
private fun muted(dark: Boolean) = if (dark) Color(0xFF9AA3AF) else Color(0xFF5B6472)
private fun cardBg(dark: Boolean) = if (dark) Color(0xFF101318) else Color.White
private fun hairline(dark: Boolean) = if (dark) Color(0xFF262B34) else Color(0xFFE4E9F1)

@Composable
fun HomeCheckpointHeader(dark: Boolean, versionLabel: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 44.dp).softAppear(rise = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "AETHER",
            color = ink(dark),
            fontSize = 21.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.5.sp,
        )
        Spacer(Modifier.weight(1f))
        Box(
            Modifier.clip(RoundedCornerShape(50))
                .background(HomeTokens.Accent.copy(alpha = if (dark) 0.20f else 0.10f))
                .border(1.dp, HomeTokens.Accent.copy(alpha = 0.35f), RoundedCornerShape(50))
                .padding(horizontal = 11.dp, vertical = 6.dp),
        ) {
            Text(
                versionLabel,
                color = if (dark) Color(0xFF8FC1FF) else HomeTokens.Accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                softWrap = true,
            )
        }
    }
}

/**
 * Blob hero after the approved board: asymmetric blob whose bottom edge
 * sweeps up on the visual left, circular speed gauge inside on the left, the
 * diagnosis pill overlapping the bottom-left edge and the power circle
 * overlapping the bottom-right edge. Static Canvas only, no blur.
 */
@Composable
fun HomeHeroCard(
    state: ConnectionState,
    phaseText: String,
    dark: Boolean,
    onToggle: () -> Unit,
    onOpenAdvisor: () -> Unit,
    downloadBytesPerSec: Double = 0.0,
    uploadBytesPerSec: Double = 0.0,
) {
    val connected = state == ConnectionState.CONNECTED
    val connecting = state == ConnectionState.CONNECTING || state == ConnectionState.DISCONNECTING
    // Asymmetric blob: generous top corners, full right side, and a concave
    // sweep that lifts the bottom-left corner (the board's signature cut).
    val blob = remember {
        GenericShape { size, _ ->
            val w = size.width
            val h = size.height
            moveTo(w * 0.22f, 0f)
            lineTo(w * 0.78f, 0f)
            cubicTo(w * 0.93f, 0f, w, h * 0.08f, w, h * 0.24f)
            cubicTo(w, h * 0.52f, w * 0.985f, h * 0.72f, w * 0.90f, h * 0.84f)
            cubicTo(w * 0.84f, h * 0.93f, w * 0.70f, h * 0.91f, w * 0.56f, h * 0.89f)
            cubicTo(w * 0.45f, h * 0.87f, w * 0.38f, h * 0.92f, w * 0.30f, h * 0.96f)
            cubicTo(w * 0.20f, h * 1.02f, w * 0.06f, h * 1.01f, w * 0.025f, h * 0.94f)
            cubicTo(0f, h * 0.88f, 0f, h * 0.78f, 0f, h * 0.62f)
            lineTo(0f, h * 0.24f)
            cubicTo(0f, h * 0.09f, w * 0.08f, 0f, w * 0.22f, 0f)
            close()
        }
    }
    val gradient = remember(dark) {
        if (dark) {
            Brush.horizontalGradient(
                listOf(Color(0xFF0A1B30), Color(0xFF0E2C52), Color(0xFF14509E)),
            )
        } else {
            // Crop: near-white blue at the visual left, saturated at right.
            Brush.horizontalGradient(
                0f to Color(0xFFEAF5FF),
                0.36f to Color(0xFFACD6FF),
                0.70f to Color(0xFF4B9EFF),
                1f to Color(0xFF1474FF),
            )
        }
    }
    val title = stringResource(
        when (state) {
            ConnectionState.CONNECTED -> R.string.status_connected
            ConnectionState.CONNECTING -> R.string.status_connecting
            ConnectionState.DISCONNECTING -> R.string.status_disconnecting
            ConnectionState.ERROR -> R.string.status_error
            else -> R.string.connect_state_off
        },
    )
    // Crop wording exactly; live phase text only while transitioning.
    val hint = when {
        connecting && phaseText.isNotBlank() -> phaseText
        connecting -> stringResource(R.string.home_hero_connecting_hint)
        else -> stringResource(R.string.home_hero_drag_hint)
    }
    // Root-cause fix for the mirrored device screenshot: this hero is
    // authored Start=visual-right / End=visual-left (the Persian board),
    // but the app never forces a layout direction, so on an LTR-locale
    // phone Start/End flipped chip+text and power to the left. Pinning Rtl
    // here renders the board identically on every locale; the absolute
    // offsets below were already tuned outward for this orientation.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 18.dp).softAppear(delayMillis = 30, rise = 10.dp)) {
        val compactHero = maxWidth < 360.dp
        val heroWidth = maxWidth
        // Reserved zones, so no state/language can overlap: the gauge owns
        // the visual-left strip (its width + 16dp edge + 14dp gap), the
        // text column owns everything to its right, and the diagnosis
        // pill's measured height reserves the bottom strip for both the
        // gauge and the hint. Long titles wrap inside their own column
        // instead of running under the gauge (EN "Connection failed").
        val gaugeWidth = if (maxWidth >= 380.dp) 132.dp else 112.dp
        val textColumnWidth = (maxWidth - gaugeWidth - 30.dp).coerceAtLeast(120.dp)
        val heroDensity = LocalDensity.current
        var pillHeight by remember { mutableStateOf(52.dp) }
        Box(
            Modifier.fillMaxWidth().heightIn(min = 318.dp)
                .clip(blob).background(gradient)
                .border(1.dp, if (dark) Color(0xFF1D3554) else Color(0xFFB9D9FF), blob),
        ) {
            Column(
                Modifier.width(textColumnWidth)
                    .padding(
                        start = 20.dp,
                        end = 0.dp,
                        top = 24.dp,
                        // Pill top sits 38dp above the hero bottom edge;
                        // keep the hint a clear 8dp above it even when the
                        // pill wraps to two lines.
                        bottom = pillHeight + 46.dp,
                    ),
            ) {
                Box(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(Color.White)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    // Crop order, left to right: mint dot, then the word.
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val dotColor by animateColorAsState(
                                targetValue = when {
                                    connected -> HomeTokens.Mint
                                    connecting -> HomeTokens.Accent
                                    else -> Color(0xFF9AA3AF)
                                },
                                animationSpec = motionSpec(rememberReducedMotion(), stiffness = 420f),
                                label = "heroStateDot",
                            )
                            val dotBreath = rememberSoftBreathingState(
                                periodMillis = 1400,
                                active = connecting,
                                parked = 1f,
                            )
                            Box(
                                Modifier.size(8.dp)
                                    .graphicsLayer {
                                        val breath = dotBreath.value
                                        val sc = 0.85f + 0.3f * breath
                                        scaleX = sc
                                        scaleY = sc
                                        alpha = 0.6f + 0.4f * breath
                                    }
                                    .clip(CircleShape)
                                    .background(dotColor),
                            )
                            Spacer(Modifier.width(6.dp))
                            AnimatedContent(
                                targetState = title,
                                transitionSpec = {
                                    fadeIn(tween(160)) togetherWith fadeOut(tween(110))
                                },
                                label = "heroChipWord",
                            ) { word ->
                                Text(
                                    word,
                                    color = if (connected) Color(0xFF149A4B) else Color(0xFF0B2A4A),
                                    fontSize = 14.sp,
                                    lineHeight = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    softWrap = true,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.home_hero_tunnel),
                    color = if (dark) Color(0xFFB9C9DE) else Color.White.copy(alpha = 0.94f),
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.Medium,
                    softWrap = true,
                )
                val reduced = rememberReducedMotion()
                AnimatedContent(
                    targetState = title,
                    transitionSpec = {
                        if (reduced) {
                            fadeIn(tween(90)) togetherWith fadeOut(tween(90))
                        } else {
                            (slideInVertically(motionSpec(false, stiffness = 420f)) { it / 4 } +
                                fadeIn(tween(200))) togetherWith
                                (slideOutVertically(tween(160)) { -it / 4 } + fadeOut(tween(120)))
                        }
                    },
                    label = "heroTitle",
                ) { word ->
                    // The title lives ONLY in the reserved text column: it
                    // wraps to a second line instead of overflowing under
                    // the gauge, and its size is stepped down by REAL text
                    // measurement until the longest word fits the column
                    // at the current font scale - every state, every
                    // language, no compression and no overlap.
                    val latin = word.any { it in 'A'..'Z' || it in 'a'..'z' }
                    val capSp = when {
                        compactHero && !latin && word.length > 8 -> 30f
                        compactHero -> 36f
                        !latin && word.length > 8 -> 34f
                        !latin || word.length <= 4 -> 50f
                        word.length <= 9 -> 36f
                        else -> 30f
                    }
                    val textMeasurer = androidx.compose.ui.text.rememberTextMeasurer()
                    val availPx = with(heroDensity) { (textColumnWidth - 20.dp).toPx() }
                    val titleSp = remember(word, availPx, capSp) {
                        val longest = word.split(' ', '\u00A0')
                            .maxByOrNull { it.length } ?: word
                        var sizeSp = capSp
                        while (sizeSp > 18f) {
                            val measured = textMeasurer.measure(
                                androidx.compose.ui.text.AnnotatedString(longest),
                                androidx.compose.ui.text.TextStyle(
                                    fontSize = sizeSp.sp,
                                    fontWeight = FontWeight.Black,
                                ),
                                maxLines = 1,
                                softWrap = false,
                            )
                            if (measured.size.width <= availPx) break
                            sizeSp -= 1f
                        }
                        sizeSp
                    }
                    Text(
                        word,
                        color = if (dark) Color.White else Color(0xFF07182B),
                        fontSize = titleSp.sp,
                        lineHeight = (titleSp * 1.16f).sp,
                        maxLines = 2,
                        fontWeight = FontWeight.Black,
                        softWrap = true,
                    )
                }
                AnimatedContent(
                    targetState = hint,
                    transitionSpec = {
                        fadeIn(tween(if (reduced) 90 else 200)) togetherWith
                            fadeOut(tween(if (reduced) 90 else 130))
                    },
                    label = "heroHint",
                ) { line ->
                    Text(
                        line,
                        color = if (dark) Color(0xFFB9C9DE) else Color(0xFF12365C),
                        fontSize = 15.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.SemiBold,
                        softWrap = true,
                    )
                }
            }
            // Circular speed gauge (option A) inside the hero on the
            // visual left (end in RTL), above the diagnosis pill. Its
            // needle/arc and readout are driven by real live tunnel speeds.
            SpeedGauge(
                connected = connected,
                connecting = connecting,
                dark = dark,
                downloadBytesPerSec = downloadBytesPerSec,
                uploadBytesPerSec = uploadBytesPerSec,
                modifier = Modifier.align(Alignment.BottomEnd)
                    // Above the diagnosis pill with a 10dp gap, whatever
                    // height the pill measured at (one or two lines).
                    .padding(end = 16.dp, bottom = pillHeight + 48.dp)
                    .width(gaugeWidth),
            )
        }
        // Diagnosis pill overlapping the blob's bottom-left edge.
        val diagnosisInteraction = remember { MutableInteractionSource() }
        Box(
            Modifier.align(Alignment.BottomEnd)
                .offset(x = (-16).dp, y = (-38).dp)
                // Never under the power circle: its left edge sits 94dp
                // from the hero's right edge, the pill starts 16dp past
                // the left edge, and 12dp of air stays between them. A
                // long label wraps inside this budget instead of being
                // truncated by the disc (EN "Connection diagnosis").
                .widthIn(max = (heroWidth - 90.dp).coerceAtLeast(140.dp))
                .onSizeChanged { pillHeight = with(heroDensity) { it.height.toDp() } }
                .softPressed(diagnosisInteraction, pressedScale = 0.96f)
                .heightIn(min = 52.dp).clip(RoundedCornerShape(50))
                .background(if (dark) Color(0xFF161B22) else Color.White)
                .border(1.dp, hairline(dark), RoundedCornerShape(50))
                .clickable(interactionSource = diagnosisInteraction, indication = null) {
                    onOpenAdvisor()
                }
                .padding(horizontal = 14.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            // Crop order, left to right: dot, equalizer glyph, label, chevron.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val diagnosisDot by animateColorAsState(
                        targetValue = if (connected) HomeTokens.Mint else muted(dark),
                        animationSpec = motionSpec(rememberReducedMotion(), stiffness = 420f),
                        label = "diagnosisDot",
                    )
                    Box(
                        Modifier.size(7.dp).clip(CircleShape)
                            .background(diagnosisDot),
                    )
                    Spacer(Modifier.width(7.dp))
                    Icon(
                        Icons.Rounded.GraphicEq, null,
                        tint = HomeTokens.Accent,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        stringResource(R.string.home_diagnosis),
                        color = ink(dark),
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.Bold,
                        softWrap = true,
                        // Pill budget minus dot/icons/chevron/padding:
                        // the label wraps within its own share, it is
                        // never squeezed by the power circle.
                        modifier = Modifier.widthIn(
                            max = (heroWidth - 171.dp).coerceAtLeast(64.dp),
                        ),
                    )
                    Icon(
                        Icons.Rounded.ChevronRight, null,
                        tint = muted(dark),
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
        // Large power circle exactly like the user's reference: a 92dp
        // black disc (white in dark) with a contrasting glyph, sitting on
        // a soft pale ring and overlapping the blob's bottom-right edge.
        // Tap toggles; a vertical drag past the threshold toggles once,
        // preserving the real drag-or-tap behaviour without animation cost.
        var dragTotal by remember(state) { mutableFloatStateOf(0f) }
        // Visual drag follow only: the disc leans with the finger (clamped,
        // spring-smoothed) and springs home on release; the toggle
        // threshold/logic above is unchanged.
        var dragVisual by remember(state) { mutableFloatStateOf(0f) }
        val powerInteraction = remember { MutableInteractionSource() }
        val reducedPower = rememberReducedMotion()
        val dragFollow = rememberAnimatedFloatState(
            target = if (reducedPower) 0f else dragVisual,
            label = "powerDragFollow",
            stiffness = 620f,
        )
        val ringColor by animateColorAsState(
            targetValue = when {
                connected -> if (dark) Color(0xFF3A4048) else Color(0xFFE3E8EF)
                dark -> Color.White.copy(alpha = 0.10f)
                else -> Color(0xFFE3E8EF)
            },
            animationSpec = motionSpec(reducedPower, stiffness = 420f),
            label = "powerRing",
        )
        val glyphColor by animateColorAsState(
            targetValue = if (dark) Color(0xFF050607) else Color.White,
            animationSpec = motionSpec(reducedPower, stiffness = 420f),
            label = "powerGlyph",
        )
        Box(
            Modifier.align(Alignment.BottomStart)
                .offset(x = 18.dp, y = 30.dp)
                .size(112.dp)
                .livelyBurst(connected.takeIf { it })
                .clip(CircleShape)
                .background(ringColor),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(98.dp)
                    .graphicsLayer { translationY = dragFollow.value }
                    .softPressed(powerInteraction, pressedScale = 0.94f)
                    .shadow(10.dp, CircleShape, clip = false)
                    .clip(CircleShape)
                    .background(if (dark) Color.White else Color(0xFF050607))
                    .border(2.dp, if (dark) Color(0xFFDCEBFF) else Color.White, CircleShape)
                    .pointerInput(state) {
                        detectVerticalDragGestures(
                            onDragStart = { dragTotal = 0f; dragVisual = 0f },
                            onDragEnd = { dragVisual = 0f },
                            onDragCancel = { dragVisual = 0f },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                dragTotal += dragAmount
                                dragVisual = dragTotal.coerceIn(
                                    -28.dp.toPx(), 28.dp.toPx(),
                                )
                                if (kotlin.math.abs(dragTotal) > 56.dp.toPx()) {
                                    dragTotal = 0f
                                    dragVisual = 0f
                                    onToggle()
                                }
                            },
                        )
                    }
                    .clickable(
                        interactionSource = powerInteraction,
                        indication = null,
                    ) { onToggle() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.PowerSettingsNew, null,
                    tint = glyphColor,
                    modifier = Modifier.size(47.dp)
                        .softPopOnChange(key = state, scale = 1.12f),
                )
            }
        }
    }
    }
    // Clearance for the overlapping pill/circle so the next card never collides.
    Spacer(Modifier.height(38.dp))
}

/**
 * Circular speed gauge (option A) replacing the hero antenna/equalizer.
 *
 * A 240-degree dial: track, tick marks, a blue-to-mint progress arc and a
 * needle whose angle follows real download+upload throughput on a log
 * scale (KB/s and MB/s both read sensibly), spring-animated via
 * [rememberAnimatedFloatState]. Connecting sweeps the needle back and
 * forth (searching), disconnected/error rests faint at zero. Exact live
 * values print under the dial. One capped breathing clock read in the
 * draw phase; static under reduced motion.
 */
@Composable
private fun SpeedGauge(
    connected: Boolean,
    dark: Boolean,
    modifier: Modifier = Modifier,
    connecting: Boolean = false,
    downloadBytesPerSec: Double = 0.0,
    uploadBytesPerSec: Double = 0.0,
) {
    val total = if (connected) {
        (downloadBytesPerSec.coerceAtLeast(0.0) + uploadBytesPerSec.coerceAtLeast(0.0))
    } else {
        0.0
    }
    // Log scale: ~1 KB/s -> 0, ~1 MB/s -> 0.5, ~100 MB/s -> 1.
    val targetLevel = when {
        connecting -> 0.5f
        !connected -> 0f
        total <= 0.0 -> 0.06f
        else -> ((log10(total) - 3.0) / 5.0).toFloat().coerceIn(0.06f, 1f)
    }
    val level = rememberAnimatedFloatState(
        target = targetLevel,
        label = "gaugeSpeedLevel",
        stiffness = 220f,
    )
    // Only the connecting sweep needs an ambient clock. Connected speed is
    // spring-driven and disconnected is parked, so neither recomposes here.
    val breath = rememberSoftBreathingState(
        periodMillis = 1500,
        active = connecting,
        parked = 0f,
    )
    val trackColor = if (dark) Color.White.copy(alpha = 0.16f) else Color(0xFF0B6BFF).copy(alpha = 0.18f)
    val tickColor = if (dark) Color(0xFFB9C9DE) else Color(0xFF0B3D91)
    val needleColor = if (dark) Color.White else Color(0xFF07182B)
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.size(92.dp)) {
            // Connecting: needle sweeps 0.12..0.88 with the breath clock.
            val sweep = if (connecting) {
                0.12f + 0.76f * (0.5f - 0.5f * kotlin.math.cos(breath.value * 2f * Math.PI).toFloat())
            } else {
                level.value
            }
            val lvl = sweep.coerceIn(0f, 1f)
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = size.minDimension / 2f - 7.dp.toPx()
            val startAngle = 150f
            val totalSweep = 240f
            val arcTopLeft = Offset(center.x - radius, center.y - radius)
            val arcSize = Size(radius * 2f, radius * 2f)
            // Soft disc behind the dial so it reads on the gradient.
            drawCircle(
                color = if (dark) Color.White.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.38f),
                radius = radius + 5.dp.toPx(),
                center = center,
            )
            // Track.
            drawArc(
                color = trackColor,
                startAngle = startAngle,
                sweepAngle = totalSweep,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round),
            )
            // Progress arc, blue at rest to mint at speed.
            if (lvl > 0.01f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        listOf(HomeTokens.Accent, Color(0xFF19B8E6), HomeTokens.Mint),
                        center = center,
                    ),
                    startAngle = startAngle,
                    sweepAngle = totalSweep * lvl,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round),
                )
            }
            // Tick marks every 24 degrees; lit up to the needle.
            for (i in 0..10) {
                val frac = i / 10f
                val ang = Math.toRadians((startAngle + totalSweep * frac).toDouble())
                val inner = radius - 9.dp.toPx()
                val outer = radius - 4.dp.toPx()
                val lit = frac <= lvl && (connected || connecting)
                drawLine(
                    color = tickColor.copy(alpha = if (lit) 0.95f else 0.35f),
                    start = Offset(
                        center.x + (inner * kotlin.math.cos(ang)).toFloat(),
                        center.y + (inner * kotlin.math.sin(ang)).toFloat(),
                    ),
                    end = Offset(
                        center.x + (outer * kotlin.math.cos(ang)).toFloat(),
                        center.y + (outer * kotlin.math.sin(ang)).toFloat(),
                    ),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
            // Needle with a short tail, hub and centre dot.
            val needleAng = Math.toRadians((startAngle + totalSweep * lvl).toDouble())
            val tip = Offset(
                center.x + ((radius - 12.dp.toPx()) * kotlin.math.cos(needleAng)).toFloat(),
                center.y + ((radius - 12.dp.toPx()) * kotlin.math.sin(needleAng)).toFloat(),
            )
            val tail = Offset(
                center.x - (9.dp.toPx() * kotlin.math.cos(needleAng)).toFloat(),
                center.y - (9.dp.toPx() * kotlin.math.sin(needleAng)).toFloat(),
            )
            drawLine(
                color = needleColor.copy(alpha = if (connected || connecting) 1f else 0.45f),
                start = tail,
                end = tip,
                strokeWidth = 3.6.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawCircle(color = needleColor, radius = 6.dp.toPx(), center = center)
            drawCircle(
                color = if (connected) HomeTokens.Mint else HomeTokens.Accent,
                radius = 2.6.dp.toPx(),
                center = center,
            )
        }
        Spacer(Modifier.height(2.dp))
        // Exact live readout; LTR so arrows/numbers never scramble in RTL.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            run {
                val line = if (connected) {
                    "↓ ${Format.speed(downloadBytesPerSec)}  ↑ ${Format.speed(uploadBytesPerSec)}"
                } else if (connecting) {
                    "…"
                } else {
                    "↓ 0.0 MB/s  ↑ 0.0 MB/s"
                }
                Text(
                    line,
                    color = if (dark) Color(0xFFB9C9DE) else Color(0xFF0B3D91),
                    fontSize = 9.5.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/** Capsule VPN/SOCKS segmented + the real hint line under it. */
@Composable
fun HomeModeSegmented(mode: TrafficMode, socksPort: Int, dark: Boolean, onPick: (TrafficMode) -> Unit) {
    // Pinned RTL like the hero: crop has VPN on the visual right, SOCKS left,
    // on every locale (LTR phones mirrored it before).
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp)
            .softAppear(delayMillis = 60, rise = 8.dp),
    ) {
        val reduced = rememberReducedMotion()
        val density = LocalDensity.current
        var trackWidthPx by remember { mutableFloatStateOf(0f) }
        // One indicator pill slides between the two segments (fractional
        // index, transform-only); labels/icon colours glide with it.
        val indicatorPos = rememberAnimatedFloatState(
            target = if (mode == TrafficMode.VPN) 0f else 1f,
            label = "segmentedIndicator",
            stiffness = 420f,
        )
        Box(
            Modifier.fillMaxWidth().heightIn(min = 60.dp)
                .clip(RoundedCornerShape(50))
                .background(if (dark) Color(0xFF14171C) else Color(0xFFEEF1F5))
                .border(1.dp, hairline(dark), RoundedCornerShape(50))
                .onSizeChanged { trackWidthPx = it.width.toFloat() }
                .padding(5.dp),
        ) {
            // Sliding indicator behind the labels. Start is the visual
            // right in this pinned-RTL track, so travel is negative X.
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth(0.5f)
                    .heightIn(min = 46.dp)
                    .graphicsLayer {
                        val segmentW = (trackWidthPx -
                            with(density) { 15.dp.toPx() }) / 2f
                        translationX = -segmentW * indicatorPos.value -
                            with(density) { 5.dp.toPx() } * indicatorPos.value
                        val travel = kotlin.math.abs(
                            indicatorPos.value -
                                if (mode == TrafficMode.VPN) 0f else 1f,
                        ).coerceIn(0f, 1f)
                        scaleX = 1f + 0.03f * travel
                    }
                    // Half the inner width minus half the 5dp gap = exactly
                    // one segment wide.
                    .padding(end = 2.5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (dark) Color.White else Color(0xFF0B0D10)),
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                listOf(
                        TrafficMode.VPN to stringResource(R.string.mode_vpn),
                        TrafficMode.SOCKS to stringResource(R.string.mode_socks),
                    ).forEach { (value, label) ->
                    val selected = mode == value
                    val segmentInteraction = remember { MutableInteractionSource() }
                    val fg by animateColorAsState(
                        targetValue = when {
                            selected && dark -> Color(0xFF0B0D10)
                            selected -> Color.White
                            else -> muted(dark)
                        },
                        animationSpec = motionSpec(reduced, stiffness = 520f),
                        label = "segmentedFg",
                    )
                    Box(
                        Modifier.weight(1f).heightIn(min = 46.dp)
                            .softPressed(segmentInteraction, pressedScale = 0.97f)
                            .clip(RoundedCornerShape(50))
                            .clickable(
                                interactionSource = segmentInteraction,
                                indication = null,
                            ) { onPick(value) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (value == TrafficMode.VPN) {
                                Icon(
                                    Icons.Rounded.Shield, null,
                                    tint = fg,
                                    modifier = Modifier.size(16.dp)
                                        .softPopOnChange(key = selected, scale = 1.15f),
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(
                                label,
                                color = fg,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        AnimatedContent(
            targetState = mode,
            transitionSpec = {
                fadeIn(tween(if (reduced) 90 else 200)) togetherWith
                    fadeOut(tween(if (reduced) 90 else 130))
            },
            label = "segmentedHint",
        ) { currentMode ->
            Text(
                if (currentMode == TrafficMode.VPN) {
                    stringResource(R.string.home_mode_vpn_hint)
                } else {
                    stringResource(R.string.home_mode_socks_hint, socksPort)
                },
                color = muted(dark),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                softWrap = true,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
    }
    }
}

/** Compact circular download/upload stats + duration/latency/method pill row. */
@Composable
fun HomeCircularStats(
    history: List<SpeedSample>,
    totalRx: Long,
    totalTx: Long,
    durationText: String,
    latencyMs: Long?,
    methodLabelText: String,
    dark: Boolean,
) {
    val last = history.lastOrNull()
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Compact true circles like the board (capped diameter, never the
        // huge ovals a full-width row produced); they shrink on 320dp.
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleStat(
                title = stringResource(R.string.speed_test_phase_down), down = true,
                value = Format.speed(last?.rxPerSec ?: 0.0),
                total = Format.bytes(totalRx),
                bytesPerSec = last?.rxPerSec ?: 0.0,
                dark = dark,
                modifier = Modifier.weight(1f, fill = false).widthIn(max = 154.dp),
            )
            CircleStat(
                title = stringResource(R.string.speed_test_phase_up), down = false,
                value = Format.speed(last?.txPerSec ?: 0.0),
                total = Format.bytes(totalTx),
                bytesPerSec = last?.txPerSec ?: 0.0,
                dark = dark,
                modifier = Modifier.weight(1f, fill = false).widthIn(max = 154.dp),
            )
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp)
                .softAppear(delayMillis = 150, rise = 8.dp)
                .clip(RoundedCornerShape(50))
                .background(cardBg(dark))
                .border(1.dp, hairline(dark), RoundedCornerShape(50))
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PillCell(stringResource(R.string.home_duration), durationText, Icons.Rounded.Schedule, dark, Modifier.weight(1f))
            PillDivider(dark)
            PillCell(
                stringResource(R.string.tunnel_latency),
                latencyMs?.let { "$it ms" } ?: "— ms",
                Icons.Rounded.GraphicEq,
                dark, Modifier.weight(1f),
            )
            PillDivider(dark)
            PillCell(stringResource(R.string.home_hero_tunnel), methodLabelText, Icons.Rounded.Shield, dark, Modifier.weight(1f))
        }
    }
}

@Composable
private fun PillCell(
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = muted(dark), modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                label, color = muted(dark), fontSize = 11.sp, lineHeight = 15.sp,
                textAlign = TextAlign.Center, softWrap = true,
            )
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            DigitRoll(
                text = value,
                style = androidx.compose.ui.text.TextStyle(
                    color = ink(dark),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                ),
                contentDescription = value,
            )
        }
    }
}

@Composable
private fun PillDivider(dark: Boolean) {
    Box(Modifier.width(1.dp).height(34.dp).background(hairline(dark)))
}

@Composable
private fun CircleStat(
    title: String,
    down: Boolean,
    value: String,
    total: String,
    bytesPerSec: Double,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    // Log-scale bottom arc like the board: 1 KB/s..100 MB/s -> 0..1 sweep.
    // The sweep (draw-phase read) and the numeral glide to each new sample
    // and snap under reduce-motion, instead of jumping once a second.
    val targetFrac = if (bytesPerSec <= 0.0) {
        0.05f
    } else {
        ((log10(bytesPerSec) - 3.0) / 5.0).toFloat().coerceIn(0.05f, 1f)
    }
    val fracState = rememberAnimatedFloatState(
        target = targetFrac,
        label = "statArc",
        stiffness = 320f,
    )
    val number = value.substringBefore(' ')
    val unit = value.substringAfter(' ', "")
    val numberValue = number.toFloatOrNull() ?: 0f
    val animatedNumber = rememberAnimatedFloatState(
        target = numberValue,
        label = "statNumber",
        stiffness = 320f,
    )
    val decimals = if (number.contains('.')) 1 else 0
    Box(
        modifier.aspectRatio(1f)
            .softAppear(delayMillis = if (down) 90 else 120, rise = 10.dp)
            .clip(CircleShape)
            .background(if (dark) Color(0xFF0C1016) else Color.White)
            .border(1.dp, hairline(dark), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize().padding(5.dp)) {
            val stroke = 4.dp.toPx()
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(stroke / 2, stroke / 2)
            // Board arc: only the bottom sweep is accent, over a faint track.
            drawArc(
                color = hairline(dark), startAngle = 25f, sweepAngle = 130f, useCenter = false,
                topLeft = topLeft, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round),
            )
            val frac = fracState.value
            drawArc(
                color = HomeTokens.Accent,
                startAngle = 90f - 65f * frac, sweepAngle = 130f * frac, useCenter = false,
                topLeft = topLeft, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (down) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                    null, tint = HomeTokens.Accent, modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    title, color = ink(dark), fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold, softWrap = true,
                )
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = String.format(
                            java.util.Locale.US,
                            "%.${decimals}f",
                            animatedNumber.value,
                        ),
                        color = ink(dark),
                        fontSize = 27.sp, lineHeight = 31.sp, fontWeight = FontWeight.ExtraBold,
                        softWrap = true,
                    )
                    if (unit.isNotBlank()) {
                        Spacer(Modifier.width(4.dp))
                        AnimatedContent(
                            targetState = unit,
                            transitionSpec = {
                                fadeIn(tween(160)) togetherWith fadeOut(tween(110))
                            },
                            label = "statUnit",
                            modifier = Modifier.padding(bottom = 4.dp),
                        ) { currentUnit ->
                            Text(
                                currentUnit, color = muted(dark), fontSize = 12.sp,
                                lineHeight = 16.sp,
                                fontWeight = FontWeight.Bold, softWrap = true,
                            )
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.home_total), color = muted(dark), fontSize = 11.sp, lineHeight = 15.sp,
                    softWrap = true,
                )
                Spacer(Modifier.width(4.dp))
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    DigitRoll(
                        text = total,
                        style = androidx.compose.ui.text.TextStyle(
                            color = muted(dark),
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                        ),
                        contentDescription = total,
                    )
                }
            }
        }
    }
}

/**
 * Board speed-test pill bar: blue «تست سرعت» button, live down/up values and
 * a static wave along the bottom. It is wired to the REAL existing speed
 * test card below (expands it and scrolls to it) - never a fake button.
 */
@Composable
fun HomeSpeedPill(
    downText: String,
    upText: String,
    dark: Boolean,
    onClick: () -> Unit,
) {
    val speedInteraction = remember { MutableInteractionSource() }
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp).heightIn(min = 64.dp)
            .softAppear(delayMillis = 180, rise = 8.dp)
            .softPressed(speedInteraction, pressedScale = 0.98f)
            .clip(RoundedCornerShape(50))
            .background(cardBg(dark))
            .border(1.dp, hairline(dark), RoundedCornerShape(50))
            .clickable(interactionSource = speedInteraction, indication = null) { onClick() },
    ) {
        // Blue arc hugging the visual-left edge, like the reference.
        Canvas(Modifier.width(64.dp).height(64.dp).align(Alignment.CenterEnd)) {
            drawArc(
                color = HomeTokens.Accent,
                startAngle = 90f, sweepAngle = 180f, useCenter = false,
                topLeft = Offset(6.dp.toPx(), 6.dp.toPx()),
                size = Size(size.height - 12.dp.toPx(), size.height - 12.dp.toPx()),
                style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        // Static wave hugging the bottom edge, like the board.
        Canvas(Modifier.fillMaxWidth().height(16.dp).align(Alignment.BottomCenter)) {
            val path = Path()
            val midY = size.height * 0.55f
            val amp = size.height * 0.42f
            path.moveTo(0f, midY)
            val steps = 6
            for (i in 1..steps) {
                val x0 = size.width * (i - 1) / steps
                val x1 = size.width * i / steps
                val dir = if (i % 2 == 1) -1f else 1f
                path.cubicTo(
                    x0 + (x1 - x0) * 0.33f, midY + dir * amp,
                    x0 + (x1 - x0) * 0.66f, midY + dir * amp,
                    x1, midY,
                )
            }
            drawPath(
                path,
                color = HomeTokens.Accent.copy(alpha = if (dark) 0.65f else 0.55f),
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(50))
                    .background(HomeTokens.Accent)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Speed, null, tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.speed_test_title), color = Color.White, fontSize = 13.sp,
                        fontWeight = FontWeight.Bold, softWrap = true,
                    )
                }
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Box(
                    Modifier.weight(1f).padding(bottom = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    DigitRoll(
                        text = "$downText ↓  $upText ↑",
                        style = androidx.compose.ui.text.TextStyle(
                            color = ink(dark),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        ),
                        contentDescription = "$downText ↓  $upText ↑",
                    )
                }
            }
        }
    }
}

/** Stadium active-config row: method avatar, name, method · peer, check. */
@Composable
fun HomeActiveConfigPill(profile: Profile, dark: Boolean, onClick: () -> Unit) {
    val configInteraction = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp).heightIn(min = 72.dp)
            .softAppear(delayMillis = 210, rise = 8.dp)
            .softPressed(configInteraction, pressedScale = 0.98f)
            .clip(RoundedCornerShape(50)).background(cardBg(dark))
            .border(1.dp, hairline(dark), RoundedCornerShape(50))
            .clickable(interactionSource = configInteraction, indication = null) { onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box {
            MethodAvatar(profile.method, 48.dp)
            Box(
                Modifier.align(Alignment.BottomEnd).offset(x = 3.dp, y = 3.dp)
                    .size(18.dp).clip(CircleShape)
                    .background(HomeTokens.Mint)
                    .border(2.dp, cardBg(dark), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(11.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.home_active_config), color = muted(dark), fontSize = 11.sp, lineHeight = 15.sp, softWrap = true,
            )
            AnimatedContent(
                targetState = profile.name,
                transitionSpec = {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                },
                label = "activeConfigName",
            ) { name ->
                Text(
                    name, color = ink(dark), fontSize = 15.sp, lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold, softWrap = true,
                )
            }
            val subtitle = when {
                profile.peer.isNotBlank() -> profile.methodLabel + " · " + profile.peer
                profile.name.equals(profile.methodLabel, ignoreCase = true) -> stringResource(R.string.home_ready_to_connect)
                else -> profile.methodLabel
            }
            Text(
                subtitle,
                color = muted(dark), fontSize = 12.sp, lineHeight = 16.sp, softWrap = true,
            )
        }
        Box(
            Modifier.size(38.dp).clip(CircleShape)
                .background(HomeTokens.Accent.copy(alpha = if (dark) 0.18f else 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, null, tint = HomeTokens.Accent, modifier = Modifier.size(21.dp))
        }
    }
}

/** Ticket exit card, connected only: perforated stub + exit facts. */
@Composable
fun HomeExitTicket(
    ip: String,
    countryLabel: String,
    warpOn: Boolean,
    colo: String,
    leakLabel: String,
    dark: Boolean,
    onCopyIp: (String) -> Unit,
) {
    // Ticket silhouette: rounded card with semicircular notches where the
    // perforated stub (visual left) meets the body, like the board.
    val density = LocalDensity.current
    val shape = remember(density) {
        GenericShape { size, _ ->
            val w = size.width
            val h = size.height
            val r = with(density) { 24.dp.toPx() }
            // Stub is fixed-width on the visual left: padding + signal + gap.
            val notchX = with(density) { 53.dp.toPx() }
            val notchR = with(density) { 9.dp.toPx() }
            moveTo(r, 0f)
            lineTo(notchX - notchR, 0f)
            arcTo(
                androidx.compose.ui.geometry.Rect(
                    notchX - notchR, -notchR, notchX + notchR, notchR,
                ),
                180f, -180f, false,
            )
            lineTo(w - r, 0f)
            quadraticTo(w, 0f, w, r)
            lineTo(w, h - r)
            quadraticTo(w, h, w - r, h)
            lineTo(notchX + notchR, h)
            arcTo(
                androidx.compose.ui.geometry.Rect(
                    notchX - notchR, h - notchR, notchX + notchR, h + notchR,
                ),
                0f, -180f, false,
            )
            lineTo(r, h)
            quadraticTo(0f, h, 0f, h - r)
            lineTo(0f, r)
            quadraticTo(0f, 0f, r, 0f)
            close()
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp).heightIn(min = 96.dp)
            .softAppear(delayMillis = 240, rise = 10.dp)
            .clip(shape).background(cardBg(dark))
            .border(1.dp, hairline(dark), shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape)
                .background(HomeTokens.Accent.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Place, null, tint = HomeTokens.Accent, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(stringResource(R.string.home_exit_ip), color = muted(dark), fontSize = 11.sp, lineHeight = 15.sp, softWrap = true)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                AnimatedContent(
                    targetState = ip.ifBlank { "—" },
                    transitionSpec = {
                        fadeIn(tween(200)) togetherWith fadeOut(tween(130))
                    },
                    label = "exitIp",
                ) { currentIp ->
                    Text(
                        currentIp, color = ink(dark), fontFamily = FontFamily.Monospace,
                        fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold,
                        softWrap = true,
                        modifier = Modifier.clickable(
                            enabled = currentIp != "—",
                        ) { onCopyIp(currentIp) },
                    )
                }
            }
            Text(
                countryLabel, color = ink(dark), fontSize = 13.sp, lineHeight = 17.sp,
                fontWeight = FontWeight.SemiBold, softWrap = true,
            )
            Text(
                stringResource(if (warpOn) R.string.warp_status_on else R.string.warp_status_off) +
                    if (colo.isNotBlank()) stringResource(R.string.home_cloudflare_edge_fmt, colo) else "",
                color = muted(dark), fontSize = 12.sp, lineHeight = 17.sp, softWrap = true,
            )
            Text(
                stringResource(R.string.home_leak_check_fmt, leakLabel),
                color = muted(dark), fontSize = 12.sp, lineHeight = 17.sp, softWrap = true,
            )
        }
        // Perforated stub edge.
        Canvas(Modifier.width(2.dp).height(72.dp)) {
            drawLine(
                color = hairline(dark),
                start = Offset(size.width / 2, 0f),
                end = Offset(size.width / 2, size.height),
                strokeWidth = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())),
            )
        }
        SignalBars()
    }
}

@Composable
private fun SignalBars() {
    Canvas(Modifier.size(width = 24.dp, height = 20.dp)) {
        val heights = listOf(0.35f, 0.55f, 0.78f, 1f)
        heights.forEachIndexed { i, h ->
            val bw = 4.dp.toPx()
            val x = i * (bw + 2.5.dp.toPx())
            drawRoundRect(
                color = HomeTokens.Mint,
                topLeft = Offset(x, size.height * (1 - h)),
                size = Size(bw, size.height * h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
            )
        }
    }
}

/**
 * Screenshot-harness nav mirroring the real liquid-bulge bar in NavBar.kt:
 * one pill silhouette whose top edge swells ~22dp over the selected slot,
 * selected icon + label risen into the bulge, the rest centred in the pill.
 * Static (home selected); the real bar springs between slots.
 */
@Composable
fun HomeBottomNav(dark: Boolean) {
    val items = listOf(
        Triple(stringResource(R.string.tab_home), Icons.Rounded.Home, true),
        Triple(stringResource(R.string.tab_profiles), Icons.Filled.Public, false),
        Triple(stringResource(R.string.tab_logs), Icons.AutoMirrored.Rounded.Article, false),
        Triple(stringResource(R.string.tab_settings), Icons.Rounded.Settings, false),
    )
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val barColor = if (dark) Color(0xFF14171C) else Color.White
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(84.dp)
            .drawBehind {
                val bulgeH = 22.dp.toPx()
                val barTop = bulgeH
                val barBottom = size.height
                val radius = (barBottom - barTop) / 2f
                val slotW = (size.width - 12.dp.toPx()) / items.size
                val logicalCx = 6.dp.toPx() + slotW * 0.5f
                val cx = if (rtl) size.width - logicalCx else logicalCx
                val halfW = 34.dp.toPx()
                fun bump(x: Float): Float {
                    val t = (x - cx) / halfW
                    if (t <= -1f || t >= 1f) return 0f
                    val c = (kotlin.math.cos(Math.PI * t).toFloat() + 1f) / 2f
                    return Math.pow(c.toDouble(), 1.12).toFloat()
                }
                fun pillTop(x: Float): Float = when {
                    x < radius -> {
                        val dx = radius - x
                        barTop + radius -
                            kotlin.math.sqrt((radius * radius - dx * dx).coerceAtLeast(0f))
                    }
                    x > size.width - radius -> {
                        val dx = x - (size.width - radius)
                        barTop + radius -
                            kotlin.math.sqrt((radius * radius - dx * dx).coerceAtLeast(0f))
                    }
                    else -> barTop
                }
                fun pillBottom(x: Float): Float = when {
                    x < radius -> {
                        val dx = radius - x
                        barBottom - radius +
                            kotlin.math.sqrt((radius * radius - dx * dx).coerceAtLeast(0f))
                    }
                    x > size.width - radius -> {
                        val dx = x - (size.width - radius)
                        barBottom - radius +
                            kotlin.math.sqrt((radius * radius - dx * dx).coerceAtLeast(0f))
                    }
                    else -> barBottom
                }
                val path = Path()
                val step = 2.dp.toPx()
                var x = 0f
                path.moveTo(0f, pillTop(0f) - bulgeH * bump(0f))
                while (x < size.width) {
                    x = (x + step).coerceAtMost(size.width)
                    path.lineTo(x, pillTop(x) - bulgeH * bump(x))
                }
                x = size.width
                path.lineTo(x, pillBottom(x))
                while (x > 0f) {
                    x = (x - step).coerceAtLeast(0f)
                    path.lineTo(x, pillBottom(x))
                }
                path.close()
                drawPath(path, barColor)
                drawPath(path, hairline(dark), style = Stroke(width = 1.dp.toPx()))
            },
    ) {
        Row(
            Modifier.fillMaxWidth().height(84.dp).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            items.forEach { (label, icon, selected) ->
                Box(
                    Modifier.weight(1f).height(84.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Column(
                        Modifier.height(62.dp)
                            .graphicsLayer {
                                if (selected) {
                                    translationY = -20.dp.toPx()
                                    scaleX = 1.07f
                                    scaleY = 1.07f
                                }
                            }
                            .padding(horizontal = 2.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            icon, null,
                            tint = if (selected) ink(dark) else muted(dark),
                            modifier = Modifier.size(24.dp),
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            label,
                            color = if (selected) ink(dark) else muted(dark),
                            fontSize = 11.sp, lineHeight = 14.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            textAlign = TextAlign.Center, softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

/** Country code helper kept for the exit ticket label. */
fun homeCountryCode(ipLoc: String, profile: Profile?): String {
    val fromIp = ipLoc.trim().uppercase()
    if (fromIp.length == 2 && Countries.hasFlag(fromIp)) return fromIp
    val exit = profile?.exitLoc?.split(",")?.firstOrNull()?.trim()?.uppercase().orEmpty()
    if (exit.length == 2 && Countries.hasFlag(exit)) return exit
    return ""
}

@Composable
fun rememberHomeDark(): Boolean {
    val bg = MaterialTheme.colorScheme.background
    return (bg.red * 0.299f + bg.green * 0.587f + bg.blue * 0.114f) < 0.5f ||
        isSystemInDarkTheme() && bg == Color.Black
}
