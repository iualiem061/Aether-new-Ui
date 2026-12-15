package com.aethergui.app.service

import android.content.Context
import com.aethergui.app.R
import com.aethergui.app.core.AetherProcess
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.CorePhase
import com.aethergui.app.core.Countries
import com.aethergui.app.util.Format

/**
 * v1.0.16: the live lines both foreground services share.
 *
 * The v1.0.15 status only updated the VPN service - in plain SOCKS mode the
 * notification sat on "connected" forever with no numbers at all ("the
 * general section never gave stats"), and during the handshake neither
 * service said WHAT it was doing. Both gaps close here:
 *
 *  - [phaseLine] follows the core's own phases while CONNECTING, so the
 *    notification is an honest progress readout, plain text, no emoji;
 *  - [statsLine] carries ping / download / upload / exit once CONNECTED,
 *    in both modes.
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

    /** The live line while connected: ping | down | up | exit. Plain words and digits only. */
    fun statsLine(context: Context): String {
        val latency = ConnectionManager.latencyMs.value
        val last = ConnectionManager.stats.speeds.value.lastOrNull()
        val exit = ConnectionManager.ipInfo.value?.loc?.takeIf { it.isNotBlank() }
            ?.let { Countries.displayName(it) }
        val pingPart = latency?.let { context.getString(R.string.notif_stat_ping, it) }
            ?: context.getString(R.string.notif_stat_ping_none)
        val downPart = context.getString(
            R.string.notif_stat_down,
            Format.speed(last?.rxPerSec ?: 0.0),
        )
        val upPart = context.getString(
            R.string.notif_stat_up,
            Format.speed(last?.txPerSec ?: 0.0),
        )
        val exitPart = exit ?: context.getString(R.string.notif_stat_exit_unknown)
        return context.getString(R.string.notif_stat_fmt, pingPart, downPart, upPart, exitPart)
    }

    /**
     * One tick of the status text for a service in state [connected]:
     * when stats are off it stays on the plain "connected" line; when the
     * real link just dropped and alerts are on it says so honestly.
     */
    fun connectedText(context: Context, connected: Boolean): String {
        if (!connected) return phaseLine(context)
        val s = ConnectionManager.settings.settings.value
        if (!s.notifStats) return context.getString(R.string.notif_connected)
        return if (s.linkAlerts &&
            !com.aethergui.app.core.LinkMonitor.isOnline(context)
        ) {
            context.getString(R.string.link_status_offline)
        } else {
            statsLine(context)
        }
    }
}
