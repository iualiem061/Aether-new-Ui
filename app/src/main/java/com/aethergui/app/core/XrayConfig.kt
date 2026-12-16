package com.aethergui.app.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.URLDecoder
import java.util.Base64

/**
 * v1.0.20, injected from PattNG: the Xray engine bridge.
 *
 * - [config] renders the outbound the bundled libxray.so dials, with the one
 *   SOCKS5 inbound the rest of the app already speaks (tun2socks, stats,
 *   health monitor all keep working unchanged).
 * - [parseLink] swallows the share links every Iranian provider hands out -
 *   vless://, trojan:// and vmess:// (base64 JSON), PattNG's daily bread.
 * - [shareLink] writes the same links back out, so a config can be shared
 *   to PattNG or any other client losslessly.
 */
object XrayConfig {

    /** Effective stream security: AUTO upgrades to TLS/REALITY from the fields. */
    private fun effectiveSecurity(p: Profile): XraySecurity = when (p.xraySecurity) {
        XraySecurity.AUTO -> when {
            p.xrayPbk.isNotBlank() -> XraySecurity.REALITY
            p.xraySni.isNotBlank() -> XraySecurity.TLS
            else -> XraySecurity.NONE
        }
        else -> p.xraySecurity
    }

    /** The uTLS fingerprint string; empty = the Go TLS default (PattNG's unsafe). */
    private fun fingerprintArg(p: Profile): String = when (p.xrayFp) {
        XrayFingerprint.NONE -> ""
        else -> p.xrayFp.name.lowercase().replace("_", "")
    }

    /**
     * The full Xray JSON for [profile]: one SOCKS inbound on [port] (UDP on,
     * sniffing on so routing/log lines show real domains) and the single
     * outbound described by the profile. Freedom outbound as a safety net.
     */
    fun config(profile: Profile, port: Int, bindAll: Boolean): JsonObject {
        val listen = if (bindAll) "0.0.0.0" else "127.0.0.1"
        val inbound = buildJsonObject {
            put("tag", "socks-in")
            put("port", port)
            put("listen", listen)
            put("protocol", "socks")
            put("settings", buildJsonObject {
                put("udp", true)
                put("auth", "noauth")
            })
            put("sniffing", buildJsonObject {
                put("enabled", true)
                put("destOverride", buildJsonArray { add("http"); add("tls") })
            })
        }
        val security = effectiveSecurity(profile)
        val fp = fingerprintArg(profile)
        val stream = buildJsonObject {
            put("network", when (profile.xrayTransport) {
                XrayTransport.TCP -> "tcp"
                XrayTransport.WS -> "ws"
                XrayTransport.GRPC -> "grpc"
            })
            when (security) {
                XraySecurity.TLS -> {
                    put("security", "tls")
                    put("tlsSettings", buildJsonObject {
                        put("serverName", profile.xraySni)
                        put("allowInsecure", profile.xrayInsecure)
                        if (fp.isNotEmpty()) put("fingerprint", fp)
                        if (profile.xrayAlpn.isNotBlank()) {
                            put("alpn", buildJsonArray {
                                profile.xrayAlpn.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                                    .forEach { add(it) }
                            })
                        }
                        // v1.0.20 (PattNG): the TLS 1.3 cipher suite list.
                        if (profile.xrayCipherSuites.isNotBlank()) {
                            put("cipherSuites", profile.xrayCipherSuites)
                        }
                    })
                }
                XraySecurity.REALITY -> {
                    put("security", "reality")
                    put("realitySettings", buildJsonObject {
                        put("serverName", profile.xraySni)
                        put("publicKey", profile.xrayPbk)
                        put("shortId", profile.xraySid)
                        if (profile.xraySpx.isNotBlank()) put("spiderX", profile.xraySpx)
                        if (fp.isNotEmpty()) put("fingerprint", fp)
                    })
                }
                else -> put("security", "none")
            }
            when (profile.xrayTransport) {
                XrayTransport.WS -> put("wsSettings", buildJsonObject {
                    val raw = profile.xrayPath.ifBlank { "/" }
                    val q = raw.indexOf('?')
                    if (q >= 0) {
                        put("path", raw.substring(0, q))
                        put("headers", buildJsonObject {
                            put("Host", profile.xrayHost.ifBlank { profile.xraySni })
                        })
                        // Xray wants ed-early params on settings.settings.payload;
                        // the plain query rides through as well.
                        put("settings", buildJsonObject { put("payload", raw.substring(q + 1)) })
                    } else {
                        put("path", raw)
                        if (profile.xrayHost.isNotBlank()) {
                            put("headers", buildJsonObject { put("Host", profile.xrayHost) })
                        }
                    }
                })
                XrayTransport.GRPC -> put("grpcSettings", buildJsonObject {
                    put("serviceName", profile.xrayPath)
                    put("multiMode", false)
                })
                else -> {}
            }
        }
        val outbound = buildJsonObject {
            put("tag", "proxy")
            when (profile.method) {
                Method.VLESS -> {
                    put("protocol", "vless")
                    put("settings", buildJsonObject {
                        put("vnext", buildJsonArray {
                            add(buildJsonObject {
                                put("address", profile.xrayAddress)
                                put("port", profile.xrayPort)
                                put("users", buildJsonArray {
                                    add(buildJsonObject {
                                        put("id", profile.xrayId)
                                        put("encryption", "none")
                                        put("level", 0)
                                        if (profile.xrayFlow.isNotBlank()) put("flow", profile.xrayFlow)
                                    })
                                })
                            })
                        })
                    })
                }
                Method.TROJAN -> {
                    put("protocol", "trojan")
                    put("settings", buildJsonObject {
                        put("servers", buildJsonArray {
                            add(buildJsonObject {
                                put("address", profile.xrayAddress)
                                put("port", profile.xrayPort)
                                put("password", profile.xrayId)
                                put("level", 0)
                            })
                        })
                    })
                }
                Method.VMESS -> {
                    put("protocol", "vmess")
                    put("settings", buildJsonObject {
                        put("vnext", buildJsonArray {
                            add(buildJsonObject {
                                put("address", profile.xrayAddress)
                                put("port", profile.xrayPort)
                                put("users", buildJsonArray {
                                    add(buildJsonObject {
                                        put("id", profile.xrayId)
                                        put("alterId", 0)
                                        put("security", profile.xrayCipher)
                                        put("level", 0)
                                    })
                                })
                            })
                        })
                    })
                }
                else -> {}
            }
            put("streamSettings", stream)
        }
        val freedom = buildJsonObject {
            put("tag", "direct")
            put("protocol", "freedom")
        }
        return buildJsonObject {
            put("log", buildJsonObject { put("loglevel", "warning") })
            put("inbounds", buildJsonArray { add(inbound) })
            put("outbounds", buildJsonArray { add(outbound); add(freedom) })
        }
    }

    /** The JSON text handed to `xray run -c`. */
    fun configJson(profile: Profile, port: Int, bindAll: Boolean): String =
        Json.encodeToString(JsonObject.serializer(), config(profile, port, bindAll))

    // ------------------------------------------------------------- links --

    /** True when [text] looks like a share link this parser owns. */
    fun isXrayLink(text: String): Boolean {
        val t = text.trim()
        return t.startsWith("vless://") || t.startsWith("trojan://") || t.startsWith("vmess://")
    }

    /**
     * Parses vless:// / trojan:// / vmess:// into a [Profile]; null when the
     * payload is not one of them or it makes no sense (no host, no id).
     */
    fun parseLink(text: String): Profile? = runCatching {
        val raw = text.trim()
        when {
            raw.startsWith("vmess://") -> parseVmess(raw)
            raw.startsWith("vless://") -> parseQueryLink(raw, Method.VLESS)
            raw.startsWith("trojan://") -> parseQueryLink(raw, Method.TROJAN)
            else -> null
        }
    }.getOrNull()

    /** vless://uuid@host:port?...#name and trojan://password@host:port?...#name.
     *  v1.0.22 health pass (the user's core-config audit): the userinfo was
     *  taken VERBATIM, so a percent-encoded Trojan password stayed encoded and
     *  the server refused the auth; the host parser also died on every link
     *  without a port and on bracketed IPv6. All three fixed. */
    private fun parseQueryLink(raw: String, method: Method): Profile? {
        val body = raw.substringAfter("://")
        // A '+' in a name fragment is a literal plus, not form-encoding space -
        // URLDecoder alone would turn "C++ Node" into "C  Node".
        val fragment = body.substringAfter('#', "")
        val name = URLDecoder.decode(fragment.replace("+", "%2B"), "UTF-8").ifBlank { method.methodLabel }
        val main = body.substringBefore('#')
        val query = main.substringAfter('?', "")
        val hostPart = main.substringBefore('?')
        // The userinfo is percent-encoded in the wild (Trojan passwords with
        // special characters) - decode it or the server sees %40, not @.
        val userinfo = URLDecoder.decode(hostPart.substringBefore('@'), "UTF-8")
        val hostport = hostPart.substringAfter('@', "")
        if (hostport.isBlank() || userinfo.isBlank()) return null
        val (host, port) = parseHostPort(hostport) ?: return null
        if (host.isBlank()) return null
        val q = parseQuery(query)
        val security = when (q["security"]) {
            "tls" -> XraySecurity.TLS
            "reality" -> XraySecurity.REALITY
            "none" -> XraySecurity.NONE
            else -> XraySecurity.AUTO
        }
        val transport = when (q["type"]) {
            "ws" -> XrayTransport.WS
            "grpc" -> XrayTransport.GRPC
            else -> XrayTransport.TCP
        }
        val fp = enumOr<XrayFingerprint>(q["fp"], XrayFingerprint.CHROME)
        return Profile(
            id = java.util.UUID.randomUUID().toString(),
            name = name,
            method = method,
            xrayAddress = host,
            xrayPort = port,
            xrayId = userinfo,
            xrayFlow = q["flow"] ?: "",
            xraySecurity = security,
            xrayTransport = transport,
            xraySni = q["sni"] ?: "",
            xrayHost = q["host"] ?: "",
            xrayPath = q["path"]?.let { URLDecoder.decode(it, "UTF-8") } ?: "",
            xrayFp = fp,
            xrayAlpn = q["alpn"]?.let { URLDecoder.decode(it, "UTF-8") } ?: "",
            xrayCipherSuites = q["cipherSuites"]?.let { URLDecoder.decode(it, "UTF-8") } ?: "",
            xrayPbk = q["pbk"] ?: "",
            xraySid = q["sid"] ?: "",
            xraySpx = q["spx"]?.let { URLDecoder.decode(it, "UTF-8") } ?: "",
            xrayInsecure = q["allowInsecure"] == "1" || q["allowInsecure"] == "true",
        )
    }

    /** vmess:// + base64(JSON) with the v2rayNG field names. */
    private fun parseVmess(raw: String): Profile? {
        val b64 = raw.substringAfter("vmess://")
            .trim()
            .replace('-', '+').replace('_', '/')
        val padded = b64 + "=".repeat((4 - b64.length % 4) % 4)
        val json = Json.parseToJsonElement(
            String(Base64.getDecoder().decode(padded), Charsets.UTF_8),
        ).let { it as? JsonObject } ?: return null
        fun str(key: String) = json[key]?.let {
            runCatching { it.toString().trim('"') }.getOrDefault("")
        } ?: ""
        val host = str("add")
        val port = str("port").toIntOrNull() ?: return null
        val id = str("id")
        if (host.isBlank() || id.isBlank()) return null
        val tls = str("tls")
        val security = when (tls) {
            "tls" -> XraySecurity.TLS
            "reality" -> XraySecurity.REALITY
            "none" -> XraySecurity.NONE
            else -> XraySecurity.AUTO
        }
        val transport = when (str("net")) {
            "ws" -> XrayTransport.WS
            "grpc" -> XrayTransport.GRPC
            else -> XrayTransport.TCP
        }
        val fp = enumOr<XrayFingerprint>(str("fp"), XrayFingerprint.CHROME)
        return Profile(
            id = java.util.UUID.randomUUID().toString(),
            name = str("ps").ifBlank { "VMess" },
            method = Method.VMESS,
            xrayAddress = host,
            xrayPort = port,
            xrayId = id,
            xrayCipher = str("scy").ifBlank { "auto" },
            xraySecurity = security,
            xrayTransport = transport,
            xraySni = str("sni"),
            xrayHost = str("host"),
            xrayPath = str("path"),
            xrayFp = fp,
            xrayAlpn = str("alpn"),
            xrayCipherSuites = str("cipherSuites"),
            xrayInsecure = str("verify_cert") == "false" || str("allowInsecure") == "1",
        )
    }

    /** Builds the canonical share link for an Xray profile. */
    fun shareLink(p: Profile): String = when (p.method) {
        Method.VMESS -> {
            val json = buildJsonObject {
                put("v", "2")
                put("ps", p.name)
                put("add", p.xrayAddress)
                put("port", "${p.xrayPort}")
                put("id", p.xrayId)
                put("aid", "0")
                put("scy", p.xrayCipher)
                put("net", when (p.xrayTransport) {
                    XrayTransport.WS -> "ws"
                    XrayTransport.GRPC -> "grpc"
                    else -> "tcp"
                })
                put("host", p.xrayHost)
                put("path", p.xrayPath)
                put("tls", when (effectiveSecurity(p)) {
                    XraySecurity.TLS -> "tls"
                    XraySecurity.REALITY -> "reality"
                    else -> ""
                })
                put("sni", p.xraySni)
                put("fp", fingerprintArg(p))
                put("alpn", p.xrayAlpn)
                if (p.xrayCipherSuites.isNotBlank()) put("cipherSuites", p.xrayCipherSuites)
            }
            val b64 = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(Json.encodeToString(JsonObject.serializer(), json).toByteArray(Charsets.UTF_8))
            "vmess://$b64"
        }
        Method.VLESS, Method.TROJAN -> {
            val scheme = if (p.method == Method.VLESS) "vless" else "trojan"
            val q = mutableListOf<String>()
            if (p.method == Method.VLESS) q += "encryption=none"
            q += "security=" + when (effectiveSecurity(p)) {
                XraySecurity.TLS -> "tls"
                XraySecurity.REALITY -> "reality"
                else -> "none"
            }
            if (p.xraySni.isNotBlank()) q += "sni=${enc(p.xraySni)}"
            val fp = fingerprintArg(p)
            if (fp.isNotEmpty()) q += "fp=$fp"
            if (p.xrayPbk.isNotBlank()) q += "pbk=${enc(p.xrayPbk)}"
            if (p.xraySid.isNotBlank()) q += "sid=${enc(p.xraySid)}"
            if (p.xraySpx.isNotBlank()) q += "spx=${enc(p.xraySpx)}"
            if (p.xrayFlow.isNotBlank()) q += "flow=${enc(p.xrayFlow)}"
            q += "type=" + when (p.xrayTransport) {
                XrayTransport.WS -> "ws"
                XrayTransport.GRPC -> "grpc"
                else -> "tcp"
            }
            if (p.xrayHost.isNotBlank()) q += "host=${enc(p.xrayHost)}"
            if (p.xrayPath.isNotBlank()) q += "path=${enc(p.xrayPath)}"
            if (p.xrayAlpn.isNotBlank()) q += "alpn=${enc(p.xrayAlpn)}"
            if (p.xrayCipherSuites.isNotBlank()) q += "cipherSuites=${enc(p.xrayCipherSuites)}"
            if (p.xrayInsecure) q += "allowInsecure=1"
            val userinfo = enc(p.xrayId)
            "$scheme://$userinfo@${p.xrayAddress}:${p.xrayPort}?${q.joinToString("&")}#${enc(p.name)}"
        }
        else -> ""
    }

    /** Percent-encoding, not form-encoding: a space is %20 everywhere so
     *  other clients (PattNG, v2rayNG) decode the shared links losslessly
     *  (v1.0.22 health pass - URLEncoder's "+" mangled values with spaces). */
    private fun enc(v: String) = java.net.URLEncoder.encode(v, "UTF-8").replace("+", "%20")

    /**
     * v1.0.22: host:port the way the links actually come - "[2001:db8::1]:443",
     * "example.com" (defaults to 443, the standard TLS port for this family)
     * and the classic "host:443" alike.
     */
    private fun parseHostPort(hostport: String): Pair<String, Int>? {
        if (hostport.startsWith("[")) {
            val close = hostport.indexOf(']')
            if (close < 0) return null
            val host = hostport.substring(1, close)
            val after = hostport.substring(close + 1)
            if (after.startsWith(':')) {
                val port = after.substring(1).toIntOrNull() ?: return null
                if (port <= 0) return null
                return host to port
            }
            return host to 443
        }
        val colon = hostport.lastIndexOf(':')
        if (colon >= 0) {
            val port = hostport.substring(colon + 1).toIntOrNull()
            if (port != null && port in 1..65535) {
                return hostport.substring(0, colon) to port
            }
        }
        // No port at all - the family's standard port instead of a rejection.
        return hostport to 443
    }

    private fun parseQuery(query: String): Map<String, String> =
        query.split('&').mapNotNull {
            if (it.isBlank()) null
            else it.split('=', limit = 2).let { p ->
                p[0] to (p.getOrNull(1)?.let { v -> URLDecoder.decode(v, "UTF-8") } ?: "")
            }
        }.toMap()

    private inline fun <reified T : Enum<T>> enumOr(value: String?, fallback: T): T =
        runCatching { enumValueOf<T>(value ?: "") }.getOrDefault(fallback)
}
