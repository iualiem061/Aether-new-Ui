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
 * Probes run in parallel with bounded concurrency ([parallelismFor]: up to
 * 16 endpoint dials at once on a big public list, fewer on a small one).
 * Public lists repeat the same CDN endpoint across dozens of configs, so
 * the batch dedupes by endpoint: one dial, every config sharing that
 * endpoint gets the same measured verdict - a 500-config sweep is really
 * ~50 dials. A reachable endpoint is sampled twice and the better (lower)
 * handshake counts, so one jitter spike cannot bury the fastest config;
 * a dead endpoint is dialled once, never twice. The progress flow carries
 * (done, total, ok) for the progress bar, and the last verdict of every
 * profile is persisted so the badges survive a process kill.
 */
object ProfileTester {

    enum class HealthState {
        OK, SLOW, DEAD, UNKNOWN,

        /** The core refuses this config outright (plaintext public
         *  VLESS/Trojan): never dialled, never counted healthy, and
         *  no TCP number is invented for a tunnel that cannot start. */
        UNSUPPORTED,
    }

    @Serializable
    data class ProfileHealth(
        val profileId: String,
        val latencyMs: Long? = null,
        val state: String = HealthState.UNKNOWN.name,
        val testedAt: Long = 0,
    ) {
        val healthState: HealthState
            get() = runCatching { HealthState.valueOf(state) }.getOrDefault(HealthState.UNKNOWN)
    }

    /** One progress tick for the batch card. */
    data class Progress(
        val done: Int = 0,
        val total: Int = 0,
        val okCount: Int = 0,
        val running: Boolean = false,
    )

    /** Thresholds: green up to 150 ms, amber up to 300 ms, red beyond. */
    const val THRESHOLD_OK_MS = 150L
    const val THRESHOLD_SLOW_MS = 300L
    /** Bounded concurrency for a batch of [count] profiles: small lists
     *  dial everything at once, big public lists cap at 24 simultaneous
     *  endpoint dials - fast without flooding the radio or the resolver. */
    fun parallelismFor(count: Int): Int = when {
        count <= 0 -> 1
        count <= 6 -> count
        count <= 60 -> 12
        else -> 24
    }

    /** The endpoint a TCP probe can honestly dial for [profile], or null
     *  when there is no fixed endpoint (Hysteria2 is QUIC/UDP; an aether
     *  profile without a pinned peer finds its endpoint at connect). */
    fun endpointOf(profile: Profile): Pair<String, Int>? = when {
        profile.method == Method.HYSTERIA2 -> null
        profile.method.xrayFamily && profile.xrayPort > 0 && profile.xrayAddress.isNotBlank() ->
            profile.xrayAddress.trim() to profile.xrayPort
        !profile.method.xrayFamily && profile.peer.contains(':') -> {
            val host = profile.peer.substringBeforeLast(':').trim()
            val port = profile.peer.substringAfterLast(':').toIntOrNull() ?: 0
            if (host.isBlank() || port <= 0) null else host to port
        }
        else -> null
    }

    /** Dedupe key: hostnames compare case-insensitively, port exact. */
    fun endpointKey(host: String, port: Int): String = host.trim().lowercase() + ":" + port

    /**
     * Fastest-working candidates from measured verdicts: only profiles
     * with a real TCP latency (never UNSUPPORTED/DEAD-without-a-number/
     * UNKNOWN), quickest first, stable name/id tie-break. This ranks TCP
     * reachability only - the honest CONNECTED gate still requires real
     * HTTP bytes through the tunnel before anything claims connected.
     */
    fun rankCandidates(
        profiles: List<Profile>,
        health: Map<String, ProfileHealth>,
        limit: Int = Int.MAX_VALUE,
        nowMs: Long = System.currentTimeMillis(),
    ): List<Profile> = profiles
        .filter { profile ->
            val verdict = health[profile.id]
            // DEAD is excluded even when it carries a number: bucket()
            // marks >300 ms DEAD, and a slow-but-measured endpoint must
            // never win "pick fastest" over an honest OK/SLOW one - and
            // when every verdict is DEAD, picking none (and letting the
            // user re-test) beats silently selecting a dead config.
            // Stale verdicts (>30 min) are excluded for the same reason:
            // public endpoints churn, the number no longer describes now.
            verdict?.latencyMs != null &&
                (verdict.healthState == HealthState.OK ||
                    verdict.healthState == HealthState.SLOW) &&
                verdict.testedAt > 0 &&
                nowMs - verdict.testedAt <= STALE_AFTER_MS
        }
        .sortedWith(
            compareBy<Profile> { health[it.id]?.latencyMs ?: Long.MAX_VALUE }
                .thenBy { it.name.lowercase() }
                .thenBy { it.id },
        )
        .take(limit.coerceAtLeast(0))

    /** Verdicts older than this no longer pick a "fastest" config: public
     *  endpoints churn within the hour, and yesterday's 40 ms winner is
     *  today's dead server. The badge still shows; only ranking ignores it. */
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

    /** Loads the persisted verdicts; called once at app start. */
    fun init(context: Context) {
        filesDir = context.filesDir.absolutePath
        runCatching {
            val stored = AtomicFile.readDecoded(File(filesDir, FILE)) {
                json.decodeFromString<List<ProfileHealth>>(it)
            }
            if (stored != null) {
                _health.value = stored.associateBy { it.profileId }
            }
        }
    }

    private fun persist() {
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

    /** The verdict bucket for a measured round trip. */
    fun bucket(ms: Long): HealthState = when {
        ms <= THRESHOLD_OK_MS -> HealthState.OK
        ms <= THRESHOLD_SLOW_MS -> HealthState.SLOW
        else -> HealthState.DEAD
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
        val ms = probeEndpoint(endpoint.first, endpoint.second)
        return verdictFor(profile.id, ms)
    }

    private fun verdictFor(profileId: String, ms: Long?): ProfileHealth =
        if (ms == null) {
            ProfileHealth(profileId, null, HealthState.DEAD.name, System.currentTimeMillis())
        } else {
            ProfileHealth(profileId, ms, bucket(ms).name, System.currentTimeMillis())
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
     * One endpoint, honestly measured: a dead endpoint costs one dial; a
     * reachable one is sampled a second time and the better handshake
     * counts, so jitter cannot hide the fastest public config.
     */
    /**
     * One dial, routed honestly:
     *  - tunnel CONNECTED: SOCKS CONNECT through the tunnel (domain
     *    form, DNS at the exit) - config servers never see the real
     *    IP. The number is then tunnel+endpoint round trip.
     *  - tunnel down: a DIRECT dial. That reveals the real IP to
     *    every config server and resolves hostnames locally; it only
     *    ever runs after the user's explicit confirmation in the UI
     *    (or their auto-test opt-in), never silently.
     */
    private fun dialOnce(host: String, port: Int): Long? {
        val connected = runCatching {
            ConnectionManager.state.value == ConnectionState.CONNECTED
        }.getOrDefault(false)
        if (connected) {
            val socksPort = runCatching {
                ConnectionManager.settings.settings.value.socksPort
            }.getOrDefault(1819)
            return SocksProbe.connectRttTo(host, port, socksPort)
        }
        return NetworkAdvisor.tcpLatencyMs(host, port, 1).firstOrNull()
    }

    private suspend fun probeEndpoint(host: String, port: Int): Long? =
        withContext(Dispatchers.IO) {
            val first = dialOnce(host, port) ?: return@withContext null
            // Already fast: a second dial only slows the sweep. The
            // re-sample exists to rescue jitter-buried endpoints, and
            // an <=80 ms handshake needs no rescue.
            if (first <= 80L) return@withContext first
            val second = dialOnce(host, port)
            if (second == null) first else minOf(first, second)
        }

    /**
     * Tests every profile with real progress; [activeId] + [liveLatencyMs]
     * let the running profile ride its real health data instead of a dial.
     * A second call while one is running is ignored - the button stays busy.
     * v1.0.22: runs on the tester's own scope, so leaving the tab can never
     * strand the `running` flag again; the caller's scope is ignored.
     */
    fun testAll(scope: CoroutineScope, profiles: List<Profile>, activeId: String?, liveLatencyMs: Long?) {
        if (_progress.value.running) return
        job?.cancel()
        val gen = ++generation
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
                        ok += verdicts.count {
                            it.healthState == HealthState.OK ||
                                it.healthState == HealthState.SLOW
                        }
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
                                probeEndpoint(endpoint.first, endpoint.second)
                            }.getOrNull()
                            record(group.map { verdictFor(it.id, ms) })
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
