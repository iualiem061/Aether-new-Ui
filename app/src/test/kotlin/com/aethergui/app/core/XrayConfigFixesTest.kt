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
        assertEquals(listOf("proxy", "dns-out", "block", "direct"), tags)
        val dns = doc["dns"]!!.jsonObject
        assertEquals("UseIPv4", dns["queryStrategy"]!!.jsonPrimitive.content)
        // DoH over TCP through the proxy, never plain UDP DNS (dead on
        // TCP-only public SS/WS servers: connected, nothing loads).
        val servers = dns["servers"]!!.jsonArray.map {
            it.jsonObject["address"]!!.jsonPrimitive.content
        }
        assertEquals(
            listOf(
                "https://1.1.1.1/dns-query", "https://8.8.8.8/dns-query",
                "tcp://1.1.1.1", "udp://1.1.1.1",
            ),
            servers,
        )
        // No domain routing rules exist, so sniffing is off entirely:
        // it could only add first-packet inspection overhead.
        val sniffing = doc["inbounds"]!!.jsonArray[0].jsonObject["sniffing"]!!.jsonObject
        assertEquals("false", sniffing["enabled"]!!.jsonPrimitive.content)
        val routing = doc["routing"]!!.jsonObject
        // UseIPv4 is NOT a valid routing domainStrategy - AsIs is.
        assertEquals("AsIs", routing["domainStrategy"]!!.jsonPrimitive.content)
        // Resolver's own queries pinned to the proxy first, then the
        // port-53 hijack into dns-out.
        val rules = routing["rules"]!!.jsonArray.map { it.jsonObject }
        assertEquals("dns-in", rules[0]["inboundTag"]!!.jsonArray[0].jsonPrimitive.content)
        assertEquals("proxy", rules[0]["outboundTag"]!!.jsonPrimitive.content)
        assertEquals("53", rules[1]["port"]!!.jsonPrimitive.content)
        assertEquals("dns-out", rules[1]["outboundTag"]!!.jsonPrimitive.content)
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

    // -------------------------------------- public/free config shapes ----

    @Test
    fun trojanWithoutSecurityOrSniStillDialsTls() {
        // The classic public trojan link: no security=, no sni=.
        val p = XrayConfig.parseLink("trojan://pw@tr.example.com:443#t")!!
        assertEquals(XraySecurity.AUTO, p.xraySecurity, "stored honestly")
        val st = stream(p)
        assertEquals("tls", st["security"]!!.jsonPrimitive.content)
        // serverName falls back to the address domain, never "".
        assertEquals(
            "tr.example.com",
            st["tlsSettings"]!!.jsonObject["serverName"]!!.jsonPrimitive.content,
        )
        // Explicit security=none (trojan over plain WS) is respected.
        val plain = XrayConfig.parseLink(
            "trojan://pw@tr.example.com:80?security=none&type=ws&path=%2Fws#t",
        )!!
        assertEquals("none", stream(plain)["security"]!!.jsonPrimitive.content)
    }

    @Test
    fun tlsServerNameFallsBackToHostThenAddress() {
        val byHost = XrayConfig.parseLink(
            "vless://$uuid@1.2.3.4:443?security=tls&type=ws&host=cdn.example.com&path=%2Fws#a",
        )!!
        assertEquals(
            "cdn.example.com",
            stream(byHost)["tlsSettings"]!!.jsonObject["serverName"]!!.jsonPrimitive.content,
        )
        // WS Host falls back to sni when host= is absent (CDN IP
        // address + sni is the standard public shape), riding the
        // independent "host" field - "Host" in "headers" is the
        // deprecated shape the core warns about on every start.
        val bySni = XrayConfig.parseLink(
            "vless://$uuid@1.2.3.4:443?security=tls&sni=real.example.com&type=ws&path=%2Fws#a",
        )!!
        val ws = stream(bySni)["wsSettings"]!!.jsonObject
        assertEquals("real.example.com", ws["host"]!!.jsonPrimitive.content)
        assertNull(ws["headers"], "no deprecated headers.Host")
    }

    @Test
    fun wsAlpnH2StrippedAndEarlyDataPathKeptVerbatim() {
        val p = XrayConfig.parseLink(
            "vless://$uuid@ex.com:443?security=tls&sni=ex.com&type=ws" +
                "&host=ex.com&path=%2Fws%3Fed%3D2048&alpn=h2,http/1.1#a",
        )!!
        val st = stream(p)
        val alpn = st["tlsSettings"]!!.jsonObject["alpn"]!!.jsonArray
            .map { it.jsonPrimitive.content }
        assertEquals(listOf("http/1.1"), alpn)
        val ws = st["wsSettings"]!!.jsonObject
        assertEquals("/ws?ed=2048", ws["path"]!!.jsonPrimitive.content)
        assertNull(ws["settings"], "no invented wsSettings.settings field")
        // alpn=h2 alone becomes http/1.1 for ws, stays h2 for grpc.
        val onlyH2 = XrayConfig.parseLink(
            "vless://$uuid@ex.com:443?security=tls&type=ws&alpn=h2#a",
        )!!
        assertEquals(
            listOf("http/1.1"),
            stream(onlyH2)["tlsSettings"]!!.jsonObject["alpn"]!!.jsonArray
                .map { it.jsonPrimitive.content },
        )
        val grpc = XrayConfig.parseLink(
            "vless://$uuid@ex.com:443?security=tls&type=grpc&serviceName=s&alpn=h2#a",
        )!!
        assertEquals(
            listOf("h2"),
            stream(grpc)["tlsSettings"]!!.jsonObject["alpn"]!!.jsonArray
                .map { it.jsonPrimitive.content },
        )
    }

    @Test
    fun passwordWithAtSignAndBracedUuidParse() {
        val trojan = XrayConfig.parseLink("trojan://p@ss@tr.example.com:443#t")!!
        assertEquals("p@ss", trojan.xrayId)
        assertEquals("tr.example.com", trojan.xrayAddress)
        val vless = XrayConfig.parseLink("vless://{$uuid}@ex.com:443?security=tls#a")!!
        assertEquals(uuid, vless.xrayId)
        val hy2 = XrayConfig.parseLink("hy2://p@ss@hy.example.com:443#h")!!
        assertEquals("p@ss", hy2.xrayId)
        assertEquals("hy.example.com", hy2.xrayAddress)
    }

    @Test
    fun queryKeysAreCaseInsensitiveAndXtlsIsTls() {
        val p = XrayConfig.parseLink(
            "vless://$uuid@ex.com:443?Security=xtls&SNI=cdn.example.com&Type=WS&Host=h.example.com&Path=%2Fws&allowInsecure=1#a",
        )!!
        assertEquals(XraySecurity.TLS, p.xraySecurity)
        assertEquals("cdn.example.com", p.xraySni)
        assertEquals(XrayTransport.WS, p.xrayTransport)
        assertEquals("h.example.com", p.xrayHost)
        assertEquals("/ws", p.xrayPath)
        assertTrue(p.xrayInsecure)
    }

    @Test
    fun hy2PortHoppingAuthorityDialsFirstPort() {
        val list = XrayConfig.parseLink("hy2://pw@hy.example.com:443,8443,9443/?sni=hy.example.com#h")!!
        assertEquals("hy.example.com", list.xrayAddress)
        assertEquals(443, list.xrayPort)
        val range = XrayConfig.parseLink("hysteria2://pw@hy.example.com:20000-30000#h")!!
        assertEquals("hy.example.com", range.xrayAddress)
        assertEquals(20000, range.xrayPort)
    }

    @Test
    fun vmessAlterIdAndHttpTransportSurvive() {
        val body = java.util.Base64.getEncoder().encodeToString(
            ("""{"v":"2","ps":"n","add":"ex.com","port":"443","id":"$uuid","aid":"64",""" +
                """"scy":"auto","net":"h2","host":"h.example.com","path":"/h2","tls":"tls","sni":"ex.com"}""")
                .toByteArray(Charsets.UTF_8),
        )
        val p = XrayConfig.parseLink("vmess://$body")!!
        assertEquals(64, p.xrayAlterId)
        assertEquals(XrayTransport.HTTP, p.xrayTransport)
        val out = XrayConfig.config(p, 10808, bindAll = false)["outbounds"]!!
            .jsonArray[0].jsonObject
        val user = out["settings"]!!.jsonObject["vnext"]!!.jsonArray[0]
            .jsonObject["users"]!!.jsonArray[0].jsonObject
        assertEquals("64", user["alterId"]!!.jsonPrimitive.content)
        val http = stream(p)["httpSettings"]!!.jsonObject
        assertEquals(
            "h.example.com",
            http["host"]!!.jsonArray[0].jsonPrimitive.content,
        )
        assertEquals("/h2", http["path"]!!.jsonPrimitive.content)
        // share link round-trips the alterId
        val q = XrayConfig.parseLink(XrayConfig.shareLink(p))!!
        assertEquals(64, q.xrayAlterId)
    }

    @Test
    fun kcpAndQuicLinksRefusedHonestly() {
        assertNull(XrayConfig.parseLink("vless://$uuid@ex.com:443?type=kcp#a"))
        assertNull(XrayConfig.parseLink("vless://$uuid@ex.com:443?type=quic#a"))
        val body = java.util.Base64.getEncoder().encodeToString(
            """{"v":"2","ps":"n","add":"ex.com","port":"443","id":"$uuid","net":"kcp","tls":""}"""
                .toByteArray(Charsets.UTF_8),
        )
        assertNull(XrayConfig.parseLink("vmess://$body"))
    }

    @Test
    fun ssV2rayPluginMapsToWsTlsAndObfsRefused() {
        val plugin = java.net.URLEncoder.encode(
            "v2ray-plugin;mode=websocket;host=cdn.example.com;path=/ss;tls", "UTF-8",
        )
        val p = XrayConfig.parseLink("ss://aes-256-gcm:pw@ex.com:443?plugin=$plugin#s")!!
        assertEquals(XrayTransport.WS, p.xrayTransport)
        assertEquals(XraySecurity.TLS, p.xraySecurity)
        assertEquals("cdn.example.com", p.xrayHost)
        assertEquals("/ss", p.xrayPath)
        val obfs = java.net.URLEncoder.encode("obfs-local;obfs=http;obfs-host=ex.com", "UTF-8")
        assertNull(XrayConfig.parseLink("ss://aes-256-gcm:pw@ex.com:8388?plugin=$obfs#s"))
    }

    @Test
    fun vlessEncryptionRidesCipherField() {
        val p = XrayConfig.parseLink(
            "vless://$uuid@ex.com:443?encryption=mlkem768x25519plus.native.0rtt.KEY&security=tls#a",
        )!!
        val out = XrayConfig.config(p, 10808, bindAll = false)["outbounds"]!!
            .jsonArray[0].jsonObject
        val user = out["settings"]!!.jsonObject["vnext"]!!.jsonArray[0]
            .jsonObject["users"]!!.jsonArray[0].jsonObject
        assertEquals(
            "mlkem768x25519plus.native.0rtt.KEY",
            user["encryption"]!!.jsonPrimitive.content,
        )
        val q = XrayConfig.parseLink(XrayConfig.shareLink(p))!!
        assertEquals(p.xrayCipher, q.xrayCipher)
        // plain link still renders encryption none
        val plain = XrayConfig.parseLink("vless://$uuid@ex.com:443?security=tls#a")!!
        val plainUser = XrayConfig.config(plain, 10808, bindAll = false)["outbounds"]!!
            .jsonArray[0].jsonObject["settings"]!!.jsonObject["vnext"]!!
            .jsonArray[0].jsonObject["users"]!!.jsonArray[0].jsonObject
        assertEquals("none", plainUser["encryption"]!!.jsonPrimitive.content)
    }

    @Test
    fun dedupeKeySeparatesPathHostAndRealityKey() {
        val base = XrayConfig.parseLink(
            "vless://$uuid@cdn.example.com:443?security=tls&sni=a.example.com&type=ws&host=a.example.com&path=%2Fone#one",
        )!!
        assertTrue(
            Subscriptions.dedupeKey(base) !=
                Subscriptions.dedupeKey(base.copy(xrayPath = "/two")),
        )
        assertTrue(
            Subscriptions.dedupeKey(base) !=
                Subscriptions.dedupeKey(base.copy(xrayHost = "b.example.com")),
        )
        assertTrue(
            Subscriptions.dedupeKey(base) !=
                Subscriptions.dedupeKey(base.copy(xrayPbk = "OTHERKEY")),
        )
        assertEquals(
            Subscriptions.dedupeKey(base),
            Subscriptions.dedupeKey(base.copy(name = "renamed")),
        )
    }

    // ------------------------------------------- telegram / udp / v6 --

    @Test
    fun ipv6FailsFastAndDnsHijackStaysFirst() {
        val p = XrayConfig.parseLink(
            "vless://$uuid@ex.com:443?security=tls&sni=ex.com&type=ws&path=%2Fws#a",
        )!!
        val cfg = XrayConfig.config(p, 10808, bindAll = false)
        val rules = cfg["routing"]!!.jsonObject["rules"]!!.jsonArray
        // DNS hijack first, IPv6 blackhole second: apps with hardcoded
        // v6 endpoints (Telegram DCs) get an instant refusal and fall
        // back to IPv4 instead of hanging on a v6-less exit.
        // Resolver's own queries pinned to proxy first (dns-in), then
        // app DNS hijack, then IPv6 blackhole.
        assertEquals("proxy", rules[0].jsonObject["outboundTag"]!!.jsonPrimitive.content)
        assertEquals("dns-out", rules[1].jsonObject["outboundTag"]!!.jsonPrimitive.content)
        assertEquals("53", rules[1].jsonObject["port"]!!.jsonPrimitive.content)
        assertEquals("block", rules[2].jsonObject["outboundTag"]!!.jsonPrimitive.content)
        assertEquals(
            "::/0",
            rules[2].jsonObject["ip"]!!.jsonArray[0].jsonPrimitive.content,
        )
        val tags = cfg["outbounds"]!!.jsonArray.map {
            it.jsonObject["tag"]!!.jsonPrimitive.content
        }
        assertTrue("block" in tags && "dns-out" in tags)
        val block = cfg["outbounds"]!!.jsonArray.first {
            it.jsonObject["tag"]!!.jsonPrimitive.content == "block"
        }.jsonObject
        assertEquals("blackhole", block["protocol"]!!.jsonPrimitive.content)
        // SOCKS inbound keeps UDP on (tun2socks + app DNS ride it).
        val inbound = cfg["inbounds"]!!.jsonArray[0].jsonObject
        assertEquals(
            "true",
            inbound["settings"]!!.jsonObject["udp"]!!.jsonPrimitive.content,
        )
        // Long-lived MTProto connections are not reaped at 300 s.
        val level0 = cfg["policy"]!!.jsonObject["levels"]!!.jsonObject["0"]!!.jsonObject
        assertEquals("600", level0["connIdle"]!!.jsonPrimitive.content)
    }

    @Test
    fun dnsProbePacketRoundTrips() {
        val query = SocksProbe.dnsQuery(id = 0xA37E, name = "telegram.org")
        assertEquals(0xA3.toByte(), query[0])
        assertEquals(0x7E.toByte(), query[1])
        // A query is not a response.
        assertTrue(!SocksProbe.dnsResponseOk(query, expectedId = 0xA37E))
        val response = query.copyOf()
        response[2] = 0x81.toByte(); response[3] = 0x80.toByte() // QR+RD+RA, NOERROR
        assertTrue(SocksProbe.dnsResponseOk(response, expectedId = 0xA37E))
        assertTrue(!SocksProbe.dnsResponseOk(response, expectedId = 0x1234))
        response[3] = 0x83.toByte() // NXDOMAIN
        assertTrue(!SocksProbe.dnsResponseOk(response, expectedId = 0xA37E))
    }
}
