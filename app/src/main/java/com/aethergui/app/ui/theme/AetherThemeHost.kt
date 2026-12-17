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
        // v1.0.23, the user's ask: a light/dark/accent switch now ANIMATES -
        // the whole tree cross-fades (plus a whisper of scale) into its new
        // palette instead of snapping. Reduced motion keeps it a plain swap.
        CompositionLocalProvider(LocalRippleConfiguration provides null) {
            val reduced = com.aethergui.app.ui.motion.rememberReducedMotion()
            androidx.compose.animation.AnimatedContent(
                targetState = Triple(themeMode, accent, dynamicColor) to amoled,
                transitionSpec = {
                    // v1.0.24: a whisper of scale rides the cross-fade - the
                    // new palette not only fades in, it SETTLES from 99% like
                    // a card laid softly on the table. Reduced motion keeps
                    // the plain swap.
                    if (reduced) {
                        androidx.compose.animation.fadeIn(tween(90)) togetherWith
                            androidx.compose.animation.fadeOut(tween(70))
                    } else {
                        (
                            androidx.compose.animation.fadeIn(tween(240)) +
                                androidx.compose.animation.scaleIn(
                                    initialScale = 0.99f,
                                    animationSpec = tween(240),
                                )
                            ) togetherWith androidx.compose.animation.fadeOut(tween(180))
                    }
                },
                label = "themeSwap",
            ) { _ ->
                content()
            }
        }
    }
}
