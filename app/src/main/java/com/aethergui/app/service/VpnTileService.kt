package com.aethergui.app.service

import android.content.Intent
import android.graphics.drawable.Icon
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.TileService
import com.aethergui.app.MainActivity
import com.aethergui.app.R
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Quick settings tile: connect or disconnect with one tap.
 *
 * v1.0.20: the tile finally carries its own icon - the crisp monochrome
 * Aether glyph replaces the full-colour launcher PNG the shade cannot render
 * (it only reads alpha), and the tile now WATCHES the connection state while
 * the shade is open, so flipping the tunnel inside the app flips the tile
 * immediately instead of waiting for the next onStartListening.
 */
class VpnTileService : TileService() {

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null

    override fun onClick() {
        super.onClick()
        val state = ConnectionManager.state.value
        if (state == ConnectionState.CONNECTED || state == ConnectionState.CONNECTING) {
            ConnectionManager.disconnect(applicationContext)
            refresh()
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
        refresh()
    }

    override fun onStartListening() {
        super.onStartListening()
        refresh()
        // Live updates: the shade stays subscribed until it closes.
        observerJob?.cancel()
        observerJob = tileScope.launch {
            ConnectionManager.state.collect { refresh() }
        }
    }

    override fun onStopListening() {
        super.onStopListening()
        observerJob?.cancel()
        observerJob = null
    }

    override fun onDestroy() {
        super.onDestroy()
        tileScope.cancel()
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val state = ConnectionManager.state.value
        tile.icon = Icon.createWithResource(this, R.drawable.ic_aether_glyph)
        tile.label = getString(R.string.app_name)
        tile.subtitle = when (state) {
            ConnectionState.CONNECTED -> getString(R.string.status_connected)
            ConnectionState.CONNECTING -> getString(R.string.status_connecting)
            else -> getString(R.string.status_disconnected)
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
