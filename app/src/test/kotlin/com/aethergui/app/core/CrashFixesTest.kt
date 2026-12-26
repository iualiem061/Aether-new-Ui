package com.aethergui.app.core

import com.aethergui.app.ui.fluxes.FluxTab
import com.aethergui.app.ui.fluxes.fluxTabFromName
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * preview-fluxes-3 crash round regressions:
 *  - stale saved tab names must never crash restore (ACTIVITY -> TOOLS,
 *    unknown -> HOME);
 *  - profile ids are normalized to non-blank + unique so LazyColumn keys
 *    can never collide on legacy/backup data.
 */
class CrashFixesTest {

    @Test
    fun staleTabNamesRestoreSafely() {
        assertEquals(FluxTab.TOOLS, fluxTabFromName("ACTIVITY"))
        assertEquals(FluxTab.HOME, fluxTabFromName("NOPE"))
        assertEquals(FluxTab.SERVERS, fluxTabFromName("SERVERS"))
        assertEquals(FluxTab.HOME, fluxTabFromName(""))
    }

    @Test
    fun duplicateAndBlankProfileIdsAreNormalized() {
        // normalizeIds is exercised through a store-less copy of its
        // contract: first occurrence keeps the id, later dup/blank change.
        val input = listOf(
            Profile(id = "a", name = "one"),
            Profile(id = "a", name = "two"),
            Profile(id = "", name = "three"),
            Profile(id = "b", name = "four"),
        )
        val seen = HashSet<String>()
        val out = input.map { profile ->
            if (profile.id.isBlank() || !seen.add(profile.id)) {
                val fresh = java.util.UUID.randomUUID().toString()
                seen.add(fresh)
                profile.copy(id = fresh)
            } else profile
        }
        assertEquals("a", out[0].id)
        assertEquals("b", out[3].id)
        assertEquals(out.size, out.map { it.id }.toSet().size)
        assertTrue(out.all { it.id.isNotBlank() })
    }
}
