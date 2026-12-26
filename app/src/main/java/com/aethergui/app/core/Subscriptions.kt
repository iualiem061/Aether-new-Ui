package com.aethergui.app.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Base64
import java.util.UUID
import java.util.zip.GZIPInputStream

/**
 * v1.0.21, Feature A: subscription import.
 *
 * A subscription is one URL the provider hands out - its body is either a
 * base64 blob or a raw multi-line list of share links. [parseSubscriptionBody]
 * is the pure half (JVM-testable): it never throws, it returns only the links
 * it could honestly parse and how many lines it had to refuse. The store half
 * mirrors [ProfileStore]: one JSON document, one StateFlow. Refresh policy is
 * the honest, simple one: a refresh REPLACES the profiles of that
 * subscription, except favourites which stay untouched, and the result is
 * reported as added/updated/removed - never a silent rebuild.
 */
object Subscriptions {

    @Serializable
    data class Subscription(
        val id: String,
        val name: String,
        val url: String,
        val addedAt: Long = System.currentTimeMillis(),
        val lastRefreshAt: Long = 0,
    )

    /** What one refresh actually did, for the snackbar. */
    data class RefreshResult(
        val added: Int,
        val updated: Int,
        val removed: Int,
        val failedLines: Int,
        val error: String? = null,
    ) {
        val ok: Boolean get() = error == null && (added + updated > 0 || failedLines == 0)
    }

    /** One share link parsed out of a subscription body, pre-subscription-tag. */
    data class ParsedLink(val profile: Profile)

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }

    // ------------------------------------------------------------- parsing --

    /**
     * Decodes a subscription body into profiles. Accepts base64 (standard or
     * URL-safe, padded or not), a raw multi-line list, or a mix - the same
     * forms every provider and PattNG hand out. Blank and `#` lines are
     * skipped; anything that is not a vless/trojan/vmess/ss/hysteria2 link
     * counts as a failed line. Never throws.
     */
    data class ParseReport(
        val profiles: List<Profile>,
        val failedLines: Int,
        val unsupportedSchemes: Map<String, Int> = emptyMap(),
        val formatError: String? = null,
    )

    fun parseSubscriptionBody(text: String): List<Profile> = parseReport(text).profiles

    /** Single parse pass with honest failed/unsupported accounting. */
    fun parseReport(text: String): ParseReport {
        val cleaned = text.trim().trim('\uFEFF', '\u200B', '\u200C', '\u200D')
        val body = decodeIfBase64(cleaned)
        val trimmed = body.trim()
        val formatError = when {
            trimmed.startsWith("<") -> "html"
            trimmed.contains("proxies:") && trimmed.contains("proxy-groups:") -> "clash"
            trimmed.startsWith("{") && trimmed.contains("\"outbounds\"") -> "json"
            trimmed.startsWith("[") && trimmed.contains("\"outbounds\"") -> "json"
            else -> null
        }
        if (formatError != null) return ParseReport(emptyList(), 0, formatError = formatError)
        val profiles = mutableListOf<Profile>()
        var failed = 0
        val unsupported = mutableMapOf<String, Int>()
        body.split('\n', '\r').map { it.trim().trim('\uFEFF') }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .forEach { line ->
                val parsed = if (XrayConfig.isXrayLink(line)) XrayConfig.parseLink(line) else null
                if (parsed != null) profiles += parsed else {
                    failed++
                    val scheme = line.substringBefore("://", "").lowercase()
                    if (scheme.isNotBlank() && scheme.length <= 20) {
                        unsupported[scheme] = (unsupported[scheme] ?: 0) + 1
                    }
                }
            }
        return ParseReport(profiles, failed, unsupported)
    }

    /**
     * Identity includes transport/security/SNI/host/path/flow: providers
     * commonly publish ws+grpc+reality variants of one endpoint, and the
     * old endpoint-only key collapsed them into one config.
     */
    fun dedupeKey(p: Profile): String = listOf(
        p.method.name, p.xrayAddress.lowercase(), p.xrayPort.toString(), p.xrayId,
        p.xrayTransport.name, p.xraySecurity.name, p.xraySni.lowercase(),
        p.xrayHost.lowercase(), p.xrayPath, p.xrayFlow, p.xrayCipher,
        p.xrayAlterId.toString(), p.xrayPbk, p.xraySid,
    ).joinToString("|")

    /** Normalize a pasted subscription URL (scheme-less host/path included). */
    fun normalizeUrl(raw: String): String? {
        var t = raw.trim().trim('<', '>', '"', '\'', '(', ')', '[', ']')
        t = t.substringBefore(' ').substringBefore('\n').trim()
        if (t.isBlank()) return null
        if (!t.startsWith("http://", true) && !t.startsWith("https://", true)) {
            if (!t.contains('.') || t.contains("://")) return null
            t = "https://$t"
        }
        return t.replace(" ", "%20")
    }

    fun looksLikeSubscriptionUrl(raw: String): Boolean {
        val t = raw.trim()
        if (t.contains('\n') || XrayConfig.isXrayLink(t)) return false
        return normalizeUrl(t) != null && (t.contains('/') || t.startsWith("http", true))
    }

    private fun decodeIfBase64(text: String): String {
        var current = text.trim().trim('\uFEFF')
        repeat(3) {
            if (current.contains("://")) return current
            val compact = current.filterNot { it.isWhitespace() }
            if (compact.length < 16 || !compact.matches(Regex("[A-Za-z0-9+/_\\-=]+"))) return current
            val normalized = compact.replace('-', '+').replace('_', '/').trimEnd('=')
            val padded = normalized + "=".repeat((4 - normalized.length % 4) % 4)
            val decoded = runCatching {
                String(Base64.getMimeDecoder().decode(padded), Charsets.UTF_8)
            }.getOrNull() ?: return current
            if (decoded.any { it < ' ' && it != '\n' && it != '\r' && it != '\t' }) return current
            if (decoded == current) return current
            current = decoded.trim().trim('\uFEFF')
        }
        return current
    }

    // ---------------------------------------------------------------- store --

    class SubscriptionStore(context: Context) {

        private val file = File(context.filesDir, "subscriptions.json")

        private val _subscriptions = MutableStateFlow<List<Subscription>>(read())
        val subscriptions: StateFlow<List<Subscription>> = _subscriptions.asStateFlow()

        private fun read(): List<Subscription> {
            if (!file.exists()) return emptyList()
            return runCatching { json.decodeFromString<List<Subscription>>(file.readText()) }
                .getOrElse {
                    runCatching { file.copyTo(File(file.parentFile, "subscriptions.json.bak"), overwrite = true) }
                    emptyList()
                }
        }

        private fun write(list: List<Subscription>) {
            runCatching { file.writeText(json.encodeToString(list)) }
            _subscriptions.update { list }
        }

        fun byId(id: String?): Subscription? = _subscriptions.value.firstOrNull { it.id == id }

        fun add(name: String, url: String): Subscription {
            val sub = Subscription(id = UUID.randomUUID().toString(), name = name, url = url)
            write(_subscriptions.value + sub)
            return sub
        }

        fun markRefreshed(id: String) {
            write(_subscriptions.value.map {
                if (it.id == id) it.copy(lastRefreshAt = System.currentTimeMillis()) else it
            })
        }

        fun remove(id: String) {
            write(_subscriptions.value.filterNot { it.id == id })
        }
    }

    // -------------------------------------------------------------- network --

    /**
     * Fetches a subscription body with the same honest plumbing as every
     * other HTTP in the app: plain HttpURLConnection, no library, NO proxy -
     * the subscription list is downloaded outside the tunnel so a broken
     * config can never cut the refresh off from its own provider.
     *
     * v1.0.22, the "import says not found" fix: in Iran most provider domains
     * are blocked on the DIRECT line, so the direct fetch dies and the user
     * reads "could not be fetched" even though the app itself owns a working
     * tunnel. When the direct attempt fails and the tunnel is live, the SAME
     * fetch is retried through the local SOCKS port - the one path that is
     * known to work on this network. Direct stays the first attempt, so a
     * captive portal or a domestic provider never rides the tunnel first.
     */
    suspend fun fetchBody(url: String, timeoutConnectMs: Int = 10_000, timeoutReadMs: Int = 15_000): String =
        withContext(Dispatchers.IO) {
            try {
                fetchOnce(url, null, timeoutConnectMs, timeoutReadMs)
            } catch (first: Throwable) {
                val throughTunnel = runCatching {
                    val s = ConnectionManager.settings.settings.value
                    ConnectionManager.state.value == ConnectionState.CONNECTED &&
                        SocksProbe.answers(s.socksPort, 900)
                }.getOrDefault(false)
                if (!throughTunnel) throw first
                // The tunnel is serving: the provider's domain almost certainly
                // needs it on this line. Retry through 127.0.0.1:<socks>.
                fetchOnce(url, ConnectionManager.settings.settings.value.socksPort, timeoutConnectMs, timeoutReadMs)
            }
        }

    /** One HTTP GET, optionally through the app's own SOCKS listener. */
    private fun fetchOnce(url: String, socksPort: Int?, timeoutConnectMs: Int, timeoutReadMs: Int): String {
        val normalized = normalizeUrl(url) ?: throw IllegalArgumentException("invalid-url")
        // Unknown UAs get HTML/Clash from many panels; if the first body has
        // no links, retry once presenting as a v2ray client.
        val first = fetchWithUa(normalized, socksPort, timeoutConnectMs, timeoutReadMs, "Aether/1.1.9")
        if (parseReport(first).profiles.isNotEmpty()) return first
        return runCatching {
            fetchWithUa(normalized, socksPort, timeoutConnectMs, timeoutReadMs, "v2rayNG/1.10.11")
        }.getOrDefault(first)
    }

    private fun fetchWithUa(
        startUrl: String, socksPort: Int?, timeoutConnectMs: Int, timeoutReadMs: Int, ua: String,
    ): String {
        var current = startUrl
        repeat(6) { hop ->
            val proxy = socksPort?.let {
                java.net.Proxy(java.net.Proxy.Type.SOCKS, java.net.InetSocketAddress("127.0.0.1", it))
            }
            val urlObj = java.net.URI(current).toURL()
            val conn = (if (proxy == null) urlObj.openConnection() else urlObj.openConnection(proxy))
                as java.net.HttpURLConnection
            try {
                conn.connectTimeout = timeoutConnectMs
                conn.readTimeout = timeoutReadMs
                conn.instanceFollowRedirects = false // manual: cross-protocol too
                conn.setRequestProperty("User-Agent", ua)
                conn.setRequestProperty("Accept", "*/*")
                conn.setRequestProperty("Accept-Encoding", "gzip")
                val code = conn.responseCode
                if (code in 301..308) {
                    val loc = conn.getHeaderField("Location")
                        ?: throw IllegalStateException("HTTP $code")
                    current = java.net.URI(current).resolve(loc).toString()
                    if (hop == 5) throw IllegalStateException("redirect-loop")
                    return@repeat
                }
                if (code !in 200..299) throw IllegalStateException("HTTP $code")
                val raw = if (conn.contentEncoding?.contains("gzip", true) == true) {
                    GZIPInputStream(conn.inputStream)
                } else conn.inputStream
                val bytes = raw.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        out.write(buf, 0, n)
                        if (out.size() > 8 * 1024 * 1024) throw IllegalStateException("too-large")
                    }
                    out.toByteArray()
                }
                val charset = conn.contentType?.substringAfter("charset=", "")?.substringBefore(';')
                    ?.trim()?.takeIf { it.isNotBlank() }
                    ?.let { runCatching { charset(it) }.getOrNull() } ?: Charsets.UTF_8
                return String(bytes, charset)
            } finally {
                conn.disconnect()
            }
        }
        throw IllegalStateException("redirect-loop")
    }

    // -------------------------------------------------------------- refresh --

    /**
     * Applies a subscription body to the store: adds the configs that are
     * new, updates the ones whose endpoint drifted, removes the ones the
     * provider dropped - except favourites, which the user pinned by hand
     * and a refresh may never touch. The returned counts go verbatim into
     * the snackbar; on a network failure nothing in the store changes.
     */
    fun applySubscriptionBody(store: ProfileStore, subscriptionId: String, body: String): RefreshResult {
        val report = parseReport(body)
        if (report.profiles.isEmpty()) {
            return RefreshResult(
                0, 0, 0, report.failedLines,
                error = report.formatError?.let { "format-$it" } ?: "no-valid-links",
            )
        }
        val incoming = report.profiles
            .map { it.copy(id = "", subscriptionId = subscriptionId) }
            .distinctBy { dedupeKey(it) }
        val incomingByKey = incoming.associateBy { dedupeKey(it) }
        val existing = store.profiles.value.filter { it.subscriptionId == subscriptionId }
        val existingKeys = existing.map { dedupeKey(it) }.toSet()
        var added = 0; var updated = 0; var removed = 0
        val next = store.profiles.value.toMutableList()
        existing.forEach { current ->
            val fresh = incomingByKey[dedupeKey(current)]
            val idx = next.indexOfFirst { it.id == current.id }
            if (idx < 0) return@forEach
            if (fresh == null) {
                if (!current.favorite) { next.removeAt(idx); removed++ }
            } else {
                next[idx] = fresh.copy(id = current.id, favorite = current.favorite)
                updated++
            }
        }
        incoming.forEach { fresh ->
            if (dedupeKey(fresh) !in existingKeys) {
                next += fresh.copy(id = UUID.randomUUID().toString()); added++
            }
        }
        store.replaceAll(next) // one write, not O(n^2) rewrites
        return RefreshResult(added, updated, removed, report.failedLines)
    }

    /** Lines the parser had to refuse, including unparseable xray links. */
    fun countFailedLines(text: String): Int = parseReport(text).failedLines
}
