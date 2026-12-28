package com.aethergui.app

import android.Manifest
import android.util.Log
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.TrafficMode
import com.aethergui.app.core.XrayConfig
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Emulator smoke run (CI managed device): launch the real app, walk every
 * tab, then connect in SOCKS mode to a dead Shadowsocks server. The dead
 * server is the point: SS has no handshake, so a gate that trusts the
 * SOCKS CONNECT reply reports CONNECTED while nothing loads - the exact
 * on-device complaint. The state must settle on ERROR, never CONNECTED.
 */
@RunWith(AndroidJUnit4::class)
class EmulatorSmokeTest {

    @get:Rule
    val notifications: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    // The app runs ambient animations (aurora, live dot, gauge) forever,
    // so Compose never reports idle; drive the clock manually instead.
    @Before
    fun freezeClock() {
        compose.mainClock.autoAdvance = false
    }

    private fun settle() {
        compose.mainClock.advanceTimeBy(1_500)
    }

    private fun dismissInstagramIfShown() {
        settle()
        val later = compose.onAllNodesWithText("Later")
        if (later.fetchSemanticsNodes().isNotEmpty()) {
            later[0].performClick()
            settle()
        }
    }

    @Test
    fun launchAndWalkAllTabs() {
        dismissInstagramIfShown()
        compose.onNodeWithText("AETHER").assertIsDisplayed()
        for (tab in listOf("Configs", "Logs", "Settings", "Home")) {
            Log.i(TAG, "opening tab $tab")
            compose.onNodeWithText(tab).performClick()
            settle()
        }
        // Home scrolls to the bottom cards without crashing.
        compose.onNodeWithText("AETHER").assertIsDisplayed()
        Log.i(TAG, "all tabs walked")
    }

    @Test
    fun deadShadowsocksNeverReportsConnected() {
        dismissInstagramIfShown()
        // 192.0.2.0/24 is TEST-NET-1: guaranteed unroutable, always dead.
        val link = "ss://YWVzLTI1Ni1nY206cGFzc3dvcmQ@192.0.2.1:8388#dead-smoke"
        val profile = XrayConfig.parseLink(link)
        assertTrue("dead SS link must parse", profile != null)
        val added = ConnectionManager.profiles.add(profile!!)
        ConnectionManager.setActiveProfile(added.id)
        val started = ConnectionManager.connect(compose.activity, TrafficMode.SOCKS)
        Log.i(TAG, "connect started=$started")
        var sawConnected = false
        val deadline = System.currentTimeMillis() + 120_000
        while (System.currentTimeMillis() < deadline) {
            val s = ConnectionManager.state.value
            Log.i(TAG, "state=$s error=${ConnectionManager.lastError.value}")
            if (s == ConnectionState.CONNECTED) sawConnected = true
            if (s == ConnectionState.ERROR) break
            Thread.sleep(1_000)
        }
        val final = ConnectionManager.state.value
        Log.i(TAG, "final state=$final sawConnected=$sawConnected")
        ConnectionManager.disconnect(compose.activity)
        assertTrue("dead server must never report CONNECTED", !sawConnected)
        assertTrue(
            "dead server must settle on ERROR, was $final",
            final == ConnectionState.ERROR,
        )
    }

    companion object {
        private const val TAG = "EmulatorSmoke"
    }
}
