package com.aethergui.app.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.aethergui.app.MainActivity
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState

/**
 * v1.1.0: THE one toggle path, extracted from the Quick Settings tile so the
 * home-screen widgets can run the exact same logic through Glance's
 * actionRunCallback (the prompt's rule: no new connect path invented).
 *
 * Connected or connecting -> disconnect. Not prepared for VPN yet -> hand
 * off to the activity for the one-time consent (a widget or a tile can never
 * show the system dialog itself). Otherwise -> connect with the default
 * mode and the active profile.
 *
 * The consent hand-off goes through a [PendingIntent] by default - firing a
 * PendingIntent we own is the background-activity-launch-safe way to open
 * the app from a widget tap on every Android generation. The tile passes its
 * own startActivityAndCollapse flavour ([handoff]).
 */
/**
 * Per-process token proving a "connect" intent came from our own
 * tile/widget consent hand-off, not another app mimicking the extra
 * on the exported MainActivity. External aethergui://connect links
 * and token-less extras require user confirmation instead.
 */
object InternalConnectToken {
    val value: String = java.util.UUID.randomUUID().toString()
}

object ToggleControl {

    /** The intent that opens the app asking for the one-time VPN consent. */
    fun consentIntent(context: Context): Intent =
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra("connect", true)
            .putExtra("internal_token", InternalConnectToken.value)

    /**
     * The one toggle. [handoff] launches the consent activity from the
     * calling surface (tile: startActivityAndCollapse; widget default: a
     * PendingIntent). Returns false only when the tap was consumed by the
     * consent hand-off instead of a connect.
     */
    fun toggle(
        context: Context,
        handoff: (Context, Intent) -> Unit = { c, intent ->
            runCatching {
                PendingIntent.getActivity(
                    c, 78, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ).send()
            }
        },
    ): Boolean {
        val app = context.applicationContext
        val state = ConnectionManager.state.value
        if (state == ConnectionState.CONNECTED || state == ConnectionState.CONNECTING) {
            ConnectionManager.disconnect(app)
            return true
        }
        if (!ConnectionManager.vpnPrepared(app)) {
            handoff(app, consentIntent(app))
            return false
        }
        ConnectionManager.connect(app)
        return true
    }

    /** Opens the app on its home screen (a widget's stat area). */
    fun openApp(context: Context) {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching {
            PendingIntent.getActivity(
                context, 79, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ).send()
        }
    }
}
