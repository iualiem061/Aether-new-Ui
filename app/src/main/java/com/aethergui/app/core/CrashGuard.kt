package com.aethergui.app.core

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Last-resort crash capture ("the app just throws me out").
 *
 * Without logcat access the force-close reasons were pure guesswork, so every
 * unhandled exception on ANY thread is now written to files/crash/ before the
 * system handler runs. The Logs tab shows the newest report at the top with
 * copy/clear buttons, turning the next bug report into a paste-able stack
 * trace instead of another blind hunt.
 */
object CrashGuard {

    private const val MAX_REPORTS = 5
    private const val MAX_NONFATAL = 10
    private const val MAX_STACK_LINES = 220

    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        installed = true
        val dir = crashDir(context)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            // Background IO (broken pipe/reset on a socket thread) must
            // never kill a live VPN session: record non-fatal, keep going.
            if (throwable is java.io.IOException &&
                thread != android.os.Looper.getMainLooper().thread
            ) {
                runCatching { record("io/${thread.name}", throwable) }
                return@setDefaultUncaughtExceptionHandler
            }
            runCatching { write(dir, thread, throwable) }
            // Chain to the platform handler so the system still shows the
            // "app stopped" dialog and logs to logcat as usual.
            previous?.uncaughtException(thread, throwable)
            // Some OEM ROMs swallow the exception if we return; end hard so
            // the process can never continue in a half-dead state.
            kotlin.system.exitProcess(2)
        }
    }

    private fun write(dir: File, thread: Thread, throwable: Throwable) {
        write(dir, thread.name, "fatal", throwable)
        // Keep the newest few only.
        dir.listFiles { f -> f.name.startsWith("crash-") }
            ?.sortedByDescending { it.name }
            ?.drop(MAX_REPORTS)
            ?.forEach { runCatching { it.delete() } }
    }

    private fun write(dir: File, threadName: String, kind: String, throwable: Throwable) {
        // v1.1.2 privacy: zero-trace mode keeps diagnostics in memory only
        // (the live core log still shows in the Logs tab) - no report file.
        if (PrivacySweep.zeroTrace()) return
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val file = File(dir, if (kind == "fatal") "crash-$stamp.log" else "nonfatal-$stamp.log")
        val text = buildString {
            appendLine("time: $stamp")
            appendLine("thread: $threadName")
            appendLine("kind: $kind")
            appendLine("version: ${com.aethergui.app.BuildConfig.VERSION_NAME} (${com.aethergui.app.BuildConfig.VERSION_CODE})")
            appendLine("state: connection=${ConnectionManagerStateSnapshot.state} core=${AetherProcess.phase.value} fatal=${AetherProcess.fatal.value}")
            appendLine()
            var cause: Throwable? = throwable
            var depth = 0
            while (cause != null && depth < 6) {
                appendLine(if (depth == 0) "exception:" else "caused by:")
                appendLine("$cause")
                cause.stackTrace.take(MAX_STACK_LINES).forEach { appendLine("    at $it") }
                cause = cause.cause
                depth++
            }
            appendLine()
            appendLine("recent core log:")
            AetherProcess.logSnapshot().takeLast(40).forEach { appendLine("  $it") }
        }
        file.writeText(text)
    }

    /**
     * v1.1.1, the "Aether keeps stopping with the app closed" fix: a
     * background coroutine or widget render failed, but the app can keep
     * running - record it in files/crash/ WITHOUT killing the process and
     * WITHOUT the system force-close dialog. The Logs tab reads the newest
     * report (fatal or non-fatal) exactly as before, so the next bug report
     * still carries a paste-able stack trace.
     */
    fun record(where: String, throwable: Throwable) {
        // A @Volatile property cannot be smart-cast inside the lambda - read
        // it into a local once (install() has set it long before any handler
        // can fire; if not, there is nowhere to write yet and we drop it).
        val dir = appCrashDir ?: return
        runCatching {
            write(dir, "coroutine/$where", "nonfatal", throwable)
            dir.listFiles { f -> f.name.startsWith("nonfatal-") }
                ?.sortedByDescending { it.name }
                ?.drop(MAX_NONFATAL)
                ?.forEach { runCatching { it.delete() } }
        }
    }

    /** The files/crash dir, created once on first use from any thread. */
    @Volatile
    private var appCrashDir: File? = null

    fun crashDir(context: Context): File =
        appCrashDir ?: File(context.applicationContext.filesDir, "crash").apply { mkdirs() }
            .also { appCrashDir = it }

    /**
     * Newest report - a fatal crash first, else the newest non-fatal record.
     * The Logs tab uses this; v1.1.1 the non-fatal records surface here too,
     * so a background failure the app survived is still debuggable.
     */
    fun lastReport(context: Context): String? {
        val dir = crashDir(context)
        val fatal = dir.listFiles { f -> f.name.startsWith("crash-") }
            ?.maxByOrNull { it.name }
        val file = fatal ?: dir.listFiles { f -> f.name.startsWith("nonfatal-") }
            ?.maxByOrNull { it.name }
            ?: return null
        return runCatching { file.readText() }.getOrNull()
    }

    fun clear(context: Context) {
        val dir = File(context.filesDir, "crash")
        dir.listFiles()?.forEach { runCatching { it.delete() } }
    }
}

/** Read-only snapshot used inside the crash writer (avoids touching flows). */
private object ConnectionManagerStateSnapshot {
    val state: String
        get() = runCatching { ConnectionManager.state.value.name }.getOrDefault("unknown")
}
