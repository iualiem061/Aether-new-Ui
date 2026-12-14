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
        displayLarge = TextStyle(fontFamily = sans(57f), fontSize = 57.sp, lineHeight = 64.sp, fontWeight = FontWeight(600), letterSpacing = (-0.5).sp),
        displayMedium = TextStyle(fontFamily = sans(45f), fontSize = 45.sp, lineHeight = 52.sp, fontWeight = FontWeight(600), letterSpacing = (-0.25).sp),
        displaySmall = TextStyle(fontFamily = sans(36f), fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight(600), letterSpacing = 0.sp),
        headlineLarge = TextStyle(fontFamily = sans(32f), fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight(700), letterSpacing = (-0.5).sp),
        headlineMedium = TextStyle(fontFamily = sans(28f), fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight(600), letterSpacing = 0.sp),
        headlineSmall = TextStyle(fontFamily = sans(24f), fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight(600), letterSpacing = 0.sp),
        titleLarge = TextStyle(fontFamily = sans(22f), fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight(600), letterSpacing = 0.sp),
        titleMedium = TextStyle(fontFamily = sans(16f), fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight(600), letterSpacing = 0.1.sp),
        titleSmall = TextStyle(fontFamily = sans(14f), fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight(600), letterSpacing = 0.1.sp),
        bodyLarge = TextStyle(fontFamily = sans(16f), fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight(400), letterSpacing = 0.sp),
        bodyMedium = TextStyle(fontFamily = sans(14f), fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight(400), letterSpacing = 0.25.sp),
        bodySmall = TextStyle(fontFamily = sans(12f), fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight(400), letterSpacing = 0.4.sp),
        labelLarge = TextStyle(fontFamily = sans(14f), fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight(600), letterSpacing = 0.1.sp),
        labelMedium = TextStyle(fontFamily = sans(12f), fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight(600), letterSpacing = 0.5.sp),
        labelSmall = TextStyle(fontFamily = sans(11f), fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight(600), letterSpacing = 0.5.sp),
        displayLargeEmphasized = TextStyle(fontFamily = sans(57f), fontSize = 57.sp, lineHeight = 64.sp, fontWeight = FontWeight(700), letterSpacing = (-0.5).sp),
        displayMediumEmphasized = TextStyle(fontFamily = sans(45f), fontSize = 45.sp, lineHeight = 52.sp, fontWeight = FontWeight(700), letterSpacing = (-0.25).sp),
        displaySmallEmphasized = TextStyle(fontFamily = sans(36f), fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight(700), letterSpacing = 0.sp),
        headlineLargeEmphasized = TextStyle(fontFamily = sans(32f), fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight(800), letterSpacing = (-0.5).sp),
        headlineMediumEmphasized = TextStyle(fontFamily = sans(28f), fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight(700), letterSpacing = 0.sp),
        headlineSmallEmphasized = TextStyle(fontFamily = sans(24f), fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight(700), letterSpacing = 0.sp),
        titleLargeEmphasized = TextStyle(fontFamily = sans(22f), fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight(700), letterSpacing = 0.sp),
        titleMediumEmphasized = TextStyle(fontFamily = sans(16f), fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight(700), letterSpacing = 0.1.sp),
        titleSmallEmphasized = TextStyle(fontFamily = sans(14f), fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight(700), letterSpacing = 0.1.sp),
        bodyLargeEmphasized = TextStyle(fontFamily = sans(16f), fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight(500), letterSpacing = 0.sp),
        bodyMediumEmphasized = TextStyle(fontFamily = sans(14f), fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight(500), letterSpacing = 0.25.sp),
        bodySmallEmphasized = TextStyle(fontFamily = sans(12f), fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight(500), letterSpacing = 0.4.sp),
        labelLargeEmphasized = TextStyle(fontFamily = sans(14f), fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight(700), letterSpacing = 0.1.sp),
        labelMediumEmphasized = TextStyle(fontFamily = sans(12f), fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight(700), letterSpacing = 0.5.sp),
        labelSmallEmphasized = TextStyle(fontFamily = sans(11f), fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight(700), letterSpacing = 0.5.sp),
    )
}

private fun weightFor(size: Float): Int = when {
    size >= 28f -> 700
    size >= 16f -> 600
    else -> 400
}

/** Styles beyond the Material scale: hero numerals and mono data labels. */
object AetherTextStyles {
    val numeralLarge = TextStyle(fontFamily = spaceGrotesk(700), fontSize = 56.sp, lineHeight = 60.sp, fontWeight = FontWeight(700), letterSpacing = (-1.5).sp)
    val numeralMedium = TextStyle(fontFamily = spaceGrotesk(700), fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight(700), letterSpacing = (-1).sp)
    val numeralSmall = TextStyle(fontFamily = spaceGrotesk(700), fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight(700), letterSpacing = (-0.5).sp)
    val eyebrow = TextStyle(fontFamily = jetbrainsMono(500), fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight(500), letterSpacing = 1.2.sp)
    val dataMedium = TextStyle(fontFamily = jetbrainsMono(500), fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight(500), letterSpacing = 0.sp)
    val dataSmall = TextStyle(fontFamily = jetbrainsMono(500), fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight(500), letterSpacing = 0.3.sp)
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

private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    largeIncreased = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
    extraLargeIncreased = RoundedCornerShape(32.dp),
    extraExtraLarge = RoundedCornerShape(48.dp),
)

private fun schemes(accent: Accent): Pair<ColorScheme, ColorScheme> = when (accent) {
    Accent.AETHER -> AetherSchemes
    Accent.OCEAN -> OceanSchemes
    Accent.FOREST -> ForestSchemes
    Accent.SUNSET -> SunsetSchemes
    Accent.ROSE -> RoseSchemes
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
/**
 * Liquid Glass pass over any scheme: the surface container steps keep their
 * hue but let the wallpaper through, so every card, sheet and list reads as
 * frosted glass over the glow wallpaper instead of a solid slab. The
 * background and surfaces stay opaque; only the CONTAINER tiers go glassy.
 */
private fun ColorScheme.glassified(): ColorScheme = copy(
    surfaceContainerLowest = surfaceContainerLowest.copy(alpha = 0.34f),
    surfaceContainerLow = surfaceContainerLow.copy(alpha = 0.46f),
    surfaceContainer = surfaceContainer.copy(alpha = 0.56f),
    surfaceContainerHigh = surfaceContainerHigh.copy(alpha = 0.66f),
    surfaceContainerHighest = surfaceContainerHighest.copy(alpha = 0.76f),
)

/** Glass chrome tones for the dark scheme. */
private val DarkGlassTones = GlassTones(
    fill = Color(0x661E2230),
    chrome = Color(0x8C16181F),
    rimHi = Color(0x80FFFFFF),
    rimMid = Color(0x14FFFFFF),
    rimLo = Color(0x38FFFFFF),
    highlight = Color(0x2EFFFFFF),
    shadow = Color(0x66000000),
)

/** Glass chrome tones for the light scheme: white glass on paper. */
private val LightGlassTones = GlassTones(
    fill = Color(0x5CFFFFFF),
    chrome = Color(0x99FFFFFF),
    rimHi = Color(0xFFFFFFFF),
    rimMid = Color(0x66FFFFFF),
    rimLo = Color(0xCCFFFFFF),
    highlight = Color(0xE6FFFFFF),
    shadow = Color(0x14000000),
)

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
    }
    val context = LocalContext.current
    val base = when {
        dynamicColor && android.os.Build.VERSION.SDK_INT >= 31 ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        else -> if (darkTheme) schemes(accent).second else schemes(accent).first
    }
    val amoled = darkTheme && amoledBlack
    // Liquid Glass: containers turn translucent so the wallpaper glows
    // through them. AMOLED keeps fully opaque surfaces (battery, pure black).
    val colorScheme = remember(base, amoled) {
        if (amoled) base.toAmoledBlack() else base.glassified()
    }
    CompositionLocalProvider(
        LocalExtendedColors provides if (darkTheme) DarkExtended else LightExtended,
        // Tonal elevation would paint grey back over a true-black page.
        LocalTonalElevationEnabled provides !amoled,
        LocalGlassTones provides if (darkTheme) DarkGlassTones else LightGlassTones,
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = motionScheme,
            shapes = ExpressiveShapes,
            typography = expressiveTypography(),
            content = content,
        )
    }
}

// ---------------------------------------------------------------------------------------
// Palettes. Light surface = cool paper tinted by the accent; dark surface = the brand's
// own near-black hue (navy for Aether, deep teal for Ocean and so on).
// ---------------------------------------------------------------------------------------

private val AetherSchemes = Pair(
    lightColorScheme(
        primary = Color(0xFF3B54C4),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFDDE1FF),
        onPrimaryContainer = Color(0xFF00105C),
        inversePrimary = Color(0xFFB7C4FF),
        secondary = Color(0xFF2C6765),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFBDEEEA),
        onSecondaryContainer = Color(0xFF00201F),
        tertiary = Color(0xFF7A4E8F),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFF3DAFF),
        onTertiaryContainer = Color(0xFF2F0A44),
        surface = Color(0xFFFCF9FF),
        onSurface = Color(0xFF1A1B26),
        onSurfaceVariant = Color(0xFF474860),
        inverseSurface = Color(0xFF2F3040),
        inverseOnSurface = Color(0xFFF1F0FA),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF777890),
        outlineVariant = Color(0xFFC7C6D8),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF6F3FC),
        surfaceContainer = Color(0xFFF1EEF8),
        surfaceContainerHigh = Color(0xFFEBE8F3),
        surfaceContainerHighest = Color(0xFFE5E2EE),
        background = Color(0xFFFCF9FF),
        onBackground = Color(0xFF1A1B26),
        scrim = Color(0x66140C2B),
    ),
    darkColorScheme(
        primary = Color(0xFFB7C4FF),
        onPrimary = Color(0xFF00218C),
        primaryContainer = Color(0xFF2139A9),
        onPrimaryContainer = Color(0xFFDDE1FF),
        inversePrimary = Color(0xFF3B54C4),
        secondary = Color(0xFF97D1CE),
        onSecondary = Color(0xFF003735),
        secondaryContainer = Color(0xFF1D4E4C),
        onSecondaryContainer = Color(0xFFBDEEEA),
        tertiary = Color(0xFFE3B6FB),
        onTertiary = Color(0xFF46205A),
        tertiaryContainer = Color(0xFF5B3A6C),
        onTertiaryContainer = Color(0xFFF3DAFF),
        surface = Color(0xFF11131C),
        onSurface = Color(0xFFE2E1EC),
        onSurfaceVariant = Color(0xFFC5C4D4),
        inverseSurface = Color(0xFFE2E1EC),
        inverseOnSurface = Color(0xFF2F3040),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF8F90A3),
        outlineVariant = Color(0xFF46485C),
        surfaceContainerLowest = Color(0xFF0B0D14),
        surfaceContainerLow = Color(0xFF191C27),
        surfaceContainer = Color(0xFF1D2030),
        surfaceContainerHigh = Color(0xFF272A3A),
        surfaceContainerHighest = Color(0xFF32354A),
        background = Color(0xFF11131C),
        onBackground = Color(0xFFE2E1EC),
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
