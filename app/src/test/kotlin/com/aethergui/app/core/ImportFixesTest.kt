package com.aethergui.app.core

import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ImportFixesTest {
    @Test fun fingerprintAndGrpcAndCase() {
        val p = XrayConfig.parseLink("vless://id@example.com:443?security=TLS&type=GRPC&serviceName=svc&authority=auth.example&fp=firefox#DE 50%")!!
        assertEquals(XrayFingerprint.FIREFOX, p.xrayFp)
        assertEquals(XrayTransport.GRPC, p.xrayTransport)
        assertEquals("svc", p.xrayPath)
        assertEquals("auth.example", p.xrayHost)
        assertEquals("DE 50%", p.name)
    }
    @Test fun xhttpAndNoDoubleDecode() {
        val p = XrayConfig.parseLink("vless://id@example.com:443?security=tls&type=xhttp&path=%2F100%25&host=h.example#x")!!
        assertEquals(XrayTransport.XHTTP, p.xrayTransport)
        assertEquals("/100%", p.xrayPath)
    }
    @Test fun trojanPasswordAtAndPlus() {
        val p = XrayConfig.parseLink("trojan://p@ss+word@example.com:443?security=tls#t")!!
        assertEquals("p@ss+word", p.xrayId)
        assertEquals("example.com", p.xrayAddress)
    }
    @Test fun vmessFragmentAidAndEscapedName() {
        val json = """{"ps":"a \"quoted\" node","add":"ex.com","port":443,"id":"uuid","aid":64,"net":"ws","path":"/p","tls":"tls"}"""
        val body = Base64.getUrlEncoder().withoutPadding().encodeToString(json.toByteArray())
        val p = XrayConfig.parseLink("vmess://$body#remark")!!
        assertEquals(64, p.xrayAlterId)
        assertEquals("a \"quoted\" node", p.name)
    }
    @Test fun hy2PortRangeAndSsPlain2022() {
        val hy = XrayConfig.parseLink("hy2://pw@example.com:20000-50000?sni=cdn.example#h")!!
        assertEquals(20000, hy.xrayPort)
        val ss = XrayConfig.parseLink("ss://2022-blake3-aes-256-gcm:cGFzc3dvcmQ=@example.com:8388#s")!!
        assertEquals("2022-blake3-aes-256-gcm", ss.xrayCipher)
    }
    @Test fun bomDoubleBase64AndVariants() {
        val ws = "vless://id@example.com:443?security=tls&type=ws&path=%2Fws#ws"
        val grpc = "vless://id@example.com:443?security=tls&type=grpc&serviceName=svc#grpc"
        val once = Base64.getEncoder().encodeToString("$ws\n$grpc\ntuic://x@example.com:443#no".toByteArray())
        val twice = Base64.getEncoder().encodeToString(once.toByteArray())
        val report = Subscriptions.parseReport("\uFEFF$twice")
        assertEquals(2, report.profiles.size)
        assertEquals(1, report.failedLines)
        assertEquals(1, report.unsupportedSchemes["tuic"])
        assertTrue(Subscriptions.dedupeKey(report.profiles[0]) != Subscriptions.dedupeKey(report.profiles[1]))
    }
    @Test fun normalizeAndFormatErrors() {
        assertEquals("https://panel.example.com/sub/abc", Subscriptions.normalizeUrl("panel.example.com/sub/abc"))
        assertEquals("clash", Subscriptions.parseReport("proxies:\nproxy-groups:").formatError)
        assertNotNull(Subscriptions.parseReport("<html>blocked</html>").formatError)
    }
    @Test fun sanitizeExitLocReachableOnly() {
        assertEquals("DE", Countries.sanitizeExitLoc(Method.MASQUE, "DE,FR,US"))
        assertEquals("NL,GB", Countries.sanitizeExitLoc(Method.GOOL, "NL,DE,GB"))
        assertEquals("!IR", Countries.sanitizeExitLoc(Method.MASQUE, "!IR"))
    }
}
