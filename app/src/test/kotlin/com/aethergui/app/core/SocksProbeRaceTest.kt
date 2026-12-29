package com.aethergui.app.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SocksProbeRaceTest {
    @Test fun raceReturnsOnFirstSuccessWithoutWaitingSlowTask() {
        val t0 = System.currentTimeMillis()
        val ok = SocksProbe.raceAny(5_000, listOf(
            { Thread.sleep(3_000); false },
            { true },
        ))
        assertTrue(ok)
        assertTrue(System.currentTimeMillis() - t0 < 1_500)
    }
    @Test fun raceFalseWhenAllFail() {
        assertFalse(SocksProbe.raceAny(1_000, listOf({ false }, { false })))
    }
}
