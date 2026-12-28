package com.aethergui.app.ui.theme

import android.app.Activity
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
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
        ThemeMode.NOIR -> true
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
        // v1.0.12: ripples are off app-wide. The white/tinted overlay that
        // flashed under a finger read as smudges over the aurora surfaces; the
        // components already answer touches with their own scale, chevron and
        // haptic feedback, so the touch stays answered - just clean.
        //
        // v1.0.25, the user's ask for a real dark/light switch animation: the
        // new palette now ARRIVES - the incoming tree fades up from 55% and
        // settles from 96.5% on a soft spring while the old one dissolves, a
        // deliberate "layer swap" the eye can follow. The animated key now
        // also carries the RESOLVED dark state, so a system light/dark flip
        // (themeMode = SYSTEM) animates exactly the same way; reduced motion
        // keeps the plain near-instant swap.
        // One stable content tree: duplicating AppRoot for a palette
        // crossfade reset tab/scroll state and replayed entrances.
        CompositionLocalProvider(LocalRippleConfiguration provides null) {
            content()
        }
    }
}
