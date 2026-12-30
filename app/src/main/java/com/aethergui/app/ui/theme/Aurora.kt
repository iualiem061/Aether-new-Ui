package com.aethergui.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.aethergui.app.ui.motion.ambientFps
import com.aethergui.app.ui.motion.ambientRich
import com.aethergui.app.ui.motion.rememberDeviceTier
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.cos
import kotlin.math.sin

/**
 * Aurora — Aether GUI's own backdrop language (v1.0.11, rebuilt v1.0.22).
 *
 * v1.0.22, on the user's report ("the aurora should be more professional,
 * softer, more visible, clearer"): the old backdrop drew two glows at 8-10%
 * alpha — invisible on the light theme, a faint smudge on dark. The new one
 * is a real painted sky:
 *
 *  - a vertical gradient base (paper-light or deep-night) so the field never
 *    reads as a flat rectangle again;
 *  - three accent glows — primary, tertiary, secondary — strong enough to
 *    actually SEE (light theme carries richer pastel masses, dark theme a
 *    northern-lights night);
 *  - two drifting sine curtains, the borealis ribbons, on devices that can
 *    afford the extra fills;
 *  - the dot lattice and the horizon wave, kept but clearer.
 *
 * v1.0.22 performance pass ("smoother on weaker phones"): the backdrop no
 * longer rides the vsync. Its phases advance on a frame-capped clock
 * (60/30/20 fps by device tier) and weak phones drop the curtains, the
 * lattice and the third glow, so the eye sees the same soft sky for a third
 * of the draw cost.
 *
 * v1.1.9, the restoration: v1.1.5's "NEO is the look" hard-switch had left
 * this sky unpainted for three releases - the static glass gradient took
 * its seat and the Appearance dials (mode + intensity) went dead on the
 * shelf, which the user rightly reported as an unwanted deletion
 * ("انمیشین شفق توی بکگراند حذف شد، شدت شفق فیکس کن"). The sky is back as
 * THE wallpaper for the glass interface too - the translucent cards show it
 * through, the drifting curtains ride the frame-capped clock exactly as
 * v1.0.22 tuned them, and the 60-140% intensity dial drives every glow and
 * curtain again.
 */

/** The two drift laps, in nanoseconds - coprime so the pair never loops. */
private const val AURORA_LAP_A = 17_000_000_000L
private const val AURORA_LAP_B = 23_000_000_000L

/** The frozen composition for the still-frame mode (balanced on both modes). */
private const val FROZEN_A = 0.34f
private const val FROZEN_B = 0.58f

/**
 * The two 0..1 drift phases, advanced on a fixed-step frame-capped clock:
 * virtual time moves by exactly one cap interval per published tick, so the
 * drift steps evenly instead of alternating with vsync jitter, and a stall
 * pauses the sky instead of teleporting it. Visuals are the previous
 * (pre-clarity-pass) composition, restored at the user's request.
 */
@Composable
private fun rememberAuroraPhases(
    animated: Boolean,
    fps: Int,
): Pair<androidx.compose.runtime.State<Float>, androidx.compose.runtime.State<Float>> {
    val phaseA = remember { mutableFloatStateOf(FROZEN_A) }
    val phaseB = remember { mutableFloatStateOf(FROZEN_B) }
    LaunchedEffect(animated, fps) {
        if (!animated || fps <= 0) {
            phaseA.floatValue = FROZEN_A
            phaseB.floatValue = FROZEN_B
            return@LaunchedEffect
        }
        val intervalNanos = 1_000_000_000L / fps
        val slackNanos = minOf(4_000_000L, intervalNanos / 8)
        val offsetA = (FROZEN_A * AURORA_LAP_A).toLong()
        val offsetB = ((1f - FROZEN_B) * AURORA_LAP_B).toLong()
        var virtualNanos = 0L
        var deadline = 0L
        while (isActive) {
            var sleepMs = 0L
            withFrameNanos { now ->
                if (deadline == 0L) deadline = now + intervalNanos
                if (now >= deadline - slackNanos) {
                    virtualNanos += intervalNanos
                    phaseA.floatValue =
                        ((offsetA + virtualNanos) % AURORA_LAP_A).toFloat() / AURORA_LAP_A
                    phaseB.floatValue =
                        1f - ((offsetB + virtualNanos) % AURORA_LAP_B).toFloat() / AURORA_LAP_B
                    deadline += intervalNanos
                    if (deadline <= now) deadline = now + intervalNanos
                }
                // Battery: sleep until just before the next cap deadline
                // instead of waking on every vsync to check it (same fix
                // as CappedAmbient; the tick still lands via withFrameNanos
                // and an oversleep is absorbed by the resync above).
                val remainingNanos = deadline - slackNanos - now
                if (remainingNanos > 2_000_000L) {
                    sleepMs = remainingNanos / 1_000_000L - 1L
                }
            }
            if (sleepMs > 0L) delay(sleepMs)
        }
    }
    return phaseA to phaseB
}

/**
 * The backdrop. Draw it ONCE behind the whole app (AppRoot); screens above
 * keep opaque surfaces, so the sky reads as atmosphere between the cards.
 *
 * v1.0.22: [boost] scales every glow alpha (the Appearance intensity dial,
 * 0.6..1.4) - the same painted sky, softer or louder as the person likes.
 */
@Composable
fun Modifier.auroraBackdrop(animated: Boolean = true, boost: Float = 1f): Modifier {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val tier = rememberDeviceTier()
    val moving = animated && !com.aethergui.app.ui.motion.rememberReducedMotion() &&
        com.aethergui.app.ui.motion.rememberAppResumed()
    val (phaseA, phaseB) = rememberAuroraPhases(animated = moving, fps = tier.ambientFps)

    // The sky masses: strong enough to see on paper, deep enough to glow at night.
    val noir = dark && scheme.background == Color.Black
    val skyTop = if (noir) Color.Black else if (dark) Color(0xFF06090E) else lerp(scheme.background, scheme.primary, 0.055f)
    val skyBottom = if (dark) {
        if (noir) Color.Black else Color(0xFF030405) // mostly black, no band under nav
    } else {
        lerp(scheme.background, Color.White, 0.26f)
    }
    val intensity = boost.coerceIn(0.5f, 1.5f)
    val glowMain = scheme.primary.copy(alpha = (if (dark) 0.11f else 0.24f) * intensity)
    val glowSecond = scheme.tertiary.copy(alpha = (if (dark) 0.07f else 0.17f) * intensity)
    val glowThird = scheme.secondary.copy(alpha = (if (dark) 0.05f else 0.12f) * intensity)
    val curtainA = scheme.primary
    val curtainB = scheme.tertiary
    val curtainAlpha = (if (dark) 0.045f else 0.13f) * intensity
    val arcColor = scheme.primary
    val dotColor = scheme.onSurfaceVariant

    return drawBehind {
        // Read phases only in draw phase: ambient ticks redraw, never recompose the app.
        val tA = phaseA.value
        val tB = phaseB.value
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@drawBehind
        val twoPi = (2f * Math.PI).toFloat()

        // The sky: one quiet vertical wash that colours the whole field.
        drawRect(Brush.verticalGradient(listOf(skyTop, skyBottom), startY = 0f, endY = h))

        // Main glow: a wide soft disc wandering the upper-start third.
        val ax = w * (0.22f + 0.10f * sin(tA * twoPi))
        val ay = h * (0.13f + 0.05f * cos(tA * 2.6f * twoPi))
        val aRadius = w * 0.55f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glowMain, Color.Transparent),
                center = Offset(ax, ay),
                radius = aRadius,
            ),
            radius = aRadius,
            center = Offset(ax, ay),
        )

        // Secondary glow: smaller, opposite corner, tertiary hue.
        val bx = w * (0.86f - 0.07f * sin(tB * twoPi))
        val by = h * (0.70f + 0.06f * cos(tB * 1.7f * twoPi))
        val bRadius = w * 0.42f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glowSecond, Color.Transparent),
                center = Offset(bx, by),
                radius = bRadius,
            ),
            radius = bRadius,
            center = Offset(bx, by),
        )

        // The borealis curtains: two drifting sine ribbons across the upper
        // field - the creative signature of the backdrop. Skipped on LOW tier
        // where every fill counts.
        if (tier.ambientRich) {
            fun curtain(
                yBase: Float,
                thickness: Float,
                amp: Float,
                freq: Float,
                phase: Float,
                color: Color,
            ) {
                val step = w / 26f
                val path = Path().apply {
                    moveTo(0f, yBase + amp * sin(phase))
                    var x = 0f
                    while (x <= w) {
                        val y = yBase + amp * sin(x / w * freq * twoPi + phase)
                        lineTo(x, y)
                        x += step
                    }
                    var x2 = w
                    while (x2 >= 0f) {
                        val y = yBase + thickness + amp * 0.6f * sin(x2 / w * freq * twoPi + phase + 0.9f)
                        lineTo(x2, y)
                        x2 -= step
                    }
                    close()
                }
                val top = yBase - amp
                val bottom = yBase + thickness + amp
                drawPath(
                    path,
                    Brush.verticalGradient(
                        colors = listOf(color.copy(alpha = curtainAlpha), color.copy(alpha = 0f)),
                        startY = top,
                        endY = bottom,
                    ),
                )
            }
            val ribbonBand = h * 0.11f
            curtain(
                yBase = h * (0.14f + 0.03f * sin(tA * 1.3f * twoPi)),
                thickness = ribbonBand,
                amp = h * 0.035f,
                freq = 1.6f,
                phase = tA * twoPi,
                color = curtainA,
            )
            curtain(
                yBase = h * (0.24f + 0.03f * sin(tB * 1.1f * twoPi)),
                thickness = ribbonBand * 0.8f,
                amp = h * 0.03f,
                freq = 2.1f,
                phase = tB * twoPi * 1.4f,
                color = curtainB,
            )

            // Third glow: a quiet secondary bloom over the middle-start field.
            val cx = w * (0.30f + 0.05f * sin(tB * 1.9f * twoPi))
            val cy = h * (0.46f + 0.05f * cos(tA * 1.5f * twoPi))
            val cRadius = w * 0.34f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glowThird, Color.Transparent),
                    center = Offset(cx, cy),
                    radius = cRadius,
                ),
                radius = cRadius,
                center = Offset(cx, cy),
            )

            // Dot lattice: a quiet arc of tiny points - texture, not motion.
            val latticeY = h * 0.31f
            val step = w / 13f
            var i = 0
            while (i <= 13) {
                drawCircle(
                    color = dotColor.copy(alpha = if (dark) 0.11f else 0.16f),
                    radius = 1.7f,
                    center = Offset(step * i, latticeY + (if (i % 2 == 0) 0f else 7f)),
                )
                i++
            }
        }

        // Horizon arc: a shallow accent line echoing the connect hero's
        // wave, sitting just above where the navigation bar floats.
        val arcY = h - 130.dp.toPx() // dp, not px: px put the arc right behind the pill
        val arcPath = Path().apply {
            moveTo(0f, arcY)
            var x = 0f
            while (x <= w) {
                val y = arcY + 14f * sin((x / w) * twoPi)
                lineTo(x, y)
                x += 18f
            }
        }
        drawPath(
            arcPath,
            arcColor.copy(alpha = if (dark) 0.14f else 0.16f),
            style = Stroke(width = 2.5f),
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
 * the Compose percentage scale. NOTE the scale trap: Compose's percent is a
 * share of the SHORTER side and 50 already reads as a full stadium, so the
 * v1.0.21 "70" had been clamping into a near-pill. The user's roundness
 * scale is 0 = square, 100 = stadium, so the v1.0.22 "60 percent" the user
 * asked for maps to Compose percent = 30 (see NAV_ROUNDNESS below).
 *
 * [corner] keeps every existing call site unchanged.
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
        // Premium detail: diagonal gradient hairline - light catches the
        // top-start corner, outline tone through the middle, a whisper
        // of accent at the foot (white in Noir, so it stays monochrome).
        // Static brush, drawn once; no clock, no battery cost.
        .border(
            width = 1.dp,
            brush = Brush.linearGradient(
                0f to lerp(scheme.outlineVariant, scheme.onSurface, 0.42f),
                0.38f to scheme.outlineVariant,
                0.72f to scheme.outlineVariant.copy(alpha = 0.82f),
                1f to lerp(scheme.outlineVariant, scheme.primary, 0.28f),
            ),
            shape = shape,
        )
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

/**
 * v1.0.22: the navigation roundness, on the USER's scale - 0 is a square,
 * 100 is a full stadium. The user set it to 60 ("not too round").
 *
 * Compose's RoundedCornerShape(percent) measures the shorter side and turns
 * into a stadium at 50, so the previous "70" rendered as a clamped pill -
 * the exact "too round" the user reported. Compose percent = value / 2.
 */
const val NAV_ROUNDNESS = 60

/** The Compose percentage that renders [NAV_ROUNDNESS] on screen. */
const val NAV_ROUNDNESS_COMPOSE = NAV_ROUNDNESS / 2

// ---------------------------------------------------------------------------
// v1.1.4: the "new UI" switch (the user's «آپشن رابط کاربری جدید»).
//
// One composition-local decides the surface language of EVERY module card:
//  - CLASSIC keeps the aurora card (solid tonal surface + hairline rim);
//  - NEO swaps it for the glass module (translucent fill, specular top
//    highlight, rim gradient) - the same Liquid-Glass language the nav
//    island already speaks, now on every card, with the glass wallpaper
//    behind them (AppRoot owns that half).
// The dispatch lives in ONE modifier so a style flip restyles the whole app
// without touching a single call site twice.
// ---------------------------------------------------------------------------

/** True while the NEO (glass) interface style is active. */
val LocalNeoUi = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * The shared module-card surface. [corner] / [percent] keep every existing
 * call site's shape exactly as it was - only the paint changes with the style.
 */
@Composable
fun Modifier.aetherModule(corner: Int = 28, percent: Int = 0): Modifier {
    return if (LocalNeoUi.current) {
        val shape = if (percent > 0) {
            RoundedCornerShape(percent)
        } else {
            RoundedCornerShape(corner.dp)
        }
        glassModule(shape)
    } else {
        auroraCard(corner, percent)
    }
}
