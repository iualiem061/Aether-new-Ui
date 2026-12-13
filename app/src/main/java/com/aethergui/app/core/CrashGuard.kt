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
    private const val MAX_STACK_LINES = 220

    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        installed = true
        val dir = File(context.filesDir, "crash").apply { mkdirs() }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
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
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val file = File(dir, "crash-$stamp.log")
        val text = buildString {
            appendLine("time: $stamp")
            appendLine("thread: ${thread.name}")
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
        // Keep the newest few only.
        dir.listFiles { f -> f.name.startsWith("crash-") }
            ?.sortedByDescending { it.name }
            ?.drop(MAX_REPORTS)
            ?.forEach { runCatching { it.delete() } }
    }

    /** Newest crash report, or null after a clean run. */
    fun lastReport(context: Context): String? {
        val dir = File(context.filesDir, "crash")
        val file = dir.listFiles { f -> f.name.startsWith("crash-") }
            ?.maxByOrNull { it.name } ?: return null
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
