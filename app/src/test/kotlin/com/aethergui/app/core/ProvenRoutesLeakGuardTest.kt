package com.aethergui.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Proven-route highlighting gate + leak-guard decisions.
 * Pure logic: a route may glow only when it was measured, fresh, and
 * landed in the country it pinned; DNS handed to the VPN builder is
 * always a non-empty list of IP literals; split tunneling can never
 * read as fully "Protected".
 */
class ProvenRoutesLeakGuardTest {

    private val now = 1_800_000_000_000L

    private fun entry(
        method: String = "GOOL",
        exit: String = "NL",
        ok: Boolean = true,
        ms: Long = 900,
        exitCountry: String = "NL",
        at: Long = now - 60_000,
    ) = Availability.Entry(method, exit, ok, ms, exitCountry, at)

    // ------------------------------------------------------- proven --

    @Test
    fun freshCorrectlyLandedRouteIsProven() {
        assertTrue(ProvenRoutes.isProven(entry(), now))
    }

    @Test
    fun wrongCountryLandingIsNotProvenForThePinnedExit() {
        // gool pinned NL, trace answered from DE: proves gool carried
        // traffic, never that NL works.
        assertFalse(ProvenRoutes.isProven(entry(exitCountry = "DE"), now))
        assertFalse(ProvenRoutes.isProven(entry(exitCountry = ""), now))
    }

    @Test
    fun staleOrFailedOrUntimedVerdictsAreNotProven() {
        assertFalse(
            ProvenRoutes.isProven(
                entry(at = now - ProvenRoutes.PROVEN_TTL_MS - 1), now,
            ),
        )
        assertTrue(
            ProvenRoutes.isProven(
                entry(at = now - ProvenRoutes.PROVEN_TTL_MS), now,
            ),
        )
        assertFalse(ProvenRoutes.isProven(entry(ok = false), now))
        assertFalse(ProvenRoutes.isProven(entry(ms = -1), now))
        assertFalse(ProvenRoutes.isProven(entry(at = 0), now))
    }

    @Test
    fun unpinnedComboVerdictProvesTheMethodOnly() {
        val combo = entry(method = "MASQUE", exit = "", exitCountry = "IR")
        assertTrue(ProvenRoutes.isProven(combo, now))
        // ...but it must not badge any specific country.
        val routes = mapOf("MASQUE|" to combo)
        assertEquals(emptySet(), ProvenRoutes.provenExits(routes, Method.MASQUE, now))
    }

    @Test
    fun provenExitsArePerMethod() {
        val routes = mapOf(
            "GOOL|NL" to entry(),
            "GOOL|GB" to entry(exit = "GB", exitCountry = "GB"),
            "GOOL|FI" to entry(exit = "FI", exitCountry = "SE"),
            "MASQUE|DE" to entry(method = "MASQUE", exit = "DE", exitCountry = "DE"),
        )
        assertEquals(setOf("NL", "GB"), ProvenRoutes.provenExits(routes, Method.GOOL, now))
        assertEquals(setOf("DE"), ProvenRoutes.provenExits(routes, Method.MASQUE, now))
    }

    @Test
    fun bestProvenSkipsStaleAndWrongCountry() {
        val routes = mapOf(
            "GOOL|NL" to entry(ms = 100, at = now - ProvenRoutes.PROVEN_TTL_MS - 1),
            "GOOL|GB" to entry(exit = "GB", exitCountry = "FR", ms = 200),
            "MASQUE|DE" to entry(method = "MASQUE", exit = "DE", exitCountry = "DE", ms = 5_000),
        )
        assertEquals("DE", ProvenRoutes.bestProven(routes, now)?.exit)
        assertNull(ProvenRoutes.bestProven(emptyMap(), now))
    }

    @Test
    fun comboMergeNeverLetsFailureEraseSuccess() {
        val ok = entry(method = "MASQUE", exit = "", ms = 8_000, exitCountry = "IR")
        val fail = entry(method = "MASQUE", exit = "", ok = false, ms = -1, exitCountry = "")
        assertEquals(ok, ProvenRoutes.mergeCombo(ok, fail))
        assertEquals(ok, ProvenRoutes.mergeCombo(fail, ok))
        val faster = ok.copy(ms = 3_000)
        assertEquals(faster, ProvenRoutes.mergeCombo(ok, faster))
        assertEquals(faster, ProvenRoutes.mergeCombo(faster, ok))
        assertEquals(fail, ProvenRoutes.mergeCombo(null, fail))
    }

    @Test
    fun applyingMasqueDeKeepsTheHandshakeHelper() {
        val p = Profile(id = "p", name = "p", method = Method.WG, nat64 = "NL")
        val applied = ProvenRoutes.applyToProfile(
            p, entry(method = "MASQUE", exit = "DE", exitCountry = "DE"),
        )
        assertEquals(Method.MASQUE, applied?.method)
        assertEquals("DE", applied?.handshakeVia)
        assertEquals("", applied?.nat64)
        assertEquals("", applied?.exitLoc)
    }

    @Test
    fun applyingGoolAndPsiphonMirrorsTheProbe() {
        val p = Profile(id = "p", name = "p", method = Method.MASQUE, handshakeVia = "DE")
        val gool = ProvenRoutes.applyToProfile(p, entry())
        assertEquals("NL", gool?.nat64)
        assertEquals("", gool?.handshakeVia)
        val psi = ProvenRoutes.applyToProfile(
            p, entry(method = "PSIPHON_ONLY", exit = "TR", exitCountry = "TR"),
        )
        assertEquals(Method.PSIPHON_ONLY, psi?.method)
        assertEquals("TR", psi?.psiphonRegion)
        assertNull(ProvenRoutes.applyToProfile(p, entry(method = "NOPE")))
    }

    // --------------------------------------------------------- leak --

    @Test
    fun dnsSanitizeKeepsOnlyIpLiteralsAndNeverEmpties() {
        assertEquals(
            listOf("1.1.1.1", "8.8.8.8"),
            TunnelLeakGuard.sanitizeDnsServers("1.1.1.1, 8.8.8.8"),
        )
        assertEquals(
            listOf(TunnelLeakGuard.FALLBACK_DNS),
            TunnelLeakGuard.sanitizeDnsServers("dns.google, not-an-ip, 999.1.1.1"),
        )
        assertEquals(
            listOf(TunnelLeakGuard.FALLBACK_DNS),
            TunnelLeakGuard.sanitizeDnsServers(""),
        )
        assertEquals(
            listOf("2606:4700:4700::1111"),
            TunnelLeakGuard.sanitizeDnsServers("2606:4700:4700::1111;2606:4700:4700::1111"),
        )
    }

    @Test
    fun ipLiteralValidation() {
        assertTrue(TunnelLeakGuard.isIpLiteral("192.168.1.1"))
        assertTrue(TunnelLeakGuard.isIpLiteral("::1"))
        assertTrue(TunnelLeakGuard.isIpLiteral("fc00::1"))
        assertTrue(TunnelLeakGuard.isIpLiteral("::ffff:1.2.3.4"))
        assertFalse(TunnelLeakGuard.isIpLiteral("256.1.1.1"))
        assertFalse(TunnelLeakGuard.isIpLiteral("01.2.3.4"))
        assertFalse(TunnelLeakGuard.isIpLiteral("example.com"))
        assertFalse(TunnelLeakGuard.isIpLiteral("fe80::1%wlan0"))
        assertFalse(TunnelLeakGuard.isIpLiteral("1:2:3"))
        assertFalse(TunnelLeakGuard.isIpLiteral(""))
    }

    @Test
    fun leakVerdictHonesty() {
        val v = TunnelLeakGuard::verdict
        assertEquals(
            TunnelLeakGuard.Verdict.PROTECTED,
            v(TrafficMode.VPN, "104.28.0.1", "5.0.0.1", false),
        )
        assertEquals(
            TunnelLeakGuard.Verdict.PARTIAL,
            v(TrafficMode.VPN, "104.28.0.1", "5.0.0.1", true),
        )
        assertEquals(
            TunnelLeakGuard.Verdict.LEAKING,
            v(TrafficMode.VPN, "5.0.0.1", "5.0.0.1", false),
        )
        assertEquals(
            TunnelLeakGuard.Verdict.UNKNOWN,
            v(TrafficMode.SOCKS, "104.28.0.1", "5.0.0.1", false),
        )
        assertEquals(
            TunnelLeakGuard.Verdict.UNKNOWN,
            v(TrafficMode.VPN, "104.28.0.1", null, false),
        )
    }

    @Test
    fun splitActiveSemantics() {
        assertFalse(TunnelLeakGuard.splitActive(SplitMode.BLACKLIST, 0))
        assertTrue(TunnelLeakGuard.splitActive(SplitMode.BLACKLIST, 3))
        assertTrue(TunnelLeakGuard.splitActive(SplitMode.WHITELIST, 0))
        assertTrue(TunnelLeakGuard.splitActive(SplitMode.WHITELIST, 3))
    }
}
