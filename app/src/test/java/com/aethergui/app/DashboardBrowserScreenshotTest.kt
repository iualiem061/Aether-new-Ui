package com.aethergui.app

import android.os.Looper
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Real render of the internal-browser chrome (slim tab track, banner
 * card, floating glass dock with address pill, proxy chip and the
 * navigation row) over the pinned dashboard tab, in light Persian
 * and dark English. Robolectric's WebView shadow does not paint the
 * page itself, so this pins the native chrome layout, not dashboard
 * content.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "fa-rIR-w412dp-h915dp-xxhdpi")
class DashboardBrowserScreenshotTest {

    @Test
    fun browserChromeFa() {
        val controller = Robolectric.buildActivity(DashboardActivity::class.java)
            .create().start().resume().visible()
        shadowOf(Looper.getMainLooper()).idle()
        controller.get().window.decorView
            .captureRoboImage("src/test/snapshots/browser-dashboard-fa.png")
        controller.pause().stop().destroy()
    }

    @Test
    @Config(sdk = [35], qualifiers = "en-rUS-w412dp-h915dp-night-xxhdpi")
    fun browserChromeEnDark() {
        val controller = Robolectric.buildActivity(DashboardActivity::class.java)
            .create().start().resume().visible()
        shadowOf(Looper.getMainLooper()).idle()
        controller.get().window.decorView
            .captureRoboImage("src/test/snapshots/browser-dashboard-en-dark.png")
        controller.pause().stop().destroy()
    }
}
