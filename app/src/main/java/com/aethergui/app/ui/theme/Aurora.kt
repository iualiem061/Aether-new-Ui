package com.aethergui.app.ui.theme

import androidx.compose.foundation.background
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
 *
 * Clarity + smoothness pass (user: «شفق واضح‌تر، انیمیشن نرم‌تر»): the dark
 * sky was painting curtains at 2.8% over pure black - invisible. Ribbons
 * now carry a defined bright lip, ray streaks, a third ribbon and stars,
 * with local glows that leave the page #000 between them; light deepens
 * the same composition. The drift clock is fixed-step (even ticks, no
 * vsync-jitter judder, no stall teleport), paths/brushes/colours are
 * remembered instead of rebuilt per frame, and LOW tier keeps one curtain
 * instead of none. Modes (animated/static/off), reduced-motion and the
 * intensity boost keep their exact contract.
 */

/** The two drift laps, in nanoseconds - coprime so the pair never loops. */
private const val AURORA_LAP_A = 17_000_000_000L
private const val AURORA_LAP_B = 23_000_000_000L

/** The frozen composition for the still-frame mode (balanced on both modes). */
private const val FROZEN_A = 0.34f
private const val FROZEN_B = 0.58f

/** Samples along one curtain edge; quadratic smoothing does the rest. */
private const val CURTAIN_SEGMENTS = 24

private const val TAU = 6.2831855f

/**
 * The two 0..1 drift phases, advanced on a fixed-step frame-capped clock
 * (the same discipline as CappedAmbient): virtual time moves by exactly one
 * cap interval per published tick on an ideal deadline grid, so the drift
 * steps evenly instead of alternating 33/50 ms with vsync jitter, and a
 * stall pauses the sky instead of teleporting it. The phases start AT the
 * frozen composition, so animated/static/reduced-motion hand over to each
 * other with no jump. When [animated] is false the pair freezes to the
 * hand-picked still frame; the same picture, zero moving parts.
 */
@Composable
private fun rememberAuroraPhases(
    animated: Boolean,
    fps: Int,
): Pair<androidx.compose.runtime.State<Float>, androidx.compose.runtime.State<Float>> {
    val phaseA = remember { mutableFloatStateOf(FROZEN_A) }
    val phaseB = remember { mutableFloatStateOf(FROZEN_B) }
    // Always composed, keyed on the inputs: toggling the mode must not
    // change the slot-table shape (the old early-return did exactly that,
    // and also wrote state during composition).
    LaunchedEffect(animated, fps) {
        if (!animated || fps <= 0) {
            phaseA.floatValue = FROZEN_A
            phaseB.floatValue = FROZEN_B
            return@LaunchedEffect
        }
        val intervalNanos = 1_000_000_000L / fps
        val slackNanos = minOf(4_000_000L, intervalNanos / 8)
        // Phase offsets so virtual t=0 IS the frozen composition.
        val offsetA = (FROZEN_A * AURORA_LAP_A).toLong()
        val offsetB = ((1f - FROZEN_B) * AURORA_LAP_B).toLong()
        var virtualNanos = 0L
        var deadline = 0L
        while (isActive) {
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
            }
        }
    }
    return phaseA to phaseB
}

/**
 * Every colour the backdrop paints, resolved ONCE per scheme/intensity
 * change instead of per frame. Alphas are the clarity pass: on the old
 * numbers the dark sky painted its curtains at 2.8% and its main glow at
 * 5.5% - on a pure-black page that is not a dim aurora, it is no aurora.
 * The dark masses now peak where a borealis over black actually reads
 * (curtain fill ~20%, rim ~55%, glow ~16%) but stay LOCAL - smaller radii
 * and a mid stop that falls off fast, so the page remains #000 between the
 * ribbons instead of washing blue-black. Light keeps its pastel masses,
 * slightly deepened so the ribbons survive on paper.
 */
private class AuroraPaint(
    val skyColors: List<Color>,
    val glowStops: Array<Array<Pair<Float, Color>>>,
    val curtainStops: Array<Array<Pair<Float, Color>>>,
    val rimColors: Array<Color>,
    val rayColors: Array<Color>,
    val rayAlpha: FloatArray,
    val starColors: Array<Color>,
    val starAlpha: Float,
    val arcColor: Color,
)

private fun auroraPaint(
    scheme: androidx.compose.material3.ColorScheme,
    dark: Boolean,
    intensity: Float,
): AuroraPaint {
    fun a(base: Float): Float = (base * intensity).coerceIn(0f, 0.9f)
    val hues = arrayOf(scheme.primary, scheme.tertiary, scheme.secondary)
    val glowPeak = if (dark) floatArrayOf(0.16f, 0.11f, 0.09f) else floatArrayOf(0.26f, 0.19f, 0.14f)
    val curtainPeak =
        if (dark) floatArrayOf(0.20f, 0.16f, 0.12f) else floatArrayOf(0.17f, 0.14f, 0.10f)
    val rimPeak = if (dark) floatArrayOf(0.55f, 0.45f, 0.34f) else floatArrayOf(0.32f, 0.26f, 0.19f)
    return AuroraPaint(
        skyColors = if (dark) {
            emptyList() // solid #000, no gradient shader at all
        } else {
            listOf(
                lerp(scheme.background, scheme.primary, 0.07f),
                lerp(scheme.background, Color.White, 0.30f),
            )
        },
        glowStops = Array(3) { i ->
            arrayOf(
                0f to hues[i].copy(alpha = a(glowPeak[i])),
                0.45f to hues[i].copy(alpha = a(glowPeak[i] * 0.42f)),
                1f to Color.Transparent,
            )
        },
        curtainStops = Array(3) { i ->
            arrayOf(
                0f to hues[i].copy(alpha = a(curtainPeak[i])),
                0.38f to hues[i].copy(alpha = a(curtainPeak[i] * 0.52f)),
                1f to hues[i].copy(alpha = 0f),
            )
        },
        // The defined upper edge: hue lifted toward white so the rim reads
        // as the bright lip of the curtain, not another wash.
        rimColors = Array(3) { i ->
            lerp(hues[i], Color.White, if (dark) 0.38f else 0.12f)
                .copy(alpha = a(rimPeak[i]))
        },
        rayColors = Array(3) { i -> lerp(hues[i], Color.White, if (dark) 0.25f else 0.05f) },
        rayAlpha = floatArrayOf(
            a(if (dark) 0.17f else 0.11f),
            a(if (dark) 0.13f else 0.09f),
            0f,
        ),
        starColors = arrayOf(
            if (dark) Color.White else scheme.onSurfaceVariant,
            lerp(scheme.primary, Color.White, if (dark) 0.45f else 0.1f),
            lerp(scheme.tertiary, Color.White, if (dark) 0.45f else 0.1f),
        ),
        starAlpha = a(if (dark) 0.55f else 0.20f),
        arcColor = scheme.primary.copy(alpha = a(if (dark) 0.14f else 0.20f)),
    )
}

/**
 * Draw-time scratch, remembered across frames: reused paths and sample
 * buffers, plus the gradient brushes cached against a 16px-quantised band
 * (the curtains drift a few px per tick, so most frames reuse the shader
 * instead of allocating a new one). Nothing here is read during
 * composition; the draw phase owns it.
 */
private class AuroraCache {
    val fillPaths = Array(3) { Path() }
    val rimPaths = Array(3) { Path() }
    val arcPath = Path()
    val topYs = FloatArray(CURTAIN_SEGMENTS + 1)
    val bottomYs = FloatArray(CURTAIN_SEGMENTS + 1)
    var skyBrush: Brush? = null
    var skyHeight = -1f
    var skyColorsRef: List<Color>? = null
    val curtainBrushes = arrayOfNulls<Brush>(3)
    val curtainKeys = LongArray(3) { Long.MIN_VALUE }
    val curtainStopsRef = arrayOfNulls<Array<Pair<Float, Color>>>(3)
    var strokeScale = -1f
    var rimStroke = Stroke(width = 2f)
    var rimGlowStroke = Stroke(width = 7f)
    var arcStroke = Stroke(width = 2.5f)

    fun strokesFor(scale: Float) {
        if (scale == strokeScale) return
        strokeScale = scale
        rimStroke = Stroke(
            width = scale * 2.2f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round,
        )
        rimGlowStroke = Stroke(
            width = scale * 7.5f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round,
        )
        arcStroke = Stroke(width = scale * 2.5f)
    }
}

/** Deterministic star field: same sky every launch, zero per-frame cost to place. */
private class StarField(val count: Int) {
    val x = FloatArray(count)
    val y = FloatArray(count)
    val r = FloatArray(count)
    val seed = FloatArray(count)
    val tint = IntArray(count)

    init {
        var state = 0x2F6E2B1
        fun next(): Float {
            state = state * 1103515245 + 12345
            return ((state ushr 16) and 0x7FFF) / 32767f
        }
        for (i in 0 until count) {
            x[i] = next()
            val v = next()
            y[i] = 0.02f + 0.50f * v * v // denser toward the top of the sky
            r[i] = 0.9f + 1.8f * next()
            seed[i] = next()
            tint[i] = when {
                i % 5 == 0 -> 1
                i % 7 == 0 -> 2
                else -> 0
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawAuroraGlow(
    center: Offset,
    radius: Float,
    stops: Array<Pair<Float, Color>>,
) {
    drawCircle(
        brush = Brush.radialGradient(colorStops = stops, center = center, radius = radius),
        radius = radius,
        center = center,
    )
}

/**
 * One borealis curtain: a two-harmonic sine ribbon (the second harmonic
 * keeps it from reading as a mechanical wave) with a defined bright lip,
 * a soft halo under the lip, and - on rich devices - the vertical ray
 * streaks that make a curtain read as aurora rather than coloured fog.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCurtain(
    cache: AuroraCache,
    paint: AuroraPaint,
    index: Int,
    yBase: Float,
    thickness: Float,
    amp: Float,
    freq: Float,
    phase: Float,
    rays: Int,
    scale: Float,
) {
    val w = size.width
    val top = cache.topYs
    val bottom = cache.bottomYs
    for (i in 0..CURTAIN_SEGMENTS) {
        val u = i.toFloat() / CURTAIN_SEGMENTS
        val wave = u * freq * TAU + phase
        val y = yBase + amp * sin(wave) + amp * 0.45f * sin(u * freq * 2.7f * TAU - phase * 1.6f + 1.3f)
        top[i] = y
        bottom[i] = y + thickness * (0.72f + 0.28f * sin(wave + 0.9f))
    }
    val step = w / CURTAIN_SEGMENTS
    val fill = cache.fillPaths[index]
    val rim = cache.rimPaths[index]
    fill.reset()
    rim.reset()
    fill.moveTo(0f, top[0])
    rim.moveTo(0f, top[0])
    for (i in 1 until CURTAIN_SEGMENTS) {
        val cx = i * step
        val mx = (i + 0.5f) * step
        val my = (top[i] + top[i + 1]) * 0.5f
        fill.quadraticTo(cx, top[i], mx, my)
        rim.quadraticTo(cx, top[i], mx, my)
    }
    fill.lineTo(w, top[CURTAIN_SEGMENTS])
    rim.lineTo(w, top[CURTAIN_SEGMENTS])
    fill.lineTo(w, bottom[CURTAIN_SEGMENTS])
    for (i in CURTAIN_SEGMENTS - 1 downTo 1) {
        fill.quadraticTo(
            i * step,
            bottom[i],
            (i - 0.5f) * step,
            (bottom[i] + bottom[i - 1]) * 0.5f,
        )
    }
    fill.lineTo(0f, bottom[0])
    fill.close()

    // Gradient band quantised to 16px so the brush (and its shader) is
    // reused across the slow drift instead of rebuilt every tick.
    val topQ = ((yBase - amp * 1.5f) / 16f).toInt()
    val bottomQ = ((yBase + thickness + amp * 0.5f) / 16f).toInt() + 1
    val key = (topQ.toLong() shl 32) or (bottomQ.toLong() and 0xFFFFFFFFL)
    val stops = paint.curtainStops[index]
    var brush = cache.curtainBrushes[index]
    if (brush == null || cache.curtainKeys[index] != key || cache.curtainStopsRef[index] !== stops) {
        brush = Brush.verticalGradient(
            colorStops = stops,
            startY = topQ * 16f,
            endY = bottomQ * 16f,
        )
        cache.curtainBrushes[index] = brush
        cache.curtainKeys[index] = key
        cache.curtainStopsRef[index] = stops
    }
    drawPath(fill, brush)

    if (rays > 0) {
        val rayColor = paint.rayColors[index]
        val rayAlpha = paint.rayAlpha[index]
        val rayWidth = scale * 2.4f
        for (j in 0 until rays) {
            val u = (j + 0.5f) / rays
            val pos = u * CURTAIN_SEGMENTS
            val i0 = pos.toInt().coerceAtMost(CURTAIN_SEGMENTS - 1)
            val frac = pos - i0
            val topY = top[i0] + (top[i0 + 1] - top[i0]) * frac
            val band = (bottom[i0] + (bottom[i0 + 1] - bottom[i0]) * frac) - topY
            val shimmer = 0.5f + 0.5f * sin(j * 2.399f + phase * 2.2f)
            val len = band * (0.40f + 0.55f * shimmer)
            val alpha = rayAlpha * (0.30f + 0.70f * (0.5f + 0.5f * sin(j * 1.7f - phase * 3.1f)))
            val x = u * w
            drawLine(
                color = rayColor.copy(alpha = alpha),
                start = Offset(x, topY + scale * 2f),
                end = Offset(x + band * 0.06f, topY + len),
                strokeWidth = rayWidth,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
        }
    }

    // Halo first, bright lip on top: the edge definition the old wash lacked.
    val rimColor = paint.rimColors[index]
    drawPath(rim, rimColor.copy(alpha = rimColor.alpha * 0.32f), style = cache.rimGlowStroke)
    drawPath(rim, rimColor, style = cache.rimStroke)
}

/**
 * The backdrop. Draw it ONCE behind the whole app (AppRoot); screens above
 * keep opaque surfaces, so the sky reads as atmosphere between the cards.
 *
 * [boost] scales every glow/curtain alpha (the intensity dial, 0.6..1.4) -
 * the same painted sky, softer or louder as the person likes. Dark stays
 * pure #000 with the aurora as local ribbons/glows over it; light carries
 * the pastel version of the same composition. LOW-tier phones keep one
 * curtain and a sparse star field (the old build dropped the curtains
 * there entirely, which on dark left them with no aurora at all); rich
 * devices add the second/third ribbons, the ray streaks and the third glow.
 */
@Composable
fun Modifier.auroraBackdrop(animated: Boolean = true, boost: Float = 1f): Modifier {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val tier = rememberDeviceTier()
    val moving = animated && !com.aethergui.app.ui.motion.rememberReducedMotion()
    val (phaseA, phaseB) = rememberAuroraPhases(animated = moving, fps = tier.ambientFps)
    val intensity = boost.coerceIn(0.5f, 1.5f)
    val paint = remember(scheme, dark, intensity) { auroraPaint(scheme, dark, intensity) }
    val cache = remember { AuroraCache() }
    val stars = remember { StarField(40) }
    val rich = tier.ambientRich

    return drawBehind {
        // Read phases only in draw phase: ambient ticks redraw, never recompose the app.
        val tA = phaseA.value
        val tB = phaseB.value
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@drawBehind
        val scale = (w / 1080f).coerceIn(0.7f, 1.6f)
        cache.strokesFor(scale)

        // The sky: pure black on dark (no wash, no shader), one quiet
        // vertical wash on light, brush cached per height.
        if (dark) {
            drawRect(Color.Black)
        } else {
            var sky = cache.skyBrush
            if (sky == null || cache.skyHeight != h || cache.skyColorsRef !== paint.skyColors) {
                sky = Brush.verticalGradient(paint.skyColors, startY = 0f, endY = h)
                cache.skyBrush = sky
                cache.skyHeight = h
                cache.skyColorsRef = paint.skyColors
            }
            drawRect(sky)
        }

        // Stars behind the ribbons, twinkling on the drift phases. Cheap:
        // a few dozen tiny circles, no paths, no brushes.
        val starCount = if (rich) stars.count else 16
        for (i in 0 until starCount) {
            val twinkle = 0.45f + 0.55f *
                (0.5f + 0.5f * sin((tA * 2f + stars.seed[i]) * TAU))
            drawCircle(
                color = paint.starColors[stars.tint[i]]
                    .copy(alpha = paint.starAlpha * twinkle),
                radius = stars.r[i] * scale,
                center = Offset(stars.x[i] * w, stars.y[i] * h),
            )
        }

        // Main glow: a wide soft disc wandering the upper-start third.
        val aRadius = w * 0.50f
        drawAuroraGlow(
            center = Offset(
                w * (0.22f + 0.10f * sin(tA * TAU)),
                h * (0.13f + 0.05f * cos(tA * 2.6f * TAU)),
            ),
            radius = aRadius,
            stops = paint.glowStops[0],
        )
        // Secondary glow: smaller, opposite corner, tertiary hue.
        val bRadius = w * 0.38f
        drawAuroraGlow(
            center = Offset(
                w * (0.86f - 0.07f * sin(tB * TAU)),
                h * (0.70f + 0.06f * cos(tB * 1.7f * TAU)),
            ),
            radius = bRadius,
            stops = paint.glowStops[1],
        )

        // The borealis curtains across the upper field.
        val ribbonBand = h * 0.115f
        drawCurtain(
            cache = cache,
            paint = paint,
            index = 0,
            yBase = h * (0.125f + 0.028f * sin(tA * 1.3f * TAU)),
            thickness = ribbonBand,
            amp = h * 0.034f,
            freq = 1.6f,
            phase = tA * TAU,
            rays = if (rich) 22 else 0,
            scale = scale,
        )
        if (rich) {
            drawCurtain(
                cache = cache,
                paint = paint,
                index = 1,
                yBase = h * (0.235f + 0.028f * sin(tB * 1.1f * TAU)),
                thickness = ribbonBand * 0.82f,
                amp = h * 0.029f,
                freq = 2.1f,
                phase = tB * TAU * 1.4f,
                rays = 16,
                scale = scale,
            )
            drawCurtain(
                cache = cache,
                paint = paint,
                index = 2,
                yBase = h * (0.335f + 0.022f * sin(tA * 0.9f * TAU + 2.1f)),
                thickness = ribbonBand * 0.62f,
                amp = h * 0.024f,
                freq = 2.6f,
                phase = -tB * TAU * 1.1f,
                rays = 0,
                scale = scale,
            )
            // Third glow: a quiet secondary bloom over the middle-start field.
            val cRadius = w * 0.32f
            drawAuroraGlow(
                center = Offset(
                    w * (0.30f + 0.05f * sin(tB * 1.9f * TAU)),
                    h * (0.46f + 0.05f * cos(tA * 1.5f * TAU)),
                ),
                radius = cRadius,
                stops = paint.glowStops[2],
            )
        }

        // Horizon arc: a shallow accent line echoing the connect hero's
        // wave, sitting just above where the navigation bar floats.
        val arcY = h - 130f * scale
        val arc = cache.arcPath
        arc.reset()
        arc.moveTo(0f, arcY)
        var x = 0f
        val arcStep = 18f * scale
        while (x <= w) {
            arc.lineTo(x, arcY + 14f * scale * sin((x / w) * TAU + tA * TAU * 0.5f))
            x += arcStep
        }
        drawPath(arc, paint.arcColor, style = cache.arcStroke)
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
