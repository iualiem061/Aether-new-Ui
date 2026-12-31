package com.aethergui.app.core

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * v1.0.21, Feature C: the batch tester.
 *
 * The honesty rule first: this is a TCP HANDSHAKE test, not a tunnel test -
 * the UI says so ("TCP test"). An Xray-family profile is dialed at its
 * server:port; an aether-family profile with a pinned peer is dialed there;
 * an aether profile that lets the core scan its own endpoint gets UNKNOWN
 * ("endpoint is found at connect") - no number is ever invented for it. The
 * ACTIVE profile of a live session is not dialled at all: the health
 * (dial routing/leak rules live on dialOnce below)
 * monitor's real end-to-end round trip is the best data there is, and
 * spawning a second core inside a live tunnel is architecturally forbidden.
 *
 * Probes run in parallel with bounded concurrency ([parallelismFor]:
 * never more than 12 endpoint probes at once - more than that and the
 * probes contend with each other and inflate the very delay they
 * measure). Public lists repeat the same CDN endpoint across dozens of
 * configs, so the batch dedupes by endpoint: one probe, every config
 * sharing that endpoint gets the same measured verdict - a 500-config
 * sweep is really ~50 probes.
 *
 * Every endpoint is measured the [DelayMeasure] way: one warm-up dial
 * (excluded) plus three measured dials, median reported - never the
 * flattering minimum. DNS resolution happens OUTSIDE the timed section
 * on the direct route (the name is resolved once, then only the TCP
 * connect to the resolved address is timed); on the via-tunnel route
 * the name stays a domain form resolved at the exit (local resolution
 * would leak DNS), and the excluded warm-up absorbs that exit-side
 * resolution so the measured dials are handshake delay.
 *
 * The ROUTE is part of the verdict ([ProbeRoute]): a number measured
 * direct and a number measured through the live tunnel are different
 * quantities, so the badge names its route and ranking never mixes
 * routes. The route is captured once per batch - if the tunnel drops
 * mid-sweep the remaining via-tunnel dials fail honestly instead of
 * silently going direct and leaking the real IP.
 *
 * A slow answer is still an answer: >300 ms is [HealthState.VERY_SLOW]
 * with its real number, and only a true no-answer is
 * [HealthState.DEAD]. Verdicts persist so badges survive a process
 * kill, but they expire after 30 minutes ([STALE_AFTER_MS]) - a
 * persisted badge older than that is dropped, never shown as current.
 */
object ProfileTester {

    enum class HealthState {
        OK, SLOW,

        /** Answered, but slower than [THRESHOLD_SLOW_MS]. Reachable -
         *  it keeps its real number and stays rankable; only a true
         *  no-answer is [DEAD]. */
        VERY_SLOW,

        /** No answer at all. Never carries a number. */
        DEAD, UNKNOWN,

        /** The core refuses this config outright (plaintext public
         *  VLESS/Trojan): never dialled, never counted healthy, and
         *  no TCP number is invented for a tunnel that cannot start. */
        UNSUPPORTED,
    }

    /** How a verdict's number was measured. Direct and via-tunnel
     *  delays are different quantities and are never ranked together. */
    enum class ProbeRoute { DIRECT, VIA_TUNNEL, LIVE_TUNNEL }

    @Serializable
    data class ProfileHealth(
        val profileId: String,
        val latencyMs: Long? = null,
        val state: String = HealthState.UNKNOWN.name,
        val testedAt: Long = 0,
        /** [ProbeRoute] name; "" for verdicts persisted before routes
         *  were recorded (badge shows plain TCP, ranking keeps them in
         *  their own group). */
        val route: String = "",
    ) {
        val healthState: HealthState
            get() = runCatching { HealthState.valueOf(state) }.getOrDefault(HealthState.UNKNOWN)

        val probeRoute: ProbeRoute?
            get() = runCatching { ProbeRoute.valueOf(route) }.getOrNull()

        /** True when the endpoint answered with a real number. */
        val reachable: Boolean
            get() = latencyMs != null && when (healthState) {
                HealthState.OK, HealthState.SLOW, HealthState.VERY_SLOW -> true
                // Legacy verdicts marked >300 ms DEAD but kept the
                // number: that endpoint answered, whatever the old
                // label said.
                HealthState.DEAD -> true
                else -> false
            }

        /** A badge is only current inside the 30-minute window. */
        fun isFresh(nowMs: Long = System.currentTimeMillis()): Boolean =
            testedAt > 0 && nowMs - testedAt in 0..STALE_AFTER_MS

        /** Legacy DEAD-with-a-number reads as what it is: VERY_SLOW. */
        fun normalized(): ProfileHealth =
            if (healthState == HealthState.DEAD && latencyMs != null) {
                copy(state = HealthState.VERY_SLOW.name)
            } else {
                this
            }
    }

    /** One progress tick for the batch card. */
    data class Progress(
        val done: Int = 0,
        val total: Int = 0,
        val okCount: Int = 0,
        val running: Boolean = false,
    )

    /** Thresholds: green up to 150 ms, amber up to 300 ms, VERY_SLOW
     *  (still reachable, still numbered) beyond. */
    const val THRESHOLD_OK_MS = 150L
    const val THRESHOLD_SLOW_MS = 300L

    /** Hard cap on simultaneous endpoint probes: past 12 the probes
     *  contend for the radio and inflate each other's delay. */
    const val MAX_PARALLELISM = 12

    /** Bounded concurrency for a batch of [count] endpoints: small
     *  lists probe everything at once, big public lists cap at
     *  [MAX_PARALLELISM]. */
    fun parallelismFor(count: Int): Int = when {
        count <= 0 -> 1
        count <= 6 -> count
        else -> MAX_PARALLELISM
    }

    /** The endpoint a TCP probe can honestly dial for [profile], or null
     *  when there is no fixed endpoint (Hysteria2 is QUIC/UDP; an aether
     *  profile without a pinned peer finds its endpoint at connect). */
    fun endpointOf(profile: Profile): Pair<String, Int>? = when {
        profile.method == Method.HYSTERIA2 -> null
        profile.method.xrayFamily && profile.xrayPort > 0 && profile.xrayAddress.isNotBlank() ->
            profile.xrayAddress.trim() to profile.xrayPort
        // Aether-family peers are UDP tunnel endpoints; TCP-dialling
        // them would invent a verdict. No fixed TCP endpoint = UNKNOWN.
        else -> null
    }

    /** Dedupe key: hostnames compare case-insensitively, port exact. */
    fun endpointKey(host: String, port: Int): String = host.trim().lowercase() + ":" + port

    /**
     * The route group ranking is allowed to compare: the route with the
     * most fresh reachable verdicts (a full batch outweighs a stray
     * single verdict from the other route), ties broken by the newest
     * verdict, then DIRECT. Null when nothing fresh answered. Legacy
     * verdicts without a recorded route form their own group ("").
     */
    fun rankRoute(
        health: Collection<ProfileHealth>,
        nowMs: Long = System.currentTimeMillis(),
    ): String? {
        val fresh = health.filter { it.reachable && it.isFresh(nowMs) && it.probeRoute in setOf(ProbeRoute.DIRECT, ProbeRoute.VIA_TUNNEL) }
        if (fresh.isEmpty()) return null
        return fresh.groupBy { it.route }
            .entries
            .sortedWith(
                compareByDescending<Map.Entry<String, List<ProfileHealth>>> { it.value.size }
                    .thenByDescending { entry -> entry.value.maxOf { it.testedAt } }
                    .thenBy { if (it.key == ProbeRoute.DIRECT.name) 0 else 1 },
            )
            .first().key
    }

    /**
     * Fastest-working candidates from measured verdicts: only profiles
     * whose endpoint ANSWERED with a real number (OK/SLOW/VERY_SLOW -
     * a slow answer ranks last, it is not dead), fresh inside the
     * 30-minute window, and all measured on the SAME route
     * ([rankRoute]): direct and via-tunnel delays are different
     * quantities and comparing them would crown whichever route is
     * shorter, not whichever config is fastest. Quickest first, stable
     * name/id tie-break. This ranks TCP reachability only - the honest
     * CONNECTED gate still requires real HTTP bytes through the tunnel
     * before anything claims connected.
     */
    fun rankCandidates(
        profiles: List<Profile>,
        health: Map<String, ProfileHealth>,
        limit: Int = Int.MAX_VALUE,
        nowMs: Long = System.currentTimeMillis(),
    ): List<Profile> {
        val route = rankRoute(health.values, nowMs) ?: return emptyList()
        return profiles
            .filter { profile ->
                val verdict = health[profile.id]
                verdict != null && verdict.reachable &&
                    verdict.isFresh(nowMs) && verdict.route == route
            }
            .sortedWith(
                compareBy<Profile> { health[it.id]?.latencyMs ?: Long.MAX_VALUE }
                    .thenBy { it.name.lowercase() }
                    .thenBy { it.id },
            )
            .take(limit.coerceAtLeast(0))
    }

    /** Drops expired badges (older than [STALE_AFTER_MS], untested, or
     *  stamped in the future) and normalizes legacy verdicts. Applied
     *  when persisted badges load and whenever they are written back,
     *  so a badge can never outlive its 30 minutes. */
    fun pruneExpired(
        health: Map<String, ProfileHealth>,
        nowMs: Long = System.currentTimeMillis(),
    ): Map<String, ProfileHealth> = health
        .filterValues { it.isFresh(nowMs) }
        .mapValues { it.value.normalized() }

    /** Badges expire after 30 minutes: public endpoints churn within
     *  the hour, and yesterday's 40 ms winner is today's dead server.
     *  Expired verdicts are dropped from persistence, hidden by the
     *  badge, and ignored by ranking. */
    const val STALE_AFTER_MS = 30 * 60_000L

    /** The single fastest measured profile, or null when none measured. */
    fun fastestProfile(
        profiles: List<Profile>,
        health: Map<String, ProfileHealth>,
        nowMs: Long = System.currentTimeMillis(),
    ): Profile? = rankCandidates(profiles, health, limit = 1, nowMs = nowMs).firstOrNull()

    private val json = Json { ignoreUnknownKeys = true }
    private const val FILE = "profile_health.json"

    /**
     * v1.0.22, the "test button stopped working" fix: the batch used to run
     * on the CALLER's scope (the Profiles tab's rememberCoroutineScope), so
     * switching the tab mid-run CANCELLED the job between the await and the
     * line that clears `running` - the flag stayed true forever and the
     * button silently ignored every later tap until the app restarted.
     * The batch now owns a process-level scope nothing else can cancel, and
     * a try/finally clears the flag no matter how the run ends.
     */
    // v1.1.1: its own CoroutineExceptionHandler - the batch survives one bad
    // profile instead of the default-handler process exit.
    private val ownScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default +
            kotlinx.coroutines.CoroutineExceptionHandler { _, throwable ->
                runCatching { CrashGuard.record("profile-tester", throwable) }
            },
    )

    private val _health = MutableStateFlow<Map<String, ProfileHealth>>(emptyMap())
    val health: StateFlow<Map<String, ProfileHealth>> = _health.asStateFlow()

    private val _progress = MutableStateFlow(Progress())
    val progress: StateFlow<Progress> = _progress.asStateFlow()

    private var filesDir: String? = null
    private var job: Job? = null

    /** Batch generation: bumped by every start and every cancel. A
     *  cancelled batch's late record()/finally must never write verdicts,
     *  progress or the persisted file over a newer batch (or over the
     *  cancelled state the user just asked for). */
    @Volatile
    private var generation: Long = 0L

    /** Loads the persisted verdicts; called once at app start.
     *  Expired badges (>30 min) are dropped on load, never revived. */
    fun init(context: Context) {
        filesDir = context.filesDir.absolutePath
        runCatching {
            val stored = AtomicFile.readDecoded(File(filesDir, FILE)) {
                json.decodeFromString<List<ProfileHealth>>(it)
            }
            if (stored != null) {
                _health.value = pruneExpired(stored.associateBy { it.profileId })
            }
        }
    }

    private fun persist() {
        // Expired badges leave memory and disk together.
        _health.value = pruneExpired(_health.value)
        // v1.1.2 privacy: zero-trace mode keeps the badges for this session
        // but writes nothing to the disk.
        if (PrivacySweep.zeroTrace()) return
        val snapshot = _health.value.values.toList()
        val dir = filesDir ?: return
        AsyncFileWriter.schedule("profile-health") {
            if (PrivacySweep.zeroTrace()) return@schedule
            runCatching {
                AtomicFile.write(File(dir, FILE), json.encodeToString(snapshot))
            }
        }
    }

    /** v1.1.2 privacy (PrivacySweep): drop the in-memory verdict cache. */
    fun clearMemory() {
        _health.value = emptyMap()
    }

    /** The verdict bucket for a measured round trip. A measured number
     *  is always reachable: >300 ms is VERY_SLOW, never DEAD - DEAD is
     *  reserved for a true no-answer (no number at all). */
    fun bucket(ms: Long): HealthState = when {
        ms <= THRESHOLD_OK_MS -> HealthState.OK
        ms <= THRESHOLD_SLOW_MS -> HealthState.SLOW
        else -> HealthState.VERY_SLOW
    }

    /** The route a probe starting NOW would take, with the SOCKS port
     *  for the via-tunnel route. Captured once per batch/single test:
     *  a tunnel dropping mid-sweep must fail the remaining dials, not
     *  silently reroute them direct past the user's consent. */
    private fun currentRoute(): Pair<ProbeRoute, Int> {
        val connected = runCatching {
            ConnectionManager.state.value == ConnectionState.CONNECTED
        }.getOrDefault(false)
        val socksPort = runCatching {
            ConnectionManager.settings.settings.value.socksPort
        }.getOrDefault(1819)
        return (if (connected) ProbeRoute.VIA_TUNNEL else ProbeRoute.DIRECT) to socksPort
    }

    /**
     * One honest probe of one profile. Returns UNKNOWN without a number
     * whenever there is no fixed endpoint to dial - that is knowledge, not
     * failure, and the UI words it that way.
     */
    suspend fun testOne(profile: Profile, isLiveActive: Boolean, liveLatencyMs: Long?): ProfileHealth {
        // Skip batch/auto dialling entirely: a TCP handshake to a
        // plaintext public VLESS/Trojan server can succeed while the
        // core refuses the config, so a green badge would lie.
        if (XrayConfig.unsupportedReason(profile) != null) {
            return ProfileHealth(
                profileId = profile.id,
                latencyMs = null,
                state = HealthState.UNSUPPORTED.name,
                testedAt = System.currentTimeMillis(),
            )
        }
        if (isLiveActive) {
            return ProfileHealth(
                profileId = profile.id,
                latencyMs = liveLatencyMs,
                state = liveLatencyMs?.let { bucket(it).name } ?: HealthState.UNKNOWN.name,
                testedAt = System.currentTimeMillis(),
                route = ProbeRoute.LIVE_TUNNEL.name,
            )
        }
        val endpoint = endpointOf(profile)
        if (endpoint == null) {
            return ProfileHealth(
                profileId = profile.id,
                latencyMs = null,
                state = HealthState.UNKNOWN.name,
                testedAt = System.currentTimeMillis(),
            )
        }
        val (route, socksPort) = currentRoute()
        val ms = probeEndpoint(endpoint.first, endpoint.second, route, socksPort)
        return verdictFor(profile.id, ms, route)
    }

    private fun verdictFor(profileId: String, ms: Long?, route: ProbeRoute): ProfileHealth =
        if (ms == null) {
            // No answer on any measured dial: DEAD, and no number.
            ProfileHealth(
                profileId, null, HealthState.DEAD.name,
                System.currentTimeMillis(), route.name,
            )
        } else {
            ProfileHealth(
                profileId, ms, bucket(ms).name,
                System.currentTimeMillis(), route.name,
            )
        }

    /** Verdicts that need no dial: unsupported, live-active, no endpoint.
     *  Null means "this profile really needs its endpoint probed". */
    private fun immediateVerdict(
        profile: Profile,
        isLiveActive: Boolean,
        liveLatencyMs: Long?,
    ): ProfileHealth? = when {
        XrayConfig.unsupportedReason(profile) != null -> ProfileHealth(
            profileId = profile.id,
            latencyMs = null,
            state = HealthState.UNSUPPORTED.name,
            testedAt = System.currentTimeMillis(),
        )
        isLiveActive -> ProfileHealth(
            profileId = profile.id,
            latencyMs = liveLatencyMs,
            state = liveLatencyMs?.let { bucket(it).name } ?: HealthState.UNKNOWN.name,
            testedAt = System.currentTimeMillis(),
            route = ProbeRoute.LIVE_TUNNEL.name,
        )
        endpointOf(profile) == null -> ProfileHealth(
            profileId = profile.id,
            latencyMs = null,
            state = HealthState.UNKNOWN.name,
            testedAt = System.currentTimeMillis(),
        )
        else -> null
    }

    /**
     * One endpoint, honestly measured the [DelayMeasure] way: one
     * warm-up dial (excluded) + three measured dials, median reported.
     * Null only when no measured dial answered.
     *
     * Route honesty:
     *  - [ProbeRoute.VIA_TUNNEL]: SOCKS CONNECT through the live tunnel,
     *    domain form (DNS at the exit, never local) - config servers
     *    never see the real IP. The excluded warm-up absorbs the
     *    exit-side DNS resolution, so measured dials are handshake
     *    delay through the tunnel.
     *  - [ProbeRoute.DIRECT]: the name is resolved ONCE, before any
     *    timing, and only the TCP connect to the resolved address is
     *    timed - DNS time is not delay. This reveals the real IP to
     *    the config server and resolves locally; it only ever runs
     *    after the user's explicit confirmation in the UI (or their
     *    auto-test opt-in), never silently.
     */
    private suspend fun probeEndpoint(
        host: String,
        port: Int,
        route: ProbeRoute,
        socksPort: Int,
    ): Long? = withContext(Dispatchers.IO) {
        when (route) {
            ProbeRoute.VIA_TUNNEL -> DelayMeasure.sampleMedianMs {
                SocksProbe.connectRttToNs(host, port, socksPort)
            }
            ProbeRoute.LIVE_TUNNEL -> null
            ProbeRoute.DIRECT -> {
                // DNS outside the timing: resolve once, up front. A
                // name that does not resolve is a no-answer.
                val addresses = runCatching {
                    java.net.InetAddress.getAllByName(host.trim().removeSurrounding("[", "]")).toList()
                }.getOrDefault(emptyList())
                if (addresses.isEmpty()) return@withContext null
                // Pin the first address that answers (a name can carry
                // a dead A record beside a live one); later dials time
                // that same address so the median is one endpoint.
                var pinned: java.net.InetAddress? = null
                DelayMeasure.sampleMedianMs {
                    val candidates = pinned?.let { listOf(it) } ?: addresses
                    var answered: Long? = null
                    for (address in candidates) {
                        answered = dialDirectNs(address, port)
                        if (answered != null) {
                            pinned = address
                            break
                        }
                    }
                    answered
                }
            }
        }
    }

    /** One direct TCP connect to an already-resolved [address]; the
     *  timed section is the connect alone. Duration ns, null on
     *  no-answer. */
    private fun dialDirectNs(address: java.net.InetAddress, port: Int): Long? =
        runCatching {
            java.net.Socket().use { socket ->
                socket.tcpNoDelay = true
                val t0 = System.nanoTime()
                socket.connect(java.net.InetSocketAddress(address, port), DIAL_TIMEOUT_MS)
                System.nanoTime() - t0
            }
        }.getOrNull()

    /** Per-dial no-answer timeout. A handshake slower than this is
     *  indistinguishable from dead for picking purposes; anything that
     *  answers inside it keeps its real (possibly VERY_SLOW) number. */
    private const val DIAL_TIMEOUT_MS = 1_500

    /**
     * Tests every profile with real progress; [activeId] + [liveLatencyMs]
     * let the running profile ride its real health data instead of a dial.
     * A second call while one is running is ignored - the button stays busy.
     * v1.0.22: runs on the tester's own scope, so leaving the tab can never
     * strand the `running` flag again; the caller's scope is ignored.
     */
    fun testAll(scope: CoroutineScope, profiles: List<Profile>, activeId: String?, liveLatencyMs: Long?) {
        // Direct endpoint dials beside an emergency race would leak
        // around the paused tunnel and contend with its probes.
        if (EmergencyConnection.isRunning) return
        if (_progress.value.running) return
        job?.cancel()
        val gen = ++generation
        // Route captured once for the whole batch (see currentRoute).
        val (route, socksPort) = currentRoute()
        job = ownScope.launch {
            _progress.value = Progress(total = profiles.size, running = true)
            try {
                var done = 0
                var ok = 0
                fun record(verdicts: List<ProfileHealth>, dialled: Boolean = true) {
                    if (verdicts.isEmpty() || gen != generation) return
                    _health.update { current ->
                        current + verdicts.associateBy { it.profileId }
                    }
                    // Config-health evidence: one TCP sample per real
                    // verdict. The live-active verdict rides tunnel
                    // latency, not a dial, so it is never recorded as
                    // TCP (dialled=false for the immediate batch).
                    if (dialled) {
                        verdicts.forEach { runCatching { ConfigHealthStore.recordTcp(it) } }
                    }
                    synchronized(Unit) {
                        done += verdicts.size
                        // Answered counts as ok, VERY_SLOW included:
                        // slow is reachable, only no-answer is dead.
                        ok += verdicts.count { it.reachable }
                        _progress.value = Progress(
                            done = done,
                            total = profiles.size,
                            okCount = ok,
                            running = true,
                        )
                    }
                }
                // Split: verdicts that need no dial land immediately; the
                // rest group by endpoint so a repeated public endpoint is
                // dialled ONCE for every config that shares it.
                val byEndpoint = linkedMapOf<String, MutableList<Profile>>()
                val immediate = mutableListOf<ProfileHealth>()
                for (profile in profiles) {
                    val verdict = immediateVerdict(
                        profile,
                        isLiveActive = profile.id == activeId && liveLatencyMs != null,
                        liveLatencyMs = liveLatencyMs,
                    )
                    if (verdict != null) {
                        immediate += verdict
                    } else {
                        val endpoint = endpointOf(profile)!!
                        byEndpoint.getOrPut(endpointKey(endpoint.first, endpoint.second)) {
                            mutableListOf()
                        } += profile
                    }
                }
                // Immediate verdicts: unsupported/unknown are honest
                // health evidence; the live-active one is excluded
                // inside record() via dialled=false only for it, so
                // split the batch here.
                val liveActiveId = activeId?.takeIf { liveLatencyMs != null }
                record(immediate.filter { it.profileId != liveActiveId })
                record(immediate.filter { it.profileId == liveActiveId }, dialled = false)
                val semaphore = Semaphore(parallelismFor(byEndpoint.size))
                val work = byEndpoint.values.map { group ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            val endpoint = endpointOf(group.first())!!
                            val ms = runCatching {
                                probeEndpoint(endpoint.first, endpoint.second, route, socksPort)
                            }.getOrNull()
                            record(group.map { verdictFor(it.id, ms, route) })
                        }
                    }
                }
                work.awaitAll()
            } finally {
                // Only the CURRENT batch settles shared state; a cancelled
                // batch finishing late must not clear a newer run's flag
                // or persist its half-collected verdicts over it.
                if (gen == generation) {
                    persist()
                    _progress.value = _progress.value.copy(running = false)
                }
            }
        }
    }

    /** Cancels a running batch; the verdicts already collected stay.
     *  v1.0.22: also clears the running flag right here, so even a cancel
     *  from outside can never leave the button wedged busy. */
    fun cancel() {
        generation++
        job?.cancel()
        job = null
        _progress.value = _progress.value.copy(running = false)
    }

    /** Test one profile now (the quick switcher's test action).
     *  v1.0.22: same own-scope rule as the batch - a dismissed UI can never
     *  cancel the dial that was already promised to the user. */
    fun testSingle(scope: CoroutineScope, profile: Profile, isLiveActive: Boolean, liveLatencyMs: Long?) {
        if (EmergencyConnection.isRunning) return
        ownScope.launch {
            val verdict = runCatching {
                testOne(profile, isLiveActive, liveLatencyMs)
            }.getOrElse {
                ProfileHealth(profile.id, null, HealthState.DEAD.name, System.currentTimeMillis())
            }
            _health.update { it + (verdict.profileId to verdict) }
            // Same honesty rule as the batch: a live-active verdict is
            // tunnel latency, never a TCP sample.
            if (!isLiveActive) {
                runCatching { ConfigHealthStore.recordTcp(verdict) }
            }
            persist()
        }
    }

    /** Drops the verdict of a deleted profile. */
    fun forget(profileId: String) {
        _health.update { it - profileId }
        persist()
    }

    /** Bulk forget in one persist (subscription removal). */
    fun forgetMany(ids: Set<String>) {
        if (ids.isEmpty()) return
        _health.update { it - ids }
        persist()
    }
}
