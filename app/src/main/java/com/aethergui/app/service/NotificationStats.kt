package com.aethergui.app.service

import android.content.Context
import android.os.SystemClock
import com.aethergui.app.R
import com.aethergui.app.core.AetherProcess
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.CorePhase
import com.aethergui.app.core.LinkMonitor
import com.aethergui.app.util.Format

/**
 * The live lines both foreground services share.
 *
 * The v1.0.15 status only updated the VPN service - in plain SOCKS mode the
 * notification sat on "connected" forever with no numbers at all ("the
 * general section never gave stats"), and during the handshake neither
 * service said WHAT it was doing. Both gaps stay closed:
 *
 *  - [phaseLine] follows the core's own phases while CONNECTING, so the
 *    notification is an honest progress readout, plain text, no emoji;
 *  - the connected state carries the current download/upload speed and the
 *    proxy-vs-direct verdict in both modes.
 *
 * v1.0.20: the shade no longer gets one squeezed contentText line - the
 * pieces land in their own rows of the custom view (see
 * notification_status.xml).
 *
 * v1.0.21: the layout follows the reference client the user pointed at -
 * down and up each own a rounded cell with a big value, and the session
 * duration rides the meta row beside the verdict, measured from the same
 * elapsedRealtime anchor the home clock uses, so both always agree.
 *
 * v1.0.22: no more title row - no glyph, no "Aether", no status chip (the
 * system header already says the app name; the user asked for all three
 * gone). The BODY is the notification's first line now: the core's live
 * phase while connecting, and once connected just the localized state word
 * when the speed cells are switched off - otherwise nothing but the cells.
 */
object NotificationStats {

    /** One tick of the notification content, split for the custom view. */
    data class Content(
        /** The line the shade leads with: the core phase, or an honest fallback. */
        val body: String,
        /** The big download cell; null hides the whole speed row. */
        val speedDown: String?,
        /** The big upload cell; shown only with [speedDown]. */
        val speedUp: String?,
        /** The session clock "HH:MM:SS"; null hides it on the meta row. */
        val duration: String?,
        /** The small proxy-vs-direct verdict; null hides it. */
        val verdict: String?,
        /** Header word: connected / connecting, localized. */
        val statusWord: String = "",
        /** Session totals "↓ 1.2 GB · ↑ 340 MB"; null hides the meta row. */
        val totals: String? = null,
        /** elapsedRealtime anchor for the Chronometer; 0 hides the clock. */
        val startedAt: Long = 0L,
    )

    /** Localized one-line phase of the warming core. */
    fun phaseLine(context: Context): String {
        val res = when (AetherProcess.phase.value) {
            CorePhase.STARTING -> R.string.phase_starting
            CorePhase.SCANNING -> R.string.phase_scanning
            CorePhase.REGISTERING -> R.string.phase_registering
            CorePhase.HANDSHAKE -> R.string.phase_handshake
            CorePhase.READY -> R.string.phase_ready
        }
        return context.getString(res)
    }

    /**
     * The session clock. The sampler's anchor is an elapsedRealtime stamp,
     * exactly like the home screen's - subtracting two real-time stamps is
     * timezone-safe and monotonic.
     */
    fun durationRow(): String? {
        val startedAt = ConnectionManager.stats.session.value.startedAt
        if (startedAt <= 0) return null
        return Format.duration(SystemClock.elapsedRealtime() - startedAt)
    }

    /**
     * Whether the last second carried more tunneled (proxy) traffic or more
     * direct traffic - measured from the tunnel counters against the
     * whole-device counters, and omitted honestly in plain SOCKS mode where
     * the split cannot be measured.
     */
    fun verdict(context: Context): String? {
        val last = ConnectionManager.stats.speeds.value.lastOrNull()
        val direct = ConnectionManager.stats.directSpeeds.value
        val tunnel = (last?.rxPerSec ?: 0.0) + (last?.txPerSec ?: 0.0)
        return when {
            direct == null -> null
            tunnel >= direct.rxPerSec + direct.txPerSec -> context.getString(R.string.notif_verdict_proxy)
            else -> context.getString(R.string.notif_verdict_direct)
        }
    }

    /**
     * One tick of the content for a service in [state]: while connecting it
     * follows the core phases; once up it carries the live numbers plus the
     * session clock (or the honest "internet is offline" line when the link
     * drops mid-session and alerts are on); with the speed display switched
     * off it keeps the localized state word and the duration - the word is
     * the only content left, so it stays.
     */
    fun content(context: Context, state: Int): Content {
        val s = ConnectionManager.settings.settings.value
        if (state != NotificationHelper.STATE_CONNECTED) {
            return Content(
                body = phaseLine(context), speedDown = null, speedUp = null,
                duration = null, verdict = null,
                statusWord = phaseLine(context),
            )
        }
        val duration = durationRow()
        val session = ConnectionManager.stats.session.value
        val totals = "↓ ${Format.bytes(session.rx)} · ↑ ${Format.bytes(session.tx)}"
        val connectedWord = context.getString(R.string.status_connected)
        if (!s.notifSpeed) {
            return Content("", null, null, duration, null, connectedWord, totals, session.startedAt)
        }
        if (s.linkAlerts && !LinkMonitor.isOnline(context)) {
            return Content(
                context.getString(R.string.link_status_offline), null, null,
                duration, null, connectedWord, totals, session.startedAt,
            )
        }
        val last = ConnectionManager.stats.speeds.value.lastOrNull()
        return Content(
            body = "",
            speedDown = Format.speed(last?.rxPerSec ?: 0.0),
            speedUp = Format.speed(last?.txPerSec ?: 0.0),
            duration = duration,
            verdict = verdict(context),
            statusWord = connectedWord,
            totals = totals,
            startedAt = session.startedAt,
        )
    }
}
