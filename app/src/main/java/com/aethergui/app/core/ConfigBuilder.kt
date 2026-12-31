package com.aethergui.app.core

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Auto / manual config builder.
 *
 * The honesty contract, in one place:
 *  - Only the 13 existing [Method]s are ever built. Nothing new is
 *    invented: a candidate is an ordinary [Profile] the editor could
 *    have produced, steered exactly the way [ProvenRoutes] /
 *    [Countries] steer it (gool -> NAT64 country, masque/mim ->
 *    handshake helper, psiphon -> region).
 *  - A candidate is NEVER saved or selected on hope. It is first run
 *    for real: the bundled core (aether, or Xray for the Xray family)
 *    is spawned on a scratch SOCKS port and a real HTTPS trace is
 *    pushed through that tunnel, then a second confirming trace.
 *    The exit country in the trace answer must match the pinned
 *    country when one was picked. Only a candidate that carried
 *    real traffic twice is saved and selected; failures leave no
 *    profile and no identity files behind.
 *  - Tor / Psiphon-inside-the-tunnel are probed on their OWN exit
 *    proxy ports (1820 / 1821), never on the main port: the main
 *    port is the WARP exit, and calling its country the Tor or
 *    Psiphon exit would be exactly the fake label this app refuses.
 *  - The probe never fetches directly. Every request rides the
 *    candidate's SOCKS port, so the real IP/DNS never leak to a
 *    trace service or a config server from here. (The candidate
 *    core itself dials its gateway/server directly, like any
 *    connect does - that is the tunnel being built, not a leak.)
 *  - A live session is paused first (a probe core's traffic would
 *    otherwise loop into the VPN, and the auxiliary ports would
 *    collide). When every candidate fails or the run is cancelled,
 *    the previous profile is reselected and reconnected in its
 *    previous mode. When a candidate passes, it replaces the old
 *    session. If the person connects something themselves mid-run,
 *    the builder aborts and their session wins - it never fights
 *    the user for the tunnel.
 */
object ConfigBuilder {

    /** Scratch SOCKS port for builder probe cores. Clear of the
     *  session port, the advisor's 18270 and the tor/psiphon binds. */
    const val PROBE_PORT = 18272

    /** One probe race at a time across builder/emergency/connect-best:
     *  they share the scratch SOCKS ports, so two races at once would
     *  measure each other's cores. */
    private val raceGate = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun portFree(port: Int): Boolean = runCatching {
        java.net.ServerSocket().use { socket ->
            socket.reuseAddress = false
            socket.bind(java.net.InetSocketAddress("127.0.0.1", port))
        }
        true
    }.getOrDefault(false)

    /** The home country an "any foreign exit" candidate must leave.
     *  The whole exit-steering design (!IR, the DE helper) is built
     *  around it, so the builder names it the same way. */
    const val HOME_COUNTRY = "IR"

    /** Most candidates one auto run will burn time on. */
    const val MAX_AUTO_CANDIDATES = 9

    /** Most candidates a country-pinned auto run tries. */
    const val MAX_PINNED_CANDIDATES = 6

    enum class Status { PENDING, RUNNING, PASSED, FAILED }

    enum class FailReason {
        /** No trace answer inside the candidate's budget. */
        TIMEOUT,

        /** The core died or reported a fatal line. */
        CORE_FATAL,

        /** Traffic flowed, but the exit landed in another country
         *  than the pinned one. Not saved: a US pick that lands in
         *  DE is not a US config, whatever it carries. */
        WRONG_COUNTRY,

        /** A foreign exit was required and the exit stayed home. */
        EXIT_HOME,

        /** First trace answered, the confirming one did not. */
        UNSTABLE,

        /** The config shape itself is refused (see XrayConfig). */
        UNSUPPORTED,

        /** The advisor owns the scratch port / identity files. */
        BUSY,

        /** The pick itself cannot be built (missing server fields,
         *  a country the method cannot steer to, a bad SNI). */
        INVALID,

        /** The person connected something else mid-run. */
        SUPERSEDED,
    }

    /**
     * One config to prove. [expectedCountry] is the pinned exit
     * ("" = any exit, verified and reported as measured).
     * [requireForeign] additionally refuses a home-country exit -
     * used by the auto ladder's foreign candidates.
     */
    data class Candidate(
        val profile: Profile,
        val expectedCountry: String = "",
        val requireForeign: Boolean = false,
        /** Existing profiles keep their core identity on failure;
         *  generated emergency candidates do not. */
        val preserveIdentity: Boolean = true,
    )

    data class Attempt(
        val candidate: Candidate,
        val status: Status = Status.PENDING,
        /** Measured exit country from the trace answer. */
        val exitCountry: String = "",
        val exitIp: String = "",
        /** Spawn -> first real trace answer, ms. */
        val connectMs: Long = -1,
        /** Round trip of the confirming trace, ms. */
        val steadyMs: Long = -1,
        val fail: FailReason? = null,
        /** Last meaningful core line on a fatal failure (aether
         *  family only; Xray lines can carry server details). */
        val detail: String = "",
    )

    data class BuilderState(
        val running: Boolean = false,
        val attempts: List<Attempt> = emptyList(),
        val finished: Boolean = false,
        val cancelled: Boolean = false,
        /** Set only after a candidate PASSED and was saved. */
        val savedProfileId: String? = null,
        val savedName: String = "",
        val exitCountry: String = "",
        /** True when a previous live session was reconnected
         *  (with the new config on success, the old one on
         *  failure/cancel). */
        val reconnected: Boolean = false,
        /** Whole-run refusal (advisor busy, nothing to try). */
        val refusal: FailReason? = null,
    )

    private val _state = MutableStateFlow(BuilderState())
    val state: StateFlow<BuilderState> = _state.asStateFlow()

    val isRunning: Boolean get() = job?.isActive == true

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO +
            kotlinx.coroutines.CoroutineExceptionHandler { _, throwable ->
                runCatching { CrashGuard.record("config-builder", throwable) }
            },
    )
    private var job: Job? = null

    /** The probe core currently spawned, so [cancel] can kill it
     *  immediately instead of waiting out a blocking trace fetch. */
    @Volatile
    private var currentProcess: Process? = null

    /** Every probe core currently spawned, race waves included, so a
     *  cancel can kill them all at once instead of waiting out a
     *  blocking trace fetch against a live SOCKS port. */
    private val probeProcesses: MutableSet<Process> =
        java.util.Collections.newSetFromMap(
            java.util.concurrent.ConcurrentHashMap<Process, Boolean>(),
        )

    fun cancelProbeProcesses() {
        probeProcesses.forEach { runCatching { it.destroyForcibly() } }
        runCatching { currentProcess?.destroyForcibly() }
    }

    // ------------------------------------------------------------ picks --

    /** Countries the auto ladder can positively steer to: the union
     *  of every method's reachable exits. */
    fun autoCountries(): List<String> =
        (listOf("DE") + Countries.NAT64_CHOICES + Countries.PSIPHON_REGIONS)
            .distinct().sorted()

    /** A fresh candidate profile with its own identity directory. */
    private fun freshProfile(
        method: Method,
        sni: String = "",
        h2: Boolean = false,
        opener: Opener = Opener.AUTO,
    ): Profile = Profile(
        id = UUID.randomUUID().toString(),
        name = "",
        method = method,
        sni = if (method.masqueCarrier) sni else "",
        h2 = h2 && method.masqueCarrier,
        opener = if (method.masqueCarrier && !h2) opener else Opener.AUTO,
    )

    /**
     * Steers [profile] at [country] exactly the way a proven route
     * is applied ([ProvenRoutes.applyToProfile]): gool pins its
     * NAT64, masque/mim pin the handshake helper, psiphon pins its
     * region. Methods that pick their own exit are returned
     * unchanged - for them the country is verify-only.
     */
    fun steer(profile: Profile, country: String): Profile {
        val code = country.trim().uppercase(Locale.US)
        if (code.isEmpty()) return profile
        val entry = Availability.Entry(method = profile.method.name, exit = code)
        return ProvenRoutes.applyToProfile(profile, entry) ?: profile
    }

    private fun candidate(
        method: Method,
        country: String,
        sni: String = "",
        h2: Boolean = false,
        opener: Opener = Opener.AUTO,
        requireForeign: Boolean = country.isNotEmpty(),
    ): Candidate {
        val profile = steer(freshProfile(method, sni, h2, opener), country)
        return Candidate(
            profile = profile.copy(name = defaultName(profile, country)),
            expectedCountry = country.trim().uppercase(Locale.US),
            requireForeign = requireForeign,
        )
    }

    /**
     * The auto ladder. Proven routes ([ProvenRoutes.isProven] -
     * fresh, really carried traffic, really landed in the pinned
     * country) lead, then the curated foreign candidates, then
     * any-exit fallbacks. A pinned [countryPref] keeps only
     * candidates that can actually land there, across SNI variants.
     * Pure: routes and clock are inputs, so the ordering is
     * unit-tested without a device.
     */
    fun autoCandidates(
        countryPref: String,
        routes: Map<String, Availability.Entry>,
        nowMs: Long,
    ): List<Candidate> {
        val pref = countryPref.trim().uppercase(Locale.US)
        val proven = routes.values
            .filter { ProvenRoutes.isProven(it, nowMs) }
            .mapNotNull { entry ->
                val method = runCatching { Method.valueOf(entry.method) }.getOrNull()
                    ?: return@mapNotNull null
                if (method.xrayFamily) return@mapNotNull null
                entry to method
            }
            .sortedBy { it.first.ms }

        fun provenCandidate(entry: Availability.Entry, method: Method): Candidate {
            val base = freshProfile(
                method,
                sni = if (method.masqueCarrier) "chatgpt.com" else "",
            )
            val steered = ProvenRoutes.applyToProfile(base, entry) ?: base
            val expected = entry.exit.trim().uppercase(Locale.US)
            return Candidate(
                profile = steered.copy(name = defaultName(steered, expected)),
                expectedCountry = expected,
                // A proven unpinned route proved traffic, not a
                // foreign exit; requiring one now could only fail
                // the very route that measured well. Its real exit
                // is measured again and shown honestly.
                requireForeign = expected.isNotEmpty(),
            )
        }

        val out = mutableListOf<Candidate>()
        fun add(c: Candidate) {
            val key = listOf(
                c.profile.method.name, c.expectedCountry, c.profile.sni,
                c.profile.h2.toString(), c.profile.opener.name,
            ).joinToString("|")
            if (out.none {
                    listOf(
                        it.profile.method.name, it.expectedCountry, it.profile.sni,
                        it.profile.h2.toString(), it.profile.opener.name,
                    ).joinToString("|") == key
                }
            ) {
                out += c
            }
        }

        if (pref.isNotEmpty()) {
            // Proven routes that already landed in the pinned country.
            proven.filter { it.first.exit.trim().uppercase(Locale.US) == pref }
                .forEach { (entry, method) -> add(provenCandidate(entry, method)) }
            // Every method that can steer there, best SNI first,
            // methods interleaved so one dead method cannot eat the
            // whole budget before a working one is tried.
            val methods = listOf(
                Method.GOOL, Method.MASQUE, Method.MIM,
                Method.PSIPHON_ONLY, Method.PSIPHON,
            ).filter { pref in Countries.exitChoices(it) }
            for (sni in listOf("chatgpt.com", "www.cloudflare.com", "chess.com")) {
                for (method in methods) {
                    add(candidate(method, pref, sni = sni))
                }
            }
            return out.take(MAX_PINNED_CANDIDATES)
        }

        // Tier 1: proven pinned-foreign routes.
        proven.filter { it.first.exit.isNotBlank() }
            .forEach { (entry, method) -> add(provenCandidate(entry, method)) }
        // Tier 2: the curated foreign ladder. gool/US/chatgpt.com
        // leads - the combination asked for by name.
        add(candidate(Method.GOOL, "US", sni = "chatgpt.com"))
        add(candidate(Method.GOOL, "NL", sni = "chatgpt.com"))
        add(candidate(Method.MASQUE, "DE", sni = "chatgpt.com"))
        add(candidate(Method.GOOL, "GB", sni = "chatgpt.com"))
        add(candidate(Method.MIM, "DE", sni = "chatgpt.com"))
        add(candidate(Method.GOOL, "FI", sni = "www.cloudflare.com"))
        add(candidate(Method.PSIPHON_ONLY, "NL"))
        add(candidate(Method.MASQUE, "DE", sni = "www.cloudflare.com"))
        // Tier 3: proven unpinned routes that landed abroad.
        proven.filter {
            it.first.exit.isBlank() &&
                it.first.exitCountry.isNotBlank() &&
                it.first.exitCountry != HOME_COUNTRY
        }.forEach { (entry, method) -> add(provenCandidate(entry, method)) }
        // Tier 4: any-exit fallbacks, foreign ones exhausted first.
        // A working home-exit config, labelled with its real exit,
        // beats no config at all - but it never jumps the queue.
        add(candidate(Method.MASQUE, "", sni = "chatgpt.com", h2 = true, requireForeign = false))
        add(candidate(Method.WG, "", requireForeign = false))
        add(candidate(Method.GOOL_CLASSIC, "", requireForeign = false))
        add(
            candidate(
                Method.MASQUE, "", sni = "www.cloudflare.com",
                opener = Opener.STUN, requireForeign = false,
            ),
        )
        // Tier 5: proven routes that landed home.
        proven.filter {
            it.first.exit.isBlank() && it.first.exitCountry == HOME_COUNTRY
        }.forEach { (entry, method) -> add(provenCandidate(entry, method)) }

        return out.take(MAX_AUTO_CANDIDATES)
    }

    /** Manual pick -> the one candidate to prove. The profile is
     *  steered at [country] here so the sheet cannot forget it. */
    fun manualCandidate(profile: Profile, country: String): Candidate {
        val code = country.trim().uppercase(Locale.US)
        val steered = steer(profile, code)
        val named = if (steered.name.isBlank()) {
            steered.copy(name = defaultName(steered, code))
        } else {
            steered
        }
        return Candidate(profile = named, expectedCountry = code, requireForeign = false)
    }

    /** Why a manual pick cannot even be tried, or null to proceed. */
    fun validateManual(profile: Profile, country: String): FailReason? {
        val code = country.trim().uppercase(Locale.US)
        if (profile.method.xrayFamily) {
            if (profile.xrayAddress.isBlank() ||
                profile.xrayPort !in 1..65535 ||
                profile.xrayId.isBlank()
            ) {
                return FailReason.INVALID
            }
            if (XrayConfig.unsupportedReason(profile) != null) {
                return FailReason.UNSUPPORTED
            }
        }
        // A steering method pinned at a country it cannot reach
        // would only spin the core; refuse it before spawning.
        val choices = Countries.exitChoices(profile.method)
        if (code.isNotEmpty() && choices.isNotEmpty() && code !in choices) {
            return FailReason.INVALID
        }
        if (profile.method.masqueCarrier && profile.sni.isNotBlank() &&
            !isHostname(profile.sni.trim())
        ) {
            return FailReason.INVALID
        }
        if (profile.method.xrayFamily && profile.xraySni.isNotBlank() &&
            !isHostname(profile.xraySni.trim())
        ) {
            return FailReason.INVALID
        }
        return null
    }

    /** Loose hostname shape: labels of letters/digits/hyphens with
     *  at least one dot. Enough to catch a pasted URL or spaces
     *  before the core has to. */
    fun isHostname(value: String): Boolean {
        if (value.length !in 3..253 || !value.contains('.')) return false
        return value.split('.').all { label ->
            label.isNotEmpty() && label.length <= 63 &&
                label.all { it.isLetterOrDigit() || it == '-' } &&
                !label.startsWith('-') && !label.endsWith('-')
        }
    }

    /** Neutral default name: method, pinned country, SNI/server.
     *  Proper names and codes only, so it reads the same in every
     *  language and never mixes scripts. */
    fun defaultName(profile: Profile, country: String): String {
        val parts = mutableListOf(profile.method.methodLabel)
        val code = country.trim().uppercase(Locale.US)
        if (code.isNotEmpty()) parts += code
        when {
            profile.method.xrayFamily ->
                if (profile.xrayAddress.isNotBlank()) parts += profile.xrayAddress.trim()
            profile.sni.isNotBlank() -> parts += profile.sni.trim()
        }
        return parts.joinToString(" · ")
    }

    /** The SOCKS port whose exit IS this method's exit. */
    fun probePortFor(profile: Profile): Int = when (profile.method) {
        Method.TOR -> AetherArgs.TOR_PROXY_PORT
        Method.PSIPHON -> AetherArgs.PSIPHON_PROXY_PORT
        else -> PROBE_PORT
    }

    /** Per-candidate budget handed to the core / probe loop. The
     *  confirming trace is reserved inside it (see probe), so these
     *  are whole-attempt budgets, not first-trace deadlines. */
    fun budgetSecs(profile: Profile): Int = when (profile.method) {
        Method.PSIPHON, Method.PSIPHON_ONLY, Method.PSIPHON_REVERSE -> 150
        Method.TOR, Method.TOR_ONLY, Method.TOR_REVERSE -> 120
        else -> if (profile.method.xrayFamily) 40 else 60
    }

    /**
     * The pass gate over two real trace answers. Null = pass.
     * Pure, so the wrong-country / home-exit / unstable rules are
     * unit-tested directly.
     */
    fun verdict(
        expectedCountry: String,
        requireForeign: Boolean,
        first: IpInfo?,
        confirm: IpInfo?,
    ): FailReason? {
        if (first == null || first.ip.isBlank() || first.loc.isBlank()) {
            return FailReason.TIMEOUT
        }
        val expected = expectedCountry.trim().uppercase(Locale.US)
        val firstLoc = first.loc.trim().uppercase(Locale.US)
        if (expected.isNotEmpty() && firstLoc != expected) {
            return FailReason.WRONG_COUNTRY
        }
        if (requireForeign && firstLoc == HOME_COUNTRY) {
            return FailReason.EXIT_HOME
        }
        if (confirm == null || confirm.ip.isBlank()) {
            return FailReason.UNSTABLE
        }
        val confirmLoc = confirm.loc.trim().uppercase(Locale.US)
        // A confirming answer with no country cannot confirm a
        // foreign/pinned exit; it may have landed home between traces.
        if ((requireForeign || expected.isNotEmpty()) && confirmLoc.isBlank()) {
            return FailReason.UNSTABLE
        }
        if (expected.isNotEmpty() && confirmLoc.isNotEmpty() && confirmLoc != expected) {
            return FailReason.WRONG_COUNTRY
        }
        if (requireForeign && confirmLoc == HOME_COUNTRY) {
            return FailReason.EXIT_HOME
        }
        return null
    }

    // ------------------------------------------------------------- runs --

    /** Auto build: proven routes first, then the curated ladder. */
    fun startAuto(context: Context, countryPref: String) {
        val candidates = autoCandidates(
            countryPref,
            Availability.routes.value,
            System.currentTimeMillis(),
        )
        launch(context, candidates)
    }

    /** Manual build: exactly the one picked candidate. */
    fun startManual(context: Context, candidate: Candidate) {
        launch(context, listOf(candidate))
    }

    /**
     * Cancels the run: the probe core is killed now, nothing is
     * saved, and the previous session is restored by the run's own
     * cleanup before it settles.
     */
    fun cancel() {
        cancelProbeProcesses()
        job?.cancel()
    }

    /** Clears a settled result (sheet dismissed). Never a live run. */
    fun reset() {
        if (!isRunning) _state.value = BuilderState()
    }

    /**
     * Parallel connection race over EXISTING profiles: up to three
     * isolated probe cores (own SOCKS port, own Xray file, own identity
     * directory per profile) run at once; the first to carry two real
     * HTTPS traces through its exit wins and the losers are cancelled
     * and killed. Identities of existing profiles are preserved.
     * Returns null when every racer failed - caller falls back to the
     * ordinary sequential chain, never to a guessed winner.
     */
    suspend fun raceExisting(
        context: Context,
        candidates: List<Candidate>,
    ): Attempt? {
        if (isRunning || NetworkAdvisor.isRunning || candidates.isEmpty()) return null
        if (!raceGate.compareAndSet(false, true)) return null
        try {
        val wave = candidates.distinctBy { it.profile.id }.take(3)
        return supervisorScope {
            val winner = kotlinx.coroutines.CompletableDeferred<Attempt?>()
            val jobs = wave.mapIndexed { index, candidate ->
                async {
                    val attempt = try {
                        probe(
                            context.applicationContext, candidate,
                            portOffset = index,
                            preserveIdentity = candidate.preserveIdentity,
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        null
                    }
                    if (attempt?.status == Status.PASSED) {
                        winner.complete(attempt)
                    }
                    attempt
                }
            }
            launch {
                val attempts = jobs.map { runCatching { it.await() }.getOrNull() }
                if (attempts.none { it?.status == Status.PASSED }) {
                    winner.complete(null)
                }
            }
            try {
                val result = winner.await()
                // Losers are cancelled AND joined before returning:
                // their cores hold the probe/auxiliary ports and
                // identity cleanup, and the next wave - or the real
                // session - must not collide with a dying probe.
                jobs.forEach { it.cancel() }
                withContext(NonCancellable) {
                    val joined = kotlinx.coroutines.withTimeoutOrNull(10_000L) {
                        jobs.forEach { runCatching { it.join() } }
                        true
                    }
                    if (joined == null) {
                        cancelProbeProcesses()
                        kotlinx.coroutines.withTimeoutOrNull(5_000L) {
                            jobs.forEach { runCatching { it.join() } }
                        }
                    }
                }
                result
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    jobs.forEach { it.cancel() }
                    cancelProbeProcesses()
                    kotlinx.coroutines.withTimeoutOrNull(10_000L) {
                        jobs.forEach { runCatching { it.join() } }
                    }
                }
                throw e
            }
        }
        } finally {
            raceGate.set(false)
        }
    }

    /** Result of a rolling race: the proven winner (if any), the
     *  candidates that genuinely failed their probe, and the ones
     *  cancelled only because a winner/deadline stopped the race.
     *  Cancelled is not failed - the caller may race those again. */
    data class RaceOutcome(
        val winner: Attempt? = null,
        val failedIds: Set<String> = emptySet(),
        val cancelledIds: Set<String> = emptySet(),
    )

    private fun auxPortOf(profile: Profile): Int = when (profile.method) {
        Method.TOR -> AetherArgs.TOR_PROXY_PORT
        Method.PSIPHON -> AetherArgs.PSIPHON_PROXY_PORT
        else -> 0
    }

    private fun slowStarter(profile: Profile): Boolean =
        profile.method in setOf(
            Method.TOR, Method.TOR_ONLY, Method.TOR_REVERSE,
            Method.PSIPHON, Method.PSIPHON_ONLY, Method.PSIPHON_REVERSE,
        )

    /**
     * Rolling race for the emergency path: at most [maxConcurrent]
     * isolated probe cores at once, but a finished candidate's slot
     * is refilled immediately instead of waiting for a whole wave.
     * The old wave shape let one Tor/Psiphon bootstrap (120-150s
     * budget) block every later candidate even when the fast racers
     * beside it failed in seconds; here the slow families keep one
     * lane from the start and fast candidates keep flowing through
     * the other lanes. Tor/Psiphon auxiliary-port clashes are a hard
     * rule. The winner gate is unchanged: [probe]'s two real HTTPS
     * traces to the required exit.
     */
    suspend fun raceRolling(
        context: Context,
        candidates: List<Candidate>,
        maxConcurrent: Int = 3,
        deadlineMs: Long = 8L * 60_000L,
        onAttempt: (Candidate, Status, String) -> Unit = { _, _, _ -> },
    ): RaceOutcome {
        if (isRunning || NetworkAdvisor.isRunning || candidates.isEmpty()) {
            return RaceOutcome()
        }
        if (!raceGate.compareAndSet(false, true)) return RaceOutcome()
        try {
        val pool = candidates.distinctBy { it.profile.id }.toMutableList()
        val failed = mutableSetOf<String>()
        val deadline = System.currentTimeMillis() + deadlineMs.coerceAtLeast(1_000L)
        return supervisorScope {
            data class Running(
                val candidate: Candidate,
                val slot: Int,
                val job: Deferred<Attempt?>,
            )

            val running = mutableListOf<Running>()
            var slowLaunched = false
            var winner: Attempt? = null

            fun launchNext(): Boolean {
                if (running.size >= maxConcurrent.coerceIn(1, 4) || pool.isEmpty()) {
                    return false
                }
                val busyAux = running.map { auxPortOf(it.candidate.profile) }
                    .filter { it != 0 }.toSet()
                val eligible = pool.filter { candidate ->
                    val aux = auxPortOf(candidate.profile)
                    aux == 0 || aux !in busyAux
                }
                if (eligible.isEmpty()) return false
                // One lane belongs to a slow starter from the very
                // beginning; after that, queue order decides.
                val pick = if (!slowLaunched) {
                    eligible.firstOrNull { slowStarter(it.profile) }
                        ?: eligible.first()
                } else {
                    eligible.first()
                }
                pool.remove(pick)
                if (slowStarter(pick.profile)) slowLaunched = true
                val usedSlots = running.map { it.slot }.toSet()
                val slot = (0 until maxConcurrent.coerceIn(1, 4))
                    .first { it !in usedSlots }
                onAttempt(pick, Status.RUNNING, "")
                val job = async {
                    try {
                        probe(
                            context.applicationContext, pick,
                            portOffset = slot,
                            preserveIdentity = pick.preserveIdentity,
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        null
                    }
                }
                running += Running(pick, slot, job)
                return true
            }

            try {
                while (winner == null && (running.isNotEmpty() || pool.isNotEmpty())) {
                    while (launchNext()) {
                        // Fill every free lane.
                    }
                    if (running.isEmpty()) break
                    val remaining = deadline - System.currentTimeMillis()
                    if (remaining <= 0) break
                    val finished = kotlinx.coroutines.withTimeoutOrNull(remaining) {
                        select<Running> {
                            running.forEach { entry ->
                                entry.job.onAwait { entry }
                            }
                        }
                    } ?: break
                    running.remove(finished)
                    val attempt = runCatching { finished.job.await() }.getOrNull()
                    if (attempt?.status == Status.PASSED) {
                        winner = attempt
                        onAttempt(
                            finished.candidate, Status.PASSED, attempt.exitCountry,
                        )
                    } else {
                        failed += finished.candidate.profile.id
                        onAttempt(finished.candidate, Status.FAILED, "")
                    }
                }
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    running.forEach { it.job.cancel() }
                    cancelProbeProcesses()
                    kotlinx.coroutines.withTimeoutOrNull(10_000L) {
                        running.forEach { runCatching { it.job.join() } }
                    }
                }
                throw e
            }
            val cancelled = running.map { it.candidate.profile.id }.toSet()
            running.forEach { it.job.cancel() }
            withContext(NonCancellable) {
                val joined = kotlinx.coroutines.withTimeoutOrNull(10_000L) {
                    running.forEach { runCatching { it.job.join() } }
                    true
                }
                if (joined == null) {
                    cancelProbeProcesses()
                    kotlinx.coroutines.withTimeoutOrNull(5_000L) {
                        running.forEach { runCatching { it.job.join() } }
                    }
                }
            }
            RaceOutcome(
                winner = winner,
                failedIds = failed,
                cancelledIds = cancelled,
            )
        }
        } finally {
            raceGate.set(false)
        }
    }

    private fun launch(context: Context, candidates: List<Candidate>) {
        if (isRunning) return
        if (candidates.isEmpty()) {
            _state.value = BuilderState(finished = true, refusal = FailReason.INVALID)
            return
        }
        // The advisor's probe cores share the scratch-port /
        // identity-file world; two probe families at once would
        // measure each other, not the network.
        if (NetworkAdvisor.isRunning || EmergencyConnection.isRunning) {
            _state.value = BuilderState(finished = true, refusal = FailReason.BUSY)
            return
        }
        val appContext = context.applicationContext
        val priorState = ConnectionManager.state.value
        val priorLive = priorState == ConnectionState.CONNECTED ||
            priorState == ConnectionState.CONNECTING
        val priorMode = ConnectionManager.activeMode
            ?: ConnectionManager.settings.settings.value.defaultMode
        val priorProfileId = ConnectionManager.settings.settings.value.activeProfileId

        _state.value = BuilderState(
            running = true,
            attempts = candidates.map { Attempt(it) },
        )
        job = scope.launch {
            var saved: Profile? = null
            var savedExit = ""
            var superseded = false
            try {
                // A TCP batch dialling through the session we are
                // about to pause would record verdicts about a
                // tunnel that no longer exists.
                ProfileTester.cancel()
                if (priorLive || Engines.running() ||
                    ConnectionManager.state.value == ConnectionState.DISCONNECTING
                ) {
                    AetherProcess.append(
                        "[*] config builder: pausing the current session to test candidates",
                    )
                    ConnectionManager.disconnect(appContext)
                    waitDisconnected()
                }
                for ((index, candidate) in candidates.withIndex()) {
                    // The person connected something themselves:
                    // their session wins, the builder stands down
                    // and restores nothing over it.
                    if (ConnectionManager.state.value != ConnectionState.DISCONNECTED) {
                        superseded = true
                        markRemaining(index, FailReason.SUPERSEDED)
                        break
                    }
                    publishAttempt(index, Attempt(candidate, Status.RUNNING))
                    val attempt = probe(appContext, candidate)
                    publishAttempt(index, attempt)
                    if (attempt.status == Status.PASSED) {
                        saved = attempt.candidate.profile
                        savedExit = attempt.exitCountry
                        break
                    }
                }
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    restorePrior(appContext, priorLive, priorMode, priorProfileId)
                    _state.update {
                        it.copy(
                            running = false,
                            finished = true,
                            cancelled = true,
                            reconnected = priorLive,
                            attempts = it.attempts.map { a ->
                                if (a.status == Status.RUNNING) {
                                    a.copy(status = Status.FAILED)
                                } else {
                                    a
                                }
                            },
                        )
                    }
                }
                throw e
            } catch (t: Throwable) {
                runCatching { CrashGuard.record("config-builder", t) }
            }

            // Settle: save+select ONLY on a proven pass.
            val winner = saved
            if (winner != null &&
                ConnectionManager.state.value != ConnectionState.DISCONNECTED
            ) {
                // Passed, but the person connected something else
                // while it was proving itself: do not save over
                // their session or select away from it.
                superseded = true
            }
            if (winner != null && !superseded &&
                ConnectionManager.state.value == ConnectionState.DISCONNECTED
            ) {
                val stored = ConnectionManager.profiles.add(winner)
                ConnectionManager.setActiveProfile(stored.id)
                AetherProcess.append(
                    "[+] config builder: ${stored.name} proven " +
                        "(exit $savedExit) - saved and selected",
                )
                if (priorLive) ConnectionManager.connect(appContext, priorMode)
                _state.update {
                    it.copy(
                        running = false,
                        finished = true,
                        savedProfileId = stored.id,
                        savedName = stored.name,
                        exitCountry = savedExit,
                        reconnected = priorLive,
                    )
                }
            } else {
                // Failure, refusal or superseded: nothing was saved,
                // the previous session comes back as it was. A
                // superseded run restores nothing - the person's
                // own new session is already the truth.
                if (!superseded) {
                    restorePrior(appContext, priorLive, priorMode, priorProfileId)
                }
                _state.update {
                    it.copy(
                        running = false,
                        finished = true,
                        reconnected = priorLive && !superseded,
                        refusal = if (superseded) FailReason.SUPERSEDED else it.refusal,
                    )
                }
            }
        }
    }

    private fun restorePrior(
        context: Context,
        priorLive: Boolean,
        priorMode: TrafficMode,
        priorProfileId: String?,
    ) {
        if (!priorLive) return
        if (ConnectionManager.state.value != ConnectionState.DISCONNECTED) return
        priorProfileId?.let { ConnectionManager.setActiveProfile(it) }
        AetherProcess.append(
            "[*] config builder: restoring the previous connection",
        )
        ConnectionManager.connect(context, priorMode)
    }

    private suspend fun waitDisconnected() {
        val deadline = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < deadline) {
            if (ConnectionManager.state.value == ConnectionState.DISCONNECTED &&
                !Engines.running()
            ) {
                return
            }
            delay(250)
        }
    }

    private fun publishAttempt(index: Int, attempt: Attempt) {
        _state.update { s ->
            s.copy(
                attempts = s.attempts.mapIndexed { i, a ->
                    if (i == index) attempt else a
                },
            )
        }
    }

    private fun markRemaining(fromIndex: Int, fail: FailReason) {
        _state.update { s ->
            s.copy(
                attempts = s.attempts.mapIndexed { i, a ->
                    if (i >= fromIndex && a.status == Status.PENDING) {
                        a.copy(status = Status.FAILED, fail = fail)
                    } else {
                        a
                    }
                },
            )
        }
    }

    // ------------------------------------------------------------ probe --

    /**
     * Runs one candidate for real and judges it. The core is
     * spawned on the scratch port with the candidate's own identity
     * directory; two real traces through its SOCKS exit decide.
     * On any failure the identity directory is removed with the
     * candidate - a failed build leaves no trace in the profile
     * list or on disk. Cancellation kills the core and cleans up
     * the same way, then rethrows.
     */
    private suspend fun probe(
        context: Context,
        candidate: Candidate,
        portOffset: Int = 0,
        preserveIdentity: Boolean = false,
    ): Attempt =
        withContext(Dispatchers.IO) {
            val profile = candidate.profile
            val socksPort = PROBE_PORT + portOffset
            val port = when (profile.method) {
                Method.TOR, Method.PSIPHON -> probePortFor(profile)
                else -> socksPort
            }
            val budget = budgetSecs(profile)
            val logs = ArrayDeque<String>()
            val fatal = java.util.concurrent.atomic.AtomicReference<String?>(null)
            var proc: Process? = null
            var xrayConfigFile: File? = null
            var passed = false
            try {
                // Port-ownership proof: if something already listens
                // on the scratch/aux port, a passing trace could
                // belong to that stale core, not this candidate.
                val auxPort = auxPortOf(profile)
                if (!portFree(socksPort) || (auxPort != 0 && !portFree(auxPort))) {
                    return@withContext Attempt(
                        candidate, Status.FAILED, fail = FailReason.BUSY,
                    )
                }
                val command: List<String>
                val env = mutableMapOf(
                    "HOME" to context.filesDir.absolutePath,
                    "TMPDIR" to context.cacheDir.absolutePath,
                    AetherProcess.ownerEnv to android.os.Process.myPid().toString(),
                )
                if (profile.method.xrayFamily) {
                    if (!XrayProcess.available(context)) {
                        return@withContext Attempt(
                            candidate, Status.FAILED, fail = FailReason.UNSUPPORTED,
                        )
                    }
                    // Own temp file, deleted in finally: it carries
                    // the server credentials. Unique per probe, so a
                    // previous wave's file can never be read by this
                    // core or left behind by a killed one. The saved
                    // chain hop is resolved exactly as at connect:
                    // proving the direct shape and then connecting
                    // the chained one would prove the wrong route.
                    val hop = ConnectionManager.profiles.byId(profile.chainProfileId)
                        ?.takeIf { XrayConfig.unsupportedReason(it) == null }
                    val file = File(
                        context.cacheDir,
                        "builder-xray-$portOffset-${UUID.randomUUID()}.json",
                    )
                    file.writeText(
                        XrayConfig.configJson(profile, socksPort, false, hop),
                    )
                    xrayConfigFile = file
                    command = listOf(
                        XrayProcess.corePath(context), "run", "-c", file.absolutePath,
                    )
                } else {
                    val settings = ConnectionManager.settings.settings.value.copy(
                        socksPort = socksPort,
                        socksBindAll = false,
                        startupSecs = budget,
                        quickReconnect = false,
                        staticIp = false,
                        argsExtra = "",
                        strictDataCheck = true,
                    )
                    val args = AetherArgs.build(profile, settings, context.filesDir)
                        .toMutableList()
                    // Pin the auxiliary exit proxies to loopback on
                    // their known ports for the probe only; the
                    // saved profile keeps the core defaults.
                    when (profile.method) {
                        Method.TOR ->
                            args += listOf("--tor-bind", "127.0.0.1:${AetherArgs.TOR_PROXY_PORT}")
                        Method.PSIPHON ->
                            args += listOf(
                                "--psiphon-bind",
                                "127.0.0.1:${AetherArgs.PSIPHON_PROXY_PORT}",
                            )
                        else -> {}
                    }
                    env.putAll(AetherArgs.envFor(settings, profile))
                    command = listOf(
                        File(context.applicationInfo.nativeLibraryDir, "libaether.so")
                            .absolutePath,
                    ) + args
                }

                val pb = ProcessBuilder(command).redirectErrorStream(true)
                pb.environment().putAll(env)
                proc = pb.start()
                proc?.let { probeProcesses += it }
                if (portOffset == 0) currentProcess = proc
                val startedAt = System.currentTimeMillis()
                val drain = Thread({
                    try {
                        proc!!.inputStream.bufferedReader(Charsets.UTF_8).forEachLine { line ->
                            synchronized(logs) {
                                if (logs.size >= 120) logs.removeFirst()
                                logs.addLast(line)
                            }
                            val l = line.lowercase(Locale.US)
                            if (l.contains("no usable masque gateway") ||
                                l.contains("no usable warp endpoint") ||
                                l.contains("no usable wireguard endpoint") ||
                                l.contains("tunnel startup timed out") ||
                                l.contains("address already in use") ||
                                l.contains("fatal") || l.contains("panic")
                            ) {
                                fatal.compareAndSet(null, line)
                            }
                        }
                    } catch (_: Throwable) {
                    }
                }, "builder-probe-${profile.method.name.lowercase(Locale.US)}")
                drain.isDaemon = true
                drain.start()

                // The confirming trace is reserved inside the budget:
                // a first answer at the last second with no time to
                // confirm it is not a pass.
                val deadline = startedAt + budget * 1000L
                val firstDeadline = deadline - 9_000L
                var first: IpInfo? = null
                var firstAt = 0L
                delay(700)
                while (isActive && System.currentTimeMillis() < firstDeadline) {
                    if (fatal.get() != null) break
                    if (!proc.isAlive) break
                    val remaining = (firstDeadline - System.currentTimeMillis())
                        .coerceIn(1_000L, 5_000L).toInt()
                    val info = IpInfoFetcher.fetchAny(port, timeoutMs = remaining)
                    if (info != null && info.ip.isNotBlank() && info.loc.isNotBlank()) {
                        first = info
                        firstAt = System.currentTimeMillis()
                        break
                    }
                    // An answer without a country proves traffic but
                    // not the exit; keep polling inside the budget
                    // rather than passing or failing on half a fact.
                    if (fatal.get() != null || !proc.isAlive) break
                    delay(800)
                }

                if (first == null) {
                    val died = fatal.get() != null || !proc.isAlive
                    return@withContext Attempt(
                        candidate = candidate,
                        status = Status.FAILED,
                        fail = if (died) FailReason.CORE_FATAL else FailReason.TIMEOUT,
                        detail = if (profile.method.xrayFamily) {
                            ""
                        } else {
                            (fatal.get() ?: synchronized(logs) { logs.lastOrNull() } ?: "")
                                .take(160)
                        },
                    )
                }

                // Second real trace on the same tunnel: one answer
                // can be luck, two are a working config.
                delay(600)
                val confirmStarted = System.currentTimeMillis()
                val confirmBudget = (deadline - confirmStarted)
                    .coerceIn(2_000L, 8_000L).toInt()
                val confirm = IpInfoFetcher.fetchAny(port, timeoutMs = confirmBudget)
                val steadyMs = System.currentTimeMillis() - confirmStarted
                val fail = verdict(
                    candidate.expectedCountry,
                    candidate.requireForeign,
                    first,
                    confirm,
                )
                passed = fail == null
                Attempt(
                    candidate = candidate,
                    status = if (passed) Status.PASSED else Status.FAILED,
                    exitCountry = first.loc.trim().uppercase(Locale.US),
                    exitIp = first.ip,
                    connectMs = firstAt - startedAt,
                    steadyMs = if (confirm != null && confirm.ip.isNotBlank()) steadyMs else -1,
                    fail = fail,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Attempt(
                    candidate = candidate,
                    status = Status.FAILED,
                    fail = FailReason.CORE_FATAL,
                    detail = if (profile.method.xrayFamily) {
                        ""
                    } else {
                        (t.message ?: t.javaClass.simpleName).take(160)
                    },
                )
            } finally {
                withContext(NonCancellable) {
                    runCatching {
                        proc?.destroy()
                        if (proc != null && !proc.waitFor(2, TimeUnit.SECONDS)) {
                            proc.destroyForcibly()
                            proc.waitFor(2, TimeUnit.SECONDS)
                        }
                    }
                    proc?.let { probeProcesses -= it }
                    if (currentProcess === proc) currentProcess = null
                    runCatching { xrayConfigFile?.delete() }
                    if (!passed && !preserveIdentity && !profile.method.xrayFamily) {
                        // The candidate was never saved; its
                        // registration goes with it.
                        runCatching {
                            val dir = AetherArgs.identityDir(context.filesDir, profile.id)
                            dir.listFiles()?.forEach { it.delete() }
                            dir.delete()
                        }
                    }
                }
            }
        }
}
