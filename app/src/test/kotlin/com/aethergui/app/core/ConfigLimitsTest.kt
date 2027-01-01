package com.aethergui.app.core

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Per-config expiry duration + volume limit: the pure verdicts the
 * editor, the list badge and ConnectionManager all share.
 */
class ConfigLimitsTest {

    private val now = 1_800_000_000_000L
    private val hour = ConfigLimits.HOUR_MS
    private val gb = ConfigLimits.GB_BYTES

    private fun profile(
        validityHours: Double = 0.0,
        volumeLimitBytes: Long = 0L,
        used: Long = 0L,
        startedAt: Long = 0L,
    ) = Profile(
        id = "p1",
        name = "test",
        validityHours = validityHours,
        volumeLimitBytes = volumeLimitBytes,
        limitUsedBytes = used,
        limitStartedAt = startedAt,
    )

    // -- defaults / unlimited -------------------------------------------------

    @Test
    fun defaultProfileIsUnlimited() {
        val p = Profile(id = "a", name = "a")
        assertFalse(ConfigLimits.hasLimit(p))
        assertNull(ConfigLimits.blockReason(p, now))
        assertNull(ConfigLimits.remainingMs(p, now))
        assertNull(ConfigLimits.remainingBytes(p))
        assertNull(ConfigLimits.expiresAt(p))
    }

    @Test
    fun oldProfileJsonDecodesAsUnlimited() {
        val json = Json { ignoreUnknownKeys = true }
        val decoded = json.decodeFromString<Profile>(
            """{"id":"old","name":"Old config","method":"vless"}""",
        )
        assertEquals(0.0, decoded.validityHours)
        assertEquals(0L, decoded.volumeLimitBytes)
        assertEquals(0L, decoded.limitUsedBytes)
        assertEquals(0L, decoded.limitStartedAt)
        assertFalse(ConfigLimits.hasLimit(decoded))
    }

    @Test
    fun limitFieldsRoundTripThroughJson() {
        val json = Json { ignoreUnknownKeys = true }
        val p = profile(validityHours = 24.0, volumeLimitBytes = 5 * gb, used = 123L, startedAt = now)
        val decoded = json.decodeFromString<Profile>(json.encodeToString(p))
        assertEquals(p.validityHours, decoded.validityHours)
        assertEquals(p.volumeLimitBytes, decoded.volumeLimitBytes)
        assertEquals(p.limitUsedBytes, decoded.limitUsedBytes)
        assertEquals(p.limitStartedAt, decoded.limitStartedAt)
    }

    // -- expiry ---------------------------------------------------------------

    @Test
    fun expiryBoundaryIsExact() {
        val p = profile(validityHours = 24.0, startedAt = now)
        assertEquals(now + 24 * hour, ConfigLimits.expiresAt(p))
        assertFalse(ConfigLimits.isExpired(p, now + 24 * hour - 1))
        assertTrue(ConfigLimits.isExpired(p, now + 24 * hour))
        assertEquals(
            ConfigLimits.BlockReason.EXPIRED,
            ConfigLimits.blockReason(p, now + 25 * hour),
        )
        assertEquals(hour, ConfigLimits.remainingMs(p, now + 23 * hour))
        assertEquals(0L, ConfigLimits.remainingMs(p, now + 30 * hour))
    }

    @Test
    fun fractionalHoursExpire() {
        val p = profile(validityHours = 0.5, startedAt = now)
        assertFalse(ConfigLimits.isExpired(p, now + 29 * 60_000L))
        assertTrue(ConfigLimits.isExpired(p, now + 30 * 60_000L))
    }

    @Test
    fun durationWithoutStartIsNotExpiredAndReadsFull() {
        // Hand-written/imported JSON can carry a duration with no
        // stamp: the clock has not started, nothing is spent.
        val p = profile(validityHours = 12.0, startedAt = 0L)
        assertFalse(ConfigLimits.isExpired(p, now))
        assertNull(ConfigLimits.blockReason(p, now))
        assertEquals(12 * hour, ConfigLimits.remainingMs(p, now))
    }

    // -- volume ---------------------------------------------------------------

    @Test
    fun volumeBoundaryIsExact() {
        val p = profile(volumeLimitBytes = 2 * gb, used = 2 * gb - 1)
        assertFalse(ConfigLimits.isVolumeExhausted(p))
        assertEquals(1L, ConfigLimits.remainingBytes(p))
        val spent = p.copy(limitUsedBytes = 2 * gb)
        assertTrue(ConfigLimits.isVolumeExhausted(spent))
        assertEquals(0L, ConfigLimits.remainingBytes(spent))
        assertEquals(
            ConfigLimits.BlockReason.VOLUME_EXHAUSTED,
            ConfigLimits.blockReason(spent, now),
        )
    }

    @Test
    fun liveUsedOverridesPersistedUsed() {
        // While connected the verdict judges persisted + session
        // rx+tx, so crossing the cap mid-session is caught even
        // before the next periodic persist lands.
        val p = profile(volumeLimitBytes = gb, used = gb / 2)
        assertNull(ConfigLimits.blockReason(p, now, usedBytes = gb - 1))
        assertEquals(
            ConfigLimits.BlockReason.VOLUME_EXHAUSTED,
            ConfigLimits.blockReason(p, now, usedBytes = gb),
        )
        assertEquals(0L, ConfigLimits.remainingBytes(p, usedBytes = gb + 5))
    }

    @Test
    fun expiredWinsOverExhausted() {
        val p = profile(
            validityHours = 1.0, startedAt = now - 2 * hour,
            volumeLimitBytes = gb, used = gb,
        )
        assertEquals(
            ConfigLimits.BlockReason.EXPIRED,
            ConfigLimits.blockReason(p, now),
        )
    }

    // -- session delta accounting ----------------------------------------------

    @Test
    fun sessionDeltaCountsForwardAndReset() {
        assertEquals(300L, ConfigLimits.sessionDelta(1_000L, 1_300L))
        assertEquals(0L, ConfigLimits.sessionDelta(1_000L, 1_000L))
        // Counter reset (fresh session): everything since is new.
        assertEquals(250L, ConfigLimits.sessionDelta(9_000L, 250L))
        assertEquals(0L, ConfigLimits.sessionDelta(9_000L, 0L))
    }

    @Test
    fun remainingPartsSplit() {
        assertEquals(
            Triple(2L, 3L, 4L),
            ConfigLimits.remainingParts((2 * 24 + 3) * hour + 4 * 60_000L),
        )
        assertEquals(Triple(0L, 0L, 0L), ConfigLimits.remainingParts(30_000L))
        assertEquals(Triple(0L, 0L, 0L), ConfigLimits.remainingParts(-5L))
    }

    // -- editor parsing ---------------------------------------------------------

    @Test
    fun parseBlankZeroAndInvalidAsUnlimited() {
        assertEquals(0.0, ConfigLimits.parseHours(""))
        assertEquals(0.0, ConfigLimits.parseHours("  "))
        assertEquals(0.0, ConfigLimits.parseHours("0"))
        assertEquals(0.0, ConfigLimits.parseHours("-3"))
        assertEquals(0.0, ConfigLimits.parseHours("abc"))
        assertEquals(0L, ConfigLimits.parseGbToBytes(""))
        assertEquals(0L, ConfigLimits.parseGbToBytes("0"))
        assertEquals(0L, ConfigLimits.parseGbToBytes("-1.5"))
        assertEquals(0L, ConfigLimits.parseGbToBytes("1.2.3"))
    }

    @Test
    fun parseDecimalsAndLocalizedDigits() {
        assertEquals(1.5, ConfigLimits.parseHours("1.5"))
        assertEquals(1.5, ConfigLimits.parseHours("1,5"))
        assertEquals(24.0, ConfigLimits.parseHours("۲۴"))
        assertEquals(2_500_000_000L, ConfigLimits.parseGbToBytes("2.5"))
        assertEquals(2_500_000_000L, ConfigLimits.parseGbToBytes("۲٫۵"))
        assertEquals(gb / 2, ConfigLimits.parseGbToBytes("0.5"))
        // Decimal GB: the typed 1 reads back as Format.bytes' "1 GB".
        assertEquals(1_000_000_000L, ConfigLimits.parseGbToBytes("1"))
    }

    @Test
    fun parseCapsAbsurdInput() {
        assertEquals(
            ConfigLimits.MAX_VALIDITY_HOURS,
            ConfigLimits.parseHours("999999999"),
        )
        assertEquals(
            (ConfigLimits.MAX_VOLUME_GB * gb).toLong(),
            ConfigLimits.parseGbToBytes("999999999"),
        )
    }

    @Test
    fun editorTextRoundTrips() {
        assertEquals("", ConfigLimits.formatHoursInput(0.0))
        assertEquals("", ConfigLimits.formatGbInput(0L))
        assertEquals("24", ConfigLimits.formatHoursInput(24.0))
        assertEquals("0.5", ConfigLimits.formatHoursInput(0.5))
        assertEquals("2.5", ConfigLimits.formatGbInput(2_500_000_000L))
        // An arbitrary stored byte count survives the editor text
        // exactly, so an untouched save is never a "change".
        val odd = 123_456_789L
        assertEquals(odd, ConfigLimits.parseGbToBytes(ConfigLimits.formatGbInput(odd)))
        assertEquals(
            0.1,
            ConfigLimits.parseHours(ConfigLimits.formatHoursInput(0.1)),
        )
    }

    // -- editor save semantics --------------------------------------------------

    @Test
    fun newProfileStartsClockAndZeroUsed() {
        val fields = ConfigLimits.applyEditorLimits(null, 24.0, 5 * gb, now)
        assertEquals(24.0, fields.validityHours)
        assertEquals(5 * gb, fields.volumeLimitBytes)
        assertEquals(0L, fields.limitUsedBytes)
        assertEquals(now, fields.limitStartedAt)
        val unlimited = ConfigLimits.applyEditorLimits(null, 0.0, 0L, now)
        assertEquals(0L, unlimited.limitStartedAt)
        assertEquals(0L, unlimited.limitUsedBytes)
    }

    @Test
    fun unchangedLimitsPreserveUsedAndClock() {
        val initial = profile(
            validityHours = 24.0, volumeLimitBytes = 5 * gb,
            used = 3 * gb, startedAt = now - 10 * hour,
        )
        val fields = ConfigLimits.applyEditorLimits(initial, 24.0, 5 * gb, now)
        assertEquals(3 * gb, fields.limitUsedBytes)
        assertEquals(now - 10 * hour, fields.limitStartedAt)
    }

    @Test
    fun changingVolumeResetsUsedButKeepsClock() {
        val initial = profile(
            validityHours = 24.0, volumeLimitBytes = 5 * gb,
            used = 5 * gb, startedAt = now - 10 * hour,
        )
        val fields = ConfigLimits.applyEditorLimits(initial, 24.0, 10 * gb, now)
        assertEquals(0L, fields.limitUsedBytes)
        assertEquals(now - 10 * hour, fields.limitStartedAt)
    }

    @Test
    fun changingValidityRestartsClockButKeepsUsed() {
        val initial = profile(
            validityHours = 24.0, volumeLimitBytes = 5 * gb,
            used = 3 * gb, startedAt = now - 30 * hour,
        )
        val fields = ConfigLimits.applyEditorLimits(initial, 48.0, 5 * gb, now)
        assertEquals(3 * gb, fields.limitUsedBytes)
        assertEquals(now, fields.limitStartedAt)
    }

    @Test
    fun addingLimitToUnlimitedStartsFresh() {
        val initial = profile()
        val fields = ConfigLimits.applyEditorLimits(initial, 12.0, gb, now)
        assertEquals(0L, fields.limitUsedBytes)
        assertEquals(now, fields.limitStartedAt)
    }

    @Test
    fun removingLimitsPreservesUsedAndStopsClock() {
        val initial = profile(
            validityHours = 24.0, volumeLimitBytes = 5 * gb,
            used = 3 * gb, startedAt = now - 10 * hour,
        )
        val fields = ConfigLimits.applyEditorLimits(initial, 0.0, 0L, now)
        assertEquals(0.0, fields.validityHours)
        assertEquals(0L, fields.volumeLimitBytes)
        assertEquals(3 * gb, fields.limitUsedBytes)
        assertEquals(0L, fields.limitStartedAt)
    }

    @Test
    fun unstampedDurationStartsClockOnSave() {
        val initial = profile(validityHours = 24.0, startedAt = 0L)
        val fields = ConfigLimits.applyEditorLimits(initial, 24.0, 0L, now)
        assertEquals(now, fields.limitStartedAt)
    }

    @Test
    fun freshAllowanceKeepsValuesResetsSpending() {
        val p = profile(
            validityHours = 24.0, volumeLimitBytes = 5 * gb,
            used = 5 * gb, startedAt = now - 30 * hour,
        )
        val fresh = ConfigLimits.freshAllowance(p, now)
        assertEquals(24.0, fresh.validityHours)
        assertEquals(5 * gb, fresh.volumeLimitBytes)
        assertEquals(0L, fresh.limitUsedBytes)
        assertEquals(now, fresh.limitStartedAt)
        assertNull(ConfigLimits.blockReason(fresh, now))
        val unlimited = ConfigLimits.freshAllowance(profile(), now)
        assertEquals(0L, unlimited.limitStartedAt)
    }
}
