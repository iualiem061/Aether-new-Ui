package com.aethergui.app.core

import android.content.Context
import java.io.File

/**
 * v1.1.2, the "nothing stored" promise (the creator's privacy request after
 * an IP-checker site spooked them): one place that knows every activity
 * record Aether writes on this device, can erase them all in one tap, and
 * can tell every writer to stay silent while zero-trace mode is on.
 *
 * What counts as a trace here:
 *  - health_log.json      the connect/disconnect journal + ping buckets;
 *  - usage.json           the per-day download/upload counters;
 *  - profile_health.json  the batch tester's verdict cache;
 *  - availability.json    the gateway reachability cache;
 *  - files/crash/        the fatal/non-fatal reports the Logs tab reads.
 *
 * What is deliberately NOT a trace: profiles, identities and settings -
 * they are the app's function and stay until the person deletes them.
 * The tunnel's runtime config (tunnel.yaml) lives in cacheDir, which the
 * system may clear at any time and backups never touch.
 */
object PrivacySweep {

    /** The activity files zero-trace mode never writes and wiping removes. */
    private val traceFiles = listOf(
        "health_log.json",
        "usage.json",
        "profile_health.json",
        "availability.json",
    )

    /** True when zero-trace mode is on. Safe before ConnectionManager.init
     *  (the store is lateinit - a crash handler can fire before install). */
    fun zeroTrace(): Boolean = runCatching {
        ConnectionManager.settings.settings.value.zeroTrace
    }.getOrDefault(false)

    /** True when the exit-IP lookups are allowed at all. Same safety. */
    fun ipLookup(): Boolean = runCatching {
        ConnectionManager.settings.settings.value.ipLookup
    }.getOrDefault(true)

    /**
     * Erases every stored trace, on disk and in memory. Profiles, identities
     * and settings stay. Suspending so the journal owners can take their own
     * locks; each step is independent so one failure never blocks the rest.
     */
    suspend fun wipe(context: Context) {
        val app = context.applicationContext
        runCatching { CrashGuard.clear(app) }
        traceFiles.forEach { name -> runCatching { File(app.filesDir, name).delete() } }
        runCatching { HealthLog.clearMemory() }
        runCatching { ProfileTester.clearMemory() }
        runCatching { Availability.clearMemory() }
        runCatching { ConnectionManager.purgeUsageStats() }
    }
}
