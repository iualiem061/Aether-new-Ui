package com.aethergui.app.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * v1.0.22, the protocol-combination option (the standard way): a TCP-stream
 * config (VLESS/Trojan/VMess/SS) may dial THROUGH another saved config via
 * the documented Xray `proxySettings` chaining. These tests lock down the
 * generated document: the hop rides as its own outbound, the main outbound
 * carries proxySettings with the hop's tag, the fallback stays direct, and
 * the guards (hysteria2 hop, chained hop, half-entered hop) hold.
 */
class ChainConfigTest {

    private fun vless(id: String, name: String, chained: Boolean = false) = Profile(
        id = id,
        name = name,
        method = Method.VLESS,
        xrayAddress = "$name.example.com",
        xrayPort = 443,
        xrayId = "11111111-2222-3333-4444-555555555555",
        // TLS: plain public VLESS is refused by Xray >= 26.7.11 and the
        // hop guard drops it, which is not what these chain tests cover.
        xraySni = "$name.example.com",
        chainProfileId = if (chained) "someone-else" else "",
    )

    private fun trojan(id: String, name: String) = Profile(
        id = id,
        name = name,
        method = Method.TROJAN,
        xrayAddress = "$name.example.com",
        xrayPort = 8443,
        xrayId = "trojan-pass",
    )

    private fun outbounds(profile: Profile, hop: Profile? = null): JsonArray {
        val doc = XrayConfig.config(profile, 10808, bindAll = false, hop = hop)
        return doc["outbounds"]!!.jsonArray
    }

    // -------------------------------------------------------- no chain ----

    @Test
    fun directConfigHasNoProxySettings() {
        val main = vless("a", "main")
        val obs = outbounds(main)
        assertEquals(4, obs.size, "direct config: proxy + dns-out + block + freedom")
        val proxy = obs[0].jsonObject
        assertEquals("proxy", proxy["tag"]!!.jsonPrimitive.content)
        assertNull(proxy["proxySettings"], "no chain -> no proxySettings")
    }

    // ------------------------------------------------------- the chain ----

    @Test
    fun chainedConfigCarriesHopAndProxySettings() {
        val main = vless("a", "main")
        val hop = trojan("b", "hop")
        val obs = outbounds(main, hop)
        assertEquals(5, obs.size, "chained config: proxy + hop + dns-out + block + freedom")
        val proxy = obs[0].jsonObject
        assertEquals("proxy", proxy["tag"]!!.jsonPrimitive.content)
        assertEquals(
            "hop",
            proxy["proxySettings"]!!.jsonObject["tag"]!!.jsonPrimitive.content,
            "the documented Xray chaining pointer",
        )
        val hopOut = obs[1].jsonObject
        assertEquals("hop", hopOut["tag"]!!.jsonPrimitive.content)
        assertEquals(
            "trojan",
            hopOut["protocol"]!!.jsonPrimitive.content,
            "the hop speaks its own protocol",
        )
        val server = hopOut["settings"]!!.jsonObject["servers"]!!.jsonArray[0].jsonObject
        assertEquals("hop.example.com", server["address"]!!.jsonPrimitive.content)
        assertEquals(8443, server["port"]!!.jsonPrimitive.content.toInt())
        assertEquals("dns-out", obs[2].jsonObject["tag"]!!.jsonPrimitive.content)
        assertEquals("block", obs[3].jsonObject["tag"]!!.jsonPrimitive.content)
        // freedom stays the safety net, last
        assertEquals("direct", obs[4].jsonObject["tag"]!!.jsonPrimitive.content)
    }

    @Test
    fun chainWorksAcrossProtocols() {
        // the combination the option exists for: any TCP protocol may carry
        // any other - vless over ss, vmess over trojan, ss over vless...
        val main = Profile(
            id = "m", name = "m", method = Method.SS,
            xrayAddress = "ss.example.com", xrayPort = 8388,
            xrayId = "ss-pass", xrayCipher = "aes-256-gcm",
        )
        val hop = vless("h", "hop")
        val obs = outbounds(main, hop)
        assertEquals(5, obs.size)
        assertEquals("shadowsocks", obs[0].jsonObject["protocol"]!!.jsonPrimitive.content)
        assertEquals("vless", obs[1].jsonObject["protocol"]!!.jsonPrimitive.content)
        assertNotNull(obs[0].jsonObject["proxySettings"])
    }

    // --------------------------------------------------------- guards ----

    @Test
    fun hysteria2HopIsRefused() {
        val main = vless("a", "main")
        val hop = Profile(
            id = "q", name = "quic", method = Method.HYSTERIA2,
            xrayAddress = "q.example.com", xrayPort = 443, xrayId = "auth",
        )
        val obs = outbounds(main, hop)
        assertEquals(4, obs.size, "QUIC cannot ride a TCP hop -> direct fallback")
        assertNull(obs[0].jsonObject["proxySettings"])
    }

    @Test
    fun chainedHopIsRefused() {
        val main = vless("a", "main")
        val hop = vless("b", "hop", chained = true)
        val obs = outbounds(main, hop)
        assertEquals(4, obs.size, "one layer, like Xray's dialerProxy")
        assertNull(obs[0].jsonObject["proxySettings"])
    }

    @Test
    fun halfEnteredHopIsRefused() {
        val main = vless("a", "main")
        val hop = trojan("b", "hop").copy(xrayPort = 0)
        val obs = outbounds(main, hop)
        assertEquals(4, obs.size, "a hop without a port would break silently")
        assertNull(obs[0].jsonObject["proxySettings"])
    }

    @Test
    fun chainableTcpCoversExactlyTheTcpXrayProtocols() {
        assertTrue(Method.VLESS.chainableTcp)
        assertTrue(Method.TROJAN.chainableTcp)
        assertTrue(Method.VMESS.chainableTcp)
        assertTrue(Method.SS.chainableTcp)
        assertTrue(!Method.HYSTERIA2.chainableTcp, "QUIC/UDP rides no TCP hop")
        assertTrue(!Method.MASQUE.chainableTcp)
        assertTrue(!Method.WG.chainableTcp)
    }

    @Test
    fun chainLabelRendersTheArrow() {
        val main = vless("a", "main")
        val hop = trojan("b", "hop")
        assertEquals("VLESS → Trojan", main.copy(chainProfileId = "b").chainLabel(listOf(main, hop)))
        assertNull(main.chainLabel(listOf(hop)), "no chain set -> null")
        assertNull(
            main.copy(chainProfileId = "gone").chainLabel(listOf(hop)),
            "deleted hop -> null (UI falls back to the plain method)",
        )
    }

    @Test
    fun profileJsonRoundTripsChainProfileId() {
        val p = vless("a", "main").copy(chainProfileId = "b")
        val json = kotlinx.serialization.json.Json.encodeToString(Profile.serializer(), p)
        val back = kotlinx.serialization.json.Json.decodeFromString(Profile.serializer(), json)
        assertEquals("b", back.chainProfileId)
        // and a document without the field (an old install's profiles.json)
        // decodes to the default, so the upgrade loses nothing
        val old = kotlinx.serialization.json.Json.decodeFromString(
            Profile.serializer(),
            """{"id":"x","name":"old"}""",
        )
        assertEquals("", old.chainProfileId)
    }
}
