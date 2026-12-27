package com.aethergui.app.service

import com.aethergui.app.core.localized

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

    // v1.1.1: its own CoroutineExceptionHandler - a throw in the tile's
    // background work records instead of killing the process mid-shade.
    private val tileScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate +
            kotlinx.coroutines.CoroutineExceptionHandler { _, throwable ->
                runCatching { com.aethergui.app.core.CrashGuard.record("tile", throwable) }
            },
    )
    private var observerJob: Job? = null

    override fun onClick() {
        super.onClick()
        // v1.1.0: the toggle logic lives in ToggleControl now - the tile and
        // the five home-screen widgets run the exact same path. The tile keeps
        // its own consent hand-off: startActivityAndCollapse, the
        // API-36-safe PendingIntent flavour on 34+.
        ToggleControl.toggle(applicationContext) { context, intent ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startActivityAndCollapse(
                    PendingIntentCompat.getActivity(this, intent),
                )
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }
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
        tile.label = localized().getString(R.string.app_name)
        tile.subtitle = when (state) {
            ConnectionState.CONNECTED -> localized().getString(R.string.status_connected)
            ConnectionState.CONNECTING -> localized().getString(R.string.status_connecting)
            else -> localized().getString(R.string.status_disconnected)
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
