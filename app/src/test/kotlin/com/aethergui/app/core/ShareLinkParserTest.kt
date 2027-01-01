package com.aethergui.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * v1.0.22, the "every protocol imports" pass: the share-link parsers for
 * Shadowsocks and Hysteria2 (plus the existing trio) are pure JVM code, so
 * every shape the providers hand out gets locked down here - the user's
 * "both single configs and subscriptions must just work".
 */
class ShareLinkParserTest {

    // ------------------------------------------------------------ ss:// ----

    @Test
    fun parsesSip002Shadowsocks() {
        // base64url("aes-256-gcm:pass word") in the userinfo.
        val link = "ss://YWVzLTI1Ni1nY206cGFzcyB3b3Jk@5.6.7.8:8388#My%20SS"
        val p = XrayConfig.parseLink(link)
        assertNotNull(p)
        assertEquals(Method.SS, p.method)
        assertEquals("5.6.7.8", p.xrayAddress)
        assertEquals(8388, p.xrayPort)
        assertEquals("aes-256-gcm", p.xrayCipher)
        assertEquals("pass word", p.xrayId)
        assertEquals("My SS", p.name)
    }

    @Test
    fun parsesSip002WithPlainUserinfo() {
        // Some clients ship method:password percent-encoded instead of base64.
        val link = "ss://aes-128-gcm:pw%40123@ss.example.com:443#plain"
        val p = XrayConfig.parseLink(link)
        assertNotNull(p)
        assertEquals("aes-128-gcm", p.xrayCipher)
        assertEquals("pw@123", p.xrayId)
        assertEquals("ss.example.com", p.xrayAddress)
        assertEquals(443, p.xrayPort)
    }

    @Test
    fun parsesLegacyShadowsocksBlob() {
        // base64("aes-128-gcm:pw123@93.184.216.34:443") - the whole body is one blob.
        val link = "ss://YWVzLTEyOC1nY206cHcxMjNAOTMuMTg0LjIxNi4zNDo0NDM=#legacy%20node"
        val p = XrayConfig.parseLink(link)
        assertNotNull(p)
        assertEquals(Method.SS, p.method)
        assertEquals("aes-128-gcm", p.xrayCipher)
        assertEquals("pw123", p.xrayId)
        assertEquals("93.184.216.34", p.xrayAddress)
        assertEquals(443, p.xrayPort)
        assertEquals("legacy node", p.name)
    }

    @Test
    fun refusesShadowsocksWithoutMethod() {
        // base64url("justpassword") - no method:password colon.
        val link = "ss://anNkZmprbGtrZmxraGpo@1.2.3.4:443#broken"
        assertNull(XrayConfig.parseLink(link))
    }

    // -------------------------------------------------------- hysteria2 ----

    @Test
    fun parsesHysteria2Link() {
        val link =
            "hysteria2://auth%20pass@hy.example.com:443/?sni=cdn.example.com&insecure=1&obfs=salamander&obfs-password=ob123#Hy2"
        val p = XrayConfig.parseLink(link)
        assertNotNull(p)
        assertEquals(Method.HYSTERIA2, p.method)
        assertEquals("hy.example.com", p.xrayAddress)
        assertEquals(443, p.xrayPort)
        assertEquals("auth pass", p.xrayId)
        assertEquals("cdn.example.com", p.xraySni)
        assertTrue(p.xrayInsecure)
        assertEquals("salamander", p.xrayObfs)
        assertEquals("ob123", p.xrayObfsPassword)
        assertEquals("Hy2", p.name)
    }

    @Test
    fun parsesHy2AliasWithDefaults() {
        val link = "hy2://pw@h2.example.net:8443#alias"
        val p = XrayConfig.parseLink(link)
        assertNotNull(p)
        assertEquals(Method.HYSTERIA2, p.method)
        assertEquals("h2.example.net", p.xrayAddress)
        assertEquals(8443, p.xrayPort)
        assertEquals("", p.xrayObfs)
        assertEquals("alias", p.name)
    }

    @Test
    fun refusesHysteria2WithoutPassword() {
        assertNull(XrayConfig.parseLink("hysteria2://hy.example.com:443"))
    }

    // -------------------------------------------------------- existing ----

    @Test
    fun parsesVlessRealityLink() {
        val link = "vless://b831381d-6324-4d53-ad4f-8cda48b30811@1.2.3.4:443" +
            "?encryption=none&security=reality&sni=www.microsoft.com&fp=chrome" +
            "&pbk=pubKEY123&sid=ab12&flow=xtls-rprx-vision&type=tcp#Reality%2B"
        val p = XrayConfig.parseLink(link)
        assertNotNull(p)
        assertEquals(Method.VLESS, p.method)
        assertEquals(XraySecurity.REALITY, p.xraySecurity)
        assertEquals("www.microsoft.com", p.xraySni)
        assertEquals("pubKEY123", p.xrayPbk)
        assertEquals("ab12", p.xraySid)
        assertEquals("xtls-rprx-vision", p.xrayFlow)
        assertEquals("Reality+", p.name)
    }

    @Test
    fun parsesVmessBase64Json() {
        val body = java.util.Base64.getEncoder().encodeToString(
            """{"v":"2","ps":"node1","add":"ex.com","port":"443","id":"12345678-1234-1234-1234-123456789abc","aid":"0","scy":"auto","net":"ws","host":"h.com","path":"/p","tls":"tls","sni":"ex.com"}"""
                .toByteArray(Charsets.UTF_8),
        )
        val p = XrayConfig.parseLink("vmess://$body")
        assertNotNull(p)
        assertEquals(Method.VMESS, p.method)
        assertEquals("ex.com", p.xrayAddress)
        assertEquals(443, p.xrayPort)
        assertEquals("12345678-1234-1234-1234-123456789abc", p.xrayId)
        assertEquals(XrayTransport.WS, p.xrayTransport)
        assertEquals(XraySecurity.TLS, p.xraySecurity)
        assertEquals("node1", p.name)
    }

    // ------------------------------------------------------- round-trip ----

    @Test
    fun shadowsocksShareLinkRoundTrips() {
        val original = "ss://YWVzLTI1Ni1nY206cGFzcyB3b3Jk@5.6.7.8:8388#My%20SS"
        val p = XrayConfig.parseLink(original)!!
        val rebuilt = XrayConfig.shareLink(p)
        val q = XrayConfig.parseLink(rebuilt)
        assertNotNull(q)
        assertEquals(p.xrayAddress, q.xrayAddress)
        assertEquals(p.xrayPort, q.xrayPort)
        assertEquals(p.xrayId, q.xrayId)
        assertEquals(p.xrayCipher, q.xrayCipher)
        assertEquals(p.name, q.name)
    }

    @Test
    fun hysteria2ShareLinkRoundTrips() {
        val original =
            "hysteria2://auth%20pass@hy.example.com:443/?sni=cdn.example.com&insecure=1&obfs=salamander&obfs-password=ob123#Hy2"
        val p = XrayConfig.parseLink(original)!!
        val rebuilt = XrayConfig.shareLink(p)
        val q = XrayConfig.parseLink(rebuilt)
        assertNotNull(q)
        assertEquals(p.xrayAddress, q.xrayAddress)
        assertEquals(p.xrayPort, q.xrayPort)
        assertEquals(p.xrayId, q.xrayId)
        assertEquals(p.xraySni, q.xraySni)
        assertEquals(p.xrayObfs, q.xrayObfs)
        assertEquals(p.xrayObfsPassword, q.xrayObfsPassword)
        assertEquals(p.name, q.name)
    }

    @Test
    fun mixedSubscriptionImportsWhole() {
        val body = listOf(
            "vless://b831381d-6324-4d53-ad4f-8cda48b30811@example.com:443?security=tls&sni=cdn.example.com#v",
            "ss://YWVzLTI1Ni1nY206cGFzcyB3b3Jk@5.6.7.8:8388#s",
            "hysteria2://pw@hy.example.com:443?sni=hy.example.com#h",
            "trojan://pass123@server9.example.org:8443?security=tls#t",
            "garbage line",
        ).joinToString("\n")
        val parsed = Subscriptions.parseSubscriptionBody(body)
        assertEquals(4, parsed.size)
        assertEquals(4, parsed.count { it.method.xrayFamily })
        assertEquals(1, Subscriptions.countFailedLines(body))
    }

    @Test
    fun npvStrictShareLinksAreCanonical() {
        val vmess = Profile(
            id = "vmess-npv", name = "VMess NPV", method = Method.VMESS,
            xrayAddress = "[2001:db8::1]", xrayPort = 443,
            xrayId = "12345678-1234-1234-1234-123456789abc",
            xrayCipher = "", xraySecurity = XraySecurity.REALITY,
            xraySni = "cdn.example.com", xrayPbk = "pub", xraySid = "ab",
        )
        val vmessLink = XrayConfig.shareLink(vmess)
        val payload = vmessLink.removePrefix("vmess://")
        // Strict decoder: standard alphabet and correct padding.
        val decoded = String(java.util.Base64.getDecoder().decode(payload), Charsets.UTF_8)
        assertTrue(decoded.contains("\"type\":\"none\""))
        assertTrue(decoded.contains("\"add\":\"2001:db8::1\""))
        assertTrue(decoded.contains("\"scy\":\"auto\""))
        assertTrue(decoded.contains("\"pbk\":\"pub\""))
        assertEquals("pub", XrayConfig.parseLink(vmessLink)!!.xrayPbk)

        listOf(Method.VLESS, Method.TROJAN, Method.SS, Method.HYSTERIA2).forEach { method ->
            val link = XrayConfig.shareLink(
                Profile(
                    id = "ipv6-$method", name = "IPv6", method = method,
                    xrayAddress = "2001:db8::2", xrayPort = 443,
                    xrayId = "secret", xrayCipher = "aes-256-gcm",
                    xraySni = "cdn.example.com",
                ),
            )
            assertTrue(link.contains("@[2001:db8::2]:443"), link)
            assertEquals("2001:db8::2", XrayConfig.parseLink(link)!!.xrayAddress)
        }

        val ss2022 = XrayConfig.shareLink(
            Profile(
                id = "ss2022", name = "SS2022", method = Method.SS,
                xrayAddress = "ss.example.com", xrayPort = 443,
                xrayId = "p@ss", xrayCipher = "2022-blake3-aes-256-gcm",
            ),
        )
        assertTrue(ss2022.startsWith("ss://2022-blake3-aes-256-gcm:p%40ss@"))
        assertEquals("p@ss", XrayConfig.parseLink(ss2022)!!.xrayId)
    }

    // ---------------------------------------------------- outbound json ----

    @Test
    fun shadowsocksOutboundMatchesXraySchema() {
        val p = XrayConfig.parseLink("ss://YWVzLTI1Ni1nY206cGFzcyB3b3Jk@5.6.7.8:8388#s")!!
        val json = kotlinx.serialization.json.Json.parseToJsonElement(
            XrayConfig.configJson(p, 1819, false),
        ) as kotlinx.serialization.json.JsonObject
        val outbound = (json["outbounds"]!! as kotlinx.serialization.json.JsonArray)[0]
            as kotlinx.serialization.json.JsonObject
        assertEquals("shadowsocks", outbound["protocol"]!!.toString().trim('"'))
        val settings = outbound["settings"] as kotlinx.serialization.json.JsonObject
        val server = (settings["servers"] as kotlinx.serialization.json.JsonArray)[0]
            as kotlinx.serialization.json.JsonObject
        assertEquals("5.6.7.8", server["address"]!!.toString().trim('"'))
        assertEquals(8388, server["port"]!!.toString().toInt())
        assertEquals("aes-256-gcm", server["method"]!!.toString().trim('"'))
        assertEquals("pass word", server["password"]!!.toString().trim('"'))
    }

    @Test
    fun hysteria2OutboundMatchesXraySchema() {
        val p = XrayConfig.parseLink(
            "hysteria2://pw@hy.example.com:443/?sni=cdn.example.com&insecure=1#h",
        )!!
        val json = kotlinx.serialization.json.Json.parseToJsonElement(
            XrayConfig.configJson(p, 1819, false),
        ) as kotlinx.serialization.json.JsonObject
        val outbound = (json["outbounds"] as kotlinx.serialization.json.JsonArray)[0]
            as kotlinx.serialization.json.JsonObject
        assertEquals("hysteria", outbound["protocol"]!!.toString().trim('"'))
        val settings = outbound["settings"] as kotlinx.serialization.json.JsonObject
        assertEquals(2, settings["version"]!!.toString().toInt())
        assertEquals("hy.example.com", settings["address"]!!.toString().trim('"'))
        assertEquals(443, settings["port"]!!.toString().toInt())
        val stream = outbound["streamSettings"] as kotlinx.serialization.json.JsonObject
        assertEquals("hysteria", stream["network"]!!.toString().trim('"'))
        assertEquals("tls", stream["security"]!!.toString().trim('"'))
        val tls = stream["tlsSettings"] as kotlinx.serialization.json.JsonObject
        assertEquals("cdn.example.com", tls["serverName"]!!.toString().trim('"'))
        val hy = stream["hysteriaSettings"] as kotlinx.serialization.json.JsonObject
        assertEquals("pw", hy["auth"]!!.toString().trim('"'))
    }

    // ------------------------------------------------- protocol locations ----

    @Test
    fun exitChoicesFollowTheCoreRules() {
        // MASQUE/MiM reach DE through the handshake helper.
        assertEquals(listOf("DE"), Countries.exitChoices(Method.MASQUE))
        assertEquals(listOf("DE"), Countries.exitChoices(Method.MIM))
        // gool rides its public NAT64 list.
        assertEquals(Countries.NAT64_CHOICES, Countries.exitChoices(Method.GOOL))
        // The Psiphon family picks from Psiphon's own region list.
        assertEquals(Countries.PSIPHON_REGIONS, Countries.exitChoices(Method.PSIPHON))
        assertEquals(Countries.PSIPHON_REGIONS, Countries.exitChoices(Method.PSIPHON_ONLY))
        // Everything else has no positive exit pick.
        assertTrue(Countries.exitChoices(Method.WG).isEmpty())
        assertTrue(Countries.exitChoices(Method.TOR).isEmpty())
        assertTrue(Countries.exitChoices(Method.VLESS).isEmpty())
        assertTrue(Countries.exitChoices(Method.SS).isEmpty())
        assertTrue(Countries.exitChoices(Method.HYSTERIA2).isEmpty())
    }

    @Test
    fun perCountryProtocolBadgesAreHonest() {
        assertTrue(Countries.exitProtocols("DE").containsAll(listOf(Method.MASQUE, Method.MIM)))
        assertTrue(Countries.exitProtocols("NL").contains(Method.GOOL))
        assertTrue(Countries.exitProtocols("US").contains(Method.GOOL))
        assertTrue(Countries.exitProtocols("US").contains(Method.PSIPHON))
        assertTrue(Countries.exitProtocols("IR").isEmpty())
        assertTrue(Countries.exitProtocols("TR").contains(Method.PSIPHON))
        // The method-aware reachability answer matches the lists.
        assertTrue(Countries.methodReaches(Method.GOOL, "NL"))
        assertTrue(!Countries.methodReaches(Method.GOOL, "DE"))
        assertTrue(Countries.methodReaches(Method.PSIPHON, "TR"))
        assertTrue(!Countries.methodReaches(Method.MASQUE, "US"))
    }
}
