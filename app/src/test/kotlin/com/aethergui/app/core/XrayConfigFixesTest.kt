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
 * Parser/renderer honesty pass: lowercase fp, &amp; links, gRPC fields,
 * URI-style vmess, ss cipher validation, insecure=1, lenient fragments,
 * xhttp/httpupgrade, salamander finalmask, DNS routing, honest failed-line
 * counting and dedupe that keeps ws/grpc/reality variants apart.
 */
class XrayConfigFixesTest {

    private val uuid = "b831381d-6324-4d53-ad4f-8cda48b30811"

    private fun stream(p: Profile): JsonObject =
        XrayConfig.config(p, 10808, bindAll = false)["outbounds"]!!.jsonArray[0]
            .jsonObject["streamSettings"]!!.jsonObject

    // ------------------------------------------------------------ fp ----

    @Test
    fun absentFpIsNoneAndLowercaseFpParses() {
        val noFp = XrayConfig.parseLink("vless://$uuid@ex.com:443?security=tls&sni=ex.com#a")!!
        assertEquals(XrayFingerprint.NONE, noFp.xrayFp)
        val chrome = XrayConfig.parseLink("vless://$uuid@ex.com:443?security=tls&fp=chrome#a")!!
        assertEquals(XrayFingerprint.CHROME, chrome.xrayFp)
        val firefox = XrayConfig.parseLink("trojan://pw@ex.com:443?security=tls&fp=firefox#a")!!
        assertEquals(XrayFingerprint.FIREFOX, firefox.xrayFp)
    }

    @Test
    fun realityForcesChromeWhenFpAbsent() {
        val p = XrayConfig.parseLink(
            "vless://$uuid@ex.com:443?security=reality&sni=www.microsoft.com&pbk=KEY&sid=ab#a",
        )!!
        assertEquals(XrayFingerprint.NONE, p.xrayFp, "stored honestly")
        val reality = stream(p)["realitySettings"]!!.jsonObject
        assertEquals("chrome", reality["fingerprint"]!!.jsonPrimitive.content)
        // Plain TLS with no fp keeps the Go default: no fingerprint field.
        val tls = XrayConfig.parseLink("vless://$uuid@ex.com:443?security=tls&sni=ex.com#a")!!
        assertNull(stream(tls)["tlsSettings"]!!.jsonObject["fingerprint"])
    }

    // --------------------------------------------------------- &amp; ----

    @Test
    fun ampEscapedQueryParses() {
        val p = XrayConfig.parseLink(
            "vless://$uuid@ex.com:443?security=tls&amp;sni=cdn.ex.com&amp;type=ws&amp;path=%2Fws#n",
        )!!
        assertEquals(XraySecurity.TLS, p.xraySecurity)
        assertEquals("cdn.ex.com", p.xraySni)
        assertEquals(XrayTransport.WS, p.xrayTransport)
        assertEquals("/ws", p.xrayPath)
    }

    // ---------------------------------------------------------- grpc ----

    @Test
    fun grpcServiceNameModeAuthority() {
        val p = XrayConfig.parseLink(
            "vless://$uuid@ex.com:443?security=tls&sni=ex.com&type=grpc" +
                "&serviceName=my-service&mode=multi&authority=auth.ex.com#g",
        )!!
        assertEquals(XrayTransport.GRPC, p.xrayTransport)
        assertEquals("my-service", p.xrayPath)
        assertEquals("auth.ex.com", p.xrayHost)
        assertTrue(p.xrayGrpcMultiMode)
        val grpc = stream(p)["grpcSettings"]!!.jsonObject
        assertEquals("my-service", grpc["serviceName"]!!.jsonPrimitive.content)
        assertEquals("true", grpc["multiMode"]!!.jsonPrimitive.content)
        assertEquals("auth.ex.com", grpc["authority"]!!.jsonPrimitive.content)
        // and it round-trips through the share link
        val q = XrayConfig.parseLink(XrayConfig.shareLink(p))!!
        assertEquals("my-service", q.xrayPath)
        assertEquals("auth.ex.com", q.xrayHost)
        assertTrue(q.xrayGrpcMultiMode)
    }

    // ------------------------------------------------- vmess URI style ----

    @Test
    fun vmessUriStyleRoutesToQueryParser() {
        val p = XrayConfig.parseLink(
            "vmess://$uuid@ex.com:443?encryption=aes-128-gcm&security=tls&sni=ex.com" +
                "&type=ws&host=h.ex.com&path=%2Fvm&insecure=1#vm",
        )!!
        assertEquals(Method.VMESS, p.method)
        assertEquals("ex.com", p.xrayAddress)
        assertEquals("aes-128-gcm", p.xrayCipher)
        assertEquals(XrayTransport.WS, p.xrayTransport)
        assertEquals("/vm", p.xrayPath)
        assertTrue(p.xrayInsecure)
        assertEquals("vm", p.name)
    }

    // -------------------------------------------------------------- ss ----

    @Test
    fun ssPercentEncodedUserinfoDecodesBeforeBase64() {
        // base64url("2022-blake3-aes-256-gcm:pw") with padding percent-escaped
        val b64 = java.util.Base64.getUrlEncoder()
            .encodeToString("2022-blake3-aes-256-gcm:pw".toByteArray(Charsets.UTF_8))
            .replace("=", "%3D")
        val p = XrayConfig.parseLink("ss://$b64@ex.com:8388#ss2022")!!
        assertEquals("2022-blake3-aes-256-gcm", p.xrayCipher)
        assertEquals("pw", p.xrayId)
    }

    @Test
    fun ssUnknownCipherRefusedAndAliasNormalised() {
        // legacy stream cipher the core does not speak
        val legacy = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("aes-256-cfb:pw".toByteArray(Charsets.UTF_8))
        assertNull(XrayConfig.parseLink("ss://$legacy@ex.com:8388#old"))
        val alias = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("chacha20-ietf-poly1305:pw".toByteArray(Charsets.UTF_8))
        val p = XrayConfig.parseLink("ss://$alias@ex.com:8388#a")!!
        assertEquals("chacha20-poly1305", p.xrayCipher)
    }

    // -------------------------------------------------------- insecure ----

    @Test
    fun insecureOneHonouredForVlessTrojanVmess() {
        assertTrue(XrayConfig.parseLink("vless://$uuid@ex.com:443?security=tls&insecure=1#a")!!.xrayInsecure)
        assertTrue(XrayConfig.parseLink("trojan://pw@ex.com:443?security=tls&insecure=1#a")!!.xrayInsecure)
        val body = java.util.Base64.getEncoder().encodeToString(
            """{"v":"2","ps":"n","add":"ex.com","port":"443","id":"$uuid","scy":"auto","net":"tcp","tls":"tls","insecure":"1"}"""
                .toByteArray(Charsets.UTF_8),
        )
        assertTrue(XrayConfig.parseLink("vmess://$body")!!.xrayInsecure)
    }

    // ------------------------------------------------- lenient fragment ----

    @Test
    fun strayPercentInFragmentDoesNotKillLink() {
        val p = XrayConfig.parseLink("vless://$uuid@ex.com:443?security=tls#100% legit %zz node")!!
        assertEquals("100% legit %zz node", p.name)
        val q = XrayConfig.parseLink("trojan://pw@ex.com:443?security=tls#C++%20Node")!!
        assertEquals("C++ Node", q.name)
    }

    // ---------------------------------------------- xhttp/httpupgrade ----

    @Test
    fun xhttpAndHttpupgradeParseAndRender() {
        val x = XrayConfig.parseLink(
            "vless://$uuid@ex.com:443?security=tls&sni=ex.com&type=xhttp&host=h.ex.com&path=%2Fx&mode=stream-up#x",
        )!!
        assertEquals(XrayTransport.XHTTP, x.xrayTransport)
        assertEquals("stream-up", x.xrayXhttpMode)
        val xs = stream(x)
        assertEquals("xhttp", xs["network"]!!.jsonPrimitive.content)
        val xh = xs["xhttpSettings"]!!.jsonObject
        assertEquals("/x", xh["path"]!!.jsonPrimitive.content)
        assertEquals("h.ex.com", xh["host"]!!.jsonPrimitive.content)
        assertEquals("stream-up", xh["mode"]!!.jsonPrimitive.content)
        val xq = XrayConfig.parseLink(XrayConfig.shareLink(x))!!
        assertEquals(XrayTransport.XHTTP, xq.xrayTransport)
        assertEquals("stream-up", xq.xrayXhttpMode)

        val h = XrayConfig.parseLink(
            "vless://$uuid@ex.com:443?security=tls&type=httpupgrade&host=h.ex.com&path=%2Fup#h",
        )!!
        assertEquals(XrayTransport.HTTPUPGRADE, h.xrayTransport)
        val hs = stream(h)
        assertEquals("httpupgrade", hs["network"]!!.jsonPrimitive.content)
        assertEquals(
            "/up",
            hs["httpupgradeSettings"]!!.jsonObject["path"]!!.jsonPrimitive.content,
        )
        // splithttp is xhttp's old name
        val sp = XrayConfig.parseLink("vless://$uuid@ex.com:443?security=tls&type=splithttp#s")!!
        assertEquals(XrayTransport.XHTTP, sp.xrayTransport)
    }

    // ---------------------------------------------------- hy2 salamander ----

    @Test
    fun hy2SalamanderRendersFinalmask() {
        val p = XrayConfig.parseLink(
            "hysteria2://pw@hy.ex.com:443/?sni=hy.ex.com&obfs=salamander&obfs-password=ob123#h",
        )!!
        val udp = stream(p)["finalmask"]!!.jsonObject["udp"]!!.jsonArray
        val mask = udp[0].jsonObject
        assertEquals("salamander", mask["type"]!!.jsonPrimitive.content)
        assertEquals(
            "ob123",
            mask["settings"]!!.jsonObject["password"]!!.jsonPrimitive.content,
        )
        // no obfs -> no finalmask at all
        val plain = XrayConfig.parseLink("hy2://pw@hy.ex.com:443#h")!!
        assertNull(stream(plain)["finalmask"])
    }

    // ------------------------------------------------------------- dns ----

    @Test
    fun dnsOutboundRoutingAndQueryStrategy() {
        val p = XrayConfig.parseLink("vless://$uuid@ex.com:443?security=tls#d")!!
        val doc = XrayConfig.config(p, 10808, bindAll = false)
        val tags = doc["outbounds"]!!.jsonArray.map {
            it.jsonObject["tag"]!!.jsonPrimitive.content
        }
        assertEquals(listOf("proxy", "dns-out", "direct"), tags)
        val dns = doc["dns"]!!.jsonObject
        assertEquals("UseIPv4", dns["queryStrategy"]!!.jsonPrimitive.content)
        val routing = doc["routing"]!!.jsonObject
        // UseIPv4 is NOT a valid routing domainStrategy - AsIs is.
        assertEquals("AsIs", routing["domainStrategy"]!!.jsonPrimitive.content)
        val rule = routing["rules"]!!.jsonArray[0].jsonObject
        assertEquals("53", rule["port"]!!.jsonPrimitive.content)
        assertEquals("dns-out", rule["outboundTag"]!!.jsonPrimitive.content)
    }

    // ------------------------------------------- subscriptions honesty ----

    @Test
    fun failedLinesCountsBrokenLinkShapedLines() {
        val body = listOf(
            "vless://$uuid@ex.com:443?security=tls#ok",
            "vless://broken-no-host",
            "ss://anNkZmprbGtrZmxraGpo@1.2.3.4:443#broken",
            "junk",
        ).joinToString("\n")
        assertEquals(1, Subscriptions.parseSubscriptionBody(body).size)
        assertEquals(3, Subscriptions.countFailedLines(body))
    }

    @Test
    fun dedupeKeySeparatesTransportSecuritySni() {
        val base = XrayConfig.parseLink(
            "vless://$uuid@ex.com:443?security=tls&sni=a.ex.com&type=ws#one",
        )!!
        assertTrue(
            Subscriptions.dedupeKey(base) !=
                Subscriptions.dedupeKey(base.copy(xrayTransport = XrayTransport.GRPC)),
        )
        assertTrue(
            Subscriptions.dedupeKey(base) !=
                Subscriptions.dedupeKey(base.copy(xraySecurity = XraySecurity.REALITY)),
        )
        assertTrue(
            Subscriptions.dedupeKey(base) !=
                Subscriptions.dedupeKey(base.copy(xraySni = "b.ex.com")),
        )
        // name-only change is still the same config
        assertEquals(
            Subscriptions.dedupeKey(base),
            Subscriptions.dedupeKey(base.copy(name = "renamed")),
        )
    }

    @Test
    fun profileJsonRoundTripsNewFields() {
        val p = Profile(
            id = "x", name = "x", method = Method.VLESS,
            xrayTransport = XrayTransport.XHTTP,
            xrayGrpcMultiMode = true, xrayXhttpMode = "stream-up",
        )
        val back = kotlinx.serialization.json.Json.decodeFromString(
            Profile.serializer(),
            kotlinx.serialization.json.Json.encodeToString(Profile.serializer(), p),
        )
        assertEquals(XrayTransport.XHTTP, back.xrayTransport)
        assertTrue(back.xrayGrpcMultiMode)
        assertEquals("stream-up", back.xrayXhttpMode)
        // old documents without the fields still decode
        val old = kotlinx.serialization.json.Json.decodeFromString(
            Profile.serializer(), """{"id":"x","name":"old"}""",
        )
        assertNotNull(old)
        assertEquals("", old.xrayXhttpMode)
    }

    // ---------------------------------------------------- naming ----

    @Test
    fun unnamedConfigGetsProtocolHostPortName() {
        val p = XrayConfig.parseLink("vless://$uuid@de1.example.com:8443?security=tls")!!
        assertEquals("VLESS · de1.example.com:8443", p.name)
        val ss = XrayConfig.parseLink("ss://aes-256-gcm:pw@1.2.3.4:8388")!!
        assertEquals("Shadowsocks · 1.2.3.4:8388", ss.name)
    }

    @Test
    fun messyRemarkIsCleaned() {
        val p = XrayConfig.parseLink(
            "vless://$uuid@ex.com:443?security=tls#" +
                "%F0%9F%94%A5%20Germany%2001%20%40SomeChannel%20t.me%2Fjoin%20FREE%20VPN",
        )!!
        assertEquals("Germany 01", p.name)
        assertEquals("", XrayConfig.cleanConfigName("🔥 @ads https://x.y FREE VPN"))
        assertTrue(XrayConfig.cleanConfigName("A".repeat(80)).length <= 40)
    }
}
