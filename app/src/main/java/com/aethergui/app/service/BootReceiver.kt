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
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != "android.intent.action.QUICKBOOT_POWERON") return
        val settings = ConnectionManager.settings.settings.value
        if (!settings.autoConnectBoot) return
        val mode = settings.defaultMode
        if (mode == TrafficMode.VPN && !ConnectionManager.vpnPrepared(context)) return
        ConnectionManager.connect(context, mode)
    }
}
