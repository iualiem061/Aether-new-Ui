package com.aethergui.app.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

/**
 * Runs the bundled aether binary as a child process and streams its output
 * into a bounded log buffer. The binary lives in the app's native library
 * directory as libaether.so so it is executable on API 29+.
 */
object AetherProcess {

    private const val LOG_CAPACITY = 2000
    private val logLines = ArrayDeque<String>(LOG_CAPACITY)

    private val _phase = MutableStateFlow(CorePhase.STARTING)
    val phase: StateFlow<CorePhase> = _phase.asStateFlow()

    /** Fatal reasons the core reported about itself, for user-facing errors. */
    enum class CoreFatal { NONE, STARTUP_TIMEOUT, NO_GATEWAY }

    private val _fatal = MutableStateFlow(CoreFatal.NONE)
    val fatal: StateFlow<CoreFatal> = _fatal.asStateFlow()

    private val _log = MutableStateFlow(0L)
    val logVersion: StateFlow<Long> = _log.asStateFlow()

    @Volatile
    private var process: Process? = null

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
            append("[-] previous core still alive; force-stopping it first")
            runCatching { process?.destroyForcibly() }
            process = null
        }
        _phase.value = CorePhase.STARTING
        _fatal.value = CoreFatal.NONE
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
        val p = process ?: return
        process = null
        try {
            p.destroy()
        } catch (_: Throwable) {}
        try {
            if (!p.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) p.destroyForcibly()
        } catch (_: InterruptedException) {
            p.destroyForcibly()
        }
        append("[-] core stopped")
        _phase.value = CorePhase.STARTING
    }

    fun clearLog() {
        synchronized(logLines) { logLines.clear() }
        _log.update { it + 1 }
    }

    fun logSnapshot(): List<String> = synchronized(logLines) { logLines.toList() }

    private fun drain(p: Process) {
        try {
            p.inputStream.bufferedReader(Charsets.UTF_8).forEachLine { line ->
                append(line)
                detectPhase(line)
            }
        } catch (_: Throwable) {}
        lastExitCode = p.exitValue()
        append("[-] core exited with code $lastExitCode")
    }

    private fun append(line: String) {
        synchronized(logLines) {
            if (logLines.size >= LOG_CAPACITY) logLines.removeFirst()
            logLines.addLast(line)
        }
        _log.update { it + 1 }
    }

    private fun detectPhase(line: String) {
        val l = line.lowercase()
        // Fatal, self-reported reasons: surface them within a second instead
        // of waiting for the 45s dead-process detector.
        when {
            l.contains("tunnel startup timed out") -> _fatal.value = CoreFatal.STARTUP_TIMEOUT
            l.contains("no usable masque gateway") ||
                l.contains("no usable warp endpoint") ||
                l.contains("no usable wireguard endpoint") ->
                _fatal.value = CoreFatal.NO_GATEWAY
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
