package com.aethergui.app.core

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Coalescing background writer for the JSON stores.
 *
 * profiles.json with thousands of public configs is megabytes; encoding
 * and rewriting it on the UI thread froze single delete / import /
 * favourite taps ("stuck deleting", scroll jank). Stores now update
 * their in-memory flow immediately and hand the disk write here:
 *
 *  - one daemon thread, writes serialized;
 *  - per key only the LATEST pending write runs - a burst of taps
 *    (delete, delete, favourite...) collapses into one encode+write
 *    of the final state instead of N full rewrites;
 *  - [awaitIdle] lets tests (and a future shutdown hook) prove the
 *    write actually landed instead of assuming it.
 *
 * Durability note: a process kill inside the ~milliseconds before the
 * writer runs loses only that last mutation; AtomicFile still guards
 * against torn files. That trade is deliberate - the alternative was
 * a multi-second UI freeze on every tap with a big public list.
 */
object AsyncFileWriter {

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "aether-store-writer").apply { isDaemon = true }
    }
    private val pending = ConcurrentHashMap<String, () -> Unit>()
    @Volatile private var scheduled = false

    fun schedule(key: String, write: () -> Unit) {
        pending[key] = write
        synchronized(this) {
            if (scheduled) return
            scheduled = true
        }
        executor.execute { drain() }
    }

    private fun drain() {
        while (true) {
            val next = pending.entries.firstOrNull()
            if (next == null) {
                synchronized(this) {
                    // Re-check under the lock so a schedule() racing
                    // the empty check cannot strand its write.
                    if (pending.isEmpty()) {
                        scheduled = false
                        return
                    }
                }
                continue
            }
            // Remove only if still the same write; a newer schedule
            // for this key replaced it and must run after.
            if (!pending.remove(next.key, next.value)) continue
            runCatching { next.value() }
                .onFailure { runCatching { CrashGuard.record("store-writer", it) } }
        }
    }

    /** True when every scheduled write has landed (test/shutdown aid). */
    fun awaitIdle(timeoutMs: Long = 10_000): Boolean {
        val done = java.util.concurrent.CountDownLatch(1)
        // A marker queued behind current work: the single thread runs
        // it only after earlier drains finish. New schedules after
        // this call are not covered, by design.
        executor.execute {
            // Drain anything scheduled before the marker too.
            drain()
            done.countDown()
        }
        return runCatching { done.await(timeoutMs, TimeUnit.MILLISECONDS) }
            .getOrDefault(false)
    }
}
