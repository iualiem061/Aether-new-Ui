package com.aethergui.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.R
import com.aethergui.app.core.SpeedTest
import com.aethergui.app.core.TrafficMode
import com.aethergui.app.ui.motion.DigitRoll
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.ui.motion.ambientPeriodScale
import com.aethergui.app.ui.motion.livelyGlowPulse
import com.aethergui.app.ui.motion.rememberDeviceTier
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.theme.AetherTextStyles
import com.aethergui.app.ui.theme.auroraCard
import com.aethergui.app.util.Format
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * v1.0.26: the real speed test card, the user's "add a real speed test
 * option" - the 270-degree ticked dial gauge the ZedSecure tools page wears,
 * drawn by hand on one Canvas:
 *
 *  - a quiet full track with thirty real ticks (every fifth one long),
 *  - the value arc sweeping through the primary->tertiary gradient on a
 *    soft spring, its bright tip dot riding the dial,
 *  - the log-scaled needle honest about its span: 1 KB/s and 1 GB/s both
 *    sit on the same dial without lying about the middle,
 *  - the big rolling numeral in the centre - the LIVE wire speed while a
 *    pass runs (DigitRoll, the same odometer the stats module uses), the
 *    settled result once done.
 *
 * The run itself is SpeedTest's (Cloudflare, through the active tunnel);
 * this card only starts and stops it and renders its StateFlow. Reduced
 * motion freezes the glow and snaps the needle; the numbers stay honest.
 */
@Composable
fun SpeedTestCard(
    mode: TrafficMode,
    socksPort: Int,
    modifier: Modifier = Modifier,
) {
    val state by SpeedTest.state.collectAsStateWithLifecycle()
    val scheme = MaterialTheme.colorScheme
    val haptic = rememberHaptics()
    val reduced = rememberReducedMotion()
    val tier = rememberDeviceTier()

    val running = state.phase == SpeedTest.Phase.PING ||
        state.phase == SpeedTest.Phase.DOWNLOAD ||
        state.phase == SpeedTest.Phase.UPLOAD

    val phaseLabel = when (state.phase) {
        SpeedTest.Phase.PING -> stringResource(R.string.speed_test_phase_ping)
        SpeedTest.Phase.DOWNLOAD -> stringResource(R.string.speed_test_phase_down)
        SpeedTest.Phase.UPLOAD -> stringResource(R.string.speed_test_phase_up)
        SpeedTest.Phase.DONE -> stringResource(R.string.status_connected)
        SpeedTest.Phase.FAILED -> stringResource(R.string.speed_test_failed)
        SpeedTest.Phase.IDLE -> stringResource(R.string.speed_test_hint)
    }

    // What the big numeral shows: the live wire speed while a pass runs,
    // the settled download result afterwards.
    val headline = when {
        state.phase == SpeedTest.Phase.DOWNLOAD || state.phase == SpeedTest.Phase.UPLOAD ->
            Format.speed(state.liveBps)
        state.downBps > 0 -> Format.speed(state.downBps)
        else -> "-"
    }
    val needleTarget = when {
        running -> SpeedTest.gaugeFraction(state.liveBps)
        else -> SpeedTest.gaugeFraction(state.downBps)
    }
    val needle by animateFloatAsState(
        targetValue = needleTarget,
        animationSpec = if (reduced) {
            tween(0)
        } else {
            spring(
                dampingRatio = Spring.DampingRatioLowBouncy * 0.8f,
                stiffness = Spring.StiffnessMedium * tier.ambientPeriodScale,
            )
        },
        label = "speed-needle",
    )

    Box(
        modifier
            .livelyGlowPulse(active = running)
            .auroraCard(),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Title row: the test's name and its honest one-line promise.
            Row(
                Modifier.fillMaxWidth(),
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
                        maxLines = 1,
                    )
                    Text(
                        text = stringResource(R.string.speed_test_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // The dial + the rolling numeral in its centre + the go/stop
            // knob under it, all one island.
            Box(contentAlignment = Alignment.Center) {
                GaugeDial(
                    fraction = needle,
                    running = running && !reduced,
                    modifier = Modifier.size(216.dp),
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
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
                    Spacer(Modifier.height(12.dp))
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
                }
            }

            Spacer(Modifier.height(14.dp))

            // The three results, once each one lands: ping, down, up.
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
                    text = stringResource(R.string.speed_test_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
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

/**
 * The 270-degree dial, drawn by hand (the NoirToolsSpeedTest gauge shape):
 * a 135-degree start, twelve dp round-cap track, thirty real ticks with
 * every fifth one long and bright, the value arc through the scheme's own
 * primary->tertiary gradient, a soft glow arc under it while the test
 * runs, and the bright tip dot riding the sweep.
 */
@Composable
private fun GaugeDial(
    fraction: Float,
    running: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val track = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f)
    val tick = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier) {
        val stroke = 12.dp.toPx()
        val sweep = 270f
        val start = 135f
        val radius = size.minDimension / 2f - stroke
        val center = Offset(size.width / 2f, size.height / 2f)

        // Track.
        rotate(start, pivot = center) {
            drawArc(
                color = track,
                startAngle = 0f,
                sweepAngle = sweep,
                useCenter = false,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }

        // Ticks: thirty, the majors every fifth.
        val tickCount = 30
        repeat(tickCount) { i ->
            val major = i % 5 == 0
            val angle = Math.toRadians((start + sweep * i / (tickCount - 1).toDouble()) - 90.0)
            val outer = radius + stroke * 0.78f
            val len = if (major) stroke * 0.42f else stroke * 0.22f
            val width = if (major) stroke * 0.08f else stroke * 0.05f
            val a = Offset(
                center.x + (outer - len) * cos(angle).toFloat(),
                center.y + (outer - len) * sin(angle).toFloat(),
            )
            val b = Offset(
                center.x + outer * cos(angle).toFloat(),
                center.y + outer * sin(angle).toFloat(),
            )
            drawLine(
                color = if (major) tick else tick.copy(alpha = 0.45f),
                start = a,
                end = b,
                strokeWidth = width,
                cap = StrokeCap.Round,
            )
        }

        // Value arc: the swept gradient + the soft glow while running.
        if (fraction > 0.004f) {
            val sweepValue = sweep * min(fraction, 1f)
            if (running) {
                rotate(start, pivot = center) {
                    drawArc(
                        color = scheme.primary.copy(alpha = 0.16f),
                        startAngle = 0f,
                        sweepAngle = sweepValue,
                        useCenter = false,
                        style = Stroke(stroke * 2.4f, cap = StrokeCap.Round),
                    )
                }
            }
            rotate(start, pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(
                        listOf(scheme.primary, scheme.primary, scheme.tertiary),
                    ),
                    startAngle = 0f,
                    sweepAngle = sweepValue,
                    useCenter = false,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
            // The tip dot riding the sweep's end.
            val tipAngle = Math.toRadians((start + sweepValue - 90.0).toDouble())
            val tip = Offset(
                center.x + radius * cos(tipAngle).toFloat(),
                center.y + radius * sin(tipAngle).toFloat(),
            )
            drawCircle(scheme.primary.copy(alpha = 0.28f), radius = stroke * 0.7f, center = tip)
            drawCircle(Color.White, radius = stroke * 0.28f, center = tip)
        }
    }
}
