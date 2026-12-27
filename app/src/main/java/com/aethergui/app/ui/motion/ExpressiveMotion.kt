// Expressive Kit motion recipes, adapted for Aether GUI from the
// material-3-expressive skill (android/ExpressiveMotion.kt). Requires
// androidx.compose.material3 1.4+ and activity-compose 1.8+. Everything reads
// springs from MaterialTheme.motionScheme and drops movement when the system
// turns animations off.
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.aethergui.app.ui.motion

import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlinx.coroutines.delay
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------
// Reduced motion
// ---------------------------------------------------------------------------------------------

/**
 * True when the person has turned animations off (Settings > Accessibility >
 * Remove animations) OR the in-app Reduce motion switch (v1.0.15). Drop
 * movement, bounce, rotation and ambient loops; keep short fades.
 *
 * v1.0.23: also true while the battery saver decides the phone cannot afford
 * drawing - the system power saver, or a discharged battery below 15% - when
 * the in-app switch is on (it is by default). Pixels go still; the tunnel
 * never throttles.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = androidx.compose.ui.platform.LocalContext.current
    val appSetting by com.aethergui.app.core.ConnectionManager.settings.settings
        .collectAsStateWithLifecycle()
    val systemOff = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val batteryStill by com.aethergui.app.core.BatteryGuard.active.collectAsStateWithLifecycle()
    return systemOff || appSetting.reduceMotion ||
        (appSetting.batterySaver && batteryStill)
}

// ---------------------------------------------------------------------------------------------
// Haptics
// ---------------------------------------------------------------------------------------------

/** Semantic haptic events. Map product moments onto these, never onto raw constants. */
enum class ExpressiveHaptic {
    /** A value passing a detent: a dial step, a drag threshold. */
    Tick,
    /** A light acknowledgement: keypad digits, a segment changing. */
    Tap,
    /** Something finished successfully: saved, connected. */
    Confirm,
    /** Something was refused: an invalid entry, a failed connection. */
    Reject,
    /** Entering a mode by long press: selection mode, drag to reorder. */
    LongPress,
    /** A process started: the tunnel coming up. */
    Start,
    /** A process stopped or paused. */
    Stop,
}

fun View.expressiveHaptic(kind: ExpressiveHaptic) {
    val r = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    val constant = when (kind) {
        ExpressiveHaptic.Tick -> HapticFeedbackConstants.CLOCK_TICK
        ExpressiveHaptic.Tap -> HapticFeedbackConstants.KEYBOARD_TAP
        ExpressiveHaptic.LongPress -> HapticFeedbackConstants.LONG_PRESS
        ExpressiveHaptic.Confirm -> if (r) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS
        ExpressiveHaptic.Reject -> if (r) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
        ExpressiveHaptic.Start -> if (r) HapticFeedbackConstants.GESTURE_START else HapticFeedbackConstants.KEYBOARD_TAP
        ExpressiveHaptic.Stop -> if (r) HapticFeedbackConstants.GESTURE_END else HapticFeedbackConstants.KEYBOARD_TAP
    }
    performHapticFeedback(constant)
}

/** `val haptic = rememberHaptics(); haptic(ExpressiveHaptic.Tick)` */
@Composable
fun rememberHaptics(): (ExpressiveHaptic) -> Unit {
    val view = LocalView.current
    // v1.0.16: the Appearance switch silences every touch answer at once;
    // a disabled lambda is cheaper and cleaner than gating each call site.
    val settings by com.aethergui.app.core.ConnectionManager.settings.settings.collectAsState()
    return remember(view, settings.hapticFeedback) {
        if (settings.hapticFeedback) {
            { kind -> view.expressiveHaptic(kind) }
        } else {
            { _ -> }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// State-change pulse
// ---------------------------------------------------------------------------------------------

/**
 * A short squash-and-settle whenever [key] changes, e.g. the connection card
 * switching state. Skips the first composition so nothing pulses on entry.
 */
@Composable
fun Modifier.statePulse(key: Any?, squash: Float = 0.96f): Modifier {
    val scale = remember { Animatable(1f) }
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val reduced = rememberReducedMotion()
    val first = remember { mutableStateOf(true) }
    LaunchedEffect(key) {
        if (first.value) {
            first.value = false
            return@LaunchedEffect
        }
        if (reduced) return@LaunchedEffect
        scale.snapTo(squash)
        scale.animateTo(1f, spec)
    }
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

// ---------------------------------------------------------------------------------------------
// Icon micro-motion
// ---------------------------------------------------------------------------------------------

/** A one-shot motion that fits the icon's meaning. */
enum class IconMotion {
    /** A quick decaying shake: a bell, a warning. */
    Wiggle,
    /** Half a turn: hourglass, refresh. Use with icons that look the same upside down. */
    Flip,
    /** One full turn: stopwatch, sync, settings cog. */
    Spin,
}

/** Plays [motion] each time [trigger] changes to a non-zero value (increment it on tap). */
@Composable
fun Modifier.iconMotion(trigger: Int, motion: IconMotion): Modifier {
    val rotation = remember { Animatable(0f) }
    val fast = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val default = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val reduced = rememberReducedMotion()
    LaunchedEffect(trigger) {
        if (trigger == 0 || reduced) return@LaunchedEffect
        rotation.snapTo(0f)
        when (motion) {
            IconMotion.Wiggle -> for (angle in listOf(-6f, 6f, -3f, 0f)) {
                rotation.animateTo(angle, tween(durationMillis = 70, easing = LinearEasing))
            }
            IconMotion.Flip -> rotation.animateTo(180f, fast)
            IconMotion.Spin -> rotation.animateTo(360f, default)
        }
        rotation.snapTo(0f)
    }
    return graphicsLayer { rotationZ = rotation.value }
}

// ---------------------------------------------------------------------------------------------
// Digit roll
// ---------------------------------------------------------------------------------------------

private class RollDirection(var last: String, var dir: Int)

/**
 * A number that rolls digit by digit. Only changed characters move; increasing
 * values roll up, decreasing values roll down, and simultaneous changes start
 * right to left [staggerMillis] apart. Use a tabular numeral style so widths
 * never jump.
 *
 * The roll is pinned to LTR: the row lays its per-character Texts out in
 * logical order even in Persian/Arabic. Without the pin, a Row mirrors under
 * RTL and "743ms" renders as "sm743", "KB/s" as "s/BK" — data must keep its
 * world-wide reading order no matter the app language.
 */
@Composable
fun DigitRoll(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    contentDescription: String = text,
    staggerMillis: Int = 30,
) {
    val holder = remember { RollDirection(text, 1) }
    val dir = remember(text) {
        val a = holder.last.filter(Char::isDigit).toLongOrNull()
        val b = text.filter(Char::isDigit).toLongOrNull()
        holder.dir = if (a == null || b == null || b >= a) 1 else -1
        holder.last = text
        holder.dir
    }
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val reduced = rememberReducedMotion()
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(modifier.clearAndSetSemantics { this.contentDescription = contentDescription }) {
            text.forEachIndexed { index, char ->
                val fromRight = text.length - 1 - index
                key(fromRight) {
                    AnimatedContent(
                        targetState = char,
                        transitionSpec = {
                            val delay = fromRight * staggerMillis
                            val transform = if (reduced) {
                                fadeIn(effects) togetherWith fadeOut(effects)
                            } else {
                                (slideInVertically(spatial) { h -> h * dir } + fadeIn(tween(90, delay))) togetherWith
                                    (slideOutVertically(tween(180, delay, FastOutSlowInEasing)) { h -> -h * dir } +
                                        fadeOut(tween(120, delay)))
                            }
                            transform using SizeTransform(clip = true)
                        },
                        label = "digitRoll",
                    ) { c -> Text(c.toString(), style = style) }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Ambient loops
// ---------------------------------------------------------------------------------------------

/**
 * A 0..1 breathing value for a live status dot. Returns a constant 0 when
 * animations are off. Use at most one ambient loop per screen.
 *
 * v1.1.6: rides the frame-capped ambient clock (CappedAmbient) instead of a
 * vsync-ticked infinite transition - the same calm sway, a third of the
 * per-second draw work.
 */
@Composable
fun rememberBreathing(periodMillis: Int = 2400): Float {
    if (rememberReducedMotion()) return 0f
    return rememberCappedBreath(periodMillis)
}

// ---------------------------------------------------------------------------------------------
// Predictive back
// ---------------------------------------------------------------------------------------------

/**
 * Follows the system back gesture while [enabled]. The returned progress goes
 * 0..1 as the person drags; apply it with [predictiveBack].
 */
@Composable
fun rememberPredictiveBackProgress(enabled: Boolean, onBack: () -> Unit): Animatable<Float, AnimationVector1D> {
    val progress = remember { Animatable(0f) }
    val spring = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val currentOnBack by rememberUpdatedState(onBack)
    LaunchedEffect(enabled) { if (enabled) progress.snapTo(0f) }
    PredictiveBackHandler(enabled = enabled) { events ->
        try {
            events.collect { event -> progress.snapTo(event.progress) }
            currentOnBack()
        } catch (e: CancellationException) {
            progress.animateTo(0f, spring)
        }
    }
    return progress
}

/** Shrinks, nudges and rounds a full-screen panel as the back gesture progresses. */
fun Modifier.predictiveBack(progress: Float, cornerRadius: Dp = 28.dp): Modifier = graphicsLayer {
    val scale = 1f - 0.1f * progress
    scaleX = scale
    scaleY = scale
    translationX = 8.dp.toPx() * progress
    shape = RoundedCornerShape(lerp(0.dp, cornerRadius, progress))
    clip = progress > 0f
}

// ---------------------------------------------------------------------------------------------
// Swipe to reveal and delete
// ---------------------------------------------------------------------------------------------

/**
 * A row that reveals an action when swiped toward the start and deletes on a
 * full swipe or a fast fling. The drag keeps its velocity into the settle
 * spring. A haptic tick marks the moment a release would delete. Always offer
 * the same action in a visible menu as well.
 */
@Composable
fun SwipeToRevealRow(
    onDelete: () -> Unit,
    confirmBeforeDelete: Boolean = false,
    modifier: Modifier = Modifier,
    revealWidth: Dp = 80.dp,
    showHint: Boolean = false,
    onHintShown: () -> Unit = {},
    action: @Composable BoxScope.() -> Unit = {
        Text(
            androidx.compose.ui.res.stringResource(android.R.string.cancel),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onError,
            modifier = Modifier.align(Alignment.Center),
        )
    },
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val revealPx = with(density) { revealWidth.toPx() }
    val flingPx = with(density) { 1100.dp.toPx() }
    val offset = remember { Animatable(0f) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var armed by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val settle = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val exit = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val reduced = rememberReducedMotion()
    val haptic = rememberHaptics()

    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val sign = if (rtl) 1f else -1f
    LaunchedEffect(showHint, sign) {
        if (!showHint || reduced) return@LaunchedEffect
        delay(350)
        offset.animateTo(sign * revealPx, settle)
        delay(500)
        offset.animateTo(0f, settle)
        onHintShown()
    }

    BoxWithConstraints(modifier.clip(MaterialTheme.shapes.large)) {
        val width = constraints.maxWidth.toFloat()
        // Only the revealed/not-revealed flip recomposes; the travel itself
        // is read in graphicsLayer below.
        val revealed by androidx.compose.runtime.remember {
            androidx.compose.runtime.derivedStateOf {
                kotlin.math.abs(if (dragging) dragX else offset.value) > 1f
            }
        }
        if (revealed) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(MaterialTheme.colorScheme.error),
            ) {
                Box(
                    Modifier.align(Alignment.CenterEnd).width(revealWidth).fillMaxHeight()
                        .clickable { onDelete() },
                    content = action,
                )
            }
        }
        Box(
            Modifier
                .graphicsLayer {
                    translationX = if (dragging) dragX else offset.value
                }
                .draggable(
                    enabled = !deleting,
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        dragX = (dragX + delta).coerceIn(minOf(0f, sign * width), maxOf(0f, sign * width))
                        val nowArmed = sign * dragX > width * 0.55f
                        if (nowArmed != armed) {
                            armed = nowArmed
                            haptic(ExpressiveHaptic.Tick)
                        }
                    },
                    onDragStarted = {
                        offset.stop()
                        dragX = offset.value
                        dragging = true
                    },
                    onDragStopped = { velocity ->
                        offset.snapTo(dragX)
                        dragging = false
                        if (armed || (sign * velocity > flingPx && sign * dragX > revealPx * 0.3f)) {
                            if (confirmBeforeDelete) {
                                // Dialog may be cancelled: settle revealed, never blank.
                                if (reduced) offset.snapTo(sign * revealPx)
                                else offset.animateTo(sign * revealPx, settle, initialVelocity = velocity)
                                onDelete()
                            } else {
                                deleting = true
                                if (reduced) offset.snapTo(sign * width)
                                else offset.animateTo(sign * width, exit, initialVelocity = velocity)
                                onDelete()
                            }
                        } else {
                            val target = if (sign * velocity < -flingPx || sign * dragX < revealPx * 0.35f) 0f else sign * revealPx
                            if (reduced) {
                                offset.snapTo(target)
                            } else {
                                offset.animateTo(target, settle, initialVelocity = velocity)
                            }
                        }
                        armed = false
                    },
                ),
        ) { content() }
    }
}

/**
 * [predictiveBack] reading the Animatable inside the layer block, so a back
 * gesture re-layers the panel per frame instead of recomposing the screen.
 */
fun Modifier.predictiveBack(
    progress: Animatable<Float, AnimationVector1D>,
    cornerRadius: Dp = 28.dp,
): Modifier = graphicsLayer {
    val p = progress.value
    val scale = 1f - 0.1f * p
    scaleX = scale
    scaleY = scale
    translationX = 8.dp.toPx() * p
    shape = RoundedCornerShape(lerp(0.dp, cornerRadius, p))
    clip = p > 0f
}
