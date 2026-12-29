package com.aethergui.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.lerp

/**
 * Liquid Glass design language, ported from ZedSecure v3.3.0's Glass kit
 * (the iOS-26 reference the user pointed at) and tuned to the exact iOS
 * structural values its GlassTheme carries:
 *
 *  - dark module fill 0xDB28282C, dark chrome 0xDB242426 (the tinted
 *    transparencies Cupertino paints over a wallpaper);
 *  - light module 0xD6FFFFFF, light chrome 0xCCFFFFFF;
 *  - the 5-stop rim gradient (bright top edge, quiet sides, low glow at the
 *    foot), the 1dp specular sliver just under the top border, and the soft
 *    long shadow. Aether keeps deriving the hue family from its own scheme:
 *    the tones below tint toward the active accent so every palette keeps
 *    its own atmosphere, exactly like ZedSecure's generative palettes do.
 */
object GlassShapes {
    val module = RoundedCornerShape(32.dp)
    val cell = RoundedCornerShape(28.dp)
    val capsule = RoundedCornerShape(percent = 50)
}

/** Glass chrome tones for the current light/dark scheme. */
@Immutable
data class GlassTones(
    val fill: Color,
    val chrome: Color,
    val rimHi: Color,
    val rimMid: Color,
    val rimLo: Color,
    val highlight: Color,
    val shadow: Color,
)

/** The dark set - iOS tinted values, hue-washed toward the active accent. */
@Composable
fun darkGlassTones(): GlassTones {
    // Board language: solid near-black cards, one hairline rim, no glass
    // translucency (cheaper to draw, nothing shimmers over the aurora).
    val scheme = MaterialTheme.colorScheme
    return GlassTones(
        fill = scheme.surfaceContainerLow,
        chrome = scheme.surfaceContainer,
        // Premium detail: the rim is a gradient again (bright top edge,
        // quiet sides, faint accent foot - white in Noir) with a 6%
        // specular sliver under the top border. Static paint only.
        rimHi = lerp(scheme.outlineVariant, scheme.onSurface, 0.45f),
        rimMid = scheme.outlineVariant,
        rimLo = lerp(scheme.outlineVariant, scheme.primary, 0.30f),
        highlight = scheme.onSurface.copy(alpha = 0.06f),
        shadow = Color(0x66000000),
    )
}

/** The light set - iOS clear-chrome values washed toward the accent. */
@Composable
fun lightGlassTones(): GlassTones {
    // Board language: solid white cards on the pale page, hairline rim.
    val scheme = MaterialTheme.colorScheme
    return GlassTones(
        fill = scheme.surfaceContainerLow,
        chrome = scheme.surfaceContainerLow,
        rimHi = Color.White.copy(alpha = 0.9f),
        rimMid = scheme.outlineVariant,
        rimLo = lerp(scheme.outlineVariant, scheme.primary, 0.22f),
        highlight = Color.White.copy(alpha = 0.55f),
        shadow = Color(0x140B0D10),
    )
}

val LocalGlassTones = staticCompositionLocalOf {
    GlassTones(
        fill = Color(0xDB28282C),
        chrome = Color(0xDB242426),
        rimHi = Color(0x94FFFFFF),
        rimMid = Color(0x12FFFFFF),
        rimLo = Color(0x42FFFFFF),
        highlight = Color(0x38FFFFFF),
        shadow = Color(0x80000000),
    )
}

/** Provides the scheme-matched glass tones under [LocalGlassTones]. */
@Composable
fun ProvideGlassTones(content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val tones = if (dark) darkGlassTones() else lightGlassTones()
    androidx.compose.runtime.CompositionLocalProvider(
        LocalGlassTones provides tones,
        content = content,
    )
}

/** The rim gradient: bright at the top edge, quiet at the sides, glowing at the bottom. */
fun glassRimBrush(t: GlassTones): Brush = Brush.linearGradient(
    0f to t.rimHi,
    0.28f to t.rimMid,
    0.48f to Color.Transparent,
    0.64f to Color.Transparent,
    1f to t.rimLo,
)

/**
 * A hairline highlight just under the top border - the "specular" edge that
 * sells the glass. It is drawn as the sliver between the shape outline and
 * the same outline nudged down by [thickness], clipped to the shape.
 */
fun Modifier.glassHighlight(shape: Shape, color: Color, thickness: Dp = 1.dp): Modifier =
    drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val inner = Path().apply { addOutline(outline) }
        val shifted = Path().apply {
            addOutline(outline)
            translate(Offset(0f, thickness.toPx()))
        }
        onDrawWithContent {
            clipPath(inner) {
                clipPath(shifted, ClipOp.Difference) { drawRect(color) }
            }
            drawContent()
        }
    }

/**
 * A glass module: translucent fill, hairline top highlight and rim border.
 * Drop-in replacement for a solid card container.
 */
@Composable
fun Modifier.glassModule(shape: Shape = GlassShapes.module): Modifier {
    val t = LocalGlassTones.current
    return this
        .clip(shape)
        .background(t.fill)
        .glassHighlight(shape, t.highlight)
        .border(1.dp, glassRimBrush(t), shape)
}

/**
 * Glass chrome for floating surfaces (the navigation island, the live
 * status pill): a denser fill than the modules plus the same highlight and
 * rim, with an optional long shadow.
 *
 * v1.0.26: [fallbackColor] - ZedSecure's reduced-transparency ladder. The
 * glass fill needs something worth showing through it; on true-black AMOLED
 * or wherever translucency would read as a grey veil, the chrome falls back
 * to this solid ink and keeps every other glass cue (rim, highlight,
 * shadow), exactly the fallback GlassKit.kt paints when the backdrop is
 * missing.
 */
@Composable
fun Modifier.glassChrome(
    shape: Shape = GlassShapes.capsule,
    elevated: Boolean = false,
    fallbackColor: Color? = null,
): Modifier {
    val t = LocalGlassTones.current
    val scheme = MaterialTheme.colorScheme
    // Solid fallback: AMOLED true black keeps a confident opaque island
    // (ZedSecure's reduced-transparency ladder); every other theme gets
    // the real translucent chrome - dark frost on dark, white frost on
    // light, exactly the iOS tab bar language.
    val amoled = scheme.background.luminance() < 0.02f
    val fill = if (amoled && fallbackColor != null) fallbackColor else t.chrome
    val shadowPart = if (elevated) {
        Modifier.shadow(14.dp, shape, ambientColor = t.shadow, spotColor = t.shadow)
    } else {
        Modifier
    }
    return this
        .then(shadowPart)
        .clip(shape)
        .background(fill)
        .glassHighlight(shape, t.highlight)
        .border(1.dp, glassRimBrush(t), shape)
}

/** Soft ellipse glow used by the wallpaper. */
private fun DrawScope.ellipseGlow(cx: Float, cy: Float, rx: Float, ry: Float, color: Color) {
    val radiusX = size.width * rx
    val radiusY = size.height * ry
    if (radiusX <= 0f || radiusY <= 0f) return
    val center = Offset(size.width * cx, size.height * cy)
    scale(scaleX = radiusX / radiusY, scaleY = 1f, pivot = center) {
        drawCircle(
            Brush.radialGradient(
                0f to color,
                0.72f to color.copy(alpha = 0f),
                center = center,
                radius = radiusY,
            ),
            radius = radiusY,
            center = center,
        )
    }
}

/**
 * The app wallpaper: a vertical gradient of the page colour with two accent
 * glow ellipses (primary top-right, tertiary bottom-left) and a faint third
 * bloom - ZedSecure's Glass wallpapers are exactly this shape (a vertical
 * gradient plus two soft radial glows), so every translucent surface has
 * something worth showing through it.
 */
@Composable
fun GlassWallpaper(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val glowA = scheme.primary.copy(alpha = if (dark) 0.34f else 0.22f)
    val glowB = scheme.tertiary.copy(alpha = if (dark) 0.22f else 0.15f)
    val glowC = scheme.secondary.copy(alpha = if (dark) 0.14f else 0.10f)
    val top = lerp(scheme.background, scheme.primary, if (dark) 0.12f else 0.05f)
    val bottom = if (dark) {
        lerp(scheme.background, Color.Black, 0.45f)
    } else {
        lerp(scheme.background, Color.White, 0.35f)
    }
    Box(modifier.drawBehind {
        drawRect(Brush.verticalGradient(listOf(top, bottom)))
        ellipseGlow(0.78f, 0.10f, 0.95f, 0.50f, glowA)
        ellipseGlow(0.10f, 0.72f, 0.85f, 0.46f, glowB)
        ellipseGlow(0.44f, 0.46f, 0.75f, 0.34f, glowC)
    })
}
