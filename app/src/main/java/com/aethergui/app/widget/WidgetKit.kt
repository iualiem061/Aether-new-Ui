package com.aethergui.app.widget

import android.content.Context
import android.widget.RemoteViews
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.updateAll
import com.aethergui.app.R
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.service.NotificationStats
import com.aethergui.app.service.ToggleControl
import com.aethergui.app.ui.theme.widgetColorProviders
import com.aethergui.app.util.Format
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * v1.1.0: the shared contract of the five home-screen widgets (the pack the
 * user asked for: Nano 4x1, Pill 2x1, Orbit 2x2, Board 4x2, Pulse 4x3).
 *
 * Rules every widget obeys:
 *  - data is captured ONCE per update into a [Snapshot] - widgets render a
 *    still frame, they never poll;
 *  - the ONLY moving parts are the session Chronometer (AndroidRemoteViews,
 *    battery-free system ticking) and the connecting ProgressBar - the two
 *    RemoteViews animations a widget may legally have;
 *  - the toggle runs through ToggleControl - the exact same path as the
 *    Quick Settings tile;
 *  - updates are event-driven: every connection state change pushes all
 *    five (App observes ConnectionManager.state), while connected the
 *    services' own stats loop pushes a data refresh at most once every 15
 *    minutes, and nothing else ever wakes the widgets. No WorkManager.
 */
object WidgetKit {

    /** One still frame of everything the widgets can show. */
    data class Snapshot(
        val connected: Boolean,
        val connecting: Boolean,
        val profileName: String,
        /** elapsedRealtime anchor of the session; 0 = no session. */
        val startedAt: Long,
        val pingMs: Long?,
        /** Session usage totals, bytes. */
        val rx: Long,
        val tx: Long,
        val ip: String?,
        /** Localized proxy/direct verdict, or null when unmeasurable. */
        val verdict: String?,
        /** The exit country code the trace measured ("DE"...), null when unknown.
         *  v1.1.1: the Board/Pulse/Orbit exit badge reads this. */
        val exitLoc: String?,
        /** False only before the one-time VPN consent was granted. */
        val vpnPrepared: Boolean,
    )

    /** Reads one still frame. Cheap: StateFlow values + one profile lookup.
     *
     *  v1.1.1: every read here is guarded now - VpnService.prepare() rethrows
     *  from the system server while ConnectivityService restarts (boot,
     *  package update, HyperOS background trim) and a NotificationStats verdict
     *  could hit an unready service. A failure falls back to a MINIMAL still
     *  frame instead of propagating into Glance's composition coroutine (which
     *  has no exception handler and used to hard-exit the whole process - the
     *  "keeps stopping" dialog on the launcher with the app closed). */
    fun capture(context: Context): Snapshot {
        val state = runCatching { ConnectionManager.state.value }
            .getOrDefault(ConnectionState.DISCONNECTED)
        val session = runCatching { ConnectionManager.stats.session.value }.getOrNull()
        val profile = runCatching { ConnectionManager.activeProfile() }.getOrNull()
        return Snapshot(
            connected = state == ConnectionState.CONNECTED,
            connecting = state == ConnectionState.CONNECTING,
            profileName = profile?.name
                ?: runCatching { context.getString(R.string.app_name) }.getOrDefault("Aether"),
            startedAt = if (state == ConnectionState.CONNECTED && (session?.startedAt ?: 0) > 0) {
                session?.startedAt ?: 0L
            } else {
                0L
            },
            pingMs = runCatching { ConnectionManager.latencyMs.value }.getOrNull(),
            rx = session?.rx ?: 0L,
            tx = session?.tx ?: 0L,
            ip = runCatching {
                ConnectionManager.ipInfo.value?.ip?.takeIf { it.isNotBlank() }
            }.getOrNull(),
            verdict = runCatching { NotificationStats.verdict(context) }.getOrNull(),
            exitLoc = runCatching {
                ConnectionManager.ipInfo.value?.loc?.trim()?.takeIf { it.isNotBlank() }?.uppercase()
            }.getOrNull(),
            vpnPrepared = runCatching { ConnectionManager.vpnPrepared(context) }.getOrDefault(false),
        )
    }

    /** Repaints all five widgets. Call from a coroutine (IO is fine). */
    suspend fun pushAll(context: Context) {
        val app = context.applicationContext
        listOf(NanoWidget, PillWidget, OrbitWidget, BoardWidget, PulseWidget)
            .forEach { widget ->
                runCatching { widget.updateAll(app) }
            }
    }

    /**
     * The once-per-15-minutes data refresh while connected: only the two
     * dashboard widgets carry IP/usage data, so only they repaint.
     */
    suspend fun pushBoards(context: Context) {
        val app = context.applicationContext
        listOf(BoardWidget, PulseWidget).forEach { widget ->
            runCatching { widget.updateAll(app) }
        }
    }

    /** The localized one-word status. */
    fun statusWord(context: Context, snap: Snapshot): String = when {
        snap.connected -> context.getString(R.string.status_connected)
        snap.connecting -> context.getString(R.string.status_connecting)
        else -> context.getString(R.string.status_disconnected)
    }

    /** The widget theme: Material You above 31, the active palette below. */
    fun colorProviders(context: Context) = widgetColorProviders(context)

    /**
     * The session clock as a RemoteViews Chronometer - the system ticks it,
     * the app process can even be dead. The BASE is the session's own
     * elapsedRealtime anchor (StatsCollector stamps it that way), so the
     * chronometer counts up from the true session start across repaints and
     * process deaths alike. Ink follows the shade's night mode exactly like
     * the status notification's ink sets.
     */
    fun chronoViews(context: Context, startedAt: Long): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_chrono)
        rv.setChronometer(
            R.id.widget_chrono,
            startedAt,
            null,
            true,
        )
        rv.setTextColor(
            R.id.widget_chrono,
            if (isSystemDark(context)) 0xFFBEBEC6.toInt() else 0xFF3A4166.toInt(),
        )
        return rv
    }

    /** The connecting ring: an indeterminate ProgressBar - RemoteViews' own. */
    fun connectingViews(context: Context): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_progress)

    /** The system shade's night mode - widgets sit on the home screen. */
    fun isSystemDark(context: Context): Boolean = runCatching {
        val mask = context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK
        mask == android.content.res.Configuration.UI_MODE_NIGHT_YES
    }.getOrDefault(true)

    /** One health slot's colour for the Pulse row (green/amber/red/grey). */
    fun healthColor(uptime: Float, hadSession: Boolean): Int = when {
        !hadSession -> 0x668B8B92
        uptime >= 0.95f -> 0xFF7FD9A3.toInt()
        uptime >= 0.5f -> 0xFFF5B840.toInt()
        else -> 0xFFE57373.toInt()
    }

    /** Session usage, "x / y" formatted once for the Board/Pulse body. */
    fun usageLine(context: Context, rx: Long, tx: Long): String =
        context.getString(R.string.widget_usage, Format.bytes(rx), Format.bytes(tx))
}

/**
 * The connect/disconnect action of every widget button: the SAME ToggleControl
 * path as the Quick Settings tile, then an immediate repaint so the pressed
 * widget answers on the spot.
 */
class WidgetToggleAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        // v1.1.1: guarded - Glance's action dispatch coroutine has no exception
        // handler; one throw out of here killed the whole process on a widget tap.
        runCatching { ToggleControl.toggle(context) }
            .onFailure { runCatching { com.aethergui.app.core.CrashGuard.record("widget-toggle", it) } }
        withContext(Dispatchers.IO) {
            WidgetKit.pushAll(context)
        }
    }
}
