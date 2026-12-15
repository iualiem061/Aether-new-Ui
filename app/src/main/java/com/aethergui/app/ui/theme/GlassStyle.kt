package com.aethergui.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/**
 * Liquid Glass design language, ported from the reference client's glass kit:
 * a soft gradient wallpaper with two accent glows, translucent modules over
 * it, a bright rim along the top edge fading out to the sides, and a hairline
 * highlight under the top border. Everything derives from the active colour
 * scheme, so each accent keeps its own atmosphere.
 */
object GlassShapes {
    val module = RoundedCornerShape(28.dp)
    val cell = RoundedCornerShape(24.dp)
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

val LocalGlassTones = staticCompositionLocalOf {
    GlassTones(
        fill = Color(0x661E2230),
        chrome = Color(0x8C16181F),
        rimHi = Color(0x80FFFFFF),
        rimMid = Color(0x14FFFFFF),
        rimLo = Color(0x38FFFFFF),
        highlight = Color(0x2EFFFFFF),
        shadow = Color(0x66000000),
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
 * Glass chrome for floating surfaces (the navigation bar): a denser fill than
 * the modules plus the same highlight and rim, with an optional shadow.
 */
@Composable
fun Modifier.glassChrome(
    shape: Shape = GlassShapes.capsule,
    elevated: Boolean = false,
): Modifier {
    val t = LocalGlassTones.current
    val shadowPart = if (elevated) {
        Modifier.shadow(12.dp, shape, ambientColor = t.shadow, spotColor = t.shadow)
    } else {
        Modifier
    }
    return this
        .then(shadowPart)
        .clip(shape)
        .background(t.chrome)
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
 * bloom. Placed behind the content in AppRoot so every translucent surface
 * has something worth showing through it.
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
