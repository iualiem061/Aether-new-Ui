package com.aethergui.app.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.aethergui.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min

/**
 * Smart Advisor - the network-driven configuration recommender.
 *
 * Design borrows the proven parts of both reference apps and fixes their
 * shared weakness (heuristic-only advice):
 *
 *  - From AetherST (Smart Auto-Detect): the phase machine (fingerprint ->
 *    MTU -> probes -> analysis), the JVM probe toolkit for the network
 *    fingerprint, DF-ping MTU binary search, DNS benchmark with an
 *    Iran-aware catalog, ranked results with a one-tap apply.
 *  - From PattNG (AetherCoreManager/AetherDelayTester): the exact core CLI
 *    contract (--opener/--ip/--dns/--fragment...), and the rule that a real
 *    measurement beats a heuristic: every PROTOCOL combination here is
 *    tested by spawning the actual aether core on a scratch SOCKS port and
 *    pushing a real HTTPS request through it, so "works" means the tunnel
 *    really carried traffic from this network, with the exit country and
 *    warp state read from the answer.
 *
 * The advisor must only run while disconnected: the probe cores reuse the
 * app's identity files and would fight a live session for them.
 */
object NetworkAdvisor {

    /** Scratch SOCKS port for probe cores, clear of the session port and tor binds. */
    private const val PROBE_PORT = 18270

    /** Per-combo budget handed to the core itself. */
    private const val COMBO_STARTUP_SECS = 55

    /** Extra wall-clock grace after the core's own deadline before failing a combo. */
    private const val COMBO_GRACE_MS = 10_000L

    /** How often the trace request is retried while a probe core warms up. */
    private const val TRACE_POLL_MS = 2_500L

    private val json = Json { ignoreUnknownKeys = true }

    // ---------------------------------------------------------------- state --

    enum class Phase { IDLE, FINGERPRINT, MTU, COMBOS, ANALYZE, DONE }

    enum class ProbeStatus { PENDING, RUNNING, OK, FAIL, SKIPPED }

    data class Fingerprint(
        val networkType: String = "",
        val realIp: String = "",
        val isp: String = "",
        val country: String = "",
        val ipv6: Boolean = false,
        val udp: Boolean = false,
        val dpi: Boolean = false,
        val tcpMs: Long = -1,
    )

    data class MtuResult(val optimal: Int = 0, val pathMtu: Int = 0)

    /** One protocol combination the advisor really starts and measures. */
    data class Combo(
        val id: String,
        val labelRes: Int,
        val method: Method,
        val h2: Boolean = false,
        val fragment: Boolean = false,
        val fragmentSize: Int = 0,
        val fragmentDelay: Int = 0,
        val opener: Opener = Opener.AUTO,
        val snis: String = "",
    )

    data class ComboResult(
        val combo: Combo,
        val status: ProbeStatus = ProbeStatus.PENDING,
        /** Spawn -> first byte of a REAL request through the tunnel. */
        val handshakeMs: Long = -1,
        val exitCountry: String = "",
        val exitIp: String = "",
        val warp: Boolean = false,
        val failReason: String? = null,
        val logTail: List<String> = emptyList(),
    )

    data class DnsEntry(
        val label: String,
        val ip: String,
        val medianMs: Long = -1,
        val ok: Boolean = false,
    )

    data class Recommendation(
        val combo: Combo,
        val exitCountry: String,
        val warp: Boolean,
        /** True when the winning exit was outside IR - "!IR" then makes sense. */
        val foreignAvailable: Boolean,
    )

    data class AdvisorState(
        val phase: Phase = Phase.IDLE,
        val running: Boolean = false,
        val stepRes: Int? = null,
        val progressPercent: Int = 0,
        val fingerprint: Fingerprint? = null,
        val mtu: MtuResult? = null,
        val comboResults: List<ComboResult> = emptyList(),
        val dnsResults: List<DnsEntry> = emptyList(),
        val recommendation: Recommendation? = null,
        val aborted: Boolean = false,
        // v1.0.11: the exit-location ladder.
        val locationResults: List<LocationResult> = emptyList(),
        val locationBest: LocationResult? = null,
        val locationRunning: Boolean = false,
    )

    private val _state = MutableStateFlow(AdvisorState())
    val state: StateFlow<AdvisorState> = _state.asStateFlow()

    private var job: Job? = null

    // v1.1.7, the reported stop bug («می‌زنم توقف تحلیل، بازم می‌نویسه تحلیل
    // در جریان است»): coroutine cancellation is CO-OPERATIVE - job.cancel()
    // only lands at the next suspension point, and a probe sits inside
    // blocking socket reads for many seconds, so the screen kept announcing
    // "analysis in progress" long after the person pressed STOP. Two fixes,
    // one honest contract:
    //  - stop() publishes the stopped state IMMEDIATELY (running=false,
    //    locationRunning=false) and only then cancels - the button lands in
    //    the same millisecond it is pressed;
    //  - a winding-down run can never eat a fresh start or clobber the new
    //    run's state: every publish inside a run is generation-guarded, so a
    //    stale job (its cancellation still travelling through blocking I/O)
    //    turns into a silent ghost while the fresh run owns the screen.
    private val runGeneration = java.util.concurrent.atomic.AtomicInteger(0)

    @Volatile
    private var stopRequested = false

    /** Own scope: an analysis keeps running when the user leaves the screen.
     *  v1.1.1: with its own CoroutineExceptionHandler - one failed probe
     *  records instead of the default-handler process exit. */
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO +
            kotlinx.coroutines.CoroutineExceptionHandler { _, throwable ->
                runCatching { CrashGuard.record("advisor", throwable) }
            },
    )

    fun reset() {
        if (!isRunning) _state.value = AdvisorState()
    }

    val isRunning: Boolean get() = job?.isActive == true

    fun stop() {
        stopRequested = true
        // The stopped state lands NOW, not whenever the blocking probe lets
        // the cancellation through: the progress row and the running banner
        // fold back to the start button on the same tap.
        _state.update { s ->
            s.copy(
                running = false,
                locationRunning = false,
                // The «تحلیل متوقف شد» banner belongs to the main analysis;
                // the location ladder simply falls back to its start button.
                aborted = s.aborted || s.running,
            )
        }
        job?.cancel()
    }

    /** Starts the full analysis. [baseProfile] seeds the SNI candidates. */
    fun start(context: Context, baseProfile: Profile): Job {
        // Emergency/builder probe cores own the scratch and auxiliary
        // ports; an advisor run beside them would measure collisions.
        if (EmergencyConnection.isRunning || ConfigBuilder.isRunning) {
            return scope.launch { }
        }
        // A healthy double-tap still reuses the live run; a run that is only
        // winding down (STOP was just pressed) must never eat a fresh start -
        // the person expects the button to answer instantly, every time.
        if (isRunning && !stopRequested) return job!!
        stopRequested = false
        val g = runGeneration.incrementAndGet()
        val appContext = context.applicationContext
        job = scope.launch(Dispatchers.IO) {
            // Generation-guarded publish: a stale ghost never speaks over the
            // run that owns the screen now.
            fun say(block: (AdvisorState) -> AdvisorState) {
                if (runGeneration.get() == g) _state.update(block)
            }
            say { AdvisorState(phase = Phase.FINGERPRINT, running = true, stepRes = R.string.advisor_step_fingerprint) }
            try {
                // 1. Fingerprint -------------------------------------------------
                val fp = fingerprint(appContext)
                say { it.copy(fingerprint = fp, progressPercent = 15) }
                ensureActive()

                // 2. MTU ---------------------------------------------------------
                say { it.copy(phase = Phase.MTU, stepRes = R.string.advisor_step_mtu) }
                val mtu = withContext(Dispatchers.IO) { discoverMtu() }
                say { it.copy(mtu = mtu, progressPercent = 25) }
                ensureActive()

                // 3. Real protocol combinations ----------------------------------
                say { it.copy(phase = Phase.COMBOS) }
                val combos = buildCombos(baseProfile, fp)
                say { s ->
                    s.copy(comboResults = combos.map { ComboResult(it) })
                }
                val results = mutableListOf<ComboResult>()
                combos.forEachIndexed { i, combo ->
                    ensureActive()
                    say { s ->
                        s.copy(
                            stepRes = R.string.advisor_step_combo,
                            comboResults = results + ComboResult(combo, ProbeStatus.RUNNING) +
                                combos.drop(results.size + 1).map { ComboResult(it) },
                            progressPercent = 25 + (i * 60) / combos.size,
                        )
                    }
                    val r = runCombo(appContext, combo)
                    results.add(r)
                    say { s ->
                        s.copy(
                            comboResults = results.toList() +
                                combos.drop(results.size).map { ComboResult(it) },
                            progressPercent = 25 + ((i + 1) * 60) / combos.size,
                        )
                    }
                }

                // 4. DNS benchmark ------------------------------------------------
                ensureActive()
                say { it.copy(phase = Phase.ANALYZE, stepRes = R.string.advisor_step_dns) }
                val dns = benchmarkDns()
                say { it.copy(dnsResults = dns, progressPercent = 95) }

                // 5. Analyze --------------------------------------------------------
                ensureActive()
                val ranked = results.filter { it.status == ProbeStatus.OK }
                    .sortedWith(
                        compareByDescending<ComboResult> { it.exitCountry.isNotBlank() && it.exitCountry != "IR" }
                            .thenBy { it.handshakeMs },
                    )
                val best = ranked.firstOrNull()
                val rec = best?.let {
                    Recommendation(
                        combo = it.combo,
                        exitCountry = it.exitCountry,
                        warp = it.warp,
                        foreignAvailable = it.exitCountry.isNotBlank() && it.exitCountry != "IR",
                    )
                }
                say {
                    it.copy(
                        phase = Phase.DONE,
                        stepRes = null,
                        running = false,
                        recommendation = rec,
                        progressPercent = 100,
                    )
                }
                // v1.0.20: the measured verdicts are published app-wide (the
                // availability store), so the country badges, the profile list
                // and the home suggestion all speak the same truth.
                Availability.saveComboResults(results.toList())
                // v1.0.12: the analysis posts its verdict as a notification,
                // so the person can leave the app and still get the answer.
                if (rec != null) {
                    notifyAdvisor(
                        appContext,
                        title = appContext.localized().getString(R.string.advisor_notif_rec_title),
                        body = appContext.localized().getString(
                            R.string.advisor_notif_body_fmt,
                            appContext.localized().getString(rec.combo.labelRes),
                            rec.exitCountry,
                            java.lang.String.format(
                                java.util.Locale.US,
                                "%.1f",
                                (best?.handshakeMs ?: 0L) / 1000.0,
                            ),
                        ),
                    )
                } else {
                    notifyAdvisor(
                        appContext,
                        title = appContext.localized().getString(R.string.advisor_notif_none_title),
                        body = appContext.localized().getString(R.string.advisor_notif_none_body),
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                if (runGeneration.get() == g) {
                    _state.update { it.copy(running = false, aborted = true) }
                }
                throw e
            } catch (t: Throwable) {
                if (runGeneration.get() == g) {
                    _state.update { it.copy(running = false, aborted = true) }
                }
            }
        }
        return job!!
    }

    // ------------------------------------------------------------- combos --

    /**
     * Builds the candidate list for THIS network: UDP-dependent tunnels are
     * skipped when UDP is dead (a UDP-less line cannot carry QUIC at all, so
     * testing them only burns two minutes), and the TCP (h2) candidates are
     * always included - on a filtered line they are usually the only ones.
     */
    private fun buildCombos(profile: Profile, fp: Fingerprint): List<Combo> {
        val snis = profile.sni.ifBlank { "chatgpt.com,www.cloudflare.com,chess.com" }
        val list = mutableListOf<Combo>()
        if (fp.udp) {
            list += Combo(
                id = "masque_stun", labelRes = R.string.advisor_combo_masque_stun,
                method = Method.MASQUE, opener = Opener.STUN, snis = snis,
            )
            list += Combo(
                id = "masque_quicv2", labelRes = R.string.advisor_combo_masque_quicv2,
                method = Method.MASQUE, opener = Opener.QUIC_V2, snis = snis,
            )
            list += Combo(
                id = "wg", labelRes = R.string.advisor_combo_wg,
                method = Method.WG,
            )
            list += Combo(
                id = "gool", labelRes = R.string.advisor_combo_gool,
                method = Method.GOOL,
            )
            // WiW (classic gool) and MiM were missing from the sweep, so
            // two of the editor's methods could never earn a measured
            // verdict. Tor/Psiphon-in-tunnel stay out on purpose: their
            // main SOCKS port is the WARP exit, so a trace there would
            // prove WARP while wearing a Tor label - the location
            // ladder covers psiphon exits honestly instead.
            list += Combo(
                id = "wiw", labelRes = R.string.advisor_combo_wiw,
                method = Method.GOOL_CLASSIC,
            )
            list += Combo(
                id = "mim", labelRes = R.string.advisor_combo_mim,
                method = Method.MIM,
            )
        }
        // TCP candidates: MASQUE over HTTP/2 works where every UDP flow dies.
        list += Combo(
            id = "masque_h2", labelRes = R.string.advisor_combo_masque_h2,
            method = Method.MASQUE, h2 = true, snis = snis,
        )
        list += Combo(
            id = "masque_h2frag", labelRes = R.string.advisor_combo_masque_h2frag,
            method = Method.MASQUE, h2 = true, fragment = true,
            fragmentSize = 16, fragmentDelay = 2, snis = snis,
        )
        return list
    }

    /** The exact CLI for a probe core - mirrors AetherArgs but on the scratch port. */
    private fun probeArgs(combo: Combo, filesDir: File): List<String> {
        val args = mutableListOf<String>()
        args += listOf("--config", File(filesDir, "aether.toml").absolutePath)
        args += listOf("--ip", "v4")
        when (combo.method) {
            Method.MASQUE -> args += "--masque"
            Method.WG -> args += "--wg"
            Method.GOOL -> args += "--gool"
            Method.GOOL_CLASSIC -> args += "--gool-classic"
            Method.MIM -> args += "--mim"
            Method.TOR -> { args += "--masque" }
            Method.TOR_ONLY -> { args += "--tor-only" }
            // No team/auth in a probe combo: this only measures the
            // MASQUE carrier, never enrols into an organization.
            Method.ZERO_TRUST -> { args += "--masque" }
            // The advisor never queues these itself, but hand them sane
            // probes if a saved profile ever feeds one in.
            Method.PSIPHON -> { args += "--psiphon-only" }
            Method.PSIPHON_ONLY -> { args += "--psiphon-only" }
            Method.TOR_REVERSE -> { args += "--masque"; args += "--tor-reverse" }
            Method.PSIPHON_REVERSE -> { args += "--masque"; args += "--psiphon-reverse" }
            // v1.0.20: the Xray family cannot be probed without a real
            // server config; a saved profile feeds its own endpoint below.
            // v1.0.22: ss/hysteria2 are the same story.
            Method.VLESS, Method.TROJAN, Method.VMESS, Method.SS, Method.HYSTERIA2 -> {}
        }
        args += listOf("--bind", "127.0.0.1:$PROBE_PORT")
        // Fresh scan per combo so every candidate is measured from zero.
        // Tor-only has no WARP endpoint to scan for.
        if (combo.method != Method.TOR_ONLY) {
            args += listOf("--scan", "balanced")
            args += listOf("--no-quick-reconnect")
        }
        if (combo.method == Method.MASQUE) {
            if (combo.snis.isNotBlank()) {
                args += listOf(
                    "--masque-sni",
                    combo.snis.split(',').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(","),
                )
            }
            if (combo.h2) args += "--h2"
            if (combo.fragment) {
                args += "--fragment"
                if (combo.fragmentSize > 0) args += listOf("--fragment-size", combo.fragmentSize.toString())
                if (combo.fragmentDelay > 0) args += listOf("--fragment-delay", combo.fragmentDelay.toString())
            }
            if (!combo.h2 && combo.opener != Opener.AUTO) {
                args += listOf(
                    "--opener", when (combo.opener) {
                        Opener.STUN -> "stun"
                        Opener.QUIC_V2 -> "quic-v2"
                        Opener.OFF -> "off"
                        Opener.AUTO -> "auto"
                    },
                )
            }
        }
        args += listOf("--noize", "off")
        args += listOf("--startup-secs", COMBO_STARTUP_SECS.toString())
        return args
    }

    /**
     * Spawns one probe core and measures it with a REAL request. Success is
     * not a log line: the tunnel must answer a Cloudflare trace through its
     * SOCKS5 port with exit ip/country/warp parsed out of the payload.
     */
    private suspend fun runCombo(context: Context, combo: Combo): ComboResult = withContext(Dispatchers.IO) {
        val binary = File(context.applicationInfo.nativeLibraryDir, "libaether.so")
        val logs = ArrayDeque<String>()
        fun tail(): List<String> = logs.toList().takeLast(6)
        var proc: Process? = null
        try {
            val pb = ProcessBuilder(listOf(binary.absolutePath) + probeArgs(combo, context.filesDir))
                .redirectErrorStream(true)
            pb.environment()["HOME"] = context.filesDir.absolutePath
            pb.environment()["TMPDIR"] = context.cacheDir.absolutePath
            proc = pb.start()
            val startedAt = System.currentTimeMillis()

            // Drain stdout on its own thread; flag fatal words for an early out.
            // @Volatile is a field-only annotation, so the cross-thread flag is
            // an AtomicReference instead.
            val fatal = java.util.concurrent.atomic.AtomicReference<String?>(null)
            val drain = Thread({
                try {
                    proc!!.inputStream.bufferedReader(Charsets.UTF_8).forEachLine { line ->
                        synchronized(logs) {
                            if (logs.size >= 120) logs.removeFirst()
                            logs.addLast(line)
                        }
                        val l = line.lowercase()
                        if (l.contains("no usable masque gateway") ||
                            l.contains("no usable warp endpoint") ||
                            l.contains("no usable wireguard endpoint") ||
                            l.contains("tunnel startup timed out") ||
                            l.contains("fatal") || l.contains("panic")
                        ) {
                            fatal.compareAndSet(null, line)
                        }
                    }
                } catch (_: Throwable) {
                }
            }, "advisor-probe-${combo.id}")
            drain.isDaemon = true
            drain.start()

            val deadline = startedAt + COMBO_STARTUP_SECS * 1000L + COMBO_GRACE_MS
            var info: IpInfo? = null
            while (isActive && System.currentTimeMillis() < deadline) {
                if (fatal.get() != null) break
                // First wait for the core to expose socks5, then push the real
                // request; both poll so a slow scan is not mistaken for death.
                delay(TRACE_POLL_MS)
                if (fatal.get() != null) break
                val ready = synchronized(logs) { logs.any { it.contains("exposing socks5") || it.contains("socks5 proxy") } }
                if (!ready && System.currentTimeMillis() - startedAt < COMBO_STARTUP_SECS * 1000L / 2) continue
                info = IpInfoFetcher.fetch(PROBE_PORT, timeoutMs = 7000)
                if (info != null && info.ip.isNotBlank()) break
            }

            if (info != null && info.ip.isNotBlank()) {
                ComboResult(
                    combo = combo,
                    status = ProbeStatus.OK,
                    handshakeMs = System.currentTimeMillis() - startedAt,
                    exitCountry = info.loc,
                    exitIp = info.ip,
                    warp = info.warpOn,
                    logTail = tail(),
                )
            } else {
                ComboResult(
                    combo = combo,
                    status = ProbeStatus.FAIL,
                    failReason = fatal.get() ?: "timeout",
                    logTail = tail(),
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (t: Throwable) {
            ComboResult(combo = combo, status = ProbeStatus.FAIL, failReason = t.message ?: t.javaClass.simpleName)
        } finally {
            // Always reap the probe core; a leaked one would hold the port
            // and the identity files for the next combination.
            try {
                proc?.destroy()
                if (proc != null && !proc.waitFor(2, TimeUnit.SECONDS)) proc.destroyForcibly()
            } catch (_: Throwable) {
            }
        }
    }

    // -------------------------------------------------------- fingerprint --

    private suspend fun fingerprint(context: Context): Fingerprint = withContext(Dispatchers.IO) {
        val netType = networkType(context)
        val tcp = tcpLatencyMs("1.1.1.1", 443, 3)
        val udp = udpWorks()
        val v6 = ipv6Works()
        val geo = fetchGeoIp()
        Fingerprint(
            networkType = netType,
            realIp = geo?.first ?: "",
            isp = geo?.second ?: "",
            country = geo?.third ?: "",
            ipv6 = v6,
            udp = udp,
            dpi = looksLikeDpi(tcp),
            tcpMs = if (tcp.isEmpty()) -1 else median(tcp),
        )
    }

    private fun networkType(context: Context): String = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return ""
        when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
            else -> ""
        }
    }.getOrDefault("")

    /**
     * TCP connect samples in ms; empty when the host does not answer.
     * v1.0.21: made visible for the batch tester (Feature C) - the honest
     * "TCP handshake" probe is exactly this measurement, no rewriting.
     */
    fun tcpLatencyMs(host: String, port: Int, samples: Int): List<Long> {
        val out = mutableListOf<Long>()
        repeat(samples) {
            val t0 = System.nanoTime()
            val ok = runCatching {
                Socket().use { s ->
                    s.tcpNoDelay = true
                    s.connect(InetSocketAddress(host, port), 1500)
                }
                true
            }.getOrDefault(false)
            if (ok) out += (System.nanoTime() - t0) / 1_000_000
        }
        return out
    }

    private fun median(list: List<Long>): Long = list.sorted().let { it[it.size / 2] }

    /** A hand-rolled DNS A query answers over UDP -> UDP flows. */
    private fun udpWorks(): Boolean = runCatching {
        (0 until 2).any { dnsQueryMs("1.1.1.1", 53, "cloudflare.com", 1500) != null }
    }.getOrDefault(false)

    private fun ipv6Works(): Boolean = runCatching {
        Socket().use { s ->
            s.connect(InetSocketAddress(InetAddress.getByName("2606:4700:4700::1111"), 443), 3500)
            true
        }
    }.getOrDefault(false)

    /**
     * DPI middlebox heuristic (AetherST's, kept honest): TCP to 1.1.1.1 works
     * but an HTTPS 204 check dies, or the check answers 403/407 like a proxy
     * block page -> filtered network.
     */
    private fun looksLikeDpi(tcpSamples: List<Long>): Boolean = runCatching {
        val httpsCode = httpsStatusCode()
        when {
            httpsCode == null -> tcpSamples.isNotEmpty()
            httpsCode == 403 || httpsCode == 407 -> true
            else -> false
        }
    }.getOrDefault(false)

    private fun httpsStatusCode(): Int? = runCatching {
        val conn = java.net.URL("https://connectivitycheck.gstatic.com/generate_204")
            .openConnection() as HttpURLConnection
        conn.connectTimeout = 2500
        conn.readTimeout = 2500
        conn.instanceFollowRedirects = false
        val code = conn.responseCode
        conn.disconnect()
        code
    }.getOrNull()

    /** (ip, isp, country) from a direct geoip lookup; null when unreachable. */
    private suspend fun fetchGeoIp(): Triple<String, String, String>? = runCatching {
        val conn = java.net.URL("https://api.ip.sb/geoip").openConnection() as HttpURLConnection
        conn.connectTimeout = 5000
        conn.readTimeout = 5000
        conn.setRequestProperty("User-Agent", "aethergui/1.0")
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()
        val obj = json.parseToJsonElement(body).jsonObject
        fun str(key: String) = runCatching { obj[key]?.jsonPrimitive?.content }.getOrNull() ?: ""
        Triple(str("ip"), str("isp").ifBlank { str("organization") }, str("country"))
    }.recoverCatching {
        val trace = IpInfoFetcher.fetchDirect()
        if (trace != null && trace.ip.isNotBlank()) Triple(trace.ip, "", trace.loc) else null
    }.getOrNull()

    // --------------------------------------------------------------- MTU --

    /** DF-ping binary search over 1200..1500, AetherST's algorithm. */
    private fun discoverMtu(): MtuResult = runCatching {
        // The path ignores DF (some carriers do) -> the probe cannot measure
        // anything; report the safe default instead of a fake number.
        if (pingDfOk(2000)) return MtuResult(optimal = 1280, pathMtu = 1280)
        var lo = 1200
        var hi = 1500
        var best = 1200
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            if (pingDfOk(mid)) {
                best = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        // Leave headroom for QUIC/IP/UDP overhead (~60 B).
        MtuResult(optimal = (best - 60).coerceIn(1100, 1460), pathMtu = best)
    }.getOrDefault(MtuResult(optimal = 0, pathMtu = 0))

    private fun pingDfOk(totalSize: Int): Boolean = runCatching {
        // 20 B IP + 8 B ICMP ride on top of the ping payload size.
        val payload = max(totalSize - 28, 0)
        val p = ProcessBuilder(
            "ping", "-c", "1", "-W", "2", "-M", "do",
            "-s", payload.toString(), "1.1.1.1",
        ).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().use { it.readText() }
        val done = p.waitFor(4, TimeUnit.SECONDS)
        done && p.exitValue() == 0 && (out.contains("time=") || out.contains("bytes from"))
    }.getOrDefault(false)

    // --------------------------------------------------------------- DNS --

    private val DNS_CATALOG: List<DnsEntry> = listOf(
        // Iranian resolvers first: on Iranian lines they answer fastest and
        // keep domestic traffic domestic (AetherST's catalog, trimmed to 2 each).
        DnsEntry("Shecan", "178.22.122.100"),
        DnsEntry("Shecan", "185.51.200.2"),
        DnsEntry("Begzar", "185.55.226.26"),
        DnsEntry("Begzar", "185.55.225.25"),
        DnsEntry("Electro", "78.157.42.100"),
        DnsEntry("Radar", "10.202.10.10"),
        DnsEntry("403.online", "10.202.10.202"),
        // Global resolvers - what the tunnel itself should use once it is up.
        DnsEntry("Cloudflare", "1.1.1.1"),
        DnsEntry("Cloudflare", "1.0.0.1"),
        DnsEntry("Google", "8.8.8.8"),
        DnsEntry("Quad9", "9.9.9.9"),
    )

    /** Median RTT of 3 A-queries per server, an Iranian domain for realism. */
    private suspend fun benchmarkDns(): List<DnsEntry> = withContext(Dispatchers.IO) {
        DNS_CATALOG.map { entry ->
            ensureActive()
            val times = (0 until 3).mapNotNull { dnsQueryMs(entry.ip, 53, "aparat.com", 1400) }
            val ok = times.size >= 2
            entry.copy(medianMs = if (ok) median(times) else -1, ok = ok)
        }.sortedWith(
            compareByDescending<DnsEntry> { it.ok }
                .thenBy { if (it.ok) it.medianMs else Long.MAX_VALUE },
        )
    }

    private fun dnsQueryMs(server: String, port: Int, name: String, timeoutMs: Int): Long? = runCatching {
        val txid = (0..0xFFFF).random()
        val t0 = System.nanoTime()
        DatagramSocket().use { sock ->
            sock.soTimeout = timeoutMs
            val query = buildDnsQuery(name, txid)
            sock.send(DatagramPacket(query, query.size, InetSocketAddress(server, port)))
            val buf = ByteArray(512)
            val reply = DatagramPacket(buf, buf.size)
            sock.receive(reply)
            val ms = (System.nanoTime() - t0) / 1_000_000
            if (reply.length > 12 &&
                (buf[0].toInt() and 0xFF) == (txid shr 8) && (buf[1].toInt() and 0xFF) == (txid and 0xFF) &&
                (buf[3].toInt() and 0x0F) == 0 && (buf[7].toInt() and 0xFF) > 0
            ) ms else null
        }
    }.getOrNull()

    private fun buildDnsQuery(name: String, txid: Int): ByteArray {
        val q = ByteArrayOutputStream()
        q.write(txid shr 8); q.write(txid)
        q.write(0x01); q.write(0x00) // recursion desired
        q.write(0); q.write(1)       // one question
        q.write(0); q.write(0); q.write(0); q.write(0)
        name.split('.').forEach { label ->
            q.write(label.length.coerceAtMost(63))
            q.write(label.toByteArray(Charsets.UTF_8))
        }
        q.write(0)
        q.write(0); q.write(1)       // A
        q.write(0); q.write(1)       // IN
        return q.toByteArray()
    }

    // -------------------------------------------------------------- apply --

    /** True while a session is up or being negotiated - the advisor must wait. */
    fun sessionBusy(s: ConnectionState): Boolean =
        s == ConnectionState.CONNECTED || s == ConnectionState.CONNECTING ||
            s == ConnectionState.DISCONNECTING

    /**
     * Maps the winning combination onto a profile: the tested method, SNI
     * list, opener and fragmentation become the new configuration, plus the
     * "!IR" exit rule when the user asked to enforce the foreign exit.
     */
    fun applyRecommendation(profile: Profile, combo: Combo, enforceForeign: Boolean, ipv6Available: Boolean): Profile =
        profile.copy(
            method = combo.method,
            h2 = combo.h2,
            fragment = combo.fragment,
            fragmentSize = combo.fragmentSize,
            fragmentDelay = combo.fragmentDelay,
            opener = combo.opener,
            sni = combo.snis,
            peer = "", // the scan found the gateway during the test - let it scan again
            // IPv6 only helps when the line actually carries it; otherwise the
            // v6 attempt just delays the scan (the core falls back anyway).
            ipVersion = if (ipv6Available) profile.ipVersion else IpVersion.V4,
            exitLoc = if (enforceForeign) "!IR" else profile.exitLoc,
        )

    /** The top three working resolvers as a comma list for the VPN DNS setting. */
    fun bestDns(results: List<DnsEntry>): String =
        results.filter { it.ok }.sortedBy { it.medianMs }.take(3).joinToString(",") { it.ip }

    // ------------------------------------------- exit-location ladder (v1.0.11) --

    /** One candidate exit route the ladder really starts and measures. */
    data class LocationProbe(
        val id: String,
        /** Two-letter region a handshake helper is started in ("" = none). */
        val handshakeVia: String = "",
        /** NAT64 country for the gool route ("" = none). */
        val nat64: String = "",
        /** v1.0.20: psiphon exit region (--psiphon-region) for the psiphon routes. */
        val region: String = "",
        val method: Method = Method.MASQUE,
        /** Psiphon is its own transport family and can take minutes; the
         *  QUIC/WireGuard routes answer within the shared budget. */
        val startupSecs: Int = LOC_STARTUP_SECS,
        /** v1.0.20: UDP-independent routes (psiphon) still run on UDP-dead lines. */
        val needsUdp: Boolean = true,
    )

    data class LocationResult(
        val probe: LocationProbe,
        val status: ProbeStatus = ProbeStatus.PENDING,
        /** Spawn -> first byte of a REAL request through the tunnel, ms. */
        val connectMs: Long = -1,
        /** Median round-trip of the follow-up traces once the tunnel is up;
         * the steady-state speed, -1 when it was never measured. */
        val steadyMs: Long = -1,
        val exitCountry: String = "",
        val exitIp: String = "",
        val warp: Boolean = false,
        val failReason: String? = null,
        /** Localized reason shown when the ladder SKIPPED this probe. */
        val skipRes: Int? = null,
    )

    /** Per-probe budget: a handshake helper (psiphon in a region) takes longer. */
    private const val LOC_STARTUP_SECS = 80
    private const val LOC_GRACE_MS = 15_000L

    /**
     * The "which exit location actually connects best" ladder - real
     * measurements, not guesses. Each candidate is a probe core spawned with
     * the route pinned (a handshake helper in DE, gool through one NAT64
     * country, or psiphon anchored in a region), pushed a real trace, and
     * ranked by its answer: only routes whose exit really landed abroad
     * count, then by time to first byte.
     *
     * v1.0.20 "check ALL locations": the ladder no longer guesses - it now
     * walks EVERY route the core can positively steer: the German handshake
     * helper for masque AND mim, all four public NAT64 countries of gool,
     * and a psiphon sweep across the regions psiphon reliably hands out
     * from Iranian lines. UDP-dead lines skip only the routes that truly
     * need UDP; psiphon keeps running (its TCP transports survive).
     */
    private val LOCATION_LADDER = listOf(
        LocationProbe(id = "hv_de", method = Method.MASQUE, handshakeVia = "DE"),
        LocationProbe(id = "mim_de", method = Method.MIM, handshakeVia = "DE"),
        LocationProbe(id = "nat64_nl", method = Method.GOOL, nat64 = "NL"),
        LocationProbe(id = "nat64_gb", method = Method.GOOL, nat64 = "GB"),
        LocationProbe(id = "nat64_fi", method = Method.GOOL, nat64 = "FI"),
        LocationProbe(id = "nat64_us", method = Method.GOOL, nat64 = "US"),
        LocationProbe(id = "psi_nl", method = Method.PSIPHON_ONLY, region = "NL", startupSecs = 200, needsUdp = false),
        LocationProbe(id = "psi_de", method = Method.PSIPHON_ONLY, region = "DE", startupSecs = 200, needsUdp = false),
        LocationProbe(id = "psi_gb", method = Method.PSIPHON_ONLY, region = "GB", startupSecs = 200, needsUdp = false),
        LocationProbe(id = "psi_us", method = Method.PSIPHON_ONLY, region = "US", startupSecs = 200, needsUdp = false),
        LocationProbe(id = "psi_tr", method = Method.PSIPHON_ONLY, region = "TR", startupSecs = 200, needsUdp = false),
        // FR, not AE: AE is not a Psiphon egress region (see
        // Countries.PSIPHON_REGIONS), so an AE probe's verdict would
        // describe whatever region Psiphon silently substituted.
        LocationProbe(id = "psi_fr", method = Method.PSIPHON_ONLY, region = "FR", startupSecs = 200, needsUdp = false),
    )

    /** Starts the exit-location ladder, v1.0.12: the network is fingerprinted
     *  FIRST - its UDP reachability decides which routes are even worth
     *  spawning, and its facts are published for the screen - then each
     *  surviving route is really started, measured cold AND steady (median of
     *  follow-up traces), and only routes whose exit really landed abroad are
     *  ranked: by steady latency first, time-to-first-byte second.
     *
     *  Shares the single job slot with the main analysis so the two can
     *  never overlap the scratch port. */
    fun startLocationTest(context: Context): Job {
        // Emergency/builder probe cores own the scratch and auxiliary
        // ports; an advisor run beside them would measure collisions.
        if (EmergencyConnection.isRunning || ConfigBuilder.isRunning) {
            return scope.launch { }
        }
        // v1.1.7: the same fresh-start contract as the main analysis - a
        // winding-down run never eats the button.
        if (isRunning && !stopRequested) return job!!
        stopRequested = false
        val g = runGeneration.incrementAndGet()
        val appContext = context.applicationContext
        job = scope.launch(Dispatchers.IO) {
            fun say(block: (AdvisorState) -> AdvisorState) {
                if (runGeneration.get() == g) _state.update(block)
            }
            say { it.copy(locationRunning = true, locationResults = LOCATION_LADDER.map { LocationResult(it) }) }
            try {
                // 0. Fingerprint the live network before touching a single
                // core: every ladder route needs UDP (QUIC or WireGuard),
                // so on a UDP-dead line spawning them would only burn
                // minutes and hand back five identical failures.
                val fp = fingerprint(appContext)
                say { it.copy(fingerprint = fp) }
                val results = mutableListOf<LocationResult>()
                if (!fp.udp) {
                    // v1.0.20: only the routes that truly need UDP are
                    // skipped; psiphon's TCP transports keep running, so a
                    // UDP-dead line still gets honest location verdicts.
                    say { s ->
                        s.copy(
                            locationResults = LOCATION_LADDER.map {
                                if (it.needsUdp) {
                                    LocationResult(it, status = ProbeStatus.SKIPPED, skipRes = R.string.advisor_skip_udp)
                                } else {
                                    LocationResult(it, status = ProbeStatus.RUNNING)
                                }
                            },
                        )
                    }
                }
                LOCATION_LADDER.forEachIndexed { i, probe ->
                    ensureActive()
                    if (!fp.udp && probe.needsUdp) {
                        results.add(
                            LocationResult(probe, status = ProbeStatus.SKIPPED, skipRes = R.string.advisor_skip_udp),
                        )
                        say { s ->
                            s.copy(locationResults = results.toList() + LOCATION_LADDER.drop(results.size).map { LocationResult(it) })
                        }
                        return@forEachIndexed
                    }
                    say { s ->
                        s.copy(
                            locationResults = results + LocationResult(probe, ProbeStatus.RUNNING) +
                                LOCATION_LADDER.drop(results.size + 1).map { LocationResult(it) },
                        )
                    }
                    val r = runLocationProbe(appContext, probe)
                    results.add(r)
                    say { s ->
                        s.copy(
                            locationResults = results.toList() +
                                LOCATION_LADDER.drop(results.size).map { LocationResult(it) },
                        )
                    }
                }
                // Rank: foreign exits only; the STEADY latency decides (a
                // route that answers fast but then crawls loses to a calmer
                // one), with the cold time-to-first-byte as the tie-break.
                val best = results
                    .filter { it.status == ProbeStatus.OK && it.exitCountry.isNotBlank() && it.exitCountry != "IR" }
                    .sortedWith(
                        compareBy<LocationResult> { if (it.steadyMs > 0) it.steadyMs else it.connectMs }
                            .thenBy { it.connectMs },
                    )
                    .firstOrNull()
                say { it.copy(locationBest = best, locationRunning = false) }
                // v1.0.20: every ladder verdict lands in the availability
                // store - "which locations really connect" outlives the screen.
                Availability.saveLocationResults(results.toList())
                if (best != null) {
                    notifyAdvisor(
                        appContext,
                        title = appContext.localized().getString(R.string.advisor_notif_loc_title),
                        body = appContext.localized().getString(
                            R.string.advisor_notif_body_fmt,
                            probeLabel(appContext, best.probe),
                            best.exitCountry,
                            java.lang.String.format(java.util.Locale.US, "%.1f", best.connectMs / 1000.0),
                        ),
                    )
                } else {
                    notifyAdvisor(
                        appContext,
                        title = appContext.localized().getString(R.string.advisor_notif_none_title),
                        body = appContext.localized().getString(R.string.advisor_notif_none_body),
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                if (runGeneration.get() == g) {
                    _state.update { it.copy(locationRunning = false) }
                }
                throw e
            } catch (t: Throwable) {
                if (runGeneration.get() == g) {
                    _state.update { it.copy(locationRunning = false) }
                }
            }
        }
        return job!!
    }

    /** Localized one-line label of a ladder route, shared by the screen and
     *  the completion notification. */
    fun probeLabel(context: Context, probe: LocationProbe): String = when {
        probe.method == Method.MASQUE || probe.method == Method.MIM ->
            context.localized().getString(R.string.advisor_loc_hv, probe.handshakeVia)
        probe.method == Method.PSIPHON_ONLY ->
            context.localized().getString(R.string.advisor_loc_psiphon, probe.region)
        else ->
            context.localized().getString(R.string.advisor_loc_nat64, probe.nat64)
    }

    /** Quiet completion notification; creative, brief, and tappable. */
    private fun notifyAdvisor(context: Context, title: String, body: String) {
        runCatching {
            com.aethergui.app.service.NotificationHelper.advisorResult(context, title, body)
        }
    }

    /** The CLI for one location probe: the route is pinned, the port is the
     *  shared scratch port, and the scan stays fresh per candidate. */
    private fun locationArgs(probe: LocationProbe, filesDir: File): List<String> {
        val args = mutableListOf<String>()
        args += listOf("--config", File(filesDir, "aether.toml").absolutePath)
        args += listOf("--ip", "v4")
        when (probe.method) {
            Method.MASQUE -> {
                args += "--masque"
                // handshake-via is HTTP/3-only and IPv4-only; the probe is both.
                args += listOf("--handshake-via", probe.handshakeVia)
            }
            Method.MIM -> {
                args += "--mim"
                args += listOf("--handshake-via", probe.handshakeVia)
            }
            Method.GOOL -> {
                args += "--gool"
                // A named NAT64 is honoured exclusively: when its NAT64s do
                // not answer the probe fails - which is exactly the signal.
                args += listOf("--nat64", probe.nat64)
            }
            Method.PSIPHON_ONLY -> {
                // v1.0.20: psiphon anchored to one region; a region psiphon
                // cannot reach fails the probe - exactly the verdict asked for.
                args += "--psiphon-only"
                args += listOf("--psiphon-region", probe.region)
            }
            else -> {}
        }
        args += listOf("--bind", "127.0.0.1:$PROBE_PORT")
        args += listOf("--scan", "balanced")
        args += listOf("--no-quick-reconnect")
        args += listOf("--noize", "off")
        args += listOf("--startup-secs", probe.startupSecs.toString())
        return args
    }

    /** Spawns one pinned-route core and measures it with a real trace. */
    private suspend fun runLocationProbe(context: Context, probe: LocationProbe): LocationResult =
        withContext(Dispatchers.IO) {
            val binary = File(context.applicationInfo.nativeLibraryDir, "libaether.so")
            val logs = ArrayDeque<String>()
            var proc: Process? = null
            try {
                val pb = ProcessBuilder(listOf(binary.absolutePath) + locationArgs(probe, context.filesDir))
                    .redirectErrorStream(true)
                pb.environment()["HOME"] = context.filesDir.absolutePath
                pb.environment()["TMPDIR"] = context.cacheDir.absolutePath
                proc = pb.start()
                val startedAt = System.currentTimeMillis()

                val fatal = java.util.concurrent.atomic.AtomicReference<String?>(null)
                val drain = Thread({
                    try {
                        proc!!.inputStream.bufferedReader(Charsets.UTF_8).forEachLine { line ->
                            synchronized(logs) {
                                if (logs.size >= 120) logs.removeFirst()
                                logs.addLast(line)
                            }
                            val l = line.lowercase()
                            if (l.contains("no usable masque gateway") ||
                                l.contains("no usable warp endpoint") ||
                                l.contains("tunnel startup timed out") ||
                                l.contains("fatal") || l.contains("panic")
                            ) {
                                fatal.compareAndSet(null, line)
                            }
                        }
                    } catch (_: Throwable) {
                    }
                }, "advisor-loc-${probe.id}")
                drain.isDaemon = true
                drain.start()

                val deadline = startedAt + probe.startupSecs * 1000L + LOC_GRACE_MS
                var info: IpInfo? = null
                while (isActive && System.currentTimeMillis() < deadline) {
                    if (fatal.get() != null) break
                    delay(TRACE_POLL_MS)
                    info = IpInfoFetcher.fetch(PROBE_PORT, timeoutMs = 8_000)
                    if (info != null && info.ip.isNotBlank()) break
                }

                if (info != null && info.ip.isNotBlank()) {
                    // v1.0.12: the first answer alone can be luck. Two more
                    // real traces ride the same tunnel; their median round-trip
                    // is the steady speed, and a tunnel that cannot carry
                    // them both is called a failure, not a winner.
                    val firstByteAt = System.currentTimeMillis()
                    val followUps = mutableListOf<Long>()
                    var flaky = 0
                    repeat(2) {
                        delay(600)
                        val t0 = System.currentTimeMillis()
                        val more = IpInfoFetcher.fetch(PROBE_PORT, timeoutMs = 8_000)
                        if (more != null && more.ip.isNotBlank()) {
                            followUps += System.currentTimeMillis() - t0
                        } else {
                            flaky++
                        }
                    }
                    if (flaky >= 2) {
                        LocationResult(
                            probe = probe,
                            status = ProbeStatus.FAIL,
                            failReason = context.localized().getString(R.string.advisor_loc_unstable),
                        )
                    } else {
                        val steady = followUps.sorted().let {
                            if (it.isEmpty()) -1L else it[it.size / 2]
                        }
                        LocationResult(
                            probe = probe,
                            status = ProbeStatus.OK,
                            connectMs = firstByteAt - startedAt,
                            steadyMs = steady,
                            exitCountry = info.loc,
                            exitIp = info.ip,
                            warp = info.warpOn,
                        )
                    }
                } else {
                    LocationResult(
                        probe = probe,
                        status = ProbeStatus.FAIL,
                        failReason = fatal.get() ?: synchronized(logs) { logs.lastOrNull() } ?: "timeout",
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                LocationResult(probe = probe, status = ProbeStatus.FAIL, failReason = t.message ?: t.javaClass.simpleName)
            } finally {
                try {
                    proc?.destroy()
                    if (proc != null && !proc.waitFor(2, TimeUnit.SECONDS)) proc.destroyForcibly()
                } catch (_: Throwable) {
                }
            }
        }

    /** Maps a winning location onto the profile: the route that measured
     *  best becomes the configuration, with the exit rule it proved. */
    fun applyLocation(profile: Profile, result: LocationResult): Profile {
        val p = result.probe
        return when (p.method) {
            Method.MASQUE -> profile.copy(
                method = Method.MASQUE,
                handshakeVia = p.handshakeVia,
                nat64 = "",
                // The helper's region is the exit policy by itself (the core
                // sets --exit-loc to the region); do not stack a second rule.
                exitLoc = "",
            )
            Method.MIM -> profile.copy(
                method = Method.MIM,
                handshakeVia = p.handshakeVia,
                nat64 = "",
                exitLoc = "",
            )
            Method.GOOL -> profile.copy(
                method = Method.GOOL,
                nat64 = p.nat64,
                handshakeVia = "",
                exitLoc = "",
            )
            Method.PSIPHON_ONLY -> profile.copy(
                method = Method.PSIPHON_ONLY,
                psiphonRegion = p.region,
            )
            else -> profile
        }
    }
}
