@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.aethergui.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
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
import com.aethergui.app.ui.motion.statePulse
import com.aethergui.app.ui.theme.LocalGlassTones
import com.aethergui.app.ui.theme.glassHighlight
import com.aethergui.app.ui.theme.glassRimBrush
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The home hero, modelled on the reference design: a wide rounded card that
 * carries a sine-wave track and a round power handle. Drag the handle across
 * the wave to connect, drag it back (or tap it) to disconnect. The wave fills
 * with the accent colour as the handle moves, and shows a travelling
 * highlight while the tunnel is being negotiated.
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
    val latestToggle by rememberUpdatedState(onToggle)

    val busy = state == ConnectionState.CONNECTING || state == ConnectionState.DISCONNECTING
    val connected = state == ConnectionState.CONNECTED

    // 0f = handle resting at the start of the track, 1f = dragged to the far end.
    var target by remember { mutableFloatStateOf(if (connected) 1f else 0f) }
    var crossed by remember { mutableFloatStateOf(if (connected) 1f else 0f) }
    var trackWidthPx by remember { mutableFloatStateOf(0f) }
    val interaction = remember { MutableInteractionSource() }

    // The handle follows the target with a short tween, which also springs it
    // home when a drag is released without crossing the threshold.
    val progress by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 160),
        label = "connectDrag",
    )

    // Whenever the connection state settles, park the handle at its rest spot.
    LaunchedEffect(connected, busy) {
        if (!busy) target = if (connected) 1f else 0f
    }

    val statusDot = when (state) {
        ConnectionState.CONNECTED -> MaterialTheme.colorScheme.primary
        ConnectionState.ERROR -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.outline
    }
    // Liquid Glass hero: a frosted module in the normal states, a solid
    // error slab when something went wrong (legibility first).
    val glassTones = LocalGlassTones.current
    val heroShape = RoundedCornerShape(32.dp)
    val cardColor = when (state) {
        ConnectionState.ERROR -> MaterialTheme.colorScheme.errorContainer
        else -> glassTones.fill
    }
    val onCard = if (state == ConnectionState.ERROR) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val trackColor = MaterialTheme.colorScheme.outlineVariant
    val fillColor = if (state == ConnectionState.ERROR) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }

    // Travelling highlight while the tunnel is negotiated.
    val shimmy = rememberInfiniteTransition(label = "connect-wave")
    val indeterminateX by shimmy.animateFloat(
        initialValue = -0.3f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing)),
        label = "connect-wave-x",
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(168.dp)
                .clip(heroShape)
                .background(cardColor)
                .glassHighlight(heroShape, glassTones.highlight)
                .border(1.dp, glassRimBrush(glassTones), heroShape)
                .statePulse(key = state)
                .semantics { stateDescription = stateLabel },
        ) {
            Column(Modifier.fillMaxSize()) {
                // Header: status on the leading side, hint on the trailing side.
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

                // Wave track + draggable power handle. TAPPING anywhere on
                // the track toggles too - the old handle-only tap target was
                // only 62dp wide, which read as "pressing it does nothing".
                // While CONNECTING the tap CANCELS the handshake instead of
                // doing nothing: a start can take minutes on a strict
                // network, and a handle that ignores the user during it was
                // the "it never disconnects" report.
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

                        fun waveY(x: Float): Float =
                            midY + amplitude * sin(2f * PI.toFloat() * cycles * x / width)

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
                            // Travelling highlight segment.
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
                        } else if (progress > 0.001f) {
                            // In RTL the handle rests on the right and travels
                            // left, so the fill grows from the right edge.
                            if (rtl) {
                                clipRect(left = width * (1f - progress)) {
                                    drawPath(base, fillColor, style = Stroke(width = 5f))
                                }
                            } else {
                                clipRect(right = width * progress) {
                                    drawPath(base, fillColor, style = Stroke(width = 5f))
                                }
                            }
                        }
                    }

                    // Power handle. Always tappable so a stuck CONNECTING
                    // can be cancelled; only the DRAG is gated on !busy so a
                    // negotiating wave can't be dragged out from under the
                    // animation.
                    val handleSize = 62.dp
                    val handlePx = with(LocalDensity.current) { handleSize.toPx() }
                    val travel = (trackWidthPx - handlePx).coerceAtLeast(0f)
                    // absoluteOffset works in raw screen pixels: negative is
                    // always visually LEFT. Modifier.offset() mirrors its x in
                    // RTL, which used to send the handle flying off the right
                    // edge of the card in Persian/Arabic. In RTL the handle
                    // rests on the right edge and must travel left, so the
                    // raw formula below is direction-correct.
                    val handleX = if (rtl) -travel * progress else travel * progress
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .absoluteOffset { IntOffset(handleX.roundToInt(), 0) }
                            .size(handleSize)
                            .clip(CircleShape)
                            .background(onCard)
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
                        Icon(
                            imageVector = Icons.Filled.PowerSettingsNew,
                            contentDescription = null,
                            tint = cardColor,
                            modifier = Modifier.size(28.dp),
                        )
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
