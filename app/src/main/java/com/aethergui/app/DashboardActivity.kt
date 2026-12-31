package com.aethergui.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.aethergui.app.core.Subscriptions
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
 * The localhost dashboard in a clean internal-browser shell: a slim
 * native top bar (back / forward / reload, a local-address pill,
 * close) over the WebView, with a thin loading-progress line under
 * the bar. The pill only ever shows 127.0.0.1:<port> — the auth
 * token in the opened URL is never displayed. Navigation stays
 * loopback-only (see shouldOverrideUrlLoading) and aether://import
 * still hands off to MainActivity for confirmation.
 */
class DashboardActivity : Activity() {
    private var webView: WebView? = null
    private lateinit var root: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var divider: View
    private lateinit var pill: LinearLayout
    private lateinit var pillIcon: ChromeIconView
    private lateinit var addressText: TextView
    private lateinit var backButton: ChromeIconView
    private lateinit var forwardButton: ChromeIconView
    private lateinit var reloadButton: ChromeIconView
    private lateinit var closeButton: ChromeIconView
    private lateinit var progress: ProgressLineView

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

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

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DashboardServer.start(this)

        val view = WebView(this)
        webView = view
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        // Default HTTP cache: lazy flags are private+immutable and
        // repeat rows/dropdown opens reuse them, while the page and
        // /api stay no-store from the server side.
        view.settings.cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
        // The dashboard is self-contained (lazy localhost flags,
        // system font, /api only): no file access, no mixed content,
        // nothing else.
        view.settings.allowFileAccess = false
        view.settings.allowContentAccess = false
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest,
            ): Boolean {
                val url = request.url
                if (url.scheme == "aether" && url.host == "import") {
                    // Add to Aether: same deep link, handled by
                    // MainActivity, which asks the user to confirm
                    // before anything is added or selected.
                    startActivity(
                        Intent(Intent.ACTION_VIEW, url).setClass(
                            this@DashboardActivity, MainActivity::class.java,
                        ),
                    )
                    finish()
                    return true
                }
                // Only our own loopback page may load; every external
                // navigation is refused inside this WebView (a stray
                // link must not turn the dashboard into a browser
                // leaking the real IP around the tunnel).
                val local = (url.scheme == "http") &&
                    url.host == "127.0.0.1" &&
                    url.port == DashboardServer.port
                return !local
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                showProgress(0)
                updateChrome(url)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                showProgress(100)
                updateChrome(url)
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                updateChrome(url)
            }
        }
        view.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                showProgress(newProgress)
                updateChrome(view.url)
            }
        }

        setContentView(buildChrome(view))
        applyPalette()
        updateChrome(null)
        view.loadUrl(DashboardServer.url())
    }

    /** Top bar + progress line + WebView, padded clear of system bars. */
    private fun buildChrome(view: WebView): View {
        backButton = chromeButton(ChromeIconView.Kind.BACK, label("Back", "بازگشت", "رجوع")) {
            if (view.canGoBack()) view.goBack()
        }
        forwardButton = chromeButton(ChromeIconView.Kind.FORWARD, label("Forward", "جلو", "تقدم")) {
            if (view.canGoForward()) view.goForward()
        }
        reloadButton = chromeButton(ChromeIconView.Kind.RELOAD, label("Reload", "بارگذاری دوباره", "إعادة التحميل")) {
            view.reload()
        }
        closeButton = chromeButton(ChromeIconView.Kind.CLOSE, label("Close", "بستن", "إغلاق")) {
            finish()
        }

        pillIcon = ChromeIconView(this, ChromeIconView.Kind.LOCAL).apply {
            layoutParams = LinearLayout.LayoutParams(dp(16f), dp(16f))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        addressText = TextView(this).apply {
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            // An IP address is LTR even inside an RTL chrome.
            textDirection = View.TEXT_DIRECTION_LTR
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = dp(6f) }
        }
        pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(12f), 0, dp(12f), 0)
            layoutParams = LinearLayout.LayoutParams(0, dp(38f), 1f).apply {
                marginStart = dp(4f)
                marginEnd = dp(4f)
            }
            addView(pillIcon)
            addView(addressText)
        }

        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6f), dp(4f), dp(6f), dp(4f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54f),
            )
            addView(backButton)
            addView(forwardButton)
            addView(reloadButton)
            addView(pill)
            addView(closeButton)
        }
        divider = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1f),
            )
        }
        progress = ProgressLineView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3f), Gravity.TOP,
            )
            visibility = View.INVISIBLE
        }
        val content = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
            )
            addView(
                view,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
            addView(progress)
        }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            addView(topBar)
            addView(divider)
            addView(content)
            // Edge-to-edge window: the chrome surface paints behind
            // the system bars, but no control or page content sits
            // under the status bar, nav bar, cutout or keyboard.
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
        layoutParams = LinearLayout.LayoutParams(dp(42f), dp(42f))
        contentDescription = description
        isClickable = true
        isFocusable = true
        // Borderless ripple from the theme; no extra dependency.
        val attrs = theme.obtainStyledAttributes(
            intArrayOf(android.R.attr.selectableItemBackgroundBorderless),
        )
        background = attrs.getDrawable(0)
        attrs.recycle()
        setOnClickListener { onClick() }
    }

    /** Colours track the dashboard page surfaces in light and dark. */
    private fun applyPalette() {
        val dark = dark
        val chrome = if (dark) 0xFF171719.toInt() else Color.WHITE
        val page = if (dark) 0xFF1B1B1D.toInt() else 0xFFF4F4F5.toInt()
        val icon = if (dark) 0xFFE8E8EA.toInt() else 0xFF3A3A3E.toInt()
        root.setBackgroundColor(chrome)
        topBar.setBackgroundColor(chrome)
        webView?.setBackgroundColor(page)
        divider.setBackgroundColor(if (dark) 0xFF2A2A2E.toInt() else 0xFFE6E6EA.toInt())
        pill.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(19f).toFloat()
            setColor(if (dark) 0xFF26262A.toInt() else 0xFFF0F0F3.toInt())
            setStroke(dp(1f), if (dark) 0xFF333338.toInt() else 0xFFE2E2E7.toInt())
        }
        addressText.setTextColor(if (dark) 0xFFF2F2F4.toInt() else 0xFF1B1B1D.toInt())
        pillIcon.iconColor = if (dark) 0xFF8FB4D9.toInt() else 0xFF38679E.toInt()
        listOf(backButton, forwardButton, reloadButton, closeButton).forEach {
            it.iconColor = icon
            it.invalidate()
        }
        pillIcon.invalidate()
        progress.lineColor = if (dark) 0xFF5B8CC0.toInt() else 0xFF38679E.toInt()
        progress.invalidate()
        // Transparent bars over the chrome surface, icons readable.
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
    }

    /**
     * Nav-button state + the address pill. Only host:port is shown;
     * path and query (which carries the auth token on first load)
     * never reach the pill.
     */
    private fun updateChrome(url: String?) {
        val view = webView ?: return
        backButton.isEnabled = view.canGoBack()
        forwardButton.isEnabled = view.canGoForward()
        backButton.invalidate()
        forwardButton.invalidate()
        val parsed = url?.let { runCatching { Uri.parse(it) }.getOrNull() }
        val port = parsed?.port?.takeIf { it > 0 } ?: DashboardServer.port
        addressText.text = "127.0.0.1:$port"
        pill.contentDescription = addressText.text
    }

    private fun showProgress(value: Int) {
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
            // Never move backwards inside one load; 0 (page started)
            // is the one reset point between loads.
            progress.fraction = if (value == 0) 0f
                else maxOf(progress.fraction, value / 100f)
            progress.invalidate()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // uiMode is a handled config change: recolour the chrome to
        // match the page, which follows the same media query.
        if (::root.isInitialized) applyPalette()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val view = webView
        if (view != null && view.canGoBack()) {
            view.goBack()
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    override fun onPause() {
        // Park the page's JS timers/animations while backgrounded; the
        // dashboard animates, and none of it is visible off-screen.
        webView?.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        webView?.onResume()
    }

    override fun onDestroy() {
        webView?.let { view ->
            view.stopLoading()
            (view.parent as? ViewGroup)?.removeView(view)
            view.destroy()
        }
        webView = null
        // Only a real exit stops the server: a rotation recreates this
        // activity and must keep its port/token/cache, or the reload
        // would refetch every config list for a tilt of the phone.
        if (isFinishing) DashboardServer.stop()
        super.onDestroy()
    }

    /** Thin determinate loading line pinned under the top bar. */
    private class ProgressLineView(context: Context) : View(context) {
        var fraction: Float = 0f
        var lineColor: Int = Color.BLUE
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(canvas: Canvas) {
            if (fraction <= 0f) return
            paint.color = lineColor
            canvas.drawRect(0f, 0f, width * fraction.coerceIn(0f, 1f), height.toFloat(), paint)
        }
    }

    /**
     * Stroke-drawn chrome icons (no drawable resources, no emoji):
     * chevrons mirror in RTL, reload is an arc with an arrowhead,
     * and the pill mark is a small "local/home" glyph — honest for
     * an http loopback page, where a padlock would overclaim.
     */
    private class ChromeIconView(context: Context, val kind: Kind) : View(context) {
        enum class Kind { BACK, FORWARD, RELOAD, CLOSE, LOCAL }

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
            paint.strokeWidth = (if (kind == Kind.LOCAL) 1.7f else 2f) * d
            path.reset()
            when (kind) {
                Kind.BACK, Kind.FORWARD -> {
                    val dir = if ((kind == Kind.BACK) xor rtl) -1f else 1f
                    path.moveTo(cx - dir * 4f * d, cy - 7.5f * d)
                    path.lineTo(cx + dir * 4.5f * d, cy)
                    path.lineTo(cx - dir * 4f * d, cy + 7.5f * d)
                    canvas.drawPath(path, paint)
                }
                Kind.RELOAD -> {
                    val r = 7.5f * d
                    canvas.drawArc(
                        RectF(cx - r, cy - r, cx + r, cy + r),
                        -35f, 305f, false, paint,
                    )
                    // Arrowhead at the arc's open (top-right) end.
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
            }
        }
    }
}
