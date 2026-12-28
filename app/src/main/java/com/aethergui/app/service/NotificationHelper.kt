package com.aethergui.app.service

import com.aethergui.app.core.localized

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
    const val NOTIF_HEALTH_ID = 4213
    const val NOTIF_DATA_LIMIT_ID = 4214
    const val CHANNEL_STATUS = "connection_status"
    const val CHANNEL_RESULTS = "advisor_results"

    // The daily data-limit warning (80% / 100% of the person's cap).
    // IMPORTANCE_DEFAULT so it is actually seen in the shade, silent like
    // every other Aether notice; its own channel so it can be muted alone.
    const val CHANNEL_DATA_LIMIT = "data_limit_alerts"

    // v1.1.0: the quiet home of the "connection quality dropped" alert -
    // IMPORTANCE_LOW, no sound, no badge, tap just opens the app.
    const val CHANNEL_HEALTH = "health_alerts"

    const val STATE_CONNECTING = 0
    const val STATE_CONNECTED = 1
    const val STATE_DISCONNECTED = 2

    fun ensureChannels(context: Context) {
        // v1.1.1: NotificationChannel exists only on API 26+; minSdk is 24,
        // so on Android 7.x devices this used to NoSuchMethodError straight
        // out of Application.onCreate. Channel-based APIs below 26 are a
        // no-op (the platform predates channels) - guarded and quiet.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        // v1.0.20: the channel used to be IMPORTANCE_LOW, and on OEM skins
        // that grade it straight into the silent drawer the notification the
        // user is actively watching for (the live speed) disappeared from the
        // shade entirely. DEFAULT keeps it in the shade list everywhere; the
        // notification itself stays silent, so nothing ever pings.
        val channel = NotificationChannel(
            CHANNEL_STATUS,
            context.localized().getString(R.string.notif_channel_vpn),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                NotificationManager.IMPORTANCE_DEFAULT
            } else {
                NotificationManager.IMPORTANCE_DEFAULT
            },
        )
        channel.description = context.localized().getString(R.string.notif_channel_vpn_desc)
        channel.setShowBadge(false)
        manager.createNotificationChannel(channel)

        // v1.0.12: the detection results channel - one quiet ping when an
        // analysis finishes, tappable straight back into the app.
        val results = NotificationChannel(
            CHANNEL_RESULTS,
            context.localized().getString(R.string.notif_channel_results),
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        results.description = context.localized().getString(R.string.notif_channel_results_desc)
        results.setShowBadge(true)
        manager.createNotificationChannel(results)

        // v1.1.0: the health alert channel - silent, badgeless, opt-out-able
        // from Settings ("connection quality alerts").
        val health = NotificationChannel(
            CHANNEL_HEALTH,
            context.localized().getString(R.string.health_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        )
        health.description = context.localized().getString(R.string.health_channel_desc)
        health.setSound(null, null)
        health.setShowBadge(false)
        manager.createNotificationChannel(health)

        val dataLimit = NotificationChannel(
            CHANNEL_DATA_LIMIT,
            context.localized().getString(R.string.data_limit_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        dataLimit.description = context.localized().getString(R.string.data_limit_channel_desc)
        dataLimit.setSound(null, null)
        dataLimit.setShowBadge(false)
        manager.createNotificationChannel(dataLimit)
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
     *
     * v1.0.23, the user's ask ("colours change in dark mode and light mode"):
     * the shade follows the SYSTEM theme, so the hardcoded white-on-dark ink
     * was unreadable in a light shade. The night mode decides between two
     * full ink sets - values, captions, body, clock, verdict and the cell
     * backdrops - applied per view with RemoteViews' own color APIs.
     *
     * v1.0.26, the user's "dynamic island - the same notification, live"
     * ask: on Android 16+ the connected notification REQUESTS the promoted
     * ongoing seat, so the system may surface it as a live-update chip on
     * the lock screen and in the shade's continuous rendition - the honest
     * Android answer to the iOS island, riding the exact same live speeds.
     * Older systems simply ignore the request. The compact v1.0.26 layout
     * (15sp values in tight 11dp chips) is what the island shows.
     */
    /** Last posted content signature, for dedupe: the live loop and the
     *  settings watcher can both fire inside the same second with
     *  identical content - re-notifying identical RemoteViews only
     *  wakes the shade/system for nothing. */
    @Volatile
    private var lastSignature: String? = null

    /** Builds only when the visible content actually changed since the
     *  last build for the same state/service; null = skip the notify. */
    fun buildIfChanged(context: Context, state: Int, serviceClass: Class<*>): Notification? {
        val content = NotificationStats.content(context, state)
        val signature = state.toString() + "|" + serviceClass.name + "|" +
            content.body + "|" + content.speedDown + "|" + content.speedUp +
            "|" + content.duration + "|" + content.verdict + "|" + isSystemDark(context)
        if (signature == lastSignature) return null
        lastSignature = signature
        return build(context, state, serviceClass)
    }

    /** A fresh session must always post, even if its first frame happens
     *  to match the previous session's last one. */
    fun resetDedupe() {
        lastSignature = null
    }

    fun build(context: Context, state: Int, serviceClass: Class<*>): Notification {
        val darkShade = isSystemDark(context)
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
            // Captions explicitly, so they follow the app language even
            // where RemoteViews inflation would use the system locale.
            setTextViewText(
                R.id.notif_cap_down,
                context.localized().getString(R.string.notif_down_label),
            )
            setTextViewText(
                R.id.notif_cap_up,
                context.localized().getString(R.string.notif_up_label),
            )
            applyInk(this, darkShade)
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
            builder.addAction(0, context.localized().getString(R.string.notif_action_disconnect), stop)
        }
        // v1.0.26: the live-island request - Android 16's promoted ongoing
        // seat. Only the connected state asks for it (a handshake that is
        // still negotiating has nothing live to promote), and every platform
        // below 36 ignores the flag entirely.
        runCatching {
            builder.setRequestPromotedOngoing(state == STATE_CONNECTED)
        }
        return builder.build()
    }

    /** The system shade's night mode - the notification follows it, not the app theme. */
    private fun isSystemDark(context: Context): Boolean = runCatching {
        val mask = context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK
        mask == android.content.res.Configuration.UI_MODE_NIGHT_YES
    }.getOrDefault(true)

    /**
     * v1.0.23: the two full ink sets of the status view. v1.1.0: the dark
     * set is neutral now - the user's "standard black, not blue" reaches the
     * shade too: pure grey-inks over the translucent white cells, no
     * periwinkle left. Light keeps the deep ink set untouched.
     */
    private fun applyInk(views: RemoteViews, dark: Boolean) {
        val body = if (dark) 0xFFECECEE.toInt() else 0xFF22263D.toInt()
        val value = if (dark) 0xFFFFFFFF.toInt() else 0xFF2A2E43.toInt()
        val caption = if (dark) 0xFFABABB4.toInt() else 0xFF6B72A0.toInt()
        val clock = if (dark) 0xFFBEBEC6.toInt() else 0xFF3A4166.toInt()
        val verdict = if (dark) 0xFFABABB4.toInt() else 0xFF6B72A0.toInt()
        views.setTextColor(R.id.notif_body, body)
        views.setTextColor(R.id.notif_speed_down, value)
        views.setTextColor(R.id.notif_speed_up, value)
        views.setTextColor(R.id.notif_cap_down, caption)
        views.setTextColor(R.id.notif_cap_up, caption)
        views.setTextColor(R.id.notif_duration, clock)
        views.setTextColor(R.id.notif_verdict, verdict)
        // The two speed cells swap their rounded backdrop too: the dark ink
        // set keeps the translucent white fill, the light set the twin.
        val cell = if (dark) R.drawable.notif_cell else R.drawable.notif_cell_light
        runCatching {
            views.setInt(R.id.notif_cell_down, "setBackgroundResource", cell)
            views.setInt(R.id.notif_cell_up, "setBackgroundResource", cell)
        }
    }

    /**
     * v1.1.0: the one-shot "connection quality dropped" alert - fired by the
     * health monitor when the ping stayed above 400 ms for three straight
     * minutes, at most every 30 minutes, silent, auto-cancelling, tappable
     * straight into the app. Gated by the user's Settings switch.
     */
    fun healthAlert(context: Context, pingMs: Long) {
        val open = PendingIntent.getActivity(
            context, 3,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val body = context.localized().getString(R.string.health_alert_text, pingMs.toInt())
        val notification = NotificationCompat.Builder(context, CHANNEL_HEALTH)
            .setSmallIcon(R.drawable.ic_aether_glyph)
            .setContentTitle(context.localized().getString(R.string.health_alert_title))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .build()
        runCatching {
            context.getSystemService(NotificationManager::class.java)
                ?.notify(NOTIF_HEALTH_ID, notification)
        }
    }

    /**
     * The daily data-limit warning: fired once per threshold per day by
     * [com.aethergui.app.core.DataUsageLimit] when today's real tunnel
     * counters cross 80% (early warning) or 100% (cap reached) of the
     * person's cap. Silent, auto-cancelling, tap opens the app. The
     * tunnel itself is never cut by the limit.
     */
    fun dataLimitAlert(
        context: Context,
        reached: Boolean,
        usedText: String,
        limitText: String,
        percent: Int,
    ) {
        ensureChannels(context)
        val open = PendingIntent.getActivity(
            context, 4,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val localized = context.localized()
        val title = localized.getString(
            if (reached) R.string.data_limit_notif_reached_title
            else R.string.data_limit_notif_warning_title,
        )
        val body = localized.getString(
            if (reached) R.string.data_limit_notif_reached_text
            else R.string.data_limit_notif_warning_text,
            usedText, limitText, percent,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_DATA_LIMIT)
            .setSmallIcon(R.drawable.ic_aether_glyph)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .build()
        runCatching {
            context.getSystemService(NotificationManager::class.java)
                ?.notify(NOTIF_DATA_LIMIT_ID, notification)
        }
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
