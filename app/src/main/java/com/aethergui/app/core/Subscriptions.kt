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
    /** Candidate lines of a body: decoded, trimmed, blanks/comments out. */
    private fun candidateLines(text: String): List<String> =
        decodeIfBase64(text.trim()).split('\n', '\r')
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }

    fun parseSubscriptionBody(text: String): List<Profile> =
        candidateLines(text).mapNotNull { line ->
            if (XrayConfig.isXrayLink(line)) XrayConfig.parseLink(line) else null
        }

    /**
     * The dedupe key inside one subscription: same server+protocol+
     * credential AND same transport/security/SNI are the same config.
     * Providers routinely list one endpoint as ws+tls, grpc+reality and
     * tcp+none side by side - those are different configs that connect
     * differently, and the old key silently collapsed them into one.
     */
    fun dedupeKey(p: Profile): String =
        "${p.method}|${p.xrayAddress.lowercase()}|${p.xrayPort}|${p.xrayId}" +
            "|${p.xrayTransport}|${p.xraySecurity}|${p.xraySni.lowercase()}"

    /**
     * Base64 is only tried when the text does not ALREADY look like a link
     * list - a raw list that happens to decode as base64 garbage must never
     * win over its own plain content.
     */
    private fun decodeIfBase64(text: String): String {
        if (text.contains("://")) return text
        if (!text.matches(Regex("[A-Za-z0-9+/_\\-=\r\n ]+"))) return text
        val compact = text.replace('\n', ' ').replace('\r', ' ').trim()
        val normalized = compact.replace('-', '+').replace('_', '/')
        val padded = normalized + "=".repeat((4 - normalized.length % 4) % 4)
        return runCatching {
            val decoded = String(Base64.getMimeDecoder().decode(padded), Charsets.UTF_8)
            // A decoded body that still looks like text wins; binary junk
            // (control characters everywhere) falls back to the raw input.
            if (decoded.any { it < ' ' && it != '\n' && it != '\r' && it != '\t' }) text else decoded
        }.getOrDefault(text)
    }

    // ---------------------------------------------------------------- store --

    class SubscriptionStore(context: Context) {

        private val file = File(context.filesDir, "subscriptions.json")

        private val _subscriptions = MutableStateFlow<List<Subscription>>(read())
        val subscriptions: StateFlow<List<Subscription>> = _subscriptions.asStateFlow()

        private fun read(): List<Subscription> = runCatching {
            if (!file.exists()) emptyList()
            else json.decodeFromString<List<Subscription>>(file.readText())
        }.getOrDefault(emptyList())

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
        val proxy = socksPort?.let {
            java.net.Proxy(java.net.Proxy.Type.SOCKS, java.net.InetSocketAddress("127.0.0.1", it))
        }
        val conn = (java.net.URI(url).toURL().openConnection(proxy) as java.net.HttpURLConnection).apply {
            connectTimeout = timeoutConnectMs
            readTimeout = timeoutReadMs
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "AetherGUI/1.0.24")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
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
        val parsed = parseSubscriptionBody(body)
        val failed = countFailedLines(body)
        if (parsed.isEmpty()) {
            return RefreshResult(0, 0, 0, failed, error = "no-valid-links")
        }
        // Dedupe WITHIN the incoming body first: a provider listing the
        // same config twice (or the same line repeated) must not create
        // twins in the store. First occurrence wins.
        val incoming = parsed
            .map { it.copy(id = "", subscriptionId = subscriptionId) }
            .distinctBy { dedupeKey(it) }
        val incomingKeys = incoming.map { dedupeKey(it) }.toSet()
        val existing = store.profiles.value.filter { it.subscriptionId == subscriptionId }

        var added = 0
        var updated = 0
        var removed = 0

        // Update-in-place: the surviving configs keep their id (and their
        // favourite flag), so a refresh never breaks the active-profile pick.
        // Pre-existing twins (same dedupe key, from before incoming dedupe)
        // are cleaned here: the first survives, later non-favourites go.
        val seenExistingKeys = mutableSetOf<String>()
        existing.forEach { current ->
            if (!seenExistingKeys.add(dedupeKey(current))) {
                if (!current.favorite) {
                    store.delete(current.id)
                    removed++
                }
                return@forEach
            }
            val fresh = incoming.firstOrNull { dedupeKey(it) == dedupeKey(current) }
            if (fresh == null) {
                if (!current.favorite) {
                    store.delete(current.id)
                    removed++
                }
            } else {
                val merged = current.copy(
                    name = fresh.name,
                    method = fresh.method,
                    xrayAddress = fresh.xrayAddress,
                    xrayPort = fresh.xrayPort,
                    xrayId = fresh.xrayId,
                    xrayFlow = fresh.xrayFlow,
                    xrayCipher = fresh.xrayCipher,
                    xraySecurity = fresh.xraySecurity,
                    xrayTransport = fresh.xrayTransport,
                    xraySni = fresh.xraySni,
                    xrayHost = fresh.xrayHost,
                    xrayPath = fresh.xrayPath,
                    xrayFp = fresh.xrayFp,
                    xrayAlpn = fresh.xrayAlpn,
                    xrayCipherSuites = fresh.xrayCipherSuites,
                    xrayPbk = fresh.xrayPbk,
                    xraySid = fresh.xraySid,
                    xraySpx = fresh.xraySpx,
                    xrayInsecure = fresh.xrayInsecure,
                    // v1.0.22: the new protocol fields ride the refresh too -
                    // otherwise a provider's new ss/hysteria2 endpoint kept
                    // the old obfs/auth while claiming to be fresh.
                    xrayObfs = fresh.xrayObfs,
                    xrayObfsPassword = fresh.xrayObfsPassword,
                    xrayGrpcMultiMode = fresh.xrayGrpcMultiMode,
                    xrayXhttpMode = fresh.xrayXhttpMode,
                )
                store.replace(merged)
                updated++
            }
        }
        incoming.forEach { fresh ->
            if (existing.none { dedupeKey(it) == dedupeKey(fresh) }) {
                store.add(fresh)
                added++
            }
        }
        return RefreshResult(added, updated, removed, failed)
    }

    /**
     * Lines the parser had to refuse - reported honestly, never hidden:
     * every candidate line that did not become a profile, including
     * link-shaped lines whose payload was broken (the old count only
     * tallied non-link lines, so a subscription of broken vless:// lines
     * reported zero failures).
     */
    fun countFailedLines(text: String): Int =
        candidateLines(text).size - parseSubscriptionBody(text).size
}
