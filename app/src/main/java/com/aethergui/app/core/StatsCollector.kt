package com.aethergui.app.core

import android.content.Context
import android.net.TrafficStats
import android.os.Process
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Bridges the byte counters of the active tunnel into the collector. The VPN
 * service installs the hev-socks5-tunnel counters; without a VPN interface the
 * collector falls back to device-wide TrafficStats deltas.
 */
object StatsBridge {
    /** Returns cumulative [rx, tx] bytes of the tunnel, or null when unknown. */
    @Volatile
    var tunnelStats: (() -> LongArray?)? = null
}

@Serializable
private data class UsageEntry(val rx: Long = 0, val tx: Long = 0)

@Serializable
private data class UsageFile(val entries: Map<String, UsageEntry> = emptyMap())

/**
 * One-second sampler for throughput, session totals, daily history and
 * (in VPN mode) per-traffic counters. All flows are cheap: the UI reads the
 * newest values only.
 */
class StatsCollector(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }
    private val usageFile = File(context.filesDir, "usage.json")

    private val history = MutableStateFlow<List<SpeedSample>>(emptyList())
    val speeds: StateFlow<List<SpeedSample>> = history.asStateFlow()

    private val _session = MutableStateFlow(SessionUsage())
    val session: StateFlow<SessionUsage> = _session.asStateFlow()

    /**
     * v1.0.19: the part of the device traffic that BYPASSED the tunnel in the
     * last second (split-tunnel apps, direct rules), measured as whole-device
     * deltas minus the tunnel's own deltas. Null while not in VPN mode or
     * while the platform hides the device counters - the notification then
     * honestly omits the proxy-vs-direct verdict instead of guessing.
     */
    private val _direct = MutableStateFlow<SpeedSample?>(null)
    val directSpeeds: StateFlow<SpeedSample?> = _direct.asStateFlow()

    private val _days = MutableStateFlow<List<DayUsage>>(emptyList())
    val days: StateFlow<List<DayUsage>> = _days.asStateFlow()

    private val _apps = MutableStateFlow<List<AppUsage>>(emptyList())
    val apps: StateFlow<List<AppUsage>> = _apps.asStateFlow()

    @Volatile
    private var today = todayKey()

    private var lastRx: Long = -1
    private var lastTx: Long = -1
    private var lastDevRx: Long = -1
    private var lastDevTx: Long = -1
    private var lastSampleAtMs: Long = -1
    private var lastSource: String? = null
    private var job: Job? = null
    private var pendingSave = false

    fun start(scope: CoroutineScope, vpnActive: Boolean, statsPort: Int) {
        stop()
        // Auto-tuning evidence: this session re-measures its peak.
        // The connect-time plan was already computed from the previous
        // session's peak before stats restarted, so clearing here
        // cannot starve it - it only stops a stale peak from sizing
        // buffers on a later network.
        AutoTuning.resetPeak()
        lastRx = -1
        lastTx = -1
        lastDevRx = -1
        lastDevTx = -1
        lastSampleAtMs = -1
        lastSource = null
        history.value = emptyList()
        _direct.value = null
        today = todayKey()
        _session.value = SessionUsage(startedAt = SystemClock.elapsedRealtime())
        loadDays()
        job = scope.launch {
            var sinceSaveMs = 0L
            // Prime the counters immediately so the first real speed
            // lands one cadence in, not two.
            sample(vpnActive, statsPort)
            while (isActive) {
                // Adaptive cadence (battery): 1 s while the screen is on
                // (the gauge/notification are being watched), 10 s with
                // the screen off - totals stay exact because sample()
                // divides by the real elapsed time, only the readout
                // granularity relaxes when nobody can see it. 10 s is
                // still well inside the health monitor's 30 s tick, so
                // its traffic-advance liveness proof keeps working, and
                // the daily-usage warning lags by at most one cadence.
                val cadenceMs = if (screenInteractive()) 1_000L else 10_000L
                delay(cadenceMs)
                sample(vpnActive, statsPort)
                sinceSaveMs += cadenceMs
                // Usage file rewrite every ~30 s instead of ~15 s: the
                // in-memory totals are authoritative while connected and
                // stop() saves on disconnect; only a hard process kill
                // can lose the last <30 s of daily accounting.
                if (sinceSaveMs >= 30_000L) {
                    sinceSaveMs = 0L
                    saveDays()
                }
            }
        }
    }

    fun stop() {
        val j = job
        job = null
        // Cancel only - never join here: stop() runs on the MAIN thread during
        // a disconnect, and runBlocking there froze the UI (the "disconnect
        // feels stuck" report). Safety comes from TunnelEngine instead: it
        // flips its own running flag before freeing the native context, so a
        // sampler already inside TProxyGetStats finishes harmlessly and later
        // reads return null on their own.
        j?.cancel()
        saveDays()
        history.update { emptyList() }
        _direct.value = null
        lastSampleAtMs = -1
        lastSource = null
        _apps.update { emptyList() }
    }

    fun resetHistory() {
        usageFile.delete()
        // The in-memory copy must go too, or the next sample resurrects
        // the cleared history (and today's data-limit reading with it).
        loadedDays = emptyMap()
        _days.update { emptyList() }
    }

    private fun screenInteractive(): Boolean = runCatching {
        val pm = context.getSystemService(android.os.PowerManager::class.java)
        pm?.isInteractive ?: true
    }.getOrDefault(true)

    private fun sample(vpnActive: Boolean, statsPort: Int) {
        val sourced = tunnelPair(vpnActive, statsPort)
        if (sourced == null) {
            // Counters unavailable: never keep presenting the last
            // sample as live speed.
            history.value = emptyList()
            _direct.value = null
            lastRx = -1; lastTx = -1; lastDevRx = -1; lastDevTx = -1
            lastSampleAtMs = -1; lastSource = null
            return
        }
        val (source, pair) = sourced
        val (rx, tx) = pair
        val nowMs = SystemClock.elapsedRealtime()
        val prevRx = lastRx
        val prevTx = lastTx
        val prevAtMs = lastSampleAtMs
        val sameSource = source == lastSource
        lastRx = rx
        lastTx = tx
        lastSampleAtMs = nowMs
        lastSource = source
        // First read, counter reset, or a switch of counter source
        // (hev <-> tun interface <-> UID): re-baseline only. Deltas
        // across different counter bases are arbitrary numbers.
        if (!sameSource || prevRx < 0 || prevTx < 0 || rx < prevRx || tx < prevTx || prevAtMs < 0) return
        // Divide by the real time since the previous successful read,
        // so a skipped/null tick cannot inflate the speed.
        val elapsedSec = ((nowMs - prevAtMs).coerceAtLeast(1L)) / 1000.0

        val drx = rx - prevRx
        val dtx = tx - prevTx
        val rxPerSec = drx / elapsedSec
        val txPerSec = dtx / elapsedSec
        history.update { list ->
            (list + SpeedSample(rxPerSec, txPerSec)).takeLast(120)
        }
        _session.update {
            it.copy(
                rx = it.rx + drx,
                tx = it.tx + dtx,
                peakRx = maxOf(it.peakRx, rxPerSec),
                peakTx = maxOf(it.peakTx, txPerSec),
            )
        }
        // Publish the measured peak for AutoTuning's BDP buffer
        // derivation (next connect's plan, SOCKS-mode Xray renders).
        AutoTuning.recordDirectionalPeaks(rxPerSec, txPerSec)
        accumulateToday(drx, dtx)
        sampleDirect(vpnActive, drx, dtx, elapsedSec)
        // Per-app sampling is GONE: it scanned every installed package
        // (getInstalledPackages + label loads) EVERY SECOND for a
        // StatsScreen that is not reachable from the navigation - pure
        // battery cost with no reader. The apps flow stays (empty) so
        // the dead screen still compiles if it is ever revived, and a
        // revival must sample on demand, never per-second.
    }

    /** Whole-device deltas minus the tunnel's own, clamped at zero. */
    private fun sampleDirect(vpnActive: Boolean, tunnelDrx: Long, tunnelDtx: Long, elapsedSec: Double = 1.0) {
        if (!vpnActive) {
            _direct.value = null
            return
        }
        val devRx = TrafficStats.getTotalRxBytes()
        val devTx = TrafficStats.getTotalTxBytes()
        if (devRx < 0 || devTx < 0) {
            _direct.value = null
            return
        }
        val prevRx = lastDevRx
        val prevTx = lastDevTx
        lastDevRx = devRx
        lastDevTx = devTx
        if (prevRx < 0 || prevTx < 0 || devRx < prevRx || devTx < prevTx) {
            // First tick of a session or a counter reset: no honest delta yet.
            _direct.value = null
            return
        }
        _direct.value = SpeedSample(
            rxPerSec = ((devRx - prevRx) - tunnelDrx).coerceAtLeast(0) / elapsedSec,
            txPerSec = ((devTx - prevTx) - tunnelDtx).coerceAtLeast(0) / elapsedSec,
        )
    }

    private fun tunnelPair(vpnActive: Boolean, statsPort: Int): Pair<String, Pair<Long, Long>>? {
        StatsBridge.tunnelStats?.invoke()?.let { arr ->
            // hev-socks5-tunnel returns [tx_packets, tx_bytes, rx_packets,
            // rx_bytes]. The old code read [0]/[1], mixing packet counts into
            // the byte totals - every speed and total on the Speed page was
            // wrong. Bytes live at [3] (rx) and [1] (tx).
            if (arr.size >= 4) return "hev" to (arr[3] to arr[1])
        }
        return when {
            vpnActive -> interfaceStats()?.let { "tun" to it }
            // SOCKS/proxy mode: count only this app's UID (the cores run
            // in-process), never whole-device traffic - otherwise today's
            // usage, the daily limit and the gauge would charge the user
            // for traffic that never went through the proxy.
            else -> {
                val uid = Process.myUid()
                (TrafficStats.getUidRxBytes(uid) to TrafficStats.getUidTxBytes(uid))
                    .takeIf { it.first >= 0 && it.second >= 0 }
                    ?.let { "uid" to it }
            }
        }
    }

    private fun interfaceStats(): Pair<Long, Long>? {
        val dir = File("/sys/class/net")
        val candidates = listOf("tun0", "tun1", "tun", "ppp0")
        candidates.forEach { name ->
            val rxFile = File(dir, "$name/statistics/rx_bytes")
            val txFile = File(dir, "$name/statistics/tx_bytes")
            if (rxFile.exists() && txFile.exists()) {
                val rx = rxFile.readText().trim().toLongOrNull() ?: return@forEach
                val tx = txFile.readText().trim().toLongOrNull() ?: return@forEach
                return rx to tx
            }
        }
        // No tun counters: report unknown instead of whole-device
        // numbers, so usage/limit/gauge never invent tunnel traffic.
        return null
    }

    private fun accumulateToday(drx: Long, dtx: Long) {
        val key = todayKey()
        val entries = loadedDays.toMutableMap()
        val current = entries[key] ?: UsageEntry()
        entries[key] = current.copy(rx = current.rx + drx, tx = current.tx + dtx)
        loadedDays = entries
        _days.update {
            entries.entries
                .map { DayUsage(it.key, it.value.rx, it.value.tx) }
                .sortedByDescending { it.day }
                .take(60)
        }
    }

    private var loadedDays: Map<String, UsageEntry> = emptyMap()

    init {
        // Load the persisted daily history up front, not only when a
        // session starts: Home's "used today" card and the daily data
        // limit must read the real counters while disconnected too.
        loadDays()
    }

    private fun loadDays() {
        loadedDays = AtomicFile.readDecoded(usageFile) {
            json.decodeFromString<UsageFile>(it).entries
        } ?: emptyMap()
        _days.update {
            loadedDays.entries
                .map { DayUsage(it.key, it.value.rx, it.value.tx) }
                .sortedByDescending { it.day }
                .take(60)
        }
    }

    fun saveDays() {
        // v1.1.2 privacy: zero-trace mode counts the session but never
        // writes the counters to the disk.
        if (PrivacySweep.zeroTrace()) return
        if (loadedDays.isEmpty()) return
        runCatching { AtomicFile.write(usageFile, json.encodeToString(UsageFile(loadedDays))) }
    }

    /** v1.1.2 privacy (PrivacySweep): erase the usage history, memory + disk. */
    fun clearAll() {
        loadedDays = emptyMap()
        _days.value = emptyList()
        runCatching { usageFile.delete() }
        runCatching { AtomicFile.backupOf(usageFile).delete() }
    }

    companion object {
        /** The local calendar-day key every daily counter is filed under. */
        fun todayKey(): String {
            val cal = java.util.Calendar.getInstance()
            return String.format(
                java.util.Locale.ROOT, "%04d-%02d-%02d",
                cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH) + 1, cal.get(java.util.Calendar.DAY_OF_MONTH),
            )
        }
    }
}
