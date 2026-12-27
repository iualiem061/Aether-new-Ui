package com.aethergui.app.core

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * Language purity outside the Activity: AppCompat per-app locales wrap the
 * Activity context (and Android 13+ localizes the whole app), but on older
 * Android the application/service context still resolves strings in the
 * SYSTEM language - so notifications, tile labels and connection errors
 * could mix languages with the UI. [localized] re-wraps any context with
 * the language the user picked in Settings (read straight from prefs so it
 * is always current, even after a runtime language switch). SYSTEM keeps
 * the context untouched.
 */
fun Context.localized(): Context {
    val tag = when (
        runCatching {
            getSharedPreferences("settings", Context.MODE_PRIVATE)
                .getString("language", null)
        }.getOrNull()
    ) {
        "FA" -> "fa"
        "EN" -> "en"
        "AR" -> "ar"
        else -> return this
    }
    val locale = Locale.forLanguageTag(tag)
    if (resources.configuration.locales[0].language == locale.language) return this
    val config = Configuration(resources.configuration)
    config.setLocale(locale)
    config.setLayoutDirection(locale)
    return createConfigurationContext(config)
}
