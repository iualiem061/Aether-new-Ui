package com.aethergui.app.core

import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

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
    /**
     * Proof cache keyed by CONFIG IDENTITY + port, never port alone:
     * every config shares the same SOCKS port, so a port-only cache
     * let config A's traffic proof declare config B connected for up
     * to 8 s (30 s for app-level) after a switch - exactly the fake
     * "connected, nothing loads" shape. [bindIdentity] is called by
     * Engines on every start/stop; a different identity misses.
     */
    internal class ProofCache {
        @Volatile var identity: String = ""
        @Volatile private var port: Int = -1
        @Volatile private var ok: Boolean = false
        @Volatile private var atMs: Long = 0L

        fun bind(newIdentity: String) {
            if (newIdentity != identity) {
                identity = newIdentity
                port = -1
                ok = false
                atMs = 0L
            }
        }

        /** Cached verdict for [port] under the bound identity, or
         *  null when there is no fresh verdict for THIS config. */
        fun cached(port: Int, nowMs: Long, okTtlMs: Long, failTtlMs: Long): Boolean? {
            if (identity.isEmpty() || port != this.port) return null
            val age = nowMs - atMs
            return when {
                ok && age < okTtlMs -> true
                !ok && age < failTtlMs -> false
                else -> null
            }
        }

        fun record(port: Int, ok: Boolean, nowMs: Long) {
            this.port = port
            this.ok = ok
            this.atMs = nowMs
        }
    }

    internal val trafficProof = ProofCache()
    internal val appProof = ProofCache()

    /** Engines binds the running config's identity ("" on stop). */
    fun bindIdentity(identity: String) {
        trafficProof.bind(identity)
        appProof.bind(identity)
    }

    /**
     * PROOF, as a boolean and nothing else: real bytes (HTTP status
     * line or TLS ServerHello) came back through the tunnel. This is
     * deliberately separate from [tunnelRttMs], the latency number -
     * the old combined probe reported the proof race's elapsed time
     * as "latency", which measured whichever of three parallel shapes
     * happened to win, not the tunnel's round trip.
     */
    fun trafficVerified(port: Int, timeoutMs: Int = 4_000): Boolean {
        // Gate loops poll ~1x/s; a just-proven tunnel must not pay a
        // fresh multi-second probe on every poll (v1.2.9 regression:
        // CONNECTING long after gool was ready). Success cached 8 s,
        // for this config identity only.
        trafficProof.cached(port, System.currentTimeMillis(), 8_000L, 0L)
            ?.let { return it }
        val ok = trafficProofRace(port, timeoutMs)
        if (ok) trafficProof.record(port, true, System.currentTimeMillis())
        return ok
    }

    /** Race [tasks] in parallel; true on first success, bounded wait. */
    internal fun raceAny(timeoutMs: Int, tasks: List<() -> Boolean>): Boolean {
        if (tasks.isEmpty()) return false
        val pool = Executors.newFixedThreadPool(tasks.size) { r ->
            Thread(r, "socks-probe").apply { isDaemon = true }
        }
        return try {
            val futures = tasks.map { pool.submit(Callable { runCatching(it).getOrDefault(false) }) }
            val deadline = System.nanoTime() + timeoutMs.coerceAtLeast(1) * 1_000_000L
            var pending = futures.toMutableList()
            while (pending.isNotEmpty()) {
                val left = remainingMs(deadline, System.nanoTime())
                if (left <= 0) break
                val done = pending.filter { it.isDone }
                if (done.any { runCatching { it.get() }.getOrDefault(false) }) return true
                pending.removeAll(done)
                if (pending.isNotEmpty()) Thread.sleep(minOf(25L, left.toLong()))
            }
            false
        } finally { pool.shutdownNow() }
    }

    /** The proof race behind [trafficVerified]: boolean only. */
    /** Remaining budget of an overall probe deadline, ms; <=0 = expired.
     *  Pure arithmetic so the deadline logic is unit-testable without a
     *  socket: every attempt of one verification shares ONE deadline
     *  instead of each attempt quietly getting a fresh full timeout
     *  (two 6 s attempts used to stretch a "6 s" gate to 12 s+). */
    internal fun remainingMs(deadlineNanos: Long, nowNanos: Long): Int =
        ((deadlineNanos - nowNanos) / 1_000_000L).coerceIn(-1L, Int.MAX_VALUE.toLong()).toInt()

    private fun trafficProofRace(port: Int, timeoutMs: Int): Boolean {
        // Parallel lightweight proof (was serial domain->IP->TLS, up to
        // the full budget each gate poll): all three real-bytes shapes
        // race, first answer wins. Still honest: HTTP status line or
        // TLS ServerHello bytes must return through the tunnel.
        val host = "www.cloudflare.com".toByteArray(Charsets.US_ASCII)
        val domain = byteArrayOf(0x03, host.size.toByte()) + host
        val budget = timeoutMs.coerceAtLeast(800)
        return raceAny(budget, listOf(
            { httpThrough(port, domain, "www.cloudflare.com", budget) },
            { httpThrough(port, byteArrayOf(0x01, 1, 1, 1, 1), "one.one.one.one", budget) },
            { tlsThrough(port, domain, "www.cloudflare.com", budget) },
        ))
    }

    /**
     * The tunnel's round-trip delay, measured on its own: one warm-up
     * TLS hello through the tunnel (excluded - it absorbs exit-side
     * DNS for the domain form), then three measured hellos, median
     * reported ([DelayMeasure]). Each sample times ONLY the hello:
     * ClientHello write to first ServerHello/alert byte, after the
     * SOCKS CONNECT is already established, so the number is one
     * tunnel round trip to the target, not local proxy setup and not
     * a proof race. Sequential, never parallel - parallel samples
     * would contend and inflate each other.
     *
     * Null when no measured hello answered; callers must clear any
     * previous latency on null rather than keep showing it as current.
     * Proof that the tunnel carries traffic at all is the separate
     * boolean [trafficVerified].
     */
    fun tunnelRttMs(port: Int, timeoutMs: Int = 2_000): Long? {
        val host = "www.cloudflare.com".toByteArray(Charsets.US_ASCII)
        val domain = byteArrayOf(0x03, host.size.toByte()) + host
        return DelayMeasure.sampleMedianMs {
            tlsHelloNs(port, domain, "www.cloudflare.com", timeoutMs)
        }
    }

    /** SOCKS CONNECT to [sni]:443, then a minimal TLS ClientHello;
     *  true only when a TLS handshake record (0x16) returns. */
    private fun tlsThrough(
        port: Int,
        address: ByteArray,
        sni: String,
        timeoutMs: Int,
    ): Boolean = tlsHelloNs(port, address, sni, timeoutMs) != null

    /**
     * One TLS hello through the tunnel. The CONNECT setup is untimed;
     * the clock runs from ClientHello write to the first reply byte.
     * Duration ns, or null when no TLS record answers in [timeoutMs].
     */
    private fun tlsHelloNs(
        port: Int,
        address: ByteArray,
        sni: String,
        timeoutMs: Int,
    ): Long? = runCatching {
        Socket().use { s ->
            s.tcpNoDelay = true
            s.connect(InetSocketAddress("127.0.0.1", port), minOf(1_500, timeoutMs))
            val local = s.localSocketAddress
            val remote = s.remoteSocketAddress
            if (local != null && remote != null && local == remote) return@runCatching null
            s.soTimeout = timeoutMs
            val out = s.getOutputStream()
            val input: InputStream = s.getInputStream()
            out.write(byteArrayOf(0x05, 0x01, 0x00)); out.flush()
            val greet = ByteArray(2)
            if (!readFully(input, greet)) return@runCatching null
            if (greet[0] != 0x05.toByte() || greet[1] != 0x00.toByte()) return@runCatching null
            out.write(byteArrayOf(0x05, 0x01, 0x00) + address + byteArrayOf(0x01, 0xBB.toByte())); out.flush()
            val head = ByteArray(4)
            if (!readFully(input, head)) return@runCatching null
            if (head[1] != 0x00.toByte()) return@runCatching null
            when (head[3].toInt() and 0xFF) {
                0x01 -> if (!readFully(input, ByteArray(6))) return@runCatching null
                0x03 -> {
                    val len = ByteArray(1)
                    if (!readFully(input, len)) return@runCatching null
                    if (!readFully(input, ByteArray((len[0].toInt() and 0xFF) + 2))) return@runCatching null
                }
                0x04 -> if (!readFully(input, ByteArray(18))) return@runCatching null
                else -> return@runCatching null
            }
            val t0 = System.nanoTime()
            out.write(clientHello(sni)); out.flush()
            val first = input.read()
            // 0x16 = TLS handshake record (ServerHello); 0x15 = alert,
            // which still proves real TLS bytes crossed the tunnel.
            if (first == 0x16 || first == 0x15) System.nanoTime() - t0 else null
        }
    }.getOrNull()

    /** Minimal TLS 1.2 ClientHello with SNI - enough for any server to
     *  answer with a ServerHello; no session is ever established. */
    internal fun clientHello(sni: String): ByteArray {
        val host = sni.toByteArray(Charsets.US_ASCII)
        val serverName = byteArrayOf(0x00) +
            byteArrayOf(((host.size + 3) shr 8).toByte(), (host.size + 3).toByte()) +
            byteArrayOf(0x00, (host.size shr 8).toByte(), host.size.toByte()) + host
        val extensions = byteArrayOf(0x00, 0x00) +
            byteArrayOf((serverName.size shr 8).toByte(), serverName.size.toByte()) + serverName
        val body = byteArrayOf(0x03, 0x03) + ByteArray(32) { 0x2A } +
            byteArrayOf(0x00) + // session id: empty
            byteArrayOf(0x00, 0x02, 0x13.toByte(), 0x01) + // TLS_AES_128_GCM_SHA256
            byteArrayOf(0x01, 0x00) + // null compression
            byteArrayOf((extensions.size shr 8).toByte(), extensions.size.toByte()) + extensions
        val handshake = byteArrayOf(0x01) +
            byteArrayOf((body.size shr 16).toByte(), (body.size shr 8).toByte(), body.size.toByte()) + body
        return byteArrayOf(0x16, 0x03, 0x01) +
            byteArrayOf((handshake.size shr 8).toByte(), handshake.size.toByte()) + handshake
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
            s.connect(InetSocketAddress("127.0.0.1", port), minOf(1_500, timeoutMs))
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
     * [targetPort] through the listener on [port]; round-trip ns, or
     * null when the greeting/CONNECT does not complete in [timeoutMs].
     */
    private fun connectThroughNs(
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
            System.nanoTime() - t0
        }
    }.getOrNull()

    private fun connectThrough(
        port: Int,
        address: ByteArray,
        targetPort: Int,
        timeoutMs: Int,
    ): Long? = connectThroughNs(port, address, targetPort, timeoutMs)
        ?.let { DelayMeasure.medianMsFromNanos(listOf(it)) }

    /**
     * SOCKS CONNECT round-trip to [host]:[targetPort] through the
     * listener on [socksPort], domain form (DNS resolves at the
     * exit). The batch config tester uses this while the tunnel is
     * up so endpoint dials never leak the real IP / local DNS.
     * Null when the CONNECT does not complete inside [timeoutMs].
     */
    fun connectRttTo(host: String, targetPort: Int, socksPort: Int, timeoutMs: Int = 2_500): Long? =
        connectRttToNs(host, targetPort, socksPort, timeoutMs)
            ?.let { DelayMeasure.medianMsFromNanos(listOf(it)) }

    /** [connectRttTo] in nanoseconds, for [DelayMeasure] sampling. */
    fun connectRttToNs(host: String, targetPort: Int, socksPort: Int, timeoutMs: Int = 2_500): Long? {
        val trimmed = host.trim().removeSurrounding("[", "]")
        val hostBytes = trimmed.toByteArray(Charsets.US_ASCII)
        if (hostBytes.isEmpty() || hostBytes.size > 255) return null
        // IP literals keep their literal form; names ride as domain so
        // DNS resolves at the exit. The literal check must NEVER call
        // InetAddress.getByName on a name - that resolves locally and
        // leaks the lookup the tunnel route exists to prevent.
        val literal = ipLiteralBytes(trimmed)
        val address = when (literal?.size) {
            4 -> byteArrayOf(0x01) + literal
            16 -> byteArrayOf(0x04) + literal
            else -> byteArrayOf(0x03, hostBytes.size.toByte()) + hostBytes
        }
        return connectThroughNs(socksPort, address, targetPort, timeoutMs)
    }


    /** Address bytes when [host] is an IPv4/IPv6 literal, else null.
     *  Pure parsing - no DNS is ever consulted. */
    internal fun ipLiteralBytes(host: String): ByteArray? {
        val v4 = host.split('.')
        if (v4.size == 4 && v4.all { part ->
                part.isNotEmpty() && part.length <= 3 &&
                    part.all { it.isDigit() } &&
                    (part.length == 1 || part[0] != '0') &&
                    part.toInt() <= 255
            }
        ) {
            return ByteArray(4) { v4[it].toInt().toByte() }
        }
        if (':' in host) {
            // IPv6 literal: getByName on a literal parses, never resolves.
            return runCatching {
                java.net.InetAddress.getByName(host).address
                    .takeIf { it.size == 16 }
            }.getOrNull()
        }
        return null
    }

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
    // ------------------------------------------------ app-level proof --

    /**
     * App-level proof, beyond the Cloudflare HTTP proof above: the two
     * paths real apps actually die on while "connected, low ping" -
     *
     *  1. UDP/DNS: a SOCKS5 UDP ASSOCIATE relay carrying a real DNS
     *     query to 1.1.1.1:53 (the exact shape tun2socks hands the
     *     core for every app lookup; Xray's dns-out answers it). If
     *     UDP relaying is dead, name resolution inside apps is dead.
     *  2. Telegram DC TCP: a SOCKS CONNECT to a Telegram datacenter
     *     address on 443. Many free exits pass web traffic but block
     *     or blackhole the DC ranges, which read exactly as the
     *     reported "connected but Telegram loads nothing". Two DCs
     *     are tried; either answering counts.
     *
     * Both must pass. Success is cached briefly so the 1 s gate loop
     * and the health monitor do not re-probe on every tick; failure
     * is cached only a few seconds so a recovering line is rechecked.
     */
    fun appLevelVerified(port: Int, timeoutMs: Int = 3_000): Boolean {
        appProof.cached(port, System.currentTimeMillis(), 30_000L, 3_000L)
            ?.let { return it }
        // UDP/DNS and Telegram DC in PARALLEL (was serial, doubling
        // connect latency); advisory only - never a CONNECTED gate.
        val budget = timeoutMs.coerceAtLeast(700)
        val results = java.util.concurrent.ConcurrentLinkedQueue<Boolean>()
        val ok = raceAny(budget, listOf(
            { udpDnsVerified(port, budget).also { results.add(it) } },
            { telegramDcVerified(port, budget).also { results.add(it) } },
        )) && results.count { it } >= 2
        appProof.record(port, ok, System.currentTimeMillis())
        return ok
    }

    /** SOCKS CONNECT to a Telegram DC (443); either DC answering counts. */
    fun telegramDcVerified(port: Int, timeoutMs: Int = 4_000): Boolean {
        // DC2 (149.154.167.50) then DC4 (91.108.56.100): the ranges
        // Telegram clients dial first for most accounts.
        val dcs = listOf(
            byteArrayOf(0x01, 149.toByte(), 154.toByte(), 167.toByte(), 50),
            byteArrayOf(0x01, 91, 108, 56, 100),
        )
        val budget = timeoutMs.coerceAtLeast(700)
        return raceAny(budget, dcs.map { dc -> { connectThrough(port, dc, 443, budget) != null } })
    }

    /**
     * One DNS A query for telegram.org relayed over SOCKS5 UDP to
     * 1.1.1.1:53; true only when a matching DNS response returns.
     */
    fun udpDnsVerified(port: Int, timeoutMs: Int = 3_500): Boolean = runCatching {
        Socket().use { control ->
            control.tcpNoDelay = true
            control.connect(InetSocketAddress("127.0.0.1", port), minOf(1_500, timeoutMs))
            val local = control.localSocketAddress
            val remote = control.remoteSocketAddress
            if (local != null && remote != null && local == remote) return@runCatching false
            control.soTimeout = timeoutMs
            val out = control.getOutputStream()
            val input = control.getInputStream()
            out.write(byteArrayOf(0x05, 0x01, 0x00)); out.flush()
            val greet = ByteArray(2)
            if (!readFully(input, greet)) return@runCatching false
            if (greet[0] != 0x05.toByte() || greet[1] != 0x00.toByte()) return@runCatching false
            // UDP ASSOCIATE with a wildcard bind request.
            out.write(byteArrayOf(0x05, 0x03, 0x00, 0x01, 0, 0, 0, 0, 0, 0)); out.flush()
            val head = ByteArray(4)
            if (!readFully(input, head)) return@runCatching false
            if (head[1] != 0x00.toByte()) return@runCatching false
            val relay: InetSocketAddress = when (head[3].toInt() and 0xFF) {
                0x01 -> {
                    val rest = ByteArray(6)
                    if (!readFully(input, rest)) return@runCatching false
                    val ip = InetAddress.getByAddress(rest.copyOfRange(0, 4))
                    val relayPort = ((rest[4].toInt() and 0xFF) shl 8) or (rest[5].toInt() and 0xFF)
                    // 0.0.0.0 means "same host as the control connection".
                    if (ip.isAnyLocalAddress) InetSocketAddress("127.0.0.1", relayPort)
                    else InetSocketAddress(ip, relayPort)
                }
                else -> return@runCatching false
            }
            DatagramSocket().use { udp ->
                udp.soTimeout = timeoutMs
                val query = dnsQuery(id = 0xA37E, name = "telegram.org")
                // SOCKS UDP header: RSV(2) FRAG(1) ATYP DST.ADDR DST.PORT
                val packet = byteArrayOf(0, 0, 0, 0x01, 1, 1, 1, 1, 0, 53) + query
                udp.send(DatagramPacket(packet, packet.size, relay))
                val buf = ByteArray(512)
                val reply = DatagramPacket(buf, buf.size)
                udp.receive(reply)
                // Strip the SOCKS UDP header (v4 form: 10 bytes).
                if (reply.length < 10 + 12) return@runCatching false
                dnsResponseOk(buf.copyOfRange(10, reply.length), expectedId = 0xA37E)
            }
        }
    }.getOrDefault(false)

    /** Minimal DNS A query (RD set), pure so it is unit-testable. */
    internal fun dnsQuery(id: Int, name: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        out.write((id shr 8) and 0xFF); out.write(id and 0xFF)
        out.write(0x01); out.write(0x00) // RD
        out.write(0); out.write(1) // QDCOUNT
        out.write(0); out.write(0) // ANCOUNT
        out.write(0); out.write(0) // NSCOUNT
        out.write(0); out.write(0) // ARCOUNT
        for (label in name.split('.')) {
            val bytes = label.toByteArray(Charsets.US_ASCII)
            out.write(bytes.size); out.write(bytes)
        }
        out.write(0)
        out.write(0); out.write(1) // QTYPE A
        out.write(0); out.write(1) // QCLASS IN
        return out.toByteArray()
    }

    /** True for a DNS response with our id, QR set and rcode 0. */
    internal fun dnsResponseOk(data: ByteArray, expectedId: Int): Boolean {
        if (data.size < 12) return false
        val id = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
        if (id != expectedId) return false
        val flags = ((data[2].toInt() and 0xFF) shl 8) or (data[3].toInt() and 0xFF)
        if (flags and 0x8000 == 0) return false // QR: must be a response
        return flags and 0x000F == 0 // rcode NOERROR
    }

}
