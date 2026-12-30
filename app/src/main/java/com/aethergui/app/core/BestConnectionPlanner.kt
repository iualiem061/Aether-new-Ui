package com.aethergui.app.core

import java.util.Locale

/**
 * Priority 1: the unified one-tap "best connection" planner.
 *
 * Until now the three measured truths lived on three screens and never
 * met: the advisor's traffic-proven Aether routes (Home suggestion,
 * [ProvenRoutes]), the batch tester's fastest Xray config (Profiles,
 * [ProfileTester.fastestProfile]) and the advisor apply path. This
 * planner merges them into ONE ranked chain the one-tap button and the
 * auto-failover state machine ([AutoFailoverMachine]) both consume.
 *
 * The honesty rule is the whole design - a candidate may only enter
 * the chain on measured evidence, and the evidence kinds are never
 * silently equated:
 *
 *  1. [Evidence.MEMORY_TRAFFIC_PROVEN] - this exact target carried
 *     real, gate-verified traffic on THIS network before
 *     ([NetworkRouteMemory], keyed by a salted hash of the network
 *     identity). Strongest evidence there is for this line.
 *  2. [Evidence.ROUTE_TRAFFIC_PROVEN] - an advisor probe really pushed
 *     a request through this Aether route and, when an exit was
 *     pinned, really landed in that country ([ProvenRoutes.isProven]:
 *     fresh, ok, correctly landed). Stale or wrong-country verdicts
 *     are excluded exactly as the Home highlight excludes them.
 *  3. [Evidence.CONFIG_TCP_MEASURED] - a fresh batch-tester TCP
 *     handshake verdict for an Xray config. This proves the server
 *     endpoint answers TCP; it does NOT prove the tunnel carries
 *     traffic (a dead Shadowsocks server answers its greeting too),
 *     so it ranks below every traffic-proven candidate no matter how
 *     small its millisecond number is. Comparing a 40 ms TCP dial
 *     against a 900 ms steady tunnel trace and calling the dial
 *     "fastest" would be a guessed highlight.
 *
 * Within one evidence tier candidates sort by their measured time
 * (unknown times last), then by freshness. When nothing measured
 * exists the plan is empty with an explicit [EmptyReason] - the UI
 * must show "run the advisor / test configs" instead of highlighting
 * a guess. Pure logic, no Android types: unit-tested directly.
 */
object BestConnectionPlanner {

    enum class Evidence {
        /** Gate-verified traffic on this network in a past session. */
        MEMORY_TRAFFIC_PROVEN,

        /** Advisor probe carried a real request through this route. */
        ROUTE_TRAFFIC_PROVEN,

        /** Fresh TCP handshake to the config's server; reachability only. */
        CONFIG_TCP_MEASURED,
    }

    enum class TargetKind { AETHER_ROUTE, PROFILE }

    /** Why a plan has no candidate - the UI localizes these, never guesses. */
    enum class EmptyReason {
        NO_PROFILES,
        NO_MEASURED_EVIDENCE,
        ALL_EVIDENCE_STALE_OR_FAILED,
        NO_AETHER_BASE_PROFILE,
    }

    /**
     * One launchable candidate. [profile] is the exact profile to
     * launch: for an Aether route it is the base profile with the
     * proven route applied ([ProvenRoutes.applyToProfile] mirrors the
     * probed handshake helper / NAT64 / region), and
     * [requiresProfileUpsert] tells the caller that launching means
     * persisting that applied profile first - the same mutation the
     * Home suggestion's Apply button already performs.
     */
    data class Candidate(
        /** Stable identity across replans: "route:METHOD|EXIT" / "profile:<id>". */
        val targetKey: String,
        val kind: TargetKind,
        val profile: Profile,
        val evidence: Evidence,
        /** Measured milliseconds for [evidence]; null = proven but untimed. */
        val measuredMs: Long?,
        /** When the evidence was measured, epoch ms. */
        val measuredAtMs: Long,
        /** Exit country the evidence really landed in, "" when unpinned/unknown. */
        val exitCountry: String = "",
        /** Bounded wait for this attempt before failover moves on. */
        val attemptTimeoutMs: Long,
        val requiresProfileUpsert: Boolean = false,
        /** Per-network composite score (lower better); null = no history. */
        val performanceScore: Double? = null,
    )

    data class Plan(
        val candidates: List<Candidate> = emptyList(),
        val emptyReason: EmptyReason? = null,
    ) {
        val best: Candidate? get() = candidates.firstOrNull()

        /** Only a measured candidate may ever be highlighted as "best". */
        val highlightable: Boolean get() = best != null
    }

    /**
     * The per-network memory verdict for the current network, mapped
     * from [NetworkRouteMemory.Record] by the caller so this planner
     * stays free of storage types.
     */
    data class RememberedEvidence(
        val targetKey: String,
        val profileId: String,
        val method: Method,
        val successes: Int,
        val consecutiveFailures: Int,
        val lastSuccessAtMs: Long,
        val ewmaLatencyMs: Long = -1,
        val sample: PerformanceEngine.RouteSample? = null,
    )

    data class Inputs(
        val profiles: List<Profile>,
        val routes: Map<String, Availability.Entry>,
        val health: Map<String, ProfileTester.ProfileHealth>,
        val activeProfileId: String? = null,
        val remembered: RememberedEvidence? = null,
        val rememberedRoutes: List<RememberedEvidence> = emptyList(),
        val nowMs: Long = System.currentTimeMillis(),
        /** Targets to leave out (e.g. the one that just failed). */
        val excludeTargetKeys: Set<String> = emptySet(),
        val maxCandidates: Int = MAX_CANDIDATES,
    )

    /** Chain length cap: enough fallbacks to matter, few enough to end. */
    const val MAX_CANDIDATES = 5

    /** At most this many advisor routes per chain, so configs keep a slot. */
    const val MAX_ROUTE_CANDIDATES = 3

    /**
     * How long a remembered on-this-network success stays tier-1
     * evidence. Longer than the 48 h route highlight because the
     * network identity itself matched; a failure since the success
     * demotes it immediately regardless of age.
     */
    const val MEMORY_TTL_MS = 14L * 24 * 60 * 60 * 1000

    fun routeTargetKey(method: Method, exit: String): String =
        "route:${method.name}|${exit.trim().uppercase(Locale.US)}"

    fun profileTargetKey(profileId: String): String = "profile:$profileId"

    /** Bounded attempt wait per method family; Psiphon/Tor warm up slowly. */
    fun attemptTimeoutMs(profile: Profile): Long = when {
        profile.method.xrayFamily -> 60_000L
        profile.method == Method.PSIPHON || profile.method == Method.PSIPHON_ONLY -> 240_000L
        profile.method == Method.TOR -> 180_000L
        else -> 120_000L
    }

    fun plan(inputs: Inputs): Plan {
        if (inputs.profiles.isEmpty()) return Plan(emptyReason = EmptyReason.NO_PROFILES)
        val now = inputs.nowMs
        val byId = inputs.profiles.associateBy { it.id }
        val candidates = mutableListOf<Candidate>()
        var sawAnyEvidence = false
        var sawProvenRouteWithoutBase = false

        // -- Tier 1: remembered traffic proof on this network. -------
        val memories = (listOfNotNull(inputs.remembered) + inputs.rememberedRoutes)
            .distinctBy { it.targetKey }
        for (memory in memories) {
            sawAnyEvidence = true
            val profile = byId[memory.profileId]
            val fresh = memory.lastSuccessAtMs > 0 &&
                now - memory.lastSuccessAtMs <= MEMORY_TTL_MS
            // A failure after the last success, an edited profile whose
            // method no longer matches the record, or a config the core
            // now refuses all demote the memory: it stops being proof.
            if (profile != null && fresh && memory.successes >= 1 &&
                memory.consecutiveFailures == 0 && profile.method == memory.method &&
                launchable(profile)
            ) {
                candidates += Candidate(
                    targetKey = memory.targetKey,
                    kind = TargetKind.PROFILE,
                    profile = profile,
                    evidence = Evidence.MEMORY_TRAFFIC_PROVEN,
                    measuredMs = memory.ewmaLatencyMs.takeIf { it > 0 },
                    measuredAtMs = memory.lastSuccessAtMs,
                    attemptTimeoutMs = attemptTimeoutMs(profile),
                    performanceScore = memory.sample?.let {
                        PerformanceEngine.routeScore(it, now)
                    },
                )
            }
        }

        val scoreByTarget = memories.associate { memory ->
            memory.targetKey to memory.sample?.let {
                PerformanceEngine.routeScore(it, now)
            }
        }
        val scoreByProfile = memories.associate { memory ->
            memory.profileId to memory.sample?.let {
                PerformanceEngine.routeScore(it, now)
            }
        }

        // -- Tier 2: traffic-proven advisor routes. ------------------
        // A route needs an existing Aether-family profile to land on.
        // Applying it onto an Xray config would silently rewrite the
        // user's server config into a MASQUE profile, so Xray profiles
        // are never a route base; with no Aether profile the route is
        // honestly unlaunchable, not invented into a new profile.
        val base = routeBase(inputs.profiles, inputs.activeProfileId)
        val provenRoutes = inputs.routes.values
            .filter { ProvenRoutes.isProven(it, now) }
            .sortedBy { it.ms }
        if (inputs.routes.isNotEmpty()) sawAnyEvidence = true
        for (entry in provenRoutes) {
            val method = runCatching { Method.valueOf(entry.method) }.getOrNull() ?: continue
            if (method.xrayFamily) continue
            if (base == null) {
                sawProvenRouteWithoutBase = true
                continue
            }
            val applied = ProvenRoutes.applyToProfile(base, entry) ?: continue
            candidates += Candidate(
                targetKey = routeTargetKey(method, entry.exit),
                kind = TargetKind.AETHER_ROUTE,
                profile = applied,
                evidence = Evidence.ROUTE_TRAFFIC_PROVEN,
                measuredMs = entry.ms.takeIf { it > 0 },
                measuredAtMs = entry.at,
                exitCountry = entry.exitCountry.trim().uppercase(Locale.US),
                attemptTimeoutMs = attemptTimeoutMs(applied),
                requiresProfileUpsert = applied != base,
                performanceScore = scoreByTarget[routeTargetKey(method, entry.exit)]
                    ?: scoreByProfile[applied.id],
            )
        }

        // -- Tier 3: fresh TCP-measured Xray configs. ----------------
        // rankCandidates owns the freshness/route rules (answered
        // only incl. VERY_SLOW, one route, <=30 min); the planner
        // only re-tiers them.
        if (inputs.health.isNotEmpty()) sawAnyEvidence = true
        val measuredConfigs = ProfileTester.rankCandidates(
            inputs.profiles.filter { it.method.xrayFamily },
            inputs.health,
            nowMs = now,
        )
        for (profile in measuredConfigs) {
            if (!launchable(profile)) continue
            val verdict = inputs.health[profile.id] ?: continue
            candidates += Candidate(
                targetKey = profileTargetKey(profile.id),
                kind = TargetKind.PROFILE,
                profile = profile,
                evidence = Evidence.CONFIG_TCP_MEASURED,
                measuredMs = verdict.latencyMs,
                measuredAtMs = verdict.testedAt,
                attemptTimeoutMs = attemptTimeoutMs(profile),
                performanceScore = scoreByTarget[profileTargetKey(profile.id)]
                    ?: scoreByProfile[profile.id],
            )
        }

        val ranked = candidates
            .filter { it.targetKey !in inputs.excludeTargetKeys }
            .sortedWith(
                compareBy<Candidate> { it.evidence.ordinal }
                    .thenBy { it.performanceScore ?: Double.MAX_VALUE }
                    .thenBy { it.measuredMs ?: Long.MAX_VALUE }
                    .thenByDescending { it.measuredAtMs }
                    .thenBy { it.targetKey },
            )
            // One launch signature once: a remembered profile that is
            // already the applied route, or the same route reached via
            // two evidence kinds, must not burn two failover attempts
            // on the identical launch. The higher tier (sorted first)
            // is the one kept.
            .distinctBy { launchSignature(it.profile) }

        val chain = mutableListOf<Candidate>()
        var routeCount = 0
        for (candidate in ranked) {
            if (chain.size >= inputs.maxCandidates.coerceAtLeast(1)) break
            if (candidate.kind == TargetKind.AETHER_ROUTE) {
                if (routeCount >= MAX_ROUTE_CANDIDATES) continue
                routeCount++
            }
            chain += candidate
        }

        if (chain.isNotEmpty()) return Plan(candidates = chain)
        return Plan(
            emptyReason = when {
                sawProvenRouteWithoutBase -> EmptyReason.NO_AETHER_BASE_PROFILE
                sawAnyEvidence -> EmptyReason.ALL_EVIDENCE_STALE_OR_FAILED
                else -> EmptyReason.NO_MEASURED_EVIDENCE
            },
        )
    }

    /** The profile a proven route lands on: active Aether profile first. */
    private fun routeBase(profiles: List<Profile>, activeProfileId: String?): Profile? {
        val aether = profiles.filter { !it.method.xrayFamily }
        return aether.firstOrNull { it.id == activeProfileId }
            ?: aether.firstOrNull { it.favorite }
            ?: aether.firstOrNull()
    }

    /** A profile the core can actually start; mirrors Engines' refusals. */
    private fun launchable(profile: Profile): Boolean {
        if (!profile.method.xrayFamily) return true
        if (profile.xrayAddress.isBlank() || profile.xrayPort <= 0 ||
            profile.xrayId.isBlank()
        ) {
            return false
        }
        return XrayConfig.unsupportedReason(profile) == null
    }

    private fun launchSignature(profile: Profile): String = listOf(
        profile.id,
        profile.method.name,
        profile.handshakeVia.trim().uppercase(Locale.US),
        profile.nat64.trim().uppercase(Locale.US),
        profile.psiphonRegion.trim().uppercase(Locale.US),
        profile.xrayAddress.trim().lowercase(Locale.US),
        profile.xrayPort.toString(),
    ).joinToString("|")
}

/** Outcome of the one-tap entry point; the UI localizes, never guesses. */
sealed interface OneTapOutcome {
    val plan: BestConnectionPlanner.Plan

    /** The chain started; [candidate] is the attempt now launching. */
    data class Started(
        override val plan: BestConnectionPlanner.Plan,
        val candidate: BestConnectionPlanner.Candidate,
        /** True when the best candidate is the session already live. */
        val alreadyConnected: Boolean = false,
    ) : OneTapOutcome

    /** Nothing measured to launch - offer advisor/test, highlight nothing. */
    data class NoEvidence(override val plan: BestConnectionPlanner.Plan) : OneTapOutcome

    /** VPN consent is missing; ask, then call the one-tap entry again. */
    data class NeedsVpnConsent(override val plan: BestConnectionPlanner.Plan) : OneTapOutcome
}
