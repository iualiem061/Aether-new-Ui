package com.aethergui.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceEngineTest {
    @Test fun rankingUsesLatencyJitterSuccessThroughputBattery() {
        val now = 10_000_000L
        val good = PerformanceEngine.RouteSample(
            successes = 20, failures = 1, ewmaLatencyMs = 180,
            ewmaJitterMs = 20, ewmaThroughputBps = 40_000_000,
            ewmaBatteryPctPerHour = 4.0, lastSuccessAtMs = now,
        )
        val bad = good.copy(
            successes = 5, failures = 10, consecutiveFailures = 2,
            ewmaLatencyMs = 700, ewmaJitterMs = 250,
            ewmaThroughputBps = 2_000_000, ewmaBatteryPctPerHour = 12.0,
        )
        assertTrue(PerformanceEngine.routeScore(good, now) <
            PerformanceEngine.routeScore(bad, now))
    }

    @Test fun adaptiveHealthRelaxesOnlyWithFlowingTraffic() {
        val relaxed = PerformanceEngine.healthPlan(true, 0, 200, 400, 5, false)
        assertEquals(PerformanceEngine.HealthCadence.RELAXED, relaxed.cadence)
        assertTrue(relaxed.maxTrafficSkips > 0)
        val idle = PerformanceEngine.healthPlan(false, 0, 200, 400, 5, false)
        assertEquals(0, idle.maxTrafficSkips)
        val urgent = PerformanceEngine.healthPlan(true, 1, 200, 400, 5, false)
        assertEquals(PerformanceEngine.HealthCadence.URGENT, urgent.cadence)
        assertTrue(urgent.intervalMultiplier < 1.0)
    }

    @Test fun perNetworkMemoryKeepsMultipleRoutesAndSamples() {
        var records = emptyMap<String, NetworkRouteMemory.Record>()
        records = NetworkRouteMemoryLogic.recordSuccess(
            records, "net", "profile:a", "a", Method.MASQUE, "US", 200, 1000,
        )
        records = NetworkRouteMemoryLogic.recordSuccess(
            records, "net", "profile:b", "b", Method.GOOL, "US", 300, 2000,
        )
        records = NetworkRouteMemoryLogic.recordSample(
            records, "net", "profile:a", 180, 15, 30_000_000, 5.0, 3000,
        )
        val routes = records.getValue("net").routes
        assertEquals(setOf("profile:a", "profile:b"), routes.keys)
        assertEquals(15L, routes.getValue("profile:a").ewmaJitterMs)
        assertEquals(30_000_000L, routes.getValue("profile:a").ewmaThroughputBps)
    }

    @Test fun raceWaveCapsAndDedupesIdentity() {
        fun candidate(id: String, method: Method) = BestConnectionPlanner.Candidate(
            targetKey = "profile:$id", kind = BestConnectionPlanner.TargetKind.PROFILE,
            profile = Profile(id = id, name = id, method = method),
            evidence = BestConnectionPlanner.Evidence.MEMORY_TRAFFIC_PROVEN,
            measuredMs = 100, measuredAtMs = 1, attemptTimeoutMs = 1000,
        )
        val wave = PerformanceEngine.raceWave(listOf(
            candidate("a", Method.MASQUE), candidate("a", Method.GOOL),
            candidate("b", Method.WG), candidate("c", Method.VLESS),
            candidate("d", Method.TOR_ONLY), candidate("e", Method.MIM),
        ))
        assertEquals(listOf("a", "b", "c"), wave.map { it.profile.id })
        assertEquals("b", PerformanceEngine.readyBackup(wave, "profile:a", "a")?.profile?.id)
    }
}
