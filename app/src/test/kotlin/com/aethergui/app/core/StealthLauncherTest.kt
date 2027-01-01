package com.aethergui.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Stealth launcher identity: the alias table must stay sane - one real
 * entry plus the disguises, every alias distinct and inside the app
 * package, and none of them MainActivity itself (disabling that would
 * break the aether://import deep link and notification intents).
 */
class StealthLauncherTest {

    @Test
    fun aliasesAreDistinctAndNeverMainActivity() {
        val aliases = LauncherDisguise.entries.map { it.aliasClass }
        assertEquals(aliases.size, aliases.toSet().size)
        assertTrue(aliases.all { it.startsWith("com.aethergui.app.Launcher") })
        assertTrue(aliases.none { it.endsWith("MainActivity") })
    }

    @Test
    fun defaultIsTheRealEntryAndFactorySetting() {
        assertEquals("com.aethergui.app.LauncherDefault", LauncherDisguise.DEFAULT.aliasClass)
        assertEquals(LauncherDisguise.DEFAULT, Settings().launcherDisguise)
    }
}
