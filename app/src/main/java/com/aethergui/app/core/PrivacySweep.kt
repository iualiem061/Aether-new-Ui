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
 *  - network_route_memory.json/.salt
 *                         the per-network best-route memory (salted
 *                         hashes) and its salt;
 *  - config_health_evidence.json
 *                         the per-config health evidence journal;
 *  - files/crash/        the fatal/non-fatal reports the Logs tab reads.
 *  AtomicFile `.bak`/`.tmp` siblings of every trace file go too - a
 *  backup copy of a wiped journal is still the journal.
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
        "network_route_memory.json",
        "network_route_memory.salt",
        "config_health_evidence.json",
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
        traceFiles.forEach { name ->
            listOf(name, "$name.bak", "$name.tmp").forEach { fileName ->
                runCatching { File(app.filesDir, fileName).delete() }
            }
        }
        runCatching { HealthLog.clearMemory() }
        runCatching { ProfileTester.clearMemory() }
        runCatching { Availability.clearMemory() }
        // Route memory: records AND salt, in memory and on disk (the
        // fresh salt it then mints is process-only under zero-trace).
        runCatching { NetworkRouteMemory.clearPersisted() }
        runCatching { ConfigHealthStore.clearMemory() }
        runCatching { ConnectionManager.purgeUsageStats() }
    }
}
