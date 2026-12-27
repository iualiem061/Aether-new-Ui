package com.aethergui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.Method
import com.aethergui.app.core.Profile
import com.aethergui.app.core.SpeedSample
import com.aethergui.app.core.TrafficMode
import com.aethergui.app.ui.screens.HomeActiveConfigPill
import com.aethergui.app.ui.screens.HomeBottomNav
import com.aethergui.app.ui.screens.HomeCheckpointHeader
import com.aethergui.app.ui.screens.HomeCircularStats
import com.aethergui.app.ui.screens.HomeExitTicket
import com.aethergui.app.ui.screens.HomeHeroCard
import com.aethergui.app.ui.screens.HomeModeSegmented
import com.aethergui.app.ui.screens.HomeSpeedPill
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "fa-rIR-w412dp-h1280dp-xxhdpi")
class HomeScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val profile = Profile(
        id = "masque",
        name = "MASQUE",
        method = Method.MASQUE,
        peer = "",
        exitLoc = "NL",
    )
    private val history = listOf(
        SpeedSample(rxPerSec = 12_400_000.0, txPerSec = 3_800_000.0),
    )

    @Composable
    private fun HomeStack(dark: Boolean, connected: Boolean, state: ConnectionState = if (connected) ConnectionState.CONNECTED else ConnectionState.DISCONNECTED) {
        MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Box(
                    Modifier.fillMaxSize()
                        .background(if (dark) Color(0xFF050607) else Color(0xFFF7F8FA)),
                ) {
                    Column(
                        Modifier.fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(top = 12.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        HomeCheckpointHeader(dark = dark, versionLabel = "هسته v2.5.0 · نسخه v1.1.9")
                        HomeHeroCard(
state = state,
                            phaseText = if (state == ConnectionState.CONNECTING) "برقراری تونل" else "",
                            dark = dark,
                            onToggle = {},
                            onOpenAdvisor = {},
                            downloadBytesPerSec = if (connected) 12_400_000.0 else 0.0,
                            uploadBytesPerSec = if (connected) 3_800_000.0 else 0.0,
                        )
                        HomeModeSegmented(
                            mode = TrafficMode.VPN,
                            socksPort = 1819,
                            dark = dark,
                            onPick = {},
                        )
                        HomeCircularStats(
                            history = if (connected) history else emptyList(),
                            totalRx = if (connected) 448_790_528L else 0L,
                            totalTx = if (connected) 1_288_490_188L else 0L,
                            durationText = if (connected) "00:15:42" else "00:00:00",
                            latencyMs = if (connected) 84L else null,
                            methodLabelText = "MASQUE",
                            dark = dark,
                        )
                        HomeSpeedPill(
                            downText = if (connected) "11.8 MB/s" else "0.0 MB/s",
                            upText = if (connected) "3.6 MB/s" else "0.0 MB/s",
                            dark = dark,
                            onClick = {},
                        )
                        HomeActiveConfigPill(profile = profile, dark = dark, onClick = {})
                        if (connected) {
                            HomeExitTicket(
                                ip = "104.28.246.164",
                                countryLabel = "هلند · NL",
                                warpOn = true,
                                colo = "AMS",
                                leakLabel = "محافظت‌شده",
                                dark = dark,
                                onCopyIp = {},
                            )
                        }
                    }
                    Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp)) {
                        HomeBottomNav(dark = dark)
                    }
                }
            }
        }
    }

    @Test
    fun homeLightDisconnected() {
        composeRule.setContent { HomeStack(dark = false, connected = false) }
        composeRule.onRoot().captureRoboImage("src/test/snapshots/home-light-disconnected.png")
    }

    @Test
    fun homeDarkConnected() {
        composeRule.setContent { HomeStack(dark = true, connected = true) }
        composeRule.onRoot().captureRoboImage("src/test/snapshots/home-dark.png")
    }

    @Test
    @Config(sdk = [35], qualifiers = "fa-rIR-w320dp-h1024dp-xxhdpi")
    fun homeLightSmallWidth() {
        composeRule.setContent { HomeStack(dark = false, connected = false) }
        composeRule.onRoot().captureRoboImage("src/test/snapshots/home-small.png")
    }

    @Test
    fun homeLightConnected() {
        composeRule.setContent { HomeStack(dark = false, connected = true) }
        composeRule.onRoot().captureRoboImage("src/test/snapshots/home-light-connected.png")
    }

    @Test
    fun homeDarkDisconnected() {
        composeRule.setContent { HomeStack(dark = true, connected = false) }
        composeRule.onRoot().captureRoboImage("src/test/snapshots/home-dark-disconnected.png")
    }

    @Test
    fun homeLightConnecting() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { HomeStack(dark = false, connected = false, state = ConnectionState.CONNECTING) }
        composeRule.mainClock.advanceTimeBy(600)
        composeRule.onRoot().captureRoboImage("src/test/snapshots/home-light-connecting.png")
    }

    @Test
    fun homeDarkConnecting() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { HomeStack(dark = true, connected = false, state = ConnectionState.CONNECTING) }
        composeRule.mainClock.advanceTimeBy(600)
        composeRule.onRoot().captureRoboImage("src/test/snapshots/home-dark-connecting.png")
    }

    @Test
    fun homeDarkError() {
        composeRule.setContent { HomeStack(dark = true, connected = false, state = ConnectionState.ERROR) }
        composeRule.onRoot().captureRoboImage("src/test/snapshots/home-dark-error.png")
    }
}
