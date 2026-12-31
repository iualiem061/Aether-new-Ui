package com.aethergui.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aethergui.app.core.CleanOptionsEngine

/**
 * Wakeup for the auto-disconnect deadline (CleanOptionsEngine): an
 * inexact allow-while-idle alarm lands here so a CPU sleeping in Doze
 * still ends the session near the deadline. All decisions - is the
 * deadline still current, is a session actually live - stay in the
 * engine; this receiver only forwards. Not exported: only our own
 * PendingIntent may trigger it.
 */
class AutoDisconnectReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION) return
        runCatching { CleanOptionsEngine.onAutoDisconnectAlarm() }
    }

    companion object {
        const val ACTION = "com.aethergui.app.action.AUTO_DISCONNECT"
    }
}
