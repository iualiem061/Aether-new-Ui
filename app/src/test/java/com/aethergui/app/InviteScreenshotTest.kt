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

/** Real renders of the Instagram and Telegram invite pages for approval. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "fa-rIR-w412dp-h915dp-xxhdpi")
class InviteScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Composable
    private fun Invite(dark: Boolean, content: @Composable () -> Unit) {
        AetherTheme(
            themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT,
            dynamicColor = false,
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) { content() }
            }
        }
    }

    private fun capture(name: String) {
        composeRule.mainClock.advanceTimeBy(700)
        composeRule.onRoot().captureRoboImage("src/test/snapshots/$name.png")
    }

    @Test
    fun instagramInviteLight() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            Invite(dark = false) {
                InstagramFollowPage(onFollow = {}, onDismiss = {})
            }
        }
        capture("invite-instagram-light")
    }

    @Test
    fun telegramInviteDark() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            Invite(dark = true) {
                TelegramFollowPage(onJoin = {}, onDismiss = {})
            }
        }
        capture("invite-telegram-dark")
    }
}
