package com.aethergui.app.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.net.URLDecoder
import java.util.Base64

/**
 * v1.0.20, injected from PattNG: the Xray engine bridge.
 *
 * - [config] renders the outbound the bundled libxray.so dials, with the one
 *   SOCKS5 inbound the rest of the app already speaks (tun2socks, stats,
 *   health monitor all keep working unchanged).
 * - [parseLink] swallows the share links every Iranian provider hands out -
 *   vless://, trojan://, vmess:// (base64 JSON), PattNG's daily bread, and
 *   since v1.0.22 also ss:// (SIP002 + legacy) and hysteria2:// / hy2://.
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
     * sniffing on so routing/log lines show real domains) and the outbound
     * described by the profile. Freedom outbound as a safety net.
     *
     * v1.0.22, the protocol-combination option (the standard way): [hop] is
     * another saved Xray-family profile the main outbound tunnels THROUGH -
     * the documented Xray chaining mechanism. The hop rides in `outbounds`
     * under its own tag and the main outbound carries `proxySettings` with
     * that tag; no other field changes, so the config stays a plain, stock
     * Xray document any other client can read. Only TCP-stream protocols can
     * chain (see [Method.chainableTcp]) and the hop is ignored when it is
     * itself chained - one layer, exactly like Xray's own dialerProxy.
     */
    fun config(profile: Profile, port: Int, bindAll: Boolean, hop: Profile? = null): JsonObject {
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
        // A hop only counts when it is a complete, dialable, TCP-based
        // outbound - a half-entered server or a hysteria2 hop (QUIC) would
        // silently break the chain, so the config falls back to direct.
        val usableHop = hop?.takeIf {
            it.method.chainableTcp &&
                it !== profile &&
                it.xrayAddress.isNotBlank() && it.xrayPort > 0 &&
                it.chainProfileId.isBlank() // single layer: no hop-of-a-hop
        }?.let { outboundFor(it, "hop") }
        val main = outboundFor(profile, "proxy")
        val outbound = if (usableHop != null) {
            JsonObject(main + ("proxySettings" to buildJsonObject { put("tag", "hop") }))
        } else {
            main
        }
        val freedom = buildJsonObject {
            put("tag", "direct")
            put("protocol", "freedom")
        }
        return buildJsonObject {
            put("log", buildJsonObject { put("loglevel", "warning") })
            put("inbounds", buildJsonArray { add(inbound) })
            put("outbounds", buildJsonArray {
                add(outbound)
                usableHop?.let { add(it) }
                add(freedom)
            })
        }
    }

    /** The JSON text handed to `xray run -c`. */
    fun configJson(profile: Profile, port: Int, bindAll: Boolean, hop: Profile? = null): String =
        Json.encodeToString(JsonObject.serializer(), config(profile, port, bindAll, hop))

    /**
     * One Xray outbound: the protocol/settings pair for [p.method] plus its
     * streamSettings, under [tag] ("proxy" for the main outbound, "hop" for
     * the chain hop). The body is the v1.0.20 renderer, verbatim.
     */
    private fun outboundFor(p: Profile, tag: String): JsonObject {
        val security = effectiveSecurity(p)
        val fp = fingerprintArg(p)
        val stream = buildJsonObject {
            put("network", when (p.xrayTransport) {
                XrayTransport.TCP -> "tcp"
                XrayTransport.WS -> "ws"
                XrayTransport.GRPC -> "grpc"
                XrayTransport.XHTTP -> "xhttp"
                XrayTransport.HTTPUPGRADE -> "httpupgrade"
            })
            when (security) {
                XraySecurity.TLS -> {
                    put("security", "tls")
                    put("tlsSettings", buildJsonObject {
                        put("serverName", p.xraySni)
                        put("allowInsecure", p.xrayInsecure)
                        if (fp.isNotEmpty()) put("fingerprint", fp)
                        if (p.xrayAlpn.isNotBlank()) {
                            put("alpn", buildJsonArray {
                                p.xrayAlpn.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                                    .forEach { add(it) }
                            })
                        }
                        // v1.0.20 (PattNG): the TLS 1.3 cipher suite list.
                        if (p.xrayCipherSuites.isNotBlank()) {
                            put("cipherSuites", p.xrayCipherSuites)
                        }
                    })
                }
                XraySecurity.REALITY -> {
                    put("security", "reality")
                    put("realitySettings", buildJsonObject {
                        put("serverName", p.xraySni)
                        put("publicKey", p.xrayPbk)
                        put("shortId", p.xraySid)
                        if (p.xraySpx.isNotBlank()) put("spiderX", p.xraySpx)
                        if (fp.isNotEmpty()) put("fingerprint", fp)
                    })
                }
                else -> put("security", "none")
            }
            when (p.xrayTransport) {
                XrayTransport.WS -> put("wsSettings", buildJsonObject {
                    val raw = p.xrayPath.ifBlank { "/" }
                    val q = raw.indexOf('?')
                    if (q >= 0) {
                        put("path", raw.substring(0, q))
                        put("headers", buildJsonObject {
                            put("Host", p.xrayHost.ifBlank { p.xraySni })
                        })
                        // Xray wants ed-early params on settings.settings.payload;
                        // the plain query rides through as well.
                        put("settings", buildJsonObject { put("payload", raw.substring(q + 1)) })
                    } else {
                        put("path", raw)
                        if (p.xrayHost.isNotBlank()) {
                            put("headers", buildJsonObject { put("Host", p.xrayHost) })
                        }
                    }
                })
                XrayTransport.GRPC -> put("grpcSettings", buildJsonObject {
                    put("serviceName", p.xrayPath)
                    if (p.xrayHost.isNotBlank()) put("authority", p.xrayHost)
                    put("multiMode", false)
                })
                XrayTransport.XHTTP -> put("xhttpSettings", buildJsonObject {
                    put("path", p.xrayPath.ifBlank { "/" })
                    if (p.xrayHost.isNotBlank()) put("host", p.xrayHost)
                    put("mode", "auto")
                })
                XrayTransport.HTTPUPGRADE -> put("httpupgradeSettings", buildJsonObject {
                    put("path", p.xrayPath.ifBlank { "/" })
                    if (p.xrayHost.isNotBlank()) put("host", p.xrayHost)
                })
                else -> {}
            }
        }
        return buildJsonObject {
            put("tag", tag)
            when (p.method) {
                Method.VLESS -> {
                    put("protocol", "vless")
                    put("settings", buildJsonObject {
                        put("vnext", buildJsonArray {
                            add(buildJsonObject {
                                put("address", p.xrayAddress)
                                put("port", p.xrayPort)
                                put("users", buildJsonArray {
                                    add(buildJsonObject {
                                        put("id", p.xrayId)
                                        put("encryption", "none")
                                        put("level", 0)
                                        if (p.xrayFlow.isNotBlank()) put("flow", p.xrayFlow)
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
                                put("address", p.xrayAddress)
                                put("port", p.xrayPort)
                                put("password", p.xrayId)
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
                                put("address", p.xrayAddress)
                                put("port", p.xrayPort)
                                put("users", buildJsonArray {
                                    add(buildJsonObject {
                                        put("id", p.xrayId)
                                        put("alterId", p.xrayAlterId)
                                        put("security", p.xrayCipher)
                                        put("level", 0)
                                    })
                                })
                            })
                        })
                    })
                }
                // v1.0.22: Shadowsocks rides the same Xray core - one server
                // entry, the cipher straight from the share link (AEAD and
                // 2022-blake3 names pass through verbatim, Xray owns the list).
                Method.SS -> {
                    put("protocol", "shadowsocks")
                    put("settings", buildJsonObject {
                        put("servers", buildJsonArray {
                            add(buildJsonObject {
                                put("address", p.xrayAddress)
                                put("port", p.xrayPort)
                                put("method", p.xrayCipher.ifBlank { "aes-256-gcm" })
                                put("password", p.xrayId)
                                put("uot", true)
                                put("iv_check", true)
                            })
                        })
                    })
                }
                // v1.0.22: Hysteria2 rides the QUIC transport the core exposes
                // as protocol "hysteria" + streamSettings.network "hysteria"
                // with hysteriaSettings {version 2, auth}. TLS with alpn h3 is
                // mandatory - the handshake IS QUIC.
                Method.HYSTERIA2 -> {
                    put("protocol", "hysteria")
                    put("settings", buildJsonObject {
                        put("version", 2)
                        put("address", p.xrayAddress)
                        put("port", p.xrayPort)
                    })
                }
                else -> {}
            }
            put("streamSettings", when (p.method) {
                Method.HYSTERIA2 -> buildJsonObject {
                    put("network", "hysteria")
                    put("security", "tls")
                    put("tlsSettings", buildJsonObject {
                        put("serverName", p.xraySni.ifBlank { p.xrayAddress })
                        put("allowInsecure", p.xrayInsecure)
                        put("alpn", buildJsonArray { add("h3") })
                    })
                    put("hysteriaSettings", buildJsonObject {
                        put("version", 2)
                        put("auth", p.xrayId)
                    })
                }
                else -> stream
            })
        }
    }

    // ------------------------------------------------------------- links --

    /** True when [text] looks like a share link this parser owns.
     *  v1.0.22: ss:// and hysteria2:// / hy2:// joined the family - a
     *  subscription that mixes protocols imports whole now. */
    fun isXrayLink(text: String): Boolean {
        val t = text.trim().lowercase()
        return t.startsWith("vless://") || t.startsWith("trojan://") ||
            t.startsWith("vmess://") || t.startsWith("ss://") ||
            t.startsWith("hysteria2://") || t.startsWith("hy2://")
    }

    /**
     * Parses vless:// / trojan:// / vmess:// / ss:// / hysteria2:// into a
     * [Profile]; null when the payload is not one of them or it makes no
     * sense (no host, no id).
     */
    fun parseLink(text: String): Profile? = runCatching {
        val raw = text.trim()
        val lower = raw.lowercase()
        when {
            lower.startsWith("vmess://") -> parseVmess(raw)
            lower.startsWith("vless://") -> parseQueryLink(raw, Method.VLESS)
            lower.startsWith("trojan://") -> parseQueryLink(raw, Method.TROJAN)
            lower.startsWith("ss://") -> parseSs(raw)
            lower.startsWith("hysteria2://") || lower.startsWith("hy2://") -> parseHysteria2(raw)
            else -> null
        }
    }.getOrNull()

    /**
     * v1.0.22: ss:// both shapes the ecosystem hands out.
     *
     *  - SIP002: ss://base64url(method:password)@host:port?sni=..#name - the
     *    userinfo may also be plain "method:password" percent-encoded;
     *  - legacy: ss://base64(method:password@host:port)#name - everything
     *    rides in one blob.
     *
     * The password lands in [Profile.xrayId] and the cipher in
     * [Profile.xrayCipher], exactly how the editor and the outbound
     * renderer read them back.
     */
    private fun parseSs(raw: String): Profile? {
        val body = raw.substringAfter("://")
        val fragment = body.substringAfter('#', "")
        val name = safePercentDecode(fragment).ifBlank { "Shadowsocks" }
        val main = body.substringBefore('#')
        val query = main.substringAfter('?', "")
        val hostPart = main.substringBefore('?')

        var methodPwd: Pair<String, String>? = null
        var hostport: String? = null
        if (hostPart.contains('@')) {
            val userinfoRaw = hostPart.substringBeforeLast('@')
            hostport = hostPart.substringAfterLast('@')
            // SIP002 base64 userinfo never contains ':'; plain userinfo does.
            // Checking that first avoids MimeDecoder silently ignoring ':'/'-'
            // and mangling plain/2022-blake3 credentials.
            val plainDecoded = safePercentDecode(userinfoRaw)
            val plain = if (plainDecoded.contains(':')) plainDecoded
                else decodeBase64Loose(userinfoRaw)?.takeIf { it.contains(':') } ?: plainDecoded
            if (plain.contains(':')) {
                methodPwd = plain.substringBefore(':') to plain.substringAfter(':')
            }
        } else {
            // legacy shape: the whole pre-fragment body is one base64 blob
            val blob = decodeBase64Loose(hostPart) ?: return null
            // method:password@host:port
            if (!blob.contains('@')) return null
            val userInfo = blob.substringBeforeLast('@')
            hostport = blob.substringAfterLast('@')
            if (userInfo.contains(':')) {
                methodPwd = userInfo.substringBefore(':') to userInfo.substringAfter(':')
            }
        }
        val (host, port) = parseHostPort(hostport ?: return null) ?: return null
        if (host.isBlank() || port <= 0) return null
        val mp = methodPwd ?: return null
        if (mp.first.isBlank() || mp.second.isBlank()) return null
        val q = parseQuery(query)
        if (!q["plugin"].isNullOrBlank()) return null // unsupported; do not import a broken config
        return Profile(
            id = java.util.UUID.randomUUID().toString(),
            name = name,
            method = Method.SS,
            xrayAddress = host,
            xrayPort = port,
            xrayId = mp.second,
            xrayCipher = mp.first,
            // A SIP002 ?sni= with TLS plugins is rare; keep it so the config
            // round-trips, the outbound ignores it for plain ss.
            xraySni = q["sni"] ?: q["peer"] ?: "",
            xrayInsecure = q["allowInsecure"] == "1" || q["insecure"] == "1",
        )
    }

    /** base64 that accepts url-safe and missing padding; null when not b64. */
    private fun decodeBase64Loose(text: String): String? = runCatching {
        val normalized = text.replace('-', '+').replace('_', '/')
        val padded = normalized + "=".repeat((4 - normalized.length % 4) % 4)
        String(Base64.getMimeDecoder().decode(padded), Charsets.UTF_8)
    }.getOrNull()

    /**
     * v1.0.22: hysteria2://password@host:port/?sni=..&insecure=1&obfs=salamander
     * &obfs-password=..#name (hy2:// is the alias). The password lands in
     * [Profile.xrayId]; obfs fields are kept losslessly even though the
     * bundled core does not speak salamander - the connect log says so
     * honestly instead of failing silently.
     */
    private fun parseHysteria2(raw: String): Profile? {
        val body = raw.substringAfter("://")
        val fragment = body.substringAfter('#', "")
        val name = safePercentDecode(fragment).ifBlank { "Hysteria2" }
        val main = body.substringBefore('#')
        val query = main.substringAfter('?', "")
        val hostPart = main.substringBefore('?')
        val userinfo = safePercentDecode(hostPart.substringBeforeLast('@'))
        val hostport = hostPart.substringAfterLast('@', "")
        if (hostport.isBlank() || userinfo.isBlank()) return null
        val (host, port) = parseHostPort(hostport) ?: return null
        if (host.isBlank()) return null
        val q = parseQuery(query)
        return Profile(
            id = java.util.UUID.randomUUID().toString(),
            name = name,
            method = Method.HYSTERIA2,
            xrayAddress = host,
            xrayPort = q["mport"]?.substringBefore('-')?.substringBefore(',')?.toIntOrNull()?.takeIf { it in 1..65535 } ?: port,
            xrayId = userinfo,
            xraySni = q["sni"] ?: q["peer"] ?: "",
            xrayInsecure = q["insecure"] == "1" || q["allowInsecure"] == "1",
            xrayObfs = q["obfs"] ?: "",
            xrayObfsPassword = q["obfs-password"] ?: "",
        )
    }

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
        val name = safePercentDecode(fragment).ifBlank { method.methodLabel }
        val main = body.substringBefore('#')
        val query = main.substringAfter('?', "")
        val hostPart = main.substringBefore('?')
        // The userinfo is percent-encoded in the wild (Trojan passwords with
        // special characters) - decode it or the server sees %40, not @.
        val userinfo = safePercentDecode(hostPart.substringBeforeLast('@'))
        val hostport = hostPart.substringAfterLast('@', "")
        if (hostport.isBlank() || userinfo.isBlank()) return null
        val (host, port) = parseHostPort(hostport) ?: return null
        if (host.isBlank()) return null
        val q = parseQuery(query)
        val security = when (q["security"]?.lowercase()) {
            "tls" -> XraySecurity.TLS
            "reality" -> XraySecurity.REALITY
            "none" -> XraySecurity.NONE
            else -> XraySecurity.AUTO
        }
        val transport = when (q["type"]?.lowercase()) {
            "ws" -> XrayTransport.WS
            "grpc" -> XrayTransport.GRPC
            "xhttp", "splithttp" -> XrayTransport.XHTTP
            "httpupgrade" -> XrayTransport.HTTPUPGRADE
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
            xraySni = q["sni"] ?: q["peer"] ?: "",
            xrayHost = q["authority"] ?: q["host"] ?: "",
            xrayPath = q["serviceName"] ?: q["path"] ?: "",
            xrayFp = fp,
            xrayAlpn = q["alpn"] ?: "",
            xrayCipherSuites = q["cipherSuites"] ?: "",
            xrayPbk = q["pbk"] ?: "",
            xraySid = q["sid"] ?: "",
            xraySpx = q["spx"] ?: "",
            xrayInsecure = q["allowInsecure"] in setOf("1", "true") || q["insecure"] in setOf("1", "true"),
        )
    }

    /** vmess:// + base64(JSON) with the v2rayNG field names. */
    private fun parseVmess(raw: String): Profile? {
        val payload = raw.substringAfter("://").substringBefore('#').trim()
        val decoded = decodeBase64Loose(payload) ?: return null
        val json = Json.parseToJsonElement(decoded).let { it as? JsonObject } ?: return null
        fun str(key: String): String = (json[key] as? JsonPrimitive)?.contentOrNull ?: ""
        val host = str("add")
        val port = str("port").toIntOrNull() ?: return null
        val id = str("id")
        if (host.isBlank() || id.isBlank() || port !in 1..65535) return null
        val security = when (str("tls").lowercase()) {
            "tls" -> XraySecurity.TLS
            "reality" -> XraySecurity.REALITY
            "none" -> XraySecurity.NONE
            else -> XraySecurity.AUTO
        }
        val transport = when (str("net").lowercase()) {
            "ws" -> XrayTransport.WS
            "grpc" -> XrayTransport.GRPC
            "xhttp", "splithttp" -> XrayTransport.XHTTP
            "httpupgrade" -> XrayTransport.HTTPUPGRADE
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
            xrayAlterId = str("aid").toIntOrNull() ?: 0,
            xraySecurity = security,
            xrayTransport = transport,
            xraySni = str("sni").ifBlank { str("peer") },
            xrayHost = str("authority").ifBlank { str("host") },
            xrayPath = str("serviceName").ifBlank { str("path") },
            xrayFp = fp,
            xrayAlpn = str("alpn"),
            xrayCipherSuites = str("cipherSuites"),
            xrayInsecure = str("verify_cert") == "false" || str("allowInsecure") == "1" || str("insecure") == "1",
        )
    }

    /** Builds the canonical share link for an Xray profile.
     *  v1.0.22: ss:// (SIP002) and hysteria2:// round-trip too, so a mixed
     *  list shares back to any client losslessly. */
    fun shareLink(p: Profile): String = when (p.method) {
        Method.VMESS -> {
            val json = buildJsonObject {
                put("v", "2")
                put("ps", p.name)
                put("add", p.xrayAddress)
                put("port", "${p.xrayPort}")
                put("id", p.xrayId)
                put("aid", "${p.xrayAlterId}")
                put("scy", p.xrayCipher)
                put("net", when (p.xrayTransport) {
                    XrayTransport.WS -> "ws"
                    XrayTransport.GRPC -> "grpc"
                    XrayTransport.XHTTP -> "xhttp"
                    XrayTransport.HTTPUPGRADE -> "httpupgrade"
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
                XrayTransport.XHTTP -> "xhttp"
                XrayTransport.HTTPUPGRADE -> "httpupgrade"
                else -> "tcp"
            }
            if (p.xrayHost.isNotBlank()) q += "host=${enc(p.xrayHost)}"
            if (p.xrayPath.isNotBlank()) q += (if (p.xrayTransport == XrayTransport.GRPC) "serviceName=" else "path=") + enc(p.xrayPath)
            if (p.xrayAlpn.isNotBlank()) q += "alpn=${enc(p.xrayAlpn)}"
            if (p.xrayCipherSuites.isNotBlank()) q += "cipherSuites=${enc(p.xrayCipherSuites)}"
            if (p.xrayInsecure) q += "allowInsecure=1"
            val userinfo = enc(p.xrayId)
            "$scheme://$userinfo@${p.xrayAddress}:${p.xrayPort}?${q.joinToString("&")}#${enc(p.name)}"
        }
        // SIP002: base64url(method:password) keeps every special character out
        // of the userinfo without a single percent-escape ambiguity.
        Method.SS -> {
            val b64 = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("${p.xrayCipher}:${p.xrayId}".toByteArray(Charsets.UTF_8))
            "ss://$b64@${p.xrayAddress}:${p.xrayPort}#${enc(p.name)}"
        }
        Method.HYSTERIA2 -> {
            val q = mutableListOf<String>()
            if (p.xraySni.isNotBlank()) q += "sni=${enc(p.xraySni)}"
            if (p.xrayInsecure) q += "insecure=1"
            if (p.xrayObfs.isNotBlank()) q += "obfs=${enc(p.xrayObfs)}"
            if (p.xrayObfsPassword.isNotBlank()) q += "obfs-password=${enc(p.xrayObfsPassword)}"
            val tail = if (q.isEmpty()) "" else "?${q.joinToString("&")}"
            "hysteria2://${enc(p.xrayId)}@${p.xrayAddress}:${p.xrayPort}$tail#${enc(p.name)}"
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
        // v1.0.22 health fix: a URI path may ride along after the authority
        // (hysteria2 links are always written "host:443/?sni=.."); anything
        // from the first "/" onward is not host:port, and a port parsed as
        // "443/" silently failed before. The bracketed IPv6 shape strips the
        // path only after the closing bracket.
        val cleaned = if (hostport.startsWith("[")) {
            val close = hostport.indexOf(']')
            if (close < 0) hostport
            else hostport.substring(0, close + 1) + hostport.substring(close + 1).substringBefore('/')
        } else {
            hostport.substringBefore('/')
        }
        if (cleaned.startsWith("[")) {
            val close = cleaned.indexOf(']')
            if (close < 0) return null
            val host = cleaned.substring(1, close)
            val after = cleaned.substring(close + 1)
            if (after.startsWith(':')) {
                val port = after.substring(1).toIntOrNull() ?: return null
                if (port <= 0) return null
                return host to port
            }
            return host to 443
        }
        val colon = cleaned.lastIndexOf(':')
        if (colon >= 0) {
            val rawPort = cleaned.substring(colon + 1)
            // Hysteria2 port hopping: host:20000-50000 or host:443,8443.
            val port = rawPort.substringBefore('-').substringBefore(',').toIntOrNull()
            if (port != null && port in 1..65535) {
                return cleaned.substring(0, colon) to port
            }
            if (rawPort.isNotBlank() && rawPort.all { it.isDigit() }) return null
        }
        // No port at all - the family's standard port instead of a rejection.
        return cleaned to 443
    }

    private fun parseQuery(query: String): Map<String, String> =
        query.split('&').mapNotNull {
            if (it.isBlank()) null
            else it.split('=', limit = 2).let { p ->
                p[0] to (p.getOrNull(1)?.let { v -> safeFormDecode(v) } ?: "")
            }
        }.toMap()

    /** Percent-decode without form '+' semantics; invalid % stays literal. */
    private fun safePercentDecode(value: String): String {
        val bytes = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '%' && i + 2 < value.length) {
                val hex = value.substring(i + 1, i + 3).toIntOrNull(16)
                if (hex != null) { bytes.write(hex); i += 3; continue }
            }
            bytes.write(c.toString().toByteArray(Charsets.UTF_8)); i++
        }
        return String(bytes.toByteArray(), Charsets.UTF_8)
    }

    private fun safeFormDecode(value: String): String =
        safePercentDecode(value.replace('+', ' '))

    private inline fun <reified T : Enum<T>> enumOr(value: String?, fallback: T): T {
        val normalized = value?.trim()?.uppercase()?.replace('-', '_') ?: ""
        return runCatching { enumValueOf<T>(normalized) }.getOrDefault(fallback)
    }
}
