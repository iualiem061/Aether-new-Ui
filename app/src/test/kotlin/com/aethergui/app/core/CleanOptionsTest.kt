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
        assertTrue(applied.tunMtuExplicit)
        assertEquals(TcpBufferPreset.LARGE, applied.tcpBufferPreset)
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
        assertEquals(TcpBufferPreset.ECO, applied.tcpBufferPreset)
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

    // -- preset reconnect offer ---------------------------------------------------

    @Test
    fun presetCoreFacingChangeDetection() {
        val base = Settings()
        // No change at all, and a live-read-only change: no offer.
        assertFalse(CleanOptions.presetCoreFacingChanged(base, base))
        assertFalse(
            CleanOptions.presetCoreFacingChanged(
                base,
                base.copy(accent = Accent.ROSE, notifSpeed = false),
            ),
        )
        // LOW_POWER stretches the health interval and TCP keepalive,
        // both read at launch: offer.
        assertTrue(
            CleanOptions.presetCoreFacingChanged(
                base,
                CleanOptions.applyPreset(base, ConnectionPreset.LOW_POWER),
            ),
        )
        // FAST drops the strict data check (a core arg): offer.
        assertTrue(
            CleanOptions.presetCoreFacingChanged(
                base,
                CleanOptions.applyPreset(base, ConnectionPreset.FAST),
            ),
        )
        // STABLE from FAST restores core-facing values: offer.
        val fast = CleanOptions.applyPreset(base, ConnectionPreset.FAST)
        assertTrue(
            CleanOptions.presetCoreFacingChanged(
                fast,
                CleanOptions.applyPreset(fast, ConnectionPreset.STABLE),
            ),
        )
        // Re-applying the same preset changes nothing core-facing.
        assertFalse(
            CleanOptions.presetCoreFacingChanged(
                fast,
                CleanOptions.applyPreset(fast, ConnectionPreset.FAST),
            ),
        )
    }

    // -- auto-disconnect deadline -------------------------------------------------

    private fun step(
        current: CleanOptions.AutoDisconnectDeadline?,
        prevPick: AutoDisconnect?,
        state: ConnectionState,
        pick: AutoDisconnect,
        nowMs: Long,
    ) = CleanOptions.autoDisconnectStep(current, prevPick, state, pick, nowMs)

    @Test
    fun autoDisconnectDeadlineLifecycle() {
        val pick = AutoDisconnect.MINUTES_30
        val t0 = 1_000_000L
        val armed = CleanOptions.AutoDisconnectDeadline(t0 + pick.durationMs, pick)

        // Fresh connect arms; first sighting after process start with a
        // restored future deadline keeps it (restore, not a re-arm).
        assertEquals(
            CleanOptions.AutoDisconnectAction.Arm(armed),
            step(null, pick, ConnectionState.CONNECTED, pick, t0),
        )
        assertEquals(
            CleanOptions.AutoDisconnectAction.Keep,
            step(armed, null, ConnectionState.DISCONNECTED, pick, t0 + 60_000L),
        )
        assertEquals(
            CleanOptions.AutoDisconnectAction.Keep,
            step(armed, null, ConnectionState.CONNECTED, pick, t0 + 60_000L),
        )

        // Profile switch: CONNECTED -> CONNECTING -> CONNECTED with the
        // same pick never restarts the clock. Unrelated setting changes
        // do not even reach the step (the pair is unchanged).
        assertEquals(
            CleanOptions.AutoDisconnectAction.Keep,
            step(armed, pick, ConnectionState.CONNECTING, pick, t0 + 120_000L),
        )
        assertEquals(
            CleanOptions.AutoDisconnectAction.Keep,
            step(armed, pick, ConnectionState.CONNECTED, pick, t0 + 180_000L),
        )

        // Explicit pick change while connected re-arms from now; while
        // disconnected it clears the stale deadline.
        val longer = AutoDisconnect.HOUR_1
        assertEquals(
            CleanOptions.AutoDisconnectAction.Arm(
                CleanOptions.AutoDisconnectDeadline(t0 + 60_000L + longer.durationMs, longer),
            ),
            step(armed, pick, ConnectionState.CONNECTED, longer, t0 + 60_000L),
        )
        assertEquals(
            CleanOptions.AutoDisconnectAction.Clear,
            step(armed, pick, ConnectionState.DISCONNECTED, longer, t0 + 60_000L),
        )

        // Switching the timer off clears, connected or not.
        assertEquals(
            CleanOptions.AutoDisconnectAction.Clear,
            step(armed, pick, ConnectionState.CONNECTED, AutoDisconnect.OFF, t0),
        )
        assertEquals(
            CleanOptions.AutoDisconnectAction.Keep,
            step(null, AutoDisconnect.OFF, ConnectionState.CONNECTED, AutoDisconnect.OFF, t0),
        )

        // Deliberate disconnect clears; the next connect is fresh and
        // arms a full duration again.
        assertEquals(
            CleanOptions.AutoDisconnectAction.Clear,
            step(armed, pick, ConnectionState.DISCONNECTING, pick, t0 + 60_000L),
        )
        assertEquals(
            CleanOptions.AutoDisconnectAction.Arm(
                CleanOptions.AutoDisconnectDeadline(t0 + 120_000L + pick.durationMs, pick),
            ),
            step(null, pick, ConnectionState.CONNECTED, pick, t0 + 120_000L),
        )

        // Error keeps the deadline: a revival inside the window still
        // ends at the original time.
        assertEquals(
            CleanOptions.AutoDisconnectAction.Keep,
            step(armed, pick, ConnectionState.ERROR, pick, t0 + 60_000L),
        )
        assertEquals(
            CleanOptions.AutoDisconnectAction.Keep,
            step(armed, pick, ConnectionState.CONNECTED, pick, t0 + 300_000L),
        )

        // A deadline that expired while down/dead is stale: the next
        // connect arms fresh instead of disconnecting instantly. A
        // deadline armed for a different pick (changed while the
        // process was dead) likewise re-arms with the current pick.
        val afterExpiry = armed.atMs + 3_600_000L
        assertEquals(
            CleanOptions.AutoDisconnectAction.Arm(
                CleanOptions.AutoDisconnectDeadline(afterExpiry + pick.durationMs, pick),
            ),
            step(armed, pick, ConnectionState.CONNECTED, pick, afterExpiry),
        )
        assertEquals(
            CleanOptions.AutoDisconnectAction.Arm(
                CleanOptions.AutoDisconnectDeadline(t0 + longer.durationMs, longer),
            ),
            step(armed, longer, ConnectionState.CONNECTED, longer, t0),
        )
    }

    // -- subscription retry floor persistence --------------------------------------

    @Test
    fun subscriptionLastAttemptSurvivesSerialization() {
        val sub = Subscriptions.Subscription(
            id = "s1", name = "Source", url = "https://example.com/sub",
            addedAt = 1L, lastRefreshAt = 2L, lastAttemptAt = 3L,
        )
        val json = kotlinx.serialization.json.Json.encodeToString(
            Subscriptions.Subscription.serializer(), sub,
        )
        val back = kotlinx.serialization.json.Json.decodeFromString(
            Subscriptions.Subscription.serializer(), json,
        )
        assertEquals(3L, back.lastAttemptAt)

        // Stores/backups from before the field decode with no attempt,
        // so their first scheduled round is not blocked by a phantom.
        val old = kotlinx.serialization.json.Json.decodeFromString(
            Subscriptions.Subscription.serializer(),
            """{"id":"s1","name":"Source","url":"https://example.com/sub","addedAt":1,"lastRefreshAt":2}""",
        )
        assertEquals(0L, old.lastAttemptAt)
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
            hideExitIp = true,
            rememberLastTab = true,
            lastTab = "PROFILES",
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
        assertTrue(settings.hideExitIp)
        assertTrue(settings.rememberLastTab)
        assertEquals("PROFILES", settings.lastTab)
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
