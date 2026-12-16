package com.aethergui.app.ui.theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp

/**
 * Aurora — Aether GUI's own backdrop language (v1.0.11).
 *
 * The Liquid Glass pass is gone: no translucency, no frosted rims, no
 * wallpaper showing through cards. This is the original solid design, made
 * more alive: a near-plain theme surface with two accent-tinted glows that
 * breathe behind the content, and cards that carry a whisper of the accent
 * as a top sheen and a hairline rim. Everything is opaque, quiet and cheap
 * to draw — a couple of radial gradients per frame, no bitmaps, no blur.
 */

/**
 * The backdrop glow. Draw it ONCE behind the whole app (AppRoot); screens
 * above it keep fully opaque surfaces, so the glow reads as atmosphere
 * between the cards instead of through them.
 *
 * v1.0.16: [animated] false freezes the pair of glows to a hand-picked
 * still frame - the same picture, zero moving parts - so the Appearance
 * section can offer both a living and a fixed backdrop.
 *
 * Details that make it Aether's own:
 *  - one large accent glow drifting slowly around the upper-start corner,
 *  - one smaller tertiary glow circling near the bottom-end corner,
 *  - a hairline horizon arc above the navigation bar,
 *  - a faint dot lattice over the whole field, denser near the top edge.
 */
@Composable
fun Modifier.auroraBackdrop(animated: Boolean = true): Modifier {
    val scheme = MaterialTheme.colorScheme
    val glowMain = scheme.primary
    val glowSecond = scheme.tertiary
    val arcColor = scheme.primary
    val dotColor = scheme.onSurfaceVariant

    val transition = rememberInfiniteTransition(label = "aurora")
    // Two drifts at different periods so the pair never visibly loops.
    val driftA by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(17_000, easing = LinearEasing)),
        label = "aurora-drift-a",
    )
    val driftB by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(23_000, easing = LinearEasing)),
        label = "aurora-drift-b",
    )
    // The still frame: fixed fractions chosen so the frozen composition sits
    // balanced on both orientations (main glow upper-start, echo low-end).
    val driftAFrozen = 0.34f
    val driftBFrozen = 0.58f

    return drawBehind {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@drawBehind
        val tA = if (animated) driftA else driftAFrozen
        val tB = if (animated) driftB else driftBFrozen

        // Main glow: a wide soft disc wandering around the upper-start third.
        val ax = w * (0.22f + 0.10f * kotlin.math.sin(tA * 2f * Math.PI.toFloat()))
        val ay = h * (0.14f + 0.05f * kotlin.math.cos(tA * 2.6f * Math.PI.toFloat()))
        val aRadius = w * 0.55f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glowMain.copy(alpha = 0.10f), Color.Transparent),
                center = Offset(ax, ay),
                radius = aRadius,
            ),
            radius = aRadius,
            center = Offset(ax, ay),
        )

        // Secondary glow: smaller, opposite corner, tertiary hue.
        val bx = w * (0.86f - 0.07f * kotlin.math.sin(tB * 2f * Math.PI.toFloat()))
        val by = h * (0.72f + 0.06f * kotlin.math.cos(tB * 1.7f * Math.PI.toFloat()))
        val bRadius = w * 0.42f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glowSecond.copy(alpha = 0.08f), Color.Transparent),
                center = Offset(bx, by),
                radius = bRadius,
            ),
            radius = bRadius,
            center = Offset(bx, by),
        )

        // Dot lattice: one quiet 13-dot arc of tiny points under the top area,
        // fixed (not animated) so it reads as texture, not motion.
        val latticeY = h * 0.30f
        val step = w / 13f
        var i = 0
        while (i <= 13) {
            drawCircle(
                color = dotColor.copy(alpha = 0.05f),
                radius = 1.6f,
                center = Offset(step * i, latticeY + (if (i % 2 == 0) 0f else 7f)),
            )
            i++
        }

        // Horizon arc: a shallow accent line echoing the sine wave of the
        // connect hero, sitting just above where the nav bar floats.
        val arcY = h - 130f
        val arcPath = androidx.compose.ui.graphics.Path().apply {
            moveTo(0f, arcY)
            var x = 0f
            while (x <= w) {
                val y = arcY + 14f * kotlin.math.sin((x / w) * 2f * Math.PI.toFloat())
                lineTo(x, y)
                x += 18f
            }
        }
        drawPath(
            arcPath,
            arcColor.copy(alpha = 0.06f),
            style = Stroke(width = 2f),
        )
    }
}

/**
 * The v1.0.11 card: solid tonal surface, 28dp corners, an accent-tinted
 * vertical sheen that is strongest along the top edge, and a single hairline
 * rim that catches the light on the upper border only. Use for the home
 * modules; grouped settings rows keep their own shape language.
 *
 * v1.0.21: [percent] (1..100) switches the corner language from fixed dp to
 * the Compose percentage scale - the roundness the user asked for on the
 * navigation slabs ("70 or 75 percent"), which approaches a stadium on a
 * short-wide bar. [corner] keeps every existing call site unchanged.
 */
@Composable
fun Modifier.auroraCard(corner: Int = 28, percent: Int = 0): Modifier {
    val scheme = MaterialTheme.colorScheme
    val base = scheme.surfaceContainerLow
    val sheen = scheme.primary
    val rim = scheme.onSurface
    val shape = if (percent > 0) RoundedCornerShape(percent) else RoundedCornerShape(corner.dp)
    return this
        .clip(shape)
        .background(
            Brush.verticalGradient(
                colors = listOf(
                    // The sheen never washes out text: 8% at the top, gone by a third.
                    lerp(base, sheen, 0.08f),
                    base,
                ),
                startY = 0f,
                endY = 260f,
            ),
        )
        .drawBehind {
            // Hairline along the top edge, fading out to both sides.
            val rimWidth = size.width
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        rim.copy(alpha = 0.22f),
                        rim.copy(alpha = 0.22f),
                        Color.Transparent,
                    ),
                    startX = rimWidth * 0.12f,
                    endX = rimWidth * 0.88f,
                ),
                start = Offset(rimWidth * 0.12f, 1f),
                end = Offset(rimWidth * 0.88f, 1f),
                strokeWidth = 2f,
            )
        }
}
