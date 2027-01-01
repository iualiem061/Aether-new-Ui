package com.aethergui.app.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.aethergui.app.core.AutoTuning
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.LatencyHistory
import com.aethergui.app.core.NetworkAdvisor
import com.aethergui.app.core.NetworkRouteMemory

/** Shared measured evidence for VPN and SOCKS tuning plans. */
internal object TuningEvidence {
    fun gather(context: Context): AutoTuning.Evidence {
        val caps = underlayCaps(context)
        val transport = when {
            caps == null -> AutoTuning.Transport.UNKNOWN
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> AutoTuning.Transport.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> AutoTuning.Transport.CELLULAR
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> AutoTuning.Transport.ETHERNET
            else -> AutoTuning.Transport.UNKNOWN
        }
        val advisor = NetworkAdvisor.state.value
        val advisorSameTransport = advisor.fingerprint?.networkType
            ?.equals(transport.name, ignoreCase = true) == true
        val routeRtt = runCatching {
            NetworkRouteMemory.recordFor(NetworkRouteMemory.currentNetworkHash(context))
                ?.ewmaLatencyMs?.takeIf { it > 0 }
        }.getOrNull()
        val session = ConnectionManager.stats.session.value
        val sessionPeak = maxOf(session.peakRx, session.peakTx).takeIf { it > 0.0 }
        return AutoTuning.Evidence(
            transport = transport,
            metered = caps?.let {
                !it.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            },
            rttMs = routeRtt
                ?: AutoTuning.medianRttMs(LatencyHistory.samples.value)
                ?: advisor.fingerprint?.tcpMs?.takeIf { it > 0 },
            peakBytesPerSec = listOfNotNull(sessionPeak, AutoTuning.peakBytesPerSec()).maxOrNull(),
            peakDownBytesPerSec = listOfNotNull(
                session.peakRx.takeIf { it > 0.0 }, AutoTuning.peakDownBytesPerSec(),
            ).maxOrNull(),
            peakUpBytesPerSec = listOfNotNull(
                session.peakTx.takeIf { it > 0.0 }, AutoTuning.peakUpBytesPerSec(),
            ).maxOrNull(),
            linkDownKbps = caps?.linkDownstreamBandwidthKbps?.takeIf { it > 0 },
            linkUpKbps = caps?.linkUpstreamBandwidthKbps?.takeIf { it > 0 },
            advisorOptimalMtu = advisor.mtu?.optimal?.takeIf { it > 0 && advisorSameTransport },
            totalRamBytes = totalRamBytes(context),
        )
    }

    private fun totalRamBytes(context: Context): Long = runCatching {
        val am = context.getSystemService(android.app.ActivityManager::class.java)
        val info = android.app.ActivityManager.MemoryInfo()
        am?.getMemoryInfo(info)
        info.totalMem
    }.getOrDefault(0L)

    /** Default network first; never our own VPN transport. */
    private fun underlayCaps(context: Context): NetworkCapabilities? = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java)
            ?: return@runCatching null
        val ordered = listOfNotNull(cm.activeNetwork) + cm.allNetworks.toList()
        ordered.distinct().mapNotNull { network ->
            val caps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull()
                ?: return@mapNotNull null
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return@mapNotNull null
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                return@mapNotNull null
            }
            caps
        }.firstOrNull()
    }.getOrNull()
}
