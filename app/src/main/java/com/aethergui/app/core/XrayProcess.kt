package com.aethergui.app.core

import android.content.Context
import java.io.File

/**
 * v1.0.20: runs the bundled Xray core (libxray.so, injected from PattNG) as
 * a child process - the same lifecycle the aether core already has:
 * owner-marked spawn, orphan reaping, streamed log into the shared buffer.
 *
 * The phase handling is intentionally simpler than [AetherProcess]: Xray has
 * no scan/register/handshake story, so as soon as the process is alive the
 * engine reports READY and the service loop's real SOCKS5 probe
 * ([SocksProbe.answers]) remains the single source of truth for "connected".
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
            it.method.chainableTcp && it.xrayAddress.isNotBlank() && it.xrayPort > 0 && it.chainProfileId.isBlank()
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
            Thread({ drain(p) }, "xray-stdout").apply {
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
        try { p.destroy() } catch (_: Throwable) {}
        try {
            if (!p.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) p.destroyForcibly()
        } catch (_: InterruptedException) {
            p.destroyForcibly()
        }
        AetherProcess.append("[-] xray stopped")
    }

    private fun drain(p: Process) {
        try {
            p.inputStream.bufferedReader(Charsets.UTF_8).forEachLine { line ->
                AetherProcess.append(line)
            }
        } catch (_: Throwable) {}
        val code = try {
            p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)
            p.exitValue()
        } catch (_: Throwable) {
            Int.MIN_VALUE
        }
        if (code != 0 && code != Int.MIN_VALUE) {
            AetherProcess.append("[-] xray exited with code $code (check the server fields)")
        } else {
            AetherProcess.append("[-] xray stopped")
        }
    }
}
