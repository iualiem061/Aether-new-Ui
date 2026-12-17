package com.aethergui.app.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.aethergui.app.util.Format
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.theme.AetherTextStyles
import com.aethergui.app.ui.theme.glassChrome
import kotlinx.coroutines.delay

/**
 * v1.0.26: the in-app Dynamic Island, the ZedSecure NoirStatusPill pattern
 * the user asked for ("or even a dynamic island - that same notification,
 * live"): a small Liquid Glass pill floating just above the navigation bar
 * whenever the tunnel is up but the person has scrolled away from Home, so
 * the live session never disappears from view.
 *
 * It carries the island trio - a pulsing status dot, the live download /
 * upload speeds and the session clock - on real measured numbers from the
 * stats sampler (collected here, so the caller passes nothing but the
 * intent), taps back to Home, and answers the finger with the same gentle
 * press-compress every other surface gives. Reduced motion freezes the
 * halo and the pulse; the numbers keep flowing.
 */
@Composable
fun DynamicIsland(
    onOpenHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = rememberHaptics()
    val reduced = rememberReducedMotion()
    val interaction = remember { MutableInteractionSource() }

    // The live numbers come from the same 1 Hz sampler the Home module and
    // the shade read, and the clock ticks on the same elapsed anchor.
    val speeds by com.aethergui.app.core.ConnectionManager.stats.speeds.collectAsStateWithLifecycle()
    val session by com.aethergui.app.core.ConnectionManager.stats.session.collectAsStateWithLifecycle()
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(session.startedAt) {
        while (true) {
            tick++
            delay(1000)
        }
    }
    val down = speeds.lastOrNull()?.rxPerSec ?: 0.0
    val up = speeds.lastOrNull()?.txPerSec ?: 0.0
    val durationLabel = remember(tick, session.startedAt) {
        if (session.startedAt > 0) {
            Format.duration(android.os.SystemClock.elapsedRealtime() - session.startedAt)
        } else {
            ""
        }
    }

    // The live halo: one soft ring swelling and fading around the status
    // dot - the "traffic is flowing" heartbeat of the island.
    val pulse = if (reduced) {
        0f
    } else {
        val transition = rememberInfiniteTransition(label = "island-pulse")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                tween(1700, easing = androidx.compose.animation.core.LinearEasing),
                RepeatMode.Restart,
            ),
            label = "island-pulse-x",
        ).value
    }

    val pressed = interaction.collectIsPressedAsState().value
    val pressScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
            stiffness = androidx.compose.animation.core.Spring.StiffnessMedium,
        ),
        label = "island-press",
    )

    Row(
        modifier
            .widthIn(max = 320.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .glassChrome(elevated = true)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
            ) {
                haptic(ExpressiveHaptic.Tap)
                onOpenHome()
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // The status dot + its breathing halo.
        Box(contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(22.dp)
                    .drawBehind {
                        drawCircle(
                            Brush.radialGradient(
                                0f to scheme.primary.copy(alpha = (0.32f * (1f - pulse)).coerceAtLeast(0.06f)),
                                1f to Color.Transparent,
                                center = Offset(size.width / 2f, size.height / 2f),
                                radius = size.minDimension / 2f,
                            ),
                        )
                    },
            )
            Box(
                Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .drawBehind {
                        drawCircle(scheme.primary)
                    },
            )
        }

        // The live numbers, one tight mono line.
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "\u2193 ${Format.speed(down)}",
                    style = AetherTextStyles.dataSmall.copy(color = scheme.onSurface),
                    maxLines = 1,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "\u2191 ${Format.speed(up)}",
                    style = AetherTextStyles.dataSmall.copy(color = scheme.onSurfaceVariant),
                    maxLines = 1,
                )
            }
            Text(
                text = durationLabel,
                style = AetherTextStyles.dataSmall.copy(
                    fontSize = AetherTextStyles.dataSmall.fontSize * 0.85f,
                ),
                color = scheme.onSurfaceVariant.copy(alpha = 0.8f),
                maxLines = 1,
            )
        }

        Spacer(Modifier.weight(1f).height(1.dp))

        // The quiet "go home" cue.
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = scheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.size(18.dp),
        )
    }
}
