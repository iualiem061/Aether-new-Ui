package com.aethergui.app.core

import android.content.Context
import android.net.TrafficStats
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

    private val _days = MutableStateFlow<List<DayUsage>>(emptyList())
    val days: StateFlow<List<DayUsage>> = _days.asStateFlow()

    private val _apps = MutableStateFlow<List<AppUsage>>(emptyList())
    val apps: StateFlow<List<AppUsage>> = _apps.asStateFlow()

    @Volatile
    private var today = todayKey()

    private var lastRx: Long = -1
    private var lastTx: Long = -1
    private var baseline: Map<Int, Pair<Long, Long>> = emptyMap()
    private var job: Job? = null
    private var pendingSave = false

    fun start(scope: CoroutineScope, vpnActive: Boolean, statsPort: Int) {
        stop()
        lastRx = -1
        lastTx = -1
        today = todayKey()
        _session.value = SessionUsage(startedAt = SystemClock.elapsedRealtime())
        baseline = if (vpnActive) readUidSnapshot() else emptyMap()
        loadDays()
        job = scope.launch {
            var ticks = 0
            while (isActive) {
                sample(vpnActive, statsPort)
                ticks++
                if (ticks % 15 == 0) saveDays()
                delay(1000)
            }
        }
    }

    fun stop() {
        val j = job
        job = null
        if (j != null) {
            j.cancel()
            // Wait for a possibly in-flight sample before native teardown:
            // cancel alone does not interrupt a call already inside
            // TProxyGetStats. Bounded so a stuck sampler can never wedge the
            // disconnect path; TunnelEngine still serializes the native side.
            runCatching {
                kotlinx.coroutines.runBlocking {
                    kotlinx.coroutines.withTimeoutOrNull(1200) { j.join() }
                }
            }
        }
        saveDays()
        history.update { emptyList() }
        _apps.update { emptyList() }
    }

    fun resetHistory() {
        usageFile.delete()
        _days.update { emptyList() }
    }

    private fun sample(vpnActive: Boolean, statsPort: Int) {
        val pair = tunnelPair(vpnActive, statsPort) ?: return
        val (rx, tx) = pair
        val prevRx = lastRx
        val prevTx = lastTx
        lastRx = rx
        lastTx = tx
        if (prevRx < 0 || rx < prevRx) return // counter reset (reconnect)

        val drx = rx - prevRx
        val dtx = tx - prevTx
        history.update { list ->
            (list + SpeedSample(drx.toDouble(), dtx.toDouble())).takeLast(120)
        }
        _session.update {
            it.copy(
                rx = it.rx + drx,
                tx = it.tx + dtx,
                peakRx = maxOf(it.peakRx, drx.toDouble()),
                peakTx = maxOf(it.peakTx, dtx.toDouble()),
            )
        }
        accumulateToday(drx, dtx)
        if (vpnActive && baseline.isNotEmpty()) sampleApps()
    }

    private fun tunnelPair(vpnActive: Boolean, statsPort: Int): Pair<Long, Long>? {
        StatsBridge.tunnelStats?.invoke()?.let { arr ->
            // hev-socks5-tunnel returns [tx_packets, tx_bytes, rx_packets,
            // rx_bytes]. The old code read [0]/[1], mixing packet counts into
            // the byte totals - every speed and total on the Speed page was
            // wrong. Bytes live at [3] (rx) and [1] (tx).
            if (arr.size >= 4) return arr[3] to arr[1]
        }
        return when {
            vpnActive -> interfaceStats()
            else -> (TrafficStats.getTotalRxBytes() to TrafficStats.getTotalTxBytes()).takeIf { it.first >= 0 }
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
        // Fall back to whole-device numbers so the UI still moves.
        return (TrafficStats.getTotalRxBytes() to TrafficStats.getTotalTxBytes())
            .takeIf { it.first >= 0 }
    }

    private fun sampleApps() {
        val snapshot = readUidSnapshot()
        val pm = context.packageManager
        val rows = snapshot.mapNotNull { (uid, pair) ->
            val base = baseline[uid] ?: return@mapNotNull null
            val drx = (pair.first - base.first).coerceAtLeast(0)
            val dtx = (pair.second - base.second).coerceAtLeast(0)
            if (drx + dtx <= 0) return@mapNotNull null
            val pkg = pm.getPackagesForUid(uid)?.firstOrNull() ?: return@mapNotNull null
            val label = runCatching { pm.getPackageInfo(pkg, 0).applicationInfo?.loadLabel(pm)?.toString() }
                .getOrNull() ?: pkg
            AppUsage(pkg, label, drx, dtx)
        }.sortedByDescending { it.rx + it.tx }.take(20)
        _apps.update { rows }
    }

    private fun readUidSnapshot(): Map<Int, Pair<Long, Long>> {
        val map = HashMap<Int, Pair<Long, Long>>()
        // Kernel exposes per-uid counters through /proc/uid_stat/<uid> on old
        // devices and through TrafficStats for known uids. Iterating installed
        // packages keeps the read bounded.
        runCatching {
            val pm = context.packageManager
            for (pkg in pm.getInstalledPackages(0)) {
                val app = pkg.applicationInfo ?: continue
                val rx = TrafficStats.getUidRxBytes(app.uid)
                val tx = TrafficStats.getUidTxBytes(app.uid)
                if (rx >= 0 || tx >= 0) map[app.uid] = (rx.coerceAtLeast(0) to tx.coerceAtLeast(0))
            }
        }
        return map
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

    private fun loadDays() {
        loadedDays = runCatching {
            if (!usageFile.exists()) emptyMap()
            else json.decodeFromString<UsageFile>(usageFile.readText()).entries
        }.getOrDefault(emptyMap())
        _days.update {
            loadedDays.entries
                .map { DayUsage(it.key, it.value.rx, it.value.tx) }
                .sortedByDescending { it.day }
                .take(60)
        }
    }

    fun saveDays() {
        if (loadedDays.isEmpty()) return
        runCatching { usageFile.writeText(json.encodeToString(UsageFile(loadedDays))) }
    }

    private fun todayKey(): String {
        val cal = java.util.Calendar.getInstance()
        return String.format(
            java.util.Locale.ROOT, "%04d-%02d-%02d",
            cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH) + 1, cal.get(java.util.Calendar.DAY_OF_MONTH),
        )
    }
}
