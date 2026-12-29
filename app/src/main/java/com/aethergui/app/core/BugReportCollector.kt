package com.aethergui.app.core

import android.content.Context
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Android glue for [BugReportBuilder]: gathers the allowlisted
 * summary from existing app state. Everything is read through
 * runCatching because ConnectionManager's stores are lateinit and a
 * bug report must never become the next crash.
 *
 * Deliberately NOT collected: server addresses, profile names,
 * credentials, split package names, DNS values, free-text args,
 * device serial / IMEI / Android ID. The summary types cannot hold
 * them, so this file cannot leak them by accident.
 */
object BugReportCollector {

    fun collect(
        context: Context,
        redact: Boolean = true,
        includeLogs: Boolean = true,
        includeCrash: Boolean = true,
    ): String {
        val settings = runCatching {
            ConnectionManager.settings.settings.value
        }.getOrNull()
        val profile = runCatching { ConnectionManager.activeProfile() }.getOrNull()
        val ip = runCatching { ConnectionManager.ipInfo.value }.getOrNull()

        val summary = BugReportSummary(
            appVersionName = com.aethergui.app.BuildConfig.VERSION_NAME,
            appVersionCode = com.aethergui.app.BuildConfig.VERSION_CODE,
            connectionState = runCatching {
                ConnectionManager.state.value.name
            }.getOrDefault("unknown"),
            trafficMode = runCatching {
                ConnectionManager.activeMode?.name
                    ?: settings?.defaultMode?.name
                    ?: "unknown"
            }.getOrDefault("unknown"),
            method = profile?.method?.name ?: "unknown",
            exitCountry = ip?.loc.orEmpty(),
            exitColo = ip?.colo.orEmpty(),
            warp = ip?.warp.orEmpty(),
            latencyMs = runCatching {
                ConnectionManager.latencyMs.value
            }.getOrNull(),
            splitMode = settings?.splitMode?.name ?: "unknown",
            splitPackageCount = settings?.splitPackages?.size ?: 0,
            smartIranianBypass = settings?.smartIranianBypass ?: false,
            routeDirectCount = LeakShield.routeDirectCount(
                profile?.routeDirect.orEmpty(),
            ),
            dnsServerCount = settings?.let {
                TunnelLeakGuard.sanitizeDnsServers(it.dnsServers).size
            } ?: 0,
            socksPort = settings?.socksPort ?: 0,
            socksBindAll = settings?.socksBindAll ?: false,
            autoReconnect = settings?.autoReconnect ?: false,
            ipLookup = settings?.ipLookup ?: false,
            redactLogsSetting = settings?.redactLogs ?: false,
            zeroTrace = settings?.zeroTrace ?: false,
            language = settings?.language?.name ?: "unknown",
            themeMode = settings?.themeMode?.name ?: "unknown",
            dailyDataLimitMode = settings?.dailyDataLimitMode?.name ?: "unknown",
        )
        val device = BugReportDevice(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            model = Build.MODEL.orEmpty(),
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
        )
        return BugReportBuilder.build(
            summary = summary,
            device = device,
            logLines = if (includeLogs) {
                runCatching { AetherProcess.logSnapshot() }.getOrDefault(emptyList())
            } else {
                emptyList()
            },
            crashReport = if (includeCrash) {
                runCatching { CrashGuard.lastReport(context) }.getOrNull()
            } else {
                null
            },
            redact = redact,
            generatedAt = SimpleDateFormat(
                "yyyy-MM-dd HH:mm:ss", Locale.US,
            ).format(Date()),
        )
    }
}
