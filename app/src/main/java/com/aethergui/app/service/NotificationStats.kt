package com.aethergui.app.service

import android.content.Context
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
 *    proxy-vs-direct verdict in both modes (v1.0.19: the old ping/exit line
 *    is gone on request - the exit address lives on the home card, and the
 *    notification speaks about speed only).
 *
 * v1.0.20: the shade no longer gets one squeezed contentText line. The
 * notification now renders a real custom view (see notification_status.xml),
 * so [content] hands over the pieces separately - the status word for the
 * chip, the phase/body line, the big monospaced down/up row and the small
 * verdict - and NotificationHelper puts them in their own rows.
 */
object NotificationStats {

    /** One tick of the notification content, split for the custom view. */
    data class Content(
        /** The status word on the title row's right edge. */
        val chip: String,
        /** The line under the title: the core phase, or an honest fallback. */
        val body: String,
        /** The big "down / up" row; null hides it. */
        val speedRow: String?,
        /** The small proxy-vs-direct verdict under the speed; null hides it. */
        val verdict: String?,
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
     * The live down/up row. Speeds come from the 1 Hz sampler; the row is
     * LTR-safe because the numbers live in one monospaced string.
     */
    fun speedRow(context: Context): String {
        val last = ConnectionManager.stats.speeds.value.lastOrNull()
        return context.getString(
            R.string.notif_speed_row_fmt,
            Format.speed(last?.rxPerSec ?: 0.0),
            Format.speed(last?.txPerSec ?: 0.0),
        )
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
     * follows the core phases; once up it carries the live numbers (or the
     * honest "internet is offline" line when the link drops mid-session and
     * alerts are on); with the speed display switched off it stays on the
     * plain "connected" line.
     */
    fun content(context: Context, state: Int): Content {
        val s = ConnectionManager.settings.settings.value
        val chip = context.getString(
            when (state) {
                NotificationHelper.STATE_CONNECTED -> R.string.status_connected
                NotificationHelper.STATE_CONNECTING -> R.string.status_connecting
                else -> R.string.status_disconnected
            },
        )
        if (state != NotificationHelper.STATE_CONNECTED) {
            return Content(chip = chip, body = phaseLine(context), speedRow = null, verdict = null)
        }
        if (!s.notifSpeed) {
            return Content(chip, context.getString(R.string.notif_connected), null, null)
        }
        if (s.linkAlerts && !LinkMonitor.isOnline(context)) {
            return Content(chip, context.getString(R.string.link_status_offline), null, null)
        }
        return Content(chip = chip, body = "", speedRow = speedRow(context), verdict = verdict(context))
    }
}
