package com.aethergui.app.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Checks the CluvexStudio/Aether GitHub releases for a newer core than the
 * one bundled in the APK. The core itself lives inside the APK, so a new
 * version always ships as an app update; the screen sends the user to the
 * releases page.
 */
object CoreUpdater {

    private const val API_URL =
        "https://api.github.com/repos/CluvexStudio/Aether/releases/latest"

    sealed class Result {
        data object UpToDate : Result()
        data class Newer(val tag: String) : Result()
        data object Failed : Result()
    }

    /**
     * Explicit user tap only. Routed through [Subscriptions.fetchBody]
     * so the check rides the tunnel while connected and fails closed
     * instead of leaking the real IP/DNS to GitHub when a tunnel is
     * expected but down. Disconnected, the tap itself is the consent
     * for a direct bootstrap fetch.
     */
    suspend fun check(context: Context?): Result = withContext(Dispatchers.IO) {
        runCatching {
            val body = Subscriptions.fetchBody(
                context, API_URL, timeoutConnectMs = 15_000, timeoutReadMs = 15_000,
            )
            val tag = JSONObject(body).optString("tag_name", "")
            if (tag.isBlank()) return@withContext Result.Failed
            if (isNewer(tag, BuildCoreVersion()) && tag != BuildCoreVersion()) {
                Result.Newer(tag)
            } else {
                Result.UpToDate
            }
        }.getOrDefault(Result.Failed)
    }

    /** Bundled version from build config, e.g. "v2.5.0". */
    private fun BuildCoreVersion(): String = com.aethergui.app.BuildConfig.AETHER_CORE_VERSION

    /** Compares "v2.10.1" style tags numerically. */
    fun isNewer(candidate: String, current: String): Boolean {
        val c = candidate.trimStart('v', 'V').split('.').map { it.toIntOrNull() ?: 0 }
        val k = current.trimStart('v', 'V').split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(c.size, k.size)) {
            val a = c.getOrElse(i) { 0 }
            val b = k.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }
}
