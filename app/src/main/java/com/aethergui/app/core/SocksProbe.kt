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
}
