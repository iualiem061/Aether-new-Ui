package com.aethergui.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class TorZeroTrustCoreTest {

    private fun filesDir(): File = Files.createTempDirectory("aether-args").toFile()

    @Test
    fun torOnlyHasNoWarpScanPeerOrApi() {
        val profile = Profile(
            id = "tor-only",
            name = "Tor only",
            method = Method.TOR_ONLY,
            peer = "162.159.1.1:443",
            sni = "example.com",
            exitLoc = "DE",
            handshakeVia = "DE",
            apiAddress = "api.example.com:443",
            apiSni = "api.example.com",
            apiHost = "api.example.com",
            torBridges = TorBridges.BRIDGES_FIRST,
            h2 = true,
            fragment = true,
        )
        val args = AetherArgs.build(profile, Settings(strictDataCheck = false), filesDir())
        assertTrue("--tor-only" in args)
        assertTrue("--tor-bridges" in args)
        for (forbidden in listOf(
            "--masque", "--tor", "--scan", "--peer", "--api-address",
            "--api-sni", "--api-host", "--exit-loc", "--handshake-via",
            "--masque-sni", "--h2", "--fragment", "--noize",
            "--no-data-check", "--quick-reconnect", "--no-quick-reconnect",
        )) {
            assertFalse("$forbidden must not ride tor-only: $args", forbidden in args)
        }
    }

    @Test
    fun torOnlyBridgePolicyOff() {
        val profile = Profile(
            id = "tor-only-off",
            name = "Tor only",
            method = Method.TOR_ONLY,
            torBridges = TorBridges.OFF,
        )
        val args = AetherArgs.build(profile, Settings(), filesDir())
        assertTrue("--no-tor-bridges" in args)
    }

    @Test
    fun zeroTrustSecretsRideEnvNeverArgs() {
        val profile = Profile(
            id = "zt",
            name = "Zero Trust",
            method = Method.ZERO_TRUST,
            zeroTrustTeam = "myteam",
            zeroTrustAccessEmail = "user@example.com",
            zeroTrustAccessToken = "token-value",
            zeroTrustClientId = "client-id-value",
            zeroTrustClientSecret = "client-secret-value",
            zeroTrustGateway = true,
        )
        val args = AetherArgs.build(profile, Settings(), filesDir())
        assertTrue("--masque" in args)
        assertTrue("--gateway" in args)
        val joined = args.joinToString(" ")
        for (secret in listOf(
            "myteam", "user@example.com", "token-value",
            "client-id-value", "client-secret-value",
            "--team", "--access-email", "--access-token",
            "--access-id", "--access-secret",
        )) {
            assertFalse("$secret must not be in argv", joined.contains(secret))
        }
        val env = AetherArgs.envFor(Settings(), profile)
        assertEquals("myteam", env["AETHER_TEAM"])
        assertEquals("user@example.com", env["AETHER_ACCESS_EMAIL"])
        assertEquals("token-value", env["AETHER_ACCESS_TOKEN"])
        assertEquals("client-id-value", env["AETHER_ACCESS_CLIENT_ID"])
        assertEquals("client-secret-value", env["AETHER_ACCESS_CLIENT_SECRET"])
    }

    @Test
    fun zeroTrustEnvStaysOffOtherMethodsAndBlankValues() {
        val masque = Profile(
            id = "m",
            name = "MASQUE",
            method = Method.MASQUE,
            zeroTrustTeam = "myteam",
            zeroTrustClientSecret = "client-secret-value",
        )
        assertFalse(AetherArgs.envFor(Settings(), masque).containsKey("AETHER_TEAM"))
        assertFalse(
            AetherArgs.envFor(Settings(), masque).containsKey("AETHER_ACCESS_CLIENT_SECRET"),
        )
        val blank = Profile(id = "zt2", name = "ZT", method = Method.ZERO_TRUST)
        val env = AetherArgs.envFor(Settings(), blank)
        assertTrue(env.keys.none { it.startsWith("AETHER_ACCESS") || it == "AETHER_TEAM" })
        val args = AetherArgs.build(blank, Settings(), filesDir())
        assertFalse("--gateway" in args)
    }

    @Test
    fun labelsFamiliesAndCountries() {
        assertEquals("Tor only", Method.TOR_ONLY.methodLabel)
        assertEquals("Zero Trust", Method.ZERO_TRUST.methodLabel)
        assertTrue(Method.TOR_ONLY.torFamily)
        assertTrue(Method.TOR_ONLY.picksOwnExit)
        assertFalse(Method.TOR_ONLY.masqueFamily)
        assertFalse(Method.TOR_ONLY.routeFamily)
        assertTrue(Method.ZERO_TRUST.masqueFamily)
        assertTrue(Method.ZERO_TRUST.masqueCarrier)
        assertTrue(Method.ZERO_TRUST.picksOwnExit)
        assertFalse(Method.ZERO_TRUST.routeFamily)
        assertTrue(Countries.exitChoices(Method.TOR_ONLY).isEmpty())
        assertTrue(Countries.exitChoices(Method.ZERO_TRUST).isEmpty())
    }

    @Test
    fun provenRouteNeverPinsExitOnTorOnlyOrZeroTrust() {
        val zt = Profile(
            id = "zt",
            name = "Zero Trust",
            method = Method.ZERO_TRUST,
            zeroTrustTeam = "myteam",
            zeroTrustClientSecret = "client-secret-value",
            exitLoc = "DE",
            psiphonRegion = "DE",
        )
        val entry = Availability.Entry(
            method = Method.ZERO_TRUST.name,
            exit = "NL",
            ok = true,
            ms = 100,
            at = 1_000,
            exitCountry = "NL",
        )
        val applied = ProvenRoutes.applyToProfile(zt, entry)!!
        assertEquals("", applied.exitLoc)
        assertEquals("", applied.psiphonRegion)
        assertEquals("myteam", applied.zeroTrustTeam)
        assertEquals("client-secret-value", applied.zeroTrustClientSecret)
    }
}
