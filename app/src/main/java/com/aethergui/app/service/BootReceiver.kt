package com.aethergui.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.TrafficMode

/**
 * Boots straight into the last mode when auto-connect on device start is
 * enabled and VPN consent was granted at least once before.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        // v1.1.1: guarded - onReceive runs before any app screen exists, and
        // one throw here (VpnService.prepare's binder rethrow while the system
        // is still coming up, a store read on a wedged flash) was a "keeps
        // stopping" dialog right on the freshly booted launcher. A failed boot
        // connect now just records the reason and the boot stays quiet.
        runCatching {
            val action = intent.action ?: return
            if (action != Intent.ACTION_BOOT_COMPLETED && action != "android.intent.action.QUICKBOOT_POWERON") return
            val settings = ConnectionManager.settings.settings.value
            if (!settings.autoConnectBoot) return
            val mode = settings.defaultMode
            if (mode == TrafficMode.VPN && !ConnectionManager.vpnPrepared(context)) return
            ConnectionManager.connect(context, mode)
        }.onFailure {
            runCatching { com.aethergui.app.core.CrashGuard.record("boot-receiver", it) }
        }
    }
}
