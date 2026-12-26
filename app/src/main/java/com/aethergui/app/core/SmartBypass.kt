package com.aethergui.app.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/**
 * v1.0.15: the "Iranian apps" split-tunneling assist.
 *
 * Goal: bank, taxi and shop apps should ride the Iranian network directly
 * (no tunnel), so nothing is slower or blocked at home just because the VPN
 * is up. Two detection layers, no cloud, no permissions:
 *
 *  1. Curated packages - famous Iranian services whose package ids are
 *     stable and well known (Snapp, Digikala, Divar, Cafe Bazaar...).
 *  2. Persian label heuristic - an app whose launcher label is written in
 *     Arabic-script Persian is almost always built for the Iranian market.
 *     This catches services nobody curated yet, including brand-new ones.
 *
 * Both layers only ever SUGGEST additions to the bypass list; the person
 * still sees and edits every entry in the split-tunneling screen. Sync is
 * additive by design: enabling smart bypass never removes a manual choice.
 */
object SmartBypass {

    /**
     * Well-known Iranian packages. Kept deliberately short: only ids that
     * are public, stable and widely documented land here; the label
     * heuristic below catches the rest, so a long guessed list is worse
     * than a short certain one.
     */
    private val CURATED = setOf(
        // ride hailing
        "cab.snapp.passenger", // Snapp
        "ir.tapsi", // Tapsi
        // marketplaces
        "com.digikala", // Digikala
        "ir.divar", // Divar
        "com.farsitel.bazaar", // Cafe Bazaar
        // banking / telecom self-care style apps follow via the label layer;
        // package ids there churn per bank and are left out on purpose.
    )

    private val PERSIAN = Regex("[\\u0600-\\u06FF]")

    /** True when the app looks Iranian by either layer. */
    fun isIranian(entry: AppEntry): Boolean =
        entry.packageName in CURATED || isPersianLabel(entry.label)

    /** True when the label carries Persian script (curated ids bypass this). */
    fun isPersianLabel(label: String): Boolean = PERSIAN.containsMatchIn(label)

    /** All installed launcher apps that look Iranian, sorted by label. */
    fun installedIranian(context: Context): List<AppEntry> =
        installedApps(context).filter { isIranian(it) }

    /** Plain launcher-app inventory (same list the split screen shows). */
    fun installedApps(context: Context): List<AppEntry> {
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return runCatching {
            pm.queryIntentActivities(launcher, PackageManager.MATCH_ALL)
                .mapNotNull { info ->
                    val app = info.activityInfo?.applicationInfo ?: return@mapNotNull null
                    AppEntry(
                        packageName = app.packageName,
                        label = app.loadLabel(pm).toString(),
                        uid = app.uid,
                    )
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase() }
        }.getOrDefault(emptyList())
    }

    /**
     * Additive sync used both by the "add installed Iranian apps" button and
     * by the automatic mode at connect time. Returns the number of NEW
     * packages it added (0 when nothing changed).
     */
    fun addIranianToBypass(context: Context): Int {
        val current = ConnectionManager.settings.settings.value
        if (current.splitMode != SplitMode.BLACKLIST) return 0
        val fresh = installedIranian(context).map { it.packageName }
        val next = current.splitPackages + fresh
        if (next.size == current.splitPackages.size) return 0
        ConnectionManager.settings.update { it.copy(splitPackages = next) }
        return next.size - current.splitPackages.size
    }

    /**
     * Called from the connect path when smartIranianBypass is on: silently
     * refreshes the bypass list so an Iranian app installed last week is
     * never accidentally tunneled this week. Runs on the caller; the launcher
     * query is a few milliseconds on modern devices.
     */
    @Volatile
    private var lastSyncAt = 0L

    fun syncIfEnabled(context: Context) {
        if (!ConnectionManager.settings.settings.value.smartIranianBypass) return
        // The launcher scan (queryIntentActivities + loadLabel for every
        // app) ran synchronously on the connect click / auto-connect path.
        // A 10-minute cache keeps repeat connects instant; the list is
        // additive, so a stale cache can only delay adding a brand-new
        // Iranian app, never remove protection.
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastSyncAt < 10 * 60_000L) return
        lastSyncAt = now
        runCatching { addIranianToBypass(context) }
    }
}
