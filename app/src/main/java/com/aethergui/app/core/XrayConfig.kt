package com.aethergui.app.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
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
            // Trojan IS TLS by design: the many public trojan links that
            // omit security=/sni= entirely still expect a TLS handshake,
            // and rendering "none" for them could never connect. An
            // explicit security=none (trojan-over-plain-WS) is respected
            // above - only the absent/AUTO case upgrades.
            p.method == Method.TROJAN -> XraySecurity.TLS
            // xtls-rprx-vision only exists inside TLS/REALITY.
            p.xrayFlow.contains("vision", ignoreCase = true) -> XraySecurity.TLS
            else -> XraySecurity.NONE
        }
        else -> p.xraySecurity
    }

    /** True for an IP literal (v4 dotted or v6 with colons), not a domain. */
    private fun isIpLiteral(host: String): Boolean =
        host.contains(':') ||
            (host.count { it == '.' } == 3 && host.all { it.isDigit() || it == '.' })

    /**
     * The name TLS/REALITY presents. Public links routinely omit sni=
     * when the address itself is the domain (or carry only host=);
     * rendering serverName:"" then fails the handshake outright
     * ("either ServerName or InsecureSkipVerify must be specified")
     * or lands on the CDN's default vhost. Fall back sni -> host ->
     * address-when-domain, exactly what other clients do.
     */
    private fun serverNameFor(p: Profile): String =
        p.xraySni.ifBlank { p.xrayHost }
            .ifBlank { if (isIpLiteral(p.xrayAddress)) "" else p.xrayAddress }

    /** Host header / authority fallback: host -> sni -> address domain. */
    private fun hostHeaderFor(p: Profile): String =
        p.xrayHost.ifBlank { serverNameFor(p) }

    /**
     * Plaintext public VLESS/Trojan is SUPPORTED by the bundled core:
     * Xray v26.6.27, the last release before v26.7.11 forbade
     * unencrypted VLESS/Trojan outbounds to public addresses with no
     * opt-out. Public free lists are mostly plain WS configs, so the
     * compatible core is bundled deliberately (Aether core is a
     * separate binary and stays byte-identical to upstream v2.5.0).
     * Nothing is pre-marked unsupported; dead servers fail the real
     * traffic gate and report their real error.
     */
    enum class UnsupportedReason { PLAIN_VLESS_PUBLIC, PLAIN_TROJAN_PUBLIC }

    /** Always null with the bundled v26.6.27 core; kept so call sites
     *  (batch tester, chain hop, UI badge) share one verdict point if
     *  a future core forbids a shape again. */
    fun unsupportedReason(p: Profile): UnsupportedReason? = null

    /**
     * Validates a Hysteria2 UDP port-hopping spec ("443,8443",
     * "20000-30000", or a mix). Returns the normalized spec, or ""
     * when it is not a real hopping set. The bundled Xray v26.6.27
     * consumes this as finalmask.quicParams.udpHop.ports.
     */
    internal fun normalizePortSpec(raw: String): String {
        val text = raw.trim().replace(" ", "")
        if (text.isEmpty() || text.length > 128) return ""
        val parts = text.split(',').filter { it.isNotEmpty() }
        if (parts.isEmpty() || parts.size > 32) return ""
        var count = 0
        for (part in parts) {
            if ('-' in part) {
                val bounds = part.split('-')
                if (bounds.size != 2) return ""
                val lo = bounds[0].toIntOrNull() ?: return ""
                val hi = bounds[1].toIntOrNull() ?: return ""
                if (lo !in 1..65535 || hi !in lo..65535) return ""
                count += hi - lo + 1
            } else {
                val port = part.toIntOrNull() ?: return ""
                if (port !in 1..65535) return ""
                count++
            }
            if (count > 65535) return ""
        }
        return if (count > 1) parts.joinToString(",") else ""
    }

    /** First concrete port in a hopping spec, for display/screening. */
    internal fun firstPortInSpec(raw: String): Int? =
        normalizePortSpec(raw).substringBefore(',').substringBefore('-')
            .toIntOrNull()

    private fun hasVlessEncryption(p: Profile): Boolean {
        val cipher = p.xrayCipher.trim()
        return cipher.isNotEmpty() &&
            !cipher.equals("none", ignoreCase = true) &&
            !cipher.equals("auto", ignoreCase = true)
    }

    /**
     * The core's private/local exemption, mirrored: RFC1918, loopback
     * and link-local IPs, IPv6 unique-local, and local domain names
     * (no dot, or a local suffix). CGNAT 100.64.0.0/10 is NOT private
     * to the core (since v26.10.31) and a public domain is public
     * even if it happens to resolve locally - the core judges the
     * written address, so this does too.
     */
    internal fun isPrivateOrLocalAddress(rawAddress: String): Boolean {
        var host = rawAddress.trim().trimEnd('.')
        if (host.startsWith("[") && host.endsWith("]")) {
            host = host.substring(1, host.length - 1)
        }
        host = host.substringBefore('%') // strip an IPv6 zone id
        if (host.isEmpty()) return false
        parseIpv4(host)?.let { octets ->
            val (a, b) = octets[0] to octets[1]
            return a == 10 || a == 127 ||
                (a == 172 && b in 16..31) ||
                (a == 192 && b == 168) ||
                (a == 169 && b == 254)
        }
        if (host.contains(':')) {
            // IPv6 literal (a domain never contains a colon here).
            val lower = host.lowercase()
            if (lower == "::1") return true
            // IPv4-mapped form judges by the embedded IPv4 address.
            if (lower.startsWith("::ffff:")) {
                return isPrivateOrLocalAddress(lower.removePrefix("::ffff:"))
            }
            val first = lower.substringBefore(':').toIntOrNull(16) ?: return false
            return first in 0xFC00..0xFDFF || // fc00::/7 unique-local
                first in 0xFE80..0xFEBF // fe80::/10 link-local
        }
        val domain = host.lowercase()
        if (!domain.contains('.')) return true // "nas", "localhost", ...
        return listOf(
            ".lan", ".local", ".localdomain", ".internal",
            ".home.arpa", ".test", ".example", ".invalid", ".localhost",
        ).any { domain.endsWith(it) }
    }

    /** Four decimal octets, or null when [host] is not an IPv4 literal. */
    private fun parseIpv4(host: String): List<Int>? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val octets = parts.map { part ->
            if (part.isEmpty() || part.length > 3 || !part.all { it.isDigit() }) {
                return null
            }
            part.toInt().takeIf { it in 0..255 } ?: return null
        }
        return octets
    }

    /** The stored uTLS fingerprint string; empty = the Go TLS default. */
    private fun storedFingerprintArg(p: Profile): String = when (p.xrayFp) {
        XrayFingerprint.NONE -> ""
        else -> p.xrayFp.name.lowercase().replace("_", "")
    }

    /**
     * The fingerprint actually rendered. REALITY without a uTLS hello is
     * not a thing the core accepts happily (the handshake must mimic a
     * browser), so a link that omitted fp= - parsed as NONE, honestly -
     * still dials as chrome under REALITY. Plain TLS keeps NONE = Go
     * default, exactly what the link said.
     */
    private fun fingerprintArg(p: Profile, security: XraySecurity): String {
        val stored = storedFingerprintArg(p)
        return if (stored.isEmpty() && security == XraySecurity.REALITY) "chrome" else stored
    }

    /**
     * fp= from a share link: lowercase names in the wild ("chrome"), and
     * ABSENT means NONE - the old default-to-CHROME silently rewrote every
     * link that never asked for uTLS. Unknown/unsafe/golang also land on
     * NONE (PattNG's "unsafe" IS the Go default hello).
     */
    private fun parseFingerprint(value: String?): XrayFingerprint =
        when (value?.trim()?.lowercase()) {
            "chrome" -> XrayFingerprint.CHROME
            "firefox" -> XrayFingerprint.FIREFOX
            "safari" -> XrayFingerprint.SAFARI
            "ios" -> XrayFingerprint.IOS
            "android" -> XrayFingerprint.ANDROID
            "edge" -> XrayFingerprint.EDGE
            "random" -> XrayFingerprint.RANDOM
            "randomized" -> XrayFingerprint.RANDOMIZED
            else -> XrayFingerprint.NONE
        }

    /**
     * The full Xray JSON for [profile]: one SOCKS inbound on [port] (UDP on,
     * sniffing off - no domain routing rules exist to feed) and the outbound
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
            // Sniffing OFF, deliberately: this config has NO domain
            // routing rules (split is per-app at the Android layer, DNS
            // is hijacked by port, IPv6 by prefix), so with routeOnly
            // the old http/tls/quic sniffing changed nothing but log
            // lines - while still making the dispatcher inspect (and
            // for server-first protocols, wait on) the first packet of
            // every flow. v2rayNG/Hiddify sniff because they route by
            // domain; here it is pure per-flow overhead. The IP the
            // app resolved is dialed as-is, exactly as routeOnly did.
            put("sniffing", buildJsonObject { put("enabled", false) })
        }
        // A hop only counts when it is a complete, dialable, TCP-based
        // outbound - a half-entered server or a hysteria2 hop (QUIC) would
        // silently break the chain, so the config falls back to direct.
        val usableHop = hop?.takeIf {
            it.method.chainableTcp &&
                it !== profile &&
                it.xrayAddress.isNotBlank() && it.xrayPort > 0 &&
                it.chainProfileId.isBlank() && // single layer: no hop-of-a-hop
                // A plaintext public hop makes the core refuse the WHOLE
                // config; dropping the hop keeps the main outbound dialable.
                unsupportedReason(it) == null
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
            // The safety-net direct path resolves IPv4-only like the
            // internal resolver, so a stray AAAA can never stall it.
            put("settings", buildJsonObject { put("domainStrategy", "UseIPv4") })
        }
        // DNS hijack, the standard Xray shape: port-53 traffic is routed to
        // the dns outbound, which answers from the internal resolver below
        // instead of forwarding raw UDP to whatever resolver the app picked
        // (dead on ws/grpc/xhttp outbounds that carry no UDP, and a leak
        // risk if it ever fell to freedom). The internal resolver's own
        // queries dial through the first outbound - the proxy - so nothing
        // resolves outside the tunnel. NOTE: "UseIPv4" is a dns
        // queryStrategy, NOT a routing domainStrategy (that one only takes
        // AsIs/IPIfNonMatch/IPOnDemand; UseIPv4 there would stop the core).
        val dnsOut = buildJsonObject {
            put("tag", "dns-out")
            put("protocol", "dns")
        }
        // IPv6 fail-FAST, never fail-hang: the TUN routes ::/0 into the
        // tunnel (fail-closed, no leak), DNS answers IPv4-only, but apps
        // with hardcoded IPv6 endpoints (Telegram DCs above all) dial
        // v6 first and wait out long TCP timeouts when the exit has no
        // v6 - "connected, low ping, Telegram loads nothing" while web
        // (v4) works. Blackholing v6 destinations inside Xray refuses
        // them instantly, so the app falls back to IPv4 at once. This
        // matches the UseIPv4 DNS strategy the config already declares.
        val blockOut = buildJsonObject {
            put("tag", "block")
            put("protocol", "blackhole")
        }
        return buildJsonObject {
            put("log", buildJsonObject { put("loglevel", "warning") })
            put("dns", buildJsonObject {
                // Tag the resolver's own queries so routing below can
                // pin them to the proxy outbound explicitly (the
                // v2rayNG shape) instead of relying on "first outbound"
                // ordering if the outbound list ever changes.
                put("tag", "dns-in")
                // DoH (TCP/TLS through the proxy outbound), never plain
                // UDP DNS: public Shadowsocks/VLESS-WS servers routinely
                // carry TCP only, so udp:53 to 1.1.1.1 was accepted by
                // dns-out and then blackholed - "connected, nothing loads".
                put("servers", buildJsonArray {
                    // DoH first: it rides the same TCP/TLS path as the
                    // tunnel itself, so it answers on exits where plain
                    // tcp://53 is filtered or blackholed (a common public
                    // -server shape: connected, names never resolve).
                    // The two DNS-over-TCP servers stay as fallbacks;
                    // serveStale below keeps repeat lookups off the wire.
                    add(buildJsonObject { put("address", "https://1.1.1.1/dns-query") })
                    add(buildJsonObject { put("address", "https://8.8.8.8/dns-query") })
                    add(buildJsonObject { put("address", "tcp://1.1.1.1") })
                    // Last resort only: plain UDP DNS for exits that
                    // filter DoH/TCP-53 but carry native UDP (SS,
                    // Hysteria2). It is tried after the TCP family, so
                    // a UDP-dead exit never pays its timeout first.
                    add(buildJsonObject { put("address", "udp://1.1.1.1") })
                })
                put("queryStrategy", "UseIPv4")
                // Cache ON, explicitly: repeat lookups are answered
                // from memory instead of paying a DoH round trip
                // through the exit every time. (No clientIP/ECS is
                // ever sent - the resolver learns the exit's address,
                // never anything about this device or its network.)
                put("disableCache", false)
                // Fallback ON, explicitly: if the first DoH endpoint
                // is filtered at the exit, the next server in the
                // list is tried - all of them through the proxy
                // outbound (routing below), never direct.
                put("disableFallback", false)
                // Serve a just-expired cached answer while the refresh
                // runs in the background: repeat lookups through a slow
                // free exit stop paying a full DNS round trip every TTL.
                put("serveStale", true)
                // Bound the stale window: the core's default (0) serves
                // an expired answer FOREVER, which can pin a dead CDN
                // address for the whole session. One hour past expiry
                // is the resilience/correctness compromise - long
                // enough to ride out a resolver outage at the exit,
                // short enough that a moved service is re-resolved.
                put("serveExpiredTTL", 3600)
            })
            // Long-lived app connections (Telegram MTProto, push
            // channels) must not be reaped by the stock 300 s idle
            // policy mid-session; handshake gets room on slow exits.
            put("policy", buildJsonObject {
                put("levels", buildJsonObject {
                    put("0", buildJsonObject {
                        put("handshake", 8)
                        put("connIdle", 600)
                        // Half-closed sockets linger only briefly
                        // (Xray/v2rayNG standard 2/5): the old 5/15
                        // held hev sessions and mux slots long after
                        // the peer was done. Long-lived flows are
                        // governed by connIdle above, not these.
                        put("uplinkOnly", 2)
                        put("downlinkOnly", 5)
                        // Per-connection buffer: Xray default is tiny
                        // (4 KB) and caps throughput on high-RTT public
                        // exits far below the config's real speed.
                        // AutoTuning derives the tier from the measured
                        // bandwidth-delay product (session peak x RTT,
                        // RAM-capped, 512/1024/2048 KB) and hev gets
                        // the same tier, so neither hop bottlenecks
                        // the other; with no measured evidence yet it
                        // is the old 1024 KB v2rayNG-class default.
                        put("bufferSize", AutoTuning.xrayBufferKb())
                    })
                })
            })
            put("inbounds", buildJsonArray { add(inbound) })
            put("outbounds", buildJsonArray {
                add(outbound)
                usableHop?.let { add(it) }
                add(dnsOut)
                add(blockOut)
                add(freedom)
            })
            put("routing", buildJsonObject {
                put("domainStrategy", "AsIs")
                put("rules", buildJsonArray {
                    // The internal resolver's own DoH/TCP/UDP queries
                    // ride the proxy (chained through the hop when one
                    // is set, via proxySettings) - never freedom.
                    add(buildJsonObject {
                        put("type", "field")
                        put("inboundTag", buildJsonArray { add("dns-in") })
                        put("outboundTag", "proxy")
                    })
                    add(buildJsonObject {
                        put("type", "field")
                        put("inboundTag", buildJsonArray { add("socks-in") })
                        put("port", "53")
                        put("outboundTag", "dns-out")
                    })
                    // IPv6 destinations: instant refusal (see blockOut)
                    // so dual-stack apps fall back to IPv4 immediately
                    // instead of hanging on a v6-less exit.
                    add(buildJsonObject {
                        put("type", "field")
                        put("inboundTag", buildJsonArray { add("socks-in") })
                        put("ip", buildJsonArray { add("::/0") })
                        put("outboundTag", "block")
                    })
                })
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
        val fp = fingerprintArg(p, security)
        val stream = buildJsonObject {
            put("network", transportName(p.xrayTransport))
            when (security) {
                XraySecurity.TLS -> {
                    put("security", "tls")
                    put("tlsSettings", buildJsonObject {
                        put("serverName", serverNameFor(p))
                        if (p.xrayInsecure) put("verifyPeerCertByName", serverNameFor(p))
                        if (fp.isNotEmpty()) put("fingerprint", fp)
                        // WebSocket/HTTPUpgrade ride HTTP/1.1: a link
                        // carrying alpn=h2 (common in public lists) makes
                        // the CDN negotiate h2 and the upgrade then
                        // fails. Strip h2 for those transports; if that
                        // empties the list, offer http/1.1 explicitly.
                        val alpn = p.xrayAlpn.split(',').map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .filter {
                                !(p.xrayTransport == XrayTransport.WS ||
                                    p.xrayTransport == XrayTransport.HTTPUPGRADE) ||
                                    !it.equals("h2", ignoreCase = true)
                            }
                        val effectiveAlpn = when {
                            alpn.isNotEmpty() -> alpn
                            p.xrayAlpn.isNotBlank() -> listOf("http/1.1")
                            else -> emptyList()
                        }
                        if (effectiveAlpn.isNotEmpty()) {
                            put("alpn", buildJsonArray {
                                effectiveAlpn.forEach { add(it) }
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
                        put("serverName", serverNameFor(p))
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
                    // Keep the path VERBATIM, query included: Xray parses
                    // the ?ed=<early-data> suffix itself. Splitting it
                    // into a made-up settings.payload field (not a real
                    // wsSettings field) dropped early data and, on
                    // servers that require it, the connection.
                    put("path", p.xrayPath.ifBlank { "/" })
                    // Host falls back to sni/address-domain: the model
                    // documents "WS Host when host is blank", and
                    // CDN-fronted public configs (address = CDN IP or
                    // workers.dev, sni = real host, no host=) 403
                    // without it. It rides the independent "host"
                    // field: "Host" inside "headers" is deprecated in
                    // the bundled core and warns on every start.
                    val host = hostHeaderFor(p)
                    if (host.isNotBlank()) put("host", host)
                })
                XrayTransport.GRPC -> put("grpcSettings", buildJsonObject {
                    // serviceName rides xrayPath, authority rides xrayHost -
                    // the same two fields the parser fills from the link.
                    put("serviceName", p.xrayPath.trimStart('/'))
                    put("multiMode", p.xrayGrpcMultiMode)
                    // 8 MiB stream window: >65535 keeps the
                    // Cloudflare GOAWAY workaround, and the window
                    // must cover the BDP in BOTH directions (4 MiB
                    // caps one gRPC stream near 80 Mbps at 400 ms
                    // RTT; dynamic window is disabled by this field).
                    put("initial_windows_size", 8388608)
                    val authority = hostHeaderFor(p)
                    if (authority.isNotBlank()) put("authority", authority)
                })
                XrayTransport.XHTTP -> put("xhttpSettings", buildJsonObject {
                    put("path", p.xrayPath.ifBlank { "/" })
                    val host = hostHeaderFor(p)
                    if (host.isNotBlank()) put("host", host)
                    if (p.xrayXhttpMode.isNotBlank()) put("mode", p.xrayXhttpMode)
                    // extra= from the link (xmux, padding, headers):
                    // dropping it silently broke/slowed XHTTP configs
                    // whose server expects those exact parameters.
                    // Only a valid JSON object is rendered - a garbled
                    // extra must never make the core refuse the config.
                    xhttpExtraObject(p.xrayXhttpExtra)?.let { put("extra", it) }
                })
                XrayTransport.HTTPUPGRADE -> put("httpupgradeSettings", buildJsonObject {
                    put("path", p.xrayPath.ifBlank { "/" })
                    val host = hostHeaderFor(p)
                    if (host.isNotBlank()) put("host", host)
                })
                // Legacy HTTP/2 transport (vmess net=h2): httpSettings
                // takes a host LIST plus path.
                XrayTransport.HTTP -> put("httpSettings", buildJsonObject {
                    val host = hostHeaderFor(p)
                    if (host.isNotBlank()) {
                        put("host", buildJsonArray { add(host) })
                    }
                    put("path", p.xrayPath.ifBlank { "/" })
                })
                else -> {}
            }
            // Nagle off explicitly: small interactive writes
            // (Telegram MTProto, calls signalling, game packets over
            // TCP) must not wait on delayed-ACK interaction. This is
            // the only sockopt set - tcpFastOpen/fragment stay off,
            // matching v2rayNG/Hiddify defaults (both are opt-in
            // anti-DPI tools that can break or slow plain configs).
            put("sockopt", buildJsonObject { put("tcpNoDelay", true) })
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
                                        // VLESS encryption (mlkem768x25519plus
                                        // family) rides xrayCipher; plain
                                        // links keep "none" exactly as before.
                                        put(
                                            "encryption",
                                            p.xrayCipher.takeIf {
                                                it.isNotBlank() &&
                                                    !it.equals("auto", ignoreCase = true)
                                            } ?: "none",
                                        )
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
                                put("uot", false) // native UDP; forced UoT blackholes UDP on servers without it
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
                        if (p.xrayInsecure) put("verifyPeerCertByName", serverNameFor(p))
                        put("alpn", buildJsonArray { add("h3") })
                    })
                    put("hysteriaSettings", buildJsonObject {
                        put("version", 2)
                        put("auth", p.xrayId)
                    })
                    // Salamander obfs: the bundled core carries it as a
                    // finalmask UDP mask (transport/internet/finalmask/
                    // salamander in libxray), NOT inside hysteriaSettings.
                    // Any other obfs name stays parsed-only, honestly.
                    // Port hopping rides the same finalmask in the
                    // bundled v26.6.27 shape: quicParams.udpHop.ports.
                    // A server that advertised mport/a range listens
                    // across that set; dialling only the first port
                    // throws away the path when that one port is
                    // filtered or throttled.
                    val hopPorts = normalizePortSpec(p.xrayPorts)
                    val salamander = p.xrayObfs.equals("salamander", ignoreCase = true) &&
                        p.xrayObfsPassword.isNotBlank()
                    if (salamander || hopPorts.isNotEmpty()) {
                        put("finalmask", buildJsonObject {
                            if (salamander) {
                                put("udp", buildJsonArray {
                                    add(buildJsonObject {
                                        put("type", "salamander")
                                        put("settings", buildJsonObject {
                                            put("password", p.xrayObfsPassword)
                                        })
                                    })
                                })
                            }
                            if (hopPorts.isNotEmpty()) {
                                put("quicParams", buildJsonObject {
                                    put("udpHop", buildJsonObject {
                                        put("ports", hopPorts)
                                        put("interval", "5-10")
                                    })
                                })
                            }
                        })
                    }
                }
                else -> stream
            })
            // Mux tuning, deliberately narrow: TCP mux stays OFF
            // (concurrency -1, the v2rayNG/Hiddify default - TCP mux
            // head-of-line-blocks bulk traffic); only XUDP is enabled
            // so UDP flows can ride WS/HTTPUpgrade at all. It is enabled
            // ONLY where the server is practically certain to speak the
            // mux protocol - VLESS/VMess/Trojan over WS/HTTPUpgrade (the
            // CDN-fronted Xray-panel shape) with no VLESS flow (Vision
            // forbids mux). Direct TCP/REALITY, gRPC/XHTTP (already
            // multiplexed by HTTP/2 semantics), Shadowsocks and Hysteria2
            // never get it: a mux stream to a server that does not demux
            // (sing-box, plain SS) would break a working config.
            if (muxEligible(p)) {
                put("mux", buildJsonObject {
                    put("enabled", true)
                    put("concurrency", -1)
                    put("xudpConcurrency", 16)
                    // QUIC/UDP-443 is rejected fast so browsers fall
                    // back to TCP immediately instead of paying a
                    // QUIC timeout through a WS exit.
                    put("xudpProxyUDP443", "reject")
                })
            }
        }
    }

    /** Parsed XHTTP extra= object, or null when blank/not an object. */
    internal fun xhttpExtraObject(raw: String): JsonObject? =
        raw.trim().takeIf { it.isNotEmpty() }?.let {
            runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull()
        }

    /** See the mux note in [outboundFor]: WS/HTTPUpgrade VLESS/VMess/
     *  Trojan without a flow, nothing else - and only inside TLS/REALITY.
     *  A plaintext WS endpoint is far more likely to be a non-Xray server
     *  (or a CDN edge that does not demux), where a mux stream breaks a
     *  config that would otherwise work; the handshake mux amortises
     *  only exists when there IS a TLS handshake to amortise. */
    internal fun muxEligible(p: Profile): Boolean =
        (p.method == Method.VLESS || p.method == Method.VMESS || p.method == Method.TROJAN) &&
            (p.xrayTransport == XrayTransport.WS || p.xrayTransport == XrayTransport.HTTPUPGRADE) &&
            p.xrayFlow.isBlank() &&
            (effectiveSecurity(p) == XraySecurity.TLS ||
                effectiveSecurity(p) == XraySecurity.REALITY)

    /** Wire name of a transport, shared by renderer and share links. */
    private fun transportName(t: XrayTransport): String = when (t) {
        XrayTransport.TCP -> "tcp"
        XrayTransport.WS -> "ws"
        XrayTransport.GRPC -> "grpc"
        XrayTransport.XHTTP -> "xhttp"
        XrayTransport.HTTPUPGRADE -> "httpupgrade"
        XrayTransport.HTTP -> "http"
    }

    /**
     * type=/net= from a link; splithttp is XHTTP's old name in the wild.
     * Null = a transport the bundled core no longer speaks (kcp/quic
     * were removed from Xray): importing those as plain TCP produced
     * configs that could never connect, so the link is refused
     * honestly instead. Unknown/absent stays TCP, as before.
     */
    private fun parseTransport(value: String?): XrayTransport? =
        when (value?.trim()?.lowercase()) {
            "ws", "websocket" -> XrayTransport.WS
            "grpc" -> XrayTransport.GRPC
            "xhttp", "splithttp" -> XrayTransport.XHTTP
            "httpupgrade" -> XrayTransport.HTTPUPGRADE
            "http", "h2" -> XrayTransport.HTTP
            "kcp", "mkcp", "quic", "domainsocket", "ds" -> null
            else -> XrayTransport.TCP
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
     * Lenient percent-decoding: valid %XX sequences decode as UTF-8 bytes,
     * a stray "%" or "%zz" in a name/password stays literal instead of
     * throwing the whole link away (URLDecoder's behaviour). '+' is a
     * literal plus unless [plusAsSpace] (query values, form-style).
     */
    private fun decodePercent(value: String, plusAsSpace: Boolean = false): String {
        if (!value.contains('%') && !(plusAsSpace && value.contains('+'))) return value
        val bytes = java.io.ByteArrayOutputStream(value.length)
        var i = 0
        while (i < value.length) {
            val c = value[i]
            val hex = if (c == '%' && i + 2 < value.length) {
                value.substring(i + 1, i + 3).toIntOrNull(16)
            } else {
                null
            }
            when {
                hex != null -> { bytes.write(hex); i += 3 }
                c == '+' && plusAsSpace -> { bytes.write(' '.code); i++ }
                else -> { bytes.write(c.toString().toByteArray(Charsets.UTF_8)); i++ }
            }
        }
        return String(bytes.toByteArray(), Charsets.UTF_8)
    }

    /** The #name fragment, leniently decoded and cleaned; "" when blank/ads only. */
    private fun fragmentName(body: String): String =
        cleanConfigName(decodePercent(body.substringAfter('#', "")))

    /**
     * Free-source remarks are often ads: emoji, channel handles, URLs and
     * promo words wrapped around a short meaningful core ("Germany 01").
     * Strip the noise, cap the length, keep the core. "" when nothing
     * meaningful survives, so callers fall back to protocol + host:port.
     */
    internal fun cleanConfigName(raw: String): String {
        var t = raw
            .replace(Regex("(?i)https?://\\S+|www\\.\\S+|t\\.me/\\S+|telegram\\.me/\\S+"), " ")
            .replace(Regex("@[A-Za-z0-9_]+"), " ")
            .replace(Regex("#[A-Za-z0-9_]+"), " ")
        // Drop emoji / pictographs / dingbats / variation selectors / ZWJ.
        t = t.filter { c ->
            val cp = c.code
            !c.isSurrogate() && cp !in 0x2600..0x27BF && cp !in 0x2B00..0x2BFF && cp !in 0xFE00..0xFE0F && cp != 0x200D
        }
        // Promo words that carry no server identity.
        t = t.replace(
            Regex("(?i)\\b(join|channel|subscribe|free|vpn|config|configs|proxy|server|premium|vip|gift|offer|ads?)\\b"),
            " ",
        )
        t = t.replace(Regex("[|/\\\\_~^*=<>]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '-', '·', '.', ',', ':', ';', '(', ')', '[', ']')
        if (t.length > 40) {
            t = t.take(40).substringBeforeLast(' ', t.take(40)).trim(' ', '-', '·')
        }
        // A name of pure punctuation/digits is not a name.
        if (t.none { it.isLetter() }) return ""
        return t
    }

    /** Distinguishable fallback: "VLESS · host:port", never bare protocol. */
    internal fun fallbackName(protocol: String, host: String, port: Int): String =
        "$protocol · $host:$port"

    private fun truthy(value: String?): Boolean =
        value == "1" || value.equals("true", ignoreCase = true)

    /** allowInsecure=1 and insecure=1 are both in the wild; honour either.
     *  (Keys arrive lowercased from parseQuery.) */
    private fun insecureFlag(q: Map<String, String>): Boolean =
        truthy(q["allowinsecure"]) || truthy(q["insecure"])

    /**
     * Parses vless:// / trojan:// / vmess:// / ss:// / hysteria2:// into a
     * [Profile]; null when the payload is not one of them or it makes no
     * sense (no host, no id).
     */
    fun parseLink(text: String): Profile? = runCatching {
        // Links copied out of HTML (panels, Telegram web) arrive with the
        // query separators entity-escaped: ?security=tls&amp;sni=.. - one
        // normalisation here fixes every protocol at once.
        val raw = text.trim()
            .replace(Regex("(?i)&amp;"), "&")
            .replace("&#38;", "&")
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
        val remark = fragmentName(body)
        val main = body.substringBefore('#')
        val query = main.substringAfter('?', "")
        val hostPart = main.substringBefore('?')

        var methodPwd: Pair<String, String>? = null
        var hostport: String? = null
        if (hostPart.contains('@')) {
            // LAST '@': a plain password may contain one unencoded.
            val userinfoRaw = hostPart.substringBeforeLast('@')
            hostport = hostPart.substringAfterLast('@')
            // Percent-decode FIRST: a plain "method:p%40ss" and a
            // percent-escaped base64 blob ("...%3D%3D") both only make
            // sense after it. A colon after decoding means plain
            // method:password (base64's alphabet has no colon); no colon
            // means the SIP002 base64url form.
            val decoded = decodePercent(userinfoRaw)
            val plain = if (decoded.contains(':')) decoded
                else decodeBase64Loose(decoded) ?: decoded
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
        // Validate against the ciphers the core actually speaks (AEAD +
        // 2022-blake3): an unknown/legacy-stream cipher imported happily
        // and then failed at connect with no explanation.
        val cipher = normalizeSsCipher(mp.first) ?: return null
        if (mp.second.isBlank()) return null
        val q = parseQuery(query)
        // SIP002 plugin: v2ray-plugin is plain WS(+TLS) around the ss
        // stream - map it onto the transport fields so it dials. The
        // obfs plugins have no Xray equivalent; importing those as bare
        // ss produced a config that could never connect, so refuse.
        var pluginTransport = XrayTransport.TCP
        var pluginSecurity = XraySecurity.AUTO
        var pluginHost = ""
        var pluginPath = ""
        val plugin = q["plugin"]?.trim().orEmpty()
        if (plugin.isNotEmpty()) {
            val parts = plugin.split(';').map { it.trim() }
            val pluginName = parts.firstOrNull()?.lowercase().orEmpty()
            if (!pluginName.contains("v2ray-plugin")) return null
            val opts = parts.drop(1).mapNotNull {
                val eq = it.indexOf('=')
                if (eq > 0) it.substring(0, eq).lowercase() to it.substring(eq + 1) else null
            }.toMap()
            if (opts["mode"]?.lowercase() == "websocket" || plugin.contains("websocket", true)) {
                pluginTransport = XrayTransport.WS
            }
            if (parts.any { it.equals("tls", ignoreCase = true) }) {
                pluginSecurity = XraySecurity.TLS
            }
            pluginHost = opts["host"] ?: ""
            pluginPath = opts["path"] ?: ""
        }
        return Profile(
            id = java.util.UUID.randomUUID().toString(),
            name = remark.ifBlank { fallbackName("Shadowsocks", host, port) },
            method = Method.SS,
            xrayAddress = host,
            xrayPort = port,
            xrayId = mp.second,
            xrayCipher = cipher,
            // A SIP002 ?sni= with TLS plugins is rare; keep it so the config
            // round-trips, the outbound ignores it for plain ss.
            xraySecurity = pluginSecurity,
            xrayTransport = pluginTransport,
            xraySni = q["sni"] ?: q["peer"] ?: pluginHost,
            xrayHost = pluginHost,
            xrayPath = pluginPath,
            xrayInsecure = insecureFlag(q),
        )
    }

    /** Shadowsocks ciphers the bundled core speaks, aliases normalised. */
    private fun normalizeSsCipher(raw: String): String? =
        when (val c = raw.trim().lowercase()) {
            "aes-128-gcm", "aes-256-gcm", "chacha20-poly1305", "xchacha20-poly1305",
            "2022-blake3-aes-128-gcm", "2022-blake3-aes-256-gcm",
            "2022-blake3-chacha20-poly1305", "none" -> c
            "chacha20-ietf-poly1305" -> "chacha20-poly1305"
            "xchacha20-ietf-poly1305" -> "xchacha20-poly1305"
            else -> null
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
     * [Profile.xrayId]; salamander obfs renders as a finalmask UDP mask
     * (the core speaks it), other obfs names stay parsed-only.
     */
    private fun parseHysteria2(raw: String): Profile? {
        val body = raw.substringAfter("://")
        val remark = fragmentName(body)
        val main = body.substringBefore('#')
        val query = main.substringAfter('?', "")
        val hostPart = main.substringBefore('?')
        // LAST '@': the auth password may contain one unencoded.
        val userinfo = decodePercent(hostPart.substringBeforeLast('@'))
        val hostport = hostPart.substringAfterLast('@', "")
        if (hostport.isBlank() || userinfo.isBlank()) return null
        val (host, port) = parseHostPort(hostport) ?: return null
        if (host.isBlank()) return null
        val q = parseQuery(query)
        // Port hopping arrives as mport=, as host:443,8443, or as
        // host:20000-30000. Preserve the whole advertised set; the
        // first port remains xrayPort for display and screening.
        val authoritySpec = hostport.substringBefore('/')
            .let { authority ->
                if (authority.startsWith("[")) {
                    authority.substringAfter("]:", "")
                } else {
                    authority.substringAfterLast(':', "")
                }
            }
        val hopPorts = normalizePortSpec(q["mport"] ?: "")
            .ifEmpty { normalizePortSpec(authoritySpec) }
        return Profile(
            id = java.util.UUID.randomUUID().toString(),
            name = remark.ifBlank { fallbackName("Hysteria2", host, port) },
            method = Method.HYSTERIA2,
            xrayAddress = host,
            xrayPort = firstPortInSpec(hopPorts) ?: port,
            xrayId = userinfo,
            xraySni = q["sni"] ?: q["peer"] ?: "",
            xrayInsecure = insecureFlag(q),
            xrayObfs = q["obfs"] ?: "",
            xrayObfsPassword = q["obfs-password"] ?: "",
            xrayPorts = hopPorts,
        )
    }

    /** vless://uuid@host:port?...#name, trojan://password@host:port?...#name
     *  and the URI-style vmess://uuid@host:port?...#name some panels emit
     *  instead of the base64-JSON form - one query parser for all three. */
    private fun parseQueryLink(raw: String, method: Method): Profile? {
        val body = raw.substringAfter("://")
        // A '+' in a name fragment is a literal plus, not form-encoding
        // space; decodePercent keeps it and never throws on a stray '%'.
        val remark = fragmentName(body)
        val main = body.substringBefore('#')
        val query = main.substringAfter('?', "")
        val hostPart = main.substringBefore('?')
        // The userinfo is percent-encoded in the wild (Trojan passwords with
        // special characters) - decode it or the server sees %40, not @.
        // LAST '@': an unencoded password may itself contain one, and
        // splitting on the first truncated both password and host.
        // Some panels brace the UUID ({uuid}); the core wants it bare.
        val userinfo = decodePercent(hostPart.substringBeforeLast('@'))
            .trim().removeSurrounding("{", "}")
        val hostport = hostPart.substringAfterLast('@', "")
        if (hostport.isBlank() || userinfo.isBlank()) return null
        val (host, port) = parseHostPort(hostport) ?: return null
        if (host.isBlank()) return null
        val q = parseQuery(query)
        val security = when (q["security"]?.lowercase()) {
            // "xtls" is the pre-REALITY spelling of the same TLS stream.
            "tls", "xtls" -> XraySecurity.TLS
            "reality" -> XraySecurity.REALITY
            "none" -> XraySecurity.NONE
            else -> XraySecurity.AUTO
        }
        // Null = kcp/quic: refused honestly, never rendered as TCP.
        val transport = parseTransport(q["type"] ?: q["net"]) ?: return null
        // gRPC names its fields differently: serviceName (not path),
        // authority (not host), mode=multi for multiMode. XHTTP's mode is
        // its own field. Both ride the shared path/host profile fields.
        val path = if (transport == XrayTransport.GRPC) {
            q["servicename"] ?: q["service_name"] ?: q["path"] ?: ""
        } else {
            q["path"] ?: ""
        }
        val hostHeader = if (transport == XrayTransport.GRPC) {
            q["authority"] ?: q["host"] ?: ""
        } else {
            q["host"] ?: ""
        }
        return Profile(
            id = java.util.UUID.randomUUID().toString(),
            name = remark.ifBlank { fallbackName(method.methodLabel, host, port) },
            method = method,
            xrayAddress = host,
            xrayPort = port,
            xrayId = userinfo,
            xrayFlow = q["flow"] ?: "",
            // URI-style vmess carries its cipher as encryption=/scy=;
            // VLESS encryption (mlkem768x25519plus...) rides the same
            // field and the renderer emits it instead of "none".
            xrayCipher = when (method) {
                Method.VMESS ->
                    q["encryption"]?.ifBlank { null } ?: q["scy"] ?: "auto"
                Method.VLESS -> q["encryption"]?.ifBlank { null } ?: "none"
                else -> "auto"
            },
            xraySecurity = security,
            xrayTransport = transport,
            xraySni = q["sni"] ?: q["peer"] ?: "",
            xrayHost = hostHeader,
            xrayPath = path,
            xrayFp = parseFingerprint(q["fp"]),
            xrayAlpn = q["alpn"] ?: "",
            xrayCipherSuites = q["ciphersuites"] ?: "",
            xrayPbk = q["pbk"] ?: "",
            xraySid = q["sid"] ?: "",
            xraySpx = q["spx"] ?: "",
            xrayInsecure = insecureFlag(q),
            xrayGrpcMultiMode = transport == XrayTransport.GRPC &&
                (q["mode"]?.lowercase() == "multi" || truthy(q["multimode"])),
            xrayXhttpMode = if (transport == XrayTransport.XHTTP) q["mode"] ?: "" else "",
            xrayXhttpExtra = if (transport == XrayTransport.XHTTP) q["extra"] ?: "" else "",
        )
    }

    /** vmess:// + base64(JSON) with the v2rayNG field names; the URI-style
     *  vmess://uuid@host:port?... form routes to the query parser (a base64
     *  blob never contains '@', so the two shapes cannot be confused). */
    private fun parseVmess(raw: String): Profile? {
        val body = raw.substringAfter("://")
        if (body.substringBefore('#').substringBefore('?').contains('@')) {
            return parseQueryLink(raw, Method.VMESS)
        }
        val blob = decodePercent(body.substringBefore('#')).trim()
        val decoded = decodeBase64Loose(blob) ?: return null
        val json = Json.parseToJsonElement(decoded).let { it as? JsonObject } ?: return null
        fun str(key: String) = (json[key] as? JsonPrimitive)?.content ?: ""
        val host = str("add")
        val port = str("port").toIntOrNull() ?: return null
        val id = str("id")
        if (host.isBlank() || id.isBlank()) return null
        val security = when (str("tls").lowercase()) {
            "tls" -> XraySecurity.TLS
            "reality" -> XraySecurity.REALITY
            "none" -> XraySecurity.NONE
            else -> XraySecurity.AUTO
        }
        val transport = parseTransport(str("net")) ?: return null
        return Profile(
            id = java.util.UUID.randomUUID().toString(),
            name = cleanConfigName(str("ps")).ifBlank { fragmentName(body) }
                .ifBlank { fallbackName("VMess", host, port) },
            method = Method.VMESS,
            xrayAddress = host,
            xrayPort = port,
            xrayId = id.trim().removeSurrounding("{", "}"),
            xrayCipher = str("scy").ifBlank { "auto" },
            // Legacy alterId: aid>0 servers reject an alterId-0 client.
            xrayAlterId = str("aid").toIntOrNull()?.coerceAtLeast(0) ?: 0,
            xraySecurity = security,
            xrayTransport = transport,
            xraySni = str("sni"),
            xrayHost = if (transport == XrayTransport.GRPC) {
                str("authority").ifBlank { str("host") }
            } else {
                str("host")
            },
            xrayPath = if (transport == XrayTransport.GRPC) {
                str("serviceName").ifBlank { str("path") }
            } else {
                str("path")
            },
            xrayFp = parseFingerprint(str("fp").ifBlank { null }),
            xrayAlpn = str("alpn"),
            xrayCipherSuites = str("cipherSuites"),
            xrayPbk = str("pbk"),
            xraySid = str("sid"),
            xraySpx = str("spx"),
            xrayInsecure = str("verify_cert") == "false" ||
                truthy(str("allowInsecure")) || truthy(str("insecure")),
            xrayGrpcMultiMode = transport == XrayTransport.GRPC &&
                str("mode").lowercase() == "multi",
            xrayXhttpMode = if (transport == XrayTransport.XHTTP) str("mode") else "",
            xrayXhttpExtra = if (transport == XrayTransport.XHTTP) str("extra") else "",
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
                put("add", p.xrayAddress.trim().removeSurrounding("[", "]"))
                put("port", "${p.xrayPort}")
                put("id", p.xrayId)
                put("aid", "${p.xrayAlterId}")
                put("scy", p.xrayCipher.ifBlank { "auto" })
                put("net", transportName(p.xrayTransport))
                put("type", "none")
                if (p.xrayTransport == XrayTransport.GRPC && p.xrayGrpcMultiMode) {
                    put("mode", "multi")
                }
                if (p.xrayTransport == XrayTransport.XHTTP && p.xrayXhttpMode.isNotBlank()) {
                    put("mode", p.xrayXhttpMode)
                }
                if (p.xrayTransport == XrayTransport.XHTTP && p.xrayXhttpExtra.isNotBlank()) {
                    put("extra", p.xrayXhttpExtra)
                }
                if (p.xrayTransport == XrayTransport.GRPC) {
                    if (p.xrayHost.isNotBlank()) put("authority", p.xrayHost)
                    if (p.xrayPath.isNotBlank()) put("serviceName", p.xrayPath)
                } else {
                    put("host", p.xrayHost)
                    put("path", p.xrayPath)
                }
                put("tls", when (effectiveSecurity(p)) {
                    XraySecurity.TLS -> "tls"
                    XraySecurity.REALITY -> "reality"
                    else -> ""
                })
                put("sni", p.xraySni)
                val fp = storedFingerprintArg(p)
                if (fp.isNotEmpty()) put("fp", fp)
                if (p.xrayAlpn.isNotBlank()) put("alpn", p.xrayAlpn)
                if (p.xrayPbk.isNotBlank()) put("pbk", p.xrayPbk)
                if (p.xraySid.isNotBlank()) put("sid", p.xraySid)
                if (p.xraySpx.isNotBlank()) put("spx", p.xraySpx)
                if (p.xrayInsecure) put("allowInsecure", "1")
                if (p.xrayCipherSuites.isNotBlank()) put("cipherSuites", p.xrayCipherSuites)
            }
            // NPV/v2rayNG strict decoders expect standard padded Base64,
            // not base64url without padding.
            val b64 = Base64.getEncoder()
                .encodeToString(Json.encodeToString(JsonObject.serializer(), json).toByteArray(Charsets.UTF_8))
            "vmess://$b64"
        }
        Method.VLESS, Method.TROJAN -> {
            val scheme = if (p.method == Method.VLESS) "vless" else "trojan"
            val q = mutableListOf<String>()
            if (p.method == Method.VLESS) {
                q += "encryption=" + enc(
                    p.xrayCipher.takeIf {
                        it.isNotBlank() && !it.equals("auto", ignoreCase = true)
                    } ?: "none",
                )
            }
            q += "security=" + when (effectiveSecurity(p)) {
                XraySecurity.TLS -> "tls"
                XraySecurity.REALITY -> "reality"
                else -> "none"
            }
            if (p.xraySni.isNotBlank()) q += "sni=${enc(p.xraySni)}"
            val fp = storedFingerprintArg(p)
            if (fp.isNotEmpty()) q += "fp=$fp"
            if (p.xrayPbk.isNotBlank()) q += "pbk=${enc(p.xrayPbk)}"
            if (p.xraySid.isNotBlank()) q += "sid=${enc(p.xraySid)}"
            if (p.xraySpx.isNotBlank()) q += "spx=${enc(p.xraySpx)}"
            if (p.xrayFlow.isNotBlank()) q += "flow=${enc(p.xrayFlow)}"
            q += "type=" + transportName(p.xrayTransport)
            if (p.xrayTransport == XrayTransport.GRPC) {
                if (p.xrayPath.isNotBlank()) q += "serviceName=${enc(p.xrayPath)}"
                if (p.xrayHost.isNotBlank()) q += "authority=${enc(p.xrayHost)}"
                if (p.xrayGrpcMultiMode) q += "mode=multi"
            } else {
                if (p.xrayHost.isNotBlank()) q += "host=${enc(p.xrayHost)}"
                if (p.xrayPath.isNotBlank()) q += "path=${enc(p.xrayPath)}"
                if (p.xrayTransport == XrayTransport.XHTTP && p.xrayXhttpMode.isNotBlank()) {
                    q += "mode=${enc(p.xrayXhttpMode)}"
                }
                if (p.xrayTransport == XrayTransport.XHTTP && p.xrayXhttpExtra.isNotBlank()) {
                    q += "extra=${enc(p.xrayXhttpExtra)}"
                }
            }
            if (p.xrayAlpn.isNotBlank()) q += "alpn=${enc(p.xrayAlpn)}"
            if (p.xrayCipherSuites.isNotBlank()) q += "cipherSuites=${enc(p.xrayCipherSuites)}"
            if (p.xrayInsecure) q += "allowInsecure=1"
            val userinfo = enc(p.xrayId)
            "$scheme://$userinfo@${uriHost(p.xrayAddress)}:${p.xrayPort}?${q.joinToString("&")}#${enc(p.name)}"
        }
        // SIP002: base64url(method:password) keeps every special character out
        // of the userinfo without a single percent-escape ambiguity.
        Method.SS -> {
            val cipher = p.xrayCipher.ifBlank { "aes-256-gcm" }
            val userinfo = if (cipher.startsWith("2022-blake3-", ignoreCase = true)) {
                // SIP022: plain percent-encoded userinfo, never Base64.
                "${enc(cipher)}:${enc(p.xrayId)}"
            } else {
                // Padded base64url: URI-safe and accepted by strict
                // padded decoders in NPV/v2rayNG-style clients.
                Base64.getUrlEncoder()
                    .encodeToString("$cipher:${p.xrayId}".toByteArray(Charsets.UTF_8))
            }
            // A v2ray-plugin profile (WS transport) shares back with its
            // plugin parameter, or the recipient gets a bare ss config
            // that cannot connect to the WS-fronted server.
            val plugin = if (p.xrayTransport == XrayTransport.WS) {
                val opts = mutableListOf("v2ray-plugin", "mode=websocket")
                if (p.xrayHost.isNotBlank()) opts += "host=${p.xrayHost}"
                if (p.xrayPath.isNotBlank()) opts += "path=${p.xrayPath}"
                if (effectiveSecurity(p) == XraySecurity.TLS) opts += "tls"
                "/?plugin=${enc(opts.joinToString(";"))}"
            } else {
                ""
            }
            val extra = buildList {
                if (p.xraySni.isNotBlank()) add("sni=${enc(p.xraySni)}")
                if (p.xrayInsecure) add("allowInsecure=1")
            }
            val query = when {
                plugin.isNotEmpty() && extra.isNotEmpty() -> plugin + "&" + extra.joinToString("&")
                plugin.isNotEmpty() -> plugin
                extra.isNotEmpty() -> "/?" + extra.joinToString("&")
                else -> ""
            }
            "ss://$userinfo@${uriHost(p.xrayAddress)}:${p.xrayPort}$query#${enc(p.name)}"
        }
        Method.HYSTERIA2 -> {
            val q = mutableListOf<String>()
            if (p.xraySni.isNotBlank()) q += "sni=${enc(p.xraySni)}"
            if (p.xrayInsecure) q += "insecure=1"
            if (p.xrayObfs.isNotBlank()) q += "obfs=${enc(p.xrayObfs)}"
            if (p.xrayObfsPassword.isNotBlank()) q += "obfs-password=${enc(p.xrayObfsPassword)}"
            val hopPorts = normalizePortSpec(p.xrayPorts)
            if (hopPorts.isNotEmpty()) q += "mport=${enc(hopPorts)}"
            val tail = if (q.isEmpty()) "" else "/?${q.joinToString("&")}"
            "hysteria2://${enc(p.xrayId)}@${uriHost(p.xrayAddress)}:${p.xrayPort}$tail#${enc(p.name)}"
        }
        else -> ""
    }

    /** URI authority host: IPv6 literals must be bracketed or strict
     *  clients (NPV) reject/misparse the whole share link. */
    private fun uriHost(address: String): String {
        val host = address.trim()
        return if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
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
            // Hysteria2 port hopping writes host:443,8443 or
            // host:20000-30000 (and mport= in the query): the first
            // port is a real listening port, dial that. Parsing the
            // whole "443,8443" as the port used to fail and the whole
            // authority became the "host".
            val portText = cleaned.substring(colon + 1)
                .takeWhile { it.isDigit() }
            val port = portText.toIntOrNull()
            if (port != null && port in 1..65535) {
                return cleaned.substring(0, colon).trimEnd('.') to port
            }
        }
        // No port at all - the family's standard port instead of a rejection.
        return cleaned.trimEnd('.') to 443
    }

    private fun parseQuery(query: String): Map<String, String> =
        query.split('&').mapNotNull {
            if (it.isBlank()) null
            else it.split('=', limit = 2).let { p ->
                // Keys are case-insensitive in the wild (SNI=, Security=,
                // Type=, Host=): normalise to lowercase; every lookup
                // below uses the lowercase spelling. Values decode
                // exactly once, leniently: a stray '%' in a path must
                // not refuse the whole link.
                p[0].trim().lowercase() to
                    (p.getOrNull(1)?.let { v -> decodePercent(v, plusAsSpace = true) } ?: "")
            }
        }.toMap()
}
