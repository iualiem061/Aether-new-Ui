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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.DailyDataLimitMode
import com.aethergui.app.core.DayUsage
import com.aethergui.app.core.Method
import com.aethergui.app.core.Profile
import com.aethergui.app.core.SpeedSample
import com.aethergui.app.core.NavStyle
import com.aethergui.app.core.ThemeMode
import com.aethergui.app.core.TrafficMode
import com.aethergui.app.ui.Tab
import com.aethergui.app.ui.components.AetherNavBar
import com.aethergui.app.ui.theme.AetherTheme
import com.aethergui.app.ui.theme.auroraBackdrop
import com.aethergui.app.ui.screens.HomeActiveConfigPill
import com.aethergui.app.ui.screens.HomeCheckpointHeader
import com.aethergui.app.ui.screens.HomeCircularStats
import com.aethergui.app.ui.screens.HomeDataUsageCard
import com.aethergui.app.ui.screens.HomeTunnelRouteCard
import com.aethergui.app.ui.screens.TunnelLineStyle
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

    /**
     * The hero antenna breathes forever while connected, so the test clock
     * must not auto-advance (it would never go idle). Advance a fixed slice
     * so entrance/level animations settle and the antenna is mid-pulse.
     */
    private fun capture(name: String) {
        composeRule.mainClock.advanceTimeBy(900)
        composeRule.onRoot().captureRoboImage("src/test/snapshots/$name")
    }

    private fun setHome(dark: Boolean, connected: Boolean, state: ConnectionState = if (connected) ConnectionState.CONNECTED else ConnectionState.DISCONNECTED, english: Boolean = false) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { HomeStack(dark = dark, connected = connected, state = state, english = english) }
    }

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
    private fun HomeStack(dark: Boolean, connected: Boolean, state: ConnectionState = if (connected) ConnectionState.CONNECTED else ConnectionState.DISCONNECTED, english: Boolean = false) {
        AetherTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColor = false) {
            CompositionLocalProvider(LocalLayoutDirection provides if (english) LayoutDirection.Ltr else LayoutDirection.Rtl) {
                Box(
                    Modifier.fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .auroraBackdrop(animated = false),
                ) {
                    Column(
                        Modifier.fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(top = 12.dp, bottom = 84.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        HomeCheckpointHeader(dark = dark, versionLabel = if (english) "Core v2.5.0 · App v1.1.9" else "هسته v2.5.0 · نسخه v1.1.9")
                        HomeHeroCard(
state = state,
                            phaseText = if (state == ConnectionState.CONNECTING) {
                                if (english) "Establishing tunnel" else "برقراری تونل"
                            } else "",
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
                        HomeTunnelRouteCard(state = state, originLoc = "IR", exitLoc = "NL", ipLookup = true, methodLabelText = "MASQUE", latencyMs = if (connected) 84L else null, dark = dark)
                        HomeDataUsageCard(today = DayUsage(day = "2026-12-28", rx = 3_800_000_000L, tx = 700_000_000L), limitMode = DailyDataLimitMode.FIVE_GB, limitBytes = 5L*1024*1024*1024, dark = dark)
                        if (connected) {
                            HomeExitTicket(
                                ip = "104.28.246.164",
                                countryLabel = if (english) "Netherlands · NL" else "هلند · NL",
                                warpOn = true,
                                colo = "AMS",
                                leakLabel = if (english) "Protected" else "محافظت‌شده",
                                dark = dark,
                                onCopyIp = {},
                            )
                        }
                    }
                    Box(Modifier.align(Alignment.BottomCenter)) {
                        AetherNavBar(
                            style = NavStyle.ISLAND,
                            tabs = Tab.entries.map { it.icon to it.labelRes },
                            current = 0,
                            connected = connected,
                            onSelect = {},
                        )
                    }
                }
            }
        }
    }

    @Test
    fun homeLightDisconnected() {
        setHome(dark = false, connected = false)
        capture("home-light-disconnected.png")
    }

    @Test
    @Config(sdk = [35], qualifiers = "fa-rIR-w412dp-h2100dp-xxhdpi")
    fun homeRouteUsageTall() {
        setHome(dark = false, connected = true)
        capture("home-route-usage-tall.png")
    }

    @Test
    @Config(sdk = [35], qualifiers = "en-rUS-w412dp-h2100dp-xxhdpi")
    fun homeRouteUsageEnglishDarkTall() {
        setHome(dark = true, connected = true, english = true)
        capture("home-route-usage-en-dark-tall.png")
    }

    @Test
    fun homeDarkConnected() {
        setHome(dark = true, connected = true)
        capture("home-dark.png")
    }

    @Test
    @Config(sdk = [35], qualifiers = "fa-rIR-w320dp-h1024dp-xxhdpi")
    fun homeLightSmallWidth() {
        setHome(dark = false, connected = false)
        capture("home-small.png")
    }

    @Test
    fun homeLightConnected() {
        setHome(dark = false, connected = true)
        capture("home-light-connected.png")
    }

    @Test
    fun homeDarkDisconnected() {
        setHome(dark = true, connected = false)
        capture("home-dark-disconnected.png")
    }

    @Test
    fun homeLightConnecting() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { HomeStack(dark = false, connected = false, state = ConnectionState.CONNECTING) }
        capture("home-light-connecting.png")
    }

    @Test
    fun homeDarkConnecting() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { HomeStack(dark = true, connected = false, state = ConnectionState.CONNECTING) }
        capture("home-dark-connecting.png")
    }

    @Test
    fun homeDarkError() {
        setHome(dark = true, connected = false, state = ConnectionState.ERROR)
        capture("home-dark-error.png")
    }

    // Language purity: the same Home in English must carry no Persian.
    @Test
    @Config(sdk = [35], qualifiers = "en-rUS-w412dp-h1280dp-xxhdpi")
    fun homeEnglishLightDisconnected() {
        setHome(dark = false, connected = false, english = true)
        capture("home-en-light-disconnected.png")
    }

    // Regression: EN "Connection failed" must wrap inside its column,
    // clear of the gauge, and "Connection diagnosis" clear of the power
    // circle, at a narrow phone width.
    @Test
    @Config(sdk = [35], qualifiers = "en-rUS-w360dp-h1280dp-xxhdpi")
    fun homeEnglishLightError() {
        setHome(dark = false, connected = false, state = ConnectionState.ERROR, english = true)
        capture("home-en-light-error.png")
    }

    @Test
    @Config(sdk = [35], qualifiers = "en-rUS-w412dp-h1280dp-xxhdpi")
    fun homeEnglishDarkConnected() {
        setHome(dark = true, connected = true, english = true)
        capture("home-en-dark-connected.png")
    }
    @Test fun tunnelLineWhiteClean() { setTunnelVariant(TunnelLineStyle.WHITE_CLEAN, "A · White clean"); capture("tunnel-line-a-white.png") }
    @Test fun tunnelLineIceBlue() { setTunnelVariant(TunnelLineStyle.ICE_BLUE_THIN, "B · Ice blue thin"); capture("tunnel-line-b-ice.png") }
    @Test fun tunnelLineDashedWhite() { setTunnelVariant(TunnelLineStyle.DASHED_WHITE, "C · Dashed white packets"); capture("tunnel-line-c-dashed.png") }
    @Test fun tunnelLineGoldAmber() { setTunnelVariant(TunnelLineStyle.GOLD_AMBER, "D · Gold amber elegant"); capture("tunnel-line-d-gold.png") }

    private fun setTunnelVariant(style: TunnelLineStyle, label: String) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            AetherTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(label, modifier = Modifier.padding(horizontal = 18.dp))
                        HomeTunnelRouteCard(state = ConnectionState.CONNECTED, originLoc = "IR", exitLoc = "NL", ipLookup = true, methodLabelText = "MASQUE", latencyMs = 84L, dark = true, lineStyle = style)
                    }
                }
            }
        }
    }

}

