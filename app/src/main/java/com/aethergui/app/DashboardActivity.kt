package com.aethergui.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.aethergui.app.core.Subscriptions
import kotlinx.coroutines.runBlocking
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/**
 * Localhost dashboard: the approved dashboard design ships inside the
 * app (assets/dashboard, flags embedded inline as SVG data URIs) and
 * is served by a tiny loopback-only HTTP server on 127.0.0.1 — no
 * muse.ai domain, no GitHub Pages host.
 *
 * Auth: loopback is not private on Android - any app can dial
 * 127.0.0.1. Every server start mints a random token; the WebView
 * opens /?t=<token>, the server answers with an HttpOnly cookie, and
 * every later request (page, /api) must carry the token or the
 * cookie. The Host header must be exactly 127.0.0.1:<port> so a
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

    private fun handle(context: Context, client: Socket) {
        runCatching { client.use { s ->
            s.soTimeout = 40_000
            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
            val line = reader.readLine() ?: return
            var host: String? = null
            var cookie: String? = null
            while (true) {
                val h = reader.readLine()
                if (h.isNullOrEmpty()) break
                when {
                    h.startsWith("Host:", ignoreCase = true) ->
                        host = h.substringAfter(':').trim()
                    h.startsWith("Cookie:", ignoreCase = true) ->
                        cookie = h.substringAfter(':').trim()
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
            when {
                uri?.path == "/" || uri?.path == "/index.html" -> {
                    val html = runCatching {
                        context.assets.open("dashboard/index.html")
                            .bufferedReader().use { it.readText() }
                    }.getOrDefault("dashboard missing")
                    respond(
                        s, 200, "text/html; charset=utf-8", html,
                        extraHeaders = "Set-Cookie: aether_dash=$token; HttpOnly; " +
                            "SameSite=Strict; Path=/\r\n",
                    )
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

    private fun respond(
        s: Socket,
        code: Int,
        type: String,
        body: String,
        extraHeaders: String = "",
    ) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $code OK\r\nContent-Type: $type\r\n" +
            "Content-Length: ${bytes.size}\r\nCache-Control: no-store\r\n" +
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

class DashboardActivity : Activity() {
    private var webView: WebView? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DashboardServer.start(this)
        val view = WebView(this)
        webView = view
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        // The dashboard is self-contained (inline flags, system font,
        // /api only): no file access, no mixed content, nothing else.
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
        }
        setContentView(view)
        view.loadUrl(DashboardServer.url())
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
        webView?.destroy()
        webView = null
        // Only a real exit stops the server: a rotation recreates this
        // activity and must keep its port/token/cache, or the reload
        // would refetch every config list for a tilt of the phone.
        if (isFinishing) DashboardServer.stop()
        super.onDestroy()
    }
}
