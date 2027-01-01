package com.aethergui.app.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.aethergui.app.service.AutoDisconnectReceiver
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
 *  3. Auto-disconnect timer - one persisted wall-clock deadline per
 *     session intent. A profile switch (or any other setting change)
 *     never restarts it; only an explicit timer-pick change or a fresh
 *     connect re-arms, and any deliberate disconnect clears it. The
 *     deadline survives process death in prefs and is restored on
 *     start; an inexact allow-while-idle alarm wakes the process at
 *     the deadline even in Doze (no exact-alarm permission, so under
 *     Doze it may land some minutes late - the in-process job is the
 *     precise path while the CPU is awake).
 *  6. Network rule - disconnect on Wi-Fi, connect on mobile data.
 *     Transport type only: no SSID is read and no location permission
 *     is needed (ACCESS_NETWORK_STATE already covers this). Enabling
 *     it asks for VPN consent up front (CleanOptionsSection) so the
 *     mobile-data connect can never silently fail for lack of it.
 *
 * The engine lives in-process on purpose: option 1 may only run while
 * the tunnel is up, and a live tunnel means the foreground service -
 * and therefore this process - is alive. No WorkManager, no wakeups
 * while disconnected beyond one cheap state check a minute. The
 * subscription retry floor is persisted per subscription, so a
 * process restart cannot reset it into a retry burst.
 */
object CleanOptions {

    /** Applies [preset] over [settings]; every value is one the existing
     *  settings pickers already offer, so the individual rows stay honest
     *  after a preset lands. Core-facing values ([presetCoreFacingChanged])
     *  are read at core launch, so mid-session they wait for a reconnect -
     *  the UI offers that reconnect instead of pretending otherwise. */
    fun applyPreset(settings: Settings, preset: ConnectionPreset): Settings =
        when (preset) {
            ConnectionPreset.NONE -> settings.copy(connectionPreset = preset)
            ConnectionPreset.FAST -> settings.copy(
                connectionPreset = preset,
                tunMtu = 8500,
                tunMtuExplicit = true,
                tcpBufferPreset = TcpBufferPreset.LARGE,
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
                tcpBufferPreset = TcpBufferPreset.AUTO,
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
                tcpBufferPreset = TcpBufferPreset.ECO,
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

    /**
     * True when [after] differs from [before] in a value only a core
     * (re)launch reads: core args/env (strict data check, startup,
     * TCP connect/keepalive, WireGuard keepalive, quick reconnect),
     * the health monitor's captured interval, or the TUN MTU. The
     * mid-session reconnect the UI offers is the existing profile-
     * switch core relaunch, which re-reads all of these except the
     * TUN MTU - the interface itself is only rebuilt by a full
     * disconnect/connect, so an MTU-only difference still counts
     * here (the offer is honest) but fully lands on the next fresh
     * connect. Everything else a preset touches is read live.
     */
    fun presetCoreFacingChanged(before: Settings, after: Settings): Boolean =
        before.tunMtu != after.tunMtu ||
            before.strictDataCheck != after.strictDataCheck ||
            before.startupSecs != after.startupSecs ||
            before.tcpConnectSecs != after.tcpConnectSecs ||
            before.tcpKeepaliveSecs != after.tcpKeepaliveSecs ||
            before.tcpBufferPreset != after.tcpBufferPreset ||
            before.keepaliveSecs != after.keepaliveSecs ||
            before.quickReconnect != after.quickReconnect ||
            before.healthCheckSecs != after.healthCheckSecs

    // -- auto-disconnect deadline (pure decision table) -----------------------

    /** The one armed deadline: wall-clock epoch + the pick it was armed
     *  for, so a pick changed while the process was dead is detectable. */
    data class AutoDisconnectDeadline(val atMs: Long, val pick: AutoDisconnect)

    sealed interface AutoDisconnectAction {
        /** (Re-)arm and persist this deadline. */
        data class Arm(val deadline: AutoDisconnectDeadline) : AutoDisconnectAction

        /** Drop any armed deadline (persisted copy included). */
        data object Clear : AutoDisconnectAction

        /** Leave the armed deadline exactly as it is. */
        data object Keep : AutoDisconnectAction
    }

    /**
     * One observation of (connection state, timer pick) against the
     * currently armed [current] deadline. [prevPick] is the pick seen
     * at the previous observation, or null for the first one after
     * process start - that first sighting is a restore, never an
     * explicit change, so a restored future deadline stands.
     *
     * Rules, in order:
     *  - pick OFF clears.
     *  - an explicit pick change re-arms from now while connected (or
     *    connecting, e.g. mid profile-switch), and clears a stale
     *    deadline while disconnected so the next connect arms fresh.
     *  - DISCONNECTING is a deliberate disconnect (manual, network
     *    rule, backup restore, the timer itself): clear. The next
     *    connect is therefore a fresh one and re-arms.
     *  - CONNECTED with no deadline is a fresh connect: arm. With a
     *    future deadline for the same pick: keep - this is the profile
     *    switch / core relaunch / restored-session path, and it must
     *    never restart the clock. With a deadline already past, it
     *    expired while the tunnel was down or the process was dead
     *    (a live expiry is fired by the engine's job/alarm while
     *    CONNECTED/CONNECTING), so this connect is fresh intent: arm.
     *  - CONNECTING / DISCONNECTED / ERROR keep the deadline standing:
     *    a switch or an auto-reconnect revival inside the window
     *    still ends at the original deadline.
     */
    fun autoDisconnectStep(
        current: AutoDisconnectDeadline?,
        prevPick: AutoDisconnect?,
        state: ConnectionState,
        pick: AutoDisconnect,
        nowMs: Long,
    ): AutoDisconnectAction {
        if (pick == AutoDisconnect.OFF) {
            return if (current != null) AutoDisconnectAction.Clear
            else AutoDisconnectAction.Keep
        }
        if (prevPick != null && pick != prevPick) {
            return if (state == ConnectionState.CONNECTED ||
                state == ConnectionState.CONNECTING
            ) {
                AutoDisconnectAction.Arm(
                    AutoDisconnectDeadline(nowMs + pick.durationMs, pick),
                )
            } else if (current != null) {
                AutoDisconnectAction.Clear
            } else {
                AutoDisconnectAction.Keep
            }
        }
        return when (state) {
            ConnectionState.DISCONNECTING ->
                if (current != null) AutoDisconnectAction.Clear
                else AutoDisconnectAction.Keep
            ConnectionState.CONNECTED ->
                if (current == null || current.pick != pick || current.atMs <= nowMs) {
                    AutoDisconnectAction.Arm(
                        AutoDisconnectDeadline(nowMs + pick.durationMs, pick),
                    )
                } else {
                    AutoDisconnectAction.Keep
                }
            ConnectionState.CONNECTING,
            ConnectionState.DISCONNECTED,
            ConnectionState.ERROR,
            -> AutoDisconnectAction.Keep
        }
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
        // Synchronous, before any connect can land: a restored deadline
        // must already be current when the first CONNECTED is observed,
        // or that connect would arm over it.
        restoreDeadline()
        scope.launch { watchAutoDisconnect() }
        scope.launch { watchSubscriptionSchedule() }
        installNetworkRule()
    }

    // -- 3. auto-disconnect timer (persisted deadline) ------------------------

    private const val TIMER_PREFS = "clean_options"
    private const val KEY_DEADLINE_MS = "auto_disconnect_deadline_ms"
    private const val KEY_DEADLINE_PICK = "auto_disconnect_deadline_pick"

    /** Guards [currentDeadline] / [timerJob]: the state collector, the
     *  timer job and the alarm receiver can all land at once. */
    private val timerLock = Any()
    private var currentDeadline: CleanOptions.AutoDisconnectDeadline? = null
    private var timerJob: Job? = null

    private fun timerPrefs() =
        appContext.getSharedPreferences(TIMER_PREFS, Context.MODE_PRIVATE)

    private fun readPersistedDeadline(): CleanOptions.AutoDisconnectDeadline? {
        val prefs = runCatching { timerPrefs() }.getOrNull() ?: return null
        val atMs = prefs.getLong(KEY_DEADLINE_MS, 0L)
        val pick = runCatching {
            AutoDisconnect.valueOf(prefs.getString(KEY_DEADLINE_PICK, "") ?: "")
        }.getOrNull()
        if (atMs <= 0L || pick == null || pick == AutoDisconnect.OFF) return null
        return CleanOptions.AutoDisconnectDeadline(atMs, pick)
    }

    private fun persistDeadline(deadline: CleanOptions.AutoDisconnectDeadline?) {
        // commit(), not apply(): the whole point is surviving a sudden
        // process death, and this is two small values on a background
        // thread (or the alarm receiver's brief main-thread turn).
        runCatching {
            timerPrefs().edit().apply {
                if (deadline == null) {
                    remove(KEY_DEADLINE_MS)
                    remove(KEY_DEADLINE_PICK)
                } else {
                    putLong(KEY_DEADLINE_MS, deadline.atMs)
                    putString(KEY_DEADLINE_PICK, deadline.pick.name)
                }
            }.commit()
        }
    }

    private fun alarmPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, AutoDisconnectReceiver::class.java)
            .setAction(AutoDisconnectReceiver.ACTION)
        return PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** Inexact allow-while-idle wakeup at the deadline: no exact-alarm
     *  permission to beg for, and under Doze the system may batch it
     *  some minutes late. It exists so a sleeping CPU still ends the
     *  session near the deadline; the in-process job below is exact
     *  whenever the process is awake. */
    private fun scheduleAlarm(deadline: CleanOptions.AutoDisconnectDeadline) {
        runCatching {
            val alarms = appContext.getSystemService(Context.ALARM_SERVICE)
                as? AlarmManager ?: return
            alarms.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                deadline.atMs,
                alarmPendingIntent(appContext),
            )
        }
    }

    private fun cancelAlarm() {
        runCatching {
            val alarms = appContext.getSystemService(Context.ALARM_SERVICE)
                as? AlarmManager ?: return
            alarms.cancel(alarmPendingIntent(appContext))
        }
    }

    /** Caller holds [timerLock]. */
    private fun scheduleTimerJobLocked(
        deadline: CleanOptions.AutoDisconnectDeadline,
    ) {
        timerJob?.cancel()
        timerJob = scope.launch {
            delay((deadline.atMs - System.currentTimeMillis()).coerceAtLeast(0L))
            fireAutoDisconnect(deadline)
        }
        scheduleAlarm(deadline)
    }

    /** Caller holds [timerLock]. */
    private fun clearDeadlineLocked() {
        currentDeadline = null
        persistDeadline(null)
        timerJob?.cancel()
        timerJob = null
        cancelAlarm()
    }

    /**
     * The deadline was reached (timer job or alarm). Only the still-
     * current deadline may fire, and only against a live session:
     * CONNECTED, or CONNECTING mid profile-switch/relaunch - the
     * session intent is continuous there. If the tunnel was already
     * down (error, deliberate disconnect racing us), the deadline is
     * simply dropped; the next connect arms fresh. A wall clock moved
     * backwards reschedules instead of firing early.
     */
    private fun fireAutoDisconnect(expected: CleanOptions.AutoDisconnectDeadline) {
        val shouldDisconnect = synchronized(timerLock) {
            if (currentDeadline != expected) return
            if (System.currentTimeMillis() < expected.atMs) {
                scheduleTimerJobLocked(expected)
                return
            }
            val state = ConnectionManager.state.value
            val pickMatches =
                ConnectionManager.settings.settings.value.autoDisconnect == expected.pick
            clearDeadlineLocked()
            pickMatches && (state == ConnectionState.CONNECTED ||
                state == ConnectionState.CONNECTING)
        }
        if (shouldDisconnect) {
            runCatching {
                AetherProcess.append("[+] auto-disconnect timer reached; disconnecting")
            }
            ConnectionManager.disconnect(appContext)
        }
    }

    /** Alarm entry point ([AutoDisconnectReceiver]). If this process
     *  was just started by the alarm, App.onCreate already ran the
     *  restore below - a past deadline was dropped as stale and there
     *  is nothing live to disconnect, because the tunnel died with
     *  the old process. If the process was alive in Doze, the armed
     *  deadline fires here exactly like the timer job. */
    fun onAutoDisconnectAlarm() {
        val deadline = synchronized(timerLock) { currentDeadline }
            ?: readPersistedDeadline() ?: return
        fireAutoDisconnect(deadline)
    }

    /** Restore on start: a future deadline for the still-current pick
     *  stands (remaining time honoured when the session is, or comes
     *  back, up). A past one expired while the process/tunnel was dead
     *  and is stale; a mismatched pick was changed while dead. Both
     *  are dropped so the next connect arms fresh - never an instant
     *  disconnect on a brand-new manual session. */
    private fun restoreDeadline() {
        val restored = readPersistedDeadline()
        val pickNow = ConnectionManager.settings.settings.value.autoDisconnect
        synchronized(timerLock) {
            currentDeadline = when {
                restored == null -> null
                restored.pick != pickNow ||
                    restored.atMs <= System.currentTimeMillis() -> {
                    persistDeadline(null)
                    null
                }
                else -> restored
            }
            currentDeadline?.let { scheduleTimerJobLocked(it) }
        }
    }

    private suspend fun watchAutoDisconnect() {
        var prevPick: AutoDisconnect? = null
        combine(
            ConnectionManager.state,
            ConnectionManager.settings.settings,
        ) { state, settings -> state to settings.autoDisconnect }
            .distinctUntilChanged()
            .collect { (state, timerPick) ->
                synchronized(timerLock) {
                    when (
                        val step = CleanOptions.autoDisconnectStep(
                            current = currentDeadline,
                            prevPick = prevPick,
                            state = state,
                            pick = timerPick,
                            nowMs = System.currentTimeMillis(),
                        )
                    ) {
                        is CleanOptions.AutoDisconnectAction.Arm -> {
                            currentDeadline = step.deadline
                            persistDeadline(step.deadline)
                            scheduleTimerJobLocked(step.deadline)
                        }
                        CleanOptions.AutoDisconnectAction.Clear ->
                            clearDeadlineLocked()
                        CleanOptions.AutoDisconnectAction.Keep -> Unit
                    }
                }
                prevPick = timerPick
            }
    }

    // -- 1. scheduled subscription refresh (tunnel only) ---------------------
    // The retry floor reads each subscription's persisted lastAttemptAt
    // (written before the fetch starts), so a process restart - or a
    // crash mid-fetch - cannot reset it into an immediate retry burst.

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
                lastAttemptAt = sub.lastAttemptAt,
                intervalMs = pick.intervalMs,
                nowMs = now,
            )
        }
        for (sub in due) {
            // Re-check before every source: a disconnect (manual, timer
            // or network rule) stops the round immediately.
            if (ConnectionManager.state.value != ConnectionState.CONNECTED) return
            if (ConnectionManager.settings.settings.value.subAutoUpdate == SubAutoUpdate.OFF) return
            // Persist the attempt BEFORE fetching: if the process dies
            // mid-fetch, the retry floor still survives the restart.
            ConnectionManager.subscriptions.markAttempted(sub.id)
            val landed = runCatching {
                withContext(Dispatchers.IO) {
                    var body = ""
                    var userInfo: Subscriptions.UserInfo? = null
                    var lastError: Exception? = null
                    for (candidate in Subscriptions.candidateSubscriptionUrls(sub.url)) {
                        try {
                            val fetched = Subscriptions.fetchWithInfo(appContext, candidate)
                            if (Subscriptions.parseSubscriptionBody(fetched.body).isNotEmpty()) {
                                body = fetched.body
                                userInfo = fetched.userInfo
                                break
                            }
                            if (body.isEmpty()) {
                                body = fetched.body
                                userInfo = fetched.userInfo
                            }
                        } catch (e: Exception) {
                            lastError = e
                        }
                    }
                    if (body.isEmpty() && lastError != null) throw lastError
                    Subscriptions.applySubscriptionBody(
                        ConnectionManager.profiles, sub.id, body,
                    ) to userInfo
                }
            }.getOrNull()
            if (landed != null && landed.first.error == null) {
                ConnectionManager.subscriptions.markRefreshed(sub.id, landed.second)
                runCatching {
                    AetherProcess.append(
                        "[+] scheduled subscription update landed " +
                            "(+${landed.first.added} ~${landed.first.updated} -${landed.first.removed})",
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
                    ConnectionManager.activeProfile() != null
                ) {
                    if (consentReady) {
                        runCatching {
                            AetherProcess.append("[+] network rule: mobile data, connecting")
                        }
                        ConnectionManager.connect(appContext)
                    } else {
                        // Consent was granted when the rule was enabled
                        // (CleanOptionsSection asks up front), so this
                        // means it was revoked since - say so in the
                        // log instead of silently never connecting.
                        // lastUnderlying dedupes this to once per
                        // mobile-data transition.
                        runCatching {
                            AetherProcess.append(
                                "[-] network rule: mobile data, but VPN " +
                                    "permission is missing; not connecting",
                            )
                        }
                    }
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
