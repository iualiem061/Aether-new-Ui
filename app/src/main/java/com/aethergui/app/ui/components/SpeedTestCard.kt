package com.aethergui.app.ui.components

import android.graphics.Paint
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.R
import com.aethergui.app.core.SpeedTest
import com.aethergui.app.core.TrafficMode
import com.aethergui.app.ui.motion.DigitRoll
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.ui.motion.ExpandableChevron
import com.aethergui.app.ui.motion.ambientPeriodScale
import com.aethergui.app.ui.motion.livelyGlowPulse
import com.aethergui.app.ui.motion.rememberBreathing
import com.aethergui.app.ui.motion.accordionEnter
import com.aethergui.app.ui.motion.accordionExit
import com.aethergui.app.ui.motion.softPressed
import com.aethergui.app.ui.motion.rememberDeviceTier
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.motion.softPulse
import com.aethergui.app.ui.theme.AetherTextStyles
import com.aethergui.app.ui.theme.aetherModule
import com.aethergui.app.util.Format
import kotlin.math.max

/**
 * v1.1.0: the redesigned speed test card - the user's "sliding" gauge. The
 * 270-degree dial is gone; in its place an honest full-width horizontal bar:
 *
 *  - a quiet neutral rail with a primary->tertiary gradient fill whose width
 *    is the SAME log mapping the old needle used (1 KB/s .. 1 GB/s), with a
 *    bright haloed tip dot riding the fill's end;
 *  - real tick marks under the bar at 1/10/100 KB, 1/10/100 MB and 1 GB,
 *    with short mono labels under the three majors (100KB, 10MB, 1GB);
 *  - a true sparkline: the last 40 liveBps samples of the CURRENT pass,
 *    every one of them collected from the engine's own StateFlow - nothing
 *    simulated, smoothed or interpolated, emptied the moment a new pass
 *    starts;
 *  - a three-step phase stepper (ping / download / upload): finished steps
 *    fill with the accent, the active step breathes softly, future steps
 *    stay quiet, each carrying the value that already landed or "-".
 *
 * The honesty law is unchanged and absolute: every number shown comes from
 * SpeedTest.state - the live wire speed while a pass runs, the settled
 * result once done, "-" when nothing is measured yet. The engine itself
 * (Cloudflare, through the active tunnel) is untouched above this file.
 * Reduced motion freezes the breathing and snaps the fill; the numbers
 * keep flowing.
 *
 * v1.1.4, the user's «کشویی گزینه‌ای» request: the whole card is now an
 * accordion. Collapsed it stays one quiet header row - name plus the honest
 * one-line summary of whatever has really been measured ("-" before any
 * measurement, never a made-up number). Expanding reveals the full gauge,
 * the stepper and the sparkline. The state survives recomposition and
 * process death (rememberSaveable); a run started while collapsed would
 * keep flowing unseen, so the header summary carries the live number.
 */
@Composable
fun SpeedTestCard(
    mode: TrafficMode,
    socksPort: Int,
    modifier: Modifier = Modifier,
    expandedOverride: Boolean? = null,
    onExpandedChange: ((Boolean) -> Unit)? = null,
) {
    val state by SpeedTest.state.collectAsStateWithLifecycle()
    val scheme = MaterialTheme.colorScheme
    val haptic = rememberHaptics()
    val reduced = rememberReducedMotion()
    val tier = rememberDeviceTier()

    // v1.1.4: the accordion state. Collapsed by default - the test is an
    // option the person opens when they want it, not a permanent billboard.
    var expandedState by rememberSaveable { mutableStateOf(false) }
    val expanded = expandedOverride ?: expandedState
    fun setExpanded(value: Boolean) {
        expandedState = value
        onExpandedChange?.invoke(value)
    }

    val running = state.phase == SpeedTest.Phase.PING ||
        state.phase == SpeedTest.Phase.DOWNLOAD ||
        state.phase == SpeedTest.Phase.UPLOAD

    val phaseLabel = when (state.phase) {
        SpeedTest.Phase.PING -> stringResource(R.string.speed_test_phase_ping)
        SpeedTest.Phase.DOWNLOAD -> stringResource(R.string.speed_test_phase_down)
        SpeedTest.Phase.UPLOAD -> stringResource(R.string.speed_test_phase_up)
        // v1.1.0: DONE finally says "finished" instead of borrowing the
        // connection status word.
        SpeedTest.Phase.DONE -> stringResource(R.string.speed_test_done)
        SpeedTest.Phase.FAILED -> stringResource(R.string.speed_test_failed)
        SpeedTest.Phase.IDLE -> stringResource(R.string.speed_test_hint)
    }

    // The sparkline buffer: samples of liveBps of the CURRENT pass only,
    // collected straight from the engine's StateFlow (the sole data
    // source), capped at the last 40, emptied when a new pass begins.
    val samples = remember { mutableStateListOf<Double>() }
    var lastPhase by remember { mutableStateOf(SpeedTest.Phase.IDLE) }
    LaunchedEffect(Unit) {
        SpeedTest.state.collect { s ->
            if (s.phase != lastPhase) {
                if (s.phase == SpeedTest.Phase.DOWNLOAD || s.phase == SpeedTest.Phase.UPLOAD) {
                    samples.clear()
                }
                lastPhase = s.phase
            }
            if ((s.phase == SpeedTest.Phase.DOWNLOAD || s.phase == SpeedTest.Phase.UPLOAD) &&
                s.liveBps > 0
            ) {
                if (samples.size >= SPARK_SAMPLES) samples.removeAt(0)
                samples.add(s.liveBps)
            }
        }
    }

    // What the big numeral shows: the live wire speed while a pass runs,
    // the settled download result afterwards, an honest "-" at rest.
    val headline = when {
        state.phase == SpeedTest.Phase.DOWNLOAD || state.phase == SpeedTest.Phase.UPLOAD ->
            Format.speed(state.liveBps)
        state.downBps > 0 -> Format.speed(state.downBps)
        else -> "-"
    }
    val fillTarget = when {
        running -> SpeedTest.gaugeFraction(state.liveBps)
        else -> SpeedTest.gaugeFraction(state.downBps)
    }
    val fillState = animateFloatAsState(
        targetValue = fillTarget,
        animationSpec = if (reduced) {
            tween(0)
        } else {
            spring(
                dampingRatio = 0.9f,
                stiffness = Spring.StiffnessMedium * tier.ambientPeriodScale,
            )
        },
        label = "speed-fill",
    )
    // One shared breath for the whole card: only alive while a pass runs,
    // zero otherwise (and always zero under reduced motion).
    val breath = if (running && !reduced) rememberBreathing(1_900) else 0f

    // v1.1.4: the collapsed header's one honest line. Live while a pass
    // runs, the settled trio afterwards, the plain hint before any
    // measurement - a "-" or a blank, never a fabricated number.
    val headerSummary = when {
        running -> buildString {
            append(phaseLabel)
            if (state.liveBps > 0) {
                append(" · ")
                append(Format.speed(state.liveBps))
            }
        }
        state.pingMs > 0 || state.downBps > 0 || state.upBps > 0 ->
            listOfNotNull(
                state.pingMs.takeIf { it > 0 }?.let { SpeedTest.ms(it) },
                state.downBps.takeIf { it > 0 }?.let { Format.speed(it) },
                state.upBps.takeIf { it > 0 }?.let { Format.speed(it) },
            ).joinToString(" · ")
        else -> stringResource(R.string.speed_test_hint)
    }

    Box(
        modifier
            .livelyGlowPulse(active = running)
            .aetherModule(),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // v1.1.4: the collapsible header - the test's name and its honest
            // one-line summary, one tap unfolds the full instrument.
            val headerInteraction = androidx.compose.runtime.remember {
                androidx.compose.foundation.interaction.MutableInteractionSource()
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .softPressed(headerInteraction, pressedScale = 0.98f)
                    .clickable(
                        interactionSource = headerInteraction,
                        indication = null,
                    ) {
                        haptic(ExpressiveHaptic.Tap)
                        setExpanded(!expanded)
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Speed,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.speed_test_title),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                    )
                    Text(
                        text = headerSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                ExpandableChevron(expanded = expanded)
            }

            // The full instrument: gauge, stepper, sparkline, chips - unfolds
            // with a soft vertical grow, folds back with a quiet shrink.
            AnimatedVisibility(
                visible = expanded,
                enter = accordionEnter(),
                exit = accordionExit(),
            ) {
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
            Spacer(Modifier.height(16.dp))

            // The rolling numeral - the live wire speed while a pass runs,
            // the settled result once done, "-" while idle.
            DigitRoll(
                text = headline,
                style = AetherTextStyles.numeralSmall.copy(color = scheme.onSurface),
            )
            Text(
                text = phaseLabel,
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 24.dp),
            )

            Spacer(Modifier.height(14.dp))

            // The go/stop knob.
            FilledIconButton(
                onClick = {
                    haptic(if (running) ExpressiveHaptic.Stop else ExpressiveHaptic.Start)
                    if (running) {
                        SpeedTest.cancel()
                    } else {
                        SpeedTest.start(mode, socksPort)
                    }
                },
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (running) scheme.errorContainer else scheme.primary,
                    contentColor = if (running) scheme.onErrorContainer else scheme.onPrimary,
                ),
                modifier = Modifier.size(52.dp),
            ) {
                Icon(
                    imageVector = if (running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(
                        if (running) R.string.speed_test_stop else R.string.speed_test_start,
                    ),
                    modifier = Modifier.size(26.dp),
                )
            }

            Spacer(Modifier.height(18.dp))

            // The three-step phase stepper: landed values under each step.
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                StepMark(
                    label = stringResource(R.string.speed_test_phase_ping),
                    value = if (state.pingMs > 0) SpeedTest.ms(state.pingMs) else "-",
                    active = running && state.phase == SpeedTest.Phase.PING,
                    done = state.pingMs > 0,
                    breath = softPulse(breath),
                    modifier = Modifier.weight(1f),
                )
                StepMark(
                    label = stringResource(R.string.speed_test_phase_down),
                    value = if (state.downBps > 0) Format.speed(state.downBps) else "-",
                    active = running && state.phase == SpeedTest.Phase.DOWNLOAD,
                    done = state.downBps > 0,
                    breath = softPulse(breath),
                    modifier = Modifier.weight(1f),
                )
                StepMark(
                    label = stringResource(R.string.speed_test_phase_up),
                    value = if (state.upBps > 0) Format.speed(state.upBps) else "-",
                    active = running && state.phase == SpeedTest.Phase.UPLOAD,
                    done = state.upBps > 0,
                    breath = softPulse(breath),
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(14.dp))

            // The sliding gauge itself. Data is world-read: the bar, its
            // ticks and its labels stay LTR in Persian/Arabic too, like
            // every other chart in the app.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                val tick = scheme.onSurfaceVariant
                val labelColor = scheme.onSurfaceVariant
                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .height(40.dp),
                ) {
                    val barHeight = 14.dp.toPx()
                    val barRadius = CornerRadius(barHeight / 2f, barHeight / 2f)
                    val railColor = scheme.surfaceContainerHighest
                    val gradient = Brush.horizontalGradient(
                        listOf(scheme.primary, scheme.primary, scheme.tertiary),
                        startX = 0f,
                        endX = size.width,
                    )

                    // Rail: the quiet neutral track.
                    drawRoundRect(
                        color = railColor.copy(alpha = 0.55f),
                        cornerRadius = barRadius,
                        size = Size(size.width, barHeight),
                    )
                    // Fill: the log-mapped value, the same honest span the
                    // dial used (1 KB/s .. 1 GB/s).
                    val w = size.width * fillState.value.coerceIn(0f, 1f)
                    if (w > 0f) {
                        drawRoundRect(
                            brush = gradient,
                            cornerRadius = barRadius,
                            size = Size(max(w, barHeight), barHeight),
                        )
                        // The bright tip dot riding the fill's end, with
                        // its soft halo - the dial's tip, kept.
                        val tip = Offset(w - barHeight / 2f, barHeight / 2f)
                        drawCircle(scheme.primary.copy(alpha = 0.28f), radius = 8.dp.toPx(), center = tip)
                        drawCircle(Color.White, radius = 3.dp.toPx(), center = tip)
                    }

                    // Ticks: 1/10/100 KB, 1/10/100 MB, 1 GB, on the same
                    // log mapping; labels only under the three majors.
                    val tickTop = barHeight + 5.dp.toPx()
                    val tickBottomMinor = tickTop + 3.dp.toPx()
                    val tickBottomMajor = tickTop + 5.dp.toPx()
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        textSize = 9.dp.toPx()
                        color = labelColor.copy(alpha = 0.85f).toArgb()
                    }
                    GAUGE_TICKS.forEach { (bps, label) ->
                        val x = SpeedTest.gaugeFraction(bps) * size.width
                        val major = label != null
                        drawLine(
                            color = if (major) tick else tick.copy(alpha = 0.45f),
                            start = Offset(x, tickTop),
                            end = Offset(x, if (major) tickBottomMajor else tickBottomMinor),
                            strokeWidth = (if (major) 1.6f else 1f).dp.toPx() / 2f,
                            cap = StrokeCap.Round,
                        )
                        if (major) {
                            val text = label!!
                            val half = paint.measureText(text) / 2f
                            drawContext.canvas.nativeCanvas
                                .drawText(text, x - half, tickBottomMajor + 9.dp.toPx(), paint)
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            // The true sparkline: up to the last 40 real liveBps samples
            // of the current pass, straight from the engine's StateFlow.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                val line = scheme.primary
                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .height(34.dp),
                ) {
                    if (samples.size < 2) return@Canvas
                    // Right-aligned rolling window: the newest sample sits
                    // on the right edge, the chart slides as the pass runs.
                    val stepX = size.width / (SPARK_SAMPLES - 1)
                    val newest = samples.size - 1
                    val points = samples.mapIndexed { i, bps ->
                        val x = size.width - (newest - i) * stepX
                        val y = size.height - SpeedTest.gaugeFraction(bps) * size.height * 0.9f
                        Offset(x, y)
                    }
                    // The thin honest line, 2dp, round-joined.
                    for (i in 0 until points.size - 1) {
                        drawLine(
                            color = line,
                            start = points[i],
                            end = points[i + 1],
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                    // A quiet dot on the newest sample so "live" reads.
                    drawCircle(line, radius = 2.5.dp.toPx(), center = points.last())
                }
            }

            Spacer(Modifier.height(14.dp))

            // The three settled results, once each one lands.
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ResultChip(
                    label = stringResource(R.string.speed_test_phase_ping),
                    value = if (state.pingMs > 0) SpeedTest.ms(state.pingMs) else "-",
                    tint = scheme.secondary,
                    modifier = Modifier.weight(1f),
                )
                ResultChip(
                    label = stringResource(R.string.down_speed),
                    value = if (state.downBps > 0) Format.speed(state.downBps) else "-",
                    tint = scheme.primary,
                    modifier = Modifier.weight(1f),
                )
                ResultChip(
                    label = stringResource(R.string.up_speed),
                    value = if (state.upBps > 0) Format.speed(state.upBps) else "-",
                    tint = scheme.tertiary,
                    modifier = Modifier.weight(1f),
                )
            }

            // A failed run says so, quietly, under the chips.
            if (state.phase == SpeedTest.Phase.FAILED && state.error != null) {
                Text(
                    text = stringResource(
                        if (state.error == SpeedTest.ERROR_TUNNEL_REQUIRED) {
                            R.string.speed_test_needs_tunnel
                        } else {
                            R.string.speed_test_failed
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
                }
            }
        }
    }
}

/** One quiet result chip: eyebrow label over the value, on a soft tile. */
@Composable
private fun ResultChip(
    label: String,
    value: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.66f))
            .padding(vertical = 8.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Text(
            text = value,
            style = AetherTextStyles.dataSmall.copy(color = tint),
            maxLines = 1,
        )
    }
}

/** One step of the phase stepper: a status dot, the phase word, the value. */
@Composable
private fun StepMark(
    label: String,
    value: String,
    active: Boolean,
    done: Boolean,
    breath: Float,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val dotColor = when {
        active -> scheme.primary
        done -> scheme.primary
        else -> scheme.outlineVariant
    }
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // The step dot: breathing while its phase runs, a soft ring once
        // landed, quiet otherwise.
        Box(contentAlignment = Alignment.Center) {
            if (active) {
                Box(
                    Modifier
                        .size((12 + 4 * breath).dp)
                        .clip(CircleShape)
                        .background(scheme.primary.copy(alpha = (0.28f * (1f - breath)).coerceAtLeast(0.08f))),
                )
            }
            Box(
                Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active || done) scheme.onSurface else scheme.onSurfaceVariant,
            maxLines = 1,
        )
        Text(
            text = value,
            style = AetherTextStyles.dataSmall.copy(
                color = when {
                    active -> scheme.primary
                    done -> scheme.onSurface
                    else -> scheme.onSurfaceVariant.copy(alpha = 0.6f)
                },
            ),
            maxLines = 1,
        )
    }
}

/** The tick ladder of the horizontal gauge: bps -> major label (null = minor). */
private val GAUGE_TICKS: List<Pair<Double, String?>> = listOf(
    1_024.0 to null,          // 1 KB/s
    10_240.0 to null,        // 10 KB/s
    102_400.0 to "100KB",    // 100 KB/s (major)
    1_048_576.0 to null,     // 1 MB/s
    10_485_760.0 to "10MB",  // 10 MB/s (major)
    104_857_600.0 to null,   // 100 MB/s
    1_000_000_000.0 to "1GB", // 1 GB/s (major) - the mapping's honest ceiling
)

/** How many live samples the sparkline keeps. */
private const val SPARK_SAMPLES = 40
