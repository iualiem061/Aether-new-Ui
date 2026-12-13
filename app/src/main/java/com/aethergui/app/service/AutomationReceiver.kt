package com.aethergui.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.TrafficMode

/**
 * Automation entry point for Tasker, MacroDroid and friends:
 *   am broadcast -a com.aethergui.app.action.CONNECT   [-e mode vpn|socks]
 *   am broadcast -a com.aethergui.app.action.DISCONNECT
 *   am broadcast -a com.aethergui.app.action.TOGGLE
 */
class AutomationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        when (intent.action?.substringAfterLast('.')) {
            "CONNECT" -> {
                val mode = intent.getStringExtra("mode")?.let {
                    runCatching { TrafficMode.valueOf(it.uppercase()) }.getOrNull()
                }
                ConnectionManager.connect(appContext, mode)
            }
            "DISCONNECT" -> ConnectionManager.disconnect(appContext)
            "TOGGLE" -> ConnectionManager.toggle(appContext)
        }
        // Report back so automations can branch on the result.
        val result = Intent("com.aethergui.app.STATUS")
            .setPackage(appContext.packageName)
            .putExtra("state", ConnectionManager.state.value.name)
            .putExtra("mode", ConnectionManager.activeMode?.name)
        appContext.sendBroadcast(result)
        resultState = ConnectionManager.state.value
    }

    companion object {
        @Volatile
        var resultState: ConnectionState? = null
    }
}
