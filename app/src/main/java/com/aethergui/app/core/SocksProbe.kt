package com.aethergui.app.core

import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Honest SOCKS5 readiness probe, from PattNG's SocksAnswers and AetherST's
 * probeCoreSocks5.
 *
 * A bare TCP connect to 127.0.0.1:<port> is NOT proof the core is serving:
 * where nothing listens inside the ephemeral range, the kernel can hand the
 * dialer the very port it dials as its source port - the connection loops
 * back to itself and "succeeds" (PattNG calls this a self-connect). The old
 * proxyOpen() fell for exactly that and declared the tunnel READY while the
 * core was still scanning, so traffic blackholed behind a dead listener.
 *
 * The greeting exchange is the honest check: SOCKS5 servers answer the
 * 05 01 00 method negotiation with 05 00 ("no auth accepted"). Anything else
 * - short read, wrong version, no reply inside the timeout, or a socket
 * that merely talks to itself - means "not serving yet".
 */
object SocksProbe {

    /**
     * True only when the SOCKS5 listener at [port] answers a real greeting
     * with an acceptable method. Bounded by [timeoutMs] for connect AND read.
     */
    fun answers(port: Int, timeoutMs: Int = 900): Boolean = runCatching {
        Socket().use { s ->
            s.tcpNoDelay = true
            s.connect(InetSocketAddress("127.0.0.1", port), timeoutMs)
            // Self-connect rule: local and remote endpoints identical means
            // the kernel handed the dialed port out as the source port and
            // nothing actually listens there.
            val local = s.localSocketAddress
            val remote = s.remoteSocketAddress
            if (local != null && remote != null && local == remote) return@runCatching false
            s.soTimeout = timeoutMs
            s.getOutputStream().apply {
                // Greeting: version 5, one method, "no authentication".
                write(byteArrayOf(0x05, 0x01, 0x00))
                flush()
            }
            val input: InputStream = s.getInputStream()
            val reply = ByteArray(2)
            var got = 0
            while (got < 2) {
                val n = input.read(reply, got, 2 - got)
                if (n < 0) break
                got += n
            }
            // Version must be 5 and the accepted method must be 0x00
            // ("no auth"); 0xFF means "none of your methods" - a listener,
            // but not one this app can talk to.
            got == 2 &&
                (reply[0].toInt() and 0xFF) == 0x05 &&
                (reply[1].toInt() and 0xFF) == 0x00
        }
    }.getOrDefault(false)

    /**
     * v1.0.22, the "real ping" fix: the honest round trip of the TUNNEL
     * itself - one SOCKS5 CONNECT to a fast IP-literal target through the
     * local proxy, measured from the first byte of the greeting to the
     * connect verdict. No DNS (the address is literal), no TLS, no HTTP
     * body - the number is the proxy round trip plus the remote TCP
     * handshake, the same thing every client calls a "TCP ping". The old
     * readout timed a full Cloudflare trace (DNS + TCP + TLS + HTTP) and
     * read 1-4 SECONDS, which is a page load, not a ping.
     *
     * Null when the proxy does not complete the CONNECT in [timeoutMs].
     */
    fun connectRttMs(port: Int, timeoutMs: Int = 4_000): Long? =
        // CONNECT 1.1.1.1:80 - an IP literal, so the proxy never resolves
        // anything and the verdict is pure tunnel round trip.
        connectThrough(port, byteArrayOf(0x01, 1, 1, 1, 1), 80, timeoutMs)

    /**
     * Traffic proof for the Xray family: a real SOCKS5 CONNECT through the
     * local listener to 1.1.1.1:443. The greeting alone ([answers]) only
     * proves Xray's inbound is listening - with a dead server, wrong
     * credentials or a blocked outbound it still answers while every real
     * request blackholes, which used to read as CONNECTED. A successful
     * CONNECT reply means the outbound actually dialed the target.
     *
     * The domain form is the fallback for exits that cannot reach the
     * 1.1.1.1 literal itself: resolving www.cloudflare.com happens at the
     * proxy, so this still proves end-to-end traffic, never local DNS.
     */
    fun trafficVerified(port: Int, timeoutMs: Int = 6_000): Boolean =
        trafficVerifiedMs(port, timeoutMs) != null

    /** Same proof as [trafficVerified], returning the round-trip ms so the
     *  health monitor can show a latency that rests on real bytes, not on
     *  a no-handshake CONNECT reply. */
    fun trafficVerifiedMs(port: Int, timeoutMs: Int = 6_000): Long? {
        val start = System.nanoTime()
        // A SOCKS CONNECT success is NOT traffic proof for Shadowsocks
        // (and other no-handshake outbounds): Xray answers success as
        // soon as it writes the SS header to the server, even when the
        // server/password is dead and no byte ever returns. That is
        // exactly the reported "connected, nothing loads" with only a
        // udp DNS line in the log. Require real HTTP response bytes
        // back through the tunnel before CONNECTED is claimed.
        val host = "www.cloudflare.com".toByteArray(Charsets.US_ASCII)
        val domain = byteArrayOf(0x03, host.size.toByte()) + host
        if (httpThrough(port, domain, "www.cloudflare.com", timeoutMs)) {
            return (System.nanoTime() - start) / 1_000_000
        }
        if (httpThrough(port, byteArrayOf(0x01, 1, 1, 1, 1), "one.one.one.one", timeoutMs)) {
            return (System.nanoTime() - start) / 1_000_000
        }
        return null
    }

    /** SOCKS CONNECT to [hostHeader]:80, then an HTTP HEAD; true only
     *  when an HTTP status line actually returns through the tunnel. */
    private fun httpThrough(
        port: Int,
        address: ByteArray,
        hostHeader: String,
        timeoutMs: Int,
    ): Boolean = runCatching {
        Socket().use { s ->
            s.tcpNoDelay = true
            s.connect(InetSocketAddress("127.0.0.1", port), 1_500)
            val local = s.localSocketAddress
            val remote = s.remoteSocketAddress
            if (local != null && remote != null && local == remote) return@runCatching false
            s.soTimeout = timeoutMs
            val out = s.getOutputStream()
            val input: InputStream = s.getInputStream()
            out.write(byteArrayOf(0x05, 0x01, 0x00)); out.flush()
            val greet = ByteArray(2)
            if (!readFully(input, greet)) return@runCatching false
            if (greet[0] != 0x05.toByte() || greet[1] != 0x00.toByte()) return@runCatching false
            out.write(byteArrayOf(0x05, 0x01, 0x00) + address + byteArrayOf(0, 80)); out.flush()
            val head = ByteArray(4)
            if (!readFully(input, head)) return@runCatching false
            if (head[1] != 0x00.toByte()) return@runCatching false
            when (head[3].toInt() and 0xFF) {
                0x01 -> if (!readFully(input, ByteArray(6))) return@runCatching false
                0x03 -> {
                    val len = ByteArray(1)
                    if (!readFully(input, len)) return@runCatching false
                    if (!readFully(input, ByteArray((len[0].toInt() and 0xFF) + 2))) return@runCatching false
                }
                0x04 -> if (!readFully(input, ByteArray(18))) return@runCatching false
                else -> return@runCatching false
            }
            out.write(
                ("HEAD /cdn-cgi/trace HTTP/1.1\r\nHost: $hostHeader\r\n" +
                    "User-Agent: Aether\r\nConnection: close\r\n\r\n")
                    .toByteArray(Charsets.US_ASCII),
            )
            out.flush()
            val buf = ByteArray(64)
            var got = 0
            while (got < 5) {
                val n = input.read(buf, got, buf.size - got)
                if (n < 0) break
                got += n
            }
            got >= 5 && String(buf, 0, got, Charsets.US_ASCII).startsWith("HTTP/")
        }
    }.getOrDefault(false)

    /**
     * One SOCKS5 CONNECT to [address] (ATYP byte + address bytes) at
     * [targetPort] through the listener on [port]; round-trip ms, or null
     * when the greeting/CONNECT does not complete inside [timeoutMs].
     */
    private fun connectThrough(
        port: Int,
        address: ByteArray,
        targetPort: Int,
        timeoutMs: Int,
    ): Long? = runCatching {
        Socket().use { s ->
            s.tcpNoDelay = true
            s.connect(InetSocketAddress("127.0.0.1", port), 1_500)
            val local = s.localSocketAddress
            val remote = s.remoteSocketAddress
            if (local != null && remote != null && local == remote) return@runCatching null
            s.soTimeout = timeoutMs
            val out = s.getOutputStream()
            val input: InputStream = s.getInputStream()
            val t0 = System.nanoTime()
            // Greeting: ver 5, one method, no auth.
            out.write(byteArrayOf(0x05, 0x01, 0x00))
            out.flush()
            val greet = ByteArray(2)
            if (!readFully(input, greet)) return@runCatching null
            if (greet[0] != 0x05.toByte() || greet[1] != 0x00.toByte()) return@runCatching null
            out.write(
                byteArrayOf(0x05, 0x01, 0x00) + address +
                    byteArrayOf((targetPort shr 8).toByte(), targetPort.toByte()),
            )
            out.flush()
            val head = ByteArray(4)
            if (!readFully(input, head)) return@runCatching null
            if (head[1] != 0x00.toByte()) return@runCatching null // succeeded?
            // Drain the bound address: ATYP + addr + port.
            when (head[3].toInt() and 0xFF) {
                0x01 -> { if (!readFully(input, ByteArray(4 + 2))) return@runCatching null }
                0x03 -> {
                    val len = ByteArray(1)
                    if (!readFully(input, len)) return@runCatching null
                    val n = (len[0].toInt() and 0xFF) + 2
                    if (!readFully(input, ByteArray(n))) return@runCatching null
                }
                0x04 -> { if (!readFully(input, ByteArray(16 + 2))) return@runCatching null }
                else -> return@runCatching null
            }
            (System.nanoTime() - t0) / 1_000_000
        }
    }.getOrNull()

    /** Blocking exact read; false when the stream ends or the timeout hits. */
    private fun readFully(input: InputStream, into: ByteArray): Boolean {
        var got = 0
        while (got < into.size) {
            val n = input.read(into, got, into.size - got)
            if (n < 0) return false
            got += n
        }
        return true
    }
}
