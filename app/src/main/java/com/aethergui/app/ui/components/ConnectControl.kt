@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.aethergui.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.graphics.lerp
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
import com.aethergui.app.ui.motion.AnimatedStateIcon
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.ui.motion.TypingDots
import com.aethergui.app.ui.motion.TrafficEqualizer
import com.aethergui.app.ui.motion.ambientFps
import com.aethergui.app.ui.motion.ambientPeriodScale
import com.aethergui.app.ui.motion.livelyBorderGlow
import com.aethergui.app.ui.motion.livelyBurst
import com.aethergui.app.ui.motion.livelyHeartbeat
import com.aethergui.app.ui.motion.livelyRings
import com.aethergui.app.ui.motion.livelySheen
import com.aethergui.app.ui.motion.livelyShake
import com.aethergui.app.ui.motion.rememberDeviceTier
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.rememberBreathing
import com.aethergui.app.ui.motion.rememberCappedPhase
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.motion.sin01
import com.aethergui.app.ui.motion.statePulse
import com.aethergui.app.ui.theme.aetherModule
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The home hero, v1.0.12 "Aurora Slider"; v1.0.15 makes the line DANCE.
 *
 * The wave is no longer one sine: three harmonics with their own speeds add
 * up to a living line, and while the tunnel is up the whole dance reacts to
 * the REAL download speed (amplitude swells with traffic), so the control is
 * an honest traffic meter. Crest sparkles ride the wave while connected, a
 * comet with an echo tail hunts during the handshake, radar rings pulse
 * around the knob while busy, and a one-shot burst marks the connect.
 *
 * Drag the knob across the wave to connect, drag it back (or tap anywhere
 * on the track) to disconnect. Everything collapses to still under reduced
 * motion.
 */
@Composable
fun ConnectControl(
    state: ConnectionState,
    phaseLabel: String,
    stateLabel: String,
    hintLabel: String,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    speedBps: Double = 0.0,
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
    // v1.0.22: the wave track was outlineVariant - nearly invisible on the
    // light theme (contrast ~1.4:1 on the paper card, the auditor's top
    // complaint on the hero). Leaning 30% toward onSurface keeps it quiet but
    // clearly THERE in both themes.
    val trackColor = lerp(MaterialTheme.colorScheme.outlineVariant, MaterialTheme.colorScheme.onSurface, 0.30f)
    val fillColor = if (state == ConnectionState.ERROR) errorColor else accent

    // Ambient motion: the wave rolls on its own clock; the breathing ring
    // around the knob; the connected light drift. All collapse to still
    // when the person has animations off.
    // v1.0.16: one clock slower still (11s lap) so the line reads as a calm
    // swell instead of a nervous wiggle.
    // v1.0.22: the lap stretches by the device tier - the same calm swell
    // reads smoother when the phone cannot push many frames.
    val tier = rememberDeviceTier()
    // v1.1.6, the lightness pass: the wave and the shimmer no longer tick
    // every vsync frame - they ride the frame-capped ambient clock (60/30/20
    // fps by device tier), so the hero draws a fraction of the frames it
    // used to while the eye sees the very same calm swell. This was a real
    // part of the reported "گیر": during the advisor's probes the hidden
    // 120 Hz frame storm competed with the analysis for the CPU.
    val ambientFps = tier.ambientFps
    val wavePhase = rememberCappedPhase(
        (11_000 * tier.ambientPeriodScale).toInt(),
        active = !reduced,
        fps = ambientFps,
    ) * (2f * PI).toFloat()
    val shimmerT = rememberCappedPhase(5_600, active = !reduced, fps = ambientFps)
    val shimmerX = -0.35f + 1.7f * shimmerT
    // v1.0.25, the user's removal: the indeterminate sweep (the blurred
    // white comet segment riding the wave and the slim bar dancing on the
    // card's foot line while connecting) is GONE - its clock is gone too.
    // The busy state keeps the living dots + the phase sentence in the
    // header; the wave stays calm and honest.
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
                        Modifier.aetherModule(36)
                    },
                )
                // v1.0.26, the creative layer the user asked for: while the
                // tunnel is up the hero card becomes a lit glass object -
                // a soft light band drifting across the surface (the sheen)
                // and a slow orbiting glow riding the rim (the border
                // light), the ZedSecure GlassZ hero's two signature moves,
                // drawn only while connected and frozen under reduced
                // motion, all inside the 36dp clip.
                .livelySheen(active = connected && !reduced)
                .livelyBorderGlow(active = connected && !reduced, cornerRadius = 36.dp)
                .statePulse(key = state)
                // v1.0.15: a refused connect gives the card one short "no"
                // wobble - motion as feedback, not decoration.
                .livelyShake(state.takeIf { it == ConnectionState.ERROR })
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
                                .livelyHeartbeat(active = connected)
                                .clip(CircleShape)
                                .background(statusDot),
                        )
                        Text(
                            text = stateLabel,
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            color = onCard,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        // v1.0.26: the live equalizer at the header's trailing
                        // edge - five slim bars riding the REAL download
                        // speed, the glass speed card's mini bars. Flat and
                        // calm at zero traffic, waving with real transfers.
                        if (connected) {
                            Spacer(Modifier.weight(1f, fill = false))
                            TrafficEqualizer(
                                bps = speedBps,
                                modifier = Modifier
                                    .size(width = 34.dp, height = 16.dp),
                            )
                        }
                    }
                    // v1.0.17: while the tunnel negotiates, the phase line gets
                    // living dots that breathe WITH the text - the loading
                    // signal and the words finally move as one body instead of
                    // a static line next to a silent card.
                    if (busy && !reduced) {
                        TypingDots(
                            label = phaseLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    } else {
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

                        // v1.0.15 "the dancing line", smoothed in v1.0.16:
                        // three harmonics with independent speeds stack into a
                        // living wave, the high partials tamed (they were the
                        // "nervous" part) and the sampling halved to 2px so
                        // the curve glides. The amplitude reacts to the REAL
                        // download speed - more traffic, livelier dance.
                        val cycles = (width / 46.dp.toPx()).coerceAtLeast(3f)
                        val midY = height / 2f
                        // 0 (idle) .. 1 (multi-MB/s): a log curve so the first
                        // kilobytes already move the line, saturation is calm.
                        val traffic = if (connected) {
                            (log10(1.0 + speedBps) / log10(1.0 + 1_200_000.0))
                                .toFloat().coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        val amplitude = height * (0.16f + 0.10f * traffic)
                        val breathAmp = 1f + 0.05f * breathe

                        fun waveY(x: Float): Float {
                            val k = 2f * PI.toFloat() * cycles / width
                            val t = if (reduced) 0f else wavePhase
                            return midY + amplitude * breathAmp * (
                                0.80f * sin(k * x + t) +
                                    0.14f * sin(k * 2.17f * x - t * 1.6f) +
                                    0.05f * sin(k * 3.71f * x + t * 2.4f)
                                )
                        }

                        val base = Path().apply {
                            moveTo(0f, waveY(0f))
                            var x = 0f
                            while (x <= width) {
                                lineTo(x, waveY(x))
                                x += 2f
                            }
                        }
                        val waveStroke = Stroke(width = 5f, cap = StrokeCap.Round)

                        // v1.0.15 under-glow: a wide, low-alpha accent pass
                        // UNDER the main line makes the wave read as a lit
                        // wire instead of a bare stroke.
                        if (connected || busy) {
                            drawPath(
                                base,
                                color = fillColor.copy(alpha = if (reduced) 0.06f else 0.13f),
                                style = Stroke(width = 15f, cap = StrokeCap.Round),
                            )
                        }
                        drawPath(base, trackColor, style = waveStroke)

                        // v1.0.25, removed per the user's report: the busy
                        // "dancing light" (the blurred white segment
                        // sweeping the wave back and forth) is gone. While the
                        // tunnel negotiates the wave keeps its calm shape;
                        // the TypingDots + the phase sentence in the header
                        // carry the loading message alone.
                        if (!busy && progress > 0.001f) {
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

                            // v1.0.15 crest sparkles: five soft beads ride the
                            // wave at spaced phases, fading in and out as they
                            // travel - the "traffic is flowing" detail.
                            repeat(5) { i ->
                                val phase = (shimmerX * 1.15f + i * 0.2f) % 1f
                                val sparkX = phase * width
                                val sparkY = waveY(sparkX)
                                // Brighter beads with real traffic.
                                val sparkAlpha = (0.35f + 0.45f * traffic) *
                                    sin01(phase * 2f) * (1f - phase * 0.35f)
                                if (sparkAlpha > 0.02f) {
                                    drawCircle(fillColor.copy(alpha = sparkAlpha * 0.35f), radius = 6f, center = Offset(sparkX, sparkY))
                                    drawCircle(accentSecond.copy(alpha = sparkAlpha), radius = 2.4f, center = Offset(sparkX, sparkY))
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
                    // v1.0.23, the user's report: pressing the knob SWELLED it
                    // to 1.10x on a bouncy spring, so the overshoot read as the
                    // button being stretched/pulled on every tap. Pressing now
                    // COMPRESSES gently (0.94, no bounce) - the knob shrinks a
                    // touch under the finger and settles home cleanly, the same
                    // inward answer every other surface in the app gives.
                    val knobScale by animateFloatAsState(
                        targetValue = if (pressed) 0.94f else 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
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
                            // v1.0.16: the radar rings are gone with the rest
                            // of the circular glow work - the knob answers with
                            // its press scale and the one-shot success burst
                            // alone, so the busy signal lives in the WAVE only.
                            .livelyBurst(connected)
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
                                // v1.0.26: the knob's ring answers the DRAG
                                // itself now - the accent border brightens as
                                // the handle is pulled toward connect (and
                                // dims as it is dragged home), so the knob
                                // tells the person how close they are to
                                // crossing the threshold before the haptic
                                // confirms it.
                                .border(
                                    2.dp,
                                    accent.copy(
                                        alpha = when {
                                            connected -> 0.55f
                                            else -> (0.25f + 0.45f * progress).coerceIn(0.25f, 0.70f)
                                        },
                                    ),
                                    CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            // v1.0.15: the power glyph quarter-turns and
                            // springs between its states - the knob itself
                            // answers the connection, not just its colour.
                            AnimatedStateIcon(
                                key = connected,
                                icons = mapOf(
                                    false to Icons.Filled.PowerSettingsNew,
                                    true to Icons.Filled.PowerSettingsNew,
                                ),
                                contentDescription = null,
                                tint = if (connected) accent else MaterialTheme.colorScheme.surface,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                }

                // v1.0.25, removed per the user's report: this slim light
                // sweeping the card's foot while connecting (the white,
                // blurred bar "dancing" back and forth on a line) is GONE.
                // The negotiating phase lives in ONE place - the sentence +
                // living dots in the card header - and nothing else moves.
            }
        }
    }
}
