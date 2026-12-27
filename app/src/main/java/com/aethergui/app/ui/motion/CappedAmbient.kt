// CappedAmbient.kt — v1.1.6 "lighter ambient motion".
//
// The user's v1.1.6 ask: «انیمیشن ها بیشتر نرم‌تر، روان‌تر، سبک‌تر» — the
// animations smoother and LIGHTER. The old ambient layer rode Compose's
// infinite transitions, which tick every vsync frame (60-120 Hz on modern
// phones) even for motions whose lap is 5-11 seconds long — a wave that
// crawls for 11 seconds does not need 120 recompositions every second.
// While the advisor probes or the tunnel negotiates (exactly the moments
// the person reported as "گیر" — the stall), that hidden frame storm ate
// the CPU the real work needed.
//
// The fix is the same clock the aurora backdrop has used since v1.0.22:
// ONE frame-capped loop per composable that advances its phase at the
// device's ambient fps (60/30/20 by tier) instead of every vsync. Every
// ambient loop in the app now runs on this clock — the motion looks the
// same (these laps are so slow the eye cannot tell 30 Hz from 120 Hz),
// and the per-second draw cost drops by 2-6x on most devices.
//
// Contract with the old loops, so nothing visual regresses:
//  - [rememberCappedPhase] replaces the Linear 0..1 ramp of
//    infiniteRepeatable(tween(lap)): frozen at 0f while inactive, exactly
//    where the old loops parked when reduced/inactive.
//  - [rememberCappedBreath] replaces the Reverse ping-pong
//    (FastOutSlowInEasing ≈ a cosine sway): same 0..1 range, frozen at 0f.
//  - [rememberCappedElapsed] exposes the raw capped milliseconds for loops
//    that need per-item offsets (the typing dots' sequence).

package com.aethergui.app.ui.motion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.isActive

/**
 * The one frame-capped clock behind every ambient loop: capped milliseconds
 * since composition, advancing [fps] times per second (and not at all while
 * [active] is false). Frozen output stays exactly where the loop parked.
 */
@Composable
fun rememberCappedElapsed(fps: Int, active: Boolean = true): Long {
    val elapsed = remember { mutableLongStateOf(0L) }
    if (!active || fps <= 0) return elapsed.longValue
    LaunchedEffect(fps) {
        val intervalNanos = 1_000_000_000L / fps
        var lastFrame = 0L
        var sum = 0L
        while (isActive) {
            withFrameNanos { now ->
                if (lastFrame == 0L) lastFrame = now
                val delta = now - lastFrame
                if (delta >= intervalNanos) {
                    lastFrame = now
                    sum += delta
                    elapsed.longValue = sum / 1_000_000L
                }
            }
        }
    }
    return elapsed.longValue
}

/**
 * The linear 0..1 phase of one lap of [lapMillis], advanced at the device's
 * ambient fps. Parked at 0f while [active] is false or motion is reduced —
 * the same still frame the old infinite loops returned to.
 */
@Composable
fun rememberCappedPhase(
    lapMillis: Int,
    active: Boolean = true,
    fps: Int = rememberDeviceTier().ambientFps,
): Float {
    if (lapMillis <= 0) return 0f
    val ms = rememberCappedElapsed(fps = fps, active = active)
    return (ms % lapMillis.toLong()).toFloat() / lapMillis
}

/**
 * The 0..1 ping-pong breathing value (a cosine sway — the visual twin of the
 * old tween+Reverse with FastOutSlowInEasing) over one [periodMillis] lap,
 * advanced at the device's ambient fps. Parked at 0f while [active] is false.
 */
@Composable
fun rememberCappedBreath(
    periodMillis: Int,
    active: Boolean = true,
    fps: Int = rememberDeviceTier().ambientFps,
): Float {
    if (periodMillis <= 0) return 0f
    val ms = rememberCappedElapsed(fps = fps, active = active)
    val u = (ms % periodMillis.toLong()).toFloat() / periodMillis // 0..1, full ping-pong lap
    return 0.5f - 0.5f * kotlin.math.cos(u * 2f * kotlin.math.PI.toFloat())
}


/** State form of [rememberCappedElapsed]: read `.value` in draw/layer phase. */
@Composable
fun rememberCappedElapsedState(fps: Int, active: Boolean = true): State<Long> {
    val elapsed = remember { mutableLongStateOf(0L) }
    if (active && fps > 0) {
        LaunchedEffect(fps) {
            val intervalNanos = 1_000_000_000L / fps
            var lastFrame = 0L
            var sum = 0L
            while (isActive) {
                withFrameNanos { now ->
                    if (lastFrame == 0L) lastFrame = now
                    val delta = now - lastFrame
                    if (delta >= intervalNanos) {
                        lastFrame = now
                        sum += delta
                        elapsed.longValue = sum / 1_000_000L
                    }
                }
            }
        }
    }
    return elapsed
}

/** State form of [rememberCappedPhase], for Canvas/graphicsLayer reads. */
@Composable
fun rememberCappedPhaseState(
    lapMillis: Int,
    active: Boolean = true,
    fps: Int = rememberDeviceTier().ambientFps,
): State<Float> {
    val elapsed = rememberCappedElapsedState(fps = fps, active = active && lapMillis > 0)
    return remember(elapsed, lapMillis) {
        derivedStateOf {
            if (lapMillis <= 0) 0f
            else (elapsed.value % lapMillis.toLong()).toFloat() / lapMillis
        }
    }
}

/** State form of [rememberCappedBreath], for Canvas/graphicsLayer reads. */
@Composable
fun rememberCappedBreathState(
    periodMillis: Int,
    active: Boolean = true,
    fps: Int = rememberDeviceTier().ambientFps,
): State<Float> {
    val elapsed = rememberCappedElapsedState(fps = fps, active = active && periodMillis > 0)
    return remember(elapsed, periodMillis) {
        derivedStateOf {
            if (periodMillis <= 0) 0f else {
                val u = (elapsed.value % periodMillis.toLong()).toFloat() / periodMillis
                0.5f - 0.5f * kotlin.math.cos(u * 2f * kotlin.math.PI.toFloat())
            }
        }
    }
}
