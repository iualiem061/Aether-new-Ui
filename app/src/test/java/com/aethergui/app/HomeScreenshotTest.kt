package com.aethergui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import com.aethergui.app.ui.screens.HomeBottomNav
import com.aethergui.app.ui.screens.HomeCheckpointHeader
import com.aethergui.app.ui.screens.HomeConfigRow
import com.aethergui.app.ui.screens.HomeDetectRow
import com.aethergui.app.ui.screens.HomeHeroCard
import com.aethergui.app.ui.screens.HomeMethodChips
import com.aethergui.app.ui.screens.HomeModeSegmented
import com.aethergui.app.ui.screens.HomePingLocationCard
import com.aethergui.app.ui.screens.HomeSocksRow
import com.aethergui.app.ui.screens.HomeSpeedCards
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "fa-rIR-w412dp-h1024dp-xxhdpi")
class HomeScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val profile = Profile(
        id = "nl",
        name = "هلند · آمستردام",
        method = Method.MASQUE,
        peer = "185.220.101.42",
        exitLoc = "NL",
    )
    private val profiles = listOf(
        profile,
        profile.copy(id = "de", name = "آلمان · فرانکفورت", method = Method.GOOL),
        profile.copy(id = "gb", name = "انگلستان · لندن", method = Method.WG),
    )
    private val history = (1..12).map {
        SpeedSample(rxPerSec = it * 1_083_528.0, txPerSec = it * 332_049.0)
    }

    @Composable
    private fun HomeStack(dark: Boolean, connected: Boolean) {
        MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Box(
                    Modifier.fillMaxSize()
                        .background(if (dark) Color(0xFF050607) else Color(0xFFF7F8FA)),
                ) {
                Column(
                    Modifier.fillMaxSize().padding(top = 12.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HomeCheckpointHeader(dark = dark)
                    HomeHeroCard(
                        state = if (connected) ConnectionState.CONNECTED else ConnectionState.DISCONNECTED,
                        countryCode = "NL",
                        countryLabel = "هلند · آمستردام",
                        endpoint = "185.220.101.42",
                        timerText = if (connected) "00:15:42" else null,
                        phaseText = "",
                        dark = dark,
                        onToggle = {},
                    )
                    if (connected) HomeSocksRow(port = 1819, dark = dark, onCopy = {})
                    if (!connected) {
                        HomeConfigRow(profile = profile, countryCode = "NL", dark = dark, onClick = {})
                        HomeMethodChips(profiles = profiles, active = profile, dark = dark, onPickMethod = {})
                        HomeModeSegmented(mode = TrafficMode.VPN, dark = dark, onPick = {})
                    }
                    HomeSpeedCards(
                        history = if (connected) history else emptyList(),
                        totalRx = if (connected) 448_790_528L else 0L,
                        totalTx = if (connected) 1_288_490_188L else 0L,
                        dark = dark,
                        connected = connected,
                    )
                    HomePingLocationCard(
                        latencyMs = if (connected) 84L else null,
                        locationLabel = "تهران، ایران",
                        locationSubLabel = "Tehran, IR",
                        connected = connected,
                        dark = dark,
                    )
                    if (!connected) HomeDetectRow(dark = dark, onClick = {})
                }
                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp)) { HomeBottomNav(dark = dark) }
                }
            }
        }
    }

    @Test
    fun homeLightDisconnected() {
        composeRule.setContent { HomeStack(dark = false, connected = false) }
        composeRule.onRoot().captureRoboImage("src/test/snapshots/home-light.png")
    }

    @Test
    fun homeDarkConnected() {
        composeRule.setContent { HomeStack(dark = true, connected = true) }
        composeRule.onRoot().captureRoboImage("src/test/snapshots/home-dark.png")
    }
}
