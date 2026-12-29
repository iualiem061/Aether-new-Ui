package com.aethergui.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Priority 7: What's New data stays trilingual (FA/EN/AR), honest about what is
 * released, and the show-once decision never walls a fresh install.
 */
class WhatsNewTest {

    @Test
    fun unreleasedRoundComesFirstAndSaysSo() {
        val first = WhatsNew.entries.first()
        assertEquals(WhatsNew.CURRENT_KEY, first.key)
        assertFalse(first.released, "the current round must not pose as shipped")
        assertTrue(first.versionLabel.en.contains("not released", ignoreCase = true))
        assertTrue(first.versionLabel.fa.isNotBlank())
    }

    @Test
    fun recentReleaseIs126() {
        val released = WhatsNew.entries.filter { it.released }
        assertTrue(released.isNotEmpty())
        assertEquals("1.2.6", released.first().key)
    }

    @Test
    fun everyTextIsTrilingualAndNonBlank() {
        for (entry in WhatsNew.entries) {
            assertTrue(entry.versionLabel.fa.isNotBlank(), entry.key)
            assertTrue(entry.versionLabel.en.isNotBlank(), entry.key)
            assertTrue(entry.versionLabel.ar.isNotBlank(), entry.key)
            assertTrue(entry.headline.fa.isNotBlank(), entry.key)
            assertTrue(entry.headline.en.isNotBlank(), entry.key)
            assertTrue(entry.headline.ar.isNotBlank(), entry.key)
            assertTrue(entry.items.isNotEmpty(), entry.key)
            for (item in entry.items) {
                assertTrue(item.title.fa.isNotBlank(), entry.key)
                assertTrue(item.title.en.isNotBlank(), entry.key)
                assertTrue(item.title.ar.isNotBlank(), entry.key)
                assertTrue(item.body.fa.isNotBlank(), entry.key)
                assertTrue(item.body.en.isNotBlank(), entry.key)
                assertTrue(item.body.ar.isNotBlank(), entry.key)
                // FA, EN and AR must be real translations, not copies.
                assertTrue(item.title.fa != item.title.en, entry.key)
                assertTrue(item.title.ar != item.title.en, entry.key)
                assertTrue(item.body.fa != item.body.en, entry.key)
                assertTrue(item.body.ar != item.body.en, entry.key)
            }
        }
    }

    @Test
    fun pickReturnsExactlyOneLanguage() {
        val text = WhatsNew.LocalizedText(fa = "سلام", en = "Hello", ar = "مرحبا")
        assertEquals("سلام", text.pick("fa"))
        assertEquals("سلام", text.pick("FA"))
        assertEquals("Hello", text.pick("en"))
        assertEquals("مرحبا", text.pick("ar"))
        assertEquals("Hello", text.pick("de"))
    }

    @Test
    fun showOnceDecision() {
        // Upgrade, not seen yet: show.
        assertTrue(WhatsNew.shouldShow(seenKey = "1.2.6", isFreshInstall = false))
        assertTrue(WhatsNew.shouldShow(seenKey = null, isFreshInstall = false))
        // Already seen this round: stay quiet.
        assertFalse(
            WhatsNew.shouldShow(seenKey = WhatsNew.CURRENT_KEY, isFreshInstall = false),
        )
        // Fresh install: no what's-new wall on first launch.
        assertFalse(WhatsNew.shouldShow(seenKey = null, isFreshInstall = true))
    }

    @Test
    fun keysAreUnique() {
        val keys = WhatsNew.entries.map { it.key }
        assertEquals(keys.distinct(), keys)
    }
}
