@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.aethergui.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalTonalElevationEnabled
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aethergui.app.R
import com.aethergui.app.core.Accent
import com.aethergui.app.core.Method
import com.aethergui.app.core.ThemeMode

/**
 * The Expressive Kit theme adapted for Aether GUI:
 *  - MaterialExpressiveTheme with the expressive motion scheme
 *  - Vazirmatn variable font for Persian and Latin alike
 *  - brand palettes following the seed-palettes rules (dark surfaces carry the
 *    brand hue, never neutral grey; AMOLED true-black variant included)
 */

/** Vazirmatn variable font pinned to one weight per TextStyle. */
private val weightCache = HashMap<Int, FontFamily>()

fun vazirmatn(weight: Int): FontFamily = weightCache.getOrPut(weight) {
    FontFamily(
        Font(
            resId = R.font.vazirmatn,
            weight = FontWeight(weight.coerceIn(100, 900)),
            variationSettings = FontVariation.Settings(
                FontVariation.weight(weight.coerceIn(100, 900)),
            ),
        ),
    )
}

/**
 * Latin display face for hero numerals (Space Grotesk, wght 300-700). Persian
 * digits and words fall through to Vazirmatn, which Compose resolves glyph by
 * glyph — the family list behaves like a CSS font stack.
 */
private val groteskCache = HashMap<Int, FontFamily>()

fun spaceGrotesk(weight: Int): FontFamily = groteskCache.getOrPut(weight) {
    val w = weight.coerceIn(300, 700)
    FontFamily(
        Font(
            resId = R.font.space_grotesk,
            weight = FontWeight(w),
            variationSettings = FontVariation.Settings(FontVariation.weight(w)),
        ),
        Font(
            resId = R.font.vazirmatn,
            weight = FontWeight(w),
            variationSettings = FontVariation.Settings(FontVariation.weight(w)),
        ),
    )
}

/**
 * Data face: tabular mono for Latin output (JetBrains Mono, wght 100-800)
 * with Vazirmatn for Persian words inside mixed log lines.
 */
private val monoCache = HashMap<Int, FontFamily>()

fun jetbrainsMono(weight: Int): FontFamily = monoCache.getOrPut(weight) {
    val w = weight.coerceIn(100, 800)
    FontFamily(
        Font(
            resId = R.font.jetbrains_mono,
            weight = FontWeight(w),
            variationSettings = FontVariation.Settings(FontVariation.weight(w)),
        ),
        Font(
            resId = R.font.vazirmatn,
            weight = FontWeight(w),
            variationSettings = FontVariation.Settings(FontVariation.weight(w)),
        ),
    )
}

private fun expressiveTypography(): Typography {
    fun sans(size: Float): FontFamily = vazirmatn(weightFor(size))
    return Typography(
        displayLarge = TextStyle(fontFamily = sans(57f), fontSize = 57.sp, lineHeight = 64.sp, fontWeight = FontWeight(600), letterSpacing = 0.sp),
        displayMedium = TextStyle(fontFamily = sans(45f), fontSize = 45.sp, lineHeight = 52.sp, fontWeight = FontWeight(600), letterSpacing = 0.sp),
        displaySmall = TextStyle(fontFamily = sans(36f), fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight(600), letterSpacing = 0.sp),
        headlineLarge = TextStyle(fontFamily = sans(32f), fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight(700), letterSpacing = 0.sp),
        headlineMedium = TextStyle(fontFamily = sans(28f), fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight(600), letterSpacing = 0.sp),
        headlineSmall = TextStyle(fontFamily = sans(24f), fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight(600), letterSpacing = 0.sp),
        titleLarge = TextStyle(fontFamily = sans(22f), fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight(600), letterSpacing = 0.sp),
        titleMedium = TextStyle(fontFamily = sans(16f), fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight(600), letterSpacing = 0.sp),
        titleSmall = TextStyle(fontFamily = sans(14f), fontSize = 14.sp, lineHeight = 21.sp, fontWeight = FontWeight(600), letterSpacing = 0.sp),
        bodyLarge = TextStyle(fontFamily = sans(16f), fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight(400), letterSpacing = 0.sp),
        bodyMedium = TextStyle(fontFamily = sans(14f), fontSize = 14.sp, lineHeight = 21.5.sp, fontWeight = FontWeight(400), letterSpacing = 0.sp),
        bodySmall = TextStyle(fontFamily = sans(12f), fontSize = 12.sp, lineHeight = 17.5.sp, fontWeight = FontWeight(400), letterSpacing = 0.sp),
        labelLarge = TextStyle(fontFamily = sans(14f), fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight(600), letterSpacing = 0.sp),
        labelMedium = TextStyle(fontFamily = sans(12f), fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight(600), letterSpacing = 0.sp),
        labelSmall = TextStyle(fontFamily = sans(11f), fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight(600), letterSpacing = 0.sp),
        displayLargeEmphasized = TextStyle(fontFamily = sans(57f), fontSize = 57.sp, lineHeight = 64.sp, fontWeight = FontWeight(700), letterSpacing = 0.sp),
        displayMediumEmphasized = TextStyle(fontFamily = sans(45f), fontSize = 45.sp, lineHeight = 52.sp, fontWeight = FontWeight(700), letterSpacing = 0.sp),
        displaySmallEmphasized = TextStyle(fontFamily = sans(36f), fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight(700), letterSpacing = 0.sp),
        headlineLargeEmphasized = TextStyle(fontFamily = sans(32f), fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight(800), letterSpacing = 0.sp),
        headlineMediumEmphasized = TextStyle(fontFamily = sans(28f), fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight(700), letterSpacing = 0.sp),
        headlineSmallEmphasized = TextStyle(fontFamily = sans(24f), fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight(700), letterSpacing = 0.sp),
        titleLargeEmphasized = TextStyle(fontFamily = sans(22f), fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight(700), letterSpacing = 0.sp),
        titleMediumEmphasized = TextStyle(fontFamily = sans(16f), fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight(700), letterSpacing = 0.sp),
        titleSmallEmphasized = TextStyle(fontFamily = sans(14f), fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight(700), letterSpacing = 0.sp),
        bodyLargeEmphasized = TextStyle(fontFamily = sans(16f), fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight(500), letterSpacing = 0.sp),
        bodyMediumEmphasized = TextStyle(fontFamily = sans(14f), fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight(500), letterSpacing = 0.sp),
        bodySmallEmphasized = TextStyle(fontFamily = sans(12f), fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight(500), letterSpacing = 0.sp),
        labelLargeEmphasized = TextStyle(fontFamily = sans(14f), fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight(700), letterSpacing = 0.sp),
        labelMediumEmphasized = TextStyle(fontFamily = sans(12f), fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight(700), letterSpacing = 0.sp),
        labelSmallEmphasized = TextStyle(fontFamily = sans(11f), fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight(700), letterSpacing = 0.sp),
    )
}

private fun weightFor(size: Float): Int = when {
    size >= 28f -> 700
    size >= 16f -> 600
    else -> 400
}

/** Styles beyond the Material scale: hero numerals and mono data labels. */
object AetherTextStyles {
    val numeralLarge = TextStyle(fontFamily = spaceGrotesk(700), fontSize = 56.sp, lineHeight = 60.sp, fontWeight = FontWeight(700), letterSpacing = 0.sp)
    val numeralMedium = TextStyle(fontFamily = spaceGrotesk(700), fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight(700), letterSpacing = 0.sp)
    val numeralSmall = TextStyle(fontFamily = spaceGrotesk(700), fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight(700), letterSpacing = 0.sp)
    val eyebrow = TextStyle(fontFamily = jetbrainsMono(500), fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight(500), letterSpacing = 0.sp)
    val dataMedium = TextStyle(fontFamily = jetbrainsMono(500), fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight(500), letterSpacing = 0.sp)
    val dataSmall = TextStyle(fontFamily = jetbrainsMono(500), fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight(500), letterSpacing = 0.sp)

    // v1.0.15: the strict-LTR variants, for values that are guaranteed Latin
    // (IP addresses, host:port endpoints, package ids, core command lines).
    // They read LEFT-TO-RIGHT and hug the LEFT edge even inside the Persian
    // layout - the standard treatment for technical data in an RTL app -
    // while the base data styles stay neutral so localized words in them
    // keep their own natural alignment.
    val ltrDataMedium = dataMedium.copy(
        textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
        textAlign = androidx.compose.ui.text.style.TextAlign.Left,
    )
    val ltrDataSmall = dataSmall.copy(
        textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
        textAlign = androidx.compose.ui.text.style.TextAlign.Left,
    )
}

/** Roles Material 3 has no slot for: the loud highlight fill and success colours. */
@Immutable
data class ExtendedColors(
    val highlight: Color,
    val onHighlight: Color,
    val positive: Color,
    val positiveContainer: Color,
    val onPositiveContainer: Color,
)

/**
 * v1.0.21: the method avatar's brand seat (bg / foreground). The map follows
 * the spec's colour families - VLESS navy, Trojan plum, MASQUE teal, VMess
 * violet, gool moss - and the rest of the methods continue the same hue
 * language. Composable code reads it through [methodSeat] and only on the
 * dark theme; the light theme keeps Material's container pair.
 */
@Immutable
data class MethodSeatColors(val bg: Color, val fg: Color)

private val DarkMethodSeats = mapOf(
    Method.MASQUE to MethodSeatColors(Color(0xFF0B6BFF), Color(0xFFFFFFFF)),
    Method.WG to MethodSeatColors(Color(0xFF0FA3A3), Color(0xFFFFFFFF)),
    Method.GOOL to MethodSeatColors(Color(0xFF1E9E6A), Color(0xFFFFFFFF)),
    Method.GOOL_CLASSIC to MethodSeatColors(Color(0xFF5B8C2A), Color(0xFFFFFFFF)),
    Method.MIM to MethodSeatColors(Color(0xFFD97706), Color(0xFFFFFFFF)),
    Method.TOR to MethodSeatColors(Color(0xFF6D28D9), Color(0xFFFFFFFF)),
    Method.PSIPHON to MethodSeatColors(Color(0xFF9333EA), Color(0xFFFFFFFF)),
    Method.PSIPHON_ONLY to MethodSeatColors(Color(0xFFC026D3), Color(0xFFFFFFFF)),
    Method.VLESS to MethodSeatColors(Color(0xFF2563EB), Color(0xFFFFFFFF)),
    Method.TROJAN to MethodSeatColors(Color(0xFFDB2777), Color(0xFFFFFFFF)),
    Method.VMESS to MethodSeatColors(Color(0xFF7C3AED), Color(0xFFFFFFFF)),
    // v1.0.22: the two new Xray protocols keep the same hue language -
    // Shadowsocks in a deep sky-slate, Hysteria2 in the teal-green family.
    Method.SS to MethodSeatColors(Color(0xFF0284C7), Color(0xFFFFFFFF)),
    Method.HYSTERIA2 to MethodSeatColors(Color(0xFF0D9488), Color(0xFFFFFFFF)),
)

/** The seat pair for [method]; falls back to the MASQUE teal family. */
fun methodSeat(method: Method): MethodSeatColors =
    DarkMethodSeats[method] ?: DarkMethodSeats.getValue(Method.MASQUE)

private val LightExtended = ExtendedColors(
    highlight = Color(0xFFFC9500),
    onHighlight = Color(0xFF2B1700),
    positive = Color(0xFF1B6D3B),
    positiveContainer = Color(0xFFC3EFCF),
    onPositiveContainer = Color(0xFF00210C),
)

private val DarkExtended = ExtendedColors(
    highlight = Color(0xFFFFB84D),
    onHighlight = Color(0xFF2B1700),
    positive = Color(0xFF7FD9A3),
    positiveContainer = Color(0xFF0F4A28),
    onPositiveContainer = Color(0xFFC3EFCF),
)

val LocalExtendedColors = staticCompositionLocalOf { LightExtended }
val LocalNoir = staticCompositionLocalOf { false }

object Aether {
    val extended: ExtendedColors
        @Composable get() = LocalExtendedColors.current
}

/** True-black variant of a dark scheme for OLED screens. */
private fun ColorScheme.toAmoledBlack(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = lerp(surfaceContainerLow, Color.Black, 0.6f),
    surfaceContainer = lerp(surfaceContainer, Color.Black, 0.35f),
    scrim = Color.Black,
)

/**
 * v1.1.0: one colour, hue-stripped to pure neutral grey, HSL lightness kept.
 * The reference maths: in HSL a grey of value V has lightness V, so mapping
 * any tinted colour to the grey of ITS OWN lightness is a lossless
 * desaturation - the depth ladder of a palette survives untouched, only
 * the hue family goes. Used by [toNeutralDarkSurfaces].
 */
private fun Color.toNeutralGrey(): Color {
    val max = maxOf(red, green, blue)
    val min = minOf(red, green, blue)
    val l = ((max + min) / 2f).coerceIn(0f, 1f)
    val v = (l * 255f).toInt().coerceIn(0, 255)
    return Color(v, v, v, (alpha * 255f).toInt().coerceIn(0, 255))
}

/**
 * v1.1.0, the user's "standard black, not blue-tinted" dark mode: every
 * SURFACE and NEUTRAL role of a dark scheme loses its hue (chroma -> 0) at
 * the same lightness, whatever its source - the 17 fixed palettes AND the
 * Material You dynamic scheme. The accents (primary/secondary/tertiary and
 * their containers) pass through untouched, so the connect button, the
 * gauges and the chips keep their colour; only the room the app lives in
 * turns into the standard neutral black the user asked for. AMOLED lands
 * on top of the result, as before.
 */
private fun ColorScheme.toNeutralDarkSurfaces(): ColorScheme = copy(
    // Mostly black, user-friendly (user 2026-12-28: less blue, more black):
    // near-black neutral page/cards, only a whisper of blue in hairlines.
    background = Color(0xFF030405),
    surface = Color(0xFF07090B),
    surfaceDim = Color(0xFF020304),
    surfaceBright = Color(0xFF171B20),
    surfaceContainerLowest = Color(0xFF020304),
    surfaceContainerLow = Color(0xFF0A0C0F),
    surfaceContainer = Color(0xFF0E1116),
    surfaceContainerHigh = Color(0xFF14181E),
    surfaceContainerHighest = Color(0xFF1A1F26),
    surfaceVariant = Color(0xFF14181E),
    surfaceTint = Color(0xFF0A0E14),
    onSurface = Color(0xFFFFFFFF),
    onBackground = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFFA9B0B8),
    outline = Color(0xFF39424D),
    outlineVariant = Color(0xFF20262E),
    inverseSurface = Color(0xFFF5F5F5),
    inverseOnSurface = Color(0xFF0A0C0F),
    primaryContainer = Color(0xFF14273F),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFF14181E),
    onSecondaryContainer = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF14181E),
    onTertiaryContainer = Color(0xFFFFFFFF),
    scrim = Color(0xFF010202),
)


/** Noir: deep black, soft grey cards, white accent, no blue. */
private val NoirScheme = darkColorScheme(
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF262626),
    onPrimaryContainer = Color(0xFFFFFFFF),
    inversePrimary = Color(0xFF404040),
    secondary = Color(0xFFD4D4D4),
    onSecondary = Color(0xFF171717),
    secondaryContainer = Color(0xFF1F1F1F),
    onSecondaryContainer = Color(0xFFE5E5E5),
    tertiary = Color(0xFFA3A3A3),
    onTertiary = Color(0xFF171717),
    tertiaryContainer = Color(0xFF1A1A1A),
    onTertiaryContainer = Color(0xFFD4D4D4),
    surface = Color(0xFF0A0A0A),
    onSurface = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFFA3A3A3),
    surfaceVariant = Color(0xFF1C1C1C),
    surfaceTint = Color(0xFF262626),
    inverseSurface = Color(0xFFF5F5F5),
    inverseOnSurface = Color(0xFF171717),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF525252),
    outlineVariant = Color(0xFF262626),
    surfaceDim = Color(0xFF000000),
    surfaceBright = Color(0xFF262626),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF111111),
    surfaceContainer = Color(0xFF161616),
    surfaceContainerHigh = Color(0xFF1C1C1C),
    surfaceContainerHighest = Color(0xFF242424),
    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    scrim = Color(0xFF000000),
)

private val ExpressiveShapes = Shapes(
    // 20dp: text fields, chips and small menus share the premium
    // rounded language instead of the stock near-square corners.
    extraSmall = RoundedCornerShape(20.dp),
    small = RoundedCornerShape(20.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    largeIncreased = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(28.dp),
    extraLargeIncreased = RoundedCornerShape(32.dp),
    extraExtraLarge = RoundedCornerShape(48.dp),
)

/** The palette pair (light, dark) behind [accent] - shared with the widget pack. */
fun schemes(accent: Accent): Pair<ColorScheme, ColorScheme> = when (accent) {
    Accent.AETHER -> AetherSchemes
    Accent.OCEAN -> OceanSchemes
    Accent.FOREST -> ForestSchemes
    Accent.SUNSET -> SunsetSchemes
    Accent.ROSE -> RoseSchemes
    Accent.VIOLET -> VioletSchemes
    Accent.GOLD -> GoldSchemes
    Accent.CYAN -> CyanSchemes
    // v1.0.22: the six new ready-made combinations.
    Accent.CHERRY -> CherrySchemes
    Accent.MINT -> MintSchemes
    Accent.SAPPHIRE -> SapphireSchemes
    Accent.LAVENDER -> LavenderSchemes
    Accent.TANGERINE -> TangerineSchemes
    Accent.ONYX -> OnyxSchemes
    // v1.0.26: the ZedSecure-ported palette (its BrandDark/BrandLight
    // pairs, mapped onto Material roles).
    Accent.ZED -> ZedSchemes
}

// v1.1.2: widgetColorProviders was removed together with the widget pack
// (the creator asked for the widgets to go after the open-crash report).

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AetherTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    accent: Accent = Accent.AETHER,
    dynamicColor: Boolean = true,
    amoledBlack: Boolean = false,
    motionScheme: MotionScheme = MotionScheme.expressive(),
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.NOIR -> true
    }
    val context = LocalContext.current
    val base = when {
        themeMode == ThemeMode.NOIR -> NoirScheme
        dynamicColor && android.os.Build.VERSION.SDK_INT >= 31 ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        else -> if (darkTheme) schemes(accent).second else schemes(accent).first
    }
    val amoled = darkTheme && amoledBlack
    // Solid surfaces: the original Aether language. The Aurora backdrop is a
    // drawn glow BEHIND the layout, so containers stay opaque and legible.
    // v1.1.0: every dark path - fixed palette AND Material You - passes
    // through toNeutralDarkSurfaces() first, so dark mode is the standard
    // neutral black the user asked for, never blue-tinted. AMOLED keeps its
    // true-black surfaces (battery, pure black) on top of the result.
    val colorScheme = remember(base, amoled, themeMode) {
        val dark = when {
            themeMode == ThemeMode.NOIR -> base
            darkTheme -> base.toNeutralDarkSurfaces()
            else -> base
        }
        if (amoled) dark.toAmoledBlack() else dark
    }
    CompositionLocalProvider(
        LocalExtendedColors provides if (darkTheme) DarkExtended else LightExtended,
        LocalNoir provides (themeMode == ThemeMode.NOIR),
        // Tonal elevation would paint grey back over a true-black page.
        LocalTonalElevationEnabled provides !amoled,
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = motionScheme,
            shapes = ExpressiveShapes,
            typography = expressiveTypography(),
        ) {
            // v1.0.26: the scheme-matched Liquid Glass tones under every
            // glassChrome/glassModule surface (nav island, status pill).
            ProvideGlassTones {
                content()
            }
        }
    }
}

// ---------------------------------------------------------------------------------------
// Palettes. Light surface = cool paper tinted by the accent; dark surface = the brand's
// own near-black hue (navy for Aether, deep teal for Ocean and so on).
// ---------------------------------------------------------------------------------------

private val AetherSchemes = Pair(
    lightColorScheme(
        primary = Color(0xFF0B6BFF),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFDCEBFF),
        onPrimaryContainer = Color(0xFF0B2A4A),
        inversePrimary = Color(0xFF8FC1FF),
        secondary = Color(0xFF0B6BFF),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFDCEBFF),
        onSecondaryContainer = Color(0xFF0B2A4A),
        tertiary = Color(0xFF7A4E8F),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFF3DAFF),
        onTertiaryContainer = Color(0xFF2F0A44),
        surface = Color(0xFFF7F8FA),
        onSurface = Color(0xFF0B0D10),
        onSurfaceVariant = Color(0xFF5B6472),
        inverseSurface = Color(0xFF2F3040),
        inverseOnSurface = Color(0xFFF1F0FA),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF9AA3AF),
        outlineVariant = Color(0xFFE4E9F1),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFFFFFF),
        surfaceContainer = Color(0xFFEEF1F5),
        surfaceContainerHigh = Color(0xFFE7ECF2),
        surfaceContainerHighest = Color(0xFFDFE6EF),
        background = Color(0xFFF7F8FA),
        onBackground = Color(0xFF0B0D10),
        scrim = Color(0x66140C2B),
    ),
    darkColorScheme(
        primary = Color(0xFF4DA3FF),
        onPrimary = Color(0xFF04182E),
        primaryContainer = Color(0xFF123A6B),
        onPrimaryContainer = Color(0xFFDCEBFF),
        inversePrimary = Color(0xFF0B6BFF),
        secondary = Color(0xFF8FC1FF),
        onSecondary = Color(0xFF003735),
        secondaryContainer = Color(0xFF123A6B),
        onSecondaryContainer = Color(0xFFDCEBFF),
        tertiary = Color(0xFFE3B6FB),
        onTertiary = Color(0xFF46205A),
        tertiaryContainer = Color(0xFF5B3A6C),
        onTertiaryContainer = Color(0xFFF3DAFF),
        // v1.1.0: the surfaces are the standard neutral black the user asked
        // for (hue = 0, same lightness ladder), no blue tint left anywhere;
        // the accents above stay exactly as they were.
        surface = Color(0xFF050607),
        onSurface = Color(0xFFF5F7FA),
        onSurfaceVariant = Color(0xFF9AA3AF),
        inverseSurface = Color(0xFFE7E7E9),
        inverseOnSurface = Color(0xFF3A3A3E),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF8B8B92),
        outlineVariant = Color(0xFF262B34),
        surfaceContainerLowest = Color(0xFF050607),
        surfaceContainerLow = Color(0xFF101318),
        surfaceContainer = Color(0xFF14171C),
        surfaceContainerHigh = Color(0xFF1B2027),
        surfaceContainerHighest = Color(0xFF232A33),
        background = Color(0xFF050607),
        onBackground = Color(0xFFF5F7FA),
        scrim = Color(0x8F000000),
    ),
)

private val OceanSchemes = Pair(
    lightColorScheme(
        primary = Color(0xFF00696B),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFF9CF0F1),
        onPrimaryContainer = Color(0xFF002021),
        inversePrimary = Color(0xFF4FD8DB),
        secondary = Color(0xFF3B54C4),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFDDE1FF),
        onSecondaryContainer = Color(0xFF00105C),
        tertiary = Color(0xFF7A4E8F),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFF3DAFF),
        onTertiaryContainer = Color(0xFF2F0A44),
        surface = Color(0xFFF9FCFC),
        onSurface = Color(0xFF161D1E),
        onSurfaceVariant = Color(0xFF3F494A),
        inverseSurface = Color(0xFF2B3233),
        inverseOnSurface = Color(0xFFECF2F2),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF6F797A),
        outlineVariant = Color(0xFFBEC8C9),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF3F7F7),
        surfaceContainer = Color(0xFFEDF2F2),
        surfaceContainerHigh = Color(0xFFE8ECEC),
        surfaceContainerHighest = Color(0xFFE2E7E7),
        background = Color(0xFFF9FCFC),
        onBackground = Color(0xFF161D1E),
        scrim = Color(0x660E1A1B),
    ),
    darkColorScheme(
        primary = Color(0xFF4FD8DB),
        onPrimary = Color(0xFF003738),
        primaryContainer = Color(0xFF00504F),
        onPrimaryContainer = Color(0xFF9CF0F1),
        inversePrimary = Color(0xFF00696B),
        secondary = Color(0xFFB7C4FF),
        onSecondary = Color(0xFF00218C),
        secondaryContainer = Color(0xFF2139A9),
        onSecondaryContainer = Color(0xFFDDE1FF),
        tertiary = Color(0xFFE3B6FB),
        onTertiary = Color(0xFF46205A),
        tertiaryContainer = Color(0xFF5B3A6C),
        onTertiaryContainer = Color(0xFFF3DAFF),
        surface = Color(0xFF0E1415),
        onSurface = Color(0xFFDDE4E4),
        onSurfaceVariant = Color(0xFFBEC8C9),
        inverseSurface = Color(0xFFDDE4E4),
        inverseOnSurface = Color(0xFF2B3233),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF899293),
        outlineVariant = Color(0xFF3F494A),
        surfaceContainerLowest = Color(0xFF090F10),
        surfaceContainerLow = Color(0xFF161C1D),
        surfaceContainer = Color(0xFF1A2021),
        surfaceContainerHigh = Color(0xFF242A2B),
        surfaceContainerHighest = Color(0xFF2F3536),
        background = Color(0xFF0E1415),
        onBackground = Color(0xFFDDE4E4),
        scrim = Color(0x8F000000),
    ),
)

private val ForestSchemes = Pair(
    lightColorScheme(
        primary = Color(0xFF1B6B4A),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFA8F5C6),
        onPrimaryContainer = Color(0xFF00210F),
        inversePrimary = Color(0xFF7FD9A3),
        secondary = Color(0xFF2C6765),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFBDEEEA),
        onSecondaryContainer = Color(0xFF00201F),
        tertiary = Color(0xFF7A4E8F),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFF3DAFF),
        onTertiaryContainer = Color(0xFF2F0A44),
        surface = Color(0xFFF6FBF4),
        onSurface = Color(0xFF171D17),
        onSurfaceVariant = Color(0xFF414942),
        inverseSurface = Color(0xFF2C322C),
        inverseOnSurface = Color(0xFFECF2EA),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF717970),
        outlineVariant = Color(0xFFC0C9BE),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF0F6EE),
        surfaceContainer = Color(0xFFEAF0E8),
        surfaceContainerHigh = Color(0xFFE4EAE2),
        surfaceContainerHighest = Color(0xFFDFE5DC),
        background = Color(0xFFF6FBF4),
        onBackground = Color(0xFF171D17),
        scrim = Color(0x660F1A0F),
    ),
    darkColorScheme(
        primary = Color(0xFF7FD9A3),
        onPrimary = Color(0xFF00391F),
        primaryContainer = Color(0xFF00522E),
        onPrimaryContainer = Color(0xFFA8F5C6),
        inversePrimary = Color(0xFF1B6B4A),
        secondary = Color(0xFF97D1CE),
        onSecondary = Color(0xFF003735),
        secondaryContainer = Color(0xFF1D4E4C),
        onSecondaryContainer = Color(0xFFBDEEEA),
        tertiary = Color(0xFFE3B6FB),
        onTertiary = Color(0xFF46205A),
        tertiaryContainer = Color(0xFF5B3A6C),
        onTertiaryContainer = Color(0xFFF3DAFF),
        surface = Color(0xFF0F1511),
        onSurface = Color(0xFFDFE4DC),
        onSurfaceVariant = Color(0xFFC0C9BE),
        inverseSurface = Color(0xFFDFE4DC),
        inverseOnSurface = Color(0xFF2C322C),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF8B9389),
        outlineVariant = Color(0xFF414942),
        surfaceContainerLowest = Color(0xFF0A0F0C),
        surfaceContainerLow = Color(0xFF171D18),
        surfaceContainer = Color(0xFF1B211C),
        surfaceContainerHigh = Color(0xFF252B26),
        surfaceContainerHighest = Color(0xFF303631),
        background = Color(0xFF0F1511),
        onBackground = Color(0xFFDFE4DC),
        scrim = Color(0x8F000000),
    ),
)

private val SunsetSchemes = Pair(
    lightColorScheme(
        primary = Color(0xFF8A5000),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFDCC2),
        onPrimaryContainer = Color(0xFF2C1600),
        inversePrimary = Color(0xFFFFB94F),
        secondary = Color(0xFF2C3A8F),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFDEE1FF),
        onSecondaryContainer = Color(0xFF000F58),
        tertiary = Color(0xFF7A4E8F),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFF3DAFF),
        onTertiaryContainer = Color(0xFF2F0A44),
        surface = Color(0xFFFCF7F2),
        onSurface = Color(0xFF1C1A17),
        onSurfaceVariant = Color(0xFF4D4539),
        inverseSurface = Color(0xFF322F2B),
        inverseOnSurface = Color(0xFFF4EFE8),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF7F7568),
        outlineVariant = Color(0xFFD1C4B4),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF7F1EA),
        surfaceContainer = Color(0xFFF1EBE4),
        surfaceContainerHigh = Color(0xFFECE6DE),
        surfaceContainerHighest = Color(0xFFE6E0D8),
        background = Color(0xFFFCF7F2),
        onBackground = Color(0xFF1C1A17),
        scrim = Color(0x66201508),
    ),
    darkColorScheme(
        primary = Color(0xFFFFB94F),
        onPrimary = Color(0xFF4A2800),
        primaryContainer = Color(0xFF6B3D00),
        onPrimaryContainer = Color(0xFFFFDCC2),
        inversePrimary = Color(0xFF8A5000),
        secondary = Color(0xFF8490E4),
        onSecondary = Color(0xFF000E56),
        secondaryContainer = Color(0xFF2C3A8F),
        onSecondaryContainer = Color(0xFFDEE1FF),
        tertiary = Color(0xFFE3B6FB),
        onTertiary = Color(0xFF46205A),
        tertiaryContainer = Color(0xFF5B3A6C),
        onTertiaryContainer = Color(0xFFF3DAFF),
        surface = Color(0xFF171310),
        onSurface = Color(0xFFEDE0D4),
        onSurfaceVariant = Color(0xFFD1C4B4),
        inverseSurface = Color(0xFFEDE0D4),
        inverseOnSurface = Color(0xFF322F2B),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF9A8E7F),
        outlineVariant = Color(0xFF4D4539),
        surfaceContainerLowest = Color(0xFF120E0B),
        surfaceContainerLow = Color(0xFF1F1B17),
        surfaceContainer = Color(0xFF231F1B),
        surfaceContainerHigh = Color(0xFF2E2A25),
        surfaceContainerHighest = Color(0xFF393430),
        background = Color(0xFF171310),
        onBackground = Color(0xFFEDE0D4),
        scrim = Color(0x8F000000),
    ),
)

private val RoseSchemes = Pair(
    lightColorScheme(
        primary = Color(0xFFAF295A),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFD9E1),
        onPrimaryContainer = Color(0xFF3E001B),
        inversePrimary = Color(0xFFFFB1C3),
        secondary = Color(0xFF2C6765),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFBDEEEA),
        onSecondaryContainer = Color(0xFF00201F),
        tertiary = Color(0xFF7A4E8F),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFF3DAFF),
        onTertiaryContainer = Color(0xFF2F0A44),
        surface = Color(0xFFFCF8F8),
        onSurface = Color(0xFF1D1B1B),
        onSurfaceVariant = Color(0xFF4C4444),
        inverseSurface = Color(0xFF323030),
        inverseOnSurface = Color(0xFFF4EEEE),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF7F7373),
        outlineVariant = Color(0xFFD2C2C2),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF7F2F2),
        surfaceContainer = Color(0xFFF1ECEC),
        surfaceContainerHigh = Color(0xFFECE6E6),
        surfaceContainerHighest = Color(0xFFE6E1E1),
        background = Color(0xFFFCF8F8),
        onBackground = Color(0xFF1D1B1B),
        scrim = Color(0x66200C10),
    ),
    darkColorScheme(
        primary = Color(0xFFFFB1C3),
        onPrimary = Color(0xFF5E1131),
        primaryContainer = Color(0xFF7B2947),
        onPrimaryContainer = Color(0xFFFFD9E1),
        inversePrimary = Color(0xFFAF295A),
        secondary = Color(0xFF97D1CE),
        onSecondary = Color(0xFF003735),
        secondaryContainer = Color(0xFF1D4E4C),
        onSecondaryContainer = Color(0xFFBDEEEA),
        tertiary = Color(0xFFE3B6FB),
        onTertiary = Color(0xFF46205A),
        tertiaryContainer = Color(0xFF5B3A6C),
        onTertiaryContainer = Color(0xFFF3DAFF),
        surface = Color(0xFF171112),
        onSurface = Color(0xFFEBDCDD),
        onSurfaceVariant = Color(0xFFD2C2C2),
        inverseSurface = Color(0xFFEBDCDD),
        inverseOnSurface = Color(0xFF323030),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF9B8C8C),
        outlineVariant = Color(0xFF4C4444),
        surfaceContainerLowest = Color(0xFF120C0D),
        surfaceContainerLow = Color(0xFF1F1819),
        surfaceContainer = Color(0xFF231C1D),
        surfaceContainerHigh = Color(0xFF2E2727),
        surfaceContainerHighest = Color(0xFF393232),
        background = Color(0xFF171112),
        onBackground = Color(0xFFEBDCDD),
        scrim = Color(0x8F000000),
    ),
)

// v1.0.16 palettes: Violet (electric purple), Gold (warm amber) and Cyan
// (cool sky) follow the same rule as the rest - the dark surface carries the
// brand's own near-black hue, never neutral grey.

private val VioletSchemes = Pair(
    lightColorScheme(
        primary = Color(0xFF6D31B0),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFEBDCFF),
        onPrimaryContainer = Color(0xFF250059),
        inversePrimary = Color(0xFFD4BBFF),
        secondary = Color(0xFF655A6F),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFEDDDF6),
        onSecondaryContainer = Color(0xFF211829),
        tertiary = Color(0xFF824D9C),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFF6D9FF),
        onTertiaryContainer = Color(0xFF331C49),
        surface = Color(0xFFFCF8FE),
        onSurface = Color(0xFF1C1A1E),
        onSurfaceVariant = Color(0xFF4A454F),
        inverseSurface = Color(0xFF312F35),
        inverseOnSurface = Color(0xFFF3EFF6),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF7B747F),
        outlineVariant = Color(0xFFCCC4D0),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF7F2FA),
        surfaceContainer = Color(0xFFF1ECF5),
        surfaceContainerHigh = Color(0xFFEBE7EF),
        surfaceContainerHighest = Color(0xFFE6E1E9),
        background = Color(0xFFFCF8FE),
        onBackground = Color(0xFF1C1A1E),
        scrim = Color(0x66140C2B),
    ),
    darkColorScheme(
        primary = Color(0xFFD4BBFF),
        onPrimary = Color(0xFF3B0D84),
        primaryContainer = Color(0xFF522BA3),
        onPrimaryContainer = Color(0xFFEBDCFF),
        inversePrimary = Color(0xFF6D31B0),
        secondary = Color(0xFFD1C1DC),
        onSecondary = Color(0xFF372C40),
        secondaryContainer = Color(0xFF4E4257),
        onSecondaryContainer = Color(0xFFEDDDF6),
        tertiary = Color(0xFFE9BCE5),
        onTertiary = Color(0xFF48274F),
        tertiaryContainer = Color(0xFF613D68),
        onTertiaryContainer = Color(0xFFF6D9FF),
        surface = Color(0xFF141218),
        onSurface = Color(0xFFE5E0E8),
        onSurfaceVariant = Color(0xFFC8C3D0),
        inverseSurface = Color(0xFFE5E0E8),
        inverseOnSurface = Color(0xFF312F35),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF928D98),
        outlineVariant = Color(0xFF4A454F),
        surfaceContainerLowest = Color(0xFF0E0B12),
        surfaceContainerLow = Color(0xFF1C1921),
        surfaceContainer = Color(0xFF201D26),
        surfaceContainerHigh = Color(0xFF2A2731),
        surfaceContainerHighest = Color(0xFF35323C),
        background = Color(0xFF141218),
        onBackground = Color(0xFFE5E0E8),
        scrim = Color(0x8F000000),
    ),
)

private val GoldSchemes = Pair(
    lightColorScheme(
        primary = Color(0xFF8A6500),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFE08C),
        onPrimaryContainer = Color(0xFF291900),
        inversePrimary = Color(0xFFFFC931),
        secondary = Color(0xFF6E5D30),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFF8E2A6),
        onSecondaryContainer = Color(0xFF241A00),
        tertiary = Color(0xFF4C6546),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFCEEAC4),
        onTertiaryContainer = Color(0xFF0A2006),
        surface = Color(0xFFFFF8F0),
        onSurface = Color(0xFF1F1B13),
        onSurfaceVariant = Color(0xFF4D4639),
        inverseSurface = Color(0xFF343027),
        inverseOnSurface = Color(0xFFF8F0E4),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF7F7667),
        outlineVariant = Color(0xFFD0C5B4),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFAF2E7),
        surfaceContainer = Color(0xFFF4ECE1),
        surfaceContainerHigh = Color(0xFFEEE7DC),
        surfaceContainerHighest = Color(0xFFE9E1D6),
        background = Color(0xFFFFF8F0),
        onBackground = Color(0xFF1F1B13),
        scrim = Color(0x66201508),
    ),
    darkColorScheme(
        primary = Color(0xFFFFC931),
        onPrimary = Color(0xFF473300),
        primaryContainer = Color(0xFF694C00),
        onPrimaryContainer = Color(0xFFFFE08C),
        inversePrimary = Color(0xFF8A6500),
        secondary = Color(0xFFDBC66C),
        onSecondary = Color(0xFF3A2F00),
        secondaryContainer = Color(0xFF544619),
        onSecondaryContainer = Color(0xFFF8E2A6),
        tertiary = Color(0xFFB2CEA8),
        onTertiary = Color(0xFF1E3617),
        tertiaryContainer = Color(0xFF344D2C),
        onTertiaryContainer = Color(0xFFCEEAC4),
        surface = Color(0xFF17130B),
        onSurface = Color(0xFFEBE1D2),
        onSurfaceVariant = Color(0xFFD0C5B4),
        inverseSurface = Color(0xFFEBE1D2),
        inverseOnSurface = Color(0xFF343027),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF9A8F7F),
        outlineVariant = Color(0xFF4D4639),
        surfaceContainerLowest = Color(0xFF110E07),
        surfaceContainerLow = Color(0xFF1F1B13),
        surfaceContainer = Color(0xFF231F17),
        surfaceContainerHigh = Color(0xFF2E2A21),
        surfaceContainerHighest = Color(0xFF39342B),
        background = Color(0xFF17130B),
        onBackground = Color(0xFFEBE1D2),
        scrim = Color(0x8F000000),
    ),
)

private val CyanSchemes = Pair(
    lightColorScheme(
        primary = Color(0xFF006590),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFC7E7FF),
        onPrimaryContainer = Color(0xFF001E2F),
        inversePrimary = Color(0xFF7ACDFF),
        secondary = Color(0xFF4E616D),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFD0E5F3),
        onSecondaryContainer = Color(0xFF0A1E28),
        tertiary = Color(0xFF605A7F),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFE6DEFF),
        onTertiaryContainer = Color(0xFF1C1750),
        surface = Color(0xFFF7FAFD),
        onSurface = Color(0xFF191C1F),
        onSurfaceVariant = Color(0xFF41484D),
        inverseSurface = Color(0xFF2E3134),
        inverseOnSurface = Color(0xFFF0F6FC),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF71787E),
        outlineVariant = Color(0xFFC0C8CE),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF1F5F8),
        surfaceContainer = Color(0xFFEBEFF3),
        surfaceContainerHigh = Color(0xFFE5E9ED),
        surfaceContainerHighest = Color(0xFFE0E4E8),
        background = Color(0xFFF7FAFD),
        onBackground = Color(0xFF191C1F),
        scrim = Color(0x66101508),
    ),
    darkColorScheme(
        primary = Color(0xFF7ACDFF),
        onPrimary = Color(0xFF003350),
        primaryContainer = Color(0xFF004B72),
        onPrimaryContainer = Color(0xFFC7E7FF),
        inversePrimary = Color(0xFF006590),
        secondary = Color(0xFFB4C9D6),
        onSecondary = Color(0xFF1F333D),
        secondaryContainer = Color(0xFF364954),
        onSecondaryContainer = Color(0xFFD0E5F3),
        tertiary = Color(0xFFC9C1E9),
        onTertiary = Color(0xFF302B4E),
        tertiaryContainer = Color(0xFF474167),
        onTertiaryContainer = Color(0xFFE6DEFF),
        surface = Color(0xFF0F161B),
        onSurface = Color(0xFFDFE3E8),
        onSurfaceVariant = Color(0xFFC0C8CE),
        inverseSurface = Color(0xFFDFE3E8),
        inverseOnSurface = Color(0xFF2E3134),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF8B9299),
        outlineVariant = Color(0xFF41484D),
        surfaceContainerLowest = Color(0xFF0A1014),
        surfaceContainerLow = Color(0xFF171E23),
        surfaceContainer = Color(0xFF1B2228),
        surfaceContainerHigh = Color(0xFF252D32),
        surfaceContainerHighest = Color(0xFF30373D),
        background = Color(0xFF0F161B),
        onBackground = Color(0xFFDFE3E8),
        scrim = Color(0x8F000000),
    ),
)

// ---------------------------------------------------------------------------------------
// v1.0.22 palettes - six new ready-made combinations on the user's request, each
// following the house rule: the dark surface carries the brand's own near-black
// hue, never neutral grey (ONYX is the deliberate exception - a graphite mono
// whose glow comes from its moonlight-silver primary).
// ---------------------------------------------------------------------------------------

// CHERRY - the crimson family. Light surfaces blush warm, dark goes maroon-night.
private val CherrySchemes = Pair(
    lightColorScheme(
        primary = Color(0xFFA31D3B),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFD9DE),
        onPrimaryContainer = Color(0xFF40000F),
        inversePrimary = Color(0xFFFFB1BB),
        secondary = Color(0xFF7C5460),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFD9E1),
        onSecondaryContainer = Color(0xFF31101D),
        tertiary = Color(0xFF8A6500),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFFE08C),
        onTertiaryContainer = Color(0xFF291900),
        surface = Color(0xFFFFF8F7),
        onSurface = Color(0xFF1F1A1B),
        onSurfaceVariant = Color(0xFF514346),
        inverseSurface = Color(0xFF352F30),
        inverseOnSurface = Color(0xFFFAEEEE),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF837376),
        outlineVariant = Color(0xFFD5C2C4),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFAF0EF),
        surfaceContainer = Color(0xFFF4EAEB),
        surfaceContainerHigh = Color(0xFFEEE4E6),
        surfaceContainerHighest = Color(0xFFE8DEE1),
        background = Color(0xFFFFF8F7),
        onBackground = Color(0xFF1F1A1B),
        scrim = Color(0x66200C10),
    ),
    darkColorScheme(
        primary = Color(0xFFFFB1BB),
        onPrimary = Color(0xFF5E1124),
        primaryContainer = Color(0xFF7B2937),
        onPrimaryContainer = Color(0xFFFFD9DE),
        inversePrimary = Color(0xFFA31D3B),
        secondary = Color(0xFFEDBDC9),
        onSecondary = Color(0xFF482530),
        secondaryContainer = Color(0xFF623B47),
        onSecondaryContainer = Color(0xFFFFD9E1),
        tertiary = Color(0xFFFFC931),
        onTertiary = Color(0xFF473300),
        tertiaryContainer = Color(0xFF694C00),
        onTertiaryContainer = Color(0xFFFFE08C),
        surface = Color(0xFF191113),
        onSurface = Color(0xFFF0DEE1),
        onSurfaceVariant = Color(0xFFD5C2C4),
        inverseSurface = Color(0xFFF0DEE1),
        inverseOnSurface = Color(0xFF352F30),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF9E8C8E),
        outlineVariant = Color(0xFF514346),
        surfaceContainerLowest = Color(0xFF140C0E),
        surfaceContainerLow = Color(0xFF21191B),
        surfaceContainer = Color(0xFF251D1F),
        surfaceContainerHigh = Color(0xFF302729),
        surfaceContainerHighest = Color(0xFF3B3234),
        background = Color(0xFF191113),
        onBackground = Color(0xFFF0DEE1),
        scrim = Color(0x8F000000),
    ),
)

// MINT - the fresh spring green, cooler and brighter than FOREST's moss.
private val MintSchemes = Pair(
    lightColorScheme(
        primary = Color(0xFF00805C),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFF9CF2C7),
        onPrimaryContainer = Color(0xFF002114),
        inversePrimary = Color(0xFF54E0A6),
        secondary = Color(0xFF4F616D),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFD2E5F1),
        onSecondaryContainer = Color(0xFF0A1E28),
        tertiary = Color(0xFF605A7F),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFE6DEFF),
        onTertiaryContainer = Color(0xFF1C1750),
        surface = Color(0xFFF5FBF6),
        onSurface = Color(0xFF171D1A),
        onSurfaceVariant = Color(0xFF3F4944),
        inverseSurface = Color(0xFF2C322E),
        inverseOnSurface = Color(0xFFECF2ED),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF6F7974),
        outlineVariant = Color(0xFFBEC9C2),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFEFF6F0),
        surfaceContainer = Color(0xFFE9F0EA),
        surfaceContainerHigh = Color(0xFFE3EBE5),
        surfaceContainerHighest = Color(0xFFDDE5DF),
        background = Color(0xFFF5FBF6),
        onBackground = Color(0xFF171D1A),
        scrim = Color(0x660F1A0F),
    ),
    darkColorScheme(
        primary = Color(0xFF54E0A6),
        onPrimary = Color(0xFF00382A),
        primaryContainer = Color(0xFF006645),
        onPrimaryContainer = Color(0xFF9CF2C7),
        inversePrimary = Color(0xFF00805C),
        secondary = Color(0xFFB4C9D6),
        onSecondary = Color(0xFF1F333D),
        secondaryContainer = Color(0xFF364954),
        onSecondaryContainer = Color(0xFFD2E5F1),
        tertiary = Color(0xFFC9C1E9),
        onTertiary = Color(0xFF302B4E),
        tertiaryContainer = Color(0xFF474167),
        onTertiaryContainer = Color(0xFFE6DEFF),
        surface = Color(0xFF0E1613),
        onSurface = Color(0xFFDDE4DF),
        onSurfaceVariant = Color(0xFFBEC9C2),
        inverseSurface = Color(0xFFDDE4DF),
        inverseOnSurface = Color(0xFF2C322E),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF89938D),
        outlineVariant = Color(0xFF3F4944),
        surfaceContainerLowest = Color(0xFF09100D),
        surfaceContainerLow = Color(0xFF161E1B),
        surfaceContainer = Color(0xFF1A221F),
        surfaceContainerHigh = Color(0xFF242D29),
        surfaceContainerHighest = Color(0xFF2F3834),
        background = Color(0xFF0E1613),
        onBackground = Color(0xFFDDE4DF),
        scrim = Color(0x8F000000),
    ),
)

// SAPPHIRE - the royal blue night, deeper than CYAN's sky and bluer than AETHER's indigo.
private val SapphireSchemes = Pair(
    lightColorScheme(
        primary = Color(0xFF1749CE),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFD9E2FF),
        onPrimaryContainer = Color(0xFF001745),
        inversePrimary = Color(0xFFB0C6FF),
        secondary = Color(0xFF8E4956),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFD9DC),
        onSecondaryContainer = Color(0xFF3A0717),
        tertiary = Color(0xFF00696B),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFF9CF0F1),
        onTertiaryContainer = Color(0xFF002021),
        surface = Color(0xFFFAF9FF),
        onSurface = Color(0xFF1A1B24),
        onSurfaceVariant = Color(0xFF464750),
        inverseSurface = Color(0xFF2F3039),
        inverseOnSurface = Color(0xFFF1F0F8),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF767682),
        outlineVariant = Color(0xFFC6C5D4),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF4F3FA),
        surfaceContainer = Color(0xFFEEEFF7),
        surfaceContainerHigh = Color(0xFFE8E9F1),
        surfaceContainerHighest = Color(0xFFE2E3EB),
        background = Color(0xFFFAF9FF),
        onBackground = Color(0xFF1A1B24),
        scrim = Color(0x66140C2B),
    ),
    darkColorScheme(
        primary = Color(0xFFB0C6FF),
        onPrimary = Color(0xFF02276F),
        primaryContainer = Color(0xFF24449E),
        onPrimaryContainer = Color(0xFFD9E2FF),
        inversePrimary = Color(0xFF1749CE),
        secondary = Color(0xFFFFB1BB),
        onSecondary = Color(0xFF571D28),
        secondaryContainer = Color(0xFF73333D),
        onSecondaryContainer = Color(0xFFFFD9DC),
        tertiary = Color(0xFF4FD8DB),
        onTertiary = Color(0xFF003738),
        tertiaryContainer = Color(0xFF00504F),
        onTertiaryContainer = Color(0xFF9CF0F1),
        surface = Color(0xFF0C1130),
        onSurface = Color(0xFFE2E2F2),
        onSurfaceVariant = Color(0xFFC6C5D4),
        inverseSurface = Color(0xFFE2E2F2),
        inverseOnSurface = Color(0xFF2F3039),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF8F90A2),
        outlineVariant = Color(0xFF464750),
        surfaceContainerLowest = Color(0xFF070B26),
        surfaceContainerLow = Color(0xFF141838),
        surfaceContainer = Color(0xFF181C42),
        surfaceContainerHigh = Color(0xFF22264C),
        surfaceContainerHighest = Color(0xFF2D3158),
        background = Color(0xFF0C1130),
        onBackground = Color(0xFFE2E2F2),
        scrim = Color(0x8F000000),
    ),
)

// LAVENDER - the soft periwinkle field, gentler and bluer than VIOLET's electric purple.
private val LavenderSchemes = Pair(
    lightColorScheme(
        primary = Color(0xFF5B63A8),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFE3E3FF),
        onPrimaryContainer = Color(0xFF151C4E),
        inversePrimary = Color(0xFFC3C6FF),
        secondary = Color(0xFF984062),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFD9E3),
        onSecondaryContainer = Color(0xFF3E001C),
        tertiary = Color(0xFF006A6A),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFF9CF1F1),
        onTertiaryContainer = Color(0xFF002020),
        surface = Color(0xFFFBF9FF),
        onSurface = Color(0xFF1B1B23),
        onSurfaceVariant = Color(0xFF484555),
        inverseSurface = Color(0xFF303038),
        inverseOnSurface = Color(0xFFF2F0F9),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF797587),
        outlineVariant = Color(0xFFC9C4D8),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF5F3FB),
        surfaceContainer = Color(0xFFEFEDF5),
        surfaceContainerHigh = Color(0xFFE9E7F0),
        surfaceContainerHighest = Color(0xFFE3E1EA),
        background = Color(0xFFFBF9FF),
        onBackground = Color(0xFF1B1B23),
        scrim = Color(0x66140C2B),
    ),
    darkColorScheme(
        primary = Color(0xFFC3C6FF),
        onPrimary = Color(0xFF2A3178),
        primaryContainer = Color(0xFF41489A),
        onPrimaryContainer = Color(0xFFE3E3FF),
        inversePrimary = Color(0xFF5B63A8),
        secondary = Color(0xFFFFB1C5),
        onSecondary = Color(0xFF5E1136),
        secondaryContainer = Color(0xFF7B294E),
        onSecondaryContainer = Color(0xFFFFD9E3),
        tertiary = Color(0xFF54D8DA),
        onTertiary = Color(0xFF003738),
        tertiaryContainer = Color(0xFF00504F),
        onTertiaryContainer = Color(0xFF9CF1F1),
        surface = Color(0xFF131423),
        onSurface = Color(0xFFE4E1F0),
        onSurfaceVariant = Color(0xFFC9C4D8),
        inverseSurface = Color(0xFFE4E1F0),
        inverseOnSurface = Color(0xFF303038),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF938F9E),
        outlineVariant = Color(0xFF484555),
        surfaceContainerLowest = Color(0xFF0E0F1E),
        surfaceContainerLow = Color(0xFF1B1C2B),
        surfaceContainer = Color(0xFF1F202F),
        surfaceContainerHigh = Color(0xFF292A3A),
        surfaceContainerHighest = Color(0xFF343545),
        background = Color(0xFF131423),
        onBackground = Color(0xFFE4E1F0),
        scrim = Color(0x8F000000),
    ),
)

// TANGERINE - the bright bright orange, louder than SUNSET's amber and warmer than GOLD.
private val TangerineSchemes = Pair(
    lightColorScheme(
        primary = Color(0xFFC43C00),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFDBCC),
        onPrimaryContainer = Color(0xFF370E00),
        inversePrimary = Color(0xFFFFB59F),
        secondary = Color(0xFF00696B),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFF9CF0F1),
        onSecondaryContainer = Color(0xFF002021),
        tertiary = Color(0xFF8F4A38),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFFDAD5),
        onTertiaryContainer = Color(0xFF3A0905),
        surface = Color(0xFFFFF8F5),
        onSurface = Color(0xFF201A16),
        onSurfaceVariant = Color(0xFF52443C),
        inverseSurface = Color(0xFF362F2A),
        inverseOnSurface = Color(0xFFFBEEE6),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF85736B),
        outlineVariant = Color(0xFFD7C2B9),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFAF1EC),
        surfaceContainer = Color(0xFFF4EBE6),
        surfaceContainerHigh = Color(0xFFEEE5E0),
        surfaceContainerHighest = Color(0xFFE8DFDA),
        background = Color(0xFFFFF8F5),
        onBackground = Color(0xFF201A16),
        scrim = Color(0x66201508),
    ),
    darkColorScheme(
        primary = Color(0xFFFFB59F),
        onPrimary = Color(0xFF5A1500),
        primaryContainer = Color(0xFF7C2A00),
        onPrimaryContainer = Color(0xFFFFDBCC),
        inversePrimary = Color(0xFFC43C00),
        secondary = Color(0xFF4FD8DB),
        onSecondary = Color(0xFF003738),
        secondaryContainer = Color(0xFF00504F),
        onSecondaryContainer = Color(0xFF9CF0F1),
        tertiary = Color(0xFFFFB4A4),
        onTertiary = Color(0xFF561F12),
        tertiaryContainer = Color(0xFF733426),
        onTertiaryContainer = Color(0xFFFFDAD5),
        surface = Color(0xFF1A120D),
        onSurface = Color(0xFFF1DFD6),
        onSurfaceVariant = Color(0xFFD7C2B9),
        inverseSurface = Color(0xFFF1DFD6),
        inverseOnSurface = Color(0xFF362F2A),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFFA08C83),
        outlineVariant = Color(0xFF52443C),
        surfaceContainerLowest = Color(0xFF140D09),
        surfaceContainerLow = Color(0xFF221A14),
        surfaceContainer = Color(0xFF261E18),
        surfaceContainerHigh = Color(0xFF312822),
        surfaceContainerHighest = Color(0xFF3C322C),
        background = Color(0xFF1A120D),
        onBackground = Color(0xFFF1DFD6),
        scrim = Color(0x8F000000),
    ),
)

// ONYX - the graphite mono. The deliberate rule-breaker: neutral charcoal
// surfaces with a moonlight silver-blue accent, so the aurora glows like
// moonlight on dark stone instead of a coloured haze.
private val OnyxSchemes = Pair(
    lightColorScheme(
        primary = Color(0xFF39414D),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFDDE1E9),
        onPrimaryContainer = Color(0xFF12161A),
        inversePrimary = Color(0xFFB9C6E0),
        secondary = Color(0xFF535F72),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFD7E3F8),
        onSecondaryContainer = Color(0xFF101C2B),
        tertiary = Color(0xFF6D5677),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFF6D9FF),
        onTertiaryContainer = Color(0xFF271430),
        surface = Color(0xFFFAF9FA),
        onSurface = Color(0xFF1A1C1F),
        onSurfaceVariant = Color(0xFF43474E),
        inverseSurface = Color(0xFF2F3033),
        inverseOnSurface = Color(0xFFF1F0F2),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF73777F),
        outlineVariant = Color(0xFFC3C6CE),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF4F3F4),
        surfaceContainer = Color(0xFFEEEDEE),
        surfaceContainerHigh = Color(0xFFE8E8E9),
        surfaceContainerHighest = Color(0xFFE2E2E4),
        background = Color(0xFFFAF9FA),
        onBackground = Color(0xFF1A1C1F),
        scrim = Color(0x66000000),
    ),
    darkColorScheme(
        primary = Color(0xFFB9C6E0),
        onPrimary = Color(0xFF232F42),
        primaryContainer = Color(0xFF334054),
        onPrimaryContainer = Color(0xFFDCE2EE),
        inversePrimary = Color(0xFF39414D),
        secondary = Color(0xFFBAC7DC),
        onSecondary = Color(0xFF243041),
        secondaryContainer = Color(0xFF334154),
        onSecondaryContainer = Color(0xFFD2E0F8),
        tertiary = Color(0xFFD8BDE2),
        onTertiary = Color(0xFF3C2946),
        tertiaryContainer = Color(0xFF543F5E),
        onTertiaryContainer = Color(0xFFF6D9FF),
        surface = Color(0xFF121316),
        onSurface = Color(0xFFE3E1E6),
        onSurfaceVariant = Color(0xFFC3C6CE),
        inverseSurface = Color(0xFFE3E1E6),
        inverseOnSurface = Color(0xFF2F3033),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF8D9199),
        outlineVariant = Color(0xFF43474E),
        surfaceContainerLowest = Color(0xFF0D0E11),
        surfaceContainerLow = Color(0xFF1A1C1F),
        surfaceContainer = Color(0xFF1E2023),
        surfaceContainerHigh = Color(0xFF282A2E),
        surfaceContainerHighest = Color(0xFF333539),
        background = Color(0xFF121316),
        onBackground = Color(0xFFE3E1E6),
        scrim = Color(0x8F000000),
    ),
)

// ---------------------------------------------------------------------------------------
// v1.0.26: ZedSchemes - the ZedSecure v3.3.0 signature palette, its hand-tuned
// BrandDark/BrandLight pairs mapped onto Material roles so the whole app can
// wear the reference client's look (neon lime C7F24E as the connect colour on
// the deep violet-black ground 0B0A10, cyan 37E0D8 and violet 7A5CFF as the
// wings, the stage violet 2A1361 in the containers). The light pair keeps the
// lime legible through a leaf-olive primary with the same violet containers.
// ---------------------------------------------------------------------------------------
private val ZedSchemes = Pair(
    lightColorScheme(
        primary = Color(0xFF4A5A16),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFCDF08C),
        onPrimaryContainer = Color(0xFF151F00),
        inversePrimary = Color(0xFFC7F24E),
        secondary = Color(0xFF006A63),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFF9CF2EA),
        onSecondaryContainer = Color(0xFF00201E),
        tertiary = Color(0xFF6D46C8),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFE3DBFF),
        onTertiaryContainer = Color(0xFF36268A),
        surface = Color(0xFFF6F6F0),
        onSurface = Color(0xFF16161C),
        onSurfaceVariant = Color(0xFF55555F),
        inverseSurface = Color(0xFFEEEAF6),
        inverseOnSurface = Color(0xFF1C1A24),
        error = Color(0xFFB3261E),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF757580),
        outlineVariant = Color(0xFFC5C5BA),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFCFCF6),
        surfaceContainer = Color(0xFFEAEAE2),
        surfaceContainerHigh = Color(0xFFDCDCD2),
        surfaceContainerHighest = Color(0xFFC5C5BA),
        background = Color(0xFFF6F6F0),
        onBackground = Color(0xFF16161C),
        scrim = Color(0x66140C2B),
    ),
    darkColorScheme(
        primary = Color(0xFFC7F24E),
        onPrimary = Color(0xFF1A2200),
        primaryContainer = Color(0xFF311B6B),
        onPrimaryContainer = Color(0xFFEFE8FF),
        inversePrimary = Color(0xFF4A5A16),
        secondary = Color(0xFF37E0D8),
        onSecondary = Color(0xFF003734),
        secondaryContainer = Color(0xFF00504A),
        onSecondaryContainer = Color(0xFFB3F1EC),
        tertiary = Color(0xFF7A5CFF),
        onTertiary = Color(0xFF15004B),
        tertiaryContainer = Color(0xFF2A2352),
        onTertiaryContainer = Color(0xFFDDD5FF),
        surface = Color(0xFF18161F),
        onSurface = Color(0xFFEEEAF6),
        onSurfaceVariant = Color(0xFFA6A0B8),
        inverseSurface = Color(0xFFEEEAF6),
        inverseOnSurface = Color(0xFF1C1A24),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF5C5866),
        outlineVariant = Color(0xFF3A3646),
        surfaceContainerLowest = Color(0xFF0B0A10),
        surfaceContainerLow = Color(0xFF141219),
        surfaceContainer = Color(0xFF1D1B26),
        surfaceContainerHigh = Color(0xFF24212D),
        surfaceContainerHighest = Color(0xFF2F2B3A),
        background = Color(0xFF0B0A10),
        onBackground = Color(0xFFEEEAF6),
        scrim = Color(0x8F000000),
    ),
)
