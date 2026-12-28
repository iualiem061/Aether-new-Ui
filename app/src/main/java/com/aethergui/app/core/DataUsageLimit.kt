package com.aethergui.app.core

import android.content.Context
import com.aethergui.app.service.NotificationHelper
import com.aethergui.app.util.Format

/**
 * The daily data limit: how much tunnel traffic (download + upload, the
 * real counters [StatsCollector] accumulates per calendar day) the person
 * allows before Aether warns them.
 *
 * Two thresholds, both honest readings of the same counters the home card
 * shows: WARNING at 80% of the cap, REACHED at 100%. The tunnel is never
 * cut - this is a warning the person asked for, not a kill switch - and
 * each threshold notifies at most once per day, so the one-second stats
 * sampler can call [checkAndNotify] on every tick without spamming the
 * shade. Lowering the cap into a higher level still warns (the level is
 * part of the dedupe key); re-typing a custom cap cannot re-notify.
 */
object DataUsageLimit {

    /** Fraction of the cap at which the early warning fires. */
    const val WARNING_FRACTION = 0.8

    /** 1 GB in the same 1024-based units [Format.bytes] displays. */
    private const val GB_BYTES = 1024L * 1024L * 1024L

    enum class Level { NONE, WARNING, REACHED }

    /** The cap in bytes, or null when no cap applies (OFF / UNLIMITED). */
    fun limitBytes(settings: Settings): Long? = when (settings.dailyDataLimitMode) {
        DailyDataLimitMode.OFF, DailyDataLimitMode.UNLIMITED -> null
        DailyDataLimitMode.FIVE_GB -> 5L * GB_BYTES
        DailyDataLimitMode.TEN_GB -> 10L * GB_BYTES
        DailyDataLimitMode.CUSTOM ->
            (settings.dailyDataLimitCustomGb.coerceIn(0.1, 1000.0) * GB_BYTES).toLong()
    }

    /** 0..1+ progress toward the cap; 0 when there is no cap. */
    fun fraction(usedBytes: Long, limitBytes: Long?): Float {
        if (limitBytes == null || limitBytes <= 0L) return 0f
        return (usedBytes.toDouble() / limitBytes.toDouble()).toFloat()
    }

    fun level(usedBytes: Long, limitBytes: Long?): Level {
        if (limitBytes == null || limitBytes <= 0L) return Level.NONE
        return when {
            usedBytes >= limitBytes -> Level.REACHED
            usedBytes >= (limitBytes * WARNING_FRACTION).toLong() -> Level.WARNING
            else -> Level.NONE
        }
    }

    /** Today's row out of the collector's history; a fresh day reads zero. */
    fun todayUsage(days: List<DayUsage>): DayUsage =
        days.firstOrNull { it.day == StatsCollector.todayKey() }
            ?: DayUsage(day = StatsCollector.todayKey())

    // Zero-trace dedupe lives only in memory: the mode's promise is that
    // nothing about activity is written to disk, warning bookkeeping
    // included. A restart may therefore warn once more - the honest cost.
    @Volatile
    private var memoryWarnedKeys: Set<String> = emptySet()

    /**
     * Fire the threshold notification when today's real usage crosses one.
     * Safe to call on every stats tick and every settings change: the
     * dedupe key (day + level) is remembered, in prefs normally and
     * in memory under zero-trace. Returns the level found, for callers
     * that also paint the in-app warning.
     */
    fun checkAndNotify(context: Context, settings: Settings, days: List<DayUsage>): Level {
        val limit = limitBytes(settings) ?: return Level.NONE
        val used = todayUsage(days).total
        val level = level(used, limit)
        if (level == Level.NONE) return level

        val key = "${StatsCollector.todayKey()}|${level.name}"
        val prefs = if (PrivacySweep.zeroTrace()) {
            null
        } else {
            context.getSharedPreferences("data_limit", Context.MODE_PRIVATE)
        }
        // A SET of day|level keys: WARNING -> REACHED -> WARNING (cap
        // edited back and forth) must not re-notify either threshold.
        val warned = if (prefs != null) {
            prefs.getStringSet("warned_keys", emptySet()) ?: emptySet()
        } else {
            memoryWarnedKeys
        }
        val alreadyWarned = key in warned
        if (alreadyWarned) return level

        // Remember BEFORE notifying: a notification that fails to post
        // (permission denied) must not retry every second all day. The
        // in-app warning on Home still shows regardless.
        if (prefs != null) {
            val todayPrefix = StatsCollector.todayKey() + "|"
            prefs.edit()
                .putStringSet("warned_keys", warned.filter { it.startsWith(todayPrefix) }.toSet() + key)
                .apply()
        } else {
            memoryWarnedKeys = memoryWarnedKeys + key
        }
        runCatching {
            NotificationHelper.dataLimitAlert(
                context = context,
                reached = level == Level.REACHED,
                usedText = Format.bytes(used),
                limitText = Format.bytes(limit),
                percent = (fraction(used, limit) * 100).toInt(),
            )
        }
        return level
    }
}
