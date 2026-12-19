package com.aethergui.app.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * v1.0.15: one honest place that answers "does this phone actually have
 * internet?".
 *
 * The question was worth its own object because users kept seeing engine
 * failures and blaming net speed, with no way to tell: a tun2socks start
 * failure is LOCAL (engine + TUN fd), while "cannot reach anything" is the
 * LINE. Before this, every failure read the same and nobody knew which half
 * was broken.
 *
 * What it reports:
 *  - OFFLINE: no network with INTERNET capability, or the network exists but
 *    is not VALIDATED (captive portal, dead wifi).
 *  - ONLINE: a validated default network.
 *  - UNKNOWN: before the first callback lands.
 *
 * The app package is excluded from its own VPN (addDisallowedApplication in
 * AetherVpnService), so these platform checks describe the REAL underlay even
 * while the tunnel is up; they never measure the tunnel itself. Tunnel-side
 * quality (slow line) is judged from the live latency sampler instead - see
 * ConnectionManager.latencyMs and the Home status chip.
 */
object LinkMonitor {

    private val _quality = MutableStateFlow(LinkQuality.UNKNOWN)
    val quality: StateFlow<LinkQuality> = _quality.asStateFlow()

    private var started = false

    /** One-shot synchronous answer for pre-flight checks. */
    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /** Register the system callbacks once per process. Idempotent. */
    fun start(context: Context) {
        if (started) return
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        started = true

        val evaluate = { networks: ConnectivityManager ->
            val caps = runCatching {
                networks.getNetworkCapabilities(networks.activeNetwork)
            }.getOrNull()
            val online = caps != null &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            _quality.value = if (online) LinkQuality.ONLINE else LinkQuality.OFFLINE
        }

        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                evaluate(cm)
            }

            override fun onLost(network: Network) {
                evaluate(cm)
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                evaluate(cm)
            }
        }

        runCatching {
            cm.registerNetworkCallback(request, callback)
        }
        // First answer without waiting for a callback round trip.
        evaluate(cm)
    }
}
