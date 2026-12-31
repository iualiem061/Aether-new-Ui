package com.aethergui.app.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URI
import java.util.Base64
import java.util.UUID
import java.util.zip.GZIPInputStream
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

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

    /** Fail-closed fetch routing: while a tunnel is expected, no
     *  direct fetch may leak the real IP/DNS. Pure for unit tests. */
    internal fun tunnelExpected(state: ConnectionState): Boolean =
        state == ConnectionState.CONNECTED ||
            state == ConnectionState.CONNECTING ||
            state == ConnectionState.DISCONNECTING

    internal fun directFetchAllowed(state: ConnectionState): Boolean =
        !tunnelExpected(state)

    @Serializable
    data class Subscription(
        val id: String,
        val name: String,
        val url: String,
        val addedAt: Long = System.currentTimeMillis(),
        val lastRefreshAt: Long = 0,
        /** Last scheduled-refresh attempt, success or failure. Persisted
         *  with the subscription so the retry floor survives process
         *  restarts; defaults to 0 for stores/backups from before it. */
        val lastAttemptAt: Long = 0,
        /** Provider-reported usage from Subscription-Userinfo; 0 = unknown. */
        val uploadBytes: Long = 0,
        val downloadBytes: Long = 0,
        val totalBytes: Long = 0,
        /** Provider expiry, epoch seconds; 0 = unknown / never. */
        val expireAtSec: Long = 0,
    ) {
        val remainingBytes: Long?
            get() = if (totalBytes > 0) {
                (totalBytes - uploadBytes - downloadBytes).coerceAtLeast(0)
            } else {
                null
            }
    }

    data class UserInfo(
        val uploadBytes: Long = 0,
        val downloadBytes: Long = 0,
        val totalBytes: Long = 0,
        val expireAtSec: Long = 0,
    )

    data class FetchResult(val body: String, val userInfo: UserInfo? = null)

    /** Parse `upload=..; download=..; total=..; expire=..`; null if empty. */
    internal fun parseUserInfo(header: String?): UserInfo? {
        if (header.isNullOrBlank()) return null
        val values = header.split(';').mapNotNull { part ->
            val kv = part.split('=', limit = 2)
            if (kv.size != 2) null else kv[0].trim().lowercase() to
                kv[1].trim().toLongOrNull()?.coerceAtLeast(0)
        }.toMap()
        val info = UserInfo(
            uploadBytes = values["upload"] ?: 0,
            downloadBytes = values["download"] ?: 0,
            totalBytes = values["total"] ?: 0,
            expireAtSec = values["expire"] ?: 0,
        )
        return info.takeIf {
            it.uploadBytes > 0 || it.downloadBytes > 0 ||
                it.totalBytes > 0 || it.expireAtSec > 0
        }
    }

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
    /**
     * A share link anywhere inside a line. Free-source bodies (HosseinKoofi
     * above all) paste Telegram captions glued straight onto the link -
     * "…جدیدvmess://…" with no space - so a startsWith check refused roughly
     * half that body. Extracting the link itself rescues those lines; a line
     * with no link at all stays a candidate so it still counts as failed.
     */
    private val LINK_REGEX =
        Regex("""(?i)(?:vless|vmess|trojan|ss|hysteria2|hy2)://[^\s"'<>]+""")

    /** Candidate lines of a body: decoded, trimmed, blanks/comments out,
     *  embedded links extracted from caption-glued lines. */
    private fun candidateLines(text: String): List<String> =
        decodeIfBase64(text.trim()).split('\n', '\r')
            .flatMap { raw ->
                val line = raw.trim().trimStart('\uFEFF')
                if (line.isEmpty() || line.startsWith("#")) {
                    emptyList()
                } else {
                    val found = LINK_REGEX.findAll(line)
                        .map { it.value.trimEnd('.', ',', ';', ')', ']', '*', '|') }
                        .toList()
                    when {
                        found.isNotEmpty() -> found
                        else -> expandBase64Line(line) ?: listOf(line)
                    }
                }
            }

    /**
     * Mixed bodies exist in the wild: a header/comment line carrying a
     * URL (so the whole-body base64 decode above stands down) plus the
     * actual list as one or more base64 lines. A long base64-only line
     * that decodes to text containing share links expands into those
     * links; anything else stays a candidate line and counts failed.
     */
    private fun expandBase64Line(line: String): List<String>? {
        if (line.length < 40) return null
        if (!line.matches(Regex("[A-Za-z0-9+/_\\-=]+"))) return null
        val decoded = decodeIfBase64(line)
        if (decoded == line || !decoded.contains("://")) return null
        val links = decoded.split('\n', '\r').flatMap { raw ->
            LINK_REGEX.findAll(raw.trim())
                .map { it.value.trimEnd('.', ',', ';', ')', ']', '*', '|') }
                .toList()
        }
        return links.ifEmpty { null }
    }


    /** Manual repository links: GitHub/GitLab blob pages become raw file
     *  URLs; direct links pass through. Scheme-less github.com links too. */
    fun candidateSubscriptionUrls(raw: String): List<String> {
        var u = raw.trim()
        if (u.isEmpty()) return emptyList()
        if (!u.contains("://")) u = "https://$u"
        val out = linkedSetOf(u)
        val gh = Regex("""^https://github\.com/([^/]+)/([^/]+)/(?:blob|raw)/(.+)$""").find(u)
        if (gh != null) out.add("https://raw.githubusercontent.com/${gh.groupValues[1]}/${gh.groupValues[2]}/${gh.groupValues[3].substringBefore('?')}")
        if (u.contains("/-/blob/")) out.add(u.replace("/-/blob/", "/-/raw/"))
        if (u.contains("?raw=1")) out.add(u.replace("?raw=1", ""))
        // Raw first: the HTML blob page never parses as configs.
        return out.sortedByDescending { it.contains("raw.githubusercontent") || it.contains("/-/raw/") }
    }

    /** Clash/Mihomo YAML (proxies:) auto-detection: each entry is turned
     *  into its share link and parsed by the same honest parser. */
    fun parseClashYaml(text: String): List<Profile> {
        if (!Regex("""(?m)^proxies\s*:""").containsMatchIn(text)) return emptyList()
        val body = text.substringAfter(Regex("""(?m)^proxies\s*:\s*$""").find(text)?.value ?: return emptyList())
        // Entries start with "- " at the proxies indent; stop at next top key.
        val entries = mutableListOf<String>()
        var cur: StringBuilder? = null
        for (line in body.lines()) {
            if (Regex("""^[A-Za-z][\w-]*\s*:""").containsMatchIn(line)) break
            if (Regex("""^\s*-\s""").containsMatchIn(line)) {
                cur?.let { entries.add(it.toString()) }; cur = StringBuilder(line).append('\n')
            } else cur?.append(line)?.append('\n')
        }
        cur?.let { entries.add(it.toString()) }
        return entries.mapNotNull { clashEntryToLink(it) }
            .mapNotNull { XrayConfig.parseLink(it) }
    }

    private fun clashField(block: String, vararg keys: String): String? {
        for (k in keys) {
            val m = Regex("""(?m)^\s*-?\s*${Regex.escape(k)}\s*:\s*(.+?)\s*$""").find(block) ?: continue
            return m.groupValues[1].trim().trim('"', '\'').takeIf { it.isNotEmpty() }
        }
        return null
    }

    private fun enc(s: String): String = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun clashEntryToLink(block: String): String? {
        // Flow style: - {name: x, type: vless, server: ..., port: ...}
        val flat = if (block.contains("{")) block.replace(Regex("""[,{}]"""), "\n") else block
        val type = clashField(flat, "type")?.lowercase() ?: return null
        val server = clashField(flat, "server") ?: return null
        val port = clashField(flat, "port")?.toIntOrNull() ?: return null
        val name = clashField(flat, "name") ?: type.uppercase()
        val network = clashField(flat, "network")?.lowercase() ?: "tcp"
        val tls = clashField(flat, "tls")?.lowercase() == "true"
        val sni = clashField(flat, "servername", "sni") ?: ""
        val pbk = clashField(flat, "public-key") ?: ""
        val sid = clashField(flat, "short-id") ?: ""
        val host = clashField(flat, "Host", "host") ?: ""
        val path = clashField(flat, "path") ?: ""
        val svc = clashField(flat, "grpc-service-name") ?: ""
        val flow = clashField(flat, "flow") ?: ""
        val fp = clashField(flat, "client-fingerprint") ?: ""
        val insecure = clashField(flat, "skip-cert-verify")?.lowercase() == "true"
        val q = mutableListOf<String>()
        fun add(k: String, v: String) { if (v.isNotEmpty()) q.add("$k=${enc(v)}") }
        when (type) {
            "vless", "trojan", "vmess" -> {
                val cred = if (type == "trojan") clashField(flat, "password") else clashField(flat, "uuid")
                if (cred.isNullOrEmpty()) return null
                add("type", network)
                add("security", when { pbk.isNotEmpty() -> "reality"; tls -> "tls"; else -> "none" })
                add("sni", sni); add("pbk", pbk); add("sid", sid); add("host", host)
                add("path", path); add("serviceName", svc); add("flow", flow); add("fp", fp)
                if (insecure) add("allowInsecure", "1")
                if (type == "vmess") add("alterId", clashField(flat, "alterId") ?: "0")
                return "$type://${enc(cred)}@$server:$port?${q.joinToString("&")}#${enc(name)}"
            }
            "ss" -> {
                val cipher = clashField(flat, "cipher") ?: return null
                val pass = clashField(flat, "password") ?: return null
                val user = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString("$cipher:$pass".toByteArray(Charsets.UTF_8))
                return "ss://$user@$server:$port#${enc(name)}"
            }
            "hysteria2", "hy2" -> {
                val pass = clashField(flat, "password") ?: return null
                add("sni", sni); if (insecure) add("insecure", "1")
                add("obfs", clashField(flat, "obfs") ?: "")
                add("obfs-password", clashField(flat, "obfs-password") ?: "")
                // Clash/Mihomo spells Hysteria2 hopping as ports:.
                add("mport", clashField(flat, "ports", "mport") ?: "")
                return "hysteria2://${enc(pass)}@$server:$port?${q.joinToString("&")}#${enc(name)}"
            }
            else -> return null
        }
    }

    fun parseSubscriptionBody(text: String): List<Profile> {
        val clash = parseClashYaml(text)
        if (clash.isNotEmpty()) return clash
        return candidateLines(text).mapNotNull { line ->
            if (XrayConfig.isXrayLink(line)) XrayConfig.parseLink(line) else null
        }
    }

    /**
     * The dedupe key inside one subscription: same server+protocol+
     * credential AND same transport/security/SNI are the same config.
     * Providers routinely list one endpoint as ws+tls, grpc+reality and
     * tcp+none side by side - those are different configs that connect
     * differently, and the old key silently collapsed them into one.
     */
    fun dedupeKey(p: Profile): String =
        // Every field that changes HOW the outbound dials belongs in the
        // key. Public lists repeat one CDN address+credential with many
        // different WS paths/hosts, REALITY keys and flows; the old
        // short key collapsed those into whichever came first - often
        // the dead variant - and threw the working ones away.
        "${p.method}|${p.xrayAddress.lowercase()}|${p.xrayPort}|${p.xrayId}" +
            "|${p.xrayTransport}|${p.xraySecurity}|${p.xraySni.lowercase()}" +
            "|${p.xrayHost.lowercase()}|${p.xrayPath}|${p.xrayFlow}" +
            "|${p.xrayPbk}|${p.xraySid}|${p.xrayFp}|${p.xrayAlpn.lowercase()}" +
            "|${p.xrayCipher}|${p.xrayAlterId}|${p.xrayObfs.lowercase()}" +
            "|${p.xrayObfsPassword}|${p.xrayGrpcMultiMode}|${p.xrayXhttpMode}" +
            "|${p.xrayXhttpExtra}" +
            "|${p.xrayInsecure}|${p.xrayPorts}"

    /**
     * Base64 is only tried when the text does not ALREADY look like a link
     * list - a raw list that happens to decode as base64 garbage must never
     * win over its own plain content.
     */
    private fun decodeIfBase64(text: String): String {
        if (text.contains("://")) return text
        if (!text.matches(Regex("[A-Za-z0-9+/_\\-=\\s]+"))) return text
        // Wrapped base64 (76-column lines) must lose ALL whitespace before
        // the padding math - keeping the breaks as spaces inflated the
        // length, produced wrong padding and made the decoder refuse a
        // perfectly good body.
        val compact = text.filterNot { it.isWhitespace() }
        val normalized = compact.replace('-', '+').replace('_', '/')
        val padded = normalized + "=".repeat((4 - normalized.length % 4) % 4)
        return runCatching {
            val decoded = String(Base64.getMimeDecoder().decode(padded), Charsets.UTF_8)
            // A decoded body that still looks like text wins; binary junk
            // (control characters everywhere) falls back to the raw input.
            // A few stray control bytes (Surfboardv2ray SS body) must not
            // discard thousands of good links: strip them when links exist.
            val cleaned = decoded.filter { it >= ' ' || it == '\n' || it == '\r' || it == '\t' }
            if (cleaned.contains("://")) cleaned else text
        }.getOrDefault(text)
    }

    // ---------------------------------------------------------------- store --

    class SubscriptionStore(context: Context) {

        private val file = File(context.filesDir, "subscriptions.json")

        private val _subscriptions = MutableStateFlow<List<Subscription>>(read())
        val subscriptions: StateFlow<List<Subscription>> = _subscriptions.asStateFlow()

        private fun read(): List<Subscription> =
            AtomicFile.readDecoded(file) { json.decodeFromString<List<Subscription>>(it) }
                ?: emptyList()

        private fun write(list: List<Subscription>) {
            runCatching { AtomicFile.write(file, json.encodeToString(list)) }
            _subscriptions.update { list }
        }

        fun byId(id: String?): Subscription? = _subscriptions.value.firstOrNull { it.id == id }

        fun add(name: String, url: String): Subscription {
            val sub = Subscription(id = UUID.randomUUID().toString(), name = name, url = url)
            write(_subscriptions.value + sub)
            return sub
        }

        fun markRefreshed(id: String, userInfo: UserInfo? = null) {
            write(_subscriptions.value.map {
                if (it.id == id) {
                    it.copy(
                        lastRefreshAt = System.currentTimeMillis(),
                        uploadBytes = userInfo?.uploadBytes ?: it.uploadBytes,
                        downloadBytes = userInfo?.downloadBytes ?: it.downloadBytes,
                        totalBytes = userInfo?.totalBytes ?: it.totalBytes,
                        expireAtSec = userInfo?.expireAtSec ?: it.expireAtSec,
                    )
                } else {
                    it
                }
            })
        }

        /** Records a scheduled-refresh attempt before it starts, so the
         *  retry floor holds even if the process dies mid-fetch. */
        fun markAttempted(id: String) {
            write(_subscriptions.value.map {
                if (it.id == id) it.copy(lastAttemptAt = System.currentTimeMillis()) else it
            })
        }

        fun remove(id: String) {
            write(_subscriptions.value.filterNot { it.id == id })
        }

        /** Whole-list replace in one write (encrypted-backup restore). */
        fun replaceAll(list: List<Subscription>) {
            write(list)
        }
    }

    // -------------------------------------------------------------- network --

    /** A fetch failure whose message is safe and useful in a snackbar:
     *  route + reason per attempt, never the URL itself (private
     *  subscription URLs carry tokens). */
    class FetchException(message: String) : IOException(message)

    private class HttpStatusException(val code: Int) : IOException("HTTP $code")

    private const val MAX_BODY_BYTES = 8 * 1024 * 1024
    private const val USER_AGENT = "v2rayNG/1.9.5 AetherGUI/1.1.9 (Android)"

    /**
     * Fetches a subscription body over whichever route can actually reach
     * the provider, trying the other route before giving up:
     *
     *  1. THROUGH THE TUNNEL (when the core's SOCKS listener is up): a
     *     hand-rolled SOCKS5 CONNECT carrying the DOMAIN name, so DNS is
     *     resolved at the exit, never on the filtered local line. This is
     *     the route that works for raw.githubusercontent.com in Iran while
     *     connected - the app's own package is excluded from the VPN
     *     (addDisallowedApplication), so a plain HttpURLConnection from
     *     this process ALWAYS rides the direct, filtered line no matter
     *     what the connect button says.
     *  2. DIRECT ON THE UNDERLYING NETWORK: [Network.openConnection] bound
     *     to a non-VPN network (wifi/cellular) with [Proxy.NO_PROXY], so
     *     the fetch bypasses the TUN even if split-tunneling changes, and
     *     DNS happens on that network. This is the route for domestic
     *     providers and for fetching while disconnected.
     *
     * FAIL-CLOSED routing: while a tunnel is expected (CONNECTING /
     * CONNECTED / DISCONNECTING) the fetch goes through the tunnel or
     * not at all - a direct fallback would leak the real IP and local
     * DNS to the provider exactly when the user believes they are
     * protected, and a dead tunnel must surface as an honest error,
     * not a silent direct fetch. Direct is only for the disconnected
     * bootstrap the user explicitly started (refresh/import/dashboard
     * with no tunnel to ride yet), plus a still-answering listener.
     * Every attempt is
     * logged (host + route only) and the thrown [FetchException] carries
     * each attempt's reason for the snackbar - never a bare "failed".
     *
     * The bug this replaces: the old direct attempt called
     * `url.openConnection(proxy)` with a NULL proxy, which throws
     * IllegalArgumentException ("proxy can not be null") before any byte
     * moves - so the direct route never ran at all, and the SOCKS retry
     * was gated on state==CONNECTED plus a 900ms probe, with local DNS.
     * Disconnected it failed instantly, every time; connected it failed
     * whenever that gate or local resolution of a blocked domain did.
     */
    suspend fun fetchBody(
        context: Context?,
        url: String,
        timeoutConnectMs: Int = 8_000,
        timeoutReadMs: Int = 20_000,
        requireHttps: Boolean = false,
    ): String = fetchWithInfo(
        context, url, timeoutConnectMs, timeoutReadMs, requireHttps,
    ).body

    /**
     * [requireHttps] is the emergency-bootstrap rule: the URL and
     * every redirect hop must stay https on a public host, so a
     * mirror cannot downgrade the fetch to plaintext or bounce it
     * at a LAN address. Ordinary subscriptions keep the permissive
     * behaviour their providers rely on.
     */
    suspend fun fetchWithInfo(
        context: Context?,
        url: String,
        timeoutConnectMs: Int = 8_000,
        timeoutReadMs: Int = 20_000,
        requireHttps: Boolean = false,
    ): FetchResult = withContext(Dispatchers.IO) {
        val uri = runCatching { URI(url.trim()) }.getOrNull()
        val scheme = uri?.scheme?.lowercase()
        if (uri == null || (scheme != "http" && scheme != "https") || uri.host.isNullOrBlank()) {
            throw FetchException("bad-url")
        }
        if (requireHttps && !EmergencyConnection.isSafeManifestUrl(url.trim())) {
            throw FetchException("bad-url")
        }
        val host = uri.host
        val state = runCatching { ConnectionManager.state.value }
            .getOrDefault(ConnectionState.DISCONNECTED)
        val tunnelExpected = tunnelExpected(state)
        val socksPort = runCatching {
            ConnectionManager.settings.settings.value.socksPort
        }.getOrDefault(1819)
        val socksUp = SocksProbe.answers(socksPort, 900)
        if (tunnelExpected && !socksUp) {
            // Tunnel expected but its listener is down: fail closed.
            throw FetchException(
                "tunnel-down: refusing direct fetch while $state " +
                    "(would leak real IP/DNS)",
            )
        }

        val attempts = mutableListOf<Pair<String, () -> FetchResult>>()
        if (socksUp) {
            attempts += "tunnel" to {
                fetchViaSocks(uri, socksPort, timeoutConnectMs, timeoutReadMs, requireHttps)
            }
        }
        if (tunnelExpected) {
            // Tunnel-only from here: no direct attempts are added.
            return@withContext runAttempts(host, attempts)
        }
        val networks = underlyingNetworks(context)
        if (networks.isEmpty()) {
            attempts += "direct" to {
                fetchDirect(uri, null, timeoutConnectMs, timeoutReadMs, requireHttps)
            }
        } else {
            networks.forEachIndexed { i, network ->
                attempts += (if (i == 0) "direct" else "direct${i + 1}") to {
                    fetchDirect(uri, network, timeoutConnectMs, timeoutReadMs, requireHttps)
                }
            }
        }

        runAttempts(host, attempts)
    }

    private fun runAttempts(
        host: String,
        attempts: List<Pair<String, () -> FetchResult>>,
    ): FetchResult {
        val errors = mutableListOf<String>()
        for ((route, attempt) in attempts) {
            val fetched = runCatching { attemptWithRetry(attempt) }
                .onFailure { e ->
                    val reason = describe(e)
                    errors += "$route: $reason"
                    Log.w("AetherSubs", "fetch $host via $route failed: $reason")
                    runCatching {
                        AetherProcess.append("[-] subscription fetch $host via $route failed: $reason")
                    }
                }
                .getOrNull()
            if (fetched != null && fetched.body.isNotBlank()) {
                Log.i("AetherSubs", "fetch $host via $route ok (${fetched.body.length} chars)")
                runCatching {
                    AetherProcess.append("[+] subscription fetch $host via $route ok (${fetched.body.length} chars)")
                }
                return fetched
            }
            if (fetched != null) errors += "$route: empty body"
        }
        throw FetchException(errors.joinToString(" · ").ifBlank { "no route" })
    }

    /** One retry for the transient statuses raw.githubusercontent.com
     *  really returns under load (503 Backend.max_conn, 429). */
    private fun attemptWithRetry(attempt: () -> FetchResult): FetchResult =
        try {
            attempt()
        } catch (e: HttpStatusException) {
            if (e.code != 429 && e.code != 503) throw e
            Thread.sleep(900)
            attempt()
        }

    private fun describe(e: Throwable): String {
        val msg = e.message?.takeIf { it.isNotBlank() }
        val base = if (msg != null) "${e.javaClass.simpleName}: $msg" else e.javaClass.simpleName
        return base.take(120)
    }

    /**
     * Non-VPN networks with internet, best first (validated, then
     * wifi/ethernet). Binding the connection to one of these is the
     * HttpURLConnection equivalent of VpnService.protect(): traffic and
     * DNS stay on the real underlay, outside the TUN.
     */
    private fun underlyingNetworks(context: Context?): List<Network> {
        if (context == null) return emptyList()
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE)
                as? ConnectivityManager ?: return@runCatching emptyList()
            cm.allNetworks.mapNotNull { network ->
                val caps = cm.getNetworkCapabilities(network) ?: return@mapNotNull null
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return@mapNotNull null
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                    return@mapNotNull null
                }
                var score = 0
                if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) score += 2
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                ) score += 1
                network to score
            }.sortedByDescending { it.second }.map { it.first }.distinct().take(2)
        }.getOrDefault(emptyList())
    }

    /** Direct GET bound to [network] (or unbound when none is known),
     *  following redirects by hand so http->https hops work too. */
    private fun fetchDirect(
        start: URI,
        network: Network?,
        timeoutConnectMs: Int,
        timeoutReadMs: Int,
        requireHttps: Boolean = false,
    ): FetchResult {
        var current = start
        repeat(6) {
            val conn = (
                if (network != null) {
                    network.openConnection(current.toURL(), Proxy.NO_PROXY)
                } else {
                    current.toURL().openConnection(Proxy.NO_PROXY)
                }
                ) as HttpURLConnection
            try {
                conn.connectTimeout = timeoutConnectMs
                conn.readTimeout = timeoutReadMs
                conn.instanceFollowRedirects = false
                conn.setRequestProperty("User-Agent", USER_AGENT)
                conn.setRequestProperty("Accept", "text/plain, */*")
                conn.setRequestProperty("Accept-Encoding", "identity")
                conn.setRequestProperty("Cache-Control", "no-cache")
                val code = conn.responseCode
                if (code in 301..308) {
                    val location = conn.getHeaderField("Location")
                        ?: throw HttpStatusException(code)
                    current = resolveRedirect(current, location, requireHttps)
                    return@repeat
                }
                if (code !in 200..299) throw HttpStatusException(code)
                val raw = conn.inputStream.use { readCapped(it) }
                val bytes = if (conn.contentEncoding?.contains("gzip", true) == true) {
                    gunzip(raw)
                } else {
                    raw
                }
                return FetchResult(
                    String(bytes, Charsets.UTF_8),
                    parseUserInfo(conn.getHeaderField("Subscription-Userinfo")),
                )
            } finally {
                conn.disconnect()
            }
        }
        throw FetchException("too many redirects")
    }

    private fun resolveRedirect(
        current: URI,
        location: String,
        requireHttps: Boolean = false,
    ): URI {
        val next = current.resolve(location.trim())
        val scheme = next.scheme?.lowercase()
        if ((scheme != "http" && scheme != "https") || next.host.isNullOrBlank()) {
            throw FetchException("bad redirect")
        }
        if (requireHttps &&
            !EmergencyConnection.isSafeManifestUrl(next.toString())
        ) {
            throw FetchException("bad redirect")
        }
        return next
    }

    /**
     * GET through the core's SOCKS5 listener with the domain name in the
     * CONNECT (ATYP=0x03): DNS resolves at the tunnel exit. TLS is layered
     * over the tunnel socket with SNI + hostname verification, redirects
     * are followed, chunked/gzip bodies decoded, size capped.
     */
    private fun fetchViaSocks(
        start: URI,
        socksPort: Int,
        timeoutConnectMs: Int,
        timeoutReadMs: Int,
        requireHttps: Boolean = false,
    ): FetchResult {
        var current = start
        repeat(6) {
            val host = current.host ?: throw FetchException("bad-url")
            val https = current.scheme.equals("https", ignoreCase = true)
            val targetPort = when {
                current.port != -1 -> current.port
                https -> 443
                else -> 80
            }
            val raw = Socket()
            try {
                raw.tcpNoDelay = true
                raw.connect(InetSocketAddress("127.0.0.1", socksPort), timeoutConnectMs)
                raw.soTimeout = timeoutReadMs
                socksConnect(raw, host, targetPort)
                val socket: Socket = if (https) {
                    val ssl = (SSLSocketFactory.getDefault() as SSLSocketFactory)
                        .createSocket(raw, host, targetPort, true) as SSLSocket
                    ssl.soTimeout = timeoutReadMs
                    ssl.startHandshake()
                    val verified = HttpsURLConnection.getDefaultHostnameVerifier()
                        .verify(host, ssl.session)
                    if (!verified) throw FetchException("TLS hostname mismatch for $host")
                    ssl
                } else {
                    raw
                }
                try {
                    val path = buildString {
                        append(current.rawPath?.takeIf { it.isNotEmpty() } ?: "/")
                        current.rawQuery?.let { append('?').append(it) }
                    }
                    val hostHeader = if (current.port != -1) "$host:${current.port}" else host
                    val request = "GET $path HTTP/1.1\r\n" +
                        "Host: $hostHeader\r\n" +
                        "User-Agent: $USER_AGENT\r\n" +
                        "Accept: text/plain, */*\r\n" +
                        "Accept-Encoding: identity\r\n" +
                        "Cache-Control: no-cache\r\n" +
                        "Connection: close\r\n\r\n"
                    socket.getOutputStream().apply {
                        write(request.toByteArray(Charsets.US_ASCII))
                        flush()
                    }
                    val input = BufferedInputStream(socket.getInputStream())
                    val statusLine = readAsciiLine(input)
                        ?: throw FetchException("empty response")
                    val code = statusLine.split(' ').getOrNull(1)?.toIntOrNull()
                        ?: throw FetchException("bad response: ${statusLine.take(60)}")
                    val headers = mutableMapOf<String, String>()
                    while (true) {
                        val line = readAsciiLine(input) ?: break
                        if (line.isEmpty()) break
                        val colon = line.indexOf(':')
                        if (colon > 0) {
                            headers[line.substring(0, colon).trim().lowercase()] =
                                line.substring(colon + 1).trim()
                        }
                        if (headers.size > 100) break
                    }
                    if (code in 301..308) {
                        val location = headers["location"]
                            ?: throw HttpStatusException(code)
                        current = resolveRedirect(current, location, requireHttps)
                        return@repeat
                    }
                    if (code !in 200..299) throw HttpStatusException(code)
                    val body = when {
                        headers["transfer-encoding"]?.contains("chunked", true) == true ->
                            readChunked(input)
                        headers["content-length"]?.toLongOrNull() != null ->
                            readExactly(input, headers.getValue("content-length").toLong())
                        else -> readCapped(input)
                    }
                    val bytes = if (headers["content-encoding"]?.contains("gzip", true) == true) {
                        gunzip(body)
                    } else {
                        body
                    }
                    return FetchResult(
                        String(bytes, Charsets.UTF_8),
                        parseUserInfo(headers["subscription-userinfo"]),
                    )
                } finally {
                    runCatching { socket.close() }
                }
            } finally {
                runCatching { raw.close() }
            }
        }
        throw FetchException("too many redirects")
    }

    /** SOCKS5 greeting + CONNECT with a domain address (remote DNS). */
    private fun socksConnect(socket: Socket, host: String, port: Int) {
        val out = socket.getOutputStream()
        val input = socket.getInputStream()
        out.write(byteArrayOf(0x05, 0x01, 0x00))
        out.flush()
        val greeting = readExactly(input, 2L)
        if (greeting[0] != 0x05.toByte() || greeting[1] != 0x00.toByte()) {
            throw FetchException("SOCKS greeting refused")
        }
        val hostBytes = host.toByteArray(Charsets.US_ASCII)
        require(hostBytes.size <= 255) { "host too long" }
        out.write(
            byteArrayOf(0x05, 0x01, 0x00, 0x03, hostBytes.size.toByte()) +
                hostBytes +
                byteArrayOf((port shr 8).toByte(), port.toByte()),
        )
        out.flush()
        val head = readExactly(input, 4L)
        if (head[1] != 0x00.toByte()) {
            throw FetchException("SOCKS connect refused (code ${head[1].toInt() and 0xFF})")
        }
        // Drain the bound address: ATYP + address + port.
        when (head[3].toInt() and 0xFF) {
            0x01 -> readExactly(input, 6L)
            0x03 -> {
                val len = readExactly(input, 1L)[0].toInt() and 0xFF
                readExactly(input, len.toLong() + 2L)
            }
            0x04 -> readExactly(input, 18L)
            else -> throw FetchException("SOCKS bad reply")
        }
    }

    private fun readAsciiLine(input: InputStream): String? {
        val buf = ByteArrayOutputStream()
        while (buf.size() < 8192) {
            val b = input.read()
            if (b < 0) return if (buf.size() == 0) null else buf.toString("US-ASCII").trimEnd('\r')
            if (b == '\n'.code) return buf.toString("US-ASCII").trimEnd('\r')
            buf.write(b)
        }
        throw FetchException("response line too long")
    }

    private fun readExactly(input: InputStream, count: Long): ByteArray {
        if (count < 0 || count > MAX_BODY_BYTES) throw FetchException("body too large")
        val out = ByteArrayOutputStream(count.toInt().coerceAtLeast(0))
        val buffer = ByteArray(16 * 1024)
        var remaining = count
        while (remaining > 0) {
            val n = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (n < 0) throw FetchException("truncated body")
            out.write(buffer, 0, n)
            remaining -= n
        }
        return out.toByteArray()
    }

    private fun readCapped(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > MAX_BODY_BYTES) throw FetchException("body too large")
        }
        return out.toByteArray()
    }

    private fun readChunked(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        while (true) {
            val sizeLine = readAsciiLine(input) ?: throw FetchException("truncated chunk")
            val size = sizeLine.substringBefore(';').trim().toIntOrNull(16)
                ?: throw FetchException("bad chunk size")
            if (size == 0) {
                // Trailer headers end with a blank line.
                while (true) {
                    val trailer = readAsciiLine(input)
                    if (trailer.isNullOrEmpty()) break
                }
                break
            }
            out.write(readExactly(input, size.toLong()))
            if (out.size() > MAX_BODY_BYTES) throw FetchException("body too large")
            readAsciiLine(input) // CRLF after the chunk
        }
        return out.toByteArray()
    }

    private fun gunzip(bytes: ByteArray): ByteArray =
        GZIPInputStream(bytes.inputStream()).use { readCapped(it) }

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
        // Same count countFailedLines reports, without parsing a
        // multi-thousand-link body a second time.
        val failed = candidateLines(body).size - parsed.size
        if (parsed.isEmpty()) {
            return RefreshResult(0, 0, 0, failed, error = "no-valid-links")
        }
        // Dedupe WITHIN the incoming body first: a provider listing the
        // same config twice (or the same line repeated) must not create
        // twins in the store. First occurrence wins.
        val incoming = parsed
            .map { it.copy(id = "", subscriptionId = subscriptionId) }
            .distinctBy { dedupeKey(it) }
        val incomingByKey = incoming.associateBy { dedupeKey(it) }
        val all = store.profiles.value
        val existing = all.filter { it.subscriptionId == subscriptionId }
        val existingKeys = existing.map { dedupeKey(it) }.toSet()

        var updated = 0
        var removed = 0
        val removedIds = mutableSetOf<String>()
        val mergedById = mutableMapOf<String, Profile>()

        // Update-in-place: the surviving configs keep their id (and their
        // favourite flag), so a refresh never breaks the active-profile pick.
        // Pre-existing twins (same dedupe key, from before incoming dedupe)
        // are cleaned here: the first survives, later non-favourites go.
        // Everything is computed in memory and written ONCE at the end:
        // free sources carry 500-5,000 links, and the old per-profile
        // add/replace/delete rewrote the whole profiles.json (and
        // recomposed the list) for every single one - minutes of churn
        // that read as a hung import.
        val seenExistingKeys = mutableSetOf<String>()
        existing.forEach { current ->
            if (!seenExistingKeys.add(dedupeKey(current))) {
                if (!current.favorite) {
                    removedIds += current.id
                    removed++
                }
                return@forEach
            }
            val fresh = incomingByKey[dedupeKey(current)]
            if (fresh == null) {
                if (!current.favorite) {
                    removedIds += current.id
                    removed++
                }
            } else {
                mergedById[current.id] = current.copy(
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
                    xrayXhttpExtra = fresh.xrayXhttpExtra,
                    xrayAlterId = fresh.xrayAlterId,
                )
                updated++
            }
        }
        val newOnes = incoming
            .filter { dedupeKey(it) !in existingKeys }
            .map { it.copy(id = UUID.randomUUID().toString()) }
        val final = all.mapNotNull { profile ->
            when {
                profile.id in removedIds -> null
                else -> mergedById[profile.id] ?: profile
            }
        } + newOnes
        store.replaceAll(final, removedIds)
        return RefreshResult(newOnes.size, updated, removed, failed)
    }

    /**
     * Lines the parser had to refuse - reported honestly, never hidden:
     * every candidate line that did not become a profile, including
     * link-shaped lines whose payload was broken (the old count only
     * tallied non-link lines, so a subscription of broken vless:// lines
     * reported zero failures).
     */
    fun countFailedLines(text: String): Int =
        (candidateLines(text).size - parseSubscriptionBody(text).size).coerceAtLeast(0)
}
