package com.aethergui.app.core

import android.content.Context
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap

/**
 * v1.0.20: runs the bundled Xray core (libxray.so, injected from PattNG) as
 * a child process - the same lifecycle the aether core already has:
 * owner-marked spawn, orphan reaping, streamed log into the shared buffer.
 *
 * The phase handling is intentionally simpler than [AetherProcess]: Xray has
 * no scan/register/handshake story, so as soon as the process is alive the
 * engine reports READY - but alive is NOT connected. "Connected" is gated
 * on real traffic through the outbound ([SocksProbe.trafficVerified] via
 * [Engines.connectedGate]); a listening inbound with a dead server behind
 * it must never read as a working tunnel.
 *
 * Instant exits (bad config, unusable fields) are counted here: after
 * [MAX_INSTANT_EXITS] consecutive runs that die inside [INSTANT_EXIT_MS]
 * the watchdog/services stop relaunching and surface [fatalErrorLine]
 * instead of restart-looping forever behind a "Connecting" spinner.
 */
object XrayProcess {

    /** Absolute path of the bundled Xray core for this device's ABI. */
    fun corePath(context: Context): String =
        File(context.applicationInfo.nativeLibraryDir, "libxray.so").absolutePath

    /** True when this build actually ships the Xray core (64-bit ABIs only). */
    fun available(context: Context): Boolean = File(corePath(context)).exists()

    @Volatile
    private var process: Process? = null

    @Volatile
    private var configPath: String? = null

    val isRunning: Boolean get() = process?.isAlive == true

    /** A run dying inside this window counts as an instant (fatal) exit. */
    const val INSTANT_EXIT_MS = 10_000L

    /** Consecutive instant exits after which relaunching is given up. */
    const val MAX_INSTANT_EXITS = 3

    /** How long a traffic-verified run must live before the watchdog
     *  treats the session as stable and resets its restart counter. */
    private const val STABLE_RUN_MS = 30_000L

    @Volatile
    private var startedAtMs: Long = 0L

    /** Processes [stop] is deliberately killing, so their exits are never
     *  counted as fatal instant exits. Only added while still alive: a
     *  process that already died on its own keeps its fatal verdict. A set,
     *  not a single slot - a fast stop->start->stop must not lose the first
     *  mark before its drain thread runs. */
    private val intentionalStops: MutableSet<Process> =
        Collections.newSetFromMap(IdentityHashMap())

    /** Last non-blank log line of the current/last run, for error banners. */
    @Volatile
    var lastLogLine: String? = null
        private set

    /** Last error-looking log line of the current/last run. */
    @Volatile
    var lastFatalLine: String? = null
        private set

    /** The run's "Failed to start: ..." line when it has one - the
     *  core's own verdict, preferred over every other line in banners. */
    @Volatile
    var lastFailedLine: String? = null
        private set

    /** Non-null when the core refused the CONFIG itself (it will refuse
     *  the identical config on every relaunch): fatal immediately, no
     *  instant-exit streak and no watchdog retry loop. */
    @Volatile
    var configInvalidLine: String? = null
        private set

    @Volatile
    var lastExitCode: Int = Int.MIN_VALUE
        private set

    /** Consecutive runs that died inside [INSTANT_EXIT_MS] unprompted. */
    @Volatile
    var consecutiveInstantExits: Int = 0
        private set

    /** True once real traffic crossed this run's outbound (the CONNECTED
     *  gate); reset on every start. */
    @Volatile
    var trafficVerified: Boolean = false
        private set

    /** Milliseconds the current run has been alive; 0 when not running. */
    fun uptimeMs(): Long =
        if (isRunning && startedAtMs > 0L) System.currentTimeMillis() - startedAtMs else 0L

    /** Verified AND long-lived: the only Xray state that earns a clean
     *  restart counter (alive alone used to reset it every watchdog tick,
     *  so an instant-exit loop never accumulated attempts). */
    fun isStable(): Boolean = isRunning && trafficVerified && uptimeMs() >= STABLE_RUN_MS

    fun markTrafficVerified() {
        trafficVerified = true
    }

    /** Fresh user connect / profile switch: the instant-exit streak of a
     *  previous session or profile must not cap this one. Watchdog
     *  relaunches deliberately do NOT reset it. */
    fun resetInstantExitStreak() {
        consecutiveInstantExits = 0
        lastFatalLine = null
        lastFailedLine = null
        configInvalidLine = null
    }

    /** The line to show the user for a failed run: the core's real
     *  "Failed to start" verdict first, then a fatal-looking line,
     *  else whatever Xray said last. A deprecation warning is never
     *  the answer (see [looksFatal]). */
    fun errorDetail(): String? = lastFailedLine ?: lastFatalLine ?: lastLogLine

    /** Non-null once relaunching must stop: immediately for a config
     *  the core refuses to load, else once the instant-exit cap is
     *  hit. This detail goes into the error banner. */
    fun fatalErrorLine(): String? =
        configInvalidLine ?: if (consecutiveInstantExits >= MAX_INSTANT_EXITS) {
            errorDetail() ?: (
                "xray exited immediately ${consecutiveInstantExits} times" +
                    if (lastExitCode != Int.MIN_VALUE) " (code $lastExitCode)" else ""
                )
        } else {
            null
        }

    /**
     * Starts Xray with the rendered config. Returns false (with the reason in
     * the shared log) when the binary is missing - 32-bit builds of the APK
     * carry no Xray, the official release only publishes arm64 + x86_64.
     *
     * v1.0.22, the protocol-combination option: [hop] is the profile the main
     * outbound tunnels through (standard Xray proxySettings chaining). Null or
     * an unusable hop connects direct; either way the log says which shape
     * actually went out.
     */
    fun start(context: Context, profile: Profile, port: Int, bindAll: Boolean, hop: Profile? = null): Boolean {
        // Last line of defence (ConnectionManager/Engines check first
        // with a localized reason): a plaintext public VLESS/Trojan
        // config is refused by the core at load, every time - never
        // spawn it and let the watchdog loop on the refusal.
        XrayConfig.unsupportedReason(profile)?.let { reason ->
            configInvalidLine =
                "unsupported config ($reason): ${profile.method.methodLabel} " +
                    "without TLS/encryption to a public address " +
                    "(${profile.xrayAddress}:${profile.xrayPort})"
            AetherProcess.append("[-] xray not started: $configInvalidLine")
            return false
        }
        stop()
        AetherProcess.reapStale(context, alsoBinary = corePath(context))
        val binary = File(corePath(context))
        if (!binary.exists()) {
            AetherProcess.append("[-] xray core not found: ${binary.absolutePath}")
            AetherProcess.append("[-] Xray ships on 64-bit devices only (arm64 / x86_64)")
            return false
        }
        if (!binary.canExecute() && !binary.setExecutable(true, false)) {
            AetherProcess.append("[-] xray core not executable: ${binary.absolutePath}")
        }
        val usableHop = hop?.takeIf {
            it.method.chainableTcp && it.xrayAddress.isNotBlank() && it.xrayPort > 0 &&
                it.chainProfileId.isBlank() && XrayConfig.unsupportedReason(it) == null
        }
        if (profile.chainProfileId.isNotBlank() && usableHop == null) {
            // Honest connect: the saved chain points nowhere dialable, so the
            // session runs direct and says so instead of failing mid-handshake.
            AetherProcess.append("[!] chain hop unusable - connecting direct (protocol combination off)")
        }
        // v1.1.1: the config write used to sit OUTSIDE the try below - one
        // ENOSPC/IO failure threw straight out of start() into whichever
        // coroutine called it (watchdog, switcher, foreign-exit guard) and,
        // before the CoroutineExceptionHandler fix, that meant the whole
        // process dying in the background. It is inside the guarded block
        // now, so a failed write is an honest start failure like any other.
        return try {
            val file = File(context.cacheDir, "xray-config.json")
            file.writeText(XrayConfig.configJson(profile, port, bindAll, usableHop))
            configPath = file.absolutePath
            val pb = ProcessBuilder(listOf(binary.absolutePath, "run", "-c", file.absolutePath))
                .redirectErrorStream(true)
            pb.environment()["HOME"] = context.filesDir.absolutePath
            pb.environment()["TMPDIR"] = context.cacheDir.absolutePath
            pb.environment()[AetherProcess.ownerEnv] = android.os.Process.myPid().toString()
            val p = pb.start()
            process = p
            startedAtMs = System.currentTimeMillis()
            trafficVerified = false
            lastLogLine = null
            lastFatalLine = null
            lastFailedLine = null
            configInvalidLine = null
            lastExitCode = Int.MIN_VALUE
            val runStartedAtMs = startedAtMs
            Thread({ drain(p, runStartedAtMs) }, "xray-stdout").apply {
                isDaemon = true
                start()
            }
            val chainNote = usableHop?.let { " via ${it.method.methodLabel} (${it.name})" } ?: ""
            AetherProcess.append("[+] xray started (${profile.method.methodLabel} -> ${profile.xrayAddress}:${profile.xrayPort})$chainNote")
            true
        } catch (t: Throwable) {
            AetherProcess.append("[-] xray launch failed: ${t.message ?: t.javaClass.simpleName}")
            false
        }
    }

    /** Stops Xray first politely then with SIGKILL; safe to call anytime. */
    fun stop() {
        val p = process ?: return
        process = null
        // Mark only a still-live process: if it already died by itself the
        // drain thread owns the fatal verdict and must still count it.
        if (p.isAlive) synchronized(intentionalStops) { intentionalStops.add(p) }
        try { p.destroy() } catch (_: Throwable) {}
        try {
            if (!p.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) {
                p.destroyForcibly()
                // SIGKILL only ASKS the kernel: without this wait the
                // dying core can still hold the SOCKS port when the next
                // core binds, and the fresh core dies on its bind.
                p.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)
            }
        } catch (_: InterruptedException) {
            p.destroyForcibly()
            runCatching { p.waitFor(2, java.util.concurrent.TimeUnit.SECONDS) }
        }
        AetherProcess.append("[-] xray stopped")
    }

    private fun drain(p: Process, runStartedAtMs: Long) {
        var runLastLine: String? = null
        var runFatalLine: String? = null
        try {
            p.inputStream.bufferedReader(Charsets.UTF_8).forEachLine { line ->
                AetherProcess.append(line)
                val trimmed = line.trim()
                if (trimmed.isNotEmpty()) {
                    // Bounded: a config dump line must not flood the banner.
                    runLastLine = trimmed.take(300)
                    lastLogLine = runLastLine
                    if (isFailedLine(trimmed)) lastFailedLine = runLastLine
                    if (isConfigInvalidLine(trimmed)) {
                        configInvalidLine = runLastLine
                    }
                    if (looksFatal(trimmed)) {
                        runFatalLine = runLastLine
                        lastFatalLine = runFatalLine
                    }
                }
            }
        } catch (_: Throwable) {}
        val code = try {
            p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)
            p.exitValue()
        } catch (_: Throwable) {
            Int.MIN_VALUE
        }
        val intentional = synchronized(intentionalStops) { intentionalStops.remove(p) }
        if (intentional) {
            // Deliberate stop: stop() already logged it, and the exit must
            // never count toward the instant-exit cap.
            return
        }
        lastExitCode = code
        // The banner detail is THIS run's last word, even when the fatal
        // line was not error-shaped enough for looksFatal() - but a
        // deprecation warning is never that word.
        if (runFatalLine == null && runLastLine?.let { !isDeprecationWarning(it) } == true) {
            lastFatalLine = runLastLine
        }
        val runMs = System.currentTimeMillis() - runStartedAtMs
        consecutiveInstantExits = if (runMs < INSTANT_EXIT_MS) {
            consecutiveInstantExits + 1
        } else {
            // A run that lived a real life breaks the streak.
            0
        }
        if (code != 0 && code != Int.MIN_VALUE) {
            AetherProcess.append("[-] xray exited with code $code (check the server fields)")
        } else {
            AetherProcess.append("[-] xray stopped")
        }
        if (consecutiveInstantExits > 0) {
            AetherProcess.append(
                "[-] xray died after ${runMs}ms " +
                    "(instant exit $consecutiveInstantExits/$MAX_INSTANT_EXITS)" +
                    (errorDetail()?.let { ": $it" } ?: ""),
            )
        }
    }

    /**
     * A deprecation warning, e.g. `[Warning] common/errors: This
     * feature "host" in "headers" is deprecated...` or the WebSocket
     * transport warning. These ride EVERY start of a working config;
     * the old substring check matched the "error" inside
     * "common/errors" and promoted the warning to the error banner,
     * hiding the real "Failed to start" line behind it.
     */
    internal fun isDeprecationWarning(line: String): Boolean {
        val lower = line.lowercase(java.util.Locale.US)
        return "deprecated" in lower || "[warning]" in lower
    }

    /** The core's own start verdict: `Failed to start: main: failed
     *  to load config files: [...] > infra/conf: ...`. */
    internal fun isFailedLine(line: String): Boolean =
        "failed to start" in line.lowercase(java.util.Locale.US)

    /**
     * The core refused the config itself, so relaunching the identical
     * config can only refuse again: the plaintext-public prohibition
     * and config-load failures. Network/dial errors are NOT this -
     * those may heal and keep the ordinary reconnect story.
     */
    internal fun isConfigInvalidLine(line: String): Boolean {
        val lower = line.lowercase(java.util.Locale.US)
        return ("without tls" in lower && "prohibited" in lower) ||
            "failed to load config" in lower ||
            "failed to build outbound config" in lower ||
            "failed to build inbound config" in lower
    }

    internal fun looksFatal(line: String): Boolean {
        if (isDeprecationWarning(line)) return false
        val lower = line.lowercase(java.util.Locale.US)
        return "failed" in lower || "[error]" in lower || "fatal" in lower ||
            "panic" in lower || "invalid" in lower
    }
}
