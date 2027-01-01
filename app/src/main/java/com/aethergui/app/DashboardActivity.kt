package com.aethergui.app

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.SocksProbe
import com.aethergui.app.core.Subscriptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.runBlocking
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.thread

/**
 * Localhost dashboard: the approved dashboard design ships inside the
 * app (assets/dashboard) and is served by a tiny loopback-only HTTP
 * server on 127.0.0.1 — no muse.ai domain, no GitHub Pages host.
 *
 * Flags load lazily: the initial HTML carries only the list of valid
 * country codes, not all 250 flag SVGs (that was ~4.4 MB of JS data
 * URIs parsed before first paint). A rendered card/dropdown row
 * requests /flags/<cc>.svg, served on demand from the same
 * assets/flags files the native UI uses, gzipped, with a private
 * immutable HTTP cache header so repeats inside a visit are free.
 * The page itself is cached in memory (raw + gzipped, prewarmed off
 * the request path) instead of re-read from assets on every reload.
 *
 * Auth: loopback is not private on Android - any app can dial
 * 127.0.0.1. Every server start mints a random token; the WebView
 * opens /?t=<token>, the server answers with an HttpOnly cookie, and
 * every later request (page, /flags, /api) must carry the token or
 * the cookie. The Host header must be exactly 127.0.0.1:<port> so a
 * DNS-rebinding page in another app cannot ride the server either.
 *
 * /api?path=… proxies the public source with timeouts and a short
 * cache, so "در حال گرفتن کانفیگ‌ها" always resolves to configs or
 * an honest error with retry, never an endless spinner. Fetching is
 * fail-closed: [Subscriptions.fetchBody] refuses a direct fetch while
 * a tunnel is expected, and the dashboard JS itself only ever calls
 * /api on localhost (no direct CDN fallback leaking IP/DNS).
 */
object DashboardServer {
    private var socket: ServerSocket? = null
    @Volatile var port: Int = 0
        private set
    @Volatile private var token: String = ""
    private val cache = ConcurrentHashMap<String, Pair<Long, String>>()
    // Static-asset caches for one dashboard visit (cleared on stop):
    // the page bytes, their gzip, and per-flag gzipped SVGs. Only
    // flags actually rendered are ever read/normalized/compressed.
    @Volatile private var indexRaw: ByteArray? = null
    @Volatile private var indexGzip: ByteArray? = null
    @Volatile private var generation: Int = 0
    private val flagGzipCache = ConcurrentHashMap<String, ByteArray>()
    private val flagPath = Regex("""^/flags/([a-z]{2})\.svg$""")
    private val allowed = Regex(
        """^(iran|fast|secure|verified)/configs\.txt$|^Countries/[A-Za-z_]+\.(txt|json)$|^index\.json$""",
    )
    private val bases = listOf(
        "https://raw.githubusercontent.com/0xRadikal/Free-v2ray-Configs/main",
        "https://cdn.jsdelivr.net/gh/0xRadikal/Free-v2ray-Configs@main",
    )

    /** The token-guarded URL the in-app WebView opens. */
    fun url(): String = "http://127.0.0.1:$port/?t=$token"

    @Synchronized
    fun start(context: Context): Int {
        socket?.let { if (!it.isClosed) return port }
        val app = context.applicationContext
        val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        socket = server
        port = server.localPort
        token = ByteArray(24).also { SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it) }
        thread(name = "aether-dashboard", isDaemon = true) {
            while (!server.isClosed) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                thread(name = "aether-dashboard-client", isDaemon = true) { runCatching { handle(app, client) } }
            }
        }
        // Prewarm the page cache off the request path: reading +
        // gzipping ~0.5 MB must not delay first paint. If the first
        // request beats this thread it is served the raw bytes (read
        // synchronously, still no flag payload) and later reloads get
        // the cached gzip.
        val gen = ++generation
        thread(name = "aether-dashboard-prewarm", isDaemon = true) {
            runCatching {
                val raw = app.assets.open("dashboard/index.html").use { it.readBytes() }
                // A stop()/restart meanwhile must not resurrect the
                // caches stop() just freed.
                if (generation == gen) {
                    indexRaw = raw
                    indexGzip = gzip(raw)
                }
            }
        }
        return port
    }

    /**
     * Battery/memory: the server used to outlive the dashboard forever -
     * an accept thread parked in the process, the fetched-config cache
     * (megabytes of bodies) held in RAM, and a still-valid token, all
     * after the user had left. Closing the socket ends the accept loop;
     * the next dashboard visit mints a fresh port/token and refetches
     * (the 120 s cache only ever served repeat opens inside one visit
     * anyway, since a new visit reloaded the page either way).
     */
    @Synchronized
    fun stop() {
        runCatching { socket?.close() }
        socket = null
        port = 0
        token = ""
        cache.clear()
        generation++
        indexRaw = null
        indexGzip = null
        flagGzipCache.clear()
    }

    /** Constant-time token check for the query token or the cookie. */
    internal fun authorized(queryToken: String?, cookieHeader: String?, expected: String): Boolean {
        if (expected.isEmpty()) return false
        fun eq(candidate: String?): Boolean = candidate != null &&
            MessageDigest.isEqual(
                candidate.toByteArray(Charsets.UTF_8),
                expected.toByteArray(Charsets.UTF_8),
            )
        if (eq(queryToken)) return true
        val cookie = cookieHeader?.split(';')
            ?.map { it.trim() }
            ?.firstOrNull { it.startsWith("aether_dash=") }
            ?.removePrefix("aether_dash=")
        return eq(cookie)
    }

    /**
     * The country code of a /flags/<cc>.svg request, or null for
     * anything else. Exact-shape match only: no traversal, no
     * uppercase, no extra segments can reach the assets folder.
     */
    internal fun flagCode(path: String?): String? =
        path?.let { flagPath.matchEntire(it)?.groupValues?.get(1) }

    /**
     * The PasarGuard lion-and-sun logo asset for an exact logo path,
     * or null for anything else. The PNGs are copied verbatim from
     * PasarGuard/panel (dashboard/public/statics/favicon/), Copyright
     * (C) 2025 PasarGuard organization, AGPL-3.0; the licence text
     * ships beside them as dashboard/PASARGUARD-LICENSE.txt and the
     * dashboard footer carries the attribution. logo.png is the
     * white mark for the dark theme, logo-dark.png the black mark
     * for the light theme.
     */
    internal fun logoAsset(path: String?): String? = when (path) {
        "/logo.png" -> "dashboard/logo.png"
        "/logo-dark.png" -> "dashboard/logo-dark.png"
        else -> null
    }

    /** True when the client advertised gzip (and did not refuse it with q=0). */
    internal fun acceptsGzip(acceptEncoding: String?): Boolean =
        acceptEncoding?.split(',')?.any { part ->
            val pieces = part.trim().split(';').map { it.trim() }
            pieces.firstOrNull()?.equals("gzip", ignoreCase = true) == true &&
                pieces.none { it.replace(" ", "").equals("q=0", ignoreCase = true) }
        } == true

    internal fun gzip(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(bytes.size / 3 + 64)
        GZIPOutputStream(out).use { it.write(bytes) }
        return out.toByteArray()
    }

    /**
     * Make an asset flag scale into the CSS box (40x28 card, 34x24
     * dropdown) exactly like the old inline build: 124 source flags
     * carry only width/height and no viewBox, so synthesize the
     * viewBox from them first, then drop the root width/height that
     * would fight the CSS box. Everything else is byte-preserved -
     * no coordinate rounding, the approved artwork is untouched.
     */
    internal fun normalizeFlagSvg(svg: String): String {
        var s = svg
        if ("viewBox=" !in s) {
            val w = Regex("""<svg[^>]*?\swidth="([\d.]+)"""").find(s)?.groupValues?.get(1)
            val h = Regex("""<svg[^>]*?\sheight="([\d.]+)"""").find(s)?.groupValues?.get(1)
            if (w != null && h != null) {
                s = s.replaceFirst("<svg", """<svg viewBox="0 0 $w $h"""")
            }
        }
        // Root width/height only (first <svg ...> tag), twice for both.
        repeat(2) {
            s = Regex("""(<svg[^>]*?)\s(?:width|height)="[^"]*"""")
                .replaceFirst(s, "$1")
        }
        return s
    }


    /**
     * Real TCP latency for one dashboard config: resolve [host], refuse
     * anything that is not a public unicast address (loopback, LAN,
     * link-local, multicast, CGNAT/reserved - the endpoint must never
     * become an SSRF probe into the phone's own network), then time
     * three TCP connects to the validated address and report the
     * median. This is direct TCP connect latency, NOT ICMP ping and
     * NOT through-tunnel latency; the dashboard labels it as such.
     * Returns JSON; failures are honest (ok=false, no invented ms).
     */
    internal fun tcpLatencyJson(host: String, port: Int): String {
        if (port !in 1..65535 || host.isBlank() || host.length > 253) {
            return """{"ok":false,"error":"bad_target"}"""
        }
        val addresses = runCatching { InetAddress.getAllByName(host) }.getOrNull()
            ?: return """{"ok":false,"error":"dns"}"""
        val target = addresses.firstOrNull { isPublicAddress(it) }
            ?: return """{"ok":false,"error":"not_public"}"""
        if (addresses.any { !isPublicAddress(it) }) {
            return """{"ok":false,"error":"not_public"}"""
        }
        val samples = mutableListOf<Long>()
        repeat(3) {
            val started = System.nanoTime()
            val ok = runCatching {
                Socket().use { it.connect(InetSocketAddress(target, port), 3_000) }
            }.isSuccess
            if (ok) samples += (System.nanoTime() - started) / 1_000_000
        }
        if (samples.isEmpty()) return """{"ok":false,"error":"unreachable","samples":0}"""
        val sorted = samples.sorted()
        val median = sorted[sorted.size / 2]
        return """{"ok":true,"ms":$median,"samples":${samples.size},"kind":"tcp_direct"}"""
    }

    internal fun isPublicAddress(address: InetAddress): Boolean {
        if (address.isLoopbackAddress || address.isLinkLocalAddress ||
            address.isSiteLocalAddress || address.isMulticastAddress ||
            address.isAnyLocalAddress
        ) return false
        val b = address.address
        if (b.size == 4) {
            val a = b[0].toInt() and 0xFF
            val c = b[1].toInt() and 0xFF
            // CGNAT 100.64/10, documentation/benchmark/reserved ranges.
            if (a == 100 && c in 64..127) return false
            if (a == 192 && c == 0) return false
            if (a == 198 && (c == 18 || c == 51)) return false
            if (a == 203 && c == 0) return false
            if (a >= 240) return false
        }
        return true
    }

    private fun handle(context: Context, client: Socket) {
        runCatching { client.use { s ->
            s.soTimeout = 40_000
            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
            val line = reader.readLine() ?: return
            var host: String? = null
            var cookie: String? = null
            var acceptEncoding: String? = null
            while (true) {
                val h = reader.readLine()
                if (h.isNullOrEmpty()) break
                when {
                    h.startsWith("Host:", ignoreCase = true) ->
                        host = h.substringAfter(':').trim()
                    h.startsWith("Cookie:", ignoreCase = true) ->
                        cookie = h.substringAfter(':').trim()
                    h.startsWith("Accept-Encoding:", ignoreCase = true) ->
                        acceptEncoding = h.substringAfter(':').trim()
                }
            }
            val target = line.split(' ').getOrNull(1) ?: "/"
            val uri = runCatching { Uri.parse(target) }.getOrNull()
            // DNS-rebinding guard: only our own loopback name may talk.
            if (host != "127.0.0.1:$port") {
                respond(s, 403, "text/plain", "forbidden host")
                return
            }
            if (!authorized(uri?.getQueryParameter("t"), cookie, token)) {
                respond(s, 401, "text/plain", "unauthorized")
                return
            }
            val flag = flagCode(uri?.path)
            val logo = logoAsset(uri?.path)
            when {
                uri?.path == "/" || uri?.path == "/index.html" -> {
                    // Cached page bytes; gzip only when the prewarm
                    // already produced it, so first paint never waits
                    // on compression. no-store: the response sets the
                    // auth cookie and must not be replayed from cache.
                    val gz = if (acceptsGzip(acceptEncoding)) indexGzip else null
                    val raw = indexRaw ?: runCatching {
                        context.assets.open("dashboard/index.html")
                            .use { it.readBytes() }
                    }.getOrNull()?.also { indexRaw = it }
                    val body = gz ?: raw
                    if (body == null) {
                        respond(s, 404, "text/plain", "dashboard missing")
                    } else {
                        respond(
                            s, 200, "text/html; charset=utf-8", body,
                            extraHeaders = "Set-Cookie: aether_dash=$token; HttpOnly; " +
                                "SameSite=Strict; Path=/\r\n" +
                                "Vary: Accept-Encoding\r\n" +
                                if (gz != null) "Content-Encoding: gzip\r\n" else "",
                        )
                    }
                }
                logo != null -> {
                    // Exact PasarGuard PNG, same auth + Host guards
                    // as the page (checked above).
                    val png = runCatching {
                        context.assets.open(logo).use { it.readBytes() }
                    }.getOrNull()
                    if (png == null) {
                        respond(s, 404, "text/plain", "not found")
                    } else {
                        respond(
                            s, 200, "image/png", png,
                            cacheControl = "private, max-age=86400, immutable",
                            extraHeaders = "X-Content-Type-Options: nosniff\r\n" +
                                "Content-Security-Policy: default-src 'none'; sandbox\r\n",
                        )
                    }
                }
                flag != null -> {
                    // Lazy flag: only rendered rows ever ask. Same
                    // auth + Host guards as the page (checked above),
                    // so no other app / rebinding page can pull them.
                    val wantGzip = acceptsGzip(acceptEncoding)
                    val cachedGz = if (wantGzip) flagGzipCache[flag] else null
                    val svg = if (cachedGz != null) null else runCatching {
                        context.assets.open("flags/$flag.svg")
                            .bufferedReader().use { it.readText() }
                    }.getOrNull()
                    when {
                        cachedGz != null -> respondFlag(s, cachedGz, gzipped = true)
                        svg == null -> respond(s, 404, "text/plain", "not found")
                        wantGzip -> {
                            val gz = gzip(normalizeFlagSvg(svg).toByteArray(Charsets.UTF_8))
                            // Bounded: a full dropdown sweep must not
                            // pin every flag in RAM for the visit; the
                            // WebView HTTP cache still holds its copies.
                            if (flagGzipCache.size >= 160) flagGzipCache.clear()
                            flagGzipCache[flag] = gz
                            respondFlag(s, gz, gzipped = true)
                        }
                        else -> respondFlag(
                            s,
                            normalizeFlagSvg(svg).toByteArray(Charsets.UTF_8),
                            gzipped = false,
                        )
                    }
                }
                uri?.path == "/latency" -> {
                    val host = uri.getQueryParameter("host").orEmpty().trim()
                    val port = uri.getQueryParameter("port")?.toIntOrNull() ?: -1
                    respond(s, 200, "application/json", tcpLatencyJson(host, port))
                }
                uri?.path == "/api" -> {
                    val path = uri.getQueryParameter("path").orEmpty().trimStart('/')
                    if (!allowed.matches(path)) {
                        respond(s, 400, "text/plain", "bad path")
                        return
                    }
                    val cached = cache[path]
                    if (cached != null && System.currentTimeMillis() - cached.first < 120_000) {
                        respond(s, 200, "text/plain; charset=utf-8", cached.second)
                        return
                    }
                    var body: String? = null
                    var lastError = ""
                    for (base in bases) {
                        try {
                            body = runBlocking {
                                Subscriptions.fetchBody(
                                    context, "$base/$path",
                                    timeoutConnectMs = 6_000,
                                    timeoutReadMs = 15_000,
                                )
                            }
                            if (!body.isNullOrBlank()) break
                        } catch (e: Exception) {
                            lastError = e.message ?: e.javaClass.simpleName
                        }
                    }
                    if (body.isNullOrBlank()) {
                        // Stale cache beats a dead end; otherwise honest 502.
                        if (cached != null) {
                            respond(s, 200, "text/plain; charset=utf-8", cached.second)
                        } else {
                            respond(s, 502, "text/plain", "fetch failed: $lastError")
                        }
                    } else {
                        cache[path] = System.currentTimeMillis() to body
                        respond(s, 200, "text/plain; charset=utf-8", body)
                    }
                }
                else -> respond(s, 404, "text/plain", "not found")
            }
        } }
    }

    /**
     * A flag response. Private + immutable caching is safe here: the
     * content for a code never changes inside an APK, the cache is
     * the app's own WebView cache, and a new visit uses a new port
     * (new origin), so nothing stale or shared can be replayed. The
     * sandbox CSP keeps a directly-navigated SVG inert.
     */
    private fun respondFlag(s: Socket, body: ByteArray, gzipped: Boolean) {
        respond(
            s, 200, "image/svg+xml; charset=utf-8", body,
            cacheControl = "private, max-age=86400, immutable",
            extraHeaders = "Vary: Accept-Encoding\r\n" +
                "X-Content-Type-Options: nosniff\r\n" +
                "Content-Security-Policy: default-src 'none'; sandbox\r\n" +
                if (gzipped) "Content-Encoding: gzip\r\n" else "",
        )
    }

    private fun respond(
        s: Socket,
        code: Int,
        type: String,
        body: String,
        extraHeaders: String = "",
    ) = respond(s, code, type, body.toByteArray(Charsets.UTF_8), extraHeaders = extraHeaders)

    private fun respond(
        s: Socket,
        code: Int,
        type: String,
        bytes: ByteArray,
        cacheControl: String = "no-store",
        extraHeaders: String = "",
    ) {
        val reason = when (code) {
            200 -> "OK"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            502 -> "Bad Gateway"
            else -> "Error"
        }
        val head = "HTTP/1.1 $code $reason\r\nContent-Type: $type\r\n" +
            "Content-Length: ${bytes.size}\r\nCache-Control: $cacheControl\r\n" +
            extraHeaders +
            "Connection: close\r\n\r\n"
        // Client may close early (WebView reload/navigation): a broken
        // pipe here is normal, never a fatal thread crash.
        runCatching {
            s.getOutputStream().apply {
                write(head.toByteArray(Charsets.US_ASCII))
                write(bytes)
                flush()
            }
        }
    }
}

/**
 * Pure decisions for the internal browser, kept Android-free so unit
 * tests can pin them: address/search resolution, the token-hiding
 * address display, dashboard-URL recognition and the fail-closed
 * proxy gate. The Activity below is the thin Android shell.
 */
internal object InternalBrowserLogic {

    enum class ProxyState {
        /** User explicitly turned proxy mode off; traffic is direct. */
        DIRECT,

        /** Override installed, tunnel connected, SOCKS answering. */
        PROXY_ACTIVE,

        /** Proxy mode on but the route is not proven yet / any more. */
        PROXY_BLOCKED,

        /** Proxy mode on, WebView provider has no ProxyController. */
        PROXY_UNSUPPORTED,

        /** Override is being installed/cleared; loads wait. */
        APPLYING,
    }

    fun proxyState(
        proxyMode: Boolean,
        featureSupported: Boolean,
        connected: Boolean,
        socksAnswers: Boolean,
        overrideApplied: Boolean,
        applying: Boolean,
    ): ProxyState = when {
        applying -> ProxyState.APPLYING
        !proxyMode -> ProxyState.DIRECT
        !featureSupported -> ProxyState.PROXY_UNSUPPORTED
        connected && socksAnswers && overrideApplied -> ProxyState.PROXY_ACTIVE
        else -> ProxyState.PROXY_BLOCKED
    }

    /** External loads may only run direct-by-choice or proven-proxied. */
    fun canLoadExternal(state: ProxyState): Boolean =
        state == ProxyState.DIRECT || state == ProxyState.PROXY_ACTIVE

    private fun uri(url: String?): java.net.URI? =
        url?.let { runCatching { java.net.URI(it) }.getOrNull() }

    fun isDashboardUrl(url: String?, dashboardPort: Int): Boolean {
        if (dashboardPort <= 0) return false
        val u = uri(url) ?: return false
        return u.scheme.equals("http", ignoreCase = true) &&
            u.host == "127.0.0.1" && u.port == dashboardPort
    }

    fun isLoopbackHost(host: String?): Boolean {
        val h = host?.trim()?.lowercase()?.removeSurrounding("[", "]") ?: return false
        return h == "localhost" || h.endsWith(".localhost") ||
            h == "::1" || h.startsWith("127.")
    }

    fun isLoopbackUrl(url: String?): Boolean = isLoopbackHost(uri(url)?.host)

    /**
     * What the address bar shows. The dashboard auth token (query on
     * first load) must never reach the screen, and internal pages
     * show an empty bar with the search hint, like a system browser.
     */
    fun displayAddress(url: String?, dashboardPort: Int): String = when {
        url.isNullOrBlank() || url == "about:blank" -> ""
        isDashboardUrl(url, dashboardPort) -> "127.0.0.1:$dashboardPort"
        url.startsWith("aether://") -> ""
        else -> url
    }

    /**
     * Address-bar input -> URL, or null for blank / unsupported
     * scheme. Host-like input navigates (https, except loopback/IP
     * literals which are usually plain http services); anything else
     * is a web search. No input is ever silently dropped.
     */
    fun resolveInput(raw: String): String? {
        val input = raw.trim()
        if (input.isEmpty()) return null
        val lower = input.lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://")) return input
        if (lower.contains("://")) return null
        if (!input.any { it.isWhitespace() }) {
            val host = input.substringBefore('/').substringBefore('?')
                .substringBefore('#').substringBefore('@').let {
                    // Strip a :port suffix (but keep [v6] intact).
                    if (it.startsWith("[")) it.substringBefore(']') + "]"
                    else it.substringBefore(':')
                }
            val hostLike = isLoopbackHost(host) ||
                (host.contains('.') && !host.startsWith(".") && !host.endsWith(".") &&
                    host.all { it.isLetterOrDigit() || it in "-._~" })
            if (hostLike) {
                val ipLiteral = host.all { it.isDigit() || it == '.' } ||
                    host.startsWith("[")
                val scheme = if (isLoopbackHost(host) || ipLiteral) "http" else "https"
                return "$scheme://$input"
            }
        }
        val q = java.net.URLEncoder.encode(input, "UTF-8")
        return "https://duckduckgo.com/?q=$q"
    }

    /**
     * Fail-closed gate for one request URL: in proxy mode, anything
     * that is not our own loopback dashboard is blocked until the
     * SOCKS route is proven. Loopback services other than the
     * dashboard are never reachable from a web tab.
     */
    fun shouldBlockRequest(state: ProxyState, url: String?, dashboardPort: Int): Boolean {
        val u = uri(url) ?: return false
        val scheme = u.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return false
        if (isDashboardUrl(url, dashboardPort)) return false
        if (isLoopbackHost(u.host)) return true
        return !canLoadExternal(state)
    }
}

/**
 * Professional internal browser hosting the localhost dashboard as a
 * pinned first tab plus real multi-tab web browsing. Chrome is a slim
 * tab track on top and one floating glass dock at the bottom (address
 * pill + proxy chip, then the navigation row) so the page itself
 * stays the hero and every control is thumb-reachable:
 *
 *  - Every tab is its own live WebView kept in the content frame;
 *    switching only toggles visibility, so pages, scroll, form state
 *    and JS stay alive exactly like a system browser.
 *  - The dashboard tab is pinned (no close button), always shows
 *    only 127.0.0.1:<port> (never the auth token), and external
 *    links from it open in a new tab instead of replacing it.
 *    aether://import still hands off to MainActivity for
 *    confirmation, unchanged.
 *  - Proxy mode (default ON, persisted): all WebView traffic is
 *    routed through the app SOCKS inbound 127.0.0.1:<socksPort> via
 *    androidx.webkit ProxyController, with the dashboard loopback
 *    explicitly bypassed. The route is only called active when the
 *    tunnel is CONNECTED, the SOCKS listener really answers, and
 *    the override callback has landed; until then external loads
 *    are blocked in shouldOverrideUrlLoading AND
 *    shouldInterceptRequest (fail-closed, honest banner, pending
 *    URL kept for retry) — never silently direct. Turning proxy
 *    mode off is an explicit user choice and the banner says the
 *    traffic is direct. The override is cleared when the browser
 *    really finishes so no other WebView inherits it.
 */
class DashboardActivity : Activity() {

    private class BrowserTab(
        val id: Int,
        val isDashboard: Boolean,
        val webView: WebView,
    ) {
        var title: String = ""
        var url: String = ""
        var progress: Int = 0
        var loading: Boolean = false
        var favicon: Bitmap? = null
        var pendingUrl: String? = null
        var routeStale: Boolean = false
        var error: String? = null
    }

    private val tabs = mutableListOf<BrowserTab>()
    private var activeTab: BrowserTab? = null
    private var nextTabId = 1

    private lateinit var root: LinearLayout
    private lateinit var tabBar: LinearLayout
    private lateinit var tabStrip: LinearLayout
    private lateinit var tabScroll: HorizontalScrollView
    private lateinit var dock: LinearLayout
    private lateinit var pill: LinearLayout
    private lateinit var pillIcon: ChromeIconView
    private lateinit var addressInput: EditText
    private lateinit var backButton: ChromeIconView
    private lateinit var forwardButton: ChromeIconView
    private lateinit var reloadButton: ChromeIconView
    private lateinit var homeButton: ChromeIconView
    private lateinit var newTabButton: ChromeIconView
    private lateinit var closeButton: ChromeIconView
    private lateinit var menuButton: ChromeIconView
    private lateinit var proxyChip: LinearLayout
    private lateinit var proxyDot: View
    private lateinit var proxyLabel: TextView
    private lateinit var banner: TextView
    private lateinit var progress: ProgressLineView
    private lateinit var content: FrameLayout

    // Micro-animation bookkeeping: animate only on a real change, so
    // the 2.5 s proxy monitor never replays banner/chip motion.
    private var lastBannerText: String? = null
    private var lastProxyState: InternalBrowserLogic.ProxyState? = null
    private var proxyPulse: ObjectAnimator? = null
    private var pendingTabAnimationId: Int = -1

    // Proxy-route state. proxyMode is the user's toggle; the rest is
    // measured reality and is never guessed.
    // @Volatile: shouldInterceptRequest reads these off the UI thread.
    @Volatile private var proxyMode: Boolean = true
    @Volatile private var featureSupported: Boolean = false
    @Volatile private var overrideApplied: Boolean = false
    @Volatile private var applying: Boolean = false
    @Volatile private var connected: Boolean = false
    @Volatile private var socksAnswers: Boolean = false
    @Volatile private var socksPort: Int = 1819
    @Volatile private var appliedPort: Int = 0

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val proxyState: InternalBrowserLogic.ProxyState
        get() = InternalBrowserLogic.proxyState(
            proxyMode, featureSupported, connected, socksAnswers,
            overrideApplied, applying,
        )

    private fun dp(value: Float): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    private val dark: Boolean
        get() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES

    /** Visible/accessible labels follow the app language (FA/AR/EN). */
    private fun label(en: String, fa: String, ar: String): String =
        when (resources.configuration.locales[0].language) {
            "fa" -> fa
            "ar" -> ar
            else -> en
        }

    private fun dashboardTitle(): String =
        label("Config dashboard", "داشبورد کانفیگ", "لوحة الإعدادات")

    // ------------------------------------------------------------ life

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DashboardServer.start(this)
        featureSupported = runCatching {
            WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)
        }.getOrDefault(false)
        proxyMode = savedInstanceState?.getBoolean(KEY_PROXY_MODE)
            ?: getSharedPreferences(PREFS, MODE_PRIVATE)
                .getBoolean(KEY_PROXY_MODE, true)
        refreshConnectionFacts()

        setContentView(buildChrome())
        applyPalette()

        // Dashboard first, pinned; then any restored web tabs.
        val dashboard = createTab(isDashboard = true)
        tabs += dashboard
        content.addView(dashboard.webView, contentParams())
        dashboard.title = dashboardTitle()
        // Set before load so the pill shows 127.0.0.1:<port> from
        // the first frame (displayAddress strips the token).
        dashboard.url = DashboardServer.url()
        dashboard.webView.loadUrl(DashboardServer.url())

        val restoredUrls = savedInstanceState?.getStringArrayList(KEY_TAB_URLS).orEmpty()
        val restoredTitles = savedInstanceState?.getStringArrayList(KEY_TAB_TITLES).orEmpty()
        restoredUrls.forEachIndexed { i, url ->
            val tab = createTab(isDashboard = false)
            tab.title = restoredTitles.getOrNull(i).orEmpty()
            tabs += tab
            content.addView(tab.webView, contentParams())
            queueOrLoad(tab, url)
        }
        val restoredActive = savedInstanceState?.getInt(KEY_ACTIVE_TAB, 0) ?: 0
        selectTab(tabs.getOrElse(restoredActive) { dashboard })

        // Install the route before any external page can load; the
        // dashboard bypasses it, restored tabs wait as pending.
        applyProxyRoute(reloadActive = false)
        startProxyMonitor()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_PROXY_MODE, proxyMode)
        outState.putInt(KEY_ACTIVE_TAB, tabs.indexOf(activeTab).coerceAtLeast(0))
        val webTabs = tabs.filter { !it.isDashboard }
        outState.putStringArrayList(
            KEY_TAB_URLS,
            ArrayList(webTabs.map { it.pendingUrl ?: it.url }
                .filter { it.startsWith("http") }),
        )
        outState.putStringArrayList(
            KEY_TAB_TITLES, ArrayList(webTabs.map { it.title }),
        )
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::root.isInitialized) applyPalette()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            ::addressInput.isInitialized && addressInput.hasFocus() ->
                addressInput.clearFocus()
            activeTab?.webView?.canGoBack() == true -> activeTab?.webView?.goBack()
            else -> {
                @Suppress("DEPRECATION")
                super.onBackPressed()
            }
        }
    }

    override fun onPause() {
        tabs.forEach { runCatching { it.webView.onPause() } }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        tabs.forEach { runCatching { it.webView.onResume() } }
        refreshConnectionFacts()
        scope.launch { probeSocksAndUpdate() }
    }

    override fun onDestroy() {
        proxyPulse?.cancel()
        scope.cancel()
        tabs.forEach { tab ->
            runCatching {
                tab.webView.stopLoading()
                (tab.webView.parent as? ViewGroup)?.removeView(tab.webView)
                tab.webView.destroy()
            }
        }
        tabs.clear()
        activeTab = null
        if (isFinishing) {
            // Never leave the process-wide override behind, and only
            // a real exit stops the dashboard server (rotation keeps
            // its port/token/cache).
            clearProxyOverride()
            DashboardServer.stop()
        }
        super.onDestroy()
    }

    // ------------------------------------------------------------ tabs

    private fun contentParams() = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
    )

    @SuppressLint("SetJavaScriptEnabled")
    private fun createTab(isDashboard: Boolean): BrowserTab {
        val view = WebView(this)
        val tab = BrowserTab(nextTabId++, isDashboard, view)
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        view.settings.cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
        view.settings.allowFileAccess = false
        view.settings.allowContentAccess = false
        view.settings.mediaPlaybackRequiresUserGesture = true
        view.settings.javaScriptCanOpenWindowsAutomatically = false
        view.settings.setSupportMultipleWindows(true)
        if (!isDashboard) {
            view.settings.loadWithOverviewMode = true
            view.settings.useWideViewPort = true
            view.settings.builtInZoomControls = true
            view.settings.displayZoomControls = false
        }
        if (Build.VERSION.SDK_INT >= 26) {
            view.settings.safeBrowsingEnabled = true
        }
        runCatching {
            val cookies = android.webkit.CookieManager.getInstance()
            cookies.setAcceptCookie(true)
            cookies.setAcceptThirdPartyCookies(view, !isDashboard)
        }
        view.webViewClient = BrowserClient(tab)
        view.webChromeClient = BrowserChromeClient(tab)
        view.setDownloadListener { url, _, _, _, _ ->
            // Downloads are not silently swallowed: hand the link to
            // the system (browser/download manager) or say so.
            val opened = runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }.isSuccess
            if (!opened) toast(
                label(
                    "Download is not supported here",
                    "دانلود در اینجا پشتیبانی نمی‌شود",
                    "التنزيل غير مدعوم هنا",
                ),
            )
        }
        view.visibility = View.GONE
        return tab
    }

    private fun openNewTab(
        url: String? = null,
        select: Boolean = true,
        loadStart: Boolean = true,
    ): BrowserTab {
        val tab = createTab(isDashboard = false)
        tabs += tab
        content.addView(tab.webView, contentParams())
        if (url != null) queueOrLoad(tab, url) else if (loadStart) loadStartPage(tab)
        if (select) selectTab(tab) else refreshTabStrip()
        return tab
    }

    private fun selectTab(tab: BrowserTab) {
        if (tab !in tabs) return
        val switching = activeTab != null && activeTab !== tab
        activeTab = tab
        tabs.forEach { it.webView.visibility = if (it === tab) View.VISIBLE else View.GONE }
        // A tab whose route changed while hidden reloads once, on
        // first show, instead of showing stale-route content.
        val pending = tab.pendingUrl
        if (pending != null && InternalBrowserLogic.canLoadExternal(proxyState)) {
            tab.pendingUrl = null
            tab.webView.loadUrl(pending)
        } else if (tab.routeStale && !tab.isDashboard &&
            tab.url.startsWith("http") &&
            InternalBrowserLogic.canLoadExternal(proxyState)
        ) {
            tab.routeStale = false
            tab.webView.reload()
        }
        if (switching) pendingTabAnimationId = tab.id
        refreshTabStrip()
        updateChrome()
        showProgress(tab.progress)
    }

    private fun closeTab(tab: BrowserTab) {
        if (tab.isDashboard) return // pinned, preserved
        val index = tabs.indexOf(tab)
        tabs.remove(tab)
        runCatching {
            tab.webView.stopLoading()
            (tab.webView.parent as? ViewGroup)?.removeView(tab.webView)
            tab.webView.destroy()
        }
        if (activeTab === tab) {
            selectTab(tabs.getOrElse(index.coerceAtMost(tabs.lastIndex)) { tabs.first() })
        } else {
            refreshTabStrip()
        }
    }

    private fun dashboardTab(): BrowserTab = tabs.first { it.isDashboard }

    private fun goHome() {
        val dash = dashboardTab()
        if (activeTab === dash) dash.webView.loadUrl(DashboardServer.url())
        else selectTab(dash)
    }

    /** Load now if the route allows it, else keep as pending (honest). */
    private fun queueOrLoad(tab: BrowserTab, url: String) {
        if (InternalBrowserLogic.shouldBlockRequest(proxyState, url, DashboardServer.port)) {
            tab.pendingUrl = url
            tab.url = url
            loadBlockedPage(tab, url)
        } else {
            tab.pendingUrl = null
            tab.webView.loadUrl(url)
        }
    }

    private fun loadStartPage(tab: BrowserTab) {
        tab.url = "aether://newtab/"
        tab.title = label("New tab", "برگه جدید", "علامة تبويب جديدة")
        tab.webView.loadDataWithBaseURL(
            "aether://newtab/", startPageHtml(), "text/html", "utf-8", null,
        )
    }

    private fun loadBlockedPage(tab: BrowserTab, pending: String) {
        val host = runCatching { Uri.parse(pending).host }.getOrNull().orEmpty()
        tab.webView.loadDataWithBaseURL(
            "aether://blocked/", blockedPageHtml(host), "text/html", "utf-8", null,
        )
    }

    /**
     * Start / blocked pages share one premium card: near-black (or
     * soft light) page, a quiet accent glow, glass card, stroke mark
     * and one pill action. No extra copy - title, body and the single
     * action are exactly what the caller already localised.
     */
    private fun internalPage(title: String, body: String, action: String): String {
        val rtl = resources.configuration.locales[0].language in listOf("fa", "ar")
        val bg = if (dark) "#030405" else "#f2f2f4"
        val fg = if (dark) "#f5f5f7" else "#161618"
        val muted = if (dark) "#a3a3a8" else "#5c5c62"
        val card = if (dark) "rgba(28,28,31,.72)" else "rgba(255,255,255,.82)"
        val stroke = if (dark) "rgba(255,255,255,.09)" else "rgba(22,22,24,.08)"
        val glow = if (dark) "rgba(122,167,217,.20)" else "rgba(56,103,158,.16)"
        val accent = if (dark) "#7aa7d9" else "#38679e"
        val markBg = if (dark) "rgba(122,167,217,.14)" else "rgba(56,103,158,.10)"
        return """
            <!doctype html><html dir="${if (rtl) "rtl" else "ltr"}"><head>
            <meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <style>*{box-sizing:border-box}body{margin:0;background:$bg;color:$fg;
            font-family:sans-serif;display:flex;min-height:100vh;align-items:center;
            justify-content:center;padding:18px;overflow:hidden}
            body:before{content:"";position:fixed;width:420px;height:420px;border-radius:50%;
            background:radial-gradient(circle,$glow,transparent 65%);top:-160px;
            inset-inline-end:-120px;pointer-events:none}
            .card{position:relative;background:$card;border:1px solid $stroke;
            border-radius:24px;padding:24px 22px 22px;width:100%;max-width:340px;
            text-align:center;box-shadow:0 24px 64px rgba(0,0,0,${if (dark) ".45" else ".10"})}
            .mark{width:48px;height:48px;margin:0 auto 14px;border-radius:50%;
            background:$markBg;display:flex;align-items:center;justify-content:center}
            .mark svg{width:24px;height:24px;stroke:$accent;fill:none;stroke-width:1.7;
            stroke-linecap:round;stroke-linejoin:round}
            h1{font-size:20px;font-weight:700;letter-spacing:-.02em;margin:0 0 12px}
            p{color:$muted;line-height:1.75;margin:0 0 18px;font-size:14px}
            a{display:inline-block;background:$accent;color:#fff;text-decoration:none;
            padding:10px 26px;border-radius:999px;font-size:14px;font-weight:600;
            box-shadow:0 10px 28px $glow}</style></head>
            <body><div class="card"><div class="mark" aria-hidden="true">
            <svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="9"/>
            <path d="M3 12h18M12 3c2.6 2.6 3.9 5.7 3.9 9S14.6 18.4 12 21c-2.6-2.6-3.9-5.7-3.9-9S9.4 5.6 12 3z"/>
            </svg></div><h1>$title</h1><p>$body</p>$action</div></body></html>
        """.trimIndent()
    }

    private fun startPageHtml(): String = internalPage(
        title = label("Internal browser", "مرورگر داخلی", "المتصفح الداخلي"),
        body = label(
            "Type an address or search below. With proxy mode on, pages load only through the Aether tunnel.",
            "نشانی یا عبارت جستجو را پایین بنویسید. با حالت پروکسی، صفحه‌ها فقط از داخل تونل Aether بارگذاری می‌شوند.",
            "اكتب عنوانًا أو بحثًا في الأسفل. مع وضع الوكيل، تُحمَّل الصفحات عبر نفق Aether فقط.",
        ),
        action = """<a href="aether://dashboard">${dashboardTitle()}</a>""",
    )

    private fun blockedPageHtml(host: String): String {
        val safeHost = host.replace("&", "&amp;").replace("<", "&lt;")
        return internalPage(
            title = label("Proxy is not ready", "پروکسی آماده نیست", "الوكيل غير جاهز"),
            body = label(
                "$safeHost was not loaded directly. Connect Aether, then retry — or turn proxy mode off to browse directly.",
                "«$safeHost» مستقیم بارگذاری نشد. Aether را وصل کنید و دوباره تلاش کنید؛ یا حالت پروکسی را خاموش کنید تا مستقیم مرور کنید.",
                "لم يُحمَّل «$safeHost» مباشرة. اتصل بـ Aether ثم أعد المحاولة، أو أوقف وضع الوكيل للتصفح المباشر.",
            ),
            action = """<a href="aether://retry">${
                label("Retry", "تلاش دوباره", "إعادة المحاولة")
            }</a>""",
        )
    }

    // ------------------------------------------------------- navigation

    private inner class BrowserClient(private val tab: BrowserTab) : WebViewClient() {

        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest,
        ): Boolean = handleNavigation(tab, request.url, request.isForMainFrame)

        @Deprecated("Deprecated in Java")
        override fun shouldOverrideUrlLoading(view: WebView, url: String?): Boolean =
            url?.let { handleNavigation(tab, Uri.parse(it), true) } ?: false

        override fun shouldInterceptRequest(
            view: WebView,
            request: WebResourceRequest,
        ): android.webkit.WebResourceResponse? {
            // Fail-closed for subresources too: a page loaded while
            // proxied must not keep fetching directly after the
            // tunnel drops or the mode flips.
            val url = request.url?.toString()
            return if (InternalBrowserLogic.shouldBlockRequest(
                    proxyState, url, DashboardServer.port,
                )
            ) {
                android.webkit.WebResourceResponse(
                    "text/plain", "utf-8", 503, "Proxy not ready",
                    mapOf("Cache-Control" to "no-store"),
                    java.io.ByteArrayInputStream(ByteArray(0)),
                )
            } else {
                null
            }
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            tab.loading = true
            tab.error = null
            if (!url.isNullOrBlank()) tab.url = url
            if (tab === activeTab) {
                showProgress(0)
                updateChrome()
            }
        }

        override fun onPageFinished(view: WebView, url: String?) {
            tab.loading = false
            tab.progress = 100
            if (!url.isNullOrBlank()) tab.url = url
            if (tab.isDashboard) tab.title = dashboardTitle()
            if (tab === activeTab) {
                showProgress(100)
                updateChrome()
            }
            refreshTabStrip()
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            if (!url.isNullOrBlank()) tab.url = url
            if (tab === activeTab) updateChrome()
        }

        override fun onReceivedError(
            view: WebView,
            request: WebResourceRequest,
            error: android.webkit.WebResourceError,
        ) {
            if (request.isForMainFrame) {
                tab.loading = false
                tab.error = label(
                    "Page failed to load",
                    "صفحه بارگذاری نشد",
                    "فشل تحميل الصفحة",
                )
                if (tab === activeTab) updateChrome()
            }
        }

        override fun onReceivedSslError(
            view: WebView,
            handler: android.webkit.SslErrorHandler,
            error: android.net.http.SslError,
        ) {
            // Never click through a bad certificate silently.
            handler.cancel()
            tab.error = label(
                "Secure connection failed (certificate error)",
                "اتصال امن برقرار نشد (خطای گواهی)",
                "فشل الاتصال الآمن (خطأ في الشهادة)",
            )
            if (tab === activeTab) updateChrome()
        }
    }

    private inner class BrowserChromeClient(
        private val tab: BrowserTab,
    ) : WebChromeClient() {

        override fun onProgressChanged(view: WebView, newProgress: Int) {
            tab.progress = newProgress
            if (tab === activeTab) showProgress(newProgress)
        }

        override fun onReceivedTitle(view: WebView, title: String?) {
            if (!tab.isDashboard && !title.isNullOrBlank()) {
                tab.title = title
                refreshTabStrip()
            }
        }

        override fun onReceivedIcon(view: WebView, icon: Bitmap?) {
            if (icon != null && tab.favicon !== icon) {
                tab.favicon = icon
                refreshTabStrip()
            }
        }

        override fun onCreateWindow(
            view: WebView,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: android.os.Message?,
        ): Boolean {
            val transport = resultMsg?.obj as? WebView.WebViewTransport
                ?: return false
            // No start page: the opener's URL is about to load here.
            val newTab = openNewTab(select = true, loadStart = false)
            transport.webView = newTab.webView
            resultMsg.sendToTarget()
            return true
        }

        override fun onCloseWindow(window: WebView) {
            tabs.firstOrNull { it.webView === window }?.let { closeTab(it) }
        }

        override fun onPermissionRequest(
            request: android.webkit.PermissionRequest?,
        ) {
            request?.deny()
        }

        override fun onGeolocationPermissionsShowPrompt(
            origin: String?,
            callback: android.webkit.GeolocationPermissions.Callback?,
        ) {
            callback?.invoke(origin, false, false)
        }
    }

    /** True when the navigation was handled/blocked natively. */
    private fun handleNavigation(tab: BrowserTab, url: Uri, mainFrame: Boolean): Boolean {
        val scheme = url.scheme?.lowercase()
        if (scheme == "aether") {
            when (url.host) {
                "import" -> {
                    // Add to Aether: same deep link, handled by
                    // MainActivity, which asks the user to confirm
                    // before anything is added or selected.
                    startActivity(
                        Intent(Intent.ACTION_VIEW, url).setClass(
                            this, MainActivity::class.java,
                        ),
                    )
                    finish()
                }
                "dashboard" -> selectTab(dashboardTab())
                "retry" -> retryTab(tab)
                "newtab" -> if (!tab.isDashboard) loadStartPage(tab)
            }
            return true
        }
        if (scheme != "http" && scheme != "https") {
            if (mainFrame && scheme in listOf("tel", "mailto", "sms", "geo", "market")) {
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, url)) }
            } else if (mainFrame) {
                toast(
                    label(
                        "This link type is not supported",
                        "این نوع پیوند پشتیبانی نمی‌شود",
                        "نوع الرابط هذا غير مدعوم",
                    ),
                )
            }
            return true
        }
        val urlString = url.toString()
        if (InternalBrowserLogic.isDashboardUrl(urlString, DashboardServer.port)) {
            if (tab.isDashboard) return false
            selectTab(dashboardTab())
            return true
        }
        if (InternalBrowserLogic.isLoopbackUrl(urlString)) {
            toast(
                label(
                    "Local addresses are blocked in web tabs",
                    "نشانی‌های محلی در برگه‌های وب مسدود هستند",
                    "العناوين المحلية محظورة في علامات تبويب الويب",
                ),
            )
            return true
        }
        if (tab.isDashboard) {
            // The dashboard tab is preserved; external links get
            // their own tab like a system browser.
            if (mainFrame) openNewTab(urlString)
            return true
        }
        if (!mainFrame) return false
        if (InternalBrowserLogic.shouldBlockRequest(
                proxyState, urlString, DashboardServer.port,
            )
        ) {
            tab.pendingUrl = urlString
            tab.url = urlString
            loadBlockedPage(tab, urlString)
            if (tab === activeTab) updateChrome()
            return true
        }
        return false
    }

    private fun retryTab(tab: BrowserTab) {
        scope.launch {
            refreshConnectionFacts()
            probeSocksAndUpdate()
            val pending = tab.pendingUrl
            when {
                pending != null &&
                    InternalBrowserLogic.canLoadExternal(proxyState) -> {
                    tab.pendingUrl = null
                    tab.webView.loadUrl(pending)
                }
                pending == null -> tab.webView.reload()
                else -> updateChrome()
            }
        }
    }

    private fun submitAddress() {
        val raw = addressInput.text?.toString().orEmpty()
        val resolved = InternalBrowserLogic.resolveInput(raw)
        if (resolved == null) {
            if (raw.isNotBlank()) toast(
                label(
                    "Unsupported address",
                    "نشانی پشتیبانی نمی‌شود",
                    "عنوان غير مدعوم",
                ),
            )
            return
        }
        hideKeyboard()
        addressInput.clearFocus()
        val tab = activeTab ?: return
        when {
            InternalBrowserLogic.isDashboardUrl(resolved, DashboardServer.port) ->
                selectTab(dashboardTab())
            tab.isDashboard -> openNewTab(resolved)
            else -> {
                tab.error = null
                queueOrLoad(tab, resolved)
                updateChrome()
                refreshTabStrip()
            }
        }
    }

    // ------------------------------------------------------------ proxy

    private fun refreshConnectionFacts() {
        connected = runCatching {
            ConnectionManager.state.value == ConnectionState.CONNECTED
        }.getOrDefault(false)
        socksPort = runCatching {
            ConnectionManager.settings.settings.value.socksPort
        }.getOrDefault(1819).coerceIn(1, 65535)
    }

    private fun startProxyMonitor() {
        // Immediate reaction to connect/disconnect, plus a slow
        // measured SOCKS probe: CONNECTED alone is not proof the
        // listener answers, and a dead listener must read blocked.
        scope.launch {
            runCatching {
                ConnectionManager.state.collect {
                    refreshConnectionFacts()
                    probeSocksAndUpdate()
                }
            }
        }
        scope.launch {
            while (true) {
                refreshConnectionFacts()
                probeSocksAndUpdate()
                delay(2_500)
            }
        }
    }

    private suspend fun probeSocksAndUpdate() {
        val wasBlocked = !InternalBrowserLogic.canLoadExternal(proxyState)
        val answers = if (proxyMode && connected) {
            withContext(Dispatchers.IO) { SocksProbe.answers(socksPort, 700) }
        } else {
            false
        }
        val portChanged = proxyMode && overrideApplied && appliedPort != socksPort
        socksAnswers = answers
        if (portChanged) applyProxyRoute(reloadActive = true)
        if (!connected && proxyMode) {
            // Tunnel dropped: stop in-flight external loads so
            // nothing continues on a stale route.
            tabs.filter { !it.isDashboard && it.loading }
                .forEach { it.webView.stopLoading() }
        }
        updateChrome()
        val nowUsable = InternalBrowserLogic.canLoadExternal(proxyState)
        if (wasBlocked && nowUsable) {
            activeTab?.let { tab ->
                val pending = tab.pendingUrl
                if (pending != null) {
                    tab.pendingUrl = null
                    tab.webView.loadUrl(pending)
                } else if (tab.routeStale && tab.url.startsWith("http")) {
                    tab.routeStale = false
                    tab.webView.reload()
                }
            }
        }
    }

    private fun toggleProxyMode() {
        proxyMode = !proxyMode
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putBoolean(KEY_PROXY_MODE, proxyMode).apply()
        // In-flight loads belong to the old route; stop them and
        // reload the visible tab once the new route is installed.
        tabs.filter { !it.isDashboard }.forEach {
            it.webView.stopLoading()
            if (it.url.startsWith("http")) it.routeStale = true
        }
        applyProxyRoute(reloadActive = true)
        scope.launch { probeSocksAndUpdate() }
        updateChrome()
    }

    private fun applyProxyRoute(reloadActive: Boolean) {
        if (!featureSupported) {
            overrideApplied = false
            applying = false
            updateChrome()
            return
        }
        applying = true
        val executor = java.util.concurrent.Executor { r -> runOnUiThread(r) }
        runCatching {
            if (proxyMode) {
                val config = ProxyConfig.Builder()
                    .addProxyRule("socks://127.0.0.1:$socksPort")
                    // The dashboard is loopback and must stay direct
                    // (explicit, on top of the implicit localhost rule).
                    .addBypassRule("127.0.0.1")
                    .addBypassRule("localhost")
                    .build()
                ProxyController.getInstance().setProxyOverride(config, executor) {
                    overrideApplied = true
                    appliedPort = socksPort
                    applying = false
                    onRouteReady(reloadActive)
                }
            } else {
                ProxyController.getInstance().clearProxyOverride(executor) {
                    overrideApplied = false
                    appliedPort = 0
                    applying = false
                    onRouteReady(reloadActive)
                }
            }
        }.onFailure {
            // Honest failure: proxy mode stays blocked, direct mode
            // with a stuck override also stays blocked (APPLYING
            // cleared, state recomputed from measured facts).
            applying = false
            if (proxyMode) overrideApplied = false
            updateChrome()
        }
        updateChrome()
    }

    private fun onRouteReady(reloadActive: Boolean) {
        updateChrome()
        if (!reloadActive) return
        val tab = activeTab ?: return
        if (tab.isDashboard) return
        val pending = tab.pendingUrl
        when {
            pending != null &&
                InternalBrowserLogic.canLoadExternal(proxyState) -> {
                tab.pendingUrl = null
                tab.routeStale = false
                tab.webView.loadUrl(pending)
            }
            tab.routeStale && tab.url.startsWith("http") &&
                InternalBrowserLogic.canLoadExternal(proxyState) -> {
                tab.routeStale = false
                tab.webView.reload()
            }
        }
    }

    private fun clearProxyOverride() {
        if (!featureSupported) return
        runCatching {
            ProxyController.getInstance().clearProxyOverride(
                java.util.concurrent.Executor { r -> r.run() },
            ) {}
        }
    }

    // ------------------------------------------------------------ chrome

    // ------------------------------------------------- chrome surfaces

    /** One rounded surface; [strokeColor] 0 means no hairline. */
    private fun rounded(
        color: Int,
        radiusDp: Float,
        strokeColor: Int = 0,
        strokeDp: Float = 1f,
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radiusDp).toFloat()
        setColor(color)
        if (strokeColor != 0) setStroke(dp(strokeDp), strokeColor)
    }

    /** Circular icon-button surface with a soft ripple clipped to it. */
    private fun circleButton(fill: Int, ripple: Int): RippleDrawable {
        val content = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fill)
        }
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.WHITE)
        }
        return RippleDrawable(ColorStateList.valueOf(ripple), content, mask)
    }

    private val accent: Int
        get() = if (dark) 0xFF7AA7D9.toInt() else 0xFF38679E.toInt()

    private val hairline: Int
        get() = if (dark) 0xFF2A2A2E.toInt() else 0xFFE3E3E8.toInt()

    /** Address pill: inset well inside the dock, accent ring on focus. */
    private fun pillBackground(focused: Boolean): GradientDrawable = rounded(
        color = if (dark) 0xFF0B0B0D.toInt() else 0xFFF0F0F3.toInt(),
        radiusDp = 22f,
        strokeColor = if (focused) accent else hairline,
        strokeDp = if (focused) 1.5f else 1f,
    )

    private fun buildChrome(): View {
        backButton = chromeButton(
            ChromeIconView.Kind.BACK, label("Back", "بازگشت", "رجوع"),
        ) { activeTab?.webView?.let { if (it.canGoBack()) it.goBack() } }
        forwardButton = chromeButton(
            ChromeIconView.Kind.FORWARD, label("Forward", "جلو", "تقدم"),
        ) { activeTab?.webView?.let { if (it.canGoForward()) it.goForward() } }
        reloadButton = chromeButton(
            ChromeIconView.Kind.RELOAD,
            label("Reload", "بارگذاری دوباره", "إعادة التحميل"),
        ) {
            val tab = activeTab ?: return@chromeButton
            if (tab.loading) tab.webView.stopLoading() else retryTab(tab)
        }
        homeButton = chromeButton(
            ChromeIconView.Kind.LOCAL, dashboardTitle(),
        ) { goHome() }
        newTabButton = chromeButton(
            ChromeIconView.Kind.PLUS,
            label("New tab", "برگه جدید", "علامة تبويب جديدة"),
        ) { openNewTab() }
        closeButton = chromeButton(
            ChromeIconView.Kind.CLOSE, label("Close", "بستن", "إغلاق"),
        ) { finish() }
        menuButton = chromeButton(
            ChromeIconView.Kind.MENU, label("Menu", "منو", "القائمة"),
        ) { showBrowserMenu() }
        // Tab-track actions are full 44 dp circles beside the track.
        listOf(newTabButton, closeButton).forEach {
            it.layoutParams = LinearLayout.LayoutParams(dp(38f), dp(38f)).apply {
                marginStart = dp(6f)
            }
        }

        // Slim tab track: one inset rail, active tab lifted out of it.
        tabStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
            clipToPadding = false
        }
        tabScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(0, dp(42f), 1f)
            addView(
                tabStrip,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
        }
        tabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10f), dp(6f), dp(10f), dp(2f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            addView(tabScroll)
            addView(newTabButton)
            addView(closeButton)
        }

        pillIcon = ChromeIconView(this, ChromeIconView.Kind.LOCAL).apply {
            layoutParams = LinearLayout.LayoutParams(dp(22f), dp(22f))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        addressInput = EditText(this).apply {
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 1
            isSingleLine = true
            background = null
            setPadding(dp(8f), 0, dp(4f), 0)
            hint = label(
                "Search or type address",
                "جستجو یا نشانی",
                "ابحث أو اكتب عنوانًا",
            )
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_VARIATION_URI or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_GO
            // An address is LTR even inside an RTL chrome.
            textDirection = View.TEXT_DIRECTION_LTR
            layoutParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f,
            )
            setOnEditorActionListener { _, actionId, event ->
                if (actionId == EditorInfo.IME_ACTION_GO ||
                    actionId == EditorInfo.IME_ACTION_SEARCH ||
                    actionId == EditorInfo.IME_ACTION_DONE ||
                    (event?.keyCode == KeyEvent.KEYCODE_ENTER &&
                        event.action == KeyEvent.ACTION_DOWN)
                ) {
                    submitAddress()
                    true
                } else {
                    false
                }
            }
            setOnFocusChangeListener { _, hasFocus ->
                // Focus ring + a whisper of lift, nothing that moves
                // the layout under the user's thumb.
                pill.background = pillBackground(hasFocus)
                pill.elevation = dp(if (hasFocus) 4f else 0f).toFloat()
                if (hasFocus) post { selectAll() } else updateChrome()
            }
        }
        pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(7f), 0, dp(10f), 0)
            layoutParams = LinearLayout.LayoutParams(0, dp(44f), 1f).apply {
                marginEnd = dp(7f)
            }
            addView(pillIcon)
            addView(addressInput)
            setOnClickListener { addressInput.requestFocus() }
        }

        proxyDot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(9f), dp(9f)).apply {
                marginEnd = dp(7f)
            }
        }
        proxyLabel = TextView(this).apply {
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            maxLines = 1
        }
        proxyChip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(12f), 0, dp(12f), 0)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(44f),
            )
            isClickable = true
            isFocusable = true
            addView(proxyDot)
            addView(proxyLabel)
            setOnClickListener { toggleProxyMode() }
        }

        val addressRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            addView(pill)
            addView(proxyChip)
        }
        // Navigation spread edge to edge under the address, Safari-like:
        // back / forward / reload-stop / dashboard-home, all 44 dp.
        val navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6f), 0, 0)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            fun spacer(weight: Float) = View(this@DashboardActivity).apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(1f), weight)
            }
            addView(spacer(0.5f))
            addView(backButton)
            addView(spacer(1f))
            addView(forwardButton)
            addView(spacer(1f))
            addView(reloadButton)
            addView(spacer(1f))
            addView(homeButton)
            addView(spacer(1f))
            addView(menuButton)
            addView(spacer(0.5f))
        }

        // The floating glass dock: page margins on every side, soft
        // shadow, hairline edge. It sits above the IME (root insets
        // pad the bottom), so the address stays visible while typing.
        dock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { setMargins(dp(10f), dp(6f), dp(10f), dp(10f)) }
            elevation = dp(10f).toFloat()
            clipToOutline = true
            addView(addressRow)
            addView(navRow)
        }

        banner = TextView(this).apply {
            textSize = 13f
            setLineSpacing(0f, 1.2f)
            setPadding(dp(16f), dp(11f), dp(16f), dp(11f))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { setMargins(dp(12f), dp(8f), dp(12f), dp(2f)) }
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener { activeTab?.let { retryTab(it) } }
        }
        progress = ProgressLineView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3f), Gravity.TOP,
            )
            visibility = View.INVISIBLE
        }
        content = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
            )
            addView(progress)
        }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            addView(tabBar)
            addView(banner)
            addView(content)
            addView(dock)
            // Edge-to-edge: chrome paints behind the system bars, no
            // control or page content sits under bars/cutout/keyboard.
            setOnApplyWindowInsetsListener { v, insets ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val bars = insets.getInsets(
                        WindowInsets.Type.systemBars() or
                            WindowInsets.Type.displayCutout() or
                            WindowInsets.Type.ime(),
                    )
                    v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                } else {
                    @Suppress("DEPRECATION")
                    v.setPadding(
                        insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                        insets.systemWindowInsetRight, insets.systemWindowInsetBottom,
                    )
                }
                WindowInsets.CONSUMED
            }
        }
        return root
    }

    private fun chromeButton(
        kind: ChromeIconView.Kind,
        description: String,
        onClick: () -> Unit,
    ): ChromeIconView = ChromeIconView(this, kind).apply {
        layoutParams = LinearLayout.LayoutParams(dp(40f), dp(40f))
        contentDescription = description
        isClickable = true
        isFocusable = true
        // Circular surface + ripple are painted in applyPalette so
        // they track dark/light with the rest of the chrome.
        setOnClickListener { onClick() }
    }

    private fun refreshTabStrip() {
        if (!::tabStrip.isInitialized) return
        tabStrip.removeAllViews()
        val dark = dark
        val muted = if (dark) 0xFFA3A3A8.toInt() else 0xFF5C5C62.toInt()
        tabs.forEach { tab ->
            val active = tab === activeTab
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10f), 0, dp(5f), 0)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(34f),
                ).apply { marginEnd = dp(4f) }
                // Active tab is a lifted pill; inactive tabs are bare
                // text on the track - the cleanest possible hierarchy.
                background = if (active) {
                    rounded(
                        color = if (dark) 0xFF26262A.toInt() else Color.WHITE,
                        radiusDp = 17f,
                        strokeColor = hairline,
                    )
                } else {
                    rounded(color = Color.TRANSPARENT, radiusDp = 17f)
                }
                elevation = if (active) dp(3f).toFloat() else 0f
                isClickable = true
                isFocusable = true
                contentDescription = tabDisplayTitle(tab)
                setOnClickListener { selectTab(tab) }
            }
            val iconView: View = when {
                tab.isDashboard -> ChromeIconView(this, ChromeIconView.Kind.LOCAL).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(16f), dp(16f))
                    iconColor = if (active) accent else muted
                }
                tab.favicon != null -> android.widget.ImageView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(16f), dp(16f))
                    setImageBitmap(tab.favicon)
                }
                else -> ChromeIconView(this, ChromeIconView.Kind.GLOBE).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(16f), dp(16f))
                    iconColor = if (active) accent else muted
                }
            }
            chip.addView(iconView)
            chip.addView(TextView(this).apply {
                text = tabDisplayTitle(tab)
                textSize = 13f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                maxWidth = dp(112f)
                typeface = Typeface.create(
                    "sans-serif-medium",
                    if (active) Typeface.BOLD else Typeface.NORMAL,
                )
                setTextColor(
                    when {
                        active && dark -> 0xFFF5F5F7.toInt()
                        active -> 0xFF161618.toInt()
                        else -> muted
                    },
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginStart = dp(7f) }
            })
            if (!tab.isDashboard) {
                chip.addView(TextView(this).apply {
                    text = "×"
                    textSize = 15f
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(dp(26f), dp(26f))
                        .apply { marginStart = dp(4f) }
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(
                            if (dark) 0xFF333338.toInt() else 0xFFECECF0.toInt(),
                        )
                    }
                    setTextColor(muted)
                    contentDescription = label(
                        "Close tab", "بستن برگه", "إغلاق علامة التبويب",
                    )
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { closeTab(tab) }
                })
            } else {
                chip.setPadding(dp(10f), 0, dp(12f), 0)
            }
            tabStrip.addView(chip)
            if (active) {
                chip.post {
                    tabScroll.smoothScrollTo(
                        (chip.left - dp(12f)).coerceAtLeast(0), 0,
                    )
                }
                // One soft settle on a real tab switch only; rebuilds
                // for title/favicon stay perfectly still.
                if (pendingTabAnimationId == tab.id) {
                    pendingTabAnimationId = -1
                    chip.scaleX = 0.96f
                    chip.scaleY = 0.96f
                    chip.animate().scaleX(1f).scaleY(1f).setDuration(180).start()
                }
            }
        }
    }

    private fun tabDisplayTitle(tab: BrowserTab): String = when {
        tab.isDashboard -> dashboardTitle()
        tab.title.isNotBlank() && tab.title != "about:blank" -> tab.title
        tab.pendingUrl != null || tab.url.startsWith("http") ->
            runCatching { Uri.parse(tab.pendingUrl ?: tab.url).host }
                .getOrNull()?.takeIf { it.isNotBlank() }
                ?: label("New tab", "برگه جدید", "علامة تبويب جديدة")
        else -> label("New tab", "برگه جدید", "علامة تبويب جديدة")
    }

    /**
     * Palette from the existing dark flag only. Dark is the app's
     * near-black neutral (page #030405, soft grey cards, restrained
     * blue accent - Noir-ish, never blue-tinted rooms); light is soft
     * grey page with white glass. The dock is a translucent gradient
     * with a hairline edge so it reads as floating glass over the page.
     */
    private fun applyPalette() {
        val dark = dark
        val page = if (dark) 0xFF030405.toInt() else 0xFFF2F2F4.toInt()
        val icon = if (dark) 0xFFF2F2F4.toInt() else 0xFF2A2A2E.toInt()
        val buttonFill = if (dark) 0xFF232327.toInt() else 0xFFECECF0.toInt()
        val ripple = if (dark) 0x33FFFFFF else 0x1F000000
        root.setBackgroundColor(page)
        content.setBackgroundColor(page)
        tabs.forEach { it.webView.setBackgroundColor(page) }
        tabScroll.background = rounded(
            color = if (dark) 0xFF121214.toInt() else 0xFFE9E9ED.toInt(),
            radiusDp = 21f,
            strokeColor = hairline,
        )
        dock.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            if (dark) {
                intArrayOf(0xF21C1C1F.toInt(), 0xF2111113.toInt())
            } else {
                intArrayOf(0xF7FFFFFF.toInt(), 0xF2F7F7F9.toInt())
            },
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(22f).toFloat()
            setStroke(dp(1f), hairline)
        }
        pill.background = pillBackground(addressInput.hasFocus())
        pillIcon.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (dark) 0xFF1E2A38.toInt() else 0xFFDCE9F5.toInt())
        }
        addressInput.setTextColor(
            if (dark) 0xFFF5F5F7.toInt() else 0xFF161618.toInt(),
        )
        addressInput.setHintTextColor(
            if (dark) 0xFF8E8E94.toInt() else 0xFF8A8A90.toInt(),
        )
        listOf(backButton, forwardButton, reloadButton, newTabButton, closeButton, menuButton)
            .forEach {
                it.iconColor = icon
                it.background = circleButton(buttonFill, ripple)
                it.invalidate()
            }
        // Home (the pinned dashboard) carries the accent tint.
        homeButton.iconColor = accent
        homeButton.background = circleButton(
            if (dark) 0xFF1E2A38.toInt() else 0xFFDCE9F5.toInt(), ripple,
        )
        homeButton.invalidate()
        progress.lineColor = accent
        progress.trackColor = if (dark) 0xFF26262A.toInt() else 0xFFE3E3E8.toInt()
        progress.invalidate()
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        @Suppress("DEPRECATION")
        var flags = window.decorView.systemUiVisibility
        flags = if (dark) {
            flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
        } else {
            flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
        if (Build.VERSION.SDK_INT >= 26) {
            @Suppress("DEPRECATION")
            flags = if (dark) {
                flags and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
            } else {
                flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            }
        }
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = flags
        refreshTabStrip()
        updateChrome()
    }

    private fun showBrowserMenu() {
        val tab = activeTab ?: return
        val desktop = tab.webView.settings.userAgentString?.contains("X11; Linux") == true
        val items = arrayOf(
            label("Find in page", "جستجو در صفحه", "بحث في الصفحة"),
            label("Bookmark this page", "نشان کردن این صفحه", "وضع إشارة مرجعية"),
            label("Bookmarks", "نشانک‌ها", "الإشارات المرجعية"),
            if (desktop) label("Mobile site", "نسخه موبایل", "موقع الجوال")
            else label("Desktop site", "نسخه دسکتاپ", "موقع سطح المكتب"),
        )
        AlertDialog.Builder(this)
            .setTitle(label("Browser", "مرورگر", "المتصفح"))
            .setItems(items) { _, which ->
                when (which) {
                    0 -> showFindDialog(tab)
                    1 -> bookmarkCurrent(tab)
                    2 -> showBookmarks()
                    3 -> toggleDesktopSite(tab, !desktop)
                }
            }.show()
    }

    private fun showFindDialog(tab: BrowserTab) {
        val input = EditText(this).apply {
            hint = label("Find in page", "جستجو در صفحه", "بحث في الصفحة")
            setSingleLine()
        }
        AlertDialog.Builder(this)
            .setTitle(label("Find in page", "جستجو در صفحه", "بحث في الصفحة"))
            .setView(input)
            .setPositiveButton(label("Find", "جستجو", "بحث")) { _, _ ->
                val q = input.text.toString().trim()
                if (q.isNotEmpty()) tab.webView.findAllAsync(q)
            }
            .setNegativeButton(label("Cancel", "لغو", "إلغاء"), null)
            .show()
    }

    private fun bookmarks(): MutableList<Pair<String, String>> {
        val raw = getSharedPreferences(PREFS, MODE_PRIVATE)
            .getString(KEY_BOOKMARKS, "").orEmpty()
        return raw.lineSequence().mapNotNull { line ->
            val parts = line.split("\t", limit = 2)
            if (parts.size == 2 && parts[1].startsWith("http")) parts[0] to parts[1] else null
        }.toMutableList()
    }

    private fun bookmarkCurrent(tab: BrowserTab) {
        val url = tab.pendingUrl ?: tab.url
        if (!url.startsWith("http") || tab.isDashboard) {
            toast(label("Nothing to bookmark", "صفحه‌ای برای نشان کردن نیست", "لا شيء لوضع إشارة عليه"))
            return
        }
        val list = bookmarks().apply {
            removeAll { it.second == url }
            add(0, tabDisplayTitle(tab).replace("\t", " ") to url)
        }.take(100)
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(KEY_BOOKMARKS, list.joinToString("\n") { "${it.first}\t${it.second}" })
            .apply()
        toast(label("Bookmarked", "نشان شد", "تمت الإضافة"))
    }

    private fun showBookmarks() {
        val list = bookmarks()
        if (list.isEmpty()) {
            toast(label("No bookmarks yet", "هنوز نشانکی نیست", "لا إشارات بعد"))
            return
        }
        AlertDialog.Builder(this)
            .setTitle(label("Bookmarks", "نشانک‌ها", "الإشارات المرجعية"))
            .setItems(list.map { it.first }.toTypedArray()) { _, which ->
                openNewTab(list[which].second)
            }.show()
    }

    private fun toggleDesktopSite(tab: BrowserTab, desktop: Boolean) {
        tab.webView.settings.userAgentString = if (desktop) {
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/126.0 Safari/537.36"
        } else null
        tab.webView.settings.loadWithOverviewMode = desktop
        tab.webView.settings.useWideViewPort = desktop
        val url = tab.pendingUrl ?: tab.url
        if (url.startsWith("http") && !tab.isDashboard) queueOrLoad(tab, url)
    }

    private fun updateChrome() {
        if (!::addressInput.isInitialized) return
        val tab = activeTab
        val view = tab?.webView
        backButton.isEnabled = view?.canGoBack() == true
        forwardButton.isEnabled = view?.canGoForward() == true
        backButton.invalidate()
        forwardButton.invalidate()
        reloadButton.kind = if (tab?.loading == true) {
            ChromeIconView.Kind.STOP
        } else {
            ChromeIconView.Kind.RELOAD
        }
        reloadButton.contentDescription = if (tab?.loading == true) {
            label("Stop", "توقف", "إيقاف")
        } else {
            label("Reload", "بارگذاری دوباره", "إعادة التحميل")
        }
        reloadButton.invalidate()

        val display = InternalBrowserLogic.displayAddress(
            tab?.pendingUrl ?: tab?.url, DashboardServer.port,
        )
        if (!addressInput.hasFocus() && addressInput.text?.toString() != display) {
            addressInput.setText(display)
        }
        pillIcon.kind = when {
            tab?.isDashboard == true -> ChromeIconView.Kind.LOCAL
            display.startsWith("https://") -> ChromeIconView.Kind.LOCK
            display.startsWith("http://") -> ChromeIconView.Kind.GLOBE
            else -> ChromeIconView.Kind.SEARCH
        }
        pillIcon.iconColor = accent
        pillIcon.invalidate()
        pill.contentDescription = display.ifBlank {
            label("Search or type address", "جستجو یا نشانی", "ابحث أو اكتب عنوانًا")
        }
        updateProxyChip()
        updateBanner(tab)
    }

    private fun updateProxyChip() {
        val state = proxyState
        val (dotColor, bg, fg) = when (state) {
            InternalBrowserLogic.ProxyState.PROXY_ACTIVE ->
                Triple(0xFF2E9E5B.toInt(), 0xFF123524.toInt(), 0xFFB9E7CC.toInt())
            InternalBrowserLogic.ProxyState.DIRECT ->
                if (dark) {
                    Triple(0xFF8E8E94.toInt(), 0xFF26262A.toInt(), 0xFFE8E8EA.toInt())
                } else {
                    Triple(0xFF8A8A90.toInt(), 0xFFF0F0F3.toInt(), 0xFF3A3A3E.toInt())
                }
            InternalBrowserLogic.ProxyState.APPLYING ->
                Triple(0xFFE0A100.toInt(), 0xFF3A2E08.toInt(), 0xFFF5D98A.toInt())
            else ->
                Triple(0xFFD64545.toInt(), 0xFF3D1717.toInt(), 0xFFF3C1C1.toInt())
        }
        val lightBg = when (state) {
            InternalBrowserLogic.ProxyState.PROXY_ACTIVE -> 0xFFDDF2E4.toInt()
            InternalBrowserLogic.ProxyState.APPLYING -> 0xFFFFF0C2.toInt()
            InternalBrowserLogic.ProxyState.DIRECT -> 0xFFF0F0F3.toInt()
            else -> 0xFFFBE3E3.toInt()
        }
        val lightFg = when (state) {
            InternalBrowserLogic.ProxyState.PROXY_ACTIVE -> 0xFF14663A.toInt()
            InternalBrowserLogic.ProxyState.APPLYING -> 0xFF7A5A00.toInt()
            InternalBrowserLogic.ProxyState.DIRECT -> 0xFF3A3A3E.toInt()
            else -> 0xFF9E2B2B.toInt()
        }
        proxyDot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(dotColor)
            // Soft halo ring in the state's own colour.
            setStroke(dp(2f), (dotColor and 0x00FFFFFF) or 0x40000000)
        }
        proxyChip.background = rounded(
            color = if (dark) bg else lightBg,
            radiusDp = 22f,
            strokeColor = hairline,
        )
        // While the route is being applied the dot breathes; every
        // other state is still. Started/stopped only on state change.
        if (state != lastProxyState) {
            lastProxyState = state
            proxyPulse?.cancel()
            proxyPulse = null
            proxyDot.alpha = 1f
            if (state == InternalBrowserLogic.ProxyState.APPLYING) {
                proxyPulse = ObjectAnimator.ofFloat(proxyDot, View.ALPHA, 1f, 0.35f)
                    .apply {
                        duration = 650
                        repeatMode = ValueAnimator.REVERSE
                        repeatCount = ValueAnimator.INFINITE
                        start()
                    }
            }
        }
        proxyLabel.text = if (proxyMode) {
            label("Proxy", "پروکسی", "الوكيل")
        } else {
            label("Direct", "مستقیم", "مباشر")
        }
        proxyLabel.setTextColor(if (dark) fg else lightFg)
        proxyChip.contentDescription = when (state) {
            InternalBrowserLogic.ProxyState.PROXY_ACTIVE -> label(
                "Proxy mode on, through Aether SOCKS 127.0.0.1:$socksPort. Tap to turn off.",
                "حالت پروکسی روشن است، از راه SOCKS برنامه Aether روی 127.0.0.1:$socksPort. برای خاموش کردن بزنید.",
                "وضع الوكيل يعمل عبر SOCKS في Aether على 127.0.0.1:$socksPort. اضغط للإيقاف.",
            )
            InternalBrowserLogic.ProxyState.DIRECT -> label(
                "Direct mode, no proxy. Tap to turn proxy mode on.",
                "حالت مستقیم است، بدون پروکسی. برای روشن کردن حالت پروکسی بزنید.",
                "الوضع المباشر، بلا وكيل. اضغط لتشغيل وضع الوكيل.",
            )
            InternalBrowserLogic.ProxyState.APPLYING -> label(
                "Applying proxy route…",
                "در حال اعمال مسیر پروکسی…",
                "جارٍ تطبيق مسار الوكيل…",
            )
            InternalBrowserLogic.ProxyState.PROXY_UNSUPPORTED -> label(
                "Proxy mode is not supported by this WebView",
                "حالت پروکسی در این WebView پشتیبانی نمی‌شود",
                "وضع الوكيل غير مدعوم في WebView هذا",
            )
            InternalBrowserLogic.ProxyState.PROXY_BLOCKED -> label(
                "Proxy mode on but not ready; pages are blocked, not loaded directly",
                "حالت پروکسی روشن است ولی آماده نیست؛ صفحه‌ها مسدودند و مستقیم بارگذاری نمی‌شوند",
                "وضع الوكيل يعمل لكنه غير جاهز؛ الصفحات محظورة ولا تُحمَّل مباشرة",
            )
        }
    }

    private fun updateBanner(tab: BrowserTab?) {
        val state = proxyState
        val (text, bg, fg) = when {
            state == InternalBrowserLogic.ProxyState.PROXY_UNSUPPORTED -> Triple(
                label(
                    "Proxy mode is not supported by this WebView — pages stay blocked. Turn proxy mode off to browse directly.",
                    "حالت پروکسی در این WebView پشتیبانی نمی‌شود؛ صفحه‌ها مسدود می‌مانند. برای مرور مستقیم حالت پروکسی را خاموش کنید.",
                    "وضع الوكيل غير مدعوم في WebView هذا؛ تبقى الصفحات محظورة. أوقف وضع الوكيل للتصفح المباشر.",
                ),
                if (dark) 0xFF3D1717.toInt() else 0xFFFBE3E3.toInt(),
                if (dark) 0xFFF3C1C1.toInt() else 0xFF9E2B2B.toInt(),
            )
            state == InternalBrowserLogic.ProxyState.PROXY_BLOCKED -> Triple(
                if (connected) {
                    label(
                        "Proxy is not answering yet — pages are blocked, not loaded directly. Tap to retry.",
                        "پروکسی هنوز پاسخ نمی‌دهد؛ صفحه‌ها مسدودند و مستقیم بارگذاری نمی‌شوند. برای تلاش دوباره بزنید.",
                        "الوكيل لا يستجيب بعد؛ الصفحات محظورة ولا تُحمَّل مباشرة. اضغط لإعادة المحاولة.",
                    )
                } else {
                    label(
                        "Aether is not connected — proxy pages are blocked, not loaded directly. Connect, then tap to retry.",
                        "Aether وصل نیست؛ صفحه‌های پروکسی مسدودند و مستقیم بارگذاری نمی‌شوند. وصل کنید و برای تلاش دوباره بزنید.",
                        "Aether غير متصل؛ صفحات الوكيل محظورة ولا تُحمَّل مباشرة. اتصل ثم اضغط لإعادة المحاولة.",
                    )
                },
                if (dark) 0xFF3D1717.toInt() else 0xFFFBE3E3.toInt(),
                if (dark) 0xFFF3C1C1.toInt() else 0xFF9E2B2B.toInt(),
            )
            state == InternalBrowserLogic.ProxyState.APPLYING -> Triple(
                label(
                    "Applying proxy route…",
                    "در حال اعمال مسیر پروکسی…",
                    "جارٍ تطبيق مسار الوكيل…",
                ),
                if (dark) 0xFF3A2E08.toInt() else 0xFFFFF0C2.toInt(),
                if (dark) 0xFFF5D98A.toInt() else 0xFF7A5A00.toInt(),
            )
            tab?.error != null -> Triple(
                (tab.error ?: "") + " — " + label(
                    "Tap to retry", "برای تلاش دوباره بزنید", "اضغط لإعادة المحاولة",
                ),
                if (dark) 0xFF3D1717.toInt() else 0xFFFBE3E3.toInt(),
                if (dark) 0xFFF3C1C1.toInt() else 0xFF9E2B2B.toInt(),
            )
            state == InternalBrowserLogic.ProxyState.DIRECT &&
                tab?.isDashboard == false -> Triple(
                label(
                    "Direct mode: pages load without the Aether proxy.",
                    "حالت مستقیم: صفحه‌ها بدون پروکسی Aether بارگذاری می‌شوند.",
                    "الوضع المباشر: تُحمَّل الصفحات دون وكيل Aether.",
                ),
                if (dark) 0xFF26262A.toInt() else 0xFFF0F0F3.toInt(),
                if (dark) 0xFFC9C9CF.toInt() else 0xFF5C5C62.toInt(),
            )
            else -> Triple("", 0, 0)
        }
        if (text.isEmpty()) {
            banner.visibility = View.GONE
            lastBannerText = null
        } else {
            val changed = lastBannerText != null && text != lastBannerText
            lastBannerText = text
            banner.text = text
            banner.background = rounded(
                color = bg, radiusDp = 18f, strokeColor = hairline,
            )
            banner.setTextColor(fg)
            banner.visibility = View.VISIBLE
            if (changed) {
                banner.alpha = 0f
                banner.translationY = -dp(6f).toFloat()
                banner.animate().alpha(1f).translationY(0f)
                    .setDuration(220).start()
            }
        }
    }

    private fun showProgress(value: Int) {
        if (!::progress.isInitialized) return
        progress.animate().cancel()
        if (value >= 100) {
            progress.fraction = 1f
            progress.invalidate()
            progress.animate().alpha(0f).setDuration(220).withEndAction {
                progress.visibility = View.INVISIBLE
                progress.alpha = 1f
                progress.fraction = 0f
            }.start()
        } else {
            progress.visibility = View.VISIBLE
            progress.alpha = 1f
            progress.fraction = if (value == 0) 0f
            else maxOf(progress.fraction, value / 100f)
            progress.invalidate()
        }
        // Keep the line above every tab WebView added later.
        progress.bringToFront()
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE)
            as? android.view.inputmethod.InputMethodManager
        imm?.hideSoftInputFromWindow(addressInput.windowToken, 0)
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    /** Thin rounded loading line at the top of the page area. */
    private class ProgressLineView(context: Context) : View(context) {
        var fraction: Float = 0f
        var lineColor: Int = Color.BLUE
        var trackColor: Int = Color.TRANSPARENT
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(canvas: Canvas) {
            val r = height / 2f
            paint.color = trackColor
            canvas.drawRoundRect(
                RectF(0f, 0f, width.toFloat(), height.toFloat()), r, r, paint,
            )
            if (fraction <= 0f) return
            paint.color = lineColor
            canvas.drawRoundRect(
                RectF(0f, 0f, width * fraction.coerceIn(0f, 1f), height.toFloat()),
                r, r, paint,
            )
        }
    }

    /**
     * Stroke-drawn chrome icons (no drawable resources, no emoji):
     * chevrons mirror in RTL; the pill mark is local-home for the
     * loopback dashboard (honest for http, where a padlock would
     * overclaim), a padlock for https, a globe for http.
     */
    private class ChromeIconView(context: Context, var kind: Kind) : View(context) {
        enum class Kind {
            BACK, FORWARD, RELOAD, CLOSE, LOCAL, PLUS, STOP, LOCK, GLOBE, SEARCH, MENU
        }

        var iconColor: Int = Color.BLACK
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val path = Path()

        override fun onDraw(canvas: Canvas) {
            val d = resources.displayMetrics.density
            val cx = width / 2f
            val cy = height / 2f
            val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
            paint.color = iconColor
            paint.alpha = if (isEnabled) 255 else 84
            paint.strokeWidth = (if (kind in listOf(
                    Kind.LOCAL, Kind.LOCK, Kind.GLOBE, Kind.SEARCH,
                )
            ) 1.7f else 1.9f) * d
            path.reset()
            when (kind) {
                Kind.BACK, Kind.FORWARD -> {
                    // Arrow with a shaft, mirrored in RTL.
                    val dir = if ((kind == Kind.BACK) xor rtl) -1f else 1f
                    path.moveTo(cx - dir * 8f * d, cy)
                    path.lineTo(cx + dir * 8f * d, cy)
                    path.moveTo(cx + dir * 2.5f * d, cy - 5.5f * d)
                    path.lineTo(cx + dir * 8f * d, cy)
                    path.lineTo(cx + dir * 2.5f * d, cy + 5.5f * d)
                    canvas.drawPath(path, paint)
                }
                Kind.RELOAD -> {
                    val r = 7.5f * d
                    canvas.drawArc(
                        RectF(cx - r, cy - r, cx + r, cy + r),
                        -35f, 305f, false, paint,
                    )
                    val tipX = cx + r * 0.82f
                    val tipY = cy - r * 0.57f
                    path.moveTo(tipX - 6f * d, tipY - 0.5f * d)
                    path.lineTo(tipX, tipY)
                    path.lineTo(tipX - 0.5f * d, tipY + 6f * d)
                    canvas.drawPath(path, paint)
                }
                Kind.CLOSE -> {
                    val r = 5.5f * d
                    canvas.drawLine(cx - r, cy - r, cx + r, cy + r, paint)
                    canvas.drawLine(cx + r, cy - r, cx - r, cy + r, paint)
                }
                Kind.PLUS -> {
                    val r = 7f * d
                    canvas.drawLine(cx - r, cy, cx + r, cy, paint)
                    canvas.drawLine(cx, cy - r, cx, cy + r, paint)
                }
                Kind.STOP -> {
                    val r = 5.5f * d
                    canvas.drawRect(cx - r, cy - r, cx + r, cy + r, paint)
                }
                Kind.LOCAL -> {
                    val w = 6.5f * d
                    path.moveTo(cx - w, cy - 1f * d)
                    path.lineTo(cx, cy - 6.5f * d)
                    path.lineTo(cx + w, cy - 1f * d)
                    path.moveTo(cx - 4.5f * d, cy - 3.5f * d)
                    path.lineTo(cx - 4.5f * d, cy + 5.5f * d)
                    path.lineTo(cx + 4.5f * d, cy + 5.5f * d)
                    path.lineTo(cx + 4.5f * d, cy - 3.5f * d)
                    canvas.drawPath(path, paint)
                }
                Kind.LOCK -> {
                    canvas.drawArc(
                        RectF(cx - 4.5f * d, cy - 7f * d, cx + 4.5f * d, cy + 1f * d),
                        180f, 180f, false, paint,
                    )
                    canvas.drawRoundRect(
                        RectF(cx - 6f * d, cy - 1f * d, cx + 6f * d, cy + 7f * d),
                        2f * d, 2f * d, paint,
                    )
                    canvas.drawCircle(cx, cy + 3f * d, 1.2f * d, paint)
                }
                Kind.GLOBE -> {
                    val r = 7f * d
                    canvas.drawCircle(cx, cy, r, paint)
                    canvas.drawLine(cx - r, cy, cx + r, cy, paint)
                    canvas.drawOval(
                        RectF(cx - 3.2f * d, cy - r, cx + 3.2f * d, cy + r), paint,
                    )
                }
                Kind.MENU -> {
                    paint.style = Paint.Style.FILL
                    listOf(-6f, 0f, 6f).forEach { dy ->
                        canvas.drawCircle(cx, cy + dy * d, 1.7f * d, paint)
                    }
                    paint.style = Paint.Style.STROKE
                }
                Kind.SEARCH -> {
                    canvas.drawCircle(cx - 2f * d, cy - 2f * d, 5.5f * d, paint)
                    canvas.drawLine(
                        cx + 2.2f * d, cy + 2.2f * d, cx + 7f * d, cy + 7f * d, paint,
                    )
                }
            }
        }
    }

    private companion object {
        const val PREFS = "aether_internal_browser"
        const val KEY_PROXY_MODE = "proxy_mode"
        const val KEY_ACTIVE_TAB = "active_tab"
        const val KEY_TAB_URLS = "tab_urls"
        const val KEY_TAB_TITLES = "tab_titles"
        const val KEY_BOOKMARKS = "bookmarks"
    }
}
