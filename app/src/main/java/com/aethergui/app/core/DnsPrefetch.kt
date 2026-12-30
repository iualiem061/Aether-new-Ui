package com.aethergui.app.core

import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Idea 5, the prefetch half: warm Xray's in-tunnel DNS cache (and its
 * DoH connection) for the names apps ask for first, so the first real
 * lookup after connect is a cache hit instead of a full DoH round
 * trip through a slow public exit.
 *
 * How it stays leak-free, by construction:
 *  - the ONLY socket opened is to 127.0.0.1:<socksPort>, the app's own
 *    SOCKS inbound. There is no direct-DNS code path to fall back to:
 *    if the proxy is dead, prefetch simply fails and nothing resolves
 *    outside the tunnel (fail-closed);
 *  - the SOCKS CONNECT target is 1.1.1.1:53, and the Xray routing
 *    rules send every socks-in flow to port 53 to the dns outbound,
 *    which answers from the internal resolver - the same cache and
 *    the same DoH-over-proxy path real app DNS uses. Warming anything
 *    else would warm a cache nobody reads;
 *  - the domain list is a fixed, generic set of high-frequency names.
 *    The app never observes which domains the person actually looks
 *    up (sniffing is deliberately off), so nothing user-derived is
 *    queried or stored; the exit resolver sees the same list for
 *    every install.
 *
 * A records only, matching the resolver's UseIPv4 queryStrategy.
 * Bounded: [CONCURRENCY] parallel queries, each with connect+read
 * timeouts, so a dead exit costs a few seconds in the background and
 * never blocks connect or disconnect.
 */
object DnsPrefetch {

    /** Generic high-frequency names, roughly in first-lookup order. */
    val DOMAINS: List<String> = listOf(
        "api.telegram.org",
        "web.telegram.org",
        "www.google.com",
        "www.youtube.com",
        "i.ytimg.com",
        "www.instagram.com",
        "graph.facebook.com",
        "web.whatsapp.com",
        "github.com",
        "api.github.com",
        "en.wikipedia.org",
        "www.cloudflare.com",
        "www.microsoft.com",
        "www.apple.com",
        "fonts.googleapis.com",
        "lh3.googleusercontent.com",
    )

    private const val CONCURRENCY = 4
    private const val DEFAULT_TIMEOUT_MS = 4_000

    /**
     * Prefetches [domains] through the SOCKS inbound at [socksPort].
     * Returns how many names the internal resolver answered. Blocking;
     * call from IO. Never throws.
     */
    fun prefetch(
        socksPort: Int,
        domains: List<String> = DOMAINS,
        timeoutMs: Int = DEFAULT_TIMEOUT_MS,
    ): Int {
        if (socksPort !in 1..65535 || domains.isEmpty()) return 0
        val pool = Executors.newFixedThreadPool(minOf(CONCURRENCY, domains.size)) { r ->
            Thread(r, "dns-prefetch").apply { isDaemon = true }
        }
        return try {
            val futures = domains.map { domain ->
                pool.submit(Callable { queryViaSocks(socksPort, domain, timeoutMs) })
            }
            // Whole-batch deadline: a hung query must not hold the
            // refresh loop (or a disconnect join) hostage.
            val deadlineMs = System.currentTimeMillis() + timeoutMs * 3L
            futures.count { future ->
                val left = deadlineMs - System.currentTimeMillis()
                left > 0 && runCatching {
                    future.get(left, TimeUnit.MILLISECONDS)
                }.getOrDefault(false)
            }
        } catch (_: Throwable) {
            0
        } finally {
            pool.shutdownNow()
        }
    }

    /** One DNS-over-TCP query tunnelled through the SOCKS inbound. */
    internal fun queryViaSocks(socksPort: Int, domain: String, timeoutMs: Int): Boolean =
        runCatching {
            Socket().use { socket ->
                socket.tcpNoDelay = true
                // Loopback only - the fail-closed half of the design.
                socket.connect(InetSocketAddress("127.0.0.1", socksPort), timeoutMs)
                val local = socket.localSocketAddress
                val remote = socket.remoteSocketAddress
                if (local != null && local == remote) return@runCatching false
                socket.soTimeout = timeoutMs
                val out = socket.getOutputStream()
                val input = socket.getInputStream()
                // Greeting: SOCKS5, one method, no auth.
                out.write(byteArrayOf(0x05, 0x01, 0x00))
                out.flush()
                val greeting = readExactly(input, 2) ?: return@runCatching false
                if ((greeting[0].toInt() and 0xFF) != 0x05 ||
                    (greeting[1].toInt() and 0xFF) != 0x00
                ) {
                    return@runCatching false
                }
                // CONNECT 1.1.1.1:53 - port 53 is what the routing
                // rules hijack into the dns outbound; the address is
                // the resolver the TUN already advertises.
                out.write(
                    byteArrayOf(
                        0x05, 0x01, 0x00, 0x01,
                        1, 1, 1, 1,
                        0x00, 53,
                    ),
                )
                out.flush()
                if (!readSocksConnectReply(input)) return@runCatching false
                val txid = Random.nextInt(0x10000)
                val query = buildDnsQuery(domain, txid)
                // DNS-over-TCP framing: two-byte length, then the query.
                out.write(byteArrayOf((query.size shr 8).toByte(), query.size.toByte()))
                out.write(query)
                out.flush()
                val lenBytes = readExactly(input, 2) ?: return@runCatching false
                val length = ((lenBytes[0].toInt() and 0xFF) shl 8) or
                    (lenBytes[1].toInt() and 0xFF)
                if (length !in 12..4096) return@runCatching false
                val response = readExactly(input, length) ?: return@runCatching false
                isValidResponse(response, txid)
            }
        }.getOrDefault(false)

    /** SOCKS5 CONNECT reply: VER REP RSV ATYP BND.ADDR BND.PORT. */
    private fun readSocksConnectReply(input: InputStream): Boolean {
        val head = readExactly(input, 4) ?: return false
        if ((head[0].toInt() and 0xFF) != 0x05 || (head[1].toInt() and 0xFF) != 0x00) {
            return false
        }
        val addrLen = when (head[3].toInt() and 0xFF) {
            0x01 -> 4
            0x03 -> {
                val len = readExactly(input, 1) ?: return false
                len[0].toInt() and 0xFF
            }
            0x04 -> 16
            else -> return false
        }
        return readExactly(input, addrLen + 2) != null
    }

    private fun readExactly(input: InputStream, count: Int): ByteArray? {
        val buf = ByteArray(count)
        var got = 0
        while (got < count) {
            val n = input.read(buf, got, count - got)
            if (n < 0) return null
            got += n
        }
        return buf
    }

    /** A-record query with recursion desired. Pure, for tests. */
    internal fun buildDnsQuery(domain: String, txid: Int): ByteArray {
        val labels = domain.trim().trimEnd('.').split('.')
            .filter { it.isNotEmpty() }
        val body = mutableListOf<Byte>()
        labels.forEach { label ->
            val bytes = label.toByteArray(Charsets.US_ASCII)
            body += bytes.size.coerceAtMost(63).toByte()
            bytes.take(63).forEach { body += it }
        }
        body += 0 // root label
        body += 0; body += 1 // QTYPE A
        body += 0; body += 1 // QCLASS IN
        val header = byteArrayOf(
            (txid shr 8).toByte(), txid.toByte(),
            0x01, 0x00, // RD
            0x00, 0x01, // QDCOUNT
            0x00, 0x00, // ANCOUNT
            0x00, 0x00, // NSCOUNT
            0x00, 0x00, // ARCOUNT
        )
        return header + body.toByteArray()
    }

    /**
     * A real answer to OUR query: matching txid, response bit set,
     * rcode 0, at least one answer record. Anything else did not warm
     * the cache and must not be counted as success.
     */
    internal fun isValidResponse(response: ByteArray, txid: Int): Boolean {
        if (response.size < 12) return false
        val id = ((response[0].toInt() and 0xFF) shl 8) or (response[1].toInt() and 0xFF)
        if (id != txid) return false
        val flags = ((response[2].toInt() and 0xFF) shl 8) or (response[3].toInt() and 0xFF)
        if (flags and 0x8000 == 0) return false // not a response
        if (flags and 0x000F != 0) return false // rcode != NOERROR
        val answers = ((response[6].toInt() and 0xFF) shl 8) or
            (response[7].toInt() and 0xFF)
        return answers > 0
    }
}
