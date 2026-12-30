package com.aethergui.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unified one-tap planner: only measured evidence enters the chain,
 * traffic proof outranks TCP reachability, and nothing measured
 * means an explicit empty plan - never a guessed highlight.
 */
class BestConnectionPlannerTest {

    private val now = 1_800_000_000_000L

    private fun aether(id: String = "aether", method: Method = Method.MASQUE) =
        Profile(id = id, name = id, method = method)

    private fun xray(id: String, name: String = id) = Profile(
        id = id,
        name = name,
        method = Method.VLESS,
        xrayAddress = "server.example.com",
        xrayPort = 443,
        xrayId = "11111111-1111-1111-1111-111111111111",
        xraySni = "server.example.com",
    )

    private fun route(
        method: String = "MASQUE",
        exit: String = "DE",
        ms: Long = 900,
        exitCountry: String = "DE",
        ok: Boolean = true,
        at: Long = now - 60_000,
    ) = Availability.Entry(method, exit, ok, ms, exitCountry, at)

    private fun health(
        id: String,
        ms: Long?,
        state: ProfileTester.HealthState = ProfileTester.HealthState.OK,
        at: Long = now - 60_000,
    ) = ProfileTester.ProfileHealth(id, ms, state.name, at, ProfileTester.ProbeRoute.DIRECT.name)

    private fun plan(
        profiles: List<Profile>,
        routes: Map<String, Availability.Entry> = emptyMap(),
        health: Map<String, ProfileTester.ProfileHealth> = emptyMap(),
        remembered: BestConnectionPlanner.RememberedEvidence? = null,
        activeId: String? = null,
        exclude: Set<String> = emptySet(),
    ) = BestConnectionPlanner.plan(
        BestConnectionPlanner.Inputs(
            profiles = profiles,
            routes = routes,
            health = health,
            activeProfileId = activeId,
            remembered = remembered,
            nowMs = now,
            excludeTargetKeys = exclude,
        ),
    )

    @Test
    fun noEvidenceMeansNoHighlightAndNoGuess() {
        val plan = plan(listOf(aether(), xray("x1")))
        assertTrue(plan.candidates.isEmpty())
        assertFalse(plan.highlightable)
        assertNull(plan.best)
        assertEquals(
            BestConnectionPlanner.EmptyReason.NO_MEASURED_EVIDENCE,
            plan.emptyReason,
        )
    }

    @Test
    fun staleAndFailedEvidenceIsExcluded() {
        val plan = plan(
            profiles = listOf(aether(), xray("x1")),
            routes = mapOf(
                "MASQUE|DE" to route(at = now - ProvenRoutes.PROVEN_TTL_MS - 1),
            ),
            health = mapOf(
                "x1" to health(
                    "x1", 40,
                    at = now - ProfileTester.STALE_AFTER_MS - 1,
                ),
            ),
        )
        assertTrue(plan.candidates.isEmpty())
        assertEquals(
            BestConnectionPlanner.EmptyReason.ALL_EVIDENCE_STALE_OR_FAILED,
            plan.emptyReason,
        )
    }

    @Test
    fun trafficProvenRouteOutranksFasterTcpDial() {
        // A 40 ms TCP handshake proves reachability only; the 900 ms
        // route really carried traffic. The route is best, the config
        // is the failover behind it - never the reverse.
        val plan = plan(
            profiles = listOf(aether(), xray("x1")),
            routes = mapOf("MASQUE|DE" to route(ms = 900)),
            health = mapOf("x1" to health("x1", 40)),
            activeId = "aether",
        )
        assertEquals(
            listOf("route:MASQUE|DE", "profile:x1"),
            plan.candidates.map { it.targetKey },
        )
        assertEquals(
            BestConnectionPlanner.Evidence.ROUTE_TRAFFIC_PROVEN,
            plan.best?.evidence,
        )
        assertEquals(
            BestConnectionPlanner.Evidence.CONFIG_TCP_MEASURED,
            plan.candidates[1].evidence,
        )
    }

    @Test
    fun wrongCountryRouteIsNotProven() {
        val plan = plan(
            profiles = listOf(aether(), xray("x1")),
            routes = mapOf("GOOL|NL" to route("GOOL", "NL", 300, "DE")),
            health = mapOf("x1" to health("x1", 120)),
        )
        assertEquals(listOf("profile:x1"), plan.candidates.map { it.targetKey })
    }

    @Test
    fun routeAppliesOntoAetherBaseWithoutMutatingIt() {
        val base = aether()
        val plan = plan(
            profiles = listOf(base),
            routes = mapOf("MASQUE|DE" to route()),
            activeId = "aether",
        )
        val candidate = plan.best!!
        assertEquals("DE", candidate.profile.handshakeVia)
        assertTrue(candidate.requiresProfileUpsert)
        assertEquals("", base.handshakeVia)
        assertEquals("DE", candidate.exitCountry)
    }

    @Test
    fun provenRouteWithoutAetherBaseIsHonestlyUnlaunchable() {
        // Applying MASQUE|DE onto the only (Xray) profile would
        // silently rewrite the user's server config.
        val plan = plan(
            profiles = listOf(xray("x1")),
            routes = mapOf("MASQUE|DE" to route()),
        )
        assertTrue(plan.candidates.isEmpty())
        assertEquals(
            BestConnectionPlanner.EmptyReason.NO_AETHER_BASE_PROFILE,
            plan.emptyReason,
        )
    }

    @Test
    fun rememberedOnThisNetworkWinsOverRouteAndTcp() {
        val remembered = BestConnectionPlanner.RememberedEvidence(
            targetKey = "profile:x1",
            profileId = "x1",
            method = Method.VLESS,
            successes = 3,
            consecutiveFailures = 0,
            lastSuccessAtMs = now - 3_600_000,
            ewmaLatencyMs = 210,
        )
        val plan = plan(
            profiles = listOf(aether(), xray("x1")),
            routes = mapOf("MASQUE|DE" to route(ms = 500)),
            health = mapOf("x1" to health("x1", 40)),
            remembered = remembered,
        )
        assertEquals("profile:x1", plan.best?.targetKey)
        assertEquals(
            BestConnectionPlanner.Evidence.MEMORY_TRAFFIC_PROVEN,
            plan.best?.evidence,
        )
        assertEquals(210, plan.best?.measuredMs)
        // The same config does not reappear as a TCP candidate.
        assertEquals(
            1,
            plan.candidates.count { it.profile.id == "x1" },
        )
    }

    @Test
    fun rememberedFailureOrStalenessDemotesMemory() {
        val base = BestConnectionPlanner.RememberedEvidence(
            targetKey = "profile:x1",
            profileId = "x1",
            method = Method.VLESS,
            successes = 3,
            consecutiveFailures = 1,
            lastSuccessAtMs = now - 3_600_000,
            ewmaLatencyMs = 210,
        )
        val routes = mapOf("MASQUE|DE" to route(ms = 500))
        val failed = plan(listOf(aether(), xray("x1")), routes, remembered = base)
        assertEquals("route:MASQUE|DE", failed.best?.targetKey)

        val stale = plan(
            listOf(aether(), xray("x1")),
            routes,
            remembered = base.copy(
                consecutiveFailures = 0,
                lastSuccessAtMs = now - BestConnectionPlanner.MEMORY_TTL_MS - 1,
            ),
        )
        assertEquals("route:MASQUE|DE", stale.best?.targetKey)

        // The profile was edited to another method since the proof.
        val edited = plan(
            listOf(aether(), xray("x1").copy(method = Method.TROJAN)),
            routes,
            remembered = base.copy(consecutiveFailures = 0),
        )
        assertEquals("route:MASQUE|DE", edited.best?.targetKey)
    }

    @Test
    fun fastestFreshConfigWinsWithinTcpTier() {
        val plan = plan(
            profiles = listOf(xray("slow"), xray("fast"), xray("dead"), xray("stale")),
            health = mapOf(
                "slow" to health("slow", 280, ProfileTester.HealthState.SLOW),
                "fast" to health("fast", 60),
                // DEAD is no-answer only: no number, never ranked.
                "dead" to health("dead", null, ProfileTester.HealthState.DEAD),
                "stale" to health(
                    "stale", 20,
                    at = now - ProfileTester.STALE_AFTER_MS - 1,
                ),
            ),
        )
        assertEquals(
            listOf("profile:fast", "profile:slow"),
            plan.candidates.map { it.targetKey },
        )
    }

    @Test
    fun incompleteConfigNeverEntersChain() {
        val broken = xray("broken").copy(xrayId = "")
        val plan = plan(
            profiles = listOf(broken),
            health = mapOf("broken" to health("broken", 30)),
        )
        assertTrue(plan.candidates.isEmpty())
    }

    @Test
    fun duplicateLaunchSignatureIsTriedOnce() {
        // The remembered profile already IS the applied MASQUE|DE
        // route; the route evidence must not burn a second attempt
        // on the identical launch.
        val base = aether().copy(handshakeVia = "DE")
        val remembered = BestConnectionPlanner.RememberedEvidence(
            targetKey = "route:MASQUE|DE",
            profileId = "aether",
            method = Method.MASQUE,
            successes = 2,
            consecutiveFailures = 0,
            lastSuccessAtMs = now - 60_000,
            ewmaLatencyMs = 800,
        )
        val plan = plan(
            profiles = listOf(base),
            routes = mapOf("MASQUE|DE" to route()),
            remembered = remembered,
            activeId = "aether",
        )
        assertEquals(1, plan.candidates.size)
        assertEquals(
            BestConnectionPlanner.Evidence.MEMORY_TRAFFIC_PROVEN,
            plan.best?.evidence,
        )
    }

    @Test
    fun chainCapsRoutesAndKeepsConfigSlot() {
        val routes = listOf("DE", "NL", "GB", "FI", "US").associate { exit ->
            val method = if (exit == "DE") "MASQUE" else "GOOL"
            "$method|$exit" to route(method, exit, ms = 500, exitCountry = exit)
        }
        val plan = plan(
            profiles = listOf(aether(), xray("x1")),
            routes = routes,
            health = mapOf("x1" to health("x1", 90)),
        )
        assertTrue(plan.candidates.size <= BestConnectionPlanner.MAX_CANDIDATES)
        assertTrue(
            plan.candidates.count {
                it.kind == BestConnectionPlanner.TargetKind.AETHER_ROUTE
            } <= BestConnectionPlanner.MAX_ROUTE_CANDIDATES,
        )
        assertTrue(plan.candidates.any { it.targetKey == "profile:x1" })
    }

    @Test
    fun excludedTargetsAreLeftOut() {
        val plan = plan(
            profiles = listOf(aether(), xray("x1")),
            routes = mapOf("MASQUE|DE" to route()),
            health = mapOf("x1" to health("x1", 40)),
            exclude = setOf("route:MASQUE|DE"),
        )
        assertEquals(listOf("profile:x1"), plan.candidates.map { it.targetKey })
    }

    @Test
    fun attemptTimeoutsFollowMethodFamily() {
        assertEquals(60_000, BestConnectionPlanner.attemptTimeoutMs(xray("x")))
        assertEquals(120_000, BestConnectionPlanner.attemptTimeoutMs(aether()))
        assertEquals(
            240_000,
            BestConnectionPlanner.attemptTimeoutMs(
                aether(method = Method.PSIPHON_ONLY),
            ),
        )
    }
}
