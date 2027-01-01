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
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Application holder: singletons, notification channels and saved language. */
class App : Application(), coil.ImageLoaderFactory {

    // v1.1.1, the "Aether keeps stopping with the app closed" fix: the app
    // scope used to carry NO CoroutineExceptionHandler, so ONE uncaught throw
    // in any background coroutine (widget repaint, link watch, health sweep)
    // hit the default handler -> exitProcess(2) -> the system force-close
    // dialog, wherever the user happened to be - launcher included. Now every
    // background failure is RECORDED (files/crash, readable in the Logs tab)
    // and the app keeps running. Fatal main-thread crashes still chain to the
    // platform handler exactly as before.
    val appScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, throwable ->
            runCatching { CrashGuard.record("app-scope", throwable) }
        },
    )

    override fun onCreate() {
        super.onCreate()
        // First: capture any unhandled exception so a force-close on the
        // phone leaves a readable stack trace in the Logs tab.
        runCatching { CrashGuard.install(this) }
        ConnectionManager.init(this, appScope)
        // Stealth launcher identity: reconcile the enabled alias with the
        // stored pick (covers backup restore / settings reset). No-op
        // when they already agree; never touches MainActivity itself.
        runCatching {
            com.aethergui.app.core.StealthLauncher.apply(
                this,
                ConnectionManager.settings.settings.value.launcherDisguise,
            )
        }
        // v1.0.20: restore the measured route verdicts (advisor sweeps, TCP
        // reachability) before any screen that badges them renders.
        com.aethergui.app.core.Availability.init(this)
        NotificationHelper.ensureChannels(this)
        // v1.1.2: the home-screen widget pack is REMOVED at the creator's
        // request - the report was that the app could not even be opened
        // while the widgets were installed, so the whole Glance surface
        // (five widgets, receivers, resources, dependency) is gone.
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
