package com.aethergui.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.View
import android.widget.RemoteViews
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
        // v1.0.20: the channel used to be IMPORTANCE_LOW, and on OEM skins
        // that grade it straight into the silent drawer the notification the
        // user is actively watching for (the live speed) disappeared from the
        // shade entirely. DEFAULT keeps it in the shade list everywhere; the
        // notification itself stays silent, so nothing ever pings.
        val channel = NotificationChannel(
            CHANNEL_STATUS,
            context.getString(R.string.notif_channel_vpn),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                NotificationManager.IMPORTANCE_DEFAULT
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

    /**
     * The system hides EVERY notification of the app on Android 13+ until
     * POST_NOTIFICATIONS is granted - the foreground service notification
     * that carries the live speed included. This readout drives the home
     * banner, the one-time startup prompt and the settings warning row.
     */
    fun areEnabled(context: Context): Boolean = runCatching {
        androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
    }.getOrDefault(true)

    /** The stop action each foreground service actually listens for.
     *  v1.0.20 fix: the action used to be hardcoded to the VPN service's
     *  string even in SOCKS mode, so the Disconnect button quietly did
     *  nothing there (the intent matched no branch and the service stayed). */
    private fun stopActionFor(serviceClass: Class<*>): String = when (serviceClass) {
        AetherSocksService::class.java -> AetherSocksService.ACTION_STOP
        else -> AetherVpnService.ACTION_STOP
    }

    /**
     * Builds the status notification; [serviceClass] receives the stop action.
     *
     * v1.0.20: a real custom view instead of one squeezed contentText line -
     * title + status chip, the phase line, then the big monospaced down/up
     * row with the proxy-vs-direct verdict. DecoratedCustomViewStyle paints
     * the dark decorated backdrop around it and keeps the Disconnect action
     * below, so the speed is a first-class citizen of the shade on every
     * skin that shows notifications at all.
     *
     * v1.0.21: the down/up row became two rounded cells with captions, and
     * the session duration joined the meta row beside the verdict - the
     * layout the user asked to borrow from the reference client.
     */
    fun build(context: Context, state: Int, serviceClass: Class<*>): Notification {
        val content = NotificationStats.content(context, state)
        val views = RemoteViews(context.packageName, R.layout.notification_status).apply {
            // v1.0.22 (the user's screenshot #1 verdict): the header row is
            // GONE. The system header already says "Aether" - the old title
            // row repeated the glyph, the app name and a "connected" chip
            // under it, and the user asked for all three to be removed. The
            // body now leads: the core's phase while connecting, then the
            // live speed cells once the tunnel carries traffic.
            if (content.body.isBlank()) {
                setViewVisibility(R.id.notif_body, View.GONE)
            } else {
                setViewVisibility(R.id.notif_body, View.VISIBLE)
                setTextViewText(R.id.notif_body, content.body)
            }
            if (content.speedDown == null) {
                setViewVisibility(R.id.notif_speed_row, View.GONE)
            } else {
                setViewVisibility(R.id.notif_speed_row, View.VISIBLE)
                setTextViewText(R.id.notif_speed_down, "\u2193 ${content.speedDown}")
                setTextViewText(R.id.notif_speed_up, "\u2191 ${content.speedUp ?: "0 B/s"}")
            }
            val metaVisible = content.duration != null || content.verdict != null
            setViewVisibility(R.id.notif_meta, if (metaVisible) View.VISIBLE else View.GONE)
            if (content.duration == null) {
                setViewVisibility(R.id.notif_duration, View.GONE)
            } else {
                setViewVisibility(R.id.notif_duration, View.VISIBLE)
                setTextViewText(R.id.notif_duration, content.duration)
            }
            if (content.verdict == null) {
                setViewVisibility(R.id.notif_verdict, View.GONE)
            } else {
                setViewVisibility(R.id.notif_verdict, View.VISIBLE)
                setTextViewText(R.id.notif_verdict, content.verdict)
            }
        }

        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_STATUS)
            // The small icon must be pure alpha - the system throws colour
            // away - so the crisp monochrome glyph replaces the old PNG.
            .setSmallIcon(R.drawable.ic_aether_glyph)
            .setCustomContentView(views)
            .setCustomBigContentView(views)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)

        if (state == STATE_CONNECTING || state == STATE_CONNECTED) {
            val stop = PendingIntent.getService(
                context, 1,
                Intent(context, serviceClass).setAction(stopActionFor(serviceClass)),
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
            .setSmallIcon(R.drawable.ic_aether_glyph)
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
