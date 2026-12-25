package com.aethergui.app.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

/**
 * Server-panel issuance: creates a real user on the operator's own panel
 * (Marzban or 3x-ui) with enforceable volume / duration / device caps and
 * returns the subscription or share link the panel issued.
 *
 * This is the honest counterpart to the quick WARP build: caps only bind
 * when a server the operator controls enforces them.
 */
object PanelClient {

    enum class PanelType(val label: String) { MARZBAN("Marzban"), XUI("3x-ui") }

    data class IssueRequest(
        val type: PanelType,
        val baseUrl: String,
        val adminUser: String,
        val adminPassword: String,
        val username: String,
        val days: Int,
        val volumeGb: Int,
        val deviceLimit: Int,
        val inboundId: Int = 0,
    )

    data class Issued(
        val username: String,
        val link: String,
        val subscriptionUrl: String = "",
        val expiresAtMs: Long = 0L,
        val volumeBytes: Long = 0L,
        val note: String = "",
    )

    /** Blocking; call from IO. Throws IllegalStateException with a readable message. */
    fun issue(request: IssueRequest): Issued {
        val base = request.baseUrl.trim().trimEnd('/')
        require(base.startsWith("http://") || base.startsWith("https://")) {
            "panel URL must start with http:// or https://"
        }
        return when (request.type) {
            PanelType.MARZBAN -> issueMarzban(base, request)
            PanelType.XUI -> issueXui(base, request)
        }
    }

    // ---------------------------------------------------------------- Marzban

    private fun issueMarzban(base: String, req: IssueRequest): Issued {
        val tokenBody = form(
            "username" to req.adminUser,
            "password" to req.adminPassword,
            "grant_type" to "password",
        )
        val tokenJson = JSONObject(
            http(
                "$base/api/admin/token", method = "POST", body = tokenBody,
                contentType = "application/x-www-form-urlencoded",
            ),
        )
        val token = tokenJson.optString("access_token")
        if (token.isBlank()) throw IllegalStateException("Marzban login failed")
        val auth = mapOf("Authorization" to "Bearer $token")

        // Discover inbounds so the user is created on protocols that exist.
        val proxies = JSONObject()
        val inbounds = JSONObject()
        runCatching {
            val raw = JSONObject(http("$base/api/inbounds", headers = auth))
            val keys = raw.keys()
            while (keys.hasNext()) {
                val protocol = keys.next()
                val tags = raw.optJSONArray(protocol) ?: continue
                if (tags.length() == 0) continue
                proxies.put(protocol, JSONObject())
                val tagList = JSONArray()
                for (i in 0 until tags.length()) {
                    tags.optJSONObject(i)?.optString("tag")?.takeIf { it.isNotBlank() }
                        ?.let { tagList.put(it) }
                }
                if (tagList.length() > 0) inbounds.put(protocol, tagList)
            }
        }
        if (proxies.length() == 0) {
            proxies.put("vless", JSONObject())
            inbounds.put("vless", JSONArray().put("VLESS TCP REALITY"))
        }

        val expireSec = if (req.days > 0) {
            System.currentTimeMillis() / 1000 + req.days * 86_400L
        } else 0L
        val volumeBytes = if (req.volumeGb > 0) req.volumeGb * 1024L * 1024 * 1024 else 0L
        val payload = JSONObject()
            .put("username", req.username)
            .put("proxies", proxies)
            .put("inbounds", inbounds)
            .put("expire", expireSec)
            .put("data_limit", volumeBytes)
            .put("data_limit_reset_strategy", "no_reset")
            .put("status", "active")
            .put("note", "Issued by Aether Sky Radio")
        val created = JSONObject(
            http(
                "$base/api/user", method = "POST", body = payload.toString(),
                contentType = "application/json", headers = auth,
            ),
        )
        val links = created.optJSONArray("links")
        val firstLink = if (links != null && links.length() > 0) links.optString(0) else ""
        val sub = created.optString("subscription_url")
        val subAbsolute = when {
            sub.isBlank() -> ""
            sub.startsWith("http") -> sub
            else -> base + if (sub.startsWith("/")) sub else "/$sub"
        }
        return Issued(
            username = req.username,
            link = firstLink.ifBlank { subAbsolute },
            subscriptionUrl = subAbsolute,
            expiresAtMs = expireSec * 1000,
            volumeBytes = volumeBytes,
            note = "Marzban",
        )
    }

    // ------------------------------------------------------------------ 3x-ui

    private fun issueXui(base: String, req: IssueRequest): Issued {
        // Login and keep the session cookie.
        val loginConn = open("$base/login", "POST")
        loginConn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        writeBody(loginConn, form("username" to req.adminUser, "password" to req.adminPassword))
        val loginText = readBody(loginConn)
        val cookie = loginConn.headerFields["Set-Cookie"]
            ?.joinToString("; ") { it.substringBefore(";") }
            ?: throw IllegalStateException("3x-ui login failed: ${loginText.take(120)}")
        val headers = mapOf("Cookie" to cookie)

        val inboundId = if (req.inboundId > 0) req.inboundId else firstInboundId(base, headers)
        val uuid = UUID.randomUUID().toString()
        val expiryMs = if (req.days > 0) {
            System.currentTimeMillis() + req.days * 86_400_000L
        } else 0L
        val volumeBytes = if (req.volumeGb > 0) req.volumeGb * 1024L * 1024 * 1024 else 0L
        val client = JSONObject()
            .put("id", uuid)
            .put("email", req.username)
            .put("totalGB", volumeBytes)
            .put("expiryTime", expiryMs)
            .put("limitIp", req.deviceLimit)
            .put("enable", true)
            .put("flow", "")
            .put("subId", UUID.randomUUID().toString().replace("-", "").take(16))
        val payload = JSONObject()
            .put("id", inboundId)
            .put("settings", JSONObject().put("clients", JSONArray().put(client)).toString())
        val result = JSONObject(
            http(
                "$base/panel/api/inbounds/addClient", method = "POST",
                body = payload.toString(), contentType = "application/json", headers = headers,
            ),
        )
        if (!result.optBoolean("success", false)) {
            throw IllegalStateException(
                "3x-ui addClient failed: ${result.optString("msg").ifBlank { result.toString().take(160) }}",
            )
        }
        val link = runCatching { buildXuiLink(base, headers, inboundId, uuid, req.username) }
            .getOrDefault("")
        return Issued(
            username = req.username,
            link = link,
            expiresAtMs = expiryMs,
            volumeBytes = volumeBytes,
            note = if (link.isBlank()) {
                "3x-ui user created (UUID $uuid); copy the link from the panel"
            } else "3x-ui",
        )
    }

    private fun firstInboundId(base: String, headers: Map<String, String>): Int {
        val list = JSONObject(http("$base/panel/api/inbounds/list", headers = headers))
        val obj = list.optJSONArray("obj")
        if (obj == null || obj.length() == 0) {
            throw IllegalStateException("3x-ui has no inbounds; create one in the panel first")
        }
        return obj.getJSONObject(0).optInt("id")
    }

    private fun buildXuiLink(
        base: String,
        headers: Map<String, String>,
        inboundId: Int,
        uuid: String,
        email: String,
    ): String {
        val resp = JSONObject(http("$base/panel/api/inbounds/get/$inboundId", headers = headers))
        val inbound = resp.optJSONObject("obj") ?: return ""
        val protocol = inbound.optString("protocol", "vless")
        val port = inbound.optInt("port")
        val host = URL(base).host
        val stream = JSONObject(inbound.optString("streamSettings", "{}"))
        val network = stream.optString("network", "tcp")
        val security = stream.optString("security", "none")
        val params = mutableListOf(
            "type" to network,
            "security" to security,
            "encryption" to "none",
        )
        when (security) {
            "reality" -> {
                val reality = stream.optJSONObject("realitySettings")
                val settings = reality?.optJSONObject("settings")
                params += "pbk" to (settings?.optString("publicKey") ?: "")
                params += "fp" to (settings?.optString("fingerprint") ?: "chrome")
                val names = reality?.optJSONArray("serverNames")
                params += "sni" to (names?.optString(0) ?: "")
                val shortIds = reality?.optJSONArray("shortIds")
                params += "sid" to (shortIds?.optString(0) ?: "")
                params += "spx" to (settings?.optString("spiderX") ?: "/")
            }
            "tls" -> {
                val tls = stream.optJSONObject("tlsSettings")
                params += "sni" to (tls?.optString("serverName") ?: "")
                params += "fp" to (tls?.optString("fingerprint") ?: "chrome")
            }
        }
        when (network) {
            "ws" -> {
                val ws = stream.optJSONObject("wsSettings")
                params += "path" to (ws?.optString("path") ?: "/")
                val wsHost = ws?.optJSONObject("headers")?.optString("Host") ?: ""
                if (wsHost.isNotBlank()) params += "host" to wsHost
            }
            "grpc" -> {
                val grpc = stream.optJSONObject("grpcSettings")
                params += "serviceName" to (grpc?.optString("serviceName") ?: "")
            }
        }
        val query = params.filter { it.second.isNotBlank() }
            .joinToString("&") { (a, b) -> "$a=${URLEncoder.encode(b, "UTF-8")}" }
        val remark = URLEncoder.encode(
            inbound.optString("remark").ifBlank { email }, "UTF-8",
        ).replace("+", "%20")
        return "$protocol://$uuid@$host:$port?$query#$remark"
    }

    // ------------------------------------------------------------------- http

    private fun form(vararg pairs: Pair<String, String>): String =
        pairs.joinToString("&") { (a, b) ->
            "${URLEncoder.encode(a, "UTF-8")}=${URLEncoder.encode(b, "UTF-8")}"
        }

    private fun open(url: String, method: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 20_000
        conn.readTimeout = 20_000
        conn.setRequestProperty("User-Agent", "Aether-SkyRadio")
        return conn
    }

    private fun writeBody(conn: HttpURLConnection, body: String) {
        conn.doOutput = true
        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body) }
    }

    private fun readBody(conn: HttpURLConnection): String {
        val code = conn.responseCode
        val stream = if (code in 200..399) conn.inputStream else conn.errorStream
        val text = stream?.let {
            BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText()
        } ?: ""
        if (code !in 200..399) throw IllegalStateException("HTTP $code: ${text.take(160)}")
        return text
    }

    private fun http(
        url: String,
        method: String = "GET",
        body: String? = null,
        contentType: String? = null,
        headers: Map<String, String> = emptyMap(),
    ): String {
        val conn = open(url, method)
        headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
        if (contentType != null) conn.setRequestProperty("Content-Type", contentType)
        try {
            if (body != null) writeBody(conn, body)
            return readBody(conn)
        } finally {
            conn.disconnect()
        }
    }
}
