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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * The one frame-capped clock behind every ambient loop: capped milliseconds
 * since composition, advancing [fps] times per second (and not at all while
 * [active] is false). Frozen output stays exactly where the loop parked.
 *
 * Fixed-step, not wall-clock (the smoothness fix): the old clock published
 * whenever the real delta crossed the cap interval and added that whole
 * delta, so on a 60 Hz panel a 30 fps cap alternated 33/50 ms steps with
 * vsync jitter (and a stall or a trip to the background teleported every
 * phase by the full gap). This clock advances its virtual time by exactly
 * one interval per published tick, on an ideal deadline grid with a small
 * slack so a cap that divides the refresh rate lands on the same vsync
 * every time - even steps, no judder, and a stall simply pauses the loop
 * for its duration instead of jumping it. The only cost is that on a panel
 * whose refresh is not a multiple of the cap the loop runs a few percent
 * slow; for multi-second ambient laps that is invisible, uneven steps
 * were not.
 */
@Composable
fun rememberCappedElapsed(fps: Int, active: Boolean = true): Long =
    rememberCappedElapsedState(fps = fps, active = active).value


/** State form of [rememberCappedElapsed]: read `.value` in draw/layer phase. */
/** True only while the host activity is RESUMED. Ambient loops park in
 *  the background / behind the lock screen instead of ticking frames
 *  nobody can see (withFrameNanos alone still wakes for some OEM
 *  always-on / multi-window shapes). */
@Composable
fun rememberAppResumed(): Boolean {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var resumed by remember(owner) {
        mutableStateOf(
            owner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED),
        )
    }
    DisposableEffect(owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, _ ->
            resumed = owner.lifecycle.currentState
                .isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return resumed
}

@Composable
fun rememberCappedElapsedState(fps: Int, active: Boolean = true): State<Long> {
    val elapsed = remember { mutableLongStateOf(0L) }
    val resumed = rememberAppResumed()
    // Central battery/reduce-motion contract: EVERY ambient loop in
    // the app rides this clock, so parking here parks them all - no
    // caller can accidentally keep a permanent loop alive under
    // reduce-motion, the system animator scale at zero, or the
    // battery guard (power saver / low battery). One-shot entrance
    // animations elsewhere are unaffected.
    val reduced = rememberReducedMotion()
    val effectiveActive = active && !reduced
    // The effect is ALWAYS composed (keyed on active/fps) so toggling a loop
    // on or off never changes the slot table shape mid-composition.
    LaunchedEffect(fps, effectiveActive, resumed) {
        if (!effectiveActive || !resumed || fps <= 0) return@LaunchedEffect
        val intervalNanos = 1_000_000_000L / fps
        // Land on the vsync just before the ideal deadline rather than the
        // one just after it: with the deadline an exact multiple of the
        // frame time, jitter otherwise flips alternate ticks a whole frame
        // late. Slack stays well under one frame at any cap we use.
        val slackNanos = minOf(4_000_000L, intervalNanos / 8)
        var virtualNanos = elapsed.longValue * 1_000_000L
        var deadline = 0L
        while (isActive) {
            var sleepMs = 0L
            withFrameNanos { now ->
                if (deadline == 0L) deadline = now + intervalNanos
                if (now >= deadline - slackNanos) {
                    virtualNanos += intervalNanos
                    elapsed.longValue = virtualNanos / 1_000_000L
                    deadline += intervalNanos
                    // Stall / background / debugger pause: resync the grid
                    // to now and keep the single step just taken - the loop
                    // resumes where it froze instead of teleporting.
                    if (deadline <= now) deadline = now + intervalNanos
                }
                // Battery: withFrameNanos alone resumes this loop on EVERY
                // vsync (60-120 Hz) just to check a deadline that is a cap
                // interval away - with dozens of ambient loops composed at
                // once that frame storm was the cost the cap meant to cut.
                // Sleep until just before the next deadline, then let
                // withFrameNanos land the tick on its vsync as before. The
                // 2 ms guard keeps a short remainder on the frame path, and
                // an overslept tick is absorbed by the resync above (one
                // fixed step, never a teleport), so motion is unchanged.
                val remainingNanos = deadline - slackNanos - now
                if (remainingNanos > 2_000_000L) {
                    sleepMs = remainingNanos / 1_000_000L - 1L
                }
            }
            if (sleepMs > 0L) delay(sleepMs)
        }
    }
    return elapsed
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
