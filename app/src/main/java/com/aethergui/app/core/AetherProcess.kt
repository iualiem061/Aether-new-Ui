package com.aethergui.app.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.net.InetSocketAddress

/**
 * Runs the bundled aether binary as a child process and streams its output
 * into a bounded log buffer. The binary lives in the app's native library
 * directory as libaether.so so it is executable on API 29+.
 */
object AetherProcess {

    private const val LOG_CAPACITY = 2000

    private val EMAIL_REGEX = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")

    /**
     * Owner mark, PattNG's PATTNG_AETHER_OWNER pattern: the Rust core has no
     * parent-death handling, so a core whose app process died keeps running
     * until something else kills it. The mark lets the next app process find
     * and reap exactly those orphans before they wedge the SOCKS port.
     */
    private const val OWNER_ENV = "AETHERGUI_OWNER"

    /** v1.0.20: exposed for XrayProcess - both cores carry the same mark. */
    val ownerEnv: String get() = OWNER_ENV
    private val logLines = ArrayDeque<String>(LOG_CAPACITY)

    private val _phase = MutableStateFlow(CorePhase.STARTING)
    val phase: StateFlow<CorePhase> = _phase.asStateFlow()

    /** Fatal reasons the core reported about itself, for user-facing errors. */
    enum class CoreFatal { NONE, STARTUP_TIMEOUT, NO_GATEWAY, PSIPHON, EXIT_POLICY }

    private val _fatal = MutableStateFlow(CoreFatal.NONE)
    val fatal: StateFlow<CoreFatal> = _fatal.asStateFlow()

    private val _log = MutableStateFlow(0L)
    val logVersion: StateFlow<Long> = _log.asStateFlow()

    /**
     * True while the core is blocked on stdin waiting for the Zero Trust
     * one-time login code it emailed ("Enter the code: "). The UI shows
     * its code field off this and answers via [submitAccessCode]. The
     * code itself is never logged anywhere.
     */
    private val _awaitingAccessCode = MutableStateFlow(false)
    val awaitingAccessCode: StateFlow<Boolean> = _awaitingAccessCode.asStateFlow()

    /** Serializes stdin writes so two submits can never interleave. */
    private val stdinLock = Any()

    @Volatile
    private var process: Process? = null

    /**
     * One-shot per session: set when the connect path already retried the
     * HTTP/3 failure with the TCP (h2) transport. Reset by a fresh
     * [ConnectionManager.connect]; the watchdog keeps retrying the variant it
     * finds running, so the flag never blocks watchdog relaunches.
     */
    @Volatile
    var h2FallbackTried: Boolean = false

    /**
     * One-shot per session, v1.0.18: set when a pinned --peer that never
     * verified has been retried with the automatic endpoint scan. A forced
     * peer makes the core skip its own scan ("probe skipped"), so a dead pin
     * would otherwise fail every reconnect with the same four dead profiles.
     * Reset by a fresh [ConnectionManager.connect].
     */
    @Volatile
    var peerFallbackTried: Boolean = false

    /** Exit-policy refusals seen this run; four verdicts = EXIT_POLICY. */
    private var exitRejects = 0

    @Volatile
    var lastExitCode: Int = Int.MIN_VALUE
        private set

    val isRunning: Boolean get() = process?.isAlive == true

    /** Absolute path of the bundled core for the ABI this device is running. */
    fun corePath(context: Context): String {
        // BuildConfig ABI filtering means only one lib lands in nativeLibraryDir,
        // so the plain directory works on real devices and emulators alike.
        return File(context.applicationInfo.nativeLibraryDir, "libaether.so").absolutePath
    }

    /** Appends a line to the visible log buffer (used by ConnectionManager too). */
    fun append(line: String) = appendLog(line)

    /**
     * Answers the core's login-code prompt on its stdin. The code is
     * written verbatim (trimmed) plus a newline and is NEVER logged.
     * Clears [awaitingAccessCode] on a successful write; a wrong code
     * makes the core prompt again, which sets it back. Returns false
     * when no live core is there to receive it.
     */
    fun submitAccessCode(code: String): Boolean {
        val p = process ?: return false
        if (!p.isAlive) {
            _awaitingAccessCode.value = false
            return false
        }
        return synchronized(stdinLock) {
            // The session may have been replaced while we waited.
            if (process !== p || !p.isAlive) {
                false
            } else {
                runCatching {
                    p.outputStream.write((code.trim() + "\n").toByteArray(Charsets.UTF_8))
                    p.outputStream.flush()
                }.isSuccess.also { ok ->
                    if (ok) _awaitingAccessCode.value = false
                }
            }
        }
    }

    /**
     * Kills aether cores left behind by a dead app process - PattNG's
     * reapStale. The core ignores SIGPIPE and has no parent-death handling,
     * so after a sudden exit (crash, swipe-away, vendor low-memory kill) an
     * orphaned core keeps holding the SOCKS port and the identity files, and
     * the next connect wedges in "Connecting" forever. Every core carries our
     * [OWNER_ENV] with the pid of the app process that spawned it; when that
     * pid no longer exists the core is an orphan and is SIGKILLed here.
     *
     * Cores of THIS process are never touched: they belong to the running
     * session (the pre-flight in [start] handles its own previous core).
     * Runs bounded (a few dozen ms), swallows every failure - /proc access
     * varies per vendor - and is safe to call from any lifecycle path.
     */
    fun reapStale(context: Context, alsoBinary: String? = null): Int {
        val killed = runCatching {
            val myBinary = corePath(context)
            val extraBinary = alsoBinary?.takeIf { it != myBinary }
            val myPid = android.os.Process.myPid()
            val pids = mutableListOf<Int>()
            File("/proc").listFiles { f -> f.name.toIntOrNull() != null }
                ?.forEach { entry ->
                    val pid = entry.name.toIntOrNull() ?: return@forEach
                    if (pid <= 1) return@forEach
                    // Cheap pre-filter by cmdline, then the owner decision.
                    val cmdline = runCatching {
                        File(entry, "cmdline").readBytes().toString(Charsets.ISO_8859_1)
                    }.getOrNull() ?: return@forEach
                    // v1.0.20: matches either bundled core (aether or xray).
                    val ours = cmdline.contains(myBinary) ||
                        (extraBinary != null && cmdline.contains(extraBinary))
                    if (!ours) return@forEach
                    val owner = readOwnerPid(entry)
                    // Unmarked or foreign-owner cores belong to older versions
                    // or dead processes: orphan either way.
                    if (owner != null && owner == myPid) return@forEach
                    pids += pid
                }
            pids.forEach { pid ->
                runCatching {
                    appendLog("[-] reaping orphaned core pid $pid")
                    android.os.Process.killProcess(pid)
                }
            }
            // Bounded wait until the kills land; a held port would break the
            // next start's bind (PattNG's awaitGone).
            val deadline = System.currentTimeMillis() + 2_000
            while (System.currentTimeMillis() < deadline &&
                pids.any { File("/proc/$it").exists() }
            ) {
                Thread.sleep(50)
            }
            pids.size
        }.getOrDefault(0)
        return killed
    }

    /** Reads AETHERGUI_OWNER out of /proc/<pid>/environ; null when absent/unreadable. */
    private fun readOwnerPid(entry: File): Int? = runCatching {
        val environ = File(entry, "environ").readBytes().toString(Charsets.ISO_8859_1)
        environ.split('\u0000').firstOrNull { it.startsWith("$OWNER_ENV=") }
            ?.substringAfter('=')?.toIntOrNull()
    }.getOrNull()

    /**
     * Starts the core. Returns false when the process could not be spawned,
     * and records the underlying reason in the log buffer so the Logs tab
     * shows exactly what failed (missing binary, permission, ENOEXEC …).
     */
    fun start(context: Context, args: List<String>, env: Map<String, String> = emptyMap()): Boolean {
        if (isRunning) {
            // A previous core is still winding down from a just-finished
            // session. SIGKILL it right away - a new session never wants the
            // old one, and reporting "started" on a dying process left the UI
            // connecting to a socket that was about to vanish.
            appendLog("[-] previous core still alive; force-stopping it first")
            runCatching { process?.destroyForcibly() }
            // v1.0.23 deep fix (the user's log: "previous core still alive"
            // followed by a fresh core that died on the busy SOCKS port):
            // destroyForcibly() only ASKS the kernel - the process can still
            // hold the port for a few hundred milliseconds. Reap it BEFORE
            // spawning the new one; the wait is bounded and the call site is
            // a service thread that tolerates a sub-2s pause.
            val dying = process
            process = null
            runCatching {
                if (dying != null && !dying.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) {
                    appendLog("[-] previous core did not die in time; continuing anyway")
                }
            }
        }
        // Reap cores orphaned by an earlier, now-dead app process (crash,
        // swipe-away, vendor kill): they hold the SOCKS port and identity
        // files and make every later start wedge in "Connecting".
        runCatching { reapStale(context) }
        _phase.value = CorePhase.STARTING
        _fatal.value = CoreFatal.NONE
        _awaitingAccessCode.value = false
        exitRejects = 0
        // The APK ships with extractNativeLibs so the installer unpacks the
        // bundled core here; nativeLibraryDir is the only exec-allowed path on
        // API 29+ (exec from app data dirs is blocked by the W^X restriction).
        val binary = File(corePath(context))
        if (!binary.exists()) {
            append("[-] core binary not found: ${binary.absolutePath}")
            append("[-] nativeLibraryDir: ${binary.parentFile?.list()?.joinToString(" ") ?: "(empty)"}")
            lastExitCode = Int.MIN_VALUE
            return false
        }
        if (!binary.canExecute() && !binary.setExecutable(true, false)) {
            append("[-] core binary not executable: ${binary.absolutePath}")
        }
        return try {
            val pb = ProcessBuilder(listOf(binary.absolutePath) + args)
                .redirectErrorStream(true)
            pb.environment()["HOME"] = context.filesDir.absolutePath
            pb.environment()["TMPDIR"] = context.cacheDir.absolutePath
            // Where the pt/ companions live (libpsiphon-tunnel-core.so):
            // the core looks for them in AETHER_NATIVE_LIB_DIR.
            binary.parentFile?.absolutePath?.let { pb.environment()["AETHER_NATIVE_LIB_DIR"] = it }
            pb.environment()[OWNER_ENV] = android.os.Process.myPid().toString()
            env.forEach { (k, v) -> pb.environment()[k] = v }
            val p = pb.start()
            process = p
            Thread({ drain(p) }, "aether-stdout").apply {
                isDaemon = true
                start()
            }
            true
        } catch (t: Throwable) {
            append("[-] core launch failed: ${t.message ?: t.javaClass.simpleName}")
            lastExitCode = Int.MIN_VALUE
            false
        }
    }

    /** Stops the core, first politely then with SIGKILL. */
    fun stop() {
        _awaitingAccessCode.value = false
        val p = process ?: return
        process = null
        try {
            p.destroy()
        } catch (_: Throwable) {}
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
        append("[-] core stopped")
        _phase.value = CorePhase.STARTING
    }

    /**
     * True when the SOCKS port can be bound right now - PattNG's
     * checkSessionPorts. TIME_WAIT leftovers do not count (reuseAddress,
     * exactly like the core's own listener); a live listener does.
     */
    fun portFree(port: Int): Boolean = runCatching {
        java.net.ServerSocket().use { s ->
            s.reuseAddress = true
            s.bind(InetSocketAddress("127.0.0.1", port))
            true
        }
    }.getOrDefault(false)

    fun clearLog() {
        synchronized(logLines) { logLines.clear() }
        _log.update { it + 1 }
    }

    fun logSnapshot(): List<String> = synchronized(logLines) { logLines.toList() }

    private fun drain(p: Process) {
        try {
            // Chunked reads, not readLine: the login-code prompt
            // ("Enter the code: ") is flushed WITHOUT a newline while
            // the core blocks on stdin, so a line reader would only
            // surface it after the answer it is waiting for.
            val reader = p.inputStream.bufferedReader(Charsets.UTF_8)
            val chunk = CharArray(1024)
            val partial = StringBuilder()
            while (true) {
                val n = reader.read(chunk)
                if (n < 0) break
                for (i in 0 until n) {
                    val c = chunk[i]
                    if (c == '\n') {
                        val line = partial.toString().removeSuffix("\r")
                        partial.clear()
                        appendLog(line)
                        detectPhase(line)
                    } else {
                        partial.append(c)
                    }
                }
                if (partial.isNotEmpty()) detectAccessCodePrompt(partial.toString())
            }
            if (partial.isNotEmpty()) {
                val line = partial.toString().removeSuffix("\r")
                appendLog(line)
                detectPhase(line)
            }
        } catch (_: Throwable) {}
        // The stream hits EOF (SIGTERM/SIGKILL closes the pipes) BEFORE the
        // kernel reaps the child, so exitValue() here races and throws
        // IllegalThreadStateException("process hasn't exited") - the uncaught
        // "pressed connect and the app threw me out" crash. waitFor() first,
        // and treat a still-hungry child as "no code" instead of dying.
        val code = try {
            p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)
            p.exitValue()
        } catch (_: Throwable) {
            Int.MIN_VALUE
        }
        lastExitCode = code
        // Only the CURRENT core owns the prompt state; a dying previous
        // core must not clear a fresh session's awaiting flag.
        if (process === p) _awaitingAccessCode.value = false
        appendLog(if (code == Int.MIN_VALUE) "[-] core stopped" else "[-] core exited with code $code")
    }

    private fun appendLog(line: String) {
        detectAccessCodePrompt(line)
        // The core's login-code lines name the mailbox it emailed;
        // the address is an auth value and stays out of the log.
        val stored = if (line.contains("login code", ignoreCase = true) ||
            line.contains("enter the code", ignoreCase = true)
        ) {
            line.replace(EMAIL_REGEX, "***")
        } else {
            line
        }
        synchronized(logLines) {
            if (logLines.size >= LOG_CAPACITY) logLines.removeFirst()
            logLines.addLast(stored)
        }
        _log.update { it + 1 }
    }

    /**
     * Watches core output for the Zero Trust login-code prompt. Sets
     * [awaitingAccessCode] when the core asks for the emailed code
     * (including the retry prompt after a wrong code) and clears it
     * once sign-in lands. Only the prompt text is matched - the code
     * the user submits never passes through the log.
     */
    private fun detectAccessCodePrompt(text: String) {
        val l = text.lowercase()
        when {
            l.contains("enter the code") ||
                l.contains("login code was emailed") ||
                l.contains("waiting for the login code") ->
                _awaitingAccessCode.value = true
            l.contains("signed in to team") ||
                l.contains("zero trust: signed in") ->
                _awaitingAccessCode.value = false
        }
    }

    private fun detectPhase(line: String) {
        val l = line.lowercase()
        // Fatal, self-reported reasons: surface them within a second instead
        // of waiting for the 45s dead-process detector.
        when {
            l.contains("tunnel startup timed out") -> _fatal.value = CoreFatal.STARTUP_TIMEOUT
            l.contains("exit location") && l.contains("rejected") -> {
                // v1.0.18: an exit policy the line cannot satisfy (the chosen
                // NAT64 down in gool, a masque ask the helper cannot hand out)
                // makes the core reconnect forever - each round refuses once
                // more. Four refusals in one run are a verdict, not bad luck.
                exitRejects++
                if (exitRejects >= 4) _fatal.value = CoreFatal.EXIT_POLICY
            }
            l.contains("no usable masque gateway") ||
                l.contains("no usable warp endpoint") ||
                l.contains("no usable wireguard endpoint") ->
                _fatal.value = CoreFatal.NO_GATEWAY
            // Psiphon companions report their own deaths; surface them fast
            // instead of letting the wide startup window run out.
            l.contains("psiphon needs the psiphon-tunnel-core") ||
                l.contains("psiphon did not come up in time") ||
                l.contains("psiphon stopped before it was ready") ||
                l.contains("psiphon would not start") ->
                _fatal.value = CoreFatal.PSIPHON
        }
        val next = when {
            l.contains("socks5 proxy") || l.contains("proxy listening") || l.contains("listening on") ->
                CorePhase.READY
            l.contains("scan") && (l.contains("start") || l.contains("probe") || l.contains("found")) ->
                CorePhase.SCANNING
            l.contains("register") || l.contains("device id") ->
                CorePhase.REGISTERING
            l.contains("handshake") || l.contains("connecting to") || l.contains("masque") ->
                if (_phase.value == CorePhase.READY) _phase.value else CorePhase.HANDSHAKE
            else -> null
        }
        if (next != null && next != _phase.value) {
            // Once the tunnel is up it stays up for this run; later "connecting"
            // lines are reconnect chatter.
            if (_phase.value != CorePhase.READY) _phase.value = next
        }
    }
}
