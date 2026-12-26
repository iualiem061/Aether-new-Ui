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
    const val NOTIF_HEALTH_ID = 4213
    const val CHANNEL_STATUS = "connection_status"
    const val CHANNEL_RESULTS = "advisor_results"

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

        // v1.1.0: the health alert channel - silent, badgeless, opt-out-able
        // from Settings ("connection quality alerts").
        val health = NotificationChannel(
            CHANNEL_HEALTH,
            context.getString(R.string.health_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        )
        health.description = context.getString(R.string.health_channel_desc)
        health.setSound(null, null)
        health.setShowBadge(false)
        manager.createNotificationChannel(health)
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
    fun build(context: Context, state: Int, serviceClass: Class<*>): Notification {
        val darkShade = isSystemDark(context)
        val content = NotificationStats.content(context, state)
        val connected = state == STATE_CONNECTED

        // Expanded: header (dot + status + self-ticking Chronometer), phase
        // line, split number/unit speed cells, totals + verdict meta row.
        val views = RemoteViews(context.packageName, R.layout.notification_status).apply {
            setImageViewResource(
                R.id.notif_dot,
                if (connected) R.drawable.notif_dot_green else R.drawable.notif_dot_amber,
            )
            setTextViewText(R.id.notif_status_word, content.statusWord)
            if (content.startedAt > 0) {
                setViewVisibility(R.id.notif_clock, View.VISIBLE)
                setChronometer(R.id.notif_clock, content.startedAt, null, true)
            } else {
                setViewVisibility(R.id.notif_clock, View.GONE)
            }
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
                setTextViewText(R.id.notif_speed_down, content.speedDown.substringBefore(' '))
                setTextViewText(R.id.notif_unit_down, content.speedDown.substringAfter(' ', "B/s"))
                val up = content.speedUp ?: "0 B/s"
                setTextViewText(R.id.notif_speed_up, up.substringBefore(' '))
                setTextViewText(R.id.notif_unit_up, up.substringAfter(' ', "B/s"))
            }
            val metaVisible = content.totals != null || content.verdict != null
            setViewVisibility(R.id.notif_meta, if (metaVisible) View.VISIBLE else View.GONE)
            if (content.totals == null) {
                setViewVisibility(R.id.notif_totals, View.GONE)
            } else {
                setViewVisibility(R.id.notif_totals, View.VISIBLE)
                setTextViewText(R.id.notif_totals, content.totals)
            }
            if (content.verdict == null) {
                setViewVisibility(R.id.notif_verdict, View.GONE)
            } else {
                setViewVisibility(R.id.notif_verdict, View.VISIBLE)
                setTextViewText(R.id.notif_verdict, content.verdict)
            }
            applyInk(this, darkShade)
        }

        // Collapsed: one clean row — dot + status + both speeds in one short
        // line that always fits in full.
        val compactSpeeds = if (content.speedDown != null) {
            "↓${content.speedDown}  ↑${content.speedUp ?: "0 B/s"}"
        } else {
            ""
        }
        val compact = RemoteViews(context.packageName, R.layout.notification_status_compact).apply {
            setImageViewResource(
                R.id.notif_dot,
                if (connected) R.drawable.notif_dot_green else R.drawable.notif_dot_amber,
            )
            setTextViewText(R.id.notif_status_word, content.statusWord)
            setTextViewText(R.id.notif_compact_speeds, compactSpeeds)
            applyCompactInk(this, darkShade)
        }

        // Lock screen: status only, no live speeds or totals.
        val publicViews = RemoteViews(context.packageName, R.layout.notification_status_compact).apply {
            setImageViewResource(
                R.id.notif_dot,
                if (connected) R.drawable.notif_dot_green else R.drawable.notif_dot_amber,
            )
            setTextViewText(R.id.notif_status_word, content.statusWord)
            setTextViewText(R.id.notif_compact_speeds, "")
            applyCompactInk(this, darkShade)
        }

        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_aether_glyph)
            .setContentTitle("Aether — ${content.statusWord}")
            .setContentText(compactSpeeds.ifBlank { content.body })
            .setCustomContentView(compact)
            .setCustomBigContentView(views)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        runCatching {
            builder.setPublicVersion(
                NotificationCompat.Builder(context, CHANNEL_STATUS)
                    .setSmallIcon(R.drawable.ic_aether_glyph)
                    .setContentTitle("Aether — ${content.statusWord}")
                    .setCustomContentView(publicViews)
                    .setStyle(NotificationCompat.DecoratedCustomViewStyle())
                    .setOngoing(true)
                    .setSilent(true)
                    .setShowWhen(false)
                    .build(),
            )
        }

        if (state == STATE_CONNECTING || state == STATE_CONNECTED) {
            val stop = PendingIntent.getService(
                context, 1,
                Intent(context, serviceClass).setAction(stopActionFor(serviceClass)),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, context.getString(R.string.notif_action_disconnect), stop)
        }
        runCatching {
            builder.setRequestPromotedOngoing(state == STATE_CONNECTED)
        }
        return builder.build()
    }

    private fun applyCompactInk(views: RemoteViews, dark: Boolean) {
        val ink = if (dark) 0xFFF5F5F2.toInt() else 0xFF111114.toInt()
        views.setTextColor(R.id.notif_status_word, ink)
        views.setTextColor(R.id.notif_compact_speeds, ink)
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
        // FLUXES tokens (FluxesTheme): ink / muted per shade night mode.
        val ink = if (dark) 0xFFF5F5F2.toInt() else 0xFF111114.toInt()
        val muted = if (dark) 0xFF9A9AA0.toInt() else 0xFF6E6E73.toInt()
        views.setTextColor(R.id.notif_status_word, ink)
        views.setTextColor(R.id.notif_clock, muted)
        views.setTextColor(R.id.notif_body, ink)
        views.setTextColor(R.id.notif_speed_down, ink)
        views.setTextColor(R.id.notif_speed_up, ink)
        views.setTextColor(R.id.notif_unit_down, muted)
        views.setTextColor(R.id.notif_unit_up, muted)
        views.setTextColor(R.id.notif_cap_down, muted)
        views.setTextColor(R.id.notif_cap_up, muted)
        views.setTextColor(R.id.notif_totals, muted)
        views.setTextColor(R.id.notif_verdict, muted)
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
        val body = context.getString(R.string.health_alert_text, pingMs.toInt())
        val notification = NotificationCompat.Builder(context, CHANNEL_HEALTH)
            .setSmallIcon(R.drawable.ic_aether_glyph)
            .setContentTitle(context.getString(R.string.health_alert_title))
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
