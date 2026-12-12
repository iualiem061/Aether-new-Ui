package com.aethergui.app.service

import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.TileService
import com.aethergui.app.MainActivity
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState

/** Quick settings tile: connect or disconnect with one tap. */
class VpnTileService : TileService() {

    override fun onClick() {
        super.onClick()
        val state = ConnectionManager.state.value
        if (state == ConnectionState.CONNECTED || state == ConnectionState.CONNECTING) {
            ConnectionManager.disconnect(applicationContext)
            return
        }
        if (!ConnectionManager.vpnPrepared(applicationContext)) {
            // Consent has to come from a normal activity; hand off to the app.
            val intent = Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("connect", true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startActivityAndCollapse(
                    PendingIntentCompat.getActivity(this, intent),
                )
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
            return
        }
        ConnectionManager.connect(applicationContext)
    }

    override fun onStartListening() {
        super.onStartListening()
        refresh()
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val state = ConnectionManager.state.value
        tile.label = getString(com.aethergui.app.R.string.app_name)
        tile.subtitle = when (state) {
            ConnectionState.CONNECTED -> getString(com.aethergui.app.R.string.status_connected)
            ConnectionState.CONNECTING -> getString(com.aethergui.app.R.string.status_connecting)
            else -> getString(com.aethergui.app.R.string.status_disconnected)
        }
        tile.state = when (state) {
            ConnectionState.CONNECTED, ConnectionState.CONNECTING ->
                android.service.quicksettings.Tile.STATE_ACTIVE
            else -> android.service.quicksettings.Tile.STATE_INACTIVE
        }
        tile.updateTile()
    }
}

/** API-36 requires the PendingIntent flavour of startActivityAndCollapse. */
private object PendingIntentCompat {
    fun getActivity(context: TileService, intent: Intent): android.app.PendingIntent =
        android.app.PendingIntent.getActivity(
            context,
            77,
            intent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
        )
}
