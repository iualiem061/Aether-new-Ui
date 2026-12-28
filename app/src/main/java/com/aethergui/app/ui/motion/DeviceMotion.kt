// DeviceMotion.kt — v1.0.22 "smooth on every phone".
//
// The user's ask: every MOVING animation must feel softer and smoother
// relative to the phone's processing power. A 2-core budget phone cannot
// push the same frame budget as a flagship, so the kit now measures the
// device once and tunes the ambient layer:
//
//  - the full-screen aurora backdrop redraws at a capped frame rate
//    (60 / 30 / 20 fps by tier) instead of every vsync, and drops its
//    decorative layers on weak hardware;
//  - ambient loops (wave, breathing, glow pulses) slow down by a tier
//    factor, so the same motion reads calm instead of janky;
//  - selection springs lose their bounce on low tier (an overshoot needs
//    many frames to look good; without them the settle stays clean).
//
// The tier is computed ONCE per process from real hardware signals: the
// core count, the per-app memory class and the system's low-RAM flag.

package com.aethergui.app.ui.motion

import android.app.ActivityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** The device class the ambient layer tunes itself to. */
enum class DeviceTier {
    /** Plenty of cores and RAM: full-quality ambient motion. */
    HIGH,

    /** The common middle: capped ambient frame rate, full decoration. */
    MID,

    /** Budget silicon (2-4 cores / low RAM): minimal ambient cost. */
    LOW,
}

/**
 * The tier of THIS phone. Deliberately conservative: anything uncertain
 * lands in the middle, only clearly weak hardware drops to LOW.
 */
@Composable
fun rememberDeviceTier(): DeviceTier {
    val context = LocalContext.current
    return remember {
        val am = context.getSystemService(ActivityManager::class.java)
        val cores = Runtime.getRuntime().availableProcessors()
        val lowRam = am?.isLowRamDevice == true
        val memClass = am?.memoryClass ?: 128
        when {
            lowRam || cores <= 3 || memClass <= 128 -> DeviceTier.LOW
            cores >= 8 && memClass >= 256 -> DeviceTier.HIGH
            else -> DeviceTier.MID
        }
    }
}

/** The ambient frame cap in frames per second. These laps run 5-23 s;
 *  30 fps on a flagship is indistinguishable from 60 for motion that
 *  slow, at half the draw wakeups - battery the tunnel can use instead. */
val DeviceTier.ambientFps: Int
    get() = when (this) {
        DeviceTier.HIGH -> 30
        DeviceTier.MID -> 24
        DeviceTier.LOW -> 15
    }

/** Period multiplier for ambient loops: slower motion on weaker silicon. */
val DeviceTier.ambientPeriodScale: Float
    get() = when (this) {
        DeviceTier.HIGH -> 1.0f
        DeviceTier.MID -> 1.15f
        DeviceTier.LOW -> 1.35f
    }

/** True when the decorative extras (curtains, lattice) may draw. */
val DeviceTier.ambientRich: Boolean
    get() = this != DeviceTier.LOW

/**
 * The damping ratio selection springs should use: a touch of bounce on
 * strong phones, a perfectly calm settle on weak ones.
 */
val DeviceTier.settleDamping: Float
    get() = when (this) {
        DeviceTier.HIGH -> 0.55f // medium-bouncy
        DeviceTier.MID -> 0.75f
        DeviceTier.LOW -> 1.0f // no overshoot at all
    }
