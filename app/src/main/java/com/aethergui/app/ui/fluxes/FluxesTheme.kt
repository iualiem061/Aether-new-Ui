package com.aethergui.app.ui.fluxes

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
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
    // Every Material role is pinned to the FLUXES palette — no default M3
    // purple containers leaking into the migrated legacy screens.
    val scheme = remember(colors, dark) { (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = blue,
        onPrimary = Color.White,
        primaryContainer = blue.copy(alpha = if (dark) 0.22f else 0.10f),
        onPrimaryContainer = ink,
        inversePrimary = blue,
        secondary = ink,
        onSecondary = bg,
        secondaryContainer = surface2,
        onSecondaryContainer = ink,
        tertiary = target.green,
        onTertiary = Color.White,
        tertiaryContainer = target.green.copy(alpha = if (dark) 0.22f else 0.12f),
        onTertiaryContainer = ink,
        background = bg,
        onBackground = ink,
        surface = surface,
        onSurface = ink,
        surfaceVariant = surface2,
        onSurfaceVariant = muted,
        surfaceTint = Color.Transparent,
        inverseSurface = ink,
        inverseOnSurface = bg,
        error = target.red,
        onError = Color.White,
        errorContainer = target.red.copy(alpha = if (dark) 0.22f else 0.10f),
        onErrorContainer = ink,
        outline = hairline,
        outlineVariant = hairline,
        scrim = Color.Black.copy(alpha = 0.45f),
        surfaceBright = surface,
        surfaceDim = bg,
        surfaceContainerLowest = bg,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surface2,
        surfaceContainerHighest = surface2,
    ) }
    val shapes = remember { Shapes(
        extraSmall = RoundedCornerShape(10.dp),
        small = RoundedCornerShape(14.dp),
        medium = RoundedCornerShape(20.dp),
        large = RoundedCornerShape(26.dp),
        extraLarge = RoundedCornerShape(32.dp),
    ) }
    val vazir = vazirmatn(400)
    val vazirBold = vazirmatn(700)
    val typography = remember(vazir, vazirBold) { Typography(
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
    ) }
    CompositionLocalProvider(LocalFlux provides colors) {
        MaterialTheme(colorScheme = scheme, typography = typography, shapes = shapes, content = content)
    }
}

/** Mono numerals for the huge readouts; Latin display for the wordmark. */
@Composable
fun monoFamily() = jetbrainsMono(600)

@Composable
fun groteskFamily() = spaceGrotesk(700)

/**
 * Interface sounds, synthesized in-code (no bundled samples): a soft sine
 * "tick" for taps/tab switches and a two-note rise/fall for connect and
 * disconnect — the earcons from the approved preview video. The previous
 * implementation leaned on the system click (muted whenever the phone's
 * touch-sound setting was off) and a quiet ToneGenerator, so in practice
 * nothing was audible. Now the in-app toggle is the consent switch; the
 * ringer mode still wins, so silent/vibrate stays silent. Playback rides
 * the notification/sonification stream at a fixed, tasteful gain.
 */
object FluxSounds {

    private const val SAMPLE_RATE = 44_100

    private fun allowed(context: Context, enabled: Boolean): Boolean {
        if (!enabled) return false
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        return audio == null || audio.ringerMode == AudioManager.RINGER_MODE_NORMAL
    }

    fun tap(view: View, enabled: Boolean) {
        if (allowed(view.context, enabled)) play(listOf(1_180.0 to 45), gain = 0.16)
    }

    fun tab(view: View, enabled: Boolean) {
        if (allowed(view.context, enabled)) play(listOf(880.0 to 55, 1_320.0 to 70), gain = 0.15)
    }

    fun connect(context: Context, enabled: Boolean) {
        if (allowed(context, enabled)) play(listOf(660.0 to 90, 990.0 to 140), gain = 0.22)
    }

    fun disconnect(context: Context, enabled: Boolean) {
        if (allowed(context, enabled)) play(listOf(990.0 to 90, 620.0 to 150), gain = 0.20)
    }

    // Buffers are synthesized once and cached; playback runs on a single
    // background thread so a tap never pays synthesis + AudioTrack IPC on
    // the main thread (jank), and tracks are always released — the old
    // code released only from onMarkerReached, leaking a native track
    // whenever write/playback failed before the marker.
    private val executor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "flux-sounds").apply { isDaemon = true }
    }
    private val bufferCache = java.util.concurrent.ConcurrentHashMap<String, ShortArray>()

    private fun bufferFor(notes: List<Pair<Double, Int>>, gain: Double): ShortArray {
        val key = notes.joinToString(",") { "${it.first}:${it.second}" } + "@" + gain
        return bufferCache.getOrPut(key) {
            val frames = SAMPLE_RATE * notes.sumOf { it.second } / 1_000
            val buffer = ShortArray(frames)
            var offset = 0
            for ((freq, ms) in notes) {
                val count = SAMPLE_RATE * ms / 1_000
                for (i in 0 until count) {
                    val t = i.toDouble() / SAMPLE_RATE
                    val envelope = exp(-4.5 * i / count) * (1.0 - exp(-90.0 * t))
                    val sample = sin(2.0 * PI * freq * t) * envelope * gain
                    buffer[offset + i] = (sample * Short.MAX_VALUE).toInt().toShort()
                }
                offset += count
            }
            buffer
        }
    }

    private fun play(notes: List<Pair<Double, Int>>, gain: Double) {
        runCatching {
            executor.execute {
                var track: AudioTrack? = null
                runCatching {
                    val buffer = bufferFor(notes, gain)
                    val totalMs = notes.sumOf { it.second }
                    track = AudioTrack.Builder()
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build(),
                        )
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(SAMPLE_RATE)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build(),
                        )
                        .setBufferSizeInBytes(buffer.size * 2)
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .build()
                    val t = track ?: return@runCatching
                    if (t.state != AudioTrack.STATE_INITIALIZED) return@runCatching
                    if (t.write(buffer, 0, buffer.size) < 0) return@runCatching
                    t.play()
                    // MODE_STATIC plays the whole buffer; wait it out on this
                    // background thread, then release unconditionally.
                    Thread.sleep(totalMs.toLong() + 120L)
                }
                runCatching { track?.stop() }
                runCatching { track?.release() }
            }
        }
    }
}
