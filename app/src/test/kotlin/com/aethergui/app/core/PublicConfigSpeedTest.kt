package com.aethergui.app.core

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * v1.2.5 public-config speed pass: bounded parallel probing with endpoint
 * dedupe, fastest-measured selection, and the narrow mux / DNS / sniffing
 * tuning. Pure logic only - no dial is made here, and nothing in this file
 * claims a tunnel works: the CONNECTED gate still needs real HTTP bytes.
 */
class PublicConfigSpeedTest {

    private val uuid = "b831381d-6324-4d53-ad4f-8cda48b30811"

    private fun health(id: String, ms: Long?, state: ProfileTester.HealthState) =
        ProfileTester.ProfileHealth(id, ms, state.name, testedAt = System.currentTimeMillis(), route = ProfileTester.ProbeRoute.DIRECT.name)

    // ------------------------------------------------------- parallelism --

    @Test
    fun parallelismIsBoundedAndScalesWithBatch() {
        assertEquals(1, ProfileTester.parallelismFor(0))
        assertEquals(1, ProfileTester.parallelismFor(1))
        assertEquals(6, ProfileTester.parallelismFor(6))
        assertEquals(12, ProfileTester.parallelismFor(7))
        assertEquals(12, ProfileTester.parallelismFor(60))
        // Capped at 12: more probes contend and inflate the delay.
        assertEquals(12, ProfileTester.parallelismFor(61))
        assertEquals(12, ProfileTester.parallelismFor(5_000))
    }

    // ---------------------------------------------------------- endpoint --

    @Test
    fun endpointExtractionIsHonestPerFamily() {
        val vless = XrayConfig.parseLink(
            "vless://$uuid@cdn.example.com:443?security=tls&type=ws&path=%2Fws#a",
        )!!
        assertEquals("cdn.example.com" to 443, ProfileTester.endpointOf(vless))

        // Hysteria2 is QUIC/UDP: a TCP dial can never prove it.
        val hy2 = XrayConfig.parseLink("hysteria2://pw@hy.example.com:443/?sni=hy.example.com#h")!!
        assertNull(ProfileTester.endpointOf(hy2))

        // Aether family peers are UDP endpoints: a TCP dial proves
        // nothing, pinned or not.
        val pinned = Profile(id = "w", name = "WG", method = Method.WG, peer = "162.159.192.1:2408")
        assertNull(ProfileTester.endpointOf(pinned))
        val scanning = Profile(id = "m", name = "MASQUE", method = Method.MASQUE)
        assertNull(ProfileTester.endpointOf(scanning))
    }

    @Test
    fun endpointKeyDedupesCaseInsensitively() {
        assertEquals(
            ProfileTester.endpointKey("CDN.Example.COM", 443),
            ProfileTester.endpointKey("cdn.example.com", 443),
        )
        assertTrue(
            ProfileTester.endpointKey("cdn.example.com", 443) !=
                ProfileTester.endpointKey("cdn.example.com", 8443),
        )
    }

    // ---------------------------------------------------- fastest ranking --

    @Test
    fun rankCandidatesPicksFastestMeasuredOnly() {
        val slow = Profile(id = "slow", name = "Slow", method = Method.VLESS)
        val fast = Profile(id = "fast", name = "Fast", method = Method.VLESS)
        val dead = Profile(id = "dead", name = "Dead", method = Method.VLESS)
        val unknown = Profile(id = "unk", name = "Unknown", method = Method.MASQUE)
        val unsupported = Profile(id = "uns", name = "Plain", method = Method.VLESS)
        val untested = Profile(id = "new", name = "New", method = Method.VLESS)
        val profiles = listOf(slow, dead, unknown, fast, unsupported, untested)
        val verdicts = mapOf(
            "slow" to health("slow", 240, ProfileTester.HealthState.SLOW),
            "fast" to health("fast", 82, ProfileTester.HealthState.OK),
            "dead" to health("dead", null, ProfileTester.HealthState.DEAD),
            "unk" to health("unk", null, ProfileTester.HealthState.UNKNOWN),
            // Even a stray number must never promote an unsupported config.
            "uns" to health("uns", 12, ProfileTester.HealthState.UNSUPPORTED),
        )
        assertEquals(
            listOf("fast", "slow"),
            ProfileTester.rankCandidates(profiles, verdicts).map { it.id },
        )
        assertEquals("fast", ProfileTester.fastestProfile(profiles, verdicts)?.id)
        assertEquals(
            listOf("fast"),
            ProfileTester.rankCandidates(profiles, verdicts, limit = 1).map { it.id },
        )
        assertNull(ProfileTester.fastestProfile(profiles, emptyMap()))
    }

    @Test
    fun rankCandidatesTieBreakIsStable() {
        val b = Profile(id = "b", name = "Beta", method = Method.VLESS)
        val a = Profile(id = "a", name = "Alpha", method = Method.VLESS)
        val verdicts = mapOf(
            "a" to health("a", 100, ProfileTester.HealthState.OK),
            "b" to health("b", 100, ProfileTester.HealthState.OK),
        )
        assertEquals(
            listOf("a", "b"),
            ProfileTester.rankCandidates(listOf(b, a), verdicts).map { it.id },
        )
    }

    // ------------------------------------------------------------ tuning --

    private fun outbound(p: Profile) =
        XrayConfig.config(p, 10808, bindAll = false)["outbounds"]!!.jsonArray[0].jsonObject

    @Test
    fun muxOnlyForWsFamilyWithoutFlow() {
        val ws = XrayConfig.parseLink(
            "vless://$uuid@cdn.example.com:443?security=tls&type=ws&path=%2Fws#a",
        )!!
        assertTrue(XrayConfig.muxEligible(ws))
        val mux = outbound(ws)["mux"]!!.jsonObject
        assertEquals("true", mux["enabled"]!!.jsonPrimitive.content)
        assertEquals("-1", mux["concurrency"]!!.jsonPrimitive.content)
        assertEquals("reject", mux["xudpProxyUDP443"]!!.jsonPrimitive.content)

        val upgrade = XrayConfig.parseLink(
            "trojan://pw@cdn.example.com:443?security=tls&type=httpupgrade&path=%2Fup#t",
        )!!
        assertTrue(XrayConfig.muxEligible(upgrade))

        // Vision flow forbids mux.
        val vision = XrayConfig.parseLink(
            "vless://$uuid@ex.com:443?security=reality&flow=xtls-rprx-vision" +
                "&sni=www.microsoft.com&pbk=KEY&sid=ab#v",
        )!!
        assertFalse(XrayConfig.muxEligible(vision))
        assertNull(outbound(vision)["mux"])

        // Direct TCP, gRPC (already h2-multiplexed), SS and hy2: no mux,
        // so a server that cannot demux never breaks a working config.
        val tcp = XrayConfig.parseLink("vless://$uuid@ex.com:443?security=tls&sni=ex.com#a")!!
        assertFalse(XrayConfig.muxEligible(tcp))
        assertNull(outbound(tcp)["mux"])
        val grpc = XrayConfig.parseLink(
            "vless://$uuid@ex.com:443?security=tls&type=grpc&serviceName=g#g",
        )!!
        assertFalse(XrayConfig.muxEligible(grpc))
        val ss = Profile(
            id = "ss", name = "SS", method = Method.SS,
            xrayAddress = "203.0.113.7", xrayPort = 8388,
            xrayCipher = "aes-256-gcm", xrayId = "pw",
        )
        assertFalse(XrayConfig.muxEligible(ss))
        assertNull(outbound(ss)["mux"])
    }

    @Test
    fun dnsServeStaleAndSniffingOff() {
        val p = XrayConfig.parseLink(
            "vless://$uuid@cdn.example.com:443?security=tls&type=ws&path=%2Fws#a",
        )!!
        val doc = XrayConfig.config(p, 10808, bindAll = false)
        val dns = doc["dns"]!!.jsonObject
        assertEquals("true", dns["serveStale"]!!.jsonPrimitive.content)
        assertEquals("UseIPv4", dns["queryStrategy"]!!.jsonPrimitive.content)
        // Sniffing off: no domain rules to feed, no first-packet wait,
        // and the resolved IP is dialed as-is (the old routeOnly point).
        val sniffing = doc["inbounds"]!!.jsonArray[0].jsonObject["sniffing"]!!.jsonObject
        assertEquals("false", sniffing["enabled"]!!.jsonPrimitive.content)
        assertNull(sniffing["destOverride"])
        val freedom = doc["outbounds"]!!.jsonArray
            .map { it.jsonObject }
            .first { it["tag"]!!.jsonPrimitive.content == "direct" }
        assertEquals(
            "UseIPv4",
            freedom["settings"]!!.jsonObject["domainStrategy"]!!.jsonPrimitive.content,
        )
    }
}
