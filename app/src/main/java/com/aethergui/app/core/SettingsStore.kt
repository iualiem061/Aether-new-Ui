package com.aethergui.app.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Immutable snapshot of every user preference. */
data class Settings(
    val defaultMode: TrafficMode = TrafficMode.VPN,
    val socksPort: Int = 1819,
    val socksBindAll: Boolean = false,
    val dnsServers: String = "1.1.1.1,8.8.8.8",
    /** MTU of the VPN's virtual interface; hev re-originates every flow, so
     * this only shapes the app-to-tun hop. Large = fewer syscalls (default
     * 8500); lossy paths may prefer ~1400 to shrink per-packet stakes. */
    val tunMtu: Int = 8500,
    /** True once a person (or a preset/backup they chose) deliberately
     * set [tunMtu] to something other than what was there. Auto-tuning
     * (AutoTuning) may only derive the MTU while this is false; an
     * explicit value is always respected verbatim. Installs from
     * before this flag read as explicit exactly when their stored MTU
     * is not the 8500 factory default - the only value the old code
     * could produce without a deliberate choice. */
    val tunMtuExplicit: Boolean = false,
    val autoReconnect: Boolean = true,
    val autoConnectBoot: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val amoled: Boolean = false,
    val dynamicColor: Boolean = false,
    val accent: Accent = Accent.AETHER,
    val language: LanguageMode = LanguageMode.SYSTEM,
    val splitMode: SplitMode = SplitMode.BLACKLIST,
    val splitPackages: Set<String> = emptySet(),
    val argsExtra: String = "",
    val activeProfileId: String? = null,
    // -- v1.0.11 advanced settings ------------------------------------------
    /** Tunnel startup deadline handed to --startup-secs; 0 = the core's own 30s. */
    val startupSecs: Int = 120,
    /** AETHER_WG_ENDPOINT_COOLDOWN_SECS: how long a twice-failed endpoint is
     *  benched; 0 = the core's default (300s). */
    val endpointCooldownSecs: Int = 0,
    /** Reuse the last known-good gateway instead of scanning fresh. */
    val quickReconnect: Boolean = true,
    /** Global --tls-groups preset when the profile carries none of its own. */
    val tlsFingerprint: TlsFingerprint = TlsFingerprint.DEFAULT,
    /** Keep the end-to-end data-plane probe (recommended). Off passes
     *  --no-data-check: faster connects, but a gateway may be accepted that
     *  answers the handshake and then silently drops data. */
    val strictDataCheck: Boolean = true,
    /** Seconds between live tunnel health polls while connected; 0 = off. */
    val healthCheckSecs: Int = 30,
    /** On a UDP-blocked line, retry MASQUE once over HTTP/2 before failing. */
    val autoH2Fallback: Boolean = true,
    // -- v1.0.15 general settings --------------------------------------------
    /** v1.0.19: live download/upload speeds in the status notification, plus
     *  the proxy-vs-direct verdict line. Replaces the v1.0.15 stats line
     *  (ping/speed/exit) on request - the notification now speaks about
     *  speed only, and the exit address stays on the home card. */
    val notifSpeed: Boolean = true,
    /** v1.0.19: ask for a second confirmation before a config is deleted. */
    val confirmDelete: Boolean = true,
    /** Warn on the home card when the internet is offline or the line is weak. */
    val linkAlerts: Boolean = true,
    /** Ask before a manual disconnect. */
    val confirmDisconnect: Boolean = false,
    /** Connect as soon as the app opens (needs a saved profile). */
    val autoConnectOpen: Boolean = false,
    // -- v1.0.15 appearance settings -----------------------------------------
    /** v1.0.16: manual font size as a percent of the system scale (85..130),
     *  set with a stepped slider in Appearance. */
    val fontScalePct: Int = 100,
    /** Freeze ambient/decorative motion (accessibility). */
    val reduceMotion: Boolean = false,
    /** Keep the screen awake while the tunnel is up. */
    val keepScreenOn: Boolean = false,
    /** v1.0.16: the backdrop as a living glow, a still frame, or off. */
    val auroraMode: AuroraMode = AuroraMode.ANIMATED,
    /** v1.0.25: the bottom navigation style (ZedSecure-ported six-set).
     *  v1.1.7: the clean flat bar from the user's screenshot, nothing
     *  painted behind it, became the default. v1.1.8 renames it ISLAND
     *  and grows it into the rounded glass island with dashed stitch
     *  separators - still the default, still nothing behind it. */
    val navStyle: NavStyle = NavStyle.ISLAND,
    /** v1.1.7: show the tab names under the nav icons (the Telegram look);
     *  off = icon-only, the cleanest variant. */
    val navLabels: Boolean = true,
    /** v1.0.16: silence every soft touch answer at once. */
    val hapticFeedback: Boolean = true,
    /** v1.0.19: the config list in two columns, so more content fits on screen. */
    val twoColumnProfiles: Boolean = false,
    /** v1.0.19: how the config list is ordered. */
    val profileSort: ProfileSort = ProfileSort.NEWEST,
    // -- v1.0.15 smart Iranian bypass ----------------------------------------
    /** Re-detect installed Iranian apps at connect and keep them out of the tunnel. */
    val smartIranianBypass: Boolean = false,
    // -- v1.0.22 new options (the user's "add new options") -------------------
    /** How strong the aurora backdrop paints (60..140 percent of the design
     *  alphas) - the soft/loud dial the Appearance section owns. 100 = the
     *  v1.0.22 painted-sky default. */
    val auroraIntensityPct: Int = 100,
    /** After a subscription import/refresh or a link paste lands new configs,
     *  sweep them with the TCP batch tester automatically - the badges are on
     *  the rows before the person ever looks for the test button. */
    val autoTestOnImport: Boolean = false,
    // -- v1.0.23 new options (the user's "add new useful options" + battery) --
    /** Freeze every ambient animation automatically when the battery is low
     *  or the system power saver is on - the aurora, the wave and the sparkles
     *  go still, the data plane keeps running at full speed. */
    val batterySaver: Boolean = true,
    /** When the internet returns after an outage while the last session
     *  failed with an error, reconnect once instead of waiting for a tap. */
    val resumeOnLink: Boolean = false,
    /** v1.1.0: the quiet "connection quality dropped" notification when
     *  the ping stays above 400 ms for three straight minutes. */
    val healthAlerts: Boolean = true,
    // -- v1.1.2 privacy (the "nothing stored" request) ------------------------
    /** Zero-trace mode: while on, nothing about the person's activity is
     *  written to this device - no health journal, no usage counters, no
     *  crash reports, no test caches. The live session keeps working; only
     *  the disk stays silent. Turning it on wipes the existing records. */
    val zeroTrace: Boolean = false,
    /** Show the exit address on the home card: off means no third-party IP
     *  service is ever asked (Cloudflare trace / ipify / ipinfo) and the
     *  real-IP leak probe stays off too. The tunnel itself is untouched. */
    val ipLookup: Boolean = true,
    // -- v1.1.4 (the "fixed IP, real speed, new look" round) -----------------
    /** Static exit IP: the app keeps reusing the SAME registered identity and
     *  the SAME last-known-good gateway (the core's -lastconn cache is never
     *  dropped for stability reasons), so the exit address stays the one IP
     *  across connects instead of wandering with every fresh scan. */
    val staticIp: Boolean = false,
    /** The interface style: CLASSIC (the aurora-sky look) or NEO (the new
     *  glass interface - glass wallpaper, translucent modules). */
    val uiStyle: UiStyle = UiStyle.CLASSIC,
    /** Block screenshots and the app switcher preview of the app (FLAG_SECURE)
     *  - a privacy request, nothing is captured to the screen recorder. */
    val privacyScreen: Boolean = false,
    // -- v1.1.7 (the "new features for the settings sections" round) --------
    /** General: with the tunnel up, the system back gesture asks before the
     *  app leaves - an in-flight session deserves one honest question. */
    val confirmExit: Boolean = false,
    /** Connection & stability: the watchdog's reconnect backoff never waits
     *  longer than this between attempts (seconds). */
    val reconnectMaxSecs: Int = 60,
    /** Connection & stability: a ping above this (for three straight
     *  minutes) is what the quiet quality alert calls "degraded". */
    val healthPingMs: Int = 400,
    // -- v1.1.8 (the "آپشن های کاربردی برای اتصال پایدارتر" round) ----------
    /** Connection & stability: AETHER_TCP_CONNECT_SECS - how long the core
     *  waits for a through-tunnel connection to open before it calls the
     *  dial dead (core default 30s). 0 = leave the core's own default
     *  alone; a slow line dials longer before giving up, which is exactly
     *  the patience a congested evening needs. */
    val tcpConnectSecs: Int = 0,
    /** Connection & stability: AETHER_TCP_KEEPALIVE_SECS - idle seconds
     *  before a keep-alive probe re-checks the other end of a connection
     *  (three unanswered probes close it; core default 60s). 0 = the
     *  core's own default. Lower = dead paths are noticed sooner;
     *  higher = quiet links stop being probed as often. */
    val tcpKeepaliveSecs: Int = 0,
    /** Connection & stability: core netstack TCP buffers
     *  (AETHER_NETSTACK_TCP_RX/_TX). AUTO keeps the core's own
     *  device-tier sizing; see [TcpBufferPreset]. */
    val tcpBufferPreset: TcpBufferPreset = TcpBufferPreset.AUTO,
    /** Privacy & security: mask IP addresses and hostnames in the core log
     *  screen - the log stays readable, the identifiers do not. */
    val redactLogs: Boolean = false,
    /** Advanced: the WireGuard-family keepalive handed to every profile that
     *  carries none of its own; 0 = off (the profile's own value still wins). */
    val keepaliveSecs: Int = 0,
    // -- daily data limit -----------------------------------------------------
    /** General: the daily data cap pick (off / 5 GB / 10 GB / custom /
     *  unlimited). Judged on the real per-day tunnel counters; crossing
     *  80% and 100% warns on Home and by notification, never cuts traffic. */
    val dailyDataLimitMode: DailyDataLimitMode = DailyDataLimitMode.OFF,
    /** The CUSTOM cap in GB (decimal allowed, e.g. 2.5); kept even while a
     *  ready-made cap is picked so switching back restores the amount. */
    val dailyDataLimitCustomGb: Double = 5.0,
    // -- clean options ---------------------------------------------------------
    /** Refresh subscriptions on a schedule, only through a live tunnel. */
    val subAutoUpdate: SubAutoUpdate = SubAutoUpdate.OFF,
    /** Last one-tap preset applied; NONE until the person picks one. */
    val connectionPreset: ConnectionPreset = ConnectionPreset.NONE,
    /** Auto-disconnect timer armed on every connect. */
    val autoDisconnect: AutoDisconnect = AutoDisconnect.OFF,
    /** Network rule: disconnect on Wi-Fi, connect on mobile data.
     *  Transport type only - no SSID, no location permission. */
    val networkRuleWifiMobile: Boolean = false,
    /** Privacy: keep exit country visible but mask the exact exit IP on Home. */
    val hideExitIp: Boolean = false,
    /** General: reopen on the last tab instead of always Home. */
    val rememberLastTab: Boolean = false,
    /** Windscribe-style: reach LAN devices while VPN is up. Default off. */
    val allowLanTraffic: Boolean = false,
    val lastTab: String = "HOME",
    /** Privacy: stealth launcher identity (icon + name on the home
     *  screen). DEFAULT is the real Aether entry; the disguises only
     *  swap the enabled activity-alias, never MainActivity itself. */
    val launcherDisguise: LauncherDisguise = LauncherDisguise.DEFAULT,
)

/**
 * All user preferences backed by SharedPreferences and mirrored into a
 * [StateFlow] so Compose can observe them.
 */
class SettingsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** True only when this process first read a completely empty
     *  settings file: a fresh install. */
    val freshInstallAtFirstRead: Boolean = prefs.all.isEmpty()

    // v1.0.1: Material You dynamic colour became the default. Clear the one
    // stored flag a single time so existing installs pick the new default
    // too (unless the user chooses otherwise afterwards).
    private val settingsVersion: Int = prefs.getInt("settings_version", 1)

    init {
        if (settingsVersion < 2) {
            prefs.edit().remove("dynamic_color").putInt("settings_version", 2).apply()
        }
        // v1.1.7, one-time: the navigation ask changed to the clean Telegram
        // bar with NO backdrop behind it. Anyone still sitting on the old
        // factory default (Expressive) moves to the new bar with the update;
        // a deliberately chosen other style is the person's own and stays.
        if (settingsVersion < 3) {
            if ((prefs.getString("nav_style", null) ?: "EXPRESSIVE") == "EXPRESSIVE") {
                prefs.edit().putString("nav_style", "TELEGRAM").apply()
            }
            prefs.edit().putInt("settings_version", 3).apply()
        }
        // v1.1.8, one-time: TELEGRAM was renamed ISLAND (the same style,
        // grown into the rounded island). The stored name moves with it;
        // anything else is the person's own pick and stays untouched.
        if (settingsVersion < 4) {
            if (prefs.getString("nav_style", null) == "TELEGRAM") {
                prefs.edit().putString("nav_style", "ISLAND").apply()
            }
            prefs.edit().putInt("settings_version", 4).apply()
        }
        // One-time: TUN MTU factory default moves 1500 -> 8500 (the
        // hev-socks5-tunnel default; Hiddify uses 9000). The old code
        // also clamped every value to <=1500 on read, so a stored
        // 1280/1500 was the forced default, not a real choice - and
        // the settings UI already offered up to 9000. A deliberately
        // chosen other value stays; after this migration 1500 can be
        // re-chosen and will stick. 1500 made lwIP/app traffic take
        // ~5.7x more packets (syscalls, per-packet work) per byte.
        if (settingsVersion < 5) {
            val storedMtu = prefs.getInt("tun_mtu", 1500)
            if (storedMtu == 1280 || storedMtu == 1500) {
                prefs.edit().putInt("tun_mtu", 8500).apply()
            }
            prefs.edit().putInt("settings_version", 5).apply()
        }
        // Runs before the first read(): folds the retired switches into their
        // v1.0.16 replacements so upgrades keep the person's choices.
        migrate()
    }

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    /** v1.0.16 migrations, each runs exactly once:
     *  - the old 3-step font switch folds into the manual 85..130% slider;
     *  - the aurora on/off switch becomes animated / static / off;
     *  - the removed floating-bubble switch is cleared away. */
    private fun migrate() {
        val editor = prefs.edit()
        if (!prefs.contains("font_scale_pct")) {
            val pct = when (prefs.getString("font_scale", null)) {
                "COMPACT" -> 90
                "LARGE" -> 115
                else -> 100
            }
            editor.putInt("font_scale_pct", pct).remove("font_scale")
        }
        if (!prefs.contains("aurora_mode")) {
            val mode = if (prefs.getBoolean("aurora_background", true)) "ANIMATED" else "OFF"
            editor.putString("aurora_mode", mode).remove("aurora_background")
        }
        // v1.0.19: the retired notification-stats switch folds into the new
        // speed switch, and the floating bubble's flag stays cleared forever.
        if (!prefs.contains("notif_speed")) {
            editor.putBoolean("notif_speed", prefs.getBoolean("notif_stats", true))
        }
        editor.remove("notif_stats").remove("floating_stats").apply()
    }

    private fun read(): Settings = Settings(
        defaultMode = enumOr("default_mode", TrafficMode.VPN),
        socksPort = prefs.getInt("socks_port", 1819),
        socksBindAll = prefs.getBoolean("socks_bind_all", false),
        dnsServers = prefs.getString("dns_servers", "1.1.1.1,8.8.8.8") ?: "1.1.1.1,8.8.8.8",
        tunMtu = prefs.getInt("tun_mtu", 8500).coerceIn(1280, 9000),
        // Pre-flag installs: a stored non-default MTU could only be a
        // deliberate choice, so it reads as explicit; 8500/absent is
        // the factory value and stays auto-tunable.
        tunMtuExplicit = prefs.getBoolean(
            "tun_mtu_explicit",
            prefs.getInt("tun_mtu", 8500) != 8500,
        ),
        autoReconnect = prefs.getBoolean("auto_reconnect", true),
        autoConnectBoot = prefs.getBoolean("auto_connect_boot", false),
        themeMode = enumOr("theme_mode", ThemeMode.SYSTEM),
        amoled = prefs.getBoolean("amoled", false),
        dynamicColor = prefs.getBoolean("dynamic_color", false),
        accent = enumOr("accent", Accent.AETHER),
        language = enumOr("language", LanguageMode.SYSTEM),
        splitMode = enumOr("split_mode", SplitMode.BLACKLIST),
        splitPackages = prefs.getStringSet("split_packages", emptySet())?.toSet() ?: emptySet(),
        argsExtra = prefs.getString("args_extra", "") ?: "",
        activeProfileId = prefs.getString("active_profile_id", null),
        startupSecs = prefs.getInt("startup_secs", 120),
        endpointCooldownSecs = prefs.getInt("endpoint_cooldown_secs", 0),
        quickReconnect = prefs.getBoolean("quick_reconnect", true),
        tlsFingerprint = enumOr("tls_fingerprint", TlsFingerprint.DEFAULT),
        strictDataCheck = prefs.getBoolean("strict_data_check", true),
        healthCheckSecs = prefs.getInt("health_check_secs", 30),
        autoH2Fallback = prefs.getBoolean("auto_h2_fallback", true),
        notifSpeed = prefs.getBoolean("notif_speed", true),
        confirmDelete = prefs.getBoolean("confirm_delete", true),
        linkAlerts = prefs.getBoolean("link_alerts", true),
        confirmDisconnect = prefs.getBoolean("confirm_disconnect", false),
        autoConnectOpen = prefs.getBoolean("auto_connect_open", false),
        fontScalePct = prefs.getInt("font_scale_pct", 100).coerceIn(85, 130),
        reduceMotion = prefs.getBoolean("reduce_motion", false),
        keepScreenOn = prefs.getBoolean("keep_screen_on", false),
        auroraMode = enumOr("aurora_mode", AuroraMode.ANIMATED),
        navStyle = when (prefs.getString("nav_style", null)) {
            // v1.1.8 belt-and-braces: the enum rename, in case a stored
            // "TELEGRAM" ever reaches a read before the migration ran.
            "TELEGRAM" -> NavStyle.ISLAND
            else -> enumOr("nav_style", NavStyle.ISLAND)
        },
        navLabels = prefs.getBoolean("nav_labels", true),
        hapticFeedback = prefs.getBoolean("haptic_feedback", true),
        twoColumnProfiles = prefs.getBoolean("two_column_profiles", false),
        profileSort = enumOr("profile_sort", ProfileSort.NEWEST),
        smartIranianBypass = prefs.getBoolean("smart_iranian_bypass", false),
        auroraIntensityPct = prefs.getInt("aurora_intensity_pct", 100).coerceIn(60, 140),
        autoTestOnImport = prefs.getBoolean("auto_test_on_import", false),
        batterySaver = prefs.getBoolean("battery_saver", true),
        resumeOnLink = prefs.getBoolean("resume_on_link", false),
        healthAlerts = prefs.getBoolean("health_alerts", true),
        zeroTrace = prefs.getBoolean("zero_trace", false),
        ipLookup = prefs.getBoolean("ip_lookup", true),
        staticIp = prefs.getBoolean("static_ip", false),
        uiStyle = enumOr("ui_style", UiStyle.CLASSIC),
        privacyScreen = prefs.getBoolean("privacy_screen", false),
        confirmExit = prefs.getBoolean("confirm_exit", false),
        reconnectMaxSecs = prefs.getInt("reconnect_max_secs", 60),
        healthPingMs = prefs.getInt("health_ping_ms", 400),
        tcpConnectSecs = prefs.getInt("tcp_connect_secs", 0).coerceIn(0, 300),
        tcpKeepaliveSecs = prefs.getInt("tcp_keepalive_secs", 0).coerceIn(0, 600),
        tcpBufferPreset = enumOr("tcp_buffer_preset", TcpBufferPreset.AUTO),
        redactLogs = prefs.getBoolean("redact_logs", false),
        keepaliveSecs = prefs.getInt("keepalive_secs", 0),
        dailyDataLimitMode = enumOr("daily_data_limit_mode", DailyDataLimitMode.OFF),
        dailyDataLimitCustomGb = prefs.getFloat("daily_data_limit_custom_gb", 5.0f)
            .toDouble().coerceIn(0.1, 1000.0),
        subAutoUpdate = enumOr("sub_auto_update", SubAutoUpdate.OFF),
        connectionPreset = enumOr("connection_preset", ConnectionPreset.NONE),
        autoDisconnect = enumOr("auto_disconnect", AutoDisconnect.OFF),
        networkRuleWifiMobile = prefs.getBoolean("network_rule_wifi_mobile", false),
        hideExitIp = prefs.getBoolean("hide_exit_ip", false),
        rememberLastTab = prefs.getBoolean("remember_last_tab", false),
        allowLanTraffic = prefs.getBoolean("allow_lan_traffic", false),
        lastTab = prefs.getString("last_tab", "HOME") ?: "HOME",
        launcherDisguise = enumOr("launcher_disguise", LauncherDisguise.DEFAULT),
    )

    private inline fun <reified T : Enum<T>> enumOr(key: String, fallback: T): T =
        runCatching { enumValueOf<T>(prefs.getString(key, null) ?: "") }.getOrDefault(fallback)

    fun update(transform: (Settings) -> Settings) {
        val transformed = transform(_settings.value)
        // Any deliberate MTU change (settings field, preset, backup
        // restore) makes the value explicit so auto-tuning stops
        // deriving it. Re-typing the value already there is
        // indistinguishable from the factory default and stays auto -
        // the honest limit of what the stored state can prove.
        val next = if (transformed.tunMtu != _settings.value.tunMtu &&
            transformed.tunMtuExplicit == _settings.value.tunMtuExplicit
        ) {
            // Unless the transform itself moved the flag (a future
            // explicit "back to auto" toggle), a changed MTU is a
            // deliberate choice.
            transformed.copy(tunMtuExplicit = true)
        } else {
            transformed
        }
        prefs.edit().apply {
            putString("default_mode", next.defaultMode.name)
            putInt("socks_port", next.socksPort)
            putBoolean("socks_bind_all", next.socksBindAll)
            putString("dns_servers", next.dnsServers)
            putInt("tun_mtu", next.tunMtu)
            putBoolean("tun_mtu_explicit", next.tunMtuExplicit)
            putBoolean("auto_reconnect", next.autoReconnect)
            putBoolean("auto_connect_boot", next.autoConnectBoot)
            putString("theme_mode", next.themeMode.name)
            putBoolean("amoled", next.amoled)
            putBoolean("dynamic_color", next.dynamicColor)
            putString("accent", next.accent.name)
            putString("language", next.language.name)
            putString("split_mode", next.splitMode.name)
            putStringSet("split_packages", next.splitPackages)
            putString("args_extra", next.argsExtra)
            putString("active_profile_id", next.activeProfileId)
            putInt("startup_secs", next.startupSecs)
            putInt("endpoint_cooldown_secs", next.endpointCooldownSecs)
            putBoolean("quick_reconnect", next.quickReconnect)
            putString("tls_fingerprint", next.tlsFingerprint.name)
            putBoolean("strict_data_check", next.strictDataCheck)
            putInt("health_check_secs", next.healthCheckSecs)
            putBoolean("auto_h2_fallback", next.autoH2Fallback)
            putBoolean("notif_speed", next.notifSpeed)
            putBoolean("confirm_delete", next.confirmDelete)
            putBoolean("link_alerts", next.linkAlerts)
            putBoolean("confirm_disconnect", next.confirmDisconnect)
            putBoolean("auto_connect_open", next.autoConnectOpen)
            putInt("font_scale_pct", next.fontScalePct.coerceIn(85, 130))
            putBoolean("reduce_motion", next.reduceMotion)
            putBoolean("keep_screen_on", next.keepScreenOn)
            putString("aurora_mode", next.auroraMode.name)
            putString("nav_style", next.navStyle.name)
            putBoolean("haptic_feedback", next.hapticFeedback)
            putBoolean("two_column_profiles", next.twoColumnProfiles)
            putString("profile_sort", next.profileSort.name)
            putBoolean("smart_iranian_bypass", next.smartIranianBypass)
            putInt("aurora_intensity_pct", next.auroraIntensityPct.coerceIn(60, 140))
            putBoolean("auto_test_on_import", next.autoTestOnImport)
            putBoolean("battery_saver", next.batterySaver)
            putBoolean("resume_on_link", next.resumeOnLink)
            putBoolean("health_alerts", next.healthAlerts)
            putBoolean("zero_trace", next.zeroTrace)
            putBoolean("ip_lookup", next.ipLookup)
            putBoolean("static_ip", next.staticIp)
            putString("ui_style", next.uiStyle.name)
            putBoolean("privacy_screen", next.privacyScreen)
            putBoolean("confirm_exit", next.confirmExit)
            putInt("reconnect_max_secs", next.reconnectMaxSecs)
            putInt("health_ping_ms", next.healthPingMs)
            putInt("tcp_connect_secs", next.tcpConnectSecs)
            putInt("tcp_keepalive_secs", next.tcpKeepaliveSecs)
            putString("tcp_buffer_preset", next.tcpBufferPreset.name)
            putBoolean("redact_logs", next.redactLogs)
            putInt("keepalive_secs", next.keepaliveSecs)
            putString("daily_data_limit_mode", next.dailyDataLimitMode.name)
            putFloat(
                "daily_data_limit_custom_gb",
                next.dailyDataLimitCustomGb.coerceIn(0.1, 1000.0).toFloat(),
            )
            putBoolean("nav_labels", next.navLabels)
            putString("sub_auto_update", next.subAutoUpdate.name)
            putString("connection_preset", next.connectionPreset.name)
            putString("auto_disconnect", next.autoDisconnect.name)
            putBoolean("network_rule_wifi_mobile", next.networkRuleWifiMobile)
            putBoolean("hide_exit_ip", next.hideExitIp)
            putBoolean("remember_last_tab", next.rememberLastTab)
            putBoolean("allow_lan_traffic", next.allowLanTraffic)
            putString("last_tab", next.lastTab)
            putString("launcher_disguise", next.launcherDisguise.name)
            apply()
        }
        _settings.update { next }
    }

    fun setActiveProfile(id: String?) = update { it.copy(activeProfileId = id) }

    /**
     * v1.1.4, the "back to defaults" row in Privacy & security: every
     * preference returns to its factory value in one confirmed tap.
     *
     * Scope is deliberately narrow and honest:
     *  - ONLY the "settings" preference file is touched - profiles, identities,
     *    subscriptions and stats files are not read here, so nothing the
     *    person built is destroyed (the identity reset owns that job).
     *  - The active profile selection survives (deselecting it would be a
     *    surprise, not a reset).
     *  - One-time session flags survive (the notification prompt, the
     *    Instagram page's daily show counter) so a reset does not resurrect
     *    old popups or hand out extra shows.
     *  - The zero-trace / IP-lookup switches land back on their defaults too,
     *    exactly like every other switch - they are settings.
     */
    fun resetToDefaults() {
        val keep = setOf(
            "settings_version",
            "notif_prompted",
            "insta_shows_date",
            "insta_shows_count",
            "active_profile_id",
        )
        prefs.edit().apply {
            prefs.all.keys.filter { it !in keep }.forEach { remove(it) }
            apply()
        }
        _settings.value = read()
    }
}
