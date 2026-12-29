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
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/**
 * Localhost dashboard: the approved dashboard design ships inside the
 * app (assets/dashboard) and is served by a tiny loopback-only HTTP
 * server on 127.0.0.1 — no muse.ai domain, no GitHub Pages host.
 * /api?path=… proxies the public source with timeouts and a short
 * cache, so "در حال گرفتن کانفیگ‌ها" always resolves to configs or
 * an honest error with retry, never an endless spinner.
 */
object DashboardServer {
    private var socket: ServerSocket? = null
    @Volatile var port: Int = 0
        private set
    private val cache = ConcurrentHashMap<String, Pair<Long, String>>()
    private val allowed = Regex(
        """^(iran|fast|secure|verified)/configs\.txt$|^Countries/[A-Za-z_]+\.(txt|json)$|^index\.json$""",
    )
    private val bases = listOf(
        "https://raw.githubusercontent.com/0xRadikal/Free-v2ray-Configs/main",
        "https://cdn.jsdelivr.net/gh/0xRadikal/Free-v2ray-Configs@main",
    )

    @Synchronized
    fun start(context: Context): Int {
        socket?.let { if (!it.isClosed) return port }
        val app = context.applicationContext
        val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        socket = server
        port = server.localPort
        thread(name = "aether-dashboard", isDaemon = true) {
            while (!server.isClosed) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                thread(name = "aether-dashboard-client", isDaemon = true) { runCatching { handle(app, client) } }
            }
        }
        return port
    }

    private fun handle(context: Context, client: Socket) {
        runCatching { client.use { s ->
            s.soTimeout = 40_000
            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
            val line = reader.readLine() ?: return
            while (true) {
                val h = reader.readLine()
                if (h.isNullOrEmpty()) break
            }
            val target = line.split(' ').getOrNull(1) ?: "/"
            val uri = runCatching { Uri.parse(target) }.getOrNull()
            when {
                uri?.path == "/" || uri?.path == "/index.html" -> {
                    val html = runCatching {
                        context.assets.open("dashboard/index.html")
                            .bufferedReader().use { it.readText() }
                    }.getOrDefault("dashboard missing")
                    respond(s, 200, "text/html; charset=utf-8", html)
                }
                uri?.path?.startsWith("/flags/") == true -> {
                    val code = uri.path!!.removePrefix("/flags/")
                        .removeSuffix(".svg").lowercase()
                    val svg = if (code.matches(Regex("[a-z]{2}"))) {
                        runCatching {
                            context.assets.open("flags/$code.svg")
                                .bufferedReader().use { it.readText() }
                        }.getOrNull()
                    } else null
                    if (svg == null) respond(s, 404, "text/plain", "not found")
                    else respond(s, 200, "image/svg+xml; charset=utf-8", svg)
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

    private fun respond(s: Socket, code: Int, type: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $code OK\r\nContent-Type: $type\r\n" +
            "Content-Length: ${bytes.size}\r\nCache-Control: no-store\r\n" +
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
        val port = DashboardServer.start(this)
        val view = WebView(this)
        webView = view
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest,
            ): Boolean {
                val url = request.url
                if (url.scheme == "aether" && url.host == "import") {
                    // Add to Aether: same deep link, handled by
                    // MainActivity (auto-add, selected, ready).
                    startActivity(
                        Intent(Intent.ACTION_VIEW, url).setClass(
                            this@DashboardActivity, MainActivity::class.java,
                        ),
                    )
                    finish()
                    return true
                }
                return false
            }
        }
        setContentView(view)
        view.loadUrl("http://127.0.0.1:$port/")
    }

    override fun onDestroy() {
        webView?.destroy()
        webView = null
        super.onDestroy()
    }
}
