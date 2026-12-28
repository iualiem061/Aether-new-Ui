package com.aethergui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.Method
import com.aethergui.app.core.NavStyle
import com.aethergui.app.core.Profile
import com.aethergui.app.core.ThemeMode
import com.aethergui.app.ui.LocalNavClearance
import com.aethergui.app.ui.Tab
import com.aethergui.app.ui.components.AetherNavBar
import com.aethergui.app.ui.screens.ProfilesScreen
import com.aethergui.app.ui.theme.AetherTheme
import com.aethergui.app.ui.theme.LocalNeoUi
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * TEMPORARY (reverted after capture): records real Compose animation frames
 * of the actual v1.2.5 Configs screen for a 120 fps video - the real
 * ProfilesScreen with its livelyFabAura pulse-ring FAB sitting just above
 * the real AetherNavBar, seeded exactly like ScreensScreenshotTest. The
 * test clock advances in an 8/8/9 ms pattern (25 ms per 3 frames =
 * 8.333 ms average = exactly 120 fps sampling); 360 frames = 3.0 s. The
 * selected nav tab changes at t=0.5 s, 1.5 s and 2.5 s so the liquid
 * island animation runs while the FAB aura keeps pulsing. Frames land
 * flat in src/test/snapshots because the screenshot workflow artifact
 * glob only uploads top-level PNGs there.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "fa-rIR-w360dp-h640dp-xhdpi")
class AnimationFramesTest {

    @get:Rule
    val composeRule = createComposeRule()

    // Instance-level: RuntimeEnvironment.getApplication() is null in
    // @BeforeClass when this class runs first in the Robolectric sandbox.
    @Before
    fun seed() {
            val context = RuntimeEnvironment.getApplication()
            ConnectionManager.init(
                context,
                CoroutineScope(SupervisorJob() + Dispatchers.Main),
            )
            val shotSub = ConnectionManager.subscriptions.subscriptions.value
                .firstOrNull { it.name == "kobabi" }
                ?: ConnectionManager.subscriptions.add(
                    "kobabi",
                    "https://raw.githubusercontent.com/liketolivefree/kobabi/main/sub.txt",
                )
            if (ConnectionManager.profiles.profiles.value.isEmpty()) {
                listOf(
                    Profile(id = "shot-masque", name = "MASQUE", method = Method.MASQUE, exitLoc = "NL"),
                    Profile(id = "shot-wg", name = "WireGuard", method = Method.WG, peer = "162.159.192.1:2408"),
                    Profile(id = "shot-gool", name = "gool", method = Method.GOOL),
                    Profile(id = "shot-vless", name = "VLESS · example.com:443", method = Method.VLESS, peer = "example.com:443", subscriptionId = shotSub.id),
                    Profile(id = "shot-ss1", name = "Shadowsocks · 203.0.113.7:8388", method = Method.SS, peer = "203.0.113.7:8388", subscriptionId = shotSub.id),
                    Profile(id = "shot-vless2", name = "VLESS · cdn.example.net:443", method = Method.VLESS, peer = "cdn.example.net:443", subscriptionId = shotSub.id),
                    Profile(id = "shot-trojan", name = "Trojan · relay.example.org:443", method = Method.TROJAN, peer = "relay.example.org:443", subscriptionId = shotSub.id),
                    Profile(id = "shot-ss2", name = "Shadowsocks · 198.51.100.9:1080", method = Method.SS, peer = "198.51.100.9:1080", subscriptionId = shotSub.id),
                    Profile(id = "shot-hy2", name = "Hysteria2 · hy.example.com:443", method = Method.HYSTERIA2, peer = "hy.example.com:443", subscriptionId = shotSub.id),
                    Profile(id = "shot-vless3", name = "VLESS · edge.example.io:8443", method = Method.VLESS, peer = "edge.example.io:8443", subscriptionId = shotSub.id),
                ).forEach { ConnectionManager.profiles.add(it) }
            }
            ConnectionManager.setActiveProfile("shot-masque")
        }

    @Test
    fun captureAnimationFrames() {
        var selected by mutableIntStateOf(1) // Configs tab, matching the screen
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val snackbar = remember { SnackbarHostState() }
            AetherTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalNeoUi provides true,
                    // Same real geometry as ScreensScreenshotTest: island
                    // bar plus margin, so the FAB sits just above the nav
                    // exactly as on the phone.
                    LocalNavClearance provides 96.dp,
                ) {
                    Box(
                        Modifier.fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                    ) {
                        Box(Modifier.fillMaxSize()) { ProfilesScreen(snackbar) }
                        Box(
                            Modifier.align(Alignment.BottomCenter)
                                .padding(bottom = 8.dp),
                        ) {
                            AetherNavBar(
                                style = NavStyle.ISLAND,
                                tabs = Tab.entries.map { it.icon to it.labelRes },
                                current = selected,
                                connected = false,
                                onSelect = {},
                            )
                        }
                    }
                }
            }
        }
        // Let entrance animations settle; the FAB aura pulse keeps running.
        composeRule.mainClock.advanceTimeBy(900)

        val steps = longArrayOf(8L, 8L, 9L) // avg 8.333 ms = 120 fps
        val totalFrames = 360 // 3.0 s
        composeRule.onRoot().captureRoboImage("src/test/snapshots/anim-frame_0000.png")
        for (frame in 1 until totalFrames) {
            when (frame) {
                60 -> selected = 2   // t = 0.5 s, liquid nav to Logs
                180 -> selected = 3  // t = 1.5 s, liquid nav to Settings
                300 -> selected = 1  // t = 2.5 s, liquid nav back to Configs
            }
            composeRule.mainClock.advanceTimeBy(steps[(frame - 1) % 3])
            composeRule.onRoot().captureRoboImage(
                "src/test/snapshots/anim-frame_%04d.png".format(frame),
            )
        }
    }
}
