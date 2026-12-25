package com.aethergui.app.ui.fluxes

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.provider.Settings as AndroidSettings
import android.view.SoundEffectConstants
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.aethergui.app.core.ThemeMode
import com.aethergui.app.ui.theme.jetbrainsMono
import com.aethergui.app.ui.theme.spaceGrotesk
import com.aethergui.app.ui.theme.vazirmatn

/**
 * FLUXES × black/white minimal design tokens (approved boards, light day /
 * dark night). One token set, two palettes; switching animates every token
 * so day/night reads as a crossfade, not a hard swap.
 */
data class FluxColors(
    val dark: Boolean,
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val ink: Color,
    val muted: Color,
    val hairline: Color,
    val blue: Color,
    val green: Color,
    val amber: Color,
    val red: Color,
)

private val LightTokens = FluxColors(
    dark = false,
    bg = Color(0xFFF6F6F4),
    surface = Color(0xFFFFFFFF),
    surface2 = Color(0xFFEEEEEC),
    ink = Color(0xFF111114),
    muted = Color(0xFF6E6E73),
    hairline = Color(0xFFE3E3DF),
    blue = Color(0xFF1463F3),
    green = Color(0xFF1FA855),
    amber = Color(0xFFD98A06),
    red = Color(0xFFE5484D),
)

private val DarkTokens = FluxColors(
    dark = true,
    bg = Color(0xFF0A0A0B),
    surface = Color(0xFF141416),
    surface2 = Color(0xFF1D1D20),
    ink = Color(0xFFF5F5F2),
    muted = Color(0xFF9A9AA0),
    hairline = Color(0xFF27272B),
    blue = Color(0xFF2E7DFF),
    green = Color(0xFF34D399),
    amber = Color(0xFFF5B544),
    red = Color(0xFFFF6B6B),
)

val LocalFlux = staticCompositionLocalOf { LightTokens }

@Composable
fun FluxesTheme(themeMode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val target = if (dark) DarkTokens else LightTokens
    val spec = tween<Color>(durationMillis = 450)
    val bg by animateColorAsState(target.bg, spec, label = "flux-bg")
    val surface by animateColorAsState(target.surface, spec, label = "flux-surface")
    val surface2 by animateColorAsState(target.surface2, spec, label = "flux-surface2")
    val ink by animateColorAsState(target.ink, spec, label = "flux-ink")
    val muted by animateColorAsState(target.muted, spec, label = "flux-muted")
    val hairline by animateColorAsState(target.hairline, spec, label = "flux-hairline")
    val blue by animateColorAsState(target.blue, spec, label = "flux-blue")
    val colors = target.copy(
        bg = bg, surface = surface, surface2 = surface2, ink = ink,
        muted = muted, hairline = hairline, blue = blue,
    )
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        background = bg,
        surface = surface,
        surfaceVariant = surface2,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surface2,
        surfaceContainerHighest = surface2,
        onBackground = ink,
        onSurface = ink,
        onSurfaceVariant = muted,
        primary = blue,
        onPrimary = Color.White,
        outline = hairline,
        outlineVariant = hairline,
        error = target.red,
    )
    val vazir = vazirmatn(400)
    val vazirBold = vazirmatn(700)
    val typography = Typography(
        displayLarge = TextStyle(fontFamily = vazirBold, fontWeight = FontWeight.Bold, fontSize = 44.sp, lineHeight = 52.sp),
        headlineLarge = TextStyle(fontFamily = vazirBold, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 40.sp),
        headlineMedium = TextStyle(fontFamily = vazirBold, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 32.sp),
        titleLarge = TextStyle(fontFamily = vazirBold, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 28.sp),
        titleMedium = TextStyle(fontFamily = vazirBold, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 24.sp),
        bodyLarge = TextStyle(fontFamily = vazir, fontSize = 16.sp, lineHeight = 26.sp),
        bodyMedium = TextStyle(fontFamily = vazir, fontSize = 14.sp, lineHeight = 22.sp),
        bodySmall = TextStyle(fontFamily = vazir, fontSize = 12.5.sp, lineHeight = 20.sp),
        labelLarge = TextStyle(fontFamily = vazirBold, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
        labelMedium = TextStyle(fontFamily = vazir, fontSize = 12.sp),
        labelSmall = TextStyle(fontFamily = vazir, fontSize = 11.sp),
    )
    CompositionLocalProvider(LocalFlux provides colors) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}

/** Mono numerals for the huge readouts; Latin display for the wordmark. */
@Composable
fun monoFamily() = jetbrainsMono(600)

@Composable
fun groteskFamily() = spaceGrotesk(700)

/**
 * Subtle interface sounds: system click for taps, a short two-tone ack/nack
 * for connect/disconnect. Always gated by the in-app toggle, the system
 * touch-sound setting and the ringer mode, so silent stays silent.
 */
object FluxSounds {

    private fun allowed(context: Context, enabled: Boolean): Boolean {
        if (!enabled) return false
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audio != null && audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return false
        val touchSounds = runCatching {
            AndroidSettings.System.getInt(
                context.contentResolver,
                AndroidSettings.System.SOUND_EFFECTS_ENABLED,
                1,
            )
        }.getOrDefault(1)
        return touchSounds != 0
    }

    fun tap(view: View, enabled: Boolean) {
        if (allowed(view.context, enabled)) {
            runCatching { view.playSoundEffect(SoundEffectConstants.CLICK) }
        }
    }

    fun connect(context: Context, enabled: Boolean) = tone(context, enabled, ToneGenerator.TONE_PROP_ACK)

    fun disconnect(context: Context, enabled: Boolean) = tone(context, enabled, ToneGenerator.TONE_PROP_NACK)

    private fun tone(context: Context, enabled: Boolean, toneType: Int) {
        if (!allowed(context, enabled)) return
        runCatching {
            val generator = ToneGenerator(AudioManager.STREAM_MUSIC, 35)
            generator.startTone(toneType, 140)
            Handler(Looper.getMainLooper()).postDelayed({ runCatching { generator.release() } }, 220)
        }
    }
}
