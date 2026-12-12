package com.aethergui.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.core.view.WindowCompat
import com.aethergui.app.core.Accent
import com.aethergui.app.core.ThemeMode

/**
 * Applies the Aether theme and keeps the system bars' icon appearance in sync
 * with the active light/dark mode.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AetherThemeHost(
    themeMode: ThemeMode,
    accent: Accent,
    dynamicColor: Boolean,
    amoled: Boolean,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        LaunchedEffect(dark) {
            val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }
    AetherTheme(
        themeMode = themeMode,
        accent = accent,
        dynamicColor = dynamicColor,
        amoledBlack = amoled,
    ) {
        content()
    }
}
