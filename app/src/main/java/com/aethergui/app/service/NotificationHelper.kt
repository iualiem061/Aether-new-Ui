package com.aethergui.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.aethergui.app.MainActivity
import com.aethergui.app.R

/** Shared notification plumbing for the two foreground services + results. */
object NotificationHelper {

    const val NOTIF_ID = 4211
    const val NOTIF_RESULTS_ID = 4212
    const val CHANNEL_STATUS = "connection_status"
    const val CHANNEL_RESULTS = "advisor_results"

    const val STATE_CONNECTING = 0
    const val STATE_CONNECTED = 1
    const val STATE_DISCONNECTED = 2

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_STATUS,
            context.getString(R.string.notif_channel_vpn),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                NotificationManager.IMPORTANCE_LOW
            } else {
                NotificationManager.IMPORTANCE_DEFAULT
            },
        )
        channel.description = context.getString(R.string.notif_channel_vpn_desc)
        channel.setShowBadge(false)
        manager.createNotificationChannel(channel)

        // v1.0.12: the detection results channel - one quiet ping when an
        // analysis finishes, tappable straight back into the app.
        val results = NotificationChannel(
            CHANNEL_RESULTS,
            context.getString(R.string.notif_channel_results),
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        results.description = context.getString(R.string.notif_channel_results_desc)
        results.setShowBadge(true)
        manager.createNotificationChannel(results)
    }

    /** Builds the status notification; [serviceClass] receives the stop action. */
    fun build(context: Context, state: Int, text: String, serviceClass: Class<*>): Notification {
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_tile_shield)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        if (state == STATE_CONNECTING || state == STATE_CONNECTED) {
            val stop = PendingIntent.getService(
                context, 1,
                Intent(context, serviceClass).setAction(AetherVpnService.ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, context.getString(R.string.notif_action_disconnect), stop)
        }
        return builder.build()
    }

    /**
     * v1.0.12: the detection verdict as a notification - short, creative and
     * tappable, fired once when an analysis (or exit-location ladder) lands.
     * Auto-cancels on tap; never ongoing.
     */
    fun advisorResult(context: Context, title: String, body: String) {
        val open = PendingIntent.getActivity(
            context, 2,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_RESULTS)
            .setSmallIcon(R.drawable.ic_tile_shield)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        runCatching {
            context.getSystemService(NotificationManager::class.java)
                ?.notify(NOTIF_RESULTS_ID, notification)
        }
    }
}
