package com.aethergui.app

import android.Manifest
import android.util.Log
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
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


    @Test
    fun configsPageScrollsWithManyConfigsAndBulkDeleteWorks() {
        dismissInstagramIfShown()
        val ids = mutableSetOf<String>()
        repeat(60) { i ->
            val link = "vless://11111111-1111-4111-8111-%012d@example$i.com:443?security=tls#scroll-$i".format(i)
            val profile = XrayConfig.parseLink(link)
            assertTrue("link $i parses", profile != null)
            ids += ConnectionManager.profiles.add(profile!!).id
        }
        compose.onNodeWithText("Configs").performClick(); settle()
        // One scroll: dashboard button at top, last config reachable.
        compose.onNodeWithTag("dashboard-open").assertIsDisplayed()
        compose.onNodeWithTag("profiles-scroll").performScrollToIndex(62)
        settle()
        compose.onNodeWithText("scroll-0").assertIsDisplayed() // newest-first: last row
        Log.i(TAG, "scrolled to last of 60 configs")
        compose.mainClock.autoAdvance = true
        // Bulk delete (the 5,053-config stuck-delete path) must finish fast.
        val t0 = System.currentTimeMillis()
        ConnectionManager.profiles.deleteMany(ids)
        val took = System.currentTimeMillis() - t0
        Log.i(TAG, "bulk delete 60 took ${took}ms")
        assertTrue("bulk delete fast, was ${took}ms", took < 10_000)
        assertTrue(ConnectionManager.profiles.profiles.value.none { it.id in ids })
    }

    @Test
    fun localhostDashboardLoadsConfigs() {
        val port = DashboardServer.start(compose.activity)
        assertTrue("localhost port bound", port > 0)
        // No token: loopback alone must not be enough (any app can dial it).
        val unauth = java.net.URL("http://127.0.0.1:$port/")
            .openConnection() as java.net.HttpURLConnection
        assertTrue(
            "dashboard without token refused, was ${unauth.responseCode}",
            unauth.responseCode == 401,
        )
        val html = java.net.URL(DashboardServer.url()).readText()
        assertTrue("dashboard html served locally", html.contains("داشبورد کانفیگ"))
        // Lazy flags: the initial page embeds no flag SVGs at all
        // (that was ~4.4 MB parsed before first paint); rendered
        // rows fetch flags/<cc>.svg from this same guarded server.
        assertTrue(
            "flags lazy, none embedded in initial html",
            !html.contains("__AETHER_FLAGS") &&
                !html.contains("data:image/svg+xml") &&
                html.contains("__AETHER_FLAG_CODES") &&
                html.contains("flags/") && !html.contains("127462") &&
                html.toByteArray().size < 1_000_000,
        )
        assertTrue(
            "flags normal size 40x28, dropdown proportional",
            html.contains("width:40px!important;height:28px!important") &&
                html.contains("[role=\"option\"] img") &&
                html.contains("width:34px!important"),
        )
        // Rendered flag rows must not lazy-load: only on-screen rows
        // request a flag now, and lazy imgs in the WebView
        // dropdown/cards can stay blank.
        assertTrue(
            "flag img loads eagerly",
            html.contains("loading:\"eager\"") && !html.contains("loading:\"lazy\""),
        )
        // Native flags: Flag.kt loads assets/flags/<cc>.svg via Coil.
        // They must ship in the APK (moving them to scripts/flags
        // blanked every in-app flag while the dashboard kept working).
        val nativeFlags = compose.activity.assets.list("flags")?.toList().orEmpty()
        assertTrue(
            "native flag assets shipped, got ${nativeFlags.size}",
            nativeFlags.size >= 250 &&
                listOf("nl.svg", "de.svg", "us.svg", "gb.svg", "eu.svg")
                    .all { it in nativeFlags },
        )
        assertTrue(
            "no external Google Fonts",
            !html.contains("fonts.googleapis.com"),
        )
        // /api and /flags ride the cookie the page response set.
        val cookie = java.net.URL(DashboardServer.url())
            .openConnection().getHeaderField("Set-Cookie")
        assertTrue("auth cookie set", cookie != null && cookie.contains("aether_dash="))
        // Flags are behind the same auth: no cookie, no flag.
        val unauthFlag = java.net.URL("http://127.0.0.1:$port/flags/nl.svg")
            .openConnection() as java.net.HttpURLConnection
        assertTrue(
            "flag without token refused, was ${unauthFlag.responseCode}",
            unauthFlag.responseCode == 401,
        )
        // With the cookie: gzipped SVG with a viewBox (fr.svg has
        // none in assets - the server synthesizes it) and a private
        // immutable cache header for repeat rows.
        val flagConn = java.net.URL("http://127.0.0.1:$port/flags/fr.svg")
            .openConnection() as java.net.HttpURLConnection
        flagConn.setRequestProperty("Cookie", cookie!!.substringBefore(';'))
        flagConn.setRequestProperty("Accept-Encoding", "gzip")
        assertTrue("flag served, was ${flagConn.responseCode}", flagConn.responseCode == 200)
        assertTrue(
            "flag gzipped + cached",
            flagConn.getHeaderField("Content-Encoding") == "gzip" &&
                (flagConn.getHeaderField("Cache-Control") ?: "").contains("immutable"),
        )
        val flagSvg = java.util.zip.GZIPInputStream(flagConn.inputStream)
            .bufferedReader().readText()
        assertTrue(
            "flag svg normalized with viewBox",
            flagSvg.contains("viewBox=\"0 0 900 600\"") && flagSvg.contains("<path"),
        )
        // Unknown/traversal flag paths are a plain 404.
        val badFlag = java.net.URL("http://127.0.0.1:$port/flags/zz.svg")
            .openConnection() as java.net.HttpURLConnection
        badFlag.setRequestProperty("Cookie", cookie.substringBefore(';'))
        assertTrue("unknown flag 404, was ${badFlag.responseCode}", badFlag.responseCode == 404)
        val body = java.net.URL("http://127.0.0.1:$port/api?path=iran%2Fconfigs.txt")
            .openConnection().apply {
                connectTimeout = 10_000; readTimeout = 40_000
                setRequestProperty("Cookie", cookie!!.substringBefore(';'))
            }
            .getInputStream().bufferedReader().readText()
        val links = body.lines().count { it.contains("://") }
        Log.i(TAG, "localhost dashboard iran configs=$links")
        assertTrue("configs actually load, got $links", links > 10)
    }

    @Test
    fun addToAetherDeepLinkConfirmsThenImportsAndSelects() {
        dismissInstagramIfShown()
        val link = "vless://22222222-2222-4222-8222-222222222222@nl.example.com:443?security=tls#dashboard-nl"
        val intent = android.content.Intent(
            android.content.Intent.ACTION_VIEW,
            android.net.Uri.parse("aether://import?config=" + android.net.Uri.encode(link)),
        ).setClass(compose.activity, MainActivity::class.java)
            .addFlags(
                android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP,
            )
        // Deliver exactly like Android does to the singleTask activity.
        val m = android.app.Activity::class.java
            .getDeclaredMethod("onNewIntent", android.content.Intent::class.java)
        m.isAccessible = true
        compose.activity.runOnUiThread { m.invoke(compose.activity, intent) }
        settle(); Thread.sleep(1_000); settle()
        // Browsable link: nothing is added until the user confirms.
        assertTrue(
            "deep link waits for confirmation",
            ConnectionManager.profiles.profiles.value
                .none { it.name.contains("dashboard-nl") },
        )
        compose.onNodeWithText("Add this config?").assertIsDisplayed()
        compose.onNodeWithText("Add config").performClick()
        // Drive the frozen clock until the dialog window is fully
        // gone; finishing the activity while its Dialog window was
        // still animating out left it RESUMED past teardown in CI.
        repeat(20) {
            compose.mainClock.advanceTimeBy(250)
            Thread.sleep(250)
            if (compose.onAllNodesWithText("Add this config?")
                    .fetchSemanticsNodes().isEmpty()
            ) return@repeat
        }
        compose.onNodeWithText("Add this config?").assertDoesNotExist()
        settle(); Thread.sleep(1_000); settle()
        val saved = ConnectionManager.profiles.profiles.value
            .firstOrNull { it.name.contains("dashboard-nl") }
        assertTrue("deep link config added after confirm", saved != null)
        assertTrue(
            "deep link config selected ready to use",
            ConnectionManager.settings.settings.value.activeProfileId == saved!!.id,
        )
        ConnectionManager.profiles.deleteMany(setOf(saved.id))
        // Do NOT replace activity.intent here: ActivityScenario
        // matches lifecycle events by intent, and a swapped intent
        // made it ignore PAUSED/DESTROYED, timing out teardown
        // with the activity already destroyed (CI logcat proof).
        Thread.sleep(4_500) // let the import toast expire
        // Unfreeze only now that the dialog is asserted gone: the
        // Dialog's own compose hierarchy otherwise keeps the frozen
        // clock's idling resource busy and scenario close times out
        // with the activity still RESUMED (CI, repeatedly).
        compose.mainClock.autoAdvance = true
        Thread.sleep(1_500)
        // Do NOT finish manually: scenario close then NPEs with
        // "Cannot run onActivity since Activity has been destroyed".
        // The rule finishes it cleanly once the intent is untouched.
    }


    @Test
    fun logsPageScrollsWithManyLines() {
        dismissInstagramIfShown()
        com.aethergui.app.core.AetherProcess.clearLog()
        repeat(200) { i -> com.aethergui.app.core.AetherProcess.append("[+] log-scroll-line-$i") }
        compose.onNodeWithText("Logs").performClick(); settle()
        compose.onNodeWithTag("logs-scroll").assertIsDisplayed()
        // Follow lands at bottom; user can scroll back to the top line.
        compose.onNodeWithTag("logs-scroll").performScrollToIndex(0); settle()
        compose.onNodeWithText("[+] log-scroll-line-0").assertIsDisplayed()
        compose.onNodeWithTag("logs-scroll").performScrollToIndex(199); settle()
        compose.onNodeWithText("[+] log-scroll-line-199").assertIsDisplayed()
        Log.i(TAG, "logs scrolled top and bottom with 200 lines")
    }

    companion object {
        private const val TAG = "EmulatorSmoke"
    }
}
