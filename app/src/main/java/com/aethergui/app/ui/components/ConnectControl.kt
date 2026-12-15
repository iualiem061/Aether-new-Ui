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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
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
 * The home hero, v1.0.12 "Aurora Slider": a solid, quiet card carrying a
 * rolling sine track and a glowing power knob. Drag the knob across the wave
 * to connect, drag it back (or tap anywhere on the track) to disconnect.
 *
 * Details that make it feel alive without ever shouting:
 *  - the wave keeps rolling slowly even while idle (its phase drifts, 9s a
 *    lap) so the control never looks frozen;
 *  - while the tunnel is negotiated a comet highlight travels the wave with a
 *    soft gradient tail and a glowing head - no hard segment edges anywhere;
 *  - once connected the wave fills with an accent gradient that follows the
 *    knob, and a soft elliptical light (radial, not rectangular) drifts along
 *    the wave every few seconds;
 *  - the knob carries a breathing accent ring while connected and a press
 *    scale while dragged;
 *  - the header keeps the state on its own single line with the hint under
 *    it, so every language - fa, ar, en - lays out tidy without crowding.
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
    // around the knob; the connected light drift. All collapse to still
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
        animationSpec = infiniteRepeatable(tween(if (reduced) 600_000 else 5_600, easing = LinearEasing)),
        label = "connect-shimmer",
    )
    val indeterminateX by ambient.animateFloat(
        initialValue = -0.3f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(tween(2_400, easing = LinearEasing)),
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
                // Header, tidy in every language: the state on its own single
                // line (dot + label, never wrapped, never crowded), and the
                // hint (or the negotiating phase / the failure note) as a
                // quieter second line under it. Long translations ellipsize
                // instead of pushing into the wave.
                val onCard = if (state == ConnectionState.ERROR) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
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
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = if (busy || state == ConnectionState.ERROR) phaseLabel else hintLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state == ConnectionState.ERROR) {
                            MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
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
                        val waveStroke = Stroke(width = 5f, cap = StrokeCap.Round)
                        drawPath(base, trackColor, style = waveStroke)

                        if (busy) {
                            // The comet, v1.0.12: a gradient tail that fades
                            // smoothly into the track colour (no hard
                            // segment start), a glowing head bead with a
                            // soft halo, and a slower lap so the whole thing
                            // reads as drifting light, not a line dance.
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
                            drawPath(
                                lit,
                                brush = Brush.horizontalGradient(
                                    0f to fillColor.copy(alpha = 0.06f),
                                    0.6f to fillColor.copy(alpha = 0.55f),
                                    1f to fillColor,
                                    startX = segStart,
                                    endX = segStart + seg,
                                ),
                                style = waveStroke,
                            )
                            // Comet head: a soft halo first, then a bright bead.
                            val headX = segStart + seg
                            val headY = waveY(headX)
                            drawCircle(fillColor.copy(alpha = 0.22f), radius = 9f, center = Offset(headX, headY))
                            drawCircle(fillColor, radius = 4f, center = Offset(headX, headY))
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
                                    drawPath(base, fillBrush, style = waveStroke)
                                }
                            } else {
                                clipRect(right = width * progress) {
                                    drawPath(base, fillBrush, style = waveStroke)
                                }
                            }
                        }

                        // The connected drift, v1.0.12: one soft ELLIPTICAL
                        // light riding the wave - a radial gradient stretched
                        // sideways, so every edge fades to nothing. The old
                        // full-height band had hard rectangular top and
                        // bottom edges that read as a rendering leak.
                        if (connected && !reduced) {
                            val bandCx = shimmerX * width
                            val bandCy = waveY(bandCx.coerceIn(0f, width))
                            val bandRx = width * 0.14f
                            val bandRy = height * 0.42f
                            if (bandRx > 0f && bandRy > 0f) {
                                scale(scaleX = bandRx / bandRy, scaleY = 1f, pivot = Offset(bandCx, bandCy)) {
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            0f to fillColor.copy(alpha = 0.22f),
                                            0.55f to fillColor.copy(alpha = 0.08f),
                                            1f to fillColor.copy(alpha = 0f),
                                            center = Offset(bandCx, bandCy),
                                            radius = bandRy,
                                        ),
                                        radius = bandRy,
                                        center = Offset(bandCx, bandCy),
                                    )
                                }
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
                                // No ripple: the knob already answers the
                                // finger with its own press scale, and a
                                // tinted overlay on top of the glow read as
                                // a smudge.
                                indication = null,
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
