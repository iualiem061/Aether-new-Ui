package com.aethergui.app.core

import android.os.Handler
import android.os.Looper
import org.amnezia.awg.hevtunnel.TProxyService
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock

/**
 * Single choke point for every hev-socks5-tunnel JNI call.
 *
 * The native binding is NOT thread safe: `TProxyGetStats()` runs outside the
 * library's internal mutex and dereferences the live tunnel context, so a
 * stats read that overlaps `TProxyStopService()` (which joins the work thread
 * and frees the context) is a use-after-free that kills the whole process -
 * the original "app dies on disconnect" crash.
 *
 * Rules enforced here:
 *  1. start/stop run on one dedicated daemon thread, in FIFO order, so a
 *     fast connect -> disconnect -> connect cycle can never interleave the
 *     three native calls.
 *  2. stats, start and stop all share one Java lock, so an in-flight stats
 *     read always completes before stop frees the context, and reads that
 *     arrive after stop simply return null.
 *  3. `running` flips to false BEFORE the native stop call, so no stats read
 *     can be in flight while the context is being freed.
 *  4. The native stop is WATCHDOG-GUARDED: TProxyStopService() joins task
 *     threads that may sit in the tun reader; if it has not returned within
 *     [STOP_WATCHDOG_MS], its thread is abandoned (it is a daemon), a fresh
 *     engine thread takes over, and the teardown continues. A stuck native
 *     stop used to leave the UI in "Disconnecting" forever - the "it won't
 *     disconnect" bug.
 */
/**
 * Result of a native engine start, v1.0.15. A bare Boolean used to hide
 * WHY tun2socks failed, which made every failure read the same.
 */
data class StartResult(
    val ok: Boolean,
    /** Human-readable failure cause: the JNI exception text, or "timeout". */
    val reason: String? = null,
) {
    companion object {
        val OK = StartResult(true)
    }
}

object TunnelEngine {

    private const val START_TIMEOUT_MS = 12_000L

    /** How long TProxyStopService() may take before we stop waiting for it. */
    internal const val STOP_WATCHDOG_MS = 2_500L

    // ReentrantLock, not a monitor: stats() must be able to GIVE UP
    // (tryLock) instead of queueing behind a hung native stop that holds
    // the lock, and the stop watchdog must never need this lock at all.
    private val lock = ReentrantLock()

    /** Bumped by every shutdown: a start still queued behind a slow
     *  teardown must not resurrect the tunnel after disconnect. */
    private val generation = AtomicLong(0)
    private val main = Handler(Looper.getMainLooper())
    private val watchdogTimer = ScheduledThreadPoolExecutor(1) { r ->
        Thread(r, "aether-tunnel-watchdog").apply { isDaemon = true }
    }

    /** The single engine thread; swapped for a fresh one if a stop hangs. */
    @Volatile
    private var executor = newEngineThread()

    /** Only written under [lock]; read by the stats sampler. */
    @Volatile
    private var running = false

    /** True once TProxyStartService succeeded at least once in this process. */
    @Volatile
    private var nativeStarted = false

    private fun newEngineThread() = Executors.newSingleThreadExecutor { r ->
        Thread(r, "aether-tunnel-engine").apply { isDaemon = true }
    }

    /**
     * Starts the packet engine. Blocks the caller only for the (fast) native
     * setup, and never longer than [START_TIMEOUT_MS]; must NOT be called
     * from the engine thread itself.
     */
    fun start(configPath: String, fd: Int): StartResult {
        val gen = generation.get()
        val future = executor.submit(
            java.util.concurrent.Callable { startLocked(configPath, fd, gen) },
        )
        return runCatching { future.get(START_TIMEOUT_MS, TimeUnit.MILLISECONDS) }
            // The future was cancelled/timed out on this thread; the engine
            // thread may still be inside the native call - stopLocked handles
            // the cleanup on the next shutdown, exactly like a stuck stop.
            .getOrElse { StartResult(false, "start timeout: ${it.javaClass.simpleName}") }
    }

    /**
     * Frees the native engine. Never blocks the caller and never hangs:
     * the stop runs on the engine thread, while a watchdog enforces
     * [STOP_WATCHDOG_MS]; [afterStop] runs on main exactly once, whether the
     * native call finished or the watchdog had to bail out.
     */
    fun shutdown(afterStop: () -> Unit = {}) {
        generation.incrementAndGet()
        val done = AtomicBoolean(false)
        val runAfter = Runnable {
            if (done.compareAndSet(false, true)) {
                runCatching { afterStop() }
            }
        }
        val stuckExecutor = executor
        stuckExecutor.execute {
            runCatching { stopLocked() }
            main.post(runAfter)
        }
        watchdogTimer.schedule({
            if (!done.get()) {
                // The native stop is stuck; flip the flags ourselves, leave
                // the old thread to the daemon it is, and hand the next
                // start a fresh engine thread. NO lock here: stopLocked
                // holds it for the whole native stop, so a watchdog that
                // synchronized on it blocked forever behind the very hang
                // it exists to escape - afterStop (the core kill) never
                // ran and the next connect, SOCKS included, hit the old
                // core still holding the proxy port. The flags are
                // @Volatile; flipping them lock-free is safe.
                running = false
                nativeStarted = false
                if (executor === stuckExecutor) {
                    executor = newEngineThread()
                }
                runAfter.run()
            }
        }, STOP_WATCHDOG_MS, TimeUnit.MILLISECONDS)
    }

    /** Cumulative tunnel counters, or null when the engine is not running. */
    fun stats(): LongArray? {
        if (!running) return null
        // Never queue behind a hung native stop/start holding the lock:
        // a sampler blocked there froze stats (and, via stop(), the
        // disconnect path) for the rest of the process.
        if (!lock.tryLock(100, TimeUnit.MILLISECONDS)) return null
        try {
            if (!running) return null
            // hev returns [tx_packets, tx_bytes, rx_packets, rx_bytes].
            val arr = runCatching { TProxyService.TProxyGetStats() }.getOrNull()
            return if (arr != null && arr.size >= 4) arr else null
        } finally {
            lock.unlock()
        }
    }

    private fun startLocked(configPath: String, fd: Int, gen: Long): StartResult {
        lock.lock()
        try {
            if (gen != generation.get()) {
                // A shutdown landed while this start sat in the queue:
                // starting now would resurrect a tunnel nobody owns.
                return StartResult(false, "start superseded by shutdown")
            }
            return startLockedInner(configPath, fd)
        } finally {
            lock.unlock()
        }
    }

    private fun startLockedInner(configPath: String, fd: Int): StartResult {
        // The 1.0.1 binding returns void: a clean call (no exception) is the
        // only success signal it exposes. Anything it throws is the exact
        // native complaint (bad config, unusable fd, port conflict) - keep
        // it, the old code threw it away.
        val outcome = runCatching { TProxyService.TProxyStartService(configPath, fd) }
        return if (outcome.isSuccess) {
            running = true
            nativeStarted = true
            StartResult.OK
        } else {
            running = false
            val t = outcome.exceptionOrNull()
            StartResult(false, t?.message ?: t?.javaClass?.simpleName ?: "native start failed")
        }
    }

    private fun stopLocked() {
        lock.lock()
        try {
            // 1. Stop serving stats BEFORE touching the context, so no sampler
            //    can be inside TProxyGetStats while the context is freed.
            running = false
            // 2. Only call into the native stop if a context actually exists.
            if (nativeStarted) {
                runCatching { TProxyService.TProxyStopService() }
            }
            nativeStarted = false
        } finally {
            lock.unlock()
        }
    }
}
