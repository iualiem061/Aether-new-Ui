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
 * Reads the exit address through the local SOCKS5 proxy once the tunnel is
 * up, so the number is the one the outside world really sees - not the
 * device's own line. v1.0.19: a single hardcoded endpoint made the home
 * card read "failed" whenever that one host was blocked or flaky, so the
 * address now comes from a small provider ladder: the Cloudflare trace
 * first (richest answer), then ipify (bare IP), then ipinfo (IP + country).
 * The first host that answers wins; whichever fields it misses are filled
 * from the next provider that responds.
 */
object IpInfoFetcher {

    private const val TRACE_URL = "https://www.cloudflare.com/cdn-cgi/trace"
    private const val IPIFY_URL = "https://api.ipify.org"
    private const val IPINFO_URL = "https://ipinfo.io/json"

    /** One GET through the SOCKS proxy (or none when [socksPort] is null). */
    private suspend fun readText(url: String, socksPort: Int?, timeoutMs: Int): String? {
        if (socksPort != null) {
            // The probe belongs to the app's own uid: keep it out of the
            // per-app VPN counters on old platforms.
            TrafficStats.setThreadStatsTag(TAG_FETCH)
        }
        return runCatching {
            val conn = if (socksPort != null) {
                val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", socksPort))
                java.net.URL(url).openConnection(proxy) as HttpURLConnection
            } else {
                java.net.URL(url).openConnection() as HttpURLConnection
            }
            conn.apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "aethergui/1.0")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            body
        }.getOrNull()
    }

    suspend fun fetch(socksPort: Int?, timeoutMs: Int = 12000): IpInfo? = withContext(Dispatchers.IO) {
        readText(TRACE_URL, socksPort, timeoutMs)?.let { parse(it) }
    }

    /** Bare-IP fallback: ipify answers with nothing but the address. */
    private suspend fun fetchIpify(socksPort: Int?, timeoutMs: Int = 8000): IpInfo? = withContext(Dispatchers.IO) {
        val body = readText(IPIFY_URL, socksPort, timeoutMs) ?: return@withContext null
        val ip = body.trim()
        if (ip.isNotEmpty() && ip.length <= 45 && !ip.contains(' ')) IpInfo(ip = ip) else null
    }

    /** IP + country fallback: ipinfo answers as a small JSON object. */
    private suspend fun fetchIpinfo(socksPort: Int?, timeoutMs: Int = 8000): IpInfo? = withContext(Dispatchers.IO) {
        val body = readText(IPINFO_URL, socksPort, timeoutMs) ?: return@withContext null
        val ip = Regex("\"ip\"\\s*:\\s*\"([^\"]+)\"").find(body)?.groupValues?.get(1).orEmpty()
        val country = Regex("\"country\"\\s*:\\s*\"([^\"]+)\"").find(body)?.groupValues?.get(1).orEmpty()
        if (ip.isNotEmpty()) IpInfo(ip = ip, loc = country) else null
    }

    /**
     * The provider ladder, v1.0.19: trace -> ipify -> ipinfo. The first
     * answer wins and the next provider only fills the fields still
     * missing, so the home card shows the real exit even when one provider
     * is blocked on the person's line. [timeoutMs] is the whole ladder's
     * budget, shared across providers: a caller that budgeted five
     * seconds must not block for three providers' timeouts in a row,
     * which is exactly how probe deadlines used to overrun.
     */
    suspend fun fetchAny(socksPort: Int, timeoutMs: Int = 12000): IpInfo? {
        val deadline = System.currentTimeMillis() + timeoutMs
        fun remaining(): Int =
            (deadline - System.currentTimeMillis()).toInt()
        if (remaining() < 500) return null
        val first = fetch(socksPort, remaining())
            ?: if (remaining() >= 500) fetchIpify(socksPort, remaining()) else null
        var info = first ?: return if (remaining() >= 500) {
            fetchIpinfo(socksPort, remaining())
        } else {
            null
        }
        if (info.loc.isBlank() && remaining() >= 500) {
            fetchIpinfo(socksPort, remaining())?.let { fallback ->
                info = info.copy(loc = fallback.loc.ifBlank { info.loc })
            }
        }
        return info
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
            fetchAny(socksPort)?.let { return it }
            delay(2000L * (i + 1))
        }
        return null
    }

    /**
     * The same probe WITHOUT the proxy. The app is excluded from its own VPN
     * (the core must reach the real network), so this reports the device's
     * real address even while connected - the reference the leak check on the
     * home screen compares the tunneled address against. v1.0.19: the same
     * provider ladder backs it up when the trace host alone refuses.
     */
    suspend fun fetchDirect(timeoutMs: Int = 8000): IpInfo? {
        // Fail closed: the direct reference probe exists only to
        // compare against a LIVE tunnel exit (and only under the
        // ipLookup opt-in its callers check). With the tunnel down
        // there is nothing to compare, so the real IP is never sent
        // to an IP-echo service just for display.
        if (ConnectionManager.state.value != ConnectionState.CONNECTED) return null
        return withContext(Dispatchers.IO) {
            fetch(null, timeoutMs) ?: fetchIpify(null, timeoutMs)
        }
    }

    private const val TAG_FETCH = 0xA37E
}
