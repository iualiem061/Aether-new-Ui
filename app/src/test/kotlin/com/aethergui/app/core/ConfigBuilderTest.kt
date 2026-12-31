package com.aethergui.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Config builder honesty gate: candidate generation (proven routes
 * first, only the 13 existing methods, country steering per method)
 * and the two-trace pass verdict (wrong country / home exit /
 * unstable never pass). Pure logic - the real tunnel probe itself
 * is exercised on device, never faked here.
 */
class ConfigBuilderTest {

    private val now = 1_800_000_000_000L

    private fun entry(
        method: String = "GOOL",
        exit: String = "NL",
        ok: Boolean = true,
        ms: Long = 900,
        exitCountry: String = "NL",
        at: Long = now - 60_000,
    ) = Availability.Entry(method, exit, ok, ms, exitCountry, at)

    private fun routes(vararg entries: Availability.Entry) =
        entries.associateBy { Availability.key(it.method, it.exit) }

    // ------------------------------------------------------ auto ladder --

    @Test
    fun autoLeadsWithGoolChatgptUsWhenNothingIsProven() {
        val candidates = ConfigBuilder.autoCandidates("", emptyMap(), now)
        val first = candidates.first()
        assertEquals(Method.GOOL, first.profile.method)
        assertEquals("chatgpt.com", first.profile.sni)
        assertEquals("US", first.expectedCountry)
        assertEquals("US", first.profile.nat64)
        assertTrue(first.requireForeign)
    }

    @Test
    fun autoOnlyBuildsExistingSelfProvisioningMethods() {
        val candidates = ConfigBuilder.autoCandidates("", emptyMap(), now)
        assertTrue(candidates.isNotEmpty())
        assertTrue(candidates.size <= ConfigBuilder.MAX_AUTO_CANDIDATES)
        // The Xray family needs a real server the builder must not
        // invent; Tor/Psiphon-in-tunnel stay manual (auxiliary exit).
        assertTrue(candidates.none { it.profile.method.xrayFamily })
        assertTrue(candidates.none { it.profile.method == Method.TOR })
        assertTrue(candidates.none { it.profile.method == Method.PSIPHON })
        // No duplicates.
        val keys = candidates.map {
            "${it.profile.method}|${it.expectedCountry}|${it.profile.sni}|${it.profile.h2}"
        }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun provenPinnedRouteLeadsTheLadder() {
        val candidates = ConfigBuilder.autoCandidates(
            "",
            routes(entry(method = "MASQUE", exit = "DE", exitCountry = "DE", ms = 500)),
            now,
        )
        val first = candidates.first()
        assertEquals(Method.MASQUE, first.profile.method)
        assertEquals("DE", first.expectedCountry)
        // Steering mirrors the proven route: handshake helper, not
        // a bare exit-loc the core could never satisfy.
        assertEquals("DE", first.profile.handshakeVia)
    }

    @Test
    fun staleOrWrongCountryVerdictsNeverLead() {
        val candidates = ConfigBuilder.autoCandidates(
            "",
            routes(
                entry(
                    method = "GOOL", exit = "GB", exitCountry = "DE", ms = 100,
                ),
                entry(
                    method = "MIM", exit = "DE", exitCountry = "DE", ms = 100,
                    at = now - ProvenRoutes.PROVEN_TTL_MS - 1,
                ),
            ),
            now,
        )
        // Neither verdict is proven, so the curated ladder leads.
        assertEquals(Method.GOOL, candidates.first().profile.method)
        assertEquals("US", candidates.first().expectedCountry)
    }

    @Test
    fun pinnedCountryOnlyOffersMethodsThatReachIt() {
        val us = ConfigBuilder.autoCandidates("US", emptyMap(), now)
        assertTrue(us.isNotEmpty())
        assertTrue(us.all { it.expectedCountry == "US" })
        assertTrue(us.all { "US" in Countries.exitChoices(it.profile.method) })
        assertEquals(Method.GOOL, us.first().profile.method)
        assertEquals("US", us.first().profile.nat64)

        val de = ConfigBuilder.autoCandidates("DE", emptyMap(), now)
        assertTrue(de.all { it.expectedCountry == "DE" })
        assertTrue(de.any { it.profile.method == Method.MASQUE })
        assertTrue(
            de.filter { it.profile.method == Method.MASQUE }
                .all { it.profile.handshakeVia == "DE" },
        )
        // gool cannot land in DE; it must not be offered for DE.
        assertTrue(de.none { it.profile.method == Method.GOOL })
    }

    @Test
    fun unreachablePinnedCountryBuildsNothing() {
        // AE is in no method's reachable set.
        assertTrue(ConfigBuilder.autoCandidates("AE", emptyMap(), now).isEmpty())
        assertTrue("AE" !in ConfigBuilder.autoCountries())
    }

    // ---------------------------------------------------------- steering --

    @Test
    fun steerPinsEachMethodTheWayTheCoreExpects() {
        val gool = ConfigBuilder.steer(Profile("1", "x", Method.GOOL), "NL")
        assertEquals("NL", gool.nat64)
        val masque = ConfigBuilder.steer(Profile("2", "x", Method.MASQUE), "DE")
        assertEquals("DE", masque.handshakeVia)
        val psi = ConfigBuilder.steer(Profile("3", "x", Method.PSIPHON_ONLY), "TR")
        assertEquals("TR", psi.psiphonRegion)
        // Own-exit methods are verify-only: steering changes nothing.
        val wg = ConfigBuilder.steer(Profile("4", "x", Method.WG), "US")
        assertEquals("", wg.nat64)
        assertEquals("", wg.handshakeVia)
        assertEquals("", wg.exitLoc)
    }

    @Test
    fun probePortIsTheMethodsOwnExit() {
        assertEquals(
            AetherArgs.TOR_PROXY_PORT,
            ConfigBuilder.probePortFor(Profile("1", "x", Method.TOR)),
        )
        assertEquals(
            AetherArgs.PSIPHON_PROXY_PORT,
            ConfigBuilder.probePortFor(Profile("2", "x", Method.PSIPHON)),
        )
        assertEquals(
            ConfigBuilder.PROBE_PORT,
            ConfigBuilder.probePortFor(Profile("3", "x", Method.GOOL)),
        )
        assertEquals(
            ConfigBuilder.PROBE_PORT,
            ConfigBuilder.probePortFor(Profile("4", "x", Method.PSIPHON_ONLY)),
        )
    }

    // ----------------------------------------------------------- verdict --

    private fun info(loc: String, ip: String = "203.0.113.7") =
        IpInfo(ip = ip, loc = loc, warp = "on")

    @Test
    fun twoTracesInThePinnedCountryPass() {
        assertNull(ConfigBuilder.verdict("US", true, info("US"), info("US")))
        assertNull(ConfigBuilder.verdict("", false, info("IR"), info("IR")))
    }

    @Test
    fun wrongCountryNeverPasses() {
        assertEquals(
            ConfigBuilder.FailReason.WRONG_COUNTRY,
            ConfigBuilder.verdict("US", true, info("DE"), info("DE")),
        )
        // First trace right, exit moved before the confirm.
        assertEquals(
            ConfigBuilder.FailReason.WRONG_COUNTRY,
            ConfigBuilder.verdict("US", true, info("US"), info("NL")),
        )
    }

    @Test
    fun homeExitFailsForeignCandidates() {
        assertEquals(
            ConfigBuilder.FailReason.EXIT_HOME,
            ConfigBuilder.verdict("", true, info("IR"), info("IR")),
        )
    }

    @Test
    fun oneTraceIsNotProof() {
        assertEquals(
            ConfigBuilder.FailReason.UNSTABLE,
            ConfigBuilder.verdict("US", true, info("US"), null),
        )
        assertEquals(
            ConfigBuilder.FailReason.TIMEOUT,
            ConfigBuilder.verdict("US", true, null, info("US")),
        )
        assertEquals(
            ConfigBuilder.FailReason.TIMEOUT,
            ConfigBuilder.verdict("US", true, info(""), info("US")),
        )
    }

    @Test
    fun confirmWithoutCountryCannotConfirmForeignExit() {
        assertEquals(
            ConfigBuilder.FailReason.UNSTABLE,
            ConfigBuilder.verdict("", true, info("NL"), info("")),
        )
        assertEquals(
            ConfigBuilder.FailReason.UNSTABLE,
            ConfigBuilder.verdict("US", true, info("US"), info("")),
        )
        // Unpinned, home-allowed candidates keep the old rule.
        assertNull(ConfigBuilder.verdict("", false, info("IR"), info("")))
    }

    // ------------------------------------------------------------ manual --

    @Test
    fun manualValidationRefusesImpossiblePicks() {
        // gool cannot steer to DE.
        assertNotNull(
            ConfigBuilder.validateManual(Profile("1", "x", Method.GOOL), "DE"),
        )
        assertNull(
            ConfigBuilder.validateManual(Profile("1", "x", Method.GOOL), "US"),
        )
        // Xray methods need a real server the user supplies.
        assertNotNull(
            ConfigBuilder.validateManual(Profile("2", "x", Method.VLESS), ""),
        )
        assertNull(
            ConfigBuilder.validateManual(
                Profile(
                    "2", "x", Method.VLESS,
                    xrayAddress = "cdn.example.com", xrayPort = 443, xrayId = "u",
                ),
                "",
            ),
        )
        // A pasted URL is not an SNI.
        assertNotNull(
            ConfigBuilder.validateManual(
                Profile("3", "x", Method.MASQUE, sni = "https://chatgpt.com/"),
                "DE",
            ),
        )
        assertNull(
            ConfigBuilder.validateManual(
                Profile("3", "x", Method.MASQUE, sni = "chatgpt.com"),
                "DE",
            ),
        )
    }

    @Test
    fun manualCandidateSteersAndNames() {
        val candidate = ConfigBuilder.manualCandidate(
            Profile("1", "", Method.GOOL, sni = "chatgpt.com"),
            "US",
        )
        assertEquals("US", candidate.profile.nat64)
        assertEquals("US", candidate.expectedCountry)
        assertEquals("gool · US · chatgpt.com", candidate.profile.name)
    }
}
