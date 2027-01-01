package com.aethergui.app.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.abs

/**
 * Per-config expiry duration + volume limit: the pure decisions behind
 * the editor fields, the config-list remaining badge and
 * [ConnectionManager]'s enforcement. No Android types - unit-tested
 * directly (ConfigLimitsTest).
 *
 * Semantics, deliberately simple and predictable:
 *  - Both limits are opt-in per config. Blank / 0 in the editor means
 *    unlimited, and every profile written before limits existed
 *    decodes as unlimited (the [Profile] fields are defaulted).
 *  - The validity clock starts when the limit is SET in the editor
 *    ([Profile.limitStartedAt]), not at first connect, so a config
 *    created for 24 hours is expired 24 hours later whether it was
 *    used or not. A profile that carries a duration but no start
 *    (hand-written / imported JSON) is not expired: enforcement
 *    stamps the start at its first connect instead of guessing an age.
 *  - Volume counts download + upload together, the same rx+tx the
 *    session stats report, accumulated into
 *    [Profile.limitUsedBytes] across sessions.
 *  - Editing a config preserves the spent bytes and the running
 *    clock. Changing the VOLUME limit starts a fresh volume
 *    allowance (used = 0); changing the VALIDITY duration restarts
 *    its clock from the save moment. Each limit renews on its own -
 *    touching one never silently renews the other.
 *  - GB is the decimal gigabyte (1 GB = 1,000,000,000 bytes), the
 *    same unit [com.aethergui.app.util.Format.bytes] displays, so a
 *    typed "1" reads back as exactly "1 GB" remaining.
 */
object ConfigLimits {

    /** 1 GB in the decimal units the editor field and Format.bytes use. */
    const val GB_BYTES: Long = 1_000_000_000L

    const val HOUR_MS: Long = 3_600_000L

    /** Sanity caps for typed input: ~10 years, ~1 PB. */
    const val MAX_VALIDITY_HOURS: Double = 87_600.0
    const val MAX_VOLUME_GB: Double = 1_000_000.0

    /** Why a config may not connect (or must disconnect now). */
    enum class BlockReason { EXPIRED, VOLUME_EXHAUSTED }

    /** The four limit fields of a profile, as one editor-save verdict. */
    data class LimitFields(
        val validityHours: Double,
        val volumeLimitBytes: Long,
        val limitUsedBytes: Long,
        val limitStartedAt: Long,
    )

    fun hasLimit(profile: Profile): Boolean =
        profile.validityHours > 0.0 || profile.volumeLimitBytes > 0L

    /** Epoch ms the validity runs out, or null when no clock is running. */
    fun expiresAt(profile: Profile): Long? {
        if (profile.validityHours <= 0.0 || profile.limitStartedAt <= 0L) return null
        return profile.limitStartedAt +
            (profile.validityHours * HOUR_MS).toLong()
    }

    fun isExpired(profile: Profile, nowMs: Long): Boolean =
        expiresAt(profile)?.let { nowMs >= it } ?: false

    /**
     * Milliseconds of validity left; null when unlimited. A duration
     * with no start stamp yet reads as its full length - the clock
     * has not started, so nothing has been spent.
     */
    fun remainingMs(profile: Profile, nowMs: Long): Long? {
        if (profile.validityHours <= 0.0) return null
        val expiry = expiresAt(profile)
            ?: return (profile.validityHours * HOUR_MS).toLong()
        return (expiry - nowMs).coerceAtLeast(0L)
    }

    fun isVolumeExhausted(
        profile: Profile,
        usedBytes: Long = profile.limitUsedBytes,
    ): Boolean =
        profile.volumeLimitBytes > 0L && usedBytes >= profile.volumeLimitBytes

    /** Bytes of volume left; null when unlimited, never negative. */
    fun remainingBytes(
        profile: Profile,
        usedBytes: Long = profile.limitUsedBytes,
    ): Long? {
        if (profile.volumeLimitBytes <= 0L) return null
        return (profile.volumeLimitBytes - usedBytes.coerceAtLeast(0L))
            .coerceAtLeast(0L)
    }

    /**
     * The one enforcement verdict: expired first (the clock is the
     * harder wall), then volume. [usedBytes] lets the live session
     * judge on its in-memory total (persisted used + this session's
     * rx+tx) instead of the last persisted value.
     */
    fun blockReason(
        profile: Profile,
        nowMs: Long,
        usedBytes: Long = profile.limitUsedBytes,
    ): BlockReason? = when {
        isExpired(profile, nowMs) -> BlockReason.EXPIRED
        isVolumeExhausted(profile, usedBytes) -> BlockReason.VOLUME_EXHAUSTED
        else -> null
    }

    /**
     * Bytes added between two readings of the session counters
     * (stats.session rx+tx). The counters restart from zero on every
     * fresh session and keep running across a mid-session profile
     * switch, so enforcement tracks deltas, never absolutes: a
     * reading lower than the previous one is a counter reset, and
     * everything counted since the reset is new traffic.
     */
    fun sessionDelta(previousSessionBytes: Long, sessionBytes: Long): Long =
        if (sessionBytes >= previousSessionBytes) {
            sessionBytes - previousSessionBytes
        } else {
            sessionBytes.coerceAtLeast(0L)
        }

    /** (days, hours, minutes) of a remaining duration, for the badge. */
    fun remainingParts(remainingMs: Long): Triple<Long, Long, Long> {
        val totalMinutes = (remainingMs.coerceAtLeast(0L) / 60_000L)
        return Triple(
            totalMinutes / (24L * 60L),
            (totalMinutes / 60L) % 24L,
            totalMinutes % 60L,
        )
    }

    // -- Editor input --------------------------------------------------------

    /** Persian/Arabic-Indic digits and decimal marks -> ASCII, so a
     *  value typed on a FA/AR keyboard parses like an English one. */
    private fun normalizeNumeric(text: String): String = buildString {
        for (c in text.trim()) {
            append(
                when (c) {
                    in '۰'..'۹' -> '0' + (c - '۰')
                    in '٠'..'٩' -> '0' + (c - '٠')
                    ',', '٫' -> '.'
                    else -> c
                },
            )
        }
    }

    /** Editor validity text -> hours. Blank, invalid or <= 0 = unlimited. */
    fun parseHours(text: String): Double {
        val value = normalizeNumeric(text).toDoubleOrNull() ?: return 0.0
        if (value.isNaN() || value.isInfinite() || value <= 0.0) return 0.0
        return value.coerceAtMost(MAX_VALIDITY_HOURS)
    }

    /** Editor volume text -> bytes. Blank, invalid or <= 0 = unlimited. */
    fun parseGbToBytes(text: String): Long {
        val normalized = normalizeNumeric(text)
        val gb = runCatching { BigDecimal(normalized) }.getOrNull()
            ?: return 0L
        if (gb.signum() <= 0) return 0L
        val capped = gb.min(BigDecimal.valueOf(MAX_VOLUME_GB))
        return capped.multiply(BigDecimal.valueOf(GB_BYTES))
            .setScale(0, RoundingMode.HALF_UP)
            .toLong()
    }

    /** Hours -> editor text; blank when unlimited. Round-trips through
     *  [parseHours] so an untouched field never reads as "changed". */
    fun formatHoursInput(hours: Double): String {
        if (hours <= 0.0 || hours.isNaN() || hours.isInfinite()) return ""
        return trimDecimal(String.format(Locale.US, "%.6f", hours))
    }

    /** Bytes -> editor GB text; blank when unlimited. Nine decimals
     *  keep any stored byte count round-tripping exactly through
     *  [parseGbToBytes], so saving an untouched editor can never
     *  reset the spent bytes by accident. */
    fun formatGbInput(bytes: Long): String {
        if (bytes <= 0L) return ""
        return trimDecimal(
            String.format(Locale.US, "%.9f", bytes.toDouble() / GB_BYTES),
        )
    }

    private fun trimDecimal(text: String): String =
        text.trimEnd('0').trimEnd('.')

    /**
     * The editor-save verdict for the limit fields. [initial] is the
     * stored profile being edited (null = brand new). Unchanged
     * limits preserve the spent bytes and the running clock exactly;
     * a changed validity restarts its clock at [nowMs]; a changed
     * (positive) volume resets the spent bytes to zero. Removing a
     * limit (back to blank/0) preserves the spent bytes - re-adding
     * a volume later is itself a change and resets them then.
     */
    fun applyEditorLimits(
        initial: Profile?,
        validityHours: Double,
        volumeLimitBytes: Long,
        nowMs: Long,
    ): LimitFields {
        val hours = if (validityHours.isNaN() || validityHours.isInfinite() ||
            validityHours <= 0.0
        ) {
            0.0
        } else {
            validityHours.coerceAtMost(MAX_VALIDITY_HOURS)
        }
        val volume = volumeLimitBytes.coerceAtLeast(0L)
        val validityChanged = initial == null ||
            abs(hours - initial.validityHours) > 1e-9
        val volumeChanged = initial == null ||
            volume != initial.volumeLimitBytes
        return LimitFields(
            validityHours = hours,
            volumeLimitBytes = volume,
            limitUsedBytes = when {
                initial == null -> 0L
                volumeChanged && volume > 0L -> 0L
                else -> initial.limitUsedBytes.coerceAtLeast(0L)
            },
            limitStartedAt = when {
                hours <= 0.0 -> 0L
                validityChanged || initial == null ||
                    initial.limitStartedAt <= 0L -> nowMs
                else -> initial.limitStartedAt
            },
        )
    }

    /**
     * A copy starting a fresh allowance: duplicate and import keep
     * the limit values but never inherit another config's spent
     * bytes or half-run clock.
     */
    fun freshAllowance(profile: Profile, nowMs: Long): Profile =
        profile.copy(
            limitUsedBytes = 0L,
            limitStartedAt = if (profile.validityHours > 0.0) nowMs else 0L,
        )
}
