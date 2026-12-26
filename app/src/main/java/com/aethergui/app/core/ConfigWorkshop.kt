package com.aethergui.app.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.random.Random

/**
 * Config workshop: turns a Cloudflare WARP MASQUE account key into ready
 * configs for other clients (Hiddify, v2rayNG/Xray, Clash/Mihomo, MahsaNG,
 * Shadowrocket, V2Box) and into a native Aether station.
 *
 * Output shapes follow the public Masque-Generator project
 * (https://github.com/DarknessShade/Masque-Generator, MIT) — the templates
 * were reimplemented here in Kotlin with attribution.
 */
object ConfigWorkshop {

    data class WarpKey(
        val privateKey: String,
        val endpointPublicKey: String,
        val ipv4: String,
        val ipv6: String = "",
        val id: String = "",
        val license: String = "",
    ) {
        val isComplete: Boolean
            get() = privateKey.isNotBlank() && endpointPublicKey.isNotBlank() && ipv4.isNotBlank()
    }

    data class Node(val server: String, val port: Int, val prefix: String)

    enum class Client(val label: String, val ext: String) {
        HIDDIFY("Hiddify", "json"),
        XRAY("v2rayNG / Xray", "json"),
        CLASH("Clash / Mihomo", "yaml"),
        MAHSA_LINK("MahsaNG link", "txt"),
        MAHSA_JSON("MahsaNG JSON", "json"),
        SHADOWROCKET("Shadowrocket", "txt"),
        V2BOX("V2Box", "txt"),
    }

    data class Options(
        val client: Client = Client.HIDDIFY,
        val transport: String = "h2", // h2 | h3
        val endpoint: String = "range4",
        val port: Int = 443,
        val sni: String = "chatgpt.com",
        val dns: String = "1.1.1.1, 8.8.8.8",
        val fragment: Boolean = false,
        val count: Int = 1,
        val name: String = "",
        val includeIpv6: Boolean = true,
    )

    /** Public key-registration APIs from Masque-Generator (MIT). */
    val KEY_APIS = listOf(
        "https://masque.configwireguard.workers.dev/",
        "https://masque.configwireguard2.workers.dev/",
        "https://masque.configwireguard3.workers.dev/",
        "https://masque.configwireguard4.workers.dev/",
    )

    val PORTS = listOf(8095, 443, 8443, 4443, 1701, 4500, 500)

    val ENDPOINTS: List<Pair<String, String>> = listOf(
        "range4" to "Range IPv4 · 162.159.198.0/24",
        "official4" to "Official IPv4 · 162.159.198.2",
        "official4b" to "Official IPv4 · 162.159.199.2",
        "official6" to "Official IPv6 · 2606:4700:103::2",
        "de6" to "Germany IPv6",
        "fi6" to "Finland IPv6",
        "nl6" to "Netherlands IPv6",
        "us6" to "US IPv6",
        "uk6" to "UK IPv6",
    )

    private val DE6 = listOf(
        "2001:67c:2960:6464::a29f:c601", "2001:67c:2960:6464::a29f:c602",
        "2001:67c:2960:6464::a29f:c701", "2001:67c:2960:6464::a29f:c702",
    )
    private val FI6 = listOf(
        "2001:67c:2b0:db32::a29f:c601", "2001:67c:2b0:db32::a29f:c602",
        "2001:67c:2b0:db32::a29f:c701", "2001:67c:2b0:db32::a29f:c702",
    )
    private val NL6 = listOf("2a00:1098:2b::1:a29f:c602", "2a00:1098:2b::1:a29f:c702")
    private val UK6 = listOf("2a00:1098:2c::5:a29f:c602", "2a00:1098:2c::5:a29f:c702")
    private val US6 = listOf(
        "2602:fc59:b0:64::a29f:c601", "2602:fc59:b0:64::a29f:c602",
        "2602:fc59:b0:64::a29f:c701", "2602:fc59:b0:64::a29f:c702",
    )

    fun nodesFor(options: Options): List<Node> {
        val count = options.count.coerceIn(1, 10)
        val rnd = Random(System.nanoTime())
        return (0 until count).map { i ->
            when (options.endpoint) {
                "official4" -> Node("162.159.198.2", options.port, "Official")
                "official4b" -> Node("162.159.199.2", options.port, "Official")
                "official6" -> Node("2606:4700:103::2", options.port, "Official IPv6")
                "de6" -> Node(DE6[i % DE6.size], options.port, "Germany IPv6")
                "fi6" -> Node(FI6[i % FI6.size], options.port, "Finland IPv6")
                "nl6" -> Node(NL6[i % NL6.size], options.port, "Netherlands IPv6")
                "uk6" -> Node(UK6[i % UK6.size], options.port, "UK IPv6")
                "us6" -> Node(US6[i % US6.size], options.port, "US IPv6")
                else -> Node("162.159.198.${rnd.nextInt(1, 255)}", options.port, "WARP")
            }
        }
    }

    // ------------------------------------------------------------------ keys

    /** Parses a usque JSON or an API response into a [WarpKey]; null if incomplete. */
    fun parseKeyJson(text: String): WarpKey? = runCatching {
        var obj = JSONObject(text.trim())
        obj.optJSONObject("content")?.let { if (it.has("private_key")) obj = it }
        val priv = obj.optString("private_key").ifBlank { obj.optString("private_key_raw") }
        val pub = obj.optString("endpoint_pub_key")
            .ifBlank { obj.optString("endpoint_public_key") }
        var v4 = obj.optString("ipv4")
        var v6 = obj.optString("ipv6")
        if (v4.isBlank()) {
            val addrs = obj.optString("address").split(",").map { it.trim() }
            v4 = addrs.firstOrNull { it.isNotBlank() && !it.contains(":") } ?: ""
            if (v6.isBlank()) v6 = addrs.firstOrNull { it.contains(":") } ?: ""
        }
        WarpKey(
            privateKey = pemBody(priv),
            endpointPublicKey = pemBody(pub),
            ipv4 = v4.substringBefore("/"),
            ipv6 = v6.substringBefore("/"),
            id = obj.optString("id"),
            license = obj.optString("license"),
        ).takeIf { it.isComplete }
    }.getOrNull()

    /** Strips PEM armor/whitespace, leaving the base64 body. */
    fun pemBody(key: String): String =
        key.replace(Regex("-----[^-]+-----"), "").replace(Regex("\\s+"), "").trim()

    fun pemWrap(body: String): String {
        val label = if (body.startsWith("MHcCAQEE")) "EC PRIVATE KEY" else "PRIVATE KEY"
        val lines = pemBody(body).chunked(64).joinToString("\n")
        return "-----BEGIN $label-----\n$lines\n-----END $label-----\n"
    }

    /**
     * Requests a fresh WARP MASQUE account from the public API pool.
     * Blocking; call from IO. Throws with a readable message when every
     * API fails (rate limits are common — the caller shows the manual path).
     */
    fun fetchKey(): WarpKey {
        val errors = mutableListOf<String>()
        for ((index, api) in KEY_APIS.withIndex()) {
            try {
                val body = httpGet(api, timeoutMs = 30_000)
                val key = parseKeyJson(body)
                if (key != null) return key
                errors += "API ${index + 1}: incomplete response"
            } catch (e: Exception) {
                val msg = e.message ?: e.javaClass.simpleName
                errors += "API ${index + 1}: " +
                    if (msg.contains("1015")) "rate limited (1015), wait a few minutes" else msg
            }
        }
        throw IllegalStateException(errors.joinToString(" | "))
    }

    internal fun httpGet(url: String, timeoutMs: Int = 20_000): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        conn.setRequestProperty("User-Agent", "Aether/1.1.9")
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() } ?: ""
            if (code !in 200..299) throw IllegalStateException("HTTP $code: ${text.take(120)}")
            return text
        } finally {
            conn.disconnect()
        }
    }

    // --------------------------------------------------------------- outputs

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun hostOf(node: Node): String =
        if (node.server.contains(":")) "[${node.server}]" else node.server

    private fun addresses(key: WarpKey, options: Options): List<String> {
        val list = mutableListOf(key.ipv4 + "/32")
        if (options.includeIpv6 && key.ipv6.isNotBlank()) list += key.ipv6 + "/128"
        return list
    }

    private fun dnsList(options: Options): List<String> =
        options.dns.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            .ifEmpty { listOf("1.1.1.1", "8.8.8.8") }

    private fun nodeName(options: Options, node: Node, index: Int, total: Int): String {
        val base = options.name.trim().ifBlank { "Aether MASQUE" }
        val suffix = if (total > 1) " ${index + 1}" else ""
        return "$base · ${node.prefix}$suffix"
    }

    /** Builds the output text for the chosen client. */
    fun build(key: WarpKey, options: Options): String {
        require(key.isComplete) { "key incomplete" }
        val nodes = nodesFor(options)
        return when (options.client) {
            Client.HIDDIFY -> hiddifyJson(key, options, nodes)
            Client.XRAY -> xrayJson(key, options, nodes)
            Client.CLASH -> clashYaml(key, options, nodes)
            Client.MAHSA_LINK -> nodes.mapIndexed { i, n -> mahsaLink(key, options, n, i, nodes.size) }
                .joinToString("\n")
            Client.MAHSA_JSON -> mahsaJson(key, options, nodes)
            Client.SHADOWROCKET -> nodes.mapIndexed { i, n -> shadowrocketLink(key, options, n, i, nodes.size) }
                .joinToString("\n")
            Client.V2BOX -> nodes.mapIndexed { i, n -> v2boxLink(key, options, n, i, nodes.size) }
                .joinToString("\n")
        }
    }

    private fun hiddifyJson(key: WarpKey, options: Options, nodes: List<Node>): String {
        val outs = JSONArray()
        outs.put(JSONObject().put("type", "direct").put("tag", "direct"))
        nodes.forEachIndexed { i, node ->
            val v6 = node.server.contains(":")
            val hp = "${hostOf(node)}:${node.port}"
            val device = JSONObject()
                .put("private_key", pemBody(key.privateKey))
                .put("endpoint_public_key", pemBody(key.endpointPublicKey))
                .put("ipv4", key.ipv4)
                .put("ipv6", if (options.includeIpv6) key.ipv6 else "")
                .put("endpoint_v4", if (v6) "" else hp)
                .put("endpoint_v6", if (v6) hp else "")
                .put("endpoint_h2_v4", if (v6) "" else hp)
                .put("endpoint_h2_v6", if (v6) hp else "")
            if (key.id.isNotBlank()) device.put("id", key.id)
            if (key.license.isNotBlank()) device.put("license", key.license)
            outs.put(
                JSONObject()
                    .put("type", "masque")
                    .put("tag", nodeName(options, node, i, nodes.size))
                    .put("vhttp", options.transport)
                    .put("server_name", options.sni.ifBlank { "consumer-masque.cloudflareclient.com" })
                    .put("use_ipv6", v6)
                    .put("device", device),
            )
        }
        val doc = JSONObject()
            .put("log", JSONObject().put("level", "info"))
            .put("outbounds", outs)
        return "# profile-title: Aether-MASQUE-${options.transport.uppercase()}\n" +
            doc.toString(2)
    }

    private fun xrayOutbound(key: WarpKey, options: Options, node: Node, tag: String): JSONObject {
        val stream = JSONObject()
            .put("method", "masque")
            .put(
                "masqueSettings",
                JSONObject().put(
                    "warp",
                    JSONObject()
                        .put("privateKey", pemWrap(key.privateKey))
                        .put("publicKey", pemBody(key.endpointPublicKey))
                        .put("address", JSONArray(addresses(key, options))),
                ),
            )
            .put("security", "tls")
            .put(
                "tlsSettings",
                JSONObject()
                    .put("serverName", options.sni)
                    .put("alpn", JSONArray().put(options.transport)),
            )
        if (options.fragment) {
            val mask = if (options.transport == "h2") {
                JSONObject().put(
                    "tcp",
                    JSONArray().put(
                        JSONObject().put("type", "fragment").put(
                            "settings",
                            JSONObject()
                                .put("packets", "tlshello")
                                .put("lengths", JSONArray().put("100-200"))
                                .put("delays", JSONArray().put("10-20")),
                        ),
                    ),
                )
            } else {
                JSONObject().put(
                    "udp",
                    JSONArray().put(
                        JSONObject().put("type", "noise").put(
                            "settings",
                            JSONObject()
                                .put("reset", "10-30")
                                .put("type", "exp")
                                .put("packet", "<b 0d0a0d0a><t><r 24>"),
                        ),
                    ),
                )
            }
            stream.put("finalmask", mask)
        }
        return JSONObject()
            .put("protocol", "masque")
            .put(
                "settings",
                JSONObject()
                    .put("address", node.server)
                    .put("port", node.port)
                    .put("remoteDNS", JSONArray(dnsList(options))),
            )
            .put("streamSettings", stream)
            .put("tag", tag)
    }

    private fun xrayJson(key: WarpKey, options: Options, nodes: List<Node>): String {
        val configs = JSONArray()
        nodes.forEachIndexed { i, node ->
            val cfg = JSONObject()
                .put("remarks", nodeName(options, node, i, nodes.size))
                .put("log", JSONObject().put("loglevel", "warning"))
                .put(
                    "inbounds",
                    JSONArray()
                        .put(
                            JSONObject()
                                .put("tag", "socks")
                                .put("port", 10808)
                                .put("listen", "127.0.0.1")
                                .put("protocol", "socks")
                                .put("settings", JSONObject().put("auth", "noauth").put("udp", true)),
                        )
                        .put(
                            JSONObject()
                                .put("tag", "http")
                                .put("port", 10809)
                                .put("listen", "127.0.0.1")
                                .put("protocol", "http"),
                        ),
                )
                .put(
                    "outbounds",
                    JSONArray()
                        .put(xrayOutbound(key, options, node, "proxy"))
                        .put(JSONObject().put("protocol", "freedom").put("tag", "direct"))
                        .put(JSONObject().put("protocol", "blackhole").put("tag", "block")),
                )
                .put(
                    "routing",
                    JSONObject()
                        .put("domainStrategy", "AsIs")
                        .put(
                            "rules",
                            JSONArray().put(
                                JSONObject()
                                    .put("type", "field")
                                    .put("domain", JSONArray().put("geosite:private").put("domain:ir"))
                                    .put("outboundTag", "direct"),
                            ).put(
                                JSONObject()
                                    .put("type", "field")
                                    .put("ip", JSONArray().put("geoip:private").put("geoip:ir"))
                                    .put("outboundTag", "direct"),
                            ),
                        ),
                )
            configs.put(cfg)
        }
        return if (nodes.size == 1) configs.getJSONObject(0).toString(2) else configs.toString(2)
    }

    private fun clashYaml(key: WarpKey, options: Options, nodes: List<Node>): String {
        val names = nodes.mapIndexed { i, n -> nodeName(options, n, i, nodes.size) }
        val sb = StringBuilder()
        sb.appendLine("# Aether — WARP MASQUE for Clash/Mihomo")
        sb.appendLine("mixed-port: 7890")
        sb.appendLine("allow-lan: false")
        sb.appendLine("mode: rule")
        sb.appendLine("log-level: info")
        sb.appendLine("ipv6: ${nodes.any { it.server.contains(":") }}")
        sb.appendLine("dns:")
        sb.appendLine("  enable: true")
        sb.appendLine("  enhanced-mode: fake-ip")
        sb.appendLine("  nameserver: [ ${dnsList(options).joinToString(", ")} ]")
        sb.appendLine("proxies:")
        nodes.forEachIndexed { i, node ->
            sb.appendLine("  - name: ${JSONObject.quote(names[i])}")
            sb.appendLine("    type: masque")
            sb.appendLine("    server: ${node.server}")
            sb.appendLine("    port: ${node.port}")
            sb.appendLine("    private-key: ${pemBody(key.privateKey)}")
            sb.appendLine("    public-key: ${pemBody(key.endpointPublicKey)}")
            sb.appendLine("    ip: ${key.ipv4}")
            if (options.includeIpv6 && key.ipv6.isNotBlank()) sb.appendLine("    ipv6: ${key.ipv6}")
            sb.appendLine("    uri: https://cloudflareaccess.com")
            sb.appendLine("    mtu: 1280")
            sb.appendLine("    udp: true")
            sb.appendLine("    remote-dns-resolve: true")
            sb.appendLine("    congestion-controller: bbr")
            sb.appendLine("    dns: [ ${dnsList(options).joinToString(", ")} ]")
            sb.appendLine("    sni: ${JSONObject.quote(options.sni)}")
            if (options.transport == "h2") sb.appendLine("    network: h2")
        }
        sb.appendLine("proxy-groups:")
        sb.appendLine("  - name: AETHER")
        sb.appendLine("    type: select")
        sb.appendLine("    proxies: [ ${names.joinToString(", ") { JSONObject.quote(it) }}, DIRECT ]")
        sb.appendLine("rules:")
        sb.appendLine("  - GEOIP,IR,DIRECT")
        sb.appendLine("  - MATCH,AETHER")
        return sb.toString()
    }

    private fun mahsaLink(key: WarpKey, options: Options, node: Node, index: Int, total: Int): String {
        val q = listOf(
            "transport" to options.transport,
            "address" to addresses(key, options).joinToString(","),
            "mtu" to "1280",
            "remoteDNS" to dnsList(options).first(),
            "sni" to options.sni,
            "insecure" to "1",
            "keepalive" to "5",
        ).joinToString("&") { (a, b) -> "$a=${enc(b)}" }
        return "masque://${enc(pemBody(key.privateKey))}@${hostOf(node)}:${node.port}?$q" +
            "#${enc(nodeName(options, node, index, total))}"
    }

    private fun mahsaJson(key: WarpKey, options: Options, nodes: List<Node>): String {
        val configs = JSONArray()
        nodes.forEachIndexed { i, node ->
            val settings = JSONObject()
                .put("address", JSONArray(addresses(key, options)))
                .put("endpoint", "${hostOf(node)}:${node.port}")
                .put("keepAlivePeriod", 5)
                .put("mtu", 1280)
                .put("privateKey", pemWrap(key.privateKey))
                .put("remoteDNS", JSONArray().put(dnsList(options).first()))
                .put("transport", options.transport)
            configs.put(
                JSONObject()
                    .put("remarks", nodeName(options, node, i, nodes.size))
                    .put("log", JSONObject().put("loglevel", "warning"))
                    .put(
                        "inbounds",
                        JSONArray().put(
                            JSONObject()
                                .put("tag", "socks").put("port", 10808)
                                .put("listen", "127.0.0.1").put("protocol", "socks")
                                .put(
                                    "settings",
                                    JSONObject().put("auth", "noauth").put("udp", true),
                                ),
                        ),
                    )
                    .put(
                        "outbounds",
                        JSONArray()
                            .put(
                                JSONObject()
                                    .put("protocol", "masque")
                                    .put("settings", settings)
                                    .put(
                                        "streamSettings",
                                        JSONObject()
                                            .put("network", "tcp")
                                            .put("security", "tls")
                                            .put(
                                                "tlsSettings",
                                                JSONObject()
                                                    .put("allowInsecure", true)
                                                    .put("alpn", JSONArray().put(options.transport))
                                                    .put("serverName", options.sni),
                                            ),
                                    )
                                    .put("tag", "proxy"),
                            )
                            .put(JSONObject().put("protocol", "freedom").put("tag", "direct")),
                    ),
            )
        }
        return if (nodes.size == 1) configs.getJSONObject(0).toString(2) else configs.toString(2)
    }

    private fun shadowrocketLink(key: WarpKey, options: Options, node: Node, index: Int, total: Int): String {
        val q = listOf(
            "publicKey" to pemBody(key.endpointPublicKey),
            "privateKey" to pemBody(key.privateKey),
            "ip" to key.ipv4,
            "dns" to dnsList(options).joinToString(","),
            "sni" to options.sni,
            "h2" to if (options.transport == "h2") "1" else "0",
            "flag" to "CDN",
        ).joinToString("&") { (a, b) -> "$a=${enc(b)}" }
        return "masque://${hostOf(node)}:${node.port}?$q#${enc(nodeName(options, node, index, total))}"
    }

    private fun v2boxLink(key: WarpKey, options: Options, node: Node, index: Int, total: Int): String {
        val q = listOf(
            "insecure" to "0",
            "publickey" to pemBody(key.endpointPublicKey),
            "security" to "tls",
            "alpn" to options.transport,
            "type" to "masque",
            "sni" to options.sni,
            "allowInsecure" to "0",
            "dns" to dnsList(options).first(),
            "address" to addresses(key, options).joinToString(","),
        ).joinToString("&") { (a, b) -> "$a=${enc(b)}" }
        return "masque://${enc(pemBody(key.privateKey))}@${hostOf(node)}:${node.port}?$q" +
            "#${enc(nodeName(options, node, index, total))}"
    }

    /** A native Aether station matching the workshop choices. */
    fun aetherProfile(options: Options, name: String): Profile {
        val node = nodesFor(options.copy(count = 1)).first()
        return Profile(
            id = "",
            name = name.ifBlank { options.name.ifBlank { "Aether MASQUE" } },
            method = Method.MASQUE,
            peer = "${hostOf(node)}:${node.port}",
            sni = options.sni,
            h2 = options.transport == "h2",
            fragment = options.fragment,
            tunnelDns = dnsList(options).joinToString(","),
        )
    }
}
