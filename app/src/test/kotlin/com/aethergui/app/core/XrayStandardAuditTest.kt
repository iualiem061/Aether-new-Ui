package com.aethergui.app.core

import com.aethergui.app.service.buildHevTunnelYaml
import com.aethergui.app.service.hevTaskStackBytes
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Xray engine audit vs the v2rayNG/Hiddify standard shape: no speed
 * cap hiding in policy/mux/DNS/routing/sniffing/buffers/TUN, and
 * plain (no-TLS) public VLESS still renders exactly as the bundled
 * v26.6.27 core accepts it. Pure rendering only - no dial is made
 * and nothing here claims a tunnel works on a real network.
 */
class XrayStandardAuditTest {

    private val uuid = "b831381d-6324-4d53-ad4f-8cda48b30811"

    private fun outbound(p: Profile) =
        XrayConfig.config(p, 10808, bindAll = false)["outbounds"]!!.jsonArray[0].jsonObject

    @Test
    fun plainVlessWsStillRendersUnencrypted() {
        // The shape most public free lists use: security=none + WS.
        // No TLS, no mux (a plaintext endpoint may not demux), no
        // fragment/sockopt dialer tricks that could break it.
        val p = XrayConfig.parseLink(
            "vless://$uuid@203.0.113.7:8080?security=none&type=ws&host=cdn.example.com&path=%2Fws#plain",
        )!!
        val out = outbound(p)
        assertEquals("vless", out["protocol"]!!.jsonPrimitive.content)
        val stream = out["streamSettings"]!!.jsonObject
        assertEquals("none", stream["security"]!!.jsonPrimitive.content)
        assertEquals("ws", stream["network"]!!.jsonPrimitive.content)
        assertNull(stream["tlsSettings"])
        assertNull(out["mux"])
        val user = out["settings"]!!.jsonObject["vnext"]!!.jsonArray[0].jsonObject["users"]!!
            .jsonArray[0].jsonObject
        assertEquals("none", user["encryption"]!!.jsonPrimitive.content)
        assertNull(user["flow"])
        assertNull(XrayConfig.unsupportedReason(p))
    }

    @Test
    fun policyAndDnsAndRoutingMatchStandard() {
        val p = XrayConfig.parseLink(
            "vless://$uuid@cdn.example.com:443?security=tls&type=ws&path=%2Fws#a",
        )!!
        val doc = XrayConfig.config(p, 10808, bindAll = false)
        val level = doc["policy"]!!.jsonObject["levels"]!!.jsonObject["0"]!!.jsonObject
        assertEquals("1024", level["bufferSize"]!!.jsonPrimitive.content) // KB = 1 MB
        assertEquals("2", level["uplinkOnly"]!!.jsonPrimitive.content)
        assertEquals("5", level["downlinkOnly"]!!.jsonPrimitive.content)
        assertEquals("600", level["connIdle"]!!.jsonPrimitive.content)

        val dns = doc["dns"]!!.jsonObject
        assertEquals("dns-in", dns["tag"]!!.jsonPrimitive.content)
        assertEquals("UseIPv4", dns["queryStrategy"]!!.jsonPrimitive.content)
        val rules = doc["routing"]!!.jsonObject["rules"]!!.jsonArray.map { it.jsonObject }
        // Resolver queries -> proxy; app DNS -> dns-out; IPv6 -> block.
        assertEquals("proxy", rules[0]["outboundTag"]!!.jsonPrimitive.content)
        assertEquals("dns-out", rules[1]["outboundTag"]!!.jsonPrimitive.content)
        assertEquals("block", rules[2]["outboundTag"]!!.jsonPrimitive.content)
        assertEquals("AsIs", doc["routing"]!!.jsonObject["domainStrategy"]!!.jsonPrimitive.content)

        // TCP mux off, XUDP only, QUIC rejected fast.
        val mux = outbound(p)["mux"]!!.jsonObject
        assertEquals("-1", mux["concurrency"]!!.jsonPrimitive.content)
        assertEquals("16", mux["xudpConcurrency"]!!.jsonPrimitive.content)
        assertEquals("reject", mux["xudpProxyUDP443"]!!.jsonPrimitive.content)

        // Nagle off; no fragment/TFO dialer that could break plain configs.
        val sockopt = outbound(p)["streamSettings"]!!.jsonObject["sockopt"]!!.jsonObject
        assertEquals("true", sockopt["tcpNoDelay"]!!.jsonPrimitive.content)
        assertNull(sockopt["dialerProxy"])
        assertNull(sockopt["tcpFastOpen"])
    }

    @Test
    fun grpcWindowIsNotAPerStreamCap() {
        val p = XrayConfig.parseLink(
            "vless://$uuid@ex.com:443?security=tls&type=grpc&serviceName=g#g",
        )!!
        val grpc = outbound(p)["streamSettings"]!!.jsonObject["grpcSettings"]!!.jsonObject
        // 4 MiB, not the old 512 KiB (~20 Mbps at 200 ms RTT).
        assertEquals("8388608", grpc["initial_windows_size"]!!.jsonPrimitive.content)
    }

    @Test
    fun xhttpExtraSurvivesParseRenderAndShare() {
        val extra = """{"xmux":{"maxConcurrency":4},"xPaddingBytes":"100-1000"}"""
        val enc = java.net.URLEncoder.encode(extra, "UTF-8")
        val p = XrayConfig.parseLink(
            "vless://$uuid@ex.com:443?security=tls&type=xhttp&path=%2Fx&mode=stream-one&extra=$enc#x",
        )!!
        assertEquals(extra, p.xrayXhttpExtra)
        val xhttp = outbound(p)["streamSettings"]!!.jsonObject["xhttpSettings"]!!.jsonObject
        val rendered = xhttp["extra"]!!.jsonObject
        assertEquals(
            "4",
            rendered["xmux"]!!.jsonObject["maxConcurrency"]!!.jsonPrimitive.content,
        )
        val again = XrayConfig.parseLink(XrayConfig.shareLink(p))!!
        assertEquals(extra, again.xrayXhttpExtra)
        // Garbled extra is dropped, never rendered into a config the
        // core would refuse to load.
        val bad = p.copy(xrayXhttpExtra = "{not json")
        val badXhttp = outbound(bad)["streamSettings"]!!.jsonObject["xhttpSettings"]!!.jsonObject
        assertNull(badXhttp["extra"])
    }

    @Test
    fun tunMtuAndHevYamlMatchStandard() {
        // hev default 8500 (Hiddify: 9000); the old forced 1500 took
        // ~5.7x more packets per byte through lwIP.
        assertEquals(8500, Settings().tunMtu)
        val yaml = buildHevTunnelYaml(socksPort = 1819, tunMtu = 8500, tcpBufferBytes = 1_048_576)
        assertTrue("mtu: 8500" in yaml)
        assertTrue("tcp-buffer-size: 1048576" in yaml)
        // UDP splice deeper than upstream 10x1500B default (upload bursts).
        assertTrue("udp-copy-buffer-nums: 128" in yaml)
        // Stack holds the buffer: 20480 + 1 MiB, not the old fixed
        // 282624 sized for a 256 KB buffer.
        assertEquals(20_480 + 1_048_576, hevTaskStackBytes(1_048_576))
        assertTrue("task-stack-size: ${20_480 + 1_048_576}" in yaml)
        // A user-chosen small MTU still clamps to the offered range.
        assertTrue("mtu: 1400" in buildHevTunnelYaml(1819, 1400, 524_288))
        assertTrue("mtu: 9000" in buildHevTunnelYaml(1819, 99_999, 524_288))
    }
}
