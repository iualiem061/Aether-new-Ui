// SoftMotion.kt — v1.0.13 "soft style" motion kit.
//
// The user-facing promise: every surface of the app answers the finger with a
// gentle, weighty, non-cartoonish motion - no white ripples, no hard snaps.
// Springs are nearly critically damped (they settle without a second bounce),
// distances stay small, fades are short, and the whole kit collapses to
// instant state changes when the person has animations switched off.
//
// The 50-point application map (soft appear / press / pop / breathe / float)
// is spread across every screen: home, profiles, stats, logs, settings,
// advisor, editor, dialogs, the config avatars and the nav.

@file:Suppress("unused")

package com.aethergui.app.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aethergui.app.ui.motion.DeviceTier
import kotlinx.coroutines.delay

/** The soft feel: settles in one move, never bounces twice. */
private const val SOFT_DAMPING = 0.9f
private const val SOFT_STIFFNESS = 340f

/** A gentle spring used for every soft press, pop and settle in the kit. */
fun <T> softSpring(stiffness: Float = SOFT_STIFFNESS): AnimationSpec<T> =
    spring(dampingRatio = SOFT_DAMPING, stiffness = stiffness)

/**
 * The one spec chooser every new animation should go through: a light,
 * nearly critically damped spring normally (transform/alpha only, so it
 * stays on the render thread at 60fps), an instant snap under reduce-motion.
 * [stiffness] ~620 for press answers, ~380 for travelling indicators/discs,
 * ~500 for value/arc changes.
 */
fun <T> motionSpec(reduced: Boolean, stiffness: Float = 420f): FiniteAnimationSpec<T> =
    if (reduced) snap() else spring(dampingRatio = 0.92f, stiffness = stiffness)

/** Short fade spec; reduce-motion keeps only a 90ms cross-fade, never travel. */
fun <T> motionFadeSpec(reduced: Boolean, durationMillis: Int = 180): FiniteAnimationSpec<T> =
    tween(durationMillis = if (reduced) 90 else durationMillis, easing = FastOutSlowInEasing)

/**
 * Accordion/dropdown enter: height grows on a no-bounce spring while the
 * content fades in. Reduce-motion collapses it to the short fade alone -
 * no height travel. Pair with [accordionExit].
 */
@Composable
fun accordionEnter(): EnterTransition {
    val reduced = rememberReducedMotion()
    return if (reduced) {
        fadeIn(motionFadeSpec(reduced = true))
    } else {
        expandVertically(spring(dampingRatio = 1f, stiffness = 420f)) +
            fadeIn(tween(180, easing = FastOutSlowInEasing))
    }
}

/** Accordion/dropdown exit, the mirror of [accordionEnter]. */
@Composable
fun accordionExit(): ExitTransition {
    val reduced = rememberReducedMotion()
    return if (reduced) {
        fadeOut(motionFadeSpec(reduced = true))
    } else {
        shrinkVertically(tween(200, easing = FastOutSlowInEasing)) +
            fadeOut(tween(130, easing = FastOutSlowInEasing))
    }
}

/**
 * One animated float driven by [motionSpec] - for arcs, bars, indicator
 * fractions and other values that should glide to their new reading and
 * snap under reduce-motion. Read the result inside a draw/graphicsLayer
 * lambda where possible so frames skip recomposition.
 */
@Composable
fun rememberAnimatedFloat(target: Float, label: String, stiffness: Float = 420f): Float {
    val reduced = rememberReducedMotion()
    val value by animateFloatAsState(
        targetValue = target,
        animationSpec = motionSpec(reduced, stiffness),
        label = label,
    )
    return value
}

// ---------------------------------------------------------------------------------------------
// Soft press — the scale-and-settle answer to every tap
// ---------------------------------------------------------------------------------------------

/**
 * Scales the element down while its own interaction source is pressed and
 * settles back with a soft spring. Pair with the clickable that shares
 * [source] (IconButton, TextButton and Button all accept interactionSource).
 */
@Composable
fun Modifier.softPressed(source: MutableInteractionSource, pressedScale: Float = 0.94f): Modifier {
    val isPressed by source.collectIsPressedAsState()
    val reduced = rememberReducedMotion()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reduced) pressedScale else 1f,
        animationSpec = motionSpec(reduced, stiffness = 620f),
        label = "softPress",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Dim + shrink an icon while its parent [source] is pressed. */
@Composable
fun Modifier.softIconPressed(source: MutableInteractionSource): Modifier {
    val isPressed by source.collectIsPressedAsState()
    val reduced = rememberReducedMotion()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reduced) 0.85f else 1f,
        animationSpec = motionSpec(reduced, stiffness = 620f),
        label = "softIconPress",
    )
    val alpha by animateFloatAsState(
        targetValue = if (isPressed) 0.65f else 1f,
        animationSpec = motionSpec(reduced, stiffness = 620f),
        label = "softIconPressAlpha",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
        this.alpha = alpha
    }
}

/**
 * An IconButton with the soft press built in: the whole button breathes down
 * to 94% under the finger and settles back. No ripple is ever added.
 */
@Composable
fun SoftIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    // Compact variant for crowded headers (Profiles: four actions beside the
    // title). Defaults keep every existing call site pixel-identical.
    buttonSize: Dp = 44.dp,
    iconSize: Dp = 21.dp,
    outerPadding: Dp = 3.dp,
) {
    val source = remember { MutableInteractionSource() }
    // Board: every icon action is a white/black circle with a hairline rim.
    // The Box owns the layout size (IconButton's own container sizing used
    // to shrink the slot and neighbouring circles overlapped).
    val scheme = androidx.compose.material3.MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .padding(horizontal = outerPadding)
            .size(buttonSize)
            .softPressed(source)
            .clip(CircleShape)
            .background(scheme.surfaceContainerLow)
            .border(1.dp, scheme.outlineVariant, CircleShape),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        IconButton(
            onClick = onClick,
            interactionSource = source,
            modifier = Modifier.size(buttonSize),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint ?: scheme.onSurface,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

/** A TextButton with the same soft press, for settings rows and dialogs. */
@Composable
fun SoftTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    TextButton(
        onClick = onClick,
        interactionSource = source,
        modifier = modifier.softPressed(source, pressedScale = 0.96f),
        content = content,
    )
}

// ---------------------------------------------------------------------------------------------
// Soft appear — a short rise + fade the first time an element shows
// ---------------------------------------------------------------------------------------------

/**
 * Fades in and rises by [rise] on first composition. [delayMillis] staggers
 * list entries so they flow in instead of snapping as a block.
 */
@Composable
fun Modifier.softAppear(delayMillis: Int = 0, rise: Dp = 10.dp): Modifier {
    val reduced = rememberReducedMotion()
    val density = LocalDensity.current
    val progress = remember { Animatable(if (reduced) 1f else 0f) }
    val risePx = with(density) { rise.toPx() }
    LaunchedEffect(Unit) {
        if (reduced) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        if (delayMillis > 0) delay(delayMillis.toLong())
        progress.animateTo(1f, tween(durationMillis = 300, easing = FastOutSlowInEasing))
    }
    return graphicsLayer {
        // Layer-phase reads only: alpha/translation/scale never relayout.
        alpha = progress.value.coerceIn(0f, 1f)
        translationY = (1f - progress.value) * risePx
        val s = 0.985f + 0.015f * progress.value
        scaleX = s
        scaleY = s
    }
}

/**
 * Staggered entrance for a list row: [index] * [stepMillis] apart, capped so a
 * long list never keeps late rows waiting when scrolled.
 */
@Composable
fun Modifier.softListItem(index: Int, stepMillis: Int = 40): Modifier =
    softAppear(delayMillis = (index.coerceAtMost(7)) * stepMillis, rise = 12.dp)

/**
 * Dialog/sheet-content entrance: a small scale-up (0.95 -> 1) with a fade on
 * a no-bounce spring - the surface settles into place instead of popping.
 * Transform/alpha only; reduce-motion shows it instantly at full size.
 */
@Composable
fun Modifier.popEntrance(delayMillis: Int = 0): Modifier {
    val reduced = rememberReducedMotion()
    val progress = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (reduced) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        if (delayMillis > 0) delay(delayMillis.toLong())
        progress.animateTo(1f, spring(dampingRatio = 0.92f, stiffness = 420f))
    }
    return graphicsLayer {
        alpha = progress.value.coerceIn(0f, 1f)
        val s = 0.95f + 0.05f * progress.value
        scaleX = s
        scaleY = s
    }
}

// ---------------------------------------------------------------------------------------------
// Soft pop & spin — a reaction when a value changes
// ---------------------------------------------------------------------------------------------

/**
 * Grows to [scale] and settles back 1f whenever [key] changes (a favourite
 * being toggled, a profile becoming active, a fresh verdict arriving). The
 * first composition never pops.
 */
@Composable
fun Modifier.softPopOnChange(key: Any?, scale: Float = 1.16f): Modifier {
    val reduced = rememberReducedMotion()
    val s = remember { Animatable(1f) }
    val first = remember { mutableStateOf(true) }
    LaunchedEffect(key) {
        if (first.value) {
            first.value = false
            return@LaunchedEffect
        }
        if (reduced) return@LaunchedEffect
        s.snapTo(scale)
        s.animateTo(1f, softSpring())
    }
    return graphicsLayer {
        scaleX = s.value
        scaleY = s.value
    }
}

/**
 * A quarter-turn nudge whenever [key] changes - refresh, rescan and sync
 * moments. The first composition never spins.
 */
@Composable
fun Modifier.softTurnOnChange(key: Any?, degrees: Float = 120f): Modifier {
    val reduced = rememberReducedMotion()
    val a = remember { Animatable(0f) }
    val first = remember { mutableStateOf(true) }
    LaunchedEffect(key) {
        if (first.value) {
            first.value = false
            return@LaunchedEffect
        }
        if (reduced) return@LaunchedEffect
        a.animateTo(a.value + degrees, softSpring())
    }
    return graphicsLayer { rotationZ = a.value }
}

// ---------------------------------------------------------------------------------------------
// Soft breathe & float — the ambient layer
// ---------------------------------------------------------------------------------------------

/**
 * A slow 0..1 breathing value for live states. Softer and slower than
 * [rememberBreathing]: the connect glow, active avatars, live dots.
 * v1.0.22: the period stretches with the device tier, so the same breath
 * reads calm - not stepped - on weaker phones.
 * v1.1.6: rides the frame-capped ambient clock - the same sway at a third
 * of the per-second draw work.
 */
@Composable
fun rememberSoftBreathing(periodMillis: Int = 3200): Float {
    if (rememberReducedMotion()) return 0.5f
    val tier = rememberDeviceTier()
    return rememberCappedBreath(
        (periodMillis * tier.ambientPeriodScale).toInt(),
        fps = tier.ambientFps,
    )
}

/**
 * A gentle vertical bob for empty states and hero shapes; the whole element
 * drifts ±[amplitude] forever. Falls back to static when animations are off.
 * v1.0.22: the drift period scales with the device tier.
 */
@Composable
fun Modifier.softFloat(amplitude: Dp = 5.dp, periodMillis: Int = 3000): Modifier {
    val reduced = rememberReducedMotion()
    val tier = rememberDeviceTier()
    if (reduced) return this
    val px = with(LocalDensity.current) { amplitude.toPx() }
    // v1.1.6: frame-capped clock, same slow bob (cosine sway = no wrap snap).
    val breath = rememberCappedBreath((periodMillis * tier.ambientPeriodScale).toInt(), fps = tier.ambientFps)
    val value = 1f - 2f * breath // 1 .. -1, smooth
    return graphicsLayer { translationY = value * px * 0.5f }
}

/** Pulse helper: maps a 0..1 breathing value to a 0.5..1 duty range. */
fun softPulse(breath: Float, floor: Float = 0.5f): Float = floor + (1f - floor) * breath

// ---------------------------------------------------------------------------------------------
// Soft glow — the breathing halo behind active things
// ---------------------------------------------------------------------------------------------

/**
 * A soft radial halo that swells with [progress] (drive it with
 * [rememberSoftBreathing]; pass 0 when inactive). Drawn behind the element,
 * within its own bounds, so nothing ever pokes out of place.
 */
fun Modifier.softGlow(progress: Float, color: Color, radiusFraction: Float = 1.2f): Modifier =
    drawBehind {
        if (progress <= 0.01f) return@drawBehind
        val r = size.minDimension * 0.5f * radiusFraction
        val brush = androidx.compose.ui.graphics.Brush.radialGradient(
            colors = listOf(color.copy(alpha = 0.30f * progress), Color.Transparent),
            center = Offset(size.width / 2f, size.height / 2f),
            radius = r,
        )
        drawCircle(brush, radius = r, center = Offset(size.width / 2f, size.height / 2f))
    }

/**
 * [rememberAnimatedFloat] as a [androidx.compose.runtime.State], so callers
 * can read `.value` inside a Canvas/graphicsLayer lambda and keep every
 * animation frame in the draw/layer phase instead of recomposing.
 */
@Composable
fun rememberAnimatedFloatState(
    target: Float,
    label: String,
    stiffness: Float = 420f,
): androidx.compose.runtime.State<Float> {
    val reduced = rememberReducedMotion()
    return animateFloatAsState(
        targetValue = target,
        animationSpec = motionSpec(reduced, stiffness),
        label = label,
    )
}


/** State form of [rememberSoftBreathing]; inactive/reduced parks at [parked]. */
@Composable
fun rememberSoftBreathingState(
    periodMillis: Int = 3200,
    active: Boolean = true,
    parked: Float = 0.5f,
): State<Float> {
    val reduced = rememberReducedMotion()
    val tier = rememberDeviceTier()
    val breath = rememberCappedBreathState(
        (periodMillis * tier.ambientPeriodScale).toInt(),
        active = active && !reduced,
        fps = tier.ambientFps,
    )
    return remember(breath, active, reduced, parked) {
        derivedStateOf { if (active && !reduced) breath.value else parked }
    }
}

/** Smooth size changes for conditional rows/cards; snap under reduce-motion. */
@Composable
fun Modifier.animateContentSizeSoft(): Modifier {
    val reduced = rememberReducedMotion()
    return animateContentSize(animationSpec = motionSpec(reduced, stiffness = 420f))
}

/** Conditional section with the shared accordion motion everywhere. */
@Composable
fun AnimatedSection(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = accordionEnter(),
        exit = accordionExit(),
    ) { content() }
}

/**
 * One-shot reveal whenever [key] changes: the surface fades in while
 * rising a few dp and settling from 98.5% scale. Transform/alpha only,
 * read in the layer phase; reduce-motion/battery-still shows it at once.
 * For status text, segmented picks and result rows that swap in place.
 */
@Composable
fun Modifier.softReveal(key: Any?, rise: Dp = 6.dp): Modifier {
    val reduced = rememberReducedMotion()
    val density = LocalDensity.current
    val progress = remember { Animatable(1f) }
    val first = remember { mutableStateOf(true) }
    LaunchedEffect(key) {
        if (first.value) {
            first.value = false
            return@LaunchedEffect
        }
        if (reduced) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        progress.snapTo(0f)
        progress.animateTo(1f, spring(dampingRatio = 0.92f, stiffness = 420f))
    }
    val risePx = with(density) { rise.toPx() }
    return graphicsLayer {
        val p = progress.value.coerceIn(0f, 1f)
        alpha = p
        translationY = (1f - p) * risePx
        val s = 0.985f + 0.015f * p
        scaleX = s
        scaleY = s
    }
}

/**
 * One-shot diagonal light sweep across a pill/card when [key] changes
 * (and once on first show). Draw-phase only: a translucent band moves
 * across the bounds and is gone; no loop, no recomposition per frame,
 * nothing at all under reduce-motion/battery-still.
 */
@Composable
fun Modifier.softSheenOnce(key: Any?, color: Color = Color.White): Modifier {
    val reduced = rememberReducedMotion()
    val progress = remember { Animatable(1f) }
    LaunchedEffect(key) {
        if (reduced) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        progress.snapTo(0f)
        progress.animateTo(1f, tween(durationMillis = 650, easing = FastOutSlowInEasing))
    }
    return drawBehind {
        val p = progress.value
        if (p <= 0f || p >= 1f) return@drawBehind
        val band = size.width * 0.45f
        val x = -band + (size.width + band * 2f) * p
        val brush = androidx.compose.ui.graphics.Brush.linearGradient(
            colors = listOf(
                Color.Transparent,
                color.copy(alpha = 0.16f * (1f - kotlin.math.abs(p - 0.5f) * 2f)),
                Color.Transparent,
            ),
            start = Offset(x, 0f),
            end = Offset(x + band, size.height),
        )
        drawRect(brush = brush)
    }
}
