package com.aethergui.app.core

import kotlin.test.Test
import kotlin.test.assertEquals

class SpeedTestParallelTest {
    @Test
    fun aggregateRateUsesAllStreamsBytes() {
        assertEquals(4, SpeedTest.STREAMS)
        assertEquals(10_000_000.0, SpeedTest.aggregateBps(10_000_000, 1_000))
        assertEquals(0.0, SpeedTest.aggregateBps(10_000_000, 10))
        assertEquals(0.0, SpeedTest.aggregateBps(0, 1_000))
    }
}
