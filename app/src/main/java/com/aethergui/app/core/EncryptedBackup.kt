package com.aethergui.app.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypted full backup: configs + subscriptions + every setting
 * (split tunneling included, it lives in [Settings]) in one file the
 * person can keep anywhere.
 *
 * Format: a small JSON envelope whose header stays readable (magic,
 * version, KDF cost, salt, IV) and whose payload is AES-256-GCM under
 * a key derived from the person's password with PBKDF2-HMAC-SHA256.
 * A wrong password and a tampered file fail the same GCM tag check -
 * the UI says exactly that, never guesses which one it was.
 *
 * Restore REPLACES profiles, subscriptions and settings wholesale
 * (ids are kept, so the active pick and subscription links survive);
 * the UI confirms that in plain words before anything is touched.
 * Nothing here touches the core or its identity files.
 */
object EncryptedBackup {

    const val MAGIC = "AETHER-BACKUP"
    const val MIN_PASSWORD_LENGTH = 8
    private const val VERSION = 1
    private const val ITERATIONS = 210_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }

    class BackupException(val reason: Reason) : Exception(reason.name) {
        enum class Reason { NOT_A_BACKUP, WRONG_PASSWORD_OR_CORRUPT, WEAK_PASSWORD }
    }

    @Serializable
    private data class Envelope(
        val magic: String = MAGIC,
        val version: Int = VERSION,
        val iterations: Int = ITERATIONS,
        val salt: String,
        val iv: String,
        val data: String,
    )

    @Serializable
    data class Payload(
        val version: Int = VERSION,
        val exportedAt: Long = System.currentTimeMillis(),
        val profiles: List<Profile> = emptyList(),
        val subscriptions: List<Subscriptions.Subscription> = emptyList(),
        val settings: BackupSettings = BackupSettings(),
    )

    /** Every [Settings] field, enums by name so an older/newer build
     *  degrades to defaults per-field instead of refusing the file. */
    @Serializable
    data class BackupSettings(
        val defaultMode: String = TrafficMode.VPN.name,
        val socksPort: Int = 1819,
        val socksBindAll: Boolean = false,
        val dnsServers: String = "1.1.1.1,8.8.8.8",
        val tunMtu: Int = 8500,
        val autoReconnect: Boolean = true,
        val autoConnectBoot: Boolean = false,
        val themeMode: String = ThemeMode.SYSTEM.name,
        val amoled: Boolean = false,
        val dynamicColor: Boolean = false,
        val accent: String = Accent.AETHER.name,
        val language: String = LanguageMode.SYSTEM.name,
        val splitMode: String = SplitMode.BLACKLIST.name,
        val splitPackages: List<String> = emptyList(),
        val argsExtra: String = "",
        val activeProfileId: String? = null,
        val startupSecs: Int = 120,
        val endpointCooldownSecs: Int = 0,
        val quickReconnect: Boolean = true,
        val tlsFingerprint: String = TlsFingerprint.DEFAULT.name,
        val strictDataCheck: Boolean = true,
        val healthCheckSecs: Int = 30,
        val autoH2Fallback: Boolean = true,
        val notifSpeed: Boolean = true,
        val confirmDelete: Boolean = true,
        val linkAlerts: Boolean = true,
        val confirmDisconnect: Boolean = false,
        val autoConnectOpen: Boolean = false,
        val fontScalePct: Int = 100,
        val reduceMotion: Boolean = false,
        val keepScreenOn: Boolean = false,
        val auroraMode: String = AuroraMode.ANIMATED.name,
        val navStyle: String = NavStyle.ISLAND.name,
        val navLabels: Boolean = true,
        val hapticFeedback: Boolean = true,
        val twoColumnProfiles: Boolean = false,
        val profileSort: String = ProfileSort.NEWEST.name,
        val smartIranianBypass: Boolean = false,
        val auroraIntensityPct: Int = 100,
        val autoTestOnImport: Boolean = false,
        val batterySaver: Boolean = true,
        val resumeOnLink: Boolean = false,
        val healthAlerts: Boolean = true,
        val zeroTrace: Boolean = false,
        val ipLookup: Boolean = true,
        val staticIp: Boolean = false,
        val uiStyle: String = UiStyle.CLASSIC.name,
        val privacyScreen: Boolean = false,
        val confirmExit: Boolean = false,
        val reconnectMaxSecs: Int = 60,
        val healthPingMs: Int = 400,
        val tcpConnectSecs: Int = 0,
        val tcpKeepaliveSecs: Int = 0,
        val tcpBufferPreset: String = TcpBufferPreset.AUTO.name,
        val redactLogs: Boolean = false,
        val keepaliveSecs: Int = 0,
        val dailyDataLimitMode: String = DailyDataLimitMode.OFF.name,
        val dailyDataLimitCustomGb: Double = 5.0,
        val subAutoUpdate: String = SubAutoUpdate.OFF.name,
        val connectionPreset: String = ConnectionPreset.NONE.name,
        val autoDisconnect: String = AutoDisconnect.OFF.name,
        val networkRuleWifiMobile: Boolean = false,
        val hideExitIp: Boolean = false,
        val rememberLastTab: Boolean = false,
        val allowLanTraffic: Boolean = false,
        val lastTab: String = "HOME",
        val launcherDisguise: String = LauncherDisguise.DEFAULT.name,
    )

    fun Settings.toBackupSettings(): BackupSettings = BackupSettings(
        defaultMode = defaultMode.name,
        socksPort = socksPort,
        socksBindAll = socksBindAll,
        dnsServers = dnsServers,
        tunMtu = tunMtu,
        autoReconnect = autoReconnect,
        autoConnectBoot = autoConnectBoot,
        themeMode = themeMode.name,
        amoled = amoled,
        dynamicColor = dynamicColor,
        accent = accent.name,
        language = language.name,
        splitMode = splitMode.name,
        splitPackages = splitPackages.sorted(),
        argsExtra = argsExtra,
        activeProfileId = activeProfileId,
        startupSecs = startupSecs,
        endpointCooldownSecs = endpointCooldownSecs,
        quickReconnect = quickReconnect,
        tlsFingerprint = tlsFingerprint.name,
        strictDataCheck = strictDataCheck,
        healthCheckSecs = healthCheckSecs,
        autoH2Fallback = autoH2Fallback,
        notifSpeed = notifSpeed,
        confirmDelete = confirmDelete,
        linkAlerts = linkAlerts,
        confirmDisconnect = confirmDisconnect,
        autoConnectOpen = autoConnectOpen,
        fontScalePct = fontScalePct,
        reduceMotion = reduceMotion,
        keepScreenOn = keepScreenOn,
        auroraMode = auroraMode.name,
        navStyle = navStyle.name,
        navLabels = navLabels,
        hapticFeedback = hapticFeedback,
        twoColumnProfiles = twoColumnProfiles,
        profileSort = profileSort.name,
        smartIranianBypass = smartIranianBypass,
        auroraIntensityPct = auroraIntensityPct,
        autoTestOnImport = autoTestOnImport,
        batterySaver = batterySaver,
        resumeOnLink = resumeOnLink,
        healthAlerts = healthAlerts,
        zeroTrace = zeroTrace,
        ipLookup = ipLookup,
        staticIp = staticIp,
        uiStyle = uiStyle.name,
        privacyScreen = privacyScreen,
        confirmExit = confirmExit,
        reconnectMaxSecs = reconnectMaxSecs,
        healthPingMs = healthPingMs,
        tcpConnectSecs = tcpConnectSecs,
        tcpKeepaliveSecs = tcpKeepaliveSecs,
        tcpBufferPreset = tcpBufferPreset.name,
        redactLogs = redactLogs,
        keepaliveSecs = keepaliveSecs,
        dailyDataLimitMode = dailyDataLimitMode.name,
        dailyDataLimitCustomGb = dailyDataLimitCustomGb,
        subAutoUpdate = subAutoUpdate.name,
        connectionPreset = connectionPreset.name,
        autoDisconnect = autoDisconnect.name,
        networkRuleWifiMobile = networkRuleWifiMobile,
        hideExitIp = hideExitIp,
        rememberLastTab = rememberLastTab,
        allowLanTraffic = allowLanTraffic,
        lastTab = lastTab,
        launcherDisguise = launcherDisguise.name,
    )

    fun BackupSettings.toSettings(): Settings = Settings(
        defaultMode = enumOr(defaultMode, TrafficMode.VPN),
        socksPort = socksPort.coerceIn(1, 65535),
        socksBindAll = socksBindAll,
        dnsServers = dnsServers,
        tunMtu = tunMtu.coerceIn(1280, 9000),
        autoReconnect = autoReconnect,
        autoConnectBoot = autoConnectBoot,
        themeMode = enumOr(themeMode, ThemeMode.SYSTEM),
        amoled = amoled,
        dynamicColor = dynamicColor,
        accent = enumOr(accent, Accent.AETHER),
        language = enumOr(language, LanguageMode.SYSTEM),
        splitMode = enumOr(splitMode, SplitMode.BLACKLIST),
        splitPackages = splitPackages.toSet(),
        argsExtra = argsExtra,
        activeProfileId = activeProfileId,
        startupSecs = startupSecs,
        endpointCooldownSecs = endpointCooldownSecs,
        quickReconnect = quickReconnect,
        tlsFingerprint = enumOr(tlsFingerprint, TlsFingerprint.DEFAULT),
        strictDataCheck = strictDataCheck,
        healthCheckSecs = healthCheckSecs,
        autoH2Fallback = autoH2Fallback,
        notifSpeed = notifSpeed,
        confirmDelete = confirmDelete,
        linkAlerts = linkAlerts,
        confirmDisconnect = confirmDisconnect,
        autoConnectOpen = autoConnectOpen,
        fontScalePct = fontScalePct.coerceIn(85, 130),
        reduceMotion = reduceMotion,
        keepScreenOn = keepScreenOn,
        auroraMode = enumOr(auroraMode, AuroraMode.ANIMATED),
        navStyle = enumOr(navStyle, NavStyle.ISLAND),
        navLabels = navLabels,
        hapticFeedback = hapticFeedback,
        twoColumnProfiles = twoColumnProfiles,
        profileSort = enumOr(profileSort, ProfileSort.NEWEST),
        smartIranianBypass = smartIranianBypass,
        auroraIntensityPct = auroraIntensityPct.coerceIn(60, 140),
        autoTestOnImport = autoTestOnImport,
        batterySaver = batterySaver,
        resumeOnLink = resumeOnLink,
        healthAlerts = healthAlerts,
        zeroTrace = zeroTrace,
        ipLookup = ipLookup,
        staticIp = staticIp,
        uiStyle = enumOr(uiStyle, UiStyle.CLASSIC),
        privacyScreen = privacyScreen,
        confirmExit = confirmExit,
        reconnectMaxSecs = reconnectMaxSecs,
        healthPingMs = healthPingMs,
        tcpConnectSecs = tcpConnectSecs.coerceIn(0, 300),
        tcpKeepaliveSecs = tcpKeepaliveSecs.coerceIn(0, 600),
        tcpBufferPreset = enumOr(tcpBufferPreset, TcpBufferPreset.AUTO),
        redactLogs = redactLogs,
        keepaliveSecs = keepaliveSecs,
        dailyDataLimitMode = enumOr(dailyDataLimitMode, DailyDataLimitMode.OFF),
        dailyDataLimitCustomGb = dailyDataLimitCustomGb.coerceIn(0.1, 1000.0),
        subAutoUpdate = enumOr(subAutoUpdate, SubAutoUpdate.OFF),
        connectionPreset = enumOr(connectionPreset, ConnectionPreset.NONE),
        autoDisconnect = enumOr(autoDisconnect, AutoDisconnect.OFF),
        networkRuleWifiMobile = networkRuleWifiMobile,
        hideExitIp = hideExitIp,
        rememberLastTab = rememberLastTab,
        allowLanTraffic = allowLanTraffic,
        lastTab = lastTab,
        launcherDisguise = enumOr(launcherDisguise, LauncherDisguise.DEFAULT),
    )

    private inline fun <reified T : Enum<T>> enumOr(name: String, fallback: T): T =
        runCatching { enumValueOf<T>(name) }.getOrDefault(fallback)

    /** Snapshot of everything, encrypted under [password]. */
    fun export(password: String): String {
        val payload = Payload(
            profiles = ConnectionManager.profiles.profiles.value,
            subscriptions = ConnectionManager.subscriptions.subscriptions.value,
            settings = ConnectionManager.settings.settings.value.toBackupSettings(),
        )
        return encrypt(payload, password)
    }

    fun encrypt(payload: Payload, password: String): String {
        if (password.length < MIN_PASSWORD_LENGTH) {
            throw BackupException(BackupException.Reason.WEAK_PASSWORD)
        }
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            deriveKey(password, salt, ITERATIONS),
            GCMParameterSpec(GCM_TAG_BITS, iv),
        )
        cipher.updateAAD(MAGIC.toByteArray(Charsets.UTF_8))
        val sealed = cipher.doFinal(json.encodeToString(payload).toByteArray(Charsets.UTF_8))
        val encoder = Base64.getEncoder()
        return json.encodeToString(
            Envelope(
                salt = encoder.encodeToString(salt),
                iv = encoder.encodeToString(iv),
                data = encoder.encodeToString(sealed),
            ),
        )
    }

    /** Decrypts without applying anything, so the UI can show what the
     *  file holds and ask before the replace happens. */
    fun decrypt(text: String, password: String): Payload {
        val envelope = runCatching {
            json.decodeFromString<Envelope>(text.trim())
        }.getOrNull()
        if (envelope == null || envelope.magic != MAGIC ||
            envelope.version > VERSION || envelope.iterations <= 0
        ) {
            throw BackupException(BackupException.Reason.NOT_A_BACKUP)
        }
        return runCatching {
            val decoder = Base64.getDecoder()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                deriveKey(
                    password,
                    decoder.decode(envelope.salt),
                    envelope.iterations,
                ),
                GCMParameterSpec(GCM_TAG_BITS, decoder.decode(envelope.iv)),
            )
            cipher.updateAAD(MAGIC.toByteArray(Charsets.UTF_8))
            val plain = cipher.doFinal(decoder.decode(envelope.data))
            json.decodeFromString<Payload>(String(plain, Charsets.UTF_8))
        }.getOrElse {
            throw BackupException(BackupException.Reason.WRONG_PASSWORD_OR_CORRUPT)
        }
    }

    /**
     * Replaces profiles, subscriptions and settings with the payload's.
     * Call only after the person confirmed the replace (and, in the UI,
     * after disconnecting a live session). Returns (profiles, subs).
     */
    fun apply(payload: Payload): Pair<Int, Int> {
        val restoredSettings = payload.settings.toSettings().let { restored ->
            // The active pick must name a config that actually came back.
            if (payload.profiles.any { it.id == restored.activeProfileId }) {
                restored
            } else {
                restored.copy(activeProfileId = payload.profiles.firstOrNull()?.id)
            }
        }
        val removedIds = ConnectionManager.profiles.profiles.value
            .map { it.id }.toSet() - payload.profiles.map { it.id }.toSet()
        ConnectionManager.profiles.replaceAll(payload.profiles, removedIds)
        ConnectionManager.subscriptions.replaceAll(payload.subscriptions)
        ConnectionManager.settings.update { restoredSettings }
        return payload.profiles.size to payload.subscriptions.size
    }

    private fun deriveKey(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS)
        try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
