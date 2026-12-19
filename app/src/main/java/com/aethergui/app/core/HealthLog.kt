package com.aethergui.app.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * v1.1.0, Feature: connection health monitoring.
 *
 * A tiny append-then-rewrite JSON-lines journal in the app's private storage
 * (filesDir/health_log.json - deliberately NOT Room, no new dependency):
 *
 *  - SESSION events: every connect/disconnect with a wall-clock stamp and,
 *    for a disconnect, the reason (the error banner's own words, or null
 *    for a clean stop);
 *  - PING buckets: the honest TCP round trips the health monitor already
 *    measures every check ([SocksProbe.connectRttMs] - the same number the
 *    home card and the notification show), aggregated per 5 minutes into
 *    min/avg/max so the journal stays a few KB even after a week.
 *
 * Everything lands through [recordPing]/[onConnected]/[onDisconnected],
 * serialized by one mutex on Dispatchers.IO; every write prunes entries
 * older than [RETENTION_MS] (7 days). The pure aggregation maths lives in
 * [compute] so it is unit-testable on the JVM (see HealthLogTest).
 */
object HealthLog {

    /** How long the journal keeps anything. */
    const val RETENTION_MS = 7L * 24 * 3_600_000L

    /** Aggregation window of one ping bucket. */
    const val BUCKET_MS = 5L * 60_000L

    private const val FILE_NAME = "health_log.json"

    /** One session boundary. [reason] is set on the "down" side only. */
    @Serializable
    data class Session(val at: Long, val up: Boolean, val reason: String? = null)

    /** One aggregated 5-minute ping bucket, stamped at its START time. */
    @Serializable
    data class Ping(val at: Long, val min: Long, val avg: Long, val max: Long)

    /** One hour cell of the timeline the health card and Pulse widget draw. */
    data class HourSlot(
        val startMs: Long,
        /** 0..1 - session minutes / hour minutes. */
        val uptime: Float,
        /** True when at least one ping bucket or session minute exists. */
        val hadSession: Boolean,
        /** Mean of the ping buckets that landed inside this hour, if any. */
        val ping: Long?,
    )

    /** The computed picture of a whole window. */
    data class HealthSnapshot(
        val windowHours: Int,
        /** Hourly, oldest first; exactly [windowHours] cells. */
        val slots: List<HourSlot>,
        /** Uptime fraction across the WHOLE window. */
        val uptimeFraction: Float,
        /** Disconnect events inside the window. */
        val drops: Int,
        /** Mean of all ping buckets inside the window, if any. */
        val avgPing: Long?,
        /** True when there is anything at all to show. */
        val hasData: Boolean,
    )

    // ------------------------------------------------------------------ state

    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()

    private var sessions: MutableList<Session> = mutableListOf()
    private var pings: MutableList<Ping> = mutableListOf()
    private var loaded = false

    /** The 5-minute bucket currently filling: stamp -> (min, sum, count, max). */
    private var openBucket: Pair<Long, LongArray>? = null

    private fun file(context: Context): File = File(context.filesDir, FILE_NAME)

    private suspend fun ensureLoaded(context: Context) {
        if (loaded) return
        mutex.withLock {
            if (loaded) return@withLock
            withContext(Dispatchers.IO) {
                val read = runCatching {
                    file(context).readLines().mapNotNull { line ->
                        when {
                            line.startsWith("{\"at\":") && line.contains("\"up\":") ->
                                runCatching { json.decodeFromString<Session>(line) }.getOrNull()?.let { 's' to it }
                            line.contains("\"avg\":") ->
                                runCatching { json.decodeFromString<Ping>(line) }.getOrNull()?.let { 'p' to it }
                            else -> null
                        }
                    }
                }.getOrDefault(emptyList())
                sessions = read.filter { it.first == 's' }.mapNotNull { it.second as? Session }.toMutableList()
                pings = read.filter { it.first == 'p' }.mapNotNull { it.second as? Ping }.toMutableList()
            }
            loaded = true
        }
    }

    private suspend fun persist(context: Context) {
        // v1.1.2 privacy: zero-trace mode keeps the session picture alive in
        // memory but never lets it reach the disk.
        if (PrivacySweep.zeroTrace()) return
        withContext(Dispatchers.IO) {
            runCatching {
                val sb = StringBuilder()
                sessions.forEach { sb.append(json.encodeToString(it)).append('\n') }
                pings.forEach { sb.append(json.encodeToString(it)).append('\n') }
                file(context).writeText(sb.toString())
            }
        }
    }

    /**
     * v1.1.2 privacy (PrivacySweep): drop every in-memory record so the
     * health cards go back to "nothing recorded" right after a wipe.
     */
    suspend fun clearMemory() {
        mutex.withLock {
            sessions.clear()
            pings.clear()
            openBucket = null
            loaded = true
        }
    }

    /** Drops everything older than the retention window. */
    private fun pruneLocked(nowMs: Long) {
        val floor = nowMs - RETENTION_MS
        sessions.removeAll { it.at < floor }
        pings.removeAll { it.at < floor }
    }

    // ------------------------------------------------------------------ hooks

    /** A connect landed: one "up" session event. */
    suspend fun onConnected(context: Context) {
        ensureLoaded(context)
        mutex.withLock {
            val now = now()
            sessions.add(Session(at = now, up = true))
            pruneLocked(now)
            persist(context)
        }
    }

    /** A disconnect landed: one "down" event, with the banner's reason if any. */
    suspend fun onDisconnected(context: Context, reason: String?) {
        ensureLoaded(context)
        mutex.withLock {
            val now = now()
            // Never write two downs in a row - a stray stop after an error
            // must not invent an extra drop.
            if (sessions.lastOrNull()?.up == true || sessions.isEmpty()) {
                sessions.add(Session(at = now, up = false, reason = reason?.take(200)))
            }
            flushBucketLocked(now)
            pruneLocked(now)
            persist(context)
        }
    }

    /** One honest TCP round trip; folded into the open 5-minute bucket. */
    suspend fun recordPing(context: Context, ms: Long) {
        if (ms <= 0) return
        ensureLoaded(context)
        mutex.withLock {
            val now = now()
            val stamp = now - now % BUCKET_MS
            val current = openBucket
            when {
                current == null -> openBucket = stamp to longArrayOf(ms, ms, 1, ms)
                current.first == stamp -> {
                    val b = current.second
                    b[0] = minOf(b[0], ms); b[1] += ms; b[2]++; b[3] = maxOf(b[3], ms)
                }
                else -> {
                    flushBucketLocked(now)
                    openBucket = stamp to longArrayOf(ms, ms, 1, ms)
                }
            }
            pruneLocked(now)
        }
    }

    /** Closes the open bucket into the journal (mutex already held). */
    private fun flushBucketLocked(nowMs: Long) {
        val current = openBucket ?: return
        openBucket = null
        val b = current.second
        if (b[2] <= 0) return
        pings.add(
            Ping(
                at = current.first,
                min = b[0],
                avg = Math.round(b[1].toDouble() / b[2]),
                max = b[3],
            ),
        )
        val floor = nowMs - RETENTION_MS
        pings.removeAll { it.at < floor }
    }

    /** Reads the journal and computes the picture of the last [windowHours]. */
    suspend fun snapshot(context: Context, windowHours: Int): HealthSnapshot {
        ensureLoaded(context)
        val now = now()
        val snapSessions: List<Session>
        val snapPings: List<Ping>
        mutex.withLock {
            flushBucketLocked(now)
            snapSessions = sessions.toList()
            snapPings = pings.toList()
        }
        return compute(snapSessions, snapPings, now, windowHours)
    }

    private fun now(): Long = System.currentTimeMillis()

    // -------------------------------------------------------------- the maths

    /**
     * Pure: the whole picture from the raw journal. Hours are aligned to the
     * wall clock (an hour cell starts on the hour), which is what a person
     * expects a "last 24 hours" timeline to mean.
     */
    fun compute(
        sessions: List<Session>,
        pings: List<Ping>,
        nowMs: Long,
        windowHours: Int,
    ): HealthSnapshot {
        val windowMs = windowHours * 3_600_000L
        val floor = nowMs - windowMs
        // Hour-aligned grid, oldest first.
        val hourLen = 3_600_000L
        val lastHourStart = nowMs - nowMs % hourLen
        val firstHourStart = lastHourStart - (windowHours - 1) * hourLen

        // Build session intervals [start, end) inside the window. An "up"
        // with no following "down" is honest about what we know: it is either
        // still running (end = now) or it was killed with the process - the
        // next "up" in the file proves it ended, so cap it there.
        data class Interval(val start: Long, val end: Long)
        val intervals = mutableListOf<Interval>()
        var openStart: Long? = null
        val ordered = sessions.sortedBy { it.at }
        ordered.forEach { s ->
            if (s.up) {
                if (openStart == null) openStart = s.at
            } else {
                openStart?.let { st ->
                    intervals.add(Interval(st, maxOf(s.at, st)))
                    openStart = null
                }
            }
        }
        openStart?.let { intervals.add(Interval(it, nowMs)) }

        val inWindow = intervals.filter { it.end > floor }

        // Uptime per hour cell.
        val slots = (0 until windowHours).map { i ->
            val cellStart = firstHourStart + i * hourLen
            val cellEnd = cellStart + hourLen
            val upMillis = inWindow.sumOf { iv ->
                val from = maxOf(iv.start, cellStart)
                val to = minOf(iv.end, cellEnd)
                (to - from).coerceAtLeast(0)
            }
            val bucketPings = pings.filter { it.at >= cellStart && it.at < cellEnd }
            HourSlot(
                startMs = cellStart,
                uptime = (upMillis.toFloat() / hourLen).coerceIn(0f, 1f),
                hadSession = upMillis > 0 || bucketPings.isNotEmpty(),
                ping = if (bucketPings.isEmpty()) {
                    null
                } else {
                    Math.round(bucketPings.sumOf { it.avg }.toDouble() / bucketPings.size)
                },
            )
        }

        // Whole-window metrics.
        val windowUptime = inWindow.sumOf { iv ->
            val from = maxOf(iv.start, floor)
            val to = minOf(iv.end, nowMs)
            (to - from).coerceAtLeast(0)
        }
        // v1.1.0: a "down" counts as a drop only when it CLOSED a real
        // session - a stray/phantom stop after an error must not invent an
        // extra outage.
        var dropCount = 0
        var openSession = false
        val dropMillis = mutableListOf<Long>()
        ordered.forEach { s ->
            if (s.up) {
                if (!openSession) openSession = true
            } else if (openSession) {
                dropCount++
                openSession = false
                dropMillis.add(s.at)
            }
        }
        val drops = dropMillis.count { it >= floor }
        val windowPings = pings.filter { it.at >= floor }
        val avgPing = if (windowPings.isEmpty()) {
            null
        } else {
            Math.round(windowPings.sumOf { it.avg }.toDouble() / windowPings.size)
        }
        return HealthSnapshot(
            windowHours = windowHours,
            slots = slots,
            uptimeFraction = (windowUptime.toFloat() / windowMs).coerceIn(0f, 1f),
            drops = drops,
            avgPing = avgPing,
            hasData = inWindow.isNotEmpty() || windowPings.isNotEmpty(),
        )
    }
}
