package com.aethergui.app.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.HttpsURLConnection

/**
 * v1.0.26: the REAL speed test the user asked for ("add a real speed test
 * option") - an honest throughput measurement against Cloudflare's public
 * endpoint (speed.cloudflare.com), following the reference client's engine
 * shape:
 *
 *  - PING: one warm-up zero-byte request (excluded) plus three
 *    measured ones, median time-to-first-byte ([DelayMeasure]);
 *    null when none answered - never 0;
 *  - DOWNLOAD: a warm-up pass the measurement ignores, then a 10 MB
 *    measured pass over four parallel streams (the shape real apps
 *    use; one flow understates a high-RTT exit), with a hard time
 *    budget; if the line eats 10 MB in under 3.5 s the engine adds a
 *    25 MB pass so fast lines are not measured by their ramp-up, and
 *    the reported number is the best sustained aggregate pass;
 *  - UPLOAD: mirrors download exactly - 1 MB warm-up, 10 MB over
 *    four parallel streams, 25 MB when fast, best aggregate pass
 *    reported, clock starts after the first chunk is on the wire
 *    (handshake excluded, like download's first byte). Total bytes
 *    are unchanged by parallelism, so data/battery cost stays bounded.
 *    The old single 4 MB pass timed the SOCKS/TLS
 *    handshake and never escaped slow-start, so upload read far
 *    below the line's real speed while download looked strong;
 *  - every byte is counted in the read loop, so the LIVE number the gauge
 *    shows is the true wire speed of the last 250 ms window, never a guess.
 *
 * Routing is what makes it a VPN test: the engine ALWAYS dials through
 * 127.0.0.1:<socksPort> explicitly, in both modes. This app is excluded
 * from its own VPN (the core needs the real network), so a "direct"
 * request in VPN mode would ride the real line and leak the real IP to
 * Cloudflare while claiming to measure the tunnel. Fail-closed: with
 * no live tunnel the test refuses to run at all.
 *
 * The whole run lives in one cancellable Job on Dispatchers.IO; [cancel]
 * drops it on the spot and keeps whatever results already landed.
 */
object SpeedTest {

    /** Where the run is right now. */
    enum class Phase { IDLE, PING, DOWNLOAD, UPLOAD, DONE, FAILED }

    /** One immutable snapshot of the run. */
    data class State(
        val phase: Phase = Phase.IDLE,
        /** The live wire speed of the current pass (bytes per second). */
        val liveBps: Double = 0.0,
        /** Coarse 0..1 walk across ping -> download -> upload. */
        val progress: Float = 0f,
        /** The settled results, once each phase lands; 0 until then. */
        val downBps: Double = 0.0,
        val upBps: Double = 0.0,
        /** Median ping once measured; null until then and null when
         *  no ping attempt answered. Never a fabricated 0. */
        val pingMs: Long? = null,
        val error: String? = null,
    )

    private const val HOST = "speed.cloudflare.com"
    private const val WARMUP_BYTES = 1_000_000L
    private const val DOWN_BYTES = 10_000_000L
    private const val DOWN_BIG_BYTES = 25_000_000L
    private const val UP_BYTES = 10_000_000L
    private const val UP_BIG_BYTES = 25_000_000L
    private const val PHASE_BUDGET_MS = 8_000L
    private const val LIVE_TICK_MS = 250L
    /** Parallel measured streams per direction; total bytes unchanged. */
    internal const val STREAMS = 4

    const val ERROR_TUNNEL_REQUIRED = "tunnel-required"

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    // The engine's own scope: a run must survive leaving the Home card
    // (the person can flip tabs mid-test) and die cleanly on cancel.
    // v1.1.1: with its own CoroutineExceptionHandler - a failure records
    // into files/crash instead of the default-handler process exit.
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO +
            kotlinx.coroutines.CoroutineExceptionHandler { _, throwable ->
                runCatching { CrashGuard.record("speed-test", throwable) }
            },
    )
    private var job: Job? = null
    private val activeConns: MutableSet<HttpsURLConnection> =
        ConcurrentHashMap.newKeySet()
    @Volatile private var generation: Long = 0

    /** True while a run is in flight. */
    val running: Boolean get() = _state.value.phase == Phase.PING ||
        _state.value.phase == Phase.DOWNLOAD ||
        _state.value.phase == Phase.UPLOAD

    /**
     * Starts a fresh run, always through the local SOCKS listener
     * ([mode] kept for call-site compatibility; routing no longer
     * depends on it). Refuses when the tunnel is not CONNECTED -
     * a speed test on the bare line would leak the real IP and lie
     * about the tunnel.
     */
    fun start(mode: TrafficMode, socksPort: Int) {
        if (running) return
        if (ConnectionManager.state.value != ConnectionState.CONNECTED) {
            _state.value = State(phase = Phase.FAILED, error = ERROR_TUNNEL_REQUIRED)
            return
        }
        val gen = ++generation
        _state.value = State(phase = Phase.PING)
        job = scope.launch {
            runCatching {
                val proxy = Proxy(
                    Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", socksPort),
                )
                val ping = ping(proxy)
                // v1.1.0 fix: a cancel during the ping must not let its last
                // result overwrite the settled IDLE/DONE state the cancel
                // already wrote - re-check liveness before anything lands.
                currentCoroutineContext().ensureActive()
                _state.update { it.copy(pingMs = ping, progress = 0.10f) }

                // Warm-up (ignored) with the same stream count, then
                // the measured passes.
                parallelPass(proxy, WARMUP_BYTES, download = true, measure = false)
                val first = parallelPass(proxy, DOWN_BYTES, download = true)
                var best = first
                if (first > 0 && firstFinishedFast(first, DOWN_BYTES)) {
                    val big = parallelPass(proxy, DOWN_BIG_BYTES, download = true)
                    if (big > best) {
                        best = big
                    }
                }
                _state.update { it.copy(downBps = best, progress = 0.65f) }

                parallelPass(proxy, WARMUP_BYTES, download = false, measure = false)
                val firstUp = parallelPass(proxy, UP_BYTES, download = false)
                var up = firstUp
                if (firstUp > 0 && firstFinishedFast(firstUp, UP_BYTES)) {
                    val bigUp = parallelPass(proxy, UP_BIG_BYTES, download = false)
                    if (bigUp > up) up = bigUp
                }
                // The best measured peaks feed AutoTuning's next plan;
                // SOCKS-direct speed-test traffic bypasses hev counters.
                AutoTuning.recordDirectionalPeaks(best, up)
                _state.update {
                    it.copy(
                        upBps = up,
                        progress = 1f,
                        phase = Phase.DONE,
                        liveBps = 0.0,
                    )
                }
            }.onFailure { failure ->
                currentCoroutineContext().ensureActive()
                _state.update {
                    it.copy(
                        phase = Phase.FAILED,
                        error = failure.message ?: failure.javaClass.simpleName,
                        liveBps = 0.0,
                    )
                }
            }
        }
    }

    /** 10 MB inside 3.5 s means the line deserves the bigger file. */
    private fun firstFinishedFast(bps: Double, bytes: Long): Boolean =
        bps > 0 && (bytes / bps) < 3.5

    /** Drops an in-flight run instantly; finished results stay on screen. */
    fun cancel() {
        generation++
        // Blocking socket I/O ignores coroutine cancellation; closing
        // the connection is what actually stops the transfer.
        activeConns.forEach { runCatching { it.disconnect() } }
        activeConns.clear()
        job?.cancel()
        job = null
        _state.update {
            if (it.phase == Phase.PING || it.phase == Phase.DOWNLOAD || it.phase == Phase.UPLOAD) {
                it.copy(phase = if (it.downBps > 0 || it.upBps > 0 || it.pingMs != null) {
                    Phase.DONE
                } else {
                    Phase.IDLE
                }, liveBps = 0.0, progress = 0f)
            } else {
                it
            }
        }
    }

    /** A one-stop connection factory with the engine's shared timeouts. */
    private fun open(
        proxy: Proxy,
        path: String,
        method: String,
        bodyBytes: Long = 0,
    ): HttpsURLConnection {
        val url = URL("https://$HOST/$path")
        val conn = url.openConnection(proxy)
            as HttpsURLConnection
        activeConns += conn
        conn.requestMethod = method
        conn.connectTimeout = 8_000
        conn.readTimeout = 15_000
        // Counted bytes must be wire bytes, never a gzip variant.
        conn.setRequestProperty("Accept-Encoding", "identity")
        if (bodyBytes > 0) {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/octet-stream")
            // Chunked stays: a budget-truncated pass must end cleanly
            // with a partial result, which fixed-length streaming
            // cannot do. The old per-chunk flush is gone instead.
            conn.setChunkedStreamingMode(128 * 1024)
        }
        return conn
    }

    /**
     * Ping the [DelayMeasure] way: one warm-up zero-byte pull
     * (excluded - it absorbs DNS/TLS setup through the tunnel) plus
     * three measured pulls, median time-to-first-byte, rounded, min
     * 1 ms. Null when no measured pull answered; a failed ping does
     * not kill the throughput phases that follow.
     */
    private suspend fun ping(proxy: Proxy): Long? {
        // Cancellation is checked between attempts; DelayMeasure
        // propagates it instead of counting it as a no-answer.
        val context = currentCoroutineContext()
        return DelayMeasure.sampleMedianMs {
            context.ensureActive()
            val conn = open(proxy, "__down?bytes=0", "GET")
            try {
                val start = System.nanoTime()
                conn.inputStream.use { stream ->
                    stream.read()
                }
                System.nanoTime() - start
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            } finally {
                activeConns -= conn
                conn.disconnect()
            }
        }
    }

    /**
     * One download pass. [measure] false = the warm-up: bytes cross the
     * wire (TLS, DNS and the proxy path all warm up) but nothing is
     * reported. The measured pass counts every byte and updates the live
     * window every LIVE_TICK_MS; the budget caps slow lines so the test
     * never hangs the person's patience.
     */
    private suspend fun download(proxy: Proxy, bytes: Long, measure: Boolean): Double {
        val conn = open(proxy, "__down?bytes=$bytes", "GET")
        try {
            var start = System.nanoTime()
            var read = 0L
            var windowStartBytes = 0L
            var windowStartAt = start
            val buffer = ByteArray(128 * 1024)
            if (conn.responseCode !in 200..299) return 0.0
            conn.inputStream.use { raw ->
                val stream = BufferedInputStream(raw, 128 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val now = System.nanoTime()
                    if ((now - start) / 1_000_000 > PHASE_BUDGET_MS) break
                    val n = stream.read(buffer)
                    if (n < 0) break
                    if (read == 0L) { // throughput clock starts at first byte, not handshake
                        start = System.nanoTime(); windowStartAt = start
                    }
                    read += n
                    if (measure) {
                        val elapsedWindow = (now - windowStartAt) / 1_000_000
                        if (elapsedWindow >= LIVE_TICK_MS) {
                            val live = (read - windowStartBytes) * 1000.0 / elapsedWindow
                            windowStartBytes = read
                            windowStartAt = now
                            _state.update {
                                it.copy(
                                    phase = Phase.DOWNLOAD,
                                    liveBps = live,
                                    progress = (0.10 + 0.50 * (read.toDouble() / bytes.toDouble()))
                                        .toFloat()
                                        .coerceAtMost(0.60f),
                                )
                            }
                        }
                    }
                }
            }
            if (!measure) return 0.0
            val elapsedS = (System.nanoTime() - start) / 1_000_000_000.0
            return if (read > 0 && elapsedS > 0.01) read / elapsedS else 0.0
        } finally {
            activeConns -= conn
            conn.disconnect()
        }
    }

    /**
     * One upload pass, mirroring [download]: [measure] false is the
     * warm-up. The clock starts after the first chunk is flushed -
     * that first write pays the SOCKS + TCP + TLS handshake through
     * the tunnel, exactly what download excludes by starting at its
     * first byte. The first chunk is not counted either.
     */
    private suspend fun upload(proxy: Proxy, bytes: Long, measure: Boolean): Double {
        val conn = open(proxy, "__up?bytes=$bytes", "POST", bodyBytes = bytes)
        try {
            val payload = ByteArray(128 * 1024) // zeros are fine - the wire sees bytes
            var start = 0L
            var sent = 0L
            var totalWritten = 0L
            var windowStartBytes = 0L
            var windowStartAt = 0L
            conn.outputStream.use { raw ->
                val out = BufferedOutputStream(raw, 128 * 1024)
                while (totalWritten < bytes) {
                    currentCoroutineContext().ensureActive()
                    val now = System.nanoTime()
                    if (start != 0L && (now - start) / 1_000_000 > PHASE_BUDGET_MS) break
                    val chunk = minOf(payload.size.toLong(), bytes - totalWritten).toInt()
                    out.write(payload, 0, chunk)
                    totalWritten += chunk
                    if (start == 0L) {
                        // Handshake done, first chunk on the wire: start
                        // the clock here, uncounted, like download.
                        out.flush()
                        start = System.nanoTime()
                        windowStartAt = start
                        continue
                    }
                    sent += chunk
                    if (measure) {
                        val elapsedWindow = (now - windowStartAt) / 1_000_000
                        if (elapsedWindow >= LIVE_TICK_MS) {
                            val live = (sent - windowStartBytes) * 1000.0 / elapsedWindow
                            windowStartBytes = sent
                            windowStartAt = now
                            _state.update {
                                it.copy(
                                    phase = Phase.UPLOAD,
                                    liveBps = live,
                                    progress = (0.65 + 0.35 * (totalWritten.toDouble() / bytes.toDouble()))
                                        .toFloat()
                                        .coerceAtMost(1f),
                                )
                            }
                        }
                    }
                }
            }
            if (!measure || start == 0L) return 0.0
            val elapsedS = (System.nanoTime() - start) / 1_000_000_000.0
            // Only a fully-sent body gets its response read; waiting for
            // a reply to a budget-truncated body blocked until the read
            // timeout and collapsed the reported upload speed.
            if (totalWritten >= bytes) runCatching { conn.inputStream.use { it.read() } }
            return if (sent > 0 && elapsedS > 0.01) sent / elapsedS else 0.0
        } finally {
            activeConns -= conn
            conn.disconnect()
        }
    }

    /**
     * One measured aggregate pass: [STREAMS] concurrent flows split
     * [bytes] between them, so total data is identical to the old
     * single-flow pass while neither direction is understated by one
     * flow's congestion window on a high-RTT exit. Live speed is the
     * aggregate wire rate; the result is aggregate bytes over the
     * span from the first stream's first byte/chunk to the last
     * stream finishing.
     */
    private suspend fun parallelPass(
        proxy: Proxy,
        bytes: Long,
        download: Boolean,
        measure: Boolean = true,
    ): Double =
        coroutineScope {
            val counted = AtomicLong(0)
            val firstAt = AtomicLong(0)
            val perStream = bytes / STREAMS
            val jobs = (0 until STREAMS).map { index ->
                async(Dispatchers.IO) {
                    val share = if (index == STREAMS - 1) {
                        bytes - perStream * (STREAMS - 1)
                    } else {
                        perStream
                    }
                    if (download) {
                        downloadStream(proxy, share, counted, firstAt)
                    } else {
                        uploadStream(proxy, share, counted, firstAt)
                    }
                }
            }
            var windowBytes = 0L
            var windowAt = System.nanoTime()
            while (jobs.any { it.isActive }) {
                currentCoroutineContext().ensureActive()
                delay(LIVE_TICK_MS)
                val now = System.nanoTime()
                val total = counted.get()
                val elapsedWindowMs = (now - windowAt) / 1_000_000
                if (measure && elapsedWindowMs >= LIVE_TICK_MS && firstAt.get() != 0L) {
                    val live = (total - windowBytes) * 1000.0 / elapsedWindowMs
                    windowBytes = total
                    windowAt = now
                    _state.update {
                        it.copy(
                            phase = if (download) Phase.DOWNLOAD else Phase.UPLOAD,
                            liveBps = live,
                            progress = if (download) {
                                (0.10 + 0.50 * (total.toDouble() / bytes.toDouble()))
                                    .toFloat().coerceAtMost(0.60f)
                            } else {
                                (0.65 + 0.35 * (total.toDouble() / bytes.toDouble()))
                                    .toFloat().coerceAtMost(1f)
                            },
                        )
                    }
                }
            }
            jobs.awaitAll()
            val start = firstAt.get()
            if (start == 0L || counted.get() <= 0) {
                0.0
            } else {
                aggregateBps(counted.get(), (System.nanoTime() - start) / 1_000_000)
            }
        }

    internal fun aggregateBps(bytes: Long, elapsedMs: Long): Double =
        if (bytes > 0 && elapsedMs > 10) bytes * 1000.0 / elapsedMs else 0.0

    private suspend fun downloadStream(
        proxy: Proxy,
        bytes: Long,
        counted: AtomicLong,
        firstAt: AtomicLong,
    ) {
        val conn = open(proxy, "__down?bytes=$bytes", "GET")
        try {
            if (conn.responseCode !in 200..299) return
            val deadline = System.nanoTime() + PHASE_BUDGET_MS * 1_000_000
            val buffer = ByteArray(128 * 1024)
            conn.inputStream.use { raw ->
                val stream = BufferedInputStream(raw, 128 * 1024)
                while (System.nanoTime() < deadline) {
                    currentCoroutineContext().ensureActive()
                    val n = stream.read(buffer)
                    if (n < 0) break
                    firstAt.compareAndSet(0, System.nanoTime())
                    counted.addAndGet(n.toLong())
                }
            }
        } finally {
            activeConns -= conn
            conn.disconnect()
        }
    }

    private suspend fun uploadStream(
        proxy: Proxy,
        bytes: Long,
        counted: AtomicLong,
        firstAt: AtomicLong,
    ) {
        val conn = open(proxy, "__up?bytes=$bytes", "POST", bodyBytes = bytes)
        try {
            val payload = ByteArray(128 * 1024)
            var written = 0L
            var started = false
            var deadline = Long.MAX_VALUE
            conn.outputStream.use { raw ->
                val out = BufferedOutputStream(raw, 128 * 1024)
                while (written < bytes && System.nanoTime() < deadline) {
                    currentCoroutineContext().ensureActive()
                    val chunk = minOf(payload.size.toLong(), bytes - written).toInt()
                    out.write(payload, 0, chunk)
                    written += chunk
                    if (!started) {
                        out.flush()
                        started = true
                        firstAt.compareAndSet(0, System.nanoTime())
                        deadline = System.nanoTime() + PHASE_BUDGET_MS * 1_000_000
                        continue
                    }
                    counted.addAndGet(chunk.toLong())
                }
            }
            if (written >= bytes) runCatching { conn.inputStream.use { it.read() } }
        } finally {
            activeConns -= conn
            conn.disconnect()
        }
    }

    /** Gauge mapping shared by the UI: log-scaled so 1 KB/s and 1 GB/s both fit. */
    fun gaugeFraction(bps: Double): Float {
        if (bps <= 0) return 0f
        val v = (kotlin.math.log10(1.0 + bps) / kotlin.math.log10(1.0 + 1_000_000_000.0))
        return v.toFloat().coerceIn(0f, 1f)
    }

    /** Locale-stable %.0f formatting helper for the results row. */
    fun ms(value: Long): String = String.format(Locale.US, "%d ms", value)
}
