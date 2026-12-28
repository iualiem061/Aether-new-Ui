@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.aethergui.app.ui.motion



import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

/**
 * v1.0.22: the shared ambient period factor for this device - all of this
 * file's infinite loops stretch by it, so the moving decorations read smooth
 * on weaker phones too (the user's "smoother based on processing power").
 */
@Composable
private fun rememberAmbientScale(): Float = rememberDeviceTier().ambientPeriodScale

/**
 * LivelyMotion, v1.0.15 - the second motion library.
 *
 * [SoftMotion] carries the calm ambient layer (springs, breathing, drift).
 * This file carries the EXPRESSIVE layer: the popular, felt-everywhere
 * moves people know from the best Android apps - shimmer, shake, stagger,
 * count-up numbers, icon morphs, typing dots, marquee, radar rings, one-shot
 * success bursts. Every primitive:
 *
 *  - respects reduced motion ([rememberReducedMotion] also covers the new
 *    in-app Reduce motion switch): one-shot entrances collapse to plain
 *    fades, infinite loops freeze;
 *  - keeps durations in the 220-600ms window where motion feels quick but
 *    never twitchy;
 *  - draws only with theme colours, so accents follow the palette.
 */
// ---------------------------------------------------------------------------------------------

/**
 * 1. Shimmer: a soft diagonal light band sweeping across a placeholder row.
 * Wire wherever content is genuinely loading (the split-tunnel app scan).
 */
@Composable
fun Modifier.livelyShimmer(enabled: Boolean = true, bandAlpha: Float = 0.10f): Modifier {
    if (!enabled) return this
    // v1.1.6: frame-capped ambient clock - the same sweep, far less draw work.
    val ambient = rememberAmbientScale()  // v1.0.22: device-scaled period
    val phase = rememberCappedPhaseState((1_650 * ambient).toInt())
    val band = MaterialTheme.colorScheme.onSurface
    return drawWithContent {
        drawContent()
        val fraction = -0.6f + 2.2f * phase.value
        val bandWidth = size.width * 0.45f
        val startX = size.width * fraction
        drawRect(
            brush = Brush.linearGradient(
                0f to Color.Transparent,
                0.5f to band.copy(alpha = bandAlpha),
                1f to Color.Transparent,
                start = Offset(startX, 0f),
                end = Offset(startX + bandWidth, size.height),
            ),
        )
    }
}

/**
 * 2. Shake: one short horizontal "no" wobble, re-triggered whenever [key]
 * changes. For error cards - motion that says something was refused.
 */
@Composable
fun Modifier.livelyShake(key: Any?): Modifier {
    val reduced = rememberReducedMotion()
    val shake = remember { Animatable(0f) }
    LaunchedEffect(key) {
        if (key == null || reduced) return@LaunchedEffect
        shake.snapTo(0f)
        shake.animateTo(
            1f,
            keyframes {
                durationMillis = 420
                0.18f at 40
                -0.14f at 110
                0.10f at 180
                -0.06f at 250
                0.0f at 330
            },
        )
    }
    return graphicsLayer { translationX = 12.dp.toPx() * shake.value }
}

/**
 * 3. Bounce-in: one-shot spring overshoot entrance (scale 0.92 -> 1 with
 * fade), re-triggered whenever [key] changes. For verdict and exit cards.
 */
@Composable
fun Modifier.livelyBounceIn(key: Any?): Modifier {
    val reduced = rememberReducedMotion()
    val appear = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(key) {
        if (reduced) return@LaunchedEffect
        appear.snapTo(0f)
        appear.animateTo(
            1f,
            spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        )
    }
    return graphicsLayer {
        alpha = appear.value.coerceIn(0f, 1f)
        scaleX = 0.92f + 0.08f * appear.value
        scaleY = 0.92f + 0.08f * appear.value
    }
}

/**
 * 4. Stagger: entrance for list rows - each item slides up and fades in a
 * few frames after the one above it (capped so long lists settle fast).
 */
@Composable
fun Modifier.livelyStagger(index: Int): Modifier {
    val reduced = rememberReducedMotion()
    val appear = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (reduced) return@LaunchedEffect
        appear.animateTo(
            1f,
            tween(300, delayMillis = (index * 32).coerceAtMost(260), easing = FastOutSlowInEasing),
        )
    }
    return graphicsLayer {
        alpha = appear.value
        translationY = (1f - appear.value) * 16.dp.toPx()
    }
}

/**
 * 5. Wobble: a small rotational nod when a value flips (checkbox ticks in
 * the split list). Small enough to feel like a click of acknowledgement.
 */
@Composable
fun Modifier.livelyWobbleOnChange(key: Any?): Modifier {
    val reduced = rememberReducedMotion()
    val wobble = remember { Animatable(0f) }
    LaunchedEffect(key) {
        if (key == null || reduced) return@LaunchedEffect
        wobble.snapTo(0f)
        wobble.animateTo(
            1f,
            keyframes {
                durationMillis = 320
                0.6f at 60
                -0.35f at 150
                0.15f at 230
                0.0f at 300
            },
        )
    }
    return graphicsLayer { rotationZ = 8f * wobble.value }
}

/**
 * 6. Glow pulse: a breathing border for the one card that is "live" (the
 * stats module while the tunnel is up). Alpha swells slowly, never blinks.
 */
@Composable
fun Modifier.livelyGlowPulse(active: Boolean, color: Color? = null): Modifier {
    // v1.0.22 lag pass: the transition used to be created (and run!) even
    // when inactive - every card carrying this modifier kept a hidden
    // infinite loop alive on low-tier phones for nothing. An inactive glow
    // now returns BEFORE any animation exists.
    if (!active) return this
    val reduced = rememberReducedMotion()
    val glowColor = color ?: MaterialTheme.colorScheme.primary
    // v1.1.6: frame-capped ambient clock - the same breathing rim, lighter.
    val ambient = rememberAmbientScale()  // v1.0.22: device-scaled period
    val breath = rememberCappedBreathState((2_600 * ambient).toInt(), active = !reduced)
    return drawWithContent {
        drawContent()
        val alpha = if (reduced) 0.18f else 0.16f + 0.14f * breath.value
        drawRoundRect(
            color = glowColor.copy(alpha = alpha),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(28.dp.toPx()),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6.dp.toPx()),
        )
    }
}

/**
 * 7. Heartbeat: the double-thump scale pulse for the connected status dot.
 * Rings once per ~1.6s: thump, echo, rest.
 */
@Composable
fun Modifier.livelyHeartbeat(active: Boolean): Modifier {
    val reduced = rememberReducedMotion()
    if (!active || reduced) return this
    // v1.1.6: frame-capped ambient clock - the same thump cycle, lighter.
    val ambient = rememberAmbientScale()  // v1.0.22: device-scaled period
    val phase = rememberCappedPhaseState((1_600 * ambient).toInt())
    return graphicsLayer {
        val scale = keyframeBeat(phase.value)
        scaleX = scale
        scaleY = scale
    }
}

private fun keyframeBeat(t: Float): Float {
    // Two quick thumps inside the first 30% of the cycle, then rest.
    return when {
        t < 0.12f -> 1f + 0.40f * sin01(t / 0.12f)
        t < 0.24f -> 1.10f - 0.10f * sin01((t - 0.12f) / 0.12f)
        t < 0.34f -> 1f + 0.22f * sin01((t - 0.24f) / 0.10f)
        else -> 1f
    }
}

internal fun sin01(x: Float): Float = (0.5f - 0.5f * kotlin.math.cos(x * kotlin.math.PI.toFloat())).coerceIn(0f, 1f)

/**
 * 8. Pulsing halo: expanding, fading radar rings behind a busy control -
 * the universal "looking for the network" signal. Drawn, not laid out, so
 * it never pushes neighbours around.
 */
@Composable
fun Modifier.livelyRings(active: Boolean, color: Color? = null): Modifier {
    val reduced = rememberReducedMotion()
    if (!active) return this
    val ringColor = color ?: MaterialTheme.colorScheme.primary
    // v1.1.6: frame-capped ambient clock - the same ripple, lighter.
    val ambient = rememberAmbientScale()  // v1.0.22: device-scaled period
    val phaseState = rememberCappedPhaseState((1_900 * ambient).toInt(), active = !reduced)
    return drawWithContent {
        drawContent()
        val t = if (reduced) 0f else phaseState.value
        val maxRadius = size.minDimension * 0.9f
        repeat(3) { i ->
            val phase = (t + i / 3f) % 1f
            drawCircle(
                color = ringColor.copy(alpha = (1f - phase) * 0.22f),
                radius = maxRadius * phase,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()),
            )
        }
    }
}

/**
 * 9. Success burst: a one-shot expanding ring + soft overshoot when [key]
 * flips to a truthy value - the connect moment on the power knob.
 */
@Composable
fun Modifier.livelyBurst(key: Any?): Modifier {
    val reduced = rememberReducedMotion()
    val burst = remember { Animatable(0f) }
    LaunchedEffect(key) {
        if (key == null || reduced) return@LaunchedEffect
        burst.snapTo(0f)
        burst.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
    }
    if (burst.value <= 0f || burst.value >= 1f) return this
    val ring = MaterialTheme.colorScheme.primary
    return drawWithContent {
        drawContent()
        val maxRadius = size.minDimension * 1.05f
        drawCircle(
            color = ring.copy(alpha = (1f - burst.value) * 0.35f),
            radius = maxRadius * burst.value,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx() * (1f - burst.value)),
        )
    }
}

/**
 * 10. Count-up: numbers that roll to their new value instead of snapping.
 * For live stats (usage totals) - 420ms is under one sample period, so the
 * digits feel alive without ever lagging behind the truth.
 */
@Composable
fun CountUpText(
    value: Long,
    format: (Long) -> String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
) {
    val reduced = rememberReducedMotion()
    val anim = remember { Animatable(value.toFloat()) }
    LaunchedEffect(value) {
        if (reduced) {
            anim.snapTo(value.toFloat())
        } else {
            anim.animateTo(value.toFloat(), spring(dampingRatio = 0.95f, stiffness = 420f))
        }
    }
    Text(text = format(anim.value.toLong()), style = style, color = color, modifier = modifier)
}

/**
 * 11. Typing dots: the "still negotiating..." companion - three dots that
 * pulse in sequence after the label. Plain and quiet.
 */
@Composable
fun TypingDots(
    label: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
) {
    val reduced = rememberReducedMotion()
    // v1.1.6: ONE frame-capped clock drives all three dots (the documented
    // "pulse in sequence" stagger is now a true sustained offset, and the
    // per-second recomposition count drops from ~120 to the ambient fps).
    val ambient = rememberAmbientScale()  // v1.0.22: device-scaled period
    val elapsedState = rememberCappedElapsedState(
        rememberDeviceTier().ambientFps,
        active = !reduced,
    )
    Row(modifier = modifier, verticalAlignment = Alignment.Bottom) {
        Text(text = label, style = style, color = color)
        Spacer(Modifier.width(4.dp))
        repeat(3) { i ->
            val dotLap = (560 * ambient).toInt()
            val shifted = (elapsedState.value - i * 180L).coerceAtLeast(0L)
            val raw = 0.5f - 0.5f * kotlin.math.cos(
                ((shifted % dotLap.toLong()).toFloat() / dotLap) * 2f * kotlin.math.PI.toFloat(),
            )
            val phase = 0.25f + 0.65f * raw
            Box(
                Modifier
                    .padding(horizontal = 1.5.dp)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(
                        (if (color != Color.Unspecified) color else MaterialTheme.colorScheme.onSurfaceVariant)
                            .copy(alpha = if (reduced) 0.7f else phase),
                    ),
            )
        }
    }
}

/**
 * 17. Orbit, v1.0.16: a small accent satellite tracing an elliptical loop
 * around the element while [active], with a short arc of light trailing it -
 * the busy mark for icons whose FACE must stay readable (a profile globe
 * spinning on its axis reads as a decade-old loading spinner; a satellite
 * circling it says "reaching the network" and keeps the glyph upright).
 * Parks hidden when off; reduced motion leaves a single quiet static ring.
 */
@Composable
fun Modifier.livelyOrbit(active: Boolean, color: Color? = null): Modifier {
    val reduced = rememberReducedMotion()
    if (!active) return this
    val orbitColor = color ?: MaterialTheme.colorScheme.primary
    // v1.1.6: frame-capped ambient clock - the same satellite loop, lighter.
    val ambient = rememberAmbientScale()  // v1.0.22: device-scaled period
    val phaseState = rememberCappedPhaseState((1_900 * ambient).toInt(), active = !reduced)
    return drawWithContent {
        drawContent()
        val angle = if (reduced) 0f else 360f * phaseState.value
        val cx = size.width / 2f
        val cy = size.height / 2f
        val rx = size.width * 0.46f
        val ry = size.height * 0.34f
        if (reduced) {
            // A still, faint ring carries the same meaning without motion.
            drawCircle(
                color = orbitColor.copy(alpha = 0.22f),
                radius = kotlin.math.min(rx, ry),
                center = Offset(cx, cy),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()),
            )
            return@drawWithContent
        }
        val rad = kotlin.math.PI.toFloat() * angle / 180f
        // The elliptical path squashes the loop so it reads as a satellite
        // field, not a clock hand.
        val satX = cx + rx * kotlin.math.cos(rad)
        val satY = cy + ry * kotlin.math.sin(rad)
        // Trailing light: a short arc behind the satellite, thickest at the
        // head, thinnest at the tail - the wake of the moving dot.
        val tail = 70f
        var t = 0
        val steps = 10
        while (t < steps) {
            val f = t.toFloat() / steps
            val tailRad = rad - (tail / 180f * kotlin.math.PI.toFloat()) * (1f - f)
            val px = cx + rx * kotlin.math.cos(tailRad)
            val py = cy + ry * kotlin.math.sin(tailRad)
            drawCircle(
                color = orbitColor.copy(alpha = 0.34f * (1f - f)),
                radius = 1.6.dp.toPx() * (1f - 0.55f * f),
                center = Offset(px, py),
            )
            t++
        }
        // The satellite itself, with a soft breathing halo so it never reads
        // as a dead pixel.
        drawCircle(orbitColor.copy(alpha = 0.20f), radius = 5.dp.toPx(), center = Offset(satX, satY))
        drawCircle(orbitColor, radius = 2.4.dp.toPx(), center = Offset(satX, satY))
    }
}

/**
 * 16. Spin: slow continuous rotation of ANY content while [active] -
 * wraps avatars and icons that are "working on it" (the negotiating profile
 * globe). Parks at 0 when off. [SpinningIcon] is the ImageVector shortcut.
 */
@Composable
fun Modifier.livelySpin(active: Boolean): Modifier {
    val reduced = rememberReducedMotion()
    // v1.1.6: frame-capped ambient clock, and the loop now exists only while
    // active (the old transition kept ticking for parked spins too).
    val ambient = rememberAmbientScale()  // v1.0.22: device-scaled period
    val phaseState = rememberCappedPhaseState(
        (2_200 * ambient).toInt(),
        active = active && !reduced,
    )
    if (!active) return this
    return graphicsLayer { rotationZ = if (reduced) 0f else 360f * phaseState.value }
}

/**
 * 12. Spinning icon: slow continuous rotation while [active]; parks at 0
 * when off. The "working on it" state for scanning/detecting icons.
 */
@Composable
fun SpinningIcon(
    icon: ImageVector,
    active: Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    val reduced = rememberReducedMotion()
    // v1.1.6: frame-capped ambient clock - the same slow spin, lighter.
    val ambient = rememberAmbientScale()  // v1.0.22: device-scaled period
    val phaseState = rememberCappedPhaseState(
        (2_200 * ambient).toInt(),
        active = active && !reduced,
    )
    Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier.graphicsLayer { rotationZ = if (active && !reduced) 360f * phaseState.value else 0f },
    )
}

/**
 * 13. Animated state icon: cross-fades between two icons with a quarter-turn
 * and a scale spring - the power knob flipping between power and stop, the
 * profile globe swapping to a checkmark on connect.
 */
@Composable
fun <T> AnimatedStateIcon(
    key: T,
    icons: Map<T, ImageVector>,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    val reduced = rememberReducedMotion()
    AnimatedContent(
        targetState = key,
        transitionSpec = {
            if (reduced) {
                fadeIn(tween(90)) togetherWith fadeOut(tween(90))
            } else {
                // Scale settle + quick fade; no bounce, transform/alpha only.
                (
                    scaleIn(
                        initialScale = 0.7f,
                        animationSpec = spring(dampingRatio = 0.9f, stiffness = 520f),
                    ) + fadeIn(tween(160))
                    ) togetherWith (fadeOut(tween(110)) + scaleOut(targetScale = 0.8f, animationSpec = tween(110)))
            }
        },
        label = "lively-state-icon",
        modifier = modifier,
    ) { current ->
        Icon(
            imageVector = icons[current] ?: Icons.Rounded.ExpandMore,
            contentDescription = contentDescription,
            tint = tint,
        )
    }
}

/**
 * 14. Chevron with overshoot: the accordion chevron that swings past its
 * target and settles back - M3's expressive version of "expand".
 */
@Composable
fun ExpandableChevron(expanded: Boolean, modifier: Modifier = Modifier) {
    val reduced = rememberReducedMotion()
    val angle = animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = motionSpec(reduced, stiffness = 520f),
        label = "lively-chevron",
    )
    Icon(
        imageVector = Icons.Rounded.ExpandMore,
        contentDescription = null,
        modifier = modifier.graphicsLayer { rotationZ = angle.value },
    )
}

/**
 * 15. Marquee: long single-line values (exit locations, profile names)
 * that would otherwise ellipsize get the classic once-in-a-while scroll,
 * exactly like Android's own notification titles.
 */
@Composable
fun MarqueeText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
) {
    Box(modifier = modifier.clip(RoundedCornerShape(6.dp)).basicMarquee(iterations = 3)) {
        Text(text = text, style = style, color = color, maxLines = 1)
    }
}

// ---------------------------------------------------------------------------------------------
// v1.0.26 - the Liquid Glass trio, the user's "more smooth animations +
// a more creative connection card" ask. All three freeze under reduced
// motion and stretch their periods by the device tier like every other
// primitive here.
// ---------------------------------------------------------------------------------------------

/**
 * 16. Sheen: a slow diagonal light band sweeping across the whole surface
 * while [active] - the glass-card "specular sweep" the ZedSecure GlassZ
 * hero carries (its shine band, slowed to a calm 7s lap). The band is a
 * wide transparent-white gradient so it reads as light on the glass, never
 * as a progress bar; the surface under it stays fully legible.
 */
@Composable
fun Modifier.livelySheen(active: Boolean, bandAlpha: Float = 0.07f): Modifier {
    val reduced = rememberReducedMotion()
    val ambient = rememberAmbientScale()
    // v1.1.6: frame-capped ambient clock, and no clock at all while parked.
    val phaseState = rememberCappedPhaseState(
        (7_000 * ambient).toInt(),
        active = active && !reduced,
    )
    if (!active || reduced) return this
    val sheen = MaterialTheme.colorScheme.onSurface
    return drawWithContent {
        drawContent()
        val fraction = -0.7f + 2.4f * phaseState.value
        val bandWidth = size.width * 0.55f
        val startX = size.width * fraction
        drawRect(
            brush = Brush.linearGradient(
                0f to Color.Transparent,
                0.5f to sheen.copy(alpha = bandAlpha),
                1f to Color.Transparent,
                start = Offset(startX, 0f),
                end = Offset(startX + bandWidth, size.height),
            ),
        )
    }
}

/**
 * 17. Border glow: a soft rotating outline while [active] - the "lit rim"
 * of the ZedSecure GlassZ logo, drawn as a stroke whose gradient angle
 * drifts around the shape once every 8 seconds. Placed on a container
 * AFTER its clip so the glow hugs the card's own silhouette; the caller
 * passes the corner radius it was clipped with.
 */
@Composable
fun Modifier.livelyBorderGlow(active: Boolean, cornerRadius: androidx.compose.ui.unit.Dp): Modifier {
    val reduced = rememberReducedMotion()
    val ambient = rememberAmbientScale()
    // v1.1.6: frame-capped ambient clock, and no clock at all while parked.
    val phaseState = rememberCappedPhaseState(
        (8_000 * ambient).toInt(),
        active = active && !reduced,
    )
    if (!active) return this
    val glow = MaterialTheme.colorScheme.primary
    val second = MaterialTheme.colorScheme.tertiary
    return drawWithContent {
        drawContent()
        // A bright spot orbiting the rounded-rect outline: two radial
        // blooms whose centers ride the perimeter, plus the same pair at
        // the far side, so the rim always has a living light on it.
        val strokePx = 2.dp.toPx()
        val r = cornerRadius.toPx()
        val w = size.width
        val h = size.height
        val rad = kotlin.math.PI.toFloat()
        val angle = if (reduced) 0f else 360f * phaseState.value
        val t = (angle / 360f) * 2f * rad
        fun pointOnPerimeter(p: Float): Offset {
            // Parametrize the rounded-rect perimeter 0..1 (a plain rect
            // walk is close enough at these alphas; the corner radius only
            // nudges the corners).
            val per = 2f * (w + h)
            var d = p * per
            d = ((d % per) + per) % per
            return when {
                d < w -> Offset(d, 0f)
                d < w + h -> Offset(w, d - w)
                d < 2f * w + h -> Offset(w - (d - w - h), h)
                else -> Offset(0f, per - d)
            }
        }
        val spotA = pointOnPerimeter(t / (2f * rad))
        val spotB = pointOnPerimeter(t / (2f * rad) + 0.5f)
        listOf(
            spotA to glow,
            spotB to second,
        ).forEach { (spot, color) ->
            drawCircle(
                brush = Brush.radialGradient(
                    0f to color.copy(alpha = 0.30f),
                    0.55f to color.copy(alpha = 0.10f),
                    1f to Color.Transparent,
                    center = spot,
                    radius = (w + h) * 0.12f,
                ),
                radius = (w + h) * 0.12f,
                center = spot,
            )
        }
        // Keep the whole rim faintly alive underneath the orbiting spots.
        drawRoundRect(
            color = glow.copy(alpha = 0.08f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r),
            style = androidx.compose.ui.graphics.drawscope.Stroke(strokePx),
        )
    }
}

/**
 * 17b. FAB aura: the "new config" pill stops being a plain slab - a soft
 * gradient ring breathes outward from its silhouette (two gentle pulses
 * per lap) while one light band sweeps across the pill itself, clipped to
 * the pill shape. One frame-capped clock drives both, draw-phase only, so
 * it costs a capped redraw of a small pill and nothing else; reduce-motion
 * parks it as a still faint ring with no sweep. The ring is drawn behind
 * the content and never changes layout, so the button's place and touch
 * target are exactly where they were.
 */
@Composable
fun Modifier.livelyFabAura(active: Boolean = true): Modifier {
    val reduced = rememberReducedMotion()
    val ambient = rememberAmbientScale()
    // Battery: the aura is an invitation, not wallpaper - it only runs
    // while [active] (empty list / connecting); a settled list with
    // configs keeps a still ring instead of a perpetual pulse clock.
    val phaseState = rememberCappedPhaseState(
        (5_200 * ambient).toInt(),
        active = !reduced && active,
    )
    val ringA = MaterialTheme.colorScheme.primary
    val ringB = MaterialTheme.colorScheme.tertiary
    val sheen = MaterialTheme.colorScheme.background
    return drawWithContent {
        val phase = if (reduced || !active) 0f else phaseState.value
        // Two soft pulses per lap: the ring grows 2dp -> 7dp past the
        // pill edge while its alpha fades out, then rests.
        val pulse = (phase * 2f) % 1f
        val grow = if (reduced) 2.dp.toPx() else (2f + 5f * pulse).dp.toPx()
        val ringAlpha = if (reduced || !active) 0.16f else (1f - pulse) * 0.30f
        if (ringAlpha > 0.01f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(listOf(ringA, ringB)),
                topLeft = Offset(-grow, -grow),
                size = androidx.compose.ui.geometry.Size(
                    size.width + grow * 2f,
                    size.height + grow * 2f,
                ),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                    (size.height / 2f) + grow,
                    (size.height / 2f) + grow,
                ),
                alpha = ringAlpha,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6.dp.toPx()),
            )
        }
        drawContent()
        if (!reduced && active) {
            // One light sweep across the pill per lap, clipped to the
            // pill so no corner of the band ever spills onto the page.
            val fraction = -0.7f + 2.4f * phase
            val bandWidth = size.width * 0.5f
            val startX = size.width * fraction
            val pill = androidx.compose.ui.graphics.Path().apply {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        rect = androidx.compose.ui.geometry.Rect(
                            Offset.Zero,
                            size,
                        ),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                            size.height / 2f,
                            size.height / 2f,
                        ),
                    ),
                )
            }
            clipPath(pill) {
                drawRect(
                    brush = Brush.linearGradient(
                        0f to Color.Transparent,
                        0.5f to sheen.copy(alpha = 0.16f),
                        1f to Color.Transparent,
                        start = Offset(startX, 0f),
                        end = Offset(startX + bandWidth, size.height),
                    ),
                )
            }
        }
    }
}

/**
 * 18. Traffic equalizer: the glass speed card's mini bars (the ZedSecure
 * Glass speed module carries exactly these). Five slim bars whose heights
 * follow the REAL speed on a log curve, each with its own little phase
 * offset so the group reads as a wave, not as one rectangle breathing.
 * Zero traffic flattens to a calm baseline; reduced motion pins them.
 */
@Composable
fun TrafficEqualizer(
    bps: Double,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    second: Color = MaterialTheme.colorScheme.tertiary,
) {
    val reduced = rememberReducedMotion()
    val ambient = rememberAmbientScale()
    // v1.1.6: frame-capped ambient clock - the same bar wave, lighter, and
    // no ticking clock at all when the traffic is zero or motion is reduced.
    val phaseState = rememberCappedPhaseState(
        (1_900 * ambient).toInt(),
        active = !reduced && bps > 0.0,
    )
    val traffic = if (bps <= 0.0) {
        0f
    } else {
        (kotlin.math.log10(1.0 + bps) / kotlin.math.log10(1.0 + 1_000_000.0))
            .toFloat().coerceIn(0f, 1f)
    }
    Canvas(modifier) {
        val phase = if (reduced || bps <= 0.0) {
            0f
        } else {
            phaseState.value * (2f * Math.PI.toFloat())
        }
        val bars = 5
        val gap = 2.5.dp.toPx()
        val barW = (size.width - gap * (bars - 1)) / bars
        val baseH = size.height * 0.16f
        repeat(bars) { i ->
            val wobble = if (reduced) {
                0f
            } else {
                kotlin.math.sin(phase + i * 1.25f) * 0.5f + 0.5f
            }
            val h = baseH + (size.height - baseH - gap) * traffic * (0.35f + 0.65f * wobble)
            val x = i * (barW + gap)
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(
                        second.copy(alpha = 0.45f + 0.4f * traffic),
                        color.copy(alpha = 0.9f),
                    ),
                ),
                topLeft = Offset(x, size.height - h),
                size = androidx.compose.ui.geometry.Size(barW, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barW / 2f, barW / 2f),
            )
        }
    }
}

