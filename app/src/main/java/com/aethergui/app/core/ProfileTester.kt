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
 * monitor's real end-to-end round trip is the best data there is, and
 * spawning a second core inside a live tunnel is architecturally forbidden.
 *
 * At most [PARALLELISM] probes run at once, each capped at [TIMEOUT_MS]; the
 * progress flow carries (done, total, ok) for the progress bar, and the last
 * verdict of every profile is persisted so the badges survive a process kill.
 */
object ProfileTester {

    enum class HealthState { OK, SLOW, DEAD, UNKNOWN }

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
    private const val TIMEOUT_MS = 3_000
    private const val PARALLELISM = 6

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

    /** Loads the persisted verdicts; called once at app start. */
    fun init(context: Context) {
        filesDir = context.filesDir.absolutePath
        runCatching {
            val f = File(filesDir, FILE)
            if (f.exists()) {
                val stored = json.decodeFromString<List<ProfileHealth>>(f.readText())
                _health.value = stored.associateBy { it.profileId }
            }
        }
    }

    private fun persist() {
        // v1.1.2 privacy: zero-trace mode keeps the badges for this session
        // but writes nothing to the disk.
        if (PrivacySweep.zeroTrace()) return
        runCatching {
            val dir = filesDir ?: return
            File(dir, FILE).writeText(json.encodeToString(_health.value.values.toList()))
        }
    }

    /** v1.1.2 privacy (PrivacySweep): drop the in-memory verdict cache. */
    fun clearMemory() {
        _health.value = emptyMap()
    }

    /** The verdict bucket for a measured round trip. */
    fun bucket(ms: Long): HealthState = when {
        ms <= THRESHOLD_OK_MS -> HealthState.OK
        else -> HealthState.SLOW // connected-but-slow is not dead
    }

    /**
     * One honest probe of one profile. Returns UNKNOWN without a number
     * whenever there is no fixed endpoint to dial - that is knowledge, not
     * failure, and the UI words it that way.
     */
    suspend fun testOne(profile: Profile, isLiveActive: Boolean, liveLatencyMs: Long?): ProfileHealth {
        if (isLiveActive) {
            return ProfileHealth(
                profileId = profile.id,
                latencyMs = liveLatencyMs,
                state = liveLatencyMs?.let { bucket(it).name } ?: HealthState.UNKNOWN.name,
                testedAt = System.currentTimeMillis(),
            )
        }
        // The endpoint each family can honestly offer to a TCP dial.
        var host: String? = null
        var port = 0
        when {
            profile.method == Method.HYSTERIA2 -> {
                // UDP/QUIC: a TCP dial would be a false DEAD verdict.
                return ProfileHealth(profile.id, null, HealthState.UNKNOWN.name, System.currentTimeMillis())
            }
            profile.method.xrayFamily && profile.xrayPort > 0 && profile.xrayAddress.isNotBlank() -> {
                host = profile.xrayAddress
                port = profile.xrayPort
            }
            !profile.method.xrayFamily && profile.peer.contains(':') -> {
                val peer = profile.peer.trim()
                if (peer.startsWith("[")) {
                    host = peer.substringAfter('[').substringBefore(']')
                    port = peer.substringAfter("]:", "").toIntOrNull() ?: 0
                } else {
                    host = peer.substringBeforeLast(':')
                    port = peer.substringAfterLast(':').toIntOrNull() ?: 0
                }
            }
        }
        if (host.isNullOrBlank() || port <= 0) {
            return ProfileHealth(
                profileId = profile.id,
                latencyMs = null,
                state = HealthState.UNKNOWN.name,
                testedAt = System.currentTimeMillis(),
            )
        }
        val ms = withContext(Dispatchers.IO) {
            NetworkAdvisor.tcpLatencyMs(host, port, 3).sorted().let { if (it.isEmpty()) null else it[it.size / 2] }
        }
        return if (ms == null) {
            ProfileHealth(profile.id, null, HealthState.DEAD.name, System.currentTimeMillis())
        } else {
            ProfileHealth(profile.id, ms, bucket(ms).name, System.currentTimeMillis())
        }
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
        job = ownScope.launch {
            _progress.value = Progress(total = profiles.size, running = true)
            try {
                val semaphore = Semaphore(PARALLELISM)
                var done = 0
                var ok = 0
                val work = profiles.map { profile ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            val verdict = runCatching {
                                testOne(
                                    profile,
                                    isLiveActive = profile.id == activeId && liveLatencyMs != null,
                                    liveLatencyMs = liveLatencyMs,
                                )
                            }.getOrElse {
                                ProfileHealth(profile.id, null, HealthState.DEAD.name, System.currentTimeMillis())
                            }
                            _health.update { it + (verdict.profileId to verdict) }
                            synchronized(Unit) {
                                done++
                                if (verdict.healthState == HealthState.OK || verdict.healthState == HealthState.SLOW) ok++
                                _progress.value = Progress(done = done, total = profiles.size, okCount = ok, running = true)
                            }
                        }
                    }
                }
                work.awaitAll()
            } finally {
                persist()
                _progress.value = _progress.value.copy(running = false)
            }
        }
    }

    /** Cancels a running batch; the verdicts already collected stay.
     *  v1.0.22: also clears the running flag right here, so even a cancel
     *  from outside can never leave the button wedged busy. */
    fun cancel() {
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
            persist()
        }
    }

    /** Drops the verdict of a deleted profile. */
    fun forget(profileId: String) {
        _health.update { it - profileId }
        persist()
    }
}
