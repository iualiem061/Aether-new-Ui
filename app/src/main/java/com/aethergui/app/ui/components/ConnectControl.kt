@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.aethergui.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.rememberBreathing
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.motion.statePulse
import com.aethergui.app.ui.theme.auroraCard
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The home hero, v1.0.11 "Aurora Slider": a solid, quiet card carrying a
 * rolling sine track and a glowing power knob. Drag the knob across the wave
 * to connect, drag it back (or tap anywhere on the track) to disconnect.
 *
 * Details that make it feel alive without ever shouting:
 *  - the wave keeps rolling slowly even while idle (its phase drifts, 9s a
 *    lap) so the control never looks frozen;
 *  - while the tunnel is negotiated a comet highlight travels the wave;
 *  - once connected the wave fills with an accent gradient that follows the
 *    knob, and a soft light band sweeps across the card every few seconds;
 *  - the knob carries a breathing accent ring while connected and a press
 *    scale while dragged.
 */
@Composable
fun ConnectControl(
    state: ConnectionState,
    phaseLabel: String,
    stateLabel: String,
    hintLabel: String,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = rememberHaptics()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val reduced = rememberReducedMotion()
    val latestToggle by rememberUpdatedState(onToggle)

    val busy = state == ConnectionState.CONNECTING || state == ConnectionState.DISCONNECTING
    val connected = state == ConnectionState.CONNECTED

    // 0f = handle resting at the start of the track, 1f = dragged to the far end.
    var target by remember { mutableFloatStateOf(if (connected) 1f else 0f) }
    var crossed by remember { mutableFloatStateOf(if (connected) 1f else 0f) }
    var trackWidthPx by remember { mutableFloatStateOf(0f) }
    val interaction = remember { MutableInteractionSource() }

    // The handle follows the target with a short spring, which also parks it
    // home when a drag is released without crossing the threshold.
    val progress by animateFloatAsState(
        targetValue = target,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "connectDrag",
    )

    // Whenever the connection state settles, park the handle at its rest spot.
    LaunchedEffect(connected, busy) {
        if (!busy) target = if (connected) 1f else 0f
    }

    val accent = MaterialTheme.colorScheme.primary
    val accentSecond = MaterialTheme.colorScheme.tertiary
    val errorColor = MaterialTheme.colorScheme.error
    val statusDot = when (state) {
        ConnectionState.CONNECTED -> accent
        ConnectionState.ERROR -> errorColor
        else -> MaterialTheme.colorScheme.outline
    }

    val heroShape = RoundedCornerShape(36.dp)
    val trackColor = MaterialTheme.colorScheme.outlineVariant
    val fillColor = if (state == ConnectionState.ERROR) errorColor else accent

    // Ambient motion: the wave rolls on its own clock; the breathing ring
    // around the knob; the connected shimmer band. All collapse to still
    // when the person has animations off.
    val ambient = rememberInfiniteTransition(label = "connect-ambient")
    val wavePhase by ambient.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(if (reduced) 600_000 else 9_000, easing = LinearEasing)),
        label = "connect-wave-phase",
    )
    val shimmerX by ambient.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(tween(if (reduced) 600_000 else 4_200, easing = LinearEasing)),
        label = "connect-shimmer",
    )
    val indeterminateX by ambient.animateFloat(
        initialValue = -0.3f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing)),
        label = "connect-wave-x",
    )
    val breathe = rememberBreathing(2600)

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(172.dp)
                .then(
                    if (state == ConnectionState.ERROR) {
                        // A solid error slab keeps the failure legible; the
                        // quiet card would soften exactly the tone a failure
                        // needs. Legibility first.
                        Modifier
                            .clip(heroShape)
                            .background(MaterialTheme.colorScheme.errorContainer)
                    } else {
                        // The solid Aether card with the accent sheen.
                        Modifier.auroraCard(36)
                    },
                )
                .statePulse(key = state)
                .semantics { stateDescription = stateLabel },
        ) {
            Column(Modifier.fillMaxSize()) {
                // Header: status on the leading side, hint on the trailing side.
                val onCard = if (state == ConnectionState.ERROR) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(statusDot),
                        )
                        Text(
                            text = stateLabel,
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            color = onCard,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = if (busy) phaseLabel else hintLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                    )
                }

                // Wave track + draggable power knob. TAPPING anywhere on
                // the track toggles too. While CONNECTING the tap CANCELS
                // the handshake instead of doing nothing: a start can take
                // minutes on a strict network, and a handle that ignores
                // the user during it was the "it never disconnects" report.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .weight(1f)
                        .onSizeChanged { trackWidthPx = it.width.toFloat() }
                        .pointerInput(state) {
                            detectTapGestures(
                                onTap = {
                                    haptic(
                                        if (connected) ExpressiveHaptic.Stop else ExpressiveHaptic.Start,
                                    )
                                    latestToggle()
                                },
                            )
                        },
                ) {
                    Canvas(
                        Modifier
                            .fillMaxSize()
                            .then(
                                if (!busy) {
                                    Modifier.pointerInput(state) {
                                        detectDragGestures(
                                            onDragStart = { crossed = progress },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                if (trackWidthPx <= 0f) {
                                                    return@detectDragGestures
                                                }
                                                val delta =
                                                    (if (rtl) -amount.x else amount.x) / trackWidthPx
                                                val next = (target + delta).coerceIn(0f, 1f)
                                                if (next >= 0.82f && crossed < 0.82f) {
                                                    haptic(ExpressiveHaptic.Confirm)
                                                }
                                                crossed = next
                                                target = next
                                            },
                                            onDragEnd = {
                                                when {
                                                    !connected && target >= 0.82f -> {
                                                        haptic(ExpressiveHaptic.Start)
                                                        latestToggle()
                                                    }
                                                    connected && target <= 0.18f -> {
                                                        haptic(ExpressiveHaptic.Stop)
                                                        latestToggle()
                                                    }
                                                    else -> target = if (connected) 1f else 0f
                                                }
                                            },
                                        )
                                    }
                                } else {
                                    Modifier
                                },
                            ),
                    ) {
                        val width = size.width
                        val height = size.height
                        if (width <= 0f) return@Canvas
                        val amplitude = height * 0.22f
                        val cycles = (width / 46.dp.toPx()).coerceAtLeast(3f)
                        val midY = height / 2f

                        // The wave rolls: the idle phase drifts a full cycle
                        // every nine seconds so the resting track is never
                        // a frozen line.
                        fun waveY(x: Float): Float =
                            midY + amplitude * sin(2f * PI.toFloat() * cycles * x / width + wavePhase)

                        val base = Path().apply {
                            moveTo(0f, waveY(0f))
                            var x = 0f
                            while (x <= width) {
                                lineTo(x, waveY(x))
                                x += 5f
                            }
                        }
                        drawPath(base, trackColor, style = Stroke(width = 5f))

                        if (busy) {
                            // The comet: a lit segment with a bright head,
                            // riding the wave while the tunnel is negotiated.
                            val segStart = (indeterminateX * width).coerceIn(-width * 0.3f, width)
                            val seg = width * 0.22f
                            val lit = Path().apply {
                                moveTo(segStart, waveY(segStart))
                                var x = segStart
                                while (x <= segStart + seg) {
                                    lineTo(x, waveY(x))
                                    x += 5f
                                }
                            }
                            drawPath(lit, fillColor, style = Stroke(width = 5f))
                            // Comet head: a small bright bead at the front.
                            drawCircle(fillColor, radius = 5f, center = Offset(segStart + seg, waveY(segStart + seg)))
                        } else if (progress > 0.001f) {
                            // The fill follows the knob in an accent gradient
                            // (primary into tertiary), so a connected wave
                            // reads as something carrying traffic.
                            val fillBrush = Brush.horizontalGradient(
                                colors = listOf(fillColor, accentSecond),
                            )
                            // In RTL the handle rests on the right and travels
                            // left, so the fill grows from the right edge.
                            if (rtl) {
                                clipRect(left = width * (1f - progress)) {
                                    drawPath(base, fillBrush, style = Stroke(width = 5f))
                                }
                            } else {
                                clipRect(right = width * progress) {
                                    drawPath(base, fillBrush, style = Stroke(width = 5f))
                                }
                            }
                        }

                        // The connected shimmer: one soft light band drifting
                        // across the track, saying "data is moving".
                        if (connected && !reduced) {
                            val bandCenter = shimmerX * width
                            val bandW = width * 0.16f
                            clipRect(0f, 0f, width, height) {
                                drawRoundRect(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            androidx.compose.ui.graphics.lerp(
                                                fillColor, Color.White, 0.35f,
                                            ).copy(alpha = 0.10f),
                                            Color.Transparent,
                                        ),
                                        startX = bandCenter - bandW,
                                        endX = bandCenter + bandW,
                                    ),
                                    topLeft = Offset(bandCenter - bandW, 0f),
                                    size = androidx.compose.ui.geometry.Size(bandW * 2f, height),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(24f, 24f),
                                )
                            }
                        }
                    }

                    // The power knob: a solid disc in the on-surface tone
                    // with a breathing accent ring while connected, and a
                    // press scale while dragged. Always tappable so a stuck
                    // CONNECTING can be cancelled; only the DRAG is gated on
                    // !busy so a negotiating wave can't be dragged out from
                    // under the animation.
                    val pressed = interaction.collectIsPressedAsState().value
                    val knobScale by animateFloatAsState(
                        targetValue = if (pressed) 1.10f else 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                        label = "knobScale",
                    )
                    val knobSize = 62.dp
                    val knobPx = with(LocalDensity.current) { knobSize.toPx() }
                    val travel = (trackWidthPx - knobPx).coerceAtLeast(0f)
                    // absoluteOffset works in raw screen pixels: negative is
                    // always visually LEFT. Modifier.offset() mirrors its x in
                    // RTL, which used to send the handle flying off the right
                    // edge of the card in Persian/Arabic. In RTL the handle
                    // rests on the right edge and must travel left, so the
                    // raw formula below is direction-correct.
                    val knobX = if (rtl) -travel * progress else travel * progress
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .absoluteOffset { IntOffset(knobX.roundToInt(), 0) }
                            .size(knobSize + 14.dp)
                            .graphicsLayer {
                                scaleX = knobScale
                                scaleY = knobScale
                            }
                            .clickable(
                                interactionSource = interaction,
                                indication = ripple(),
                                role = Role.Switch,
                            ) {
                                haptic(
                                    if (connected || busy) ExpressiveHaptic.Stop
                                    else ExpressiveHaptic.Start,
                                )
                                latestToggle()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        // Breathing halo: a soft accent ring that swells and
                        // fades while the tunnel is up.
                        if (connected) {
                            Box(
                                Modifier
                                    .size(knobSize + (10 * breathe).dp)
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = 0.16f + 0.10f * breathe)),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(knobSize)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurface)
                                .border(2.dp, accent.copy(alpha = if (connected) 0.55f else 0.25f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PowerSettingsNew,
                                contentDescription = null,
                                tint = if (connected) accent else MaterialTheme.colorScheme.surface,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                }
            }
        }

        // Quiet phase readout under the card while negotiating.
        if (busy) {
            Text(
                text = phaseLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 12.dp),
            )
        }
    }
}

