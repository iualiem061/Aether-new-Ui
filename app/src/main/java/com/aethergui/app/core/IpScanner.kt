package com.aethergui.app.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.math.min

/**
 * Endpoint finder: TCP-connect latency probe over an IPv4 range or CIDR.
 *
 * The aether core usually finds its own endpoint with --scan, but a measured
 * hand-picked IP often beats the built-in choice behind strict censors, so the
 * profile editor offers this scanner to fill --peer. There is no maintained
 * Android port-scanner library; a bounded-parallelism coroutine probe with
 * plain sockets is the reliable way to do it on-device, keeps the APK small and
 * avoids blocking a third-party API. Latency to the TCP edge predicts the
 * routing quality of the same POP for the tunnel's UDP flows.
 */
object IpScanner {

    /** One reachable address with its handshake time. */
    data class Result(val ip: String, val latencyMs: Long)

    /** Progress of a run: probed / total and whether it is still running. */
    data class Progress(val done: Int, val total: Int, val running: Boolean)

    /** Hosts probed per scan; larger ranges are clamped, first addresses first. */
    const val MAX_HOSTS = 65536

    /** Concurrent sockets; 256 stays well under mobile fd limits. */
    const val PARALLELISM = 256

    /**
     * Expands "a.b.c.d/len", "a.b.c.d-e.f.g.h" or a single "a.b.c.d" into the
     * inclusive IPv4 range. Returns null when the spec is malformed.
     */
    fun parseRange(spec: String): Pair<Long, Long>? {
        val s = spec.trim()
        if (s.isBlank()) return null
        runCatching {
            if (s.contains('/')) {
                val (netPart, lenPart) = s.split('/', limit = 2)
                val prefix = lenPart.toIntOrNull() ?: return null
                if (prefix !in 0..32) return null
                val base = ipToLong(netPart) ?: return null
                val size = if (prefix == 32) 1L else (1L shl (32 - prefix))
                // Zero out the host bits so "104.16.9.9/16" behaves like "104.16.0.0/16".
                val network = if (prefix == 0) 0L else (base shr (32 - prefix)) shl (32 - prefix)
                return network to network + size - 1
            }
            if (s.contains('-')) {
                val (a, b) = s.split('-', limit = 2)
                val lo = ipToLong(a) ?: return null
                val hi = ipToLong(b) ?: return null
                return if (lo <= hi) lo to hi else hi to lo
            }
            val single = ipToLong(s) ?: return null
            return single to single
        }
        return null
    }

    private fun ipToLong(text: String): Long? {
        val parts = text.trim().split('.')
        if (parts.size != 4) return null
        var value = 0L
        for (p in parts) {
            val n = p.toIntOrNull() ?: return null
            if (n !in 0..255) return null
            value = (value shl 8) or n.toLong()
        }
        return value
    }

    private fun longToIp(v: Long): String =
        "${(v shr 24) and 0xFF}.${(v shr 16) and 0xFF}.${(v shr 8) and 0xFF}.${v and 0xFF}"

    /**
     * Scans [spec] on [port]; findings land in [results] sorted by latency and
     * progress in [progress]. Cancel the returned job to stop a running scan.
     */
    fun startScan(
        scope: CoroutineScope,
        spec: String,
        port: Int,
        timeoutMs: Int = 900,
        keepTop: Int = 60,
    ): Job {
        val (loRaw, hiRaw) = parseRange(spec) ?: error("bad range spec")
        val hi = min(hiRaw, loRaw + MAX_HOSTS - 1)
        val total = (hi - loRaw + 1).toInt()
        val results = MutableStateFlow<List<Result>>(emptyList())
        val progress = MutableStateFlow(Progress(0, total, running = true))
        _results = results.asStateFlow()
        _progress = progress.asStateFlow()

        // A fixed worker pool that PULLS addresses from an atomic cursor.
        // The old shape launched one coroutine per host - a /16 preset meant
        // 65k live coroutines before any of them ran, which OOM'd the app into
        // a force close on low-RAM phones ("the scan screen kills the app").
        // With N workers there are exactly N sockets and N stack frames alive,
        // whatever the range size is.
        val cursor = java.util.concurrent.atomic.AtomicLong(loRaw)
        val doneCounter = java.util.concurrent.atomic.AtomicInteger(0)
        val workers = min(PARALLELISM, total)

        return scope.launch(Dispatchers.IO) {
            repeat(workers) {
                launch {
                    while (isActive) {
                        val host = cursor.getAndIncrement()
                        if (host > hi) return@launch
                        try {
                            val t0 = System.nanoTime()
                            val ok = runCatching {
                                Socket().use { sock ->
                                    sock.tcpNoDelay = true
                                    sock.connect(InetSocketAddress(longToIp(host), port), timeoutMs)
                                    true
                                }
                            }.getOrDefault(false)
                            if (ok) {
                                val ms = (System.nanoTime() - t0) / 1_000_000
                                results.update { list ->
                                    (list + Result(longToIp(host), ms))
                                        .sortedBy { it.latencyMs }
                                        .take(keepTop)
                                }
                            }
                        } catch (_: Exception) {
                        } finally {
                            val d = doneCounter.incrementAndGet()
                            if (d % 64 == 0 || d == total) {
                                progress.value = Progress(d, total, true)
                            }
                        }
                    }
                }
            }
            // All workers exited (cursor exhausted or cancelled): flip the
            // finished flag with the real count.
            progress.value = Progress(doneCounter.get(), total, false)
        }
    }

    private var _results: StateFlow<List<Result>> = MutableStateFlow(emptyList())
    private var _progress: StateFlow<Progress> = MutableStateFlow(Progress(0, 0, false))

    /** Latest scan's live findings (sorted by latency, capped). */
    val results: StateFlow<List<Result>> get() = _results

    /** Latest scan's progress. */
    val progress: StateFlow<Progress> get() = _progress

    /** A named CIDR offered as a one-tap scan range. */
    data class Preset(val label: String, val cidr: String)

    /**
     * Preset ranges, best first. The WARP/MASQUE gateway actually lives in
     * 162.159.192-193 (engage.cloudflareclient.com) and 188.114.96/20; scanning
     * a random web-edge range used to hand out "working" TCP endpoints that
     * then never completed a MASQUE handshake - the "manual config won't
     * connect" trap. Web-edge ranges stay available but come last.
     */
    val PRESETS: List<Preset> = listOf(
        Preset("WARP 162.159.192 (best)", "162.159.192.0/24"),
        Preset("WARP 162.159.193", "162.159.193.0/24"),
        Preset("WARP 162.159.195", "162.159.195.0/24"),
        Preset("WARP 188.114", "188.114.96.0/20"),
        Preset("Cloudflare 162.159 (wide)", "162.159.0.0/16"),
        Preset("Cloudflare 104.16", "104.16.0.0/16"),
        Preset("Cloudflare 172.64", "172.64.0.0/16"),
    )
}
