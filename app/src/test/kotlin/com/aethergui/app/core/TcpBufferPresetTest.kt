package com.aethergui.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Core netstack TCP buffer pick: AUTO gives RX and TX each their
 * measured directional AutoTuning tier; ECO/LARGE are symmetric
 * and reach the core as byte
 * counts inside the range core v2.5.0 accepts (16 KiB..64 MiB),
 * and the pick must survive the encrypted-backup round-trip.
 */
class TcpBufferPresetTest {

    @Test
    fun autoSizesBothDirections() {
        AutoTuning.clearForTest()
        val env = AetherArgs.envFor(Settings(tcpBufferPreset = TcpBufferPreset.AUTO))
        // No measured evidence: symmetric 1 MiB floor, well above the
        // core tier table's download-biased sizes.
        assertEquals("1048576", env["AETHER_NETSTACK_TCP_RX"])
        assertEquals("1048576", env["AETHER_NETSTACK_TCP_TX"])
    }

    @Test
    fun ecoAndLargeSendExactBytes() {
        val eco = AetherArgs.envFor(Settings(tcpBufferPreset = TcpBufferPreset.ECO))
        assertEquals("262144", eco["AETHER_NETSTACK_TCP_RX"])
        assertEquals("262144", eco["AETHER_NETSTACK_TCP_TX"])

        val large = AetherArgs.envFor(Settings(tcpBufferPreset = TcpBufferPreset.LARGE))
        assertEquals("4194304", large["AETHER_NETSTACK_TCP_RX"])
        assertEquals("4194304", large["AETHER_NETSTACK_TCP_TX"])
    }

    @Test
    fun everyPresetStaysInsideCoreAcceptedRange() {
        for (preset in TcpBufferPreset.entries) {
            for (bytes in listOfNotNull(preset.rxBytes, preset.txBytes)) {
                assertTrue(bytes in 16 * 1024..64 * 1024 * 1024, "$preset: $bytes")
            }
        }
    }

    @Test
    fun backupRoundTripKeepsPickAndUnknownFallsBackToAuto() {
        val settings = Settings(tcpBufferPreset = TcpBufferPreset.LARGE)
        val restored = with(EncryptedBackup) {
            settings.toBackupSettings().toSettings()
        }
        assertEquals(TcpBufferPreset.LARGE, restored.tcpBufferPreset)

        val unknown = with(EncryptedBackup) {
            EncryptedBackup.BackupSettings(tcpBufferPreset = "HUGE").toSettings()
        }
        assertEquals(TcpBufferPreset.AUTO, unknown.tcpBufferPreset)
    }
}
