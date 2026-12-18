package com.aethergui.app.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * v1.0.23, the battery-saver hand behind the new "save battery" option:
 * answers "should every ambient animation be still right now?".
 *
 * Active when
 *  - the system power saver is on, or
 *  - the battery is discharged below the 15% line (or plugged out and
 *    reading "unknown" on some vendor ROMs, which never trips it), or
 *  - the battery-low broadcast just arrived.
 *
 * The aurora backdrop, the connect wave and the sparkles all read
 * [rememberReducedMotion], which folds this in - so the screen calms down
 * exactly when the phone cannot afford drawing, and wakes back up on charge.
 * The tunnel itself never throttles: this is pixels only.
 */
object BatteryGuard {

    private val _active = MutableStateFlow(false)

    /** True while the ambient motion should be still. */
    val active: StateFlow<Boolean> = _active.asStateFlow()

    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        installed = true
        val app = context.applicationContext
        refresh(app)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_LOW)
            addAction(Intent.ACTION_BATTERY_OKAY)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        runCatching {
            app.registerReceiver(object : BroadcastReceiver() {
                override fun onReceive(c: Context?, intent: Intent?) = refresh(app)
            }, filter)
        }
    }

    /** Recomputes the verdict from the system's current battery state. */
    fun refresh(context: Context) {
        val active = runCatching {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm?.isPowerSaveMode == true) return@runCatching true
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
                ?: return@runCatching false
            val status = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_STATUS)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            if (charging) return@runCatching false
            val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            pct in 1..15
        }.getOrDefault(false)
        _active.value = active
    }
}
