package com.aethergui.app.core

import android.content.Context
import android.net.TrafficStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.Locale

/**
 * Reads the Cloudflare trace endpoint through the local SOCKS5 proxy to report
 * the exit address and country once the tunnel is up.
 */
object IpInfoFetcher {

    private const val TRACE_URL = "https://www.cloudflare.com/cdn-cgi/trace"

    suspend fun fetch(socksPort: Int, timeoutMs: Int = 12000): IpInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", socksPort))
            val conn = (java.net.URL(TRACE_URL).openConnection(proxy) as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "aethergui/1.0")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            parse(body)
        }.getOrNull()
    }

    fun parse(body: String): IpInfo {
        var ip = ""
        var loc = ""
        var warp = ""
        var colo = ""
        body.lineSequence().forEach { line ->
            val idx = line.indexOf('=')
            if (idx <= 0) return@forEach
            val key = line.substring(0, idx).trim().lowercase(Locale.US)
            val value = line.substring(idx + 1).trim()
            when (key) {
                "ip" -> ip = value
                "loc" -> loc = value
                "warp" -> warp = value
                "colo" -> colo = value
            }
        }
        return IpInfo(ip = ip, loc = loc, warp = warp, colo = colo)
    }

    /** Waits for the tunnel to answer; used right after CONNECTED flips on. */
    suspend fun fetchWithRetry(context: Context, socksPort: Int, attempts: Int = 3): IpInfo? {
        repeat(attempts) { i ->
            fetch(socksPort)?.let { return it }
            delay(2000L * (i + 1))
        }
        return null
    }

    /**
     * The same trace WITHOUT the proxy. The app is excluded from its own VPN
     * (the core must reach the real network), so this reports the device's
     * real address even while connected - the reference the leak check on the
     * home screen compares the tunneled address against.
     */
    suspend fun fetchDirect(timeoutMs: Int = 8000): IpInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (java.net.URL(TRACE_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "aethergui/1.0")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            parse(body)
        }.getOrNull()
    }
}
