package com.aethergui.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.aethergui.app.MainActivity
import com.aethergui.app.R
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.localized

/**
 * Automation entry point for Tasker, MacroDroid and friends:
 *   am broadcast -a com.aethergui.app.action.CONNECT   [-e mode vpn|socks]
 *   am broadcast -a com.aethergui.app.action.DISCONNECT
 *   am broadcast -a com.aethergui.app.action.TOGGLE
 *
 * The receiver is exported, so ANY app could fire these. It therefore
 * never connects/disconnects by itself anymore: it posts a
 * confirmation notification, and only the user's tap (which opens
 * MainActivity's confirm dialog) can carry the action out. Silent
 * abuse by another app is impossible; a Tasker flow the user set up
 * costs one confirming tap. If notifications are off, nothing
 * happens at all - fail closed, never silent.
 */
class AutomationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        val action = intent.action?.substringAfterLast('.') ?: return
        if (action !in ACTIONS) return
        val mode = intent.getStringExtra("mode")
        requestConfirmation(appContext, action, mode)
        // Report the CURRENT state back so automations can branch;
        // the requested action has NOT run yet.
        val result = Intent("com.aethergui.app.STATUS")
            .setPackage(appContext.packageName)
            .putExtra("state", ConnectionManager.state.value.name)
            .putExtra("mode", ConnectionManager.activeMode?.name)
            .putExtra("pending_confirmation", action)
        appContext.sendBroadcast(result)
        resultState = ConnectionManager.state.value
    }

    private fun requestConfirmation(context: Context, action: String, mode: String?) {
        val localized = context.localized()
        val actionLabel = localized.getString(
            when (action) {
                "CONNECT" -> R.string.automation_action_connect
                "DISCONNECT" -> R.string.automation_action_disconnect
                else -> R.string.automation_action_toggle
            },
        )
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_ACTION, action)
            .putExtra(EXTRA_MODE, mode)
        val pending = PendingIntent.getActivity(
            context, 91, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL, localized.getString(R.string.automation_confirm_title),
                NotificationManager.IMPORTANCE_HIGH,
            ),
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_aether_glyph)
            .setContentTitle(
                localized.getString(R.string.automation_notif_title, actionLabel),
            )
            .setContentText(localized.getString(R.string.automation_notif_body))
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(localized.getString(R.string.automation_notif_body)),
            )
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        runCatching { nm.notify(NOTIF_ID, notification) }
    }

    companion object {
        const val EXTRA_ACTION = "automation_action"
        const val EXTRA_MODE = "automation_mode"
        private const val CHANNEL = "automation"
        private const val NOTIF_ID = 9101
        private val ACTIONS = setOf("CONNECT", "DISCONNECT", "TOGGLE")

        @Volatile
        var resultState: ConnectionState? = null
    }
}
