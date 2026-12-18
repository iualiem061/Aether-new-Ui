package com.aethergui.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * v1.1.0: unit tests for the HealthLog aggregation maths - the pure
 * compute() the health card, the Pulse widget and the quality alert all
 * depend on. Wall-clock hours, honest uptime fractions, drop counting.
 */
class HealthLogTest {

    private val hour = 3_600_000L

    /** A clean 2-hour session that ended: those two hours fully green. */
    @Test
    fun fullUptimeHours() {
        val now = 12L * hour // 12:00 wall-clock aligned
        val sessions = listOf(
            HealthLog.Session(at = now - 2 * hour, up = true),
            HealthLog.Session(at = now, up = false, reason = null),
        )
        val snap = HealthLog.compute(sessions, emptyList(), now, 24)
        assertEquals(24, snap.slots.size)
        // 2 hours of uptime inside a 24-hour window.
        assertEquals(2f / 24f, snap.uptimeFraction, 0.001f)
        assertEquals(1, snap.drops)
        // The two hours the session covered are fully up.
        assertEquals(1f, snap.slots[21].uptime)
        assertEquals(1f, snap.slots[22].uptime)
        // The hour cell after the session ended has nothing.
        assertEquals(0f, snap.slots[23].uptime)
        // Older hours have no session at all.
        assertTrue(!snap.slots[0].hadSession)
    }

    /** An open session counts as up until "now" - honest about what we know. */
    @Test
    fun openSessionCountsToNow() {
        val now = 12L * hour
        val sessions = listOf(HealthLog.Session(at = now - hour / 2, up = true))
        val snap = HealthLog.compute(sessions, emptyList(), now, 24)
        // Half of the 11:00-12:00 hour had a session.
        assertEquals(0.5f, snap.slots[22].uptime)
        // The current (12:00+) hour cell just started: no session minutes yet.
        assertEquals(0f, snap.slots[23].uptime)
        // Whole-window uptime: 30 min out of 24 h.
        assertTrue(snap.uptimeFraction < 0.03f)
        assertEquals(0, snap.drops)
    }

    /** Two ups in a row must not create a phantom double session. */
    @Test
    fun doubleUpIsOneSession() {
        val now = 12L * hour
        val sessions = listOf(
            HealthLog.Session(at = now - 2 * hour, up = true),
            HealthLog.Session(at = now - hour, up = true),
            HealthLog.Session(at = now, up = false),
        )
        val snap = HealthLog.compute(sessions, emptyList(), now, 24)
        assertEquals(2f / 24f, snap.uptimeFraction, 0.001f)
    }

    /** Two downs in a row must not count a phantom drop. */
    @Test
    fun doubleDownIsOneDrop() {
        val now = 12L * hour
        val sessions = listOf(
            HealthLog.Session(at = now - 2 * hour, up = true),
            HealthLog.Session(at = now - hour, up = false, reason = "core died"),
            HealthLog.Session(at = now - hour / 2, up = false, reason = "again"),
        )
        val snap = HealthLog.compute(sessions, emptyList(), now, 24)
        assertEquals(1, snap.drops)
    }

    /** The 24-cell grid is hour-aligned, oldest first, newest at the right. */
    @Test
    fun gridIsHourAligned() {
        val now = 12L * hour
        val snap = HealthLog.compute(emptyList(), emptyList(), now, 24)
        assertEquals(24, snap.slots.size)
        assertEquals(now, snap.slots.last().startMs)
        assertEquals(snap.slots.last().startMs - 23 * hour, snap.slots.first().startMs)
    }

    /** The 7-day window keeps the same maths across 168 cells. */
    @Test
    fun weekWindow() {
        val now = 12L * hour
        val snap = HealthLog.compute(emptyList(), emptyList(), now, 168)
        assertEquals(168, snap.slots.size)
        assertTrue(!snap.hasData)
    }

    /** Ping buckets land in their hour cell and the window mean is honest. */
    @Test
    fun pingAggregation() {
        val now = 12L * hour
        val pings = listOf(
            HealthLog.Ping(at = now - 2 * hour, min = 90, avg = 100, max = 130),
            HealthLog.Ping(at = now - 2 * hour + 60_000, min = 80, avg = 120, max = 200),
            HealthLog.Ping(at = now - hour, min = 60, avg = 60, max = 60),
        )
        val snap = HealthLog.compute(emptyList(), pings, now, 24)
        // The 10:00-11:00 cell (slot 21) holds the first two buckets.
        val cell = snap.slots[21]
        assertEquals(110L, cell.ping)
        assertTrue(cell.hadSession)
        // The 11:00-12:00 cell holds the 60 ms one.
        assertEquals(60L, snap.slots[22].ping)
        assertEquals(93L, snap.avgPing)
    }

    /** No data at all: empty picture, null ping, no fake numbers. */
    @Test
    fun emptyJournal() {
        val snap = HealthLog.compute(emptyList(), emptyList(), 12L * hour, 24)
        assertTrue(!snap.hasData)
        assertNull(snap.avgPing)
        assertEquals(0, snap.drops)
    }

    /** A ping-only history (session boundary lost to a process kill) still shows. */
    @Test
    fun pingOnlyHasData() {
        val now = 12L * hour
        val pings = listOf(HealthLog.Ping(at = now - hour, 90, 90, 90))
        val snap = HealthLog.compute(emptyList(), pings, now, 24)
        assertTrue(snap.hasData)
        assertNotNull(snap.avgPing)
    }
}
