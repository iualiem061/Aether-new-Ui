package com.aethergui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.NavStyle
import com.aethergui.app.core.ThemeMode
import com.aethergui.app.ui.Tab
import com.aethergui.app.ui.components.AetherNavBar
import com.aethergui.app.ui.screens.HomeHeroCard
import com.aethergui.app.ui.theme.AetherTheme
import com.aethergui.app.ui.theme.auroraBackdrop
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * TEMPORARY (reverted after capture): records real Compose animation frames
 * of the actual v1.2.4 components for a 120 fps video. The test clock is
 * advanced in an 8/8/9 ms pattern (25 ms per 3 frames = 8.333 ms average =
 * exactly 120 fps sampling). 360 frames = 3.0 s. The selected nav tab
 * changes at t=0.5 s, 1.5 s and 2.5 s so the liquid island animation runs;
 * the hero card sits in CONNECTING so its real pulse animation runs too.
 * Frames land flat in src/test/snapshots/ because the screenshot workflow
 * artifact glob is snapshots/*.png (a subfolder would not be uploaded).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "fa-rIR-w360dp-h640dp-xhdpi")
class AnimationFramesTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun captureAnimationFrames() {
        var selected by mutableIntStateOf(0)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            AetherTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Box(
                        Modifier.fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                            .auroraBackdrop(animated = true),
                    ) {
                        Column(
                            Modifier.fillMaxSize().padding(top = 12.dp, bottom = 96.dp),
                        ) {
                            HomeHeroCard(
                                state = ConnectionState.CONNECTING,
                                phaseText = "برقراری تونل",
                                dark = true,
                                onToggle = {},
                                onOpenAdvisor = {},
                            )
                            Spacer(Modifier.height(12.dp))
                        }
                        Box(Modifier.align(Alignment.BottomCenter)) {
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
        // Let entrance animations settle; infinite pulses keep running.
        composeRule.mainClock.advanceTimeBy(900)

        val steps = longArrayOf(8L, 8L, 9L) // avg 8.333 ms = 120 fps
        val totalFrames = 360 // 3.0 s
        composeRule.onRoot().captureRoboImage("src/test/snapshots/anim-frame_0000.png")
        for (frame in 1 until totalFrames) {
            when (frame) {
                60 -> selected = 1   // t = 0.5 s
                180 -> selected = 3  // t = 1.5 s
                300 -> selected = 0  // t = 2.5 s
            }
            composeRule.mainClock.advanceTimeBy(steps[(frame - 1) % 3])
            composeRule.onRoot().captureRoboImage(
                "src/test/snapshots/anim-frame_%04d.png".format(frame),
            )
        }
    }
}
