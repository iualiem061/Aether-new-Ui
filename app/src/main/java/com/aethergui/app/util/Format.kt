package com.aethergui.app.util

import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

/** Locale-aware formatting for bytes, speeds and durations. */
object Format {

    fun bytes(value: Long): String {
        if (value < 0) return "?"
        val units = arrayOf("B", "KB", "MB", "GB", "TB", "PB")
        if (value < 1024) return "$value B"
        val exp = (log10(value.toDouble()) / log10(1024.0)).toInt().coerceIn(1, units.size - 1)
        val scaled = value / 1024.0.pow(exp)
        return String.format(Locale.US, if (scaled % 1.0 == 0.0) "%.0f %s" else "%.1f %s", scaled, units[exp])
    }

    fun speed(bytesPerSecond: Double): String {
        if (bytesPerSecond <= 0) return "0.0 MB/s"
        val units = arrayOf("B/s", "KB/s", "MB/s", "GB/s", "TB/s")
        val exp = (log10(bytesPerSecond) / log10(1024.0)).toInt().coerceIn(0, units.size - 1)
        val scaled = bytesPerSecond / 1024.0.pow(exp)
        return if (scaled >= 100) {
            String.format(Locale.US, "%.0f %s", scaled, units[exp])
        } else {
            String.format(Locale.US, "%.1f %s", scaled, units[exp])
        }
    }

    /** HH:MM:SS session clock. */
    fun duration(millis: Long): String {
        val total = (millis / 1000).coerceAtLeast(0)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    }
}
