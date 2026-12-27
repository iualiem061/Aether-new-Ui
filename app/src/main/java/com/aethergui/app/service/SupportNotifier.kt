package com.aethergui.app.service

import com.aethergui.app.core.localized

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import com.aethergui.app.R

/**
 * v1.1.0, Feature: the five-second Instagram support reminder.
 *
 * The user's spec, followed to the letter:
 *
 *  - it only ever appears after the THIRD successful connect (a counter in
 *    the app's own prefs), at most once every 7 days, and only while the
 *    state is CONNECTED (it is called from exactly that moment);
 *  - it stays on screen for exactly five seconds -
 *    NotificationCompat.Builder.setTimeoutAfter(5_000L) lets the SYSTEM
 *    withdraw it on every Android, plus a belt-and-braces Handler cancel;
 *  - it is completely silent on its own quiet channel, no badge, auto-cancels
 *    on tap and opens the support page (SUPPORT_INSTAGRAM_URL);
 *  - the design is minimal on purpose: one row - the app's own monochrome
 *    glyph, one short Persian sentence, and a single 3dp Instagram-gradient
 *    line as the ONLY ornament. No emoji, no banners, no buttons;
 *  - the ink follows the system shade's night mode exactly like the status
 *    notification's two ink sets;
 *  - RemoteViews keeps to the safe widget set (LinearLayout/TextView/
 *    ImageView) - no Space, the widget that crashed before.
 */
object SupportNotifier {

    /**
     * The ONE place the support address lives. The real page, as given by
     * the creator: the Instagram id aliem061.
     */
    const val SUPPORT_INSTAGRAM_URL = "https://instagram.com/aliem061"

    private const val CHANNEL = "support_instagram"
    private const val NOTIF_ID = 4214
    private const val PREFS = "support_notifier"
    private const val KEY_CONNECTS = "successful_connects"
    private const val KEY_LAST_SHOWN = "last_shown_at"

    /** How many successful connects must land before it may appear. */
    private const val MIN_CONNECTS = 3

    /** At most once per week. */
    private const val WEEK_MS = 7L * 24 * 3_600_000L

    /** The exact on-screen time; the Handler fallback waits a little longer. */
    private const val SHOW_MS = 5_000L

    private val fallbackHandler = Handler(Looper.getMainLooper())
    private var fallbackRunnable: Runnable? = null

    /** Called by ConnectionManager the moment a session reports CONNECTED. */
    fun onConnected(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val connects = prefs.getInt(KEY_CONNECTS, 0) + 1
        prefs.edit().putInt(KEY_CONNECTS, connects).apply()
        val last = prefs.getLong(KEY_LAST_SHOWN, 0L)
        val now = System.currentTimeMillis()
        if (connects < MIN_CONNECTS) return
        if (now - last < WEEK_MS) return
        prefs.edit().putLong(KEY_LAST_SHOWN, now).apply()
        show(context)
    }

    private fun show(context: Context) {
        val app = context.applicationContext
        ensureChannel(app)
        val dark = isSystemDark(app)
        val views = RemoteViews(app.packageName, R.layout.notification_support).apply {
            setTextViewText(R.id.support_text, app.localized().getString(R.string.support_notif_text))
            setInt(R.id.support_gradient, "setBackgroundResource", R.drawable.support_gradient)
            val ink = if (dark) 0xFFECECEE.toInt() else 0xFF22262D.toInt()
            setTextColor(R.id.support_text, ink)
            // The monochrome glyph follows the same ink (setColorFilter is
            // the RemoteViews-safe way; theme attrs do not resolve there).
            runCatching { setInt(R.id.support_glyph, "setColorFilter", ink) }
        }
        val open = android.app.PendingIntent.getActivity(
            app, 5,
            Intent(Intent.ACTION_VIEW, Uri.parse(SUPPORT_INSTAGRAM_URL))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                android.app.PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_aether_glyph)
            .setCustomContentView(views)
            .setCustomBigContentView(views)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setContentIntent(open)
            .setAutoCancel(true)
            .setSilent(true)
            .setTimeoutAfter(SHOW_MS)
            .build()
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        nm.notify(NOTIF_ID, notification)

        // The trusted system timeout above plus this second, plain Handler
        // cancel - the notification is GONE after five seconds everywhere.
        fallbackRunnable?.let { fallbackHandler.removeCallbacks(it) }
        fallbackRunnable = Runnable {
            runCatching { nm.cancel(NOTIF_ID) }
            fallbackRunnable = null
        }.also { fallbackHandler.postDelayed(it, SHOW_MS + 500L) }
    }

    private fun ensureChannel(context: Context) {
        // v1.1.1: channels are API 26+ (minSdk 24) - no-op below.
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL,
            context.localized().getString(R.string.support_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        )
        channel.description = context.localized().getString(R.string.support_channel_desc)
        channel.setSound(null, null)
        channel.setShowBadge(false)
        manager.createNotificationChannel(channel)
    }

    /** The system shade's night mode, exactly like the status notification. */
    private fun isSystemDark(context: Context): Boolean = runCatching {
        val mask = context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK
        mask == android.content.res.Configuration.UI_MODE_NIGHT_YES
    }.getOrDefault(true)
}
