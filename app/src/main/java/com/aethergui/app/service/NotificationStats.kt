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
 *  - [speedLine] carries the current download/upload speed and the
 *    proxy-vs-direct verdict once CONNECTED, in both modes (v1.0.19: the
 *    old ping/exit line is gone on request - the exit address lives on the
 *    home card, and the notification speaks about speed only).
 */
object NotificationStats {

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
     * v1.0.19: the live line while connected. Down | Up, then the verdict:
     * whether the last second carried more tunneled (proxy) traffic or more
     * direct traffic - measured from the tunnel counters against the
     * whole-device counters, and omitted honestly (plain pair only) in
     * plain SOCKS mode where the split cannot be measured.
     */
    fun speedLine(context: Context): String {
        val last = ConnectionManager.stats.speeds.value.lastOrNull()
        val down = context.getString(
            R.string.notif_stat_down,
            Format.speed(last?.rxPerSec ?: 0.0),
        )
        val up = context.getString(
            R.string.notif_stat_up,
            Format.speed(last?.txPerSec ?: 0.0),
        )
        val pair = context.getString(R.string.notif_speed_pair_fmt, down, up)
        val direct = ConnectionManager.stats.directSpeeds.value
        val tunnel = (last?.rxPerSec ?: 0.0) + (last?.txPerSec ?: 0.0)
        val verdictRes = when {
            direct == null -> null
            tunnel >= direct.rxPerSec + direct.txPerSec -> R.string.notif_verdict_proxy
            else -> R.string.notif_verdict_direct
        }
        return verdictRes?.let {
            context.getString(R.string.notif_speed_full_fmt, pair, context.getString(it))
        } ?: pair
    }

    /**
     * One tick of the status text for a service in state [connected]:
     * when the speed display is off it stays on the plain "connected" line;
     * when the real link just dropped and alerts are on it says so honestly.
     */
    fun connectedText(context: Context, connected: Boolean): String {
        if (!connected) return phaseLine(context)
        val s = ConnectionManager.settings.settings.value
        if (!s.notifSpeed) return context.getString(R.string.notif_connected)
        return if (s.linkAlerts && !LinkMonitor.isOnline(context)) {
            context.getString(R.string.link_status_offline)
        } else {
            speedLine(context)
        }
    }
}
