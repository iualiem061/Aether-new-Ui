package com.aethergui.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Clean-options round: preset bundles, the subscription schedule's due
 * rule, the network rule's underlay classification, and the encrypted
 * backup round-trip. All pure JVM - the engine's Android halves are
 * thin shells over these decisions.
 */
class CleanOptionsTest {

    // -- presets --------------------------------------------------------------

    @Test
    fun fastPresetAppliesExistingSettings() {
        val applied = CleanOptions.applyPreset(Settings(), ConnectionPreset.FAST)
        assertEquals(ConnectionPreset.FAST, applied.connectionPreset)
        assertEquals(8500, applied.tunMtu)
        assertFalse(applied.strictDataCheck)
        assertTrue(applied.quickReconnect)
        assertTrue(applied.autoReconnect)
    }

    @Test
    fun stablePresetKeepsStrictChecks() {
        val applied = CleanOptions.applyPreset(
            Settings(strictDataCheck = false, healthCheckSecs = 60),
            ConnectionPreset.STABLE,
        )
        assertTrue(applied.strictDataCheck)
        assertTrue(applied.autoH2Fallback)
        assertEquals(15, applied.healthCheckSecs)
        assertEquals(25, applied.keepaliveSecs)
    }

    @Test
    fun lowPowerPresetCutsWakeups() {
        val applied = CleanOptions.applyPreset(Settings(), ConnectionPreset.LOW_POWER)
        assertEquals(60, applied.healthCheckSecs)
        assertFalse(applied.notifSpeed)
        assertTrue(applied.batterySaver)
        assertEquals(AuroraMode.STATIC, applied.auroraMode)
    }

    @Test
    fun nonePresetChangesNothingButThePick() {
        val before = Settings(healthCheckSecs = 15, accent = Accent.ROSE)
        val applied = CleanOptions.applyPreset(before, ConnectionPreset.NONE)
        assertEquals(before.copy(connectionPreset = ConnectionPreset.NONE), applied)
    }

    @Test
    fun presetPreservesUnrelatedSettings() {
        val before = Settings(
            accent = Accent.OCEAN,
            splitPackages = setOf("ir.example.app"),
            activeProfileId = "abc",
        )
        val applied = CleanOptions.applyPreset(before, ConnectionPreset.FAST)
        assertEquals(Accent.OCEAN, applied.accent)
        assertEquals(setOf("ir.example.app"), applied.splitPackages)
        assertEquals("abc", applied.activeProfileId)
    }

    // -- subscription schedule --------------------------------------------------

    @Test
    fun subscriptionDueRules() {
        val hour = 60L * 60 * 1000
        val now = 100 * hour
        // Off never runs; never-refreshed is due; fresh is not.
        assertFalse(CleanOptions.subscriptionDue(0, 0, 0, now))
        assertTrue(CleanOptions.subscriptionDue(0, 0, 6 * hour, now))
        assertFalse(CleanOptions.subscriptionDue(now - hour, 0, 6 * hour, now))
        assertTrue(CleanOptions.subscriptionDue(now - 6 * hour, 0, 6 * hour, now))
        assertTrue(CleanOptions.subscriptionDue(now - 25 * hour, 0, 24 * hour, now))
        // A recent failed attempt holds the retry back.
        assertFalse(
            CleanOptions.subscriptionDue(0, now - 10 * 60 * 1000, 6 * hour, now),
        )
        assertTrue(
            CleanOptions.subscriptionDue(0, now - 31 * 60 * 1000, 6 * hour, now),
        )
    }

    // -- network rule -------------------------------------------------------------

    private fun net(
        wifi: Boolean = false,
        cellular: Boolean = false,
        vpn: Boolean = false,
        internet: Boolean = true,
        validated: Boolean = true,
        preferred: Boolean = false,
    ) = CleanOptions.NetSnapshot(wifi, cellular, vpn, internet, validated, preferred)

    @Test
    fun underlayClassification() {
        assertEquals(
            CleanOptions.Underlying.NONE,
            CleanOptions.classifyUnderlying(emptyList()),
        )
        // Wi-Fi default with mobile merely registered: Wi-Fi wins.
        assertEquals(
            CleanOptions.Underlying.WIFI,
            CleanOptions.classifyUnderlying(
                listOf(net(wifi = true, preferred = true), net(cellular = true)),
            ),
        )
        // Mobile default: connect side of the rule.
        assertEquals(
            CleanOptions.Underlying.MOBILE,
            CleanOptions.classifyUnderlying(
                listOf(net(cellular = true, preferred = true), net(wifi = true)),
            ),
        )
        // Our own VPN as default, mobile underneath (preferred).
        assertEquals(
            CleanOptions.Underlying.MOBILE,
            CleanOptions.classifyUnderlying(
                listOf(net(vpn = true, preferred = true), net(cellular = true, preferred = true)),
            ),
        )
        // No preferred info (older Android, VPN up): validated Wi-Fi
        // beats cellular, the safe reading for disconnect-on-Wi-Fi.
        assertEquals(
            CleanOptions.Underlying.WIFI,
            CleanOptions.classifyUnderlying(
                listOf(net(vpn = true), net(cellular = true), net(wifi = true)),
            ),
        )
        // Ethernet only: the rule stays silent.
        assertEquals(
            CleanOptions.Underlying.OTHER,
            CleanOptions.classifyUnderlying(listOf(net(preferred = true))),
        )
        // No internet capability anywhere: nothing to act on.
        assertEquals(
            CleanOptions.Underlying.NONE,
            CleanOptions.classifyUnderlying(
                listOf(net(wifi = true, internet = false, preferred = true)),
            ),
        )
    }

    // -- encrypted backup ---------------------------------------------------------

    private fun samplePayload(): EncryptedBackup.Payload {
        val settings = Settings(
            accent = Accent.VIOLET,
            splitMode = SplitMode.WHITELIST,
            splitPackages = setOf("ir.bank.app", "com.example.chat"),
            activeProfileId = "p1",
            subAutoUpdate = SubAutoUpdate.HOURS_12,
            autoDisconnect = AutoDisconnect.HOUR_1,
            networkRuleWifiMobile = true,
        )
        return EncryptedBackup.Payload(
            profiles = listOf(
                Profile(id = "p1", name = "Main", subscriptionId = "s1"),
                Profile(id = "p2", name = "Manual"),
            ),
            subscriptions = listOf(
                Subscriptions.Subscription(
                    id = "s1", name = "Source", url = "https://example.com/sub",
                    addedAt = 1L, lastRefreshAt = 2L,
                ),
            ),
            settings = with(EncryptedBackup) { settings.toBackupSettings() },
        )
    }

    @Test
    fun encryptedBackupRoundTrip() {
        val payload = samplePayload()
        val sealed = EncryptedBackup.encrypt(payload, "correct horse battery")
        // The envelope must not leak config or subscription contents.
        assertFalse(sealed.contains("example.com"))
        assertFalse(sealed.contains("Main"))
        val restored = EncryptedBackup.decrypt(sealed, "correct horse battery")
        assertEquals(payload.profiles, restored.profiles)
        assertEquals(payload.subscriptions, restored.subscriptions)
        val settings = with(EncryptedBackup) { restored.settings.toSettings() }
        assertEquals(Accent.VIOLET, settings.accent)
        assertEquals(SplitMode.WHITELIST, settings.splitMode)
        assertEquals(setOf("ir.bank.app", "com.example.chat"), settings.splitPackages)
        assertEquals("p1", settings.activeProfileId)
        assertEquals(SubAutoUpdate.HOURS_12, settings.subAutoUpdate)
        assertEquals(AutoDisconnect.HOUR_1, settings.autoDisconnect)
        assertTrue(settings.networkRuleWifiMobile)
    }

    @Test
    fun encryptedBackupRejectsWrongPasswordAndTampering() {
        val sealed = EncryptedBackup.encrypt(samplePayload(), "right-password")
        val wrong = assertFailsWith<EncryptedBackup.BackupException> {
            EncryptedBackup.decrypt(sealed, "wrong-password")
        }
        assertEquals(
            EncryptedBackup.BackupException.Reason.WRONG_PASSWORD_OR_CORRUPT,
            wrong.reason,
        )
        val tampered = sealed.replaceFirst("\"data\":\"", "\"data\":\"AAAA")
        assertFailsWith<EncryptedBackup.BackupException> {
            EncryptedBackup.decrypt(tampered, "right-password")
        }
        val notBackup = assertFailsWith<EncryptedBackup.BackupException> {
            EncryptedBackup.decrypt("{\"hello\":1}", "right-password")
        }
        assertEquals(
            EncryptedBackup.BackupException.Reason.NOT_A_BACKUP,
            notBackup.reason,
        )
        assertFailsWith<EncryptedBackup.BackupException> {
            EncryptedBackup.encrypt(samplePayload(), "short")
        }
    }
}
