package com.aethergui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import com.aethergui.app.core.ThemeMode
import com.aethergui.app.ui.theme.AetherTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Real renders of the one combined Instagram + Telegram invite. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "fa-rIR-w412dp-h915dp-xxhdpi")
class InviteScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Composable
    private fun Invite(dark: Boolean) {
        AetherTheme(
            themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT,
            dynamicColor = false,
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    SocialFollowPage(onInstagram = {}, onTelegram = {}, onDismiss = {})
                }
            }
        }
    }

    private fun capture(name: String) {
        composeRule.mainClock.advanceTimeBy(800)
        composeRule.onRoot().captureRoboImage("src/test/snapshots/$name.png")
    }

    @Test
    fun combinedInviteLight() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { Invite(dark = false) }
        capture("invite-combined-light")
    }

    @Test
    fun combinedInviteDark() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { Invite(dark = true) }
        capture("invite-combined-dark")
    }
}
