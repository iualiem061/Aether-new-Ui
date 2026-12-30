package com.aethergui.app.core

import java.util.Locale

/**
 * The honesty gate between "measured" and "highlighted".
 *
 * [Availability] stores every advisor verdict, good and bad, forever.
 * A verdict may only be presented to the person as a proven route when
 * ALL of these hold:
 *
 *  - the probe really carried a request (ok, with a measured time);
 *  - when the probe pinned an exit country, the exit REALLY landed in
 *    that country. A gool/NL probe whose trace answered from DE proves
 *    "gool carried traffic", never "NL works" - highlighting NL from it
 *    is exactly the false claim this gate exists to stop;
 *  - the measurement is fresh. Verdicts are properties of one network
 *    at one moment; a week-old success on a different line must not
 *    keep glowing as if it were measured here. The entry stays stored
 *    (history), it just stops being highlighted.
 *
 * Pure logic, no Android types, so the gate is unit-tested directly.
 */
object ProvenRoutes {

    /** How long a measured verdict may be highlighted as proven. */
    const val PROVEN_TTL_MS = 48L * 60 * 60 * 1000

    fun isProven(entry: Availability.Entry, nowMs: Long): Boolean {
        if (!entry.ok || entry.ms <= 0) return false
        if (entry.at <= 0 || nowMs - entry.at > PROVEN_TTL_MS) return false
        val pinned = entry.exit.trim().uppercase(Locale.US)
        if (pinned.isEmpty()) return true
        return entry.exitCountry.trim().uppercase(Locale.US) == pinned
    }

    /** Exit countries proven for [method] (pinned-exit probes only). */
    fun provenExits(
        routes: Map<String, Availability.Entry>,
        method: Method,
        nowMs: Long,
    ): Set<String> = routes.values
        .filter { it.method == method.name && it.exit.isNotBlank() && isProven(it, nowMs) }
        .map { it.exit.trim().uppercase(Locale.US) }
        .toSet()

    /** The fastest proven route, or null when nothing is proven. */
    fun bestProven(
        routes: Map<String, Availability.Entry>,
        nowMs: Long,
    ): Availability.Entry? = routes.values
        .filter { isProven(it, nowMs) }
        .minByOrNull { it.ms }

    /**
     * Merges one protocol-sweep verdict into the stored one for the same
     * method. The sweep runs several combos per method (MASQUE H3 STUN,
     * H3 QUIC-v2, H2, H2 fragmented); overwriting per combo let the LAST
     * combo speak for the method, so a working H2 could be erased by a
     * later fragmented failure (or the reverse). A success always beats
     * a failure; between successes the faster measured time wins.
     */
    fun mergeCombo(
        existing: Availability.Entry?,
        incoming: Availability.Entry,
    ): Availability.Entry = when {
        existing == null -> incoming
        incoming.ok && !existing.ok -> incoming
        !incoming.ok && existing.ok -> existing
        incoming.ok && existing.ok ->
            if (incoming.ms in 1 until existing.ms || existing.ms <= 0) incoming else existing
        else -> incoming
    }

    /**
     * Applies a proven route to [profile], mirroring exactly the route
     * the probe pinned. In particular MASQUE|DE was proven through the
     * DE handshake helper, so applying it must set handshakeVia - the
     * old home-suggestion apply dropped it and silently produced a
     * plain MASQUE profile whose exit lands back home.
     * Returns null for an unknown method name.
     */
    fun applyToProfile(profile: Profile, entry: Availability.Entry): Profile? {
        val method = runCatching { Method.valueOf(entry.method) }.getOrNull() ?: return null
        val exit = entry.exit.trim().uppercase(Locale.US)
        val base = profile.copy(method = method, handshakeVia = "", nat64 = "")
        return when (method) {
            Method.MASQUE, Method.MIM ->
                base.copy(handshakeVia = exit, exitLoc = "")
            Method.GOOL ->
                base.copy(nat64 = exit, exitLoc = "")
            Method.PSIPHON, Method.PSIPHON_ONLY ->
                base.copy(psiphonRegion = exit, exitLoc = "")
            // Tor-only / Zero Trust pick their own exit (circuit /
            // organization gateway): a proven verdict never pins a
            // country onto them, and the profile's own team/auth
            // fields ride along untouched in [base].
            Method.TOR_ONLY, Method.ZERO_TRUST, Method.TOR_REVERSE, Method.PSIPHON_REVERSE ->
                base.copy(psiphonRegion = "", exitLoc = "")
            else -> base
        }
    }
}
