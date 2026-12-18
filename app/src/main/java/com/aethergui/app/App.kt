package com.aethergui.app

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import coil.ImageLoader
import coil.decode.SvgDecoder
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.CrashGuard
import com.aethergui.app.core.LanguageMode
import com.aethergui.app.service.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Application holder: singletons, notification channels and saved language. */
class App : Application(), coil.ImageLoaderFactory {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        // First: capture any unhandled exception so a force-close on the
        // phone leaves a readable stack trace in the Logs tab.
        runCatching { CrashGuard.install(this) }
        ConnectionManager.init(this, appScope)
        // v1.0.20: restore the measured route verdicts (advisor sweeps, TCP
        // reachability) before any screen that badges them renders.
        com.aethergui.app.core.Availability.init(this)
        NotificationHelper.ensureChannels(this)
        // v1.1.0: the widget pack's event pump - every connection state
        // change repaints all five home-screen widgets (and once per process
        // start, which doubles as the cold-boot refresh of stale frames).
        // Nothing else ever wakes them: updatePeriodMillis stays 0.
        appScope.launch {
            ConnectionManager.state.collect {
                runCatching { com.aethergui.app.widget.WidgetKit.pushAll(this@App) }
            }
        }
        // Restore the saved language before any activity renders.
        when (ConnectionManager.settings.settings.value.language) {
            LanguageMode.FA -> AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("fa"))
            LanguageMode.EN -> AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("en"))
            LanguageMode.AR -> AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ar"))
            LanguageMode.SYSTEM -> {}
        }
    }

    /**
     * Shared image loader with the SVG decoder, used for the bundled country
     * flag SVGs in assets/flags.
     */
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components { add(SvgDecoder.Factory()) }
            .build()
}
