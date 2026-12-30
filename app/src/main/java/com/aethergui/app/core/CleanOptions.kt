package com.aethergui.app.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The clean-options round: pure decisions (unit-testable) plus the small
 * in-process engine that acts on them.
 *
 *  1. Scheduled subscription refresh - only while CONNECTED, fetched
 *     through the tunnel ([Subscriptions.fetchBody] is fail-closed while
 *     a tunnel is expected, so a dead tunnel can never fall back to a
 *     direct fetch that would leak the real IP/DNS).
 *  2. One-tap presets - bundles of EXISTING settings, nothing new dials
 *     the core differently than the individual switches already could.
 *  3. Auto-disconnect timer - armed on connect, cancelled by any manual
 *     disconnect or by switching the timer off.
 *  6. Network rule - disconnect on Wi-Fi, connect on mobile data.
 *     Transport type only: no SSID is read and no location permission
 *     is needed (ACCESS_NETWORK_STATE already covers this).
 *
 * The engine lives in-process on purpose: option 1 may only run while
 * the tunnel is up, and a live tunnel means the foreground service -
 * and therefore this process - is alive. No WorkManager, no wakeups
 * while disconnected beyond one cheap state check a minute.
 */
object CleanOptions {

    /** Applies [preset] over [settings]; every value is one the existing
     *  settings pickers already offer, so the individual rows stay honest
     *  after a preset lands. Core-facing values take effect on the next
     *  connect, exactly like changing them by hand mid-session. */
    fun applyPreset(settings: Settings, preset: ConnectionPreset): Settings =
        when (preset) {
            ConnectionPreset.NONE -> settings.copy(connectionPreset = preset)
            ConnectionPreset.FAST -> settings.copy(
                connectionPreset = preset,
                tunMtu = 8500,
                autoReconnect = true,
                quickReconnect = true,
                // Faster connects: skip the end-to-end data-plane probe.
                strictDataCheck = false,
                healthCheckSecs = 60,
                reconnectMaxSecs = 15,
                startupSecs = 60,
                tcpConnectSecs = 0,
                tcpKeepaliveSecs = 180,
                keepaliveSecs = 0,
                batterySaver = false,
            )
            ConnectionPreset.STABLE -> settings.copy(
                connectionPreset = preset,
                autoReconnect = true,
                quickReconnect = true,
                strictDataCheck = true,
                autoH2Fallback = true,
                resumeOnLink = true,
                healthCheckSecs = 15,
                healthAlerts = true,
                reconnectMaxSecs = 30,
                startupSecs = 120,
                tcpConnectSecs = 60,
                tcpKeepaliveSecs = 30,
                keepaliveSecs = 25,
            )
            ConnectionPreset.LOW_POWER -> settings.copy(
                connectionPreset = preset,
                // Fewer wakeups: rare health polls, lazy keepalives,
                // no live-speed notification churn, still backdrop.
                healthCheckSecs = 60,
                healthAlerts = false,
                tcpKeepaliveSecs = 180,
                keepaliveSecs = 0,
                batterySaver = true,
                auroraMode = AuroraMode.STATIC,
                notifSpeed = false,
                keepScreenOn = false,
                autoTestOnImport = false,
            )
        }

    /** A subscription is due when its last successful refresh is at
     *  least one interval old (never refreshed = due) and the last
     *  attempt - success or failure - is not too recent, so a provider
     *  that keeps failing is retried at most every 30 minutes. */
    fun subscriptionDue(
        lastRefreshAt: Long,
        lastAttemptAt: Long,
        intervalMs: Long,
        nowMs: Long,
    ): Boolean {
        if (intervalMs <= 0L) return false
        if (lastAttemptAt > 0L && nowMs - lastAttemptAt < RETRY_FLOOR_MS) return false
        return lastRefreshAt <= 0L || nowMs - lastRefreshAt >= intervalMs
    }

    const val RETRY_FLOOR_MS: Long = 30L * 60 * 1000

    /** The real underlay transport, for the network rule. */
    enum class Underlying { WIFI, MOBILE, OTHER, NONE }

    /** One network as the classifier sees it - pure, so the rule's
     *  decision table is unit-testable without a device. */
    data class NetSnapshot(
        val wifi: Boolean,
        val cellular: Boolean,
        val vpn: Boolean,
        val internet: Boolean,
        val validated: Boolean,
        /** The default network, or a default VPN's underlying network. */
        val preferred: Boolean,
    )

    /**
     * Which underlay the phone is really on. The VPN network itself is
     * ignored; the default network (or the VPN's underlying network)
     * wins over a standby radio, so Wi-Fi connected with mobile data
     * merely registered still reads as Wi-Fi. Without preferred info
     * (older Android, VPN up) a validated Wi-Fi beats cellular - the
     * safe reading for a rule that disconnects on Wi-Fi.
     */
    fun classifyUnderlying(networks: List<NetSnapshot>): Underlying {
        val candidates = networks.filter { !it.vpn && it.internet }
        if (candidates.isEmpty()) return Underlying.NONE
        val preferred = candidates.filter { it.preferred }
        val pool = preferred.ifEmpty { candidates.filter { it.validated } }
            .ifEmpty { candidates }
        return when {
            pool.any { it.wifi } -> Underlying.WIFI
            pool.any { it.cellular } -> Underlying.MOBILE
            else -> Underlying.OTHER
        }
    }
}

object CleanOptionsEngine {

    private var started = false
    private lateinit var appContext: Context
    private lateinit var scope: CoroutineScope

    fun start(context: Context, applicationScope: CoroutineScope) {
        if (started) return
        started = true
        appContext = context.applicationContext
        scope = applicationScope
        scope.launch { watchAutoDisconnect() }
        scope.launch { watchSubscriptionSchedule() }
        installNetworkRule()
    }

    // -- 3. auto-disconnect timer -------------------------------------------

    private suspend fun watchAutoDisconnect() {
        var timer: Job? = null
        combine(
            ConnectionManager.state,
            ConnectionManager.settings.settings,
        ) { state, settings -> state to settings.autoDisconnect }
            .distinctUntilChanged()
            .collect { (state, timerPick) ->
                // Any change of state or pick re-arms from now: picking
                // 30m while connected means "disconnect in 30 minutes",
                // and a profile switch restarts the session's clock.
                timer?.cancel()
                timer = null
                if (state == ConnectionState.CONNECTED &&
                    timerPick != AutoDisconnect.OFF
                ) {
                    timer = scope.launch {
                        delay(timerPick.durationMs)
                        if (ConnectionManager.state.value == ConnectionState.CONNECTED &&
                            ConnectionManager.settings.settings.value.autoDisconnect == timerPick
                        ) {
                            runCatching {
                                AetherProcess.append("[+] auto-disconnect timer reached; disconnecting")
                            }
                            ConnectionManager.disconnect(appContext)
                        }
                    }
                }
            }
    }

    // -- 1. scheduled subscription refresh (tunnel only) ---------------------

    private val lastAttemptAt = mutableMapOf<String, Long>()

    private suspend fun watchSubscriptionSchedule() {
        while (true) {
            runCatching { refreshDueSubscriptions() }
            delay(60_000L)
        }
    }

    private suspend fun refreshDueSubscriptions() {
        val pick = ConnectionManager.settings.settings.value.subAutoUpdate
        if (pick == SubAutoUpdate.OFF) return
        // The whole point: never fetch while the tunnel is down. The
        // fetch itself is also fail-closed, this gate just keeps the
        // schedule silent until a session is actually up.
        if (ConnectionManager.state.value != ConnectionState.CONNECTED) return
        val now = System.currentTimeMillis()
        val due = ConnectionManager.subscriptions.subscriptions.value.filter { sub ->
            sub.url.isNotBlank() && CleanOptions.subscriptionDue(
                lastRefreshAt = sub.lastRefreshAt,
                lastAttemptAt = lastAttemptAt[sub.id] ?: 0L,
                intervalMs = pick.intervalMs,
                nowMs = now,
            )
        }
        for (sub in due) {
            // Re-check before every source: a disconnect (manual, timer
            // or network rule) stops the round immediately.
            if (ConnectionManager.state.value != ConnectionState.CONNECTED) return
            if (ConnectionManager.settings.settings.value.subAutoUpdate == SubAutoUpdate.OFF) return
            lastAttemptAt[sub.id] = System.currentTimeMillis()
            val landed = runCatching {
                withContext(Dispatchers.IO) {
                    var body = ""
                    var lastError: Exception? = null
                    for (candidate in Subscriptions.candidateSubscriptionUrls(sub.url)) {
                        try {
                            val fetched = Subscriptions.fetchBody(appContext, candidate)
                            if (Subscriptions.parseSubscriptionBody(fetched).isNotEmpty()) {
                                body = fetched
                                break
                            }
                            if (body.isEmpty()) body = fetched
                        } catch (e: Exception) {
                            lastError = e
                        }
                    }
                    if (body.isEmpty() && lastError != null) throw lastError
                    Subscriptions.applySubscriptionBody(
                        ConnectionManager.profiles, sub.id, body,
                    )
                }
            }.getOrNull()
            if (landed != null && landed.error == null) {
                ConnectionManager.subscriptions.markRefreshed(sub.id)
                runCatching {
                    AetherProcess.append(
                        "[+] scheduled subscription update landed " +
                            "(+${landed.added} ~${landed.updated} -${landed.removed})",
                    )
                }
            } else {
                runCatching {
                    AetherProcess.append("[-] scheduled subscription update failed; will retry later")
                }
            }
        }
    }

    // -- 6. network rule: Wi-Fi disconnects, mobile connects ------------------

    private var lastUnderlying: CleanOptions.Underlying? = null
    private var evaluateJob: Job? = null

    private fun installNetworkRule() {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE)
            as? ConnectivityManager ?: return
        val request = android.net.NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching {
            cm.registerNetworkCallback(
                request,
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) = scheduleEvaluate()
                    override fun onLost(network: Network) = scheduleEvaluate()
                    override fun onCapabilitiesChanged(
                        network: Network,
                        caps: NetworkCapabilities,
                    ) = scheduleEvaluate()
                },
            )
        }
        // Turning the rule on applies it to the network the phone is
        // already on; turning it off forgets the last reading so the
        // next enable starts clean.
        scope.launch {
            var wasEnabled = false
            ConnectionManager.settings.settings.collect { settings ->
                val enabled = settings.networkRuleWifiMobile
                if (enabled && !wasEnabled) {
                    lastUnderlying = null
                    scheduleEvaluate()
                } else if (!enabled && wasEnabled) {
                    lastUnderlying = null
                    evaluateJob?.cancel()
                }
                wasEnabled = enabled
            }
        }
        scheduleEvaluate()
    }

    /** Debounced: a Wi-Fi -> mobile handover fires several callbacks,
     *  and only the settled underlay may act. */
    private fun scheduleEvaluate() {
        evaluateJob?.cancel()
        evaluateJob = scope.launch {
            delay(1_500L)
            runCatching { evaluateNetworkRule() }
        }
    }

    private fun evaluateNetworkRule() {
        if (!ConnectionManager.settings.settings.value.networkRuleWifiMobile) return
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE)
            as? ConnectivityManager ?: return
        val underlying = CleanOptions.classifyUnderlying(snapshotNetworks(cm))
        if (underlying == lastUnderlying) return
        lastUnderlying = underlying
        when (underlying) {
            CleanOptions.Underlying.WIFI -> {
                val state = ConnectionManager.state.value
                if (state == ConnectionState.CONNECTED ||
                    state == ConnectionState.CONNECTING
                ) {
                    runCatching {
                        AetherProcess.append("[+] network rule: Wi-Fi, disconnecting")
                    }
                    ConnectionManager.disconnect(appContext)
                }
            }
            CleanOptions.Underlying.MOBILE -> {
                val state = ConnectionManager.state.value
                val settings = ConnectionManager.settings.settings.value
                val consentReady = settings.defaultMode == TrafficMode.SOCKS ||
                    ConnectionManager.vpnPrepared(appContext)
                if ((state == ConnectionState.DISCONNECTED ||
                        state == ConnectionState.ERROR) &&
                    ConnectionManager.activeProfile() != null &&
                    consentReady
                ) {
                    runCatching {
                        AetherProcess.append("[+] network rule: mobile data, connecting")
                    }
                    ConnectionManager.connect(appContext)
                }
            }
            // Ethernet / nothing: the rule says nothing, so do nothing.
            CleanOptions.Underlying.OTHER, CleanOptions.Underlying.NONE -> Unit
        }
    }

    private fun snapshotNetworks(cm: ConnectivityManager): List<CleanOptions.NetSnapshot> {
        val active = runCatching { cm.activeNetwork }.getOrNull()
        val activeCaps = active?.let {
            runCatching { cm.getNetworkCapabilities(it) }.getOrNull()
        }
        // The default network is preferred when it is a real underlay.
        // While our VPN is the default there is no public API naming
        // the network beneath it, so the classifier falls back to
        // validated transports (Wi-Fi over cellular - see classify).
        val preferredHandles = mutableSetOf<Network>()
        if (active != null && activeCaps != null &&
            !activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        ) {
            preferredHandles += active
        }
        return runCatching { cm.allNetworks }.getOrDefault(emptyArray()).mapNotNull { network ->
            val caps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull()
                ?: return@mapNotNull null
            CleanOptions.NetSnapshot(
                wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
                cellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
                vpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
                internet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
                validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                preferred = network in preferredHandles,
            )
        }
    }
}
