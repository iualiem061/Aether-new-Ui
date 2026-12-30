package com.aethergui.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.core.BatteryGuard
import com.aethergui.app.ui.motion.motionSpec
import com.aethergui.app.ui.motion.rememberReducedMotion

/**
 * Premium clean details layer (visual only, no new data, no new text):
 * one shared vocabulary of quiet finishing touches used across Home,
 * Configs, Logs, Settings, Stats and the editor so every section reads
 * as the same commercial product:
 *
 *  - [premiumEdge]: a static diagonal gradient hairline (light catches
 *    the top-start corner, fades through the outline tone, and lands in
 *    a whisper of the accent at the foot). Drawn once per size change
 *    via drawWithCache - zero per-frame cost. In Noir the accent is
 *    white, so the edge stays monochrome silver; in light mode it is a
 *    soft grey-to-accent line; in dark it lifts the card off the page.
 *  - [PremiumTick]: the small gradient dash that opens a section title,
 *    drawing itself in once (one-shot, then still forever).
 *  - [PremiumHairline]: a fading rule that closes a section title row.
 *  - [premiumSheenOnce]: a single light sweep when a surface first
 *    appears / its key changes - never a perpetual loop.
 *  - [premiumFinish]: a static tonal falloff (light resting on the top
 *    face, a whisper of accent at the foot) so flat container fills
 *    read as one finished material instead of plain slabs.
 *
 * Battery contract: every animated detail here is one-shot, and even
 * that one shot is skipped (snapped to its resting frame) when
 * [rememberAmbientAllowed] is false - reduce-motion, the system
 * animator scale at zero, the app battery-saver setting, OR the
 * BatteryGuard verdict (system power saver / low battery) regardless
 * of the app setting. Nothing in this file runs a clock at rest.
 */

/** True only while a decorative animation may run at all. */
@Composable
fun rememberAmbientAllowed(): Boolean {
    val reduced = rememberReducedMotion()
    val batteryStill by BatteryGuard.active.collectAsStateWithLifecycle()
    return !reduced && !batteryStill
}

/**
 * The gradient hairline edge. [strength] scales the whole line's alpha
 * (the active config row fades its edge out as its gradient fades in).
 * Replaces a flat 1dp outlineVariant border; do not stack both.
 */
@Composable
fun Modifier.premiumEdge(shape: Shape, strength: Float = 1f): Modifier {
    val scheme = MaterialTheme.colorScheme
    val hi = lerp(scheme.outlineVariant, scheme.onSurface, 0.42f)
    val mid = scheme.outlineVariant
    val lo = lerp(scheme.outlineVariant, scheme.primary, 0.28f)
    val alpha = strength.coerceIn(0f, 1f)
    if (alpha <= 0.01f) return this
    return drawWithCache {
        val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
        val brush = Brush.linearGradient(
            0f to hi.copy(alpha = alpha),
            0.38f to mid.copy(alpha = alpha),
            0.72f to mid.copy(alpha = alpha * 0.82f),
            1f to lo.copy(alpha = alpha),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        )
        val stroke = 1.dp.toPx()
        onDrawWithContent {
            drawContent()
            drawPath(path, brush, style = Stroke(width = stroke))
        }
    }
}

/**
 * Static premium finish for a card surface: a barely-there vertical
 * tonal gradient clipped to [shape] - top face catches the light,
 * foot settles into a whisper of the accent (silver in Noir, where
 * the accent is white). Painted once per size via drawWithCache;
 * no clock, no blur, safe to stack over any container fill. Apply
 * AFTER the background/clip and BEFORE content padding so the
 * falloff covers the whole card, not just the text block.
 */
@Composable
fun Modifier.premiumFinish(shape: Shape, strength: Float = 1f): Modifier {
    val scheme = MaterialTheme.colorScheme
    val s = strength.coerceIn(0f, 1f)
    if (s <= 0.01f) return this
    val top = scheme.onSurface.copy(alpha = 0.045f * s)
    val foot = scheme.primary.copy(alpha = 0.030f * s)
    return drawWithCache {
        val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
        val brush = Brush.verticalGradient(
            0f to top,
            0.42f to Color.Transparent,
            1f to foot,
        )
        onDrawWithContent {
            drawContent()
            clipPath(path) { drawRect(brush) }
        }
    }
}

/** The section-title dash: accent gradient, draws in once, then still. */
@Composable
fun PremiumTick(modifier: Modifier = Modifier, width: Dp = 18.dp) {
    val allowed = rememberAmbientAllowed()
    val scheme = MaterialTheme.colorScheme
    // Start collapsed only when the one-shot may actually play; under
    // reduce-motion / battery guard the resting dash is simply there.
    var target by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(if (allowed) 0.dp else width)
    }
    LaunchedEffect(allowed, width) { target = width }
    val shown by animateDpAsState(
        targetValue = target,
        animationSpec = motionSpec(reduced = !allowed, stiffness = 300f),
        label = "premiumTick",
    )
    Box(
        modifier
            .width(shown)
            .height(3.dp)
            .clip(CircleShape)
            .background(
                Brush.horizontalGradient(
                    listOf(scheme.primary, scheme.primary.copy(alpha = 0.35f)),
                ),
            ),
    )
}

/** A 1dp rule that fades out toward the end edge (RTL-safe: gradient
 *  follows the layout direction because Row places it after the title
 *  and the brush is drawn start-to-end in local coordinates; the fade
 *  direction flips with the row order, which is the desired mirror). */
@Composable
fun PremiumHairline(modifier: Modifier = Modifier) {
    val outline = MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier
            .height(1.dp)
            .background(
                Brush.horizontalGradient(
                    listOf(outline.copy(alpha = 0.9f), outline.copy(alpha = 0f)),
                ),
            ),
    )
}

/**
 * One light sweep across a surface when it first appears or [key]
 * changes, then nothing - the premium "arrival" without a perpetual
 * clock. Skipped entirely (resting frame, no sweep) when ambient
 * motion is not allowed.
 */
@Composable
fun Modifier.premiumSheenOnce(shape: Shape, key: Any? = Unit): Modifier {
    val allowed = rememberAmbientAllowed()
    val sheen = MaterialTheme.colorScheme.onSurface
    val progress = remember { Animatable(1f) }
    LaunchedEffect(key, allowed) {
        if (!allowed) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        progress.snapTo(0f)
        progress.animateTo(1f, tween(durationMillis = 750, easing = FastOutSlowInEasing))
    }
    return drawWithContent {
        drawContent()
        val p = progress.value
        if (p < 1f) {
            val band = size.width * 0.45f
            val startX = -band + (size.width + band * 2f) * p
            val path = Path().apply {
                addOutline(shape.createOutline(size, layoutDirection, this@drawWithContent))
            }
            clipPath(path) {
                drawRect(
                    brush = Brush.linearGradient(
                        0f to Color.Transparent,
                        0.5f to sheen.copy(alpha = 0.07f),
                        1f to Color.Transparent,
                        start = Offset(startX, 0f),
                        end = Offset(startX + band, size.height),
                    ),
                )
            }
        }
    }
}

/**
 * The app menu, premium edition: every popup menu (config actions,
 * sort, source actions, quick switcher) shares one surface - 26dp
 * corners, container tone, gradient hairline edge, one sheen on open -
 * instead of the stock small-radius Material menu that read as the old
 * design next to the premium cards. Items stagger in once (transform /
 * alpha only, capped delay, snapped under reduce-motion / battery
 * guard via [rememberAmbientAllowed]); nothing loops at rest.
 */
@Composable
fun PremiumDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(26.dp)
    androidx.compose.material3.DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        shape = shape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 0.dp,
        shadowElevation = 12.dp,
        modifier = modifier
            .premiumFinish(shape)
            .premiumEdge(shape)
            .premiumSheenOnce(shape, key = expanded),
        content = content,
    )
}

/**
 * One premium menu row: icon in a soft circular seat, label, optional
 * trailing check for the selected entry, error tone for destructive
 * actions. [index] drives the one-shot stagger (30 ms steps, capped);
 * reduce-motion / battery guard shows the resting row immediately.
 */
@Composable
fun PremiumMenuItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    index: Int = 0,
    selected: Boolean = false,
    destructive: Boolean = false,
    subtitle: String? = null,
    icon: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val allowed = rememberAmbientAllowed()
    val fg = if (destructive) scheme.error else scheme.onSurface
    androidx.compose.material3.DropdownMenuItem(
        text = {
            androidx.compose.foundation.layout.Column {
                androidx.compose.material3.Text(
                    text = text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = fg,
                    // Menu labels breathe: never squeezed against the
                    // seat/check, long names wrap instead of clipping.
                    softWrap = true,
                )
                if (!subtitle.isNullOrBlank()) {
                    androidx.compose.material3.Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        },
        leadingIcon = icon?.let {
            {
                Box(
                    Modifier
                        .width(36.dp)
                        .height(36.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                destructive -> scheme.errorContainer.copy(alpha = 0.55f)
                                selected -> scheme.primaryContainer
                                else -> scheme.surfaceContainer
                            },
                        ),
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                ) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        androidx.compose.material3.LocalContentColor provides
                            if (destructive) scheme.error else scheme.onSurfaceVariant,
                    ) { it() }
                }
            }
        },
        trailingIcon = if (selected) {
            {
                androidx.compose.material3.Icon(
                    androidx.compose.material.icons.Icons.Rounded.Check,
                    contentDescription = null,
                    tint = scheme.primary,
                )
            }
        } else {
            null
        },
        onClick = onClick,
        modifier = modifier
            .background(
                if (selected) scheme.primaryContainer.copy(alpha = 0.35f)
                else Color.Transparent,
            )
            .then(
                if (allowed) {
                    Modifier.premiumMenuStagger(index)
                } else {
                    Modifier
                },
            ),
    )
}

/** One-shot staggered rise for menu rows; never a loop. */
@Composable
private fun Modifier.premiumMenuStagger(index: Int): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(index) {
        kotlinx.coroutines.delay((index.coerceIn(0, 8) * 30).toLong())
        progress.animateTo(1f, tween(durationMillis = 220, easing = FastOutSlowInEasing))
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    return graphicsLayer {
        alpha = 0.35f + 0.65f * progress.value
        translationY = with(density) { (1f - progress.value) * 6.dp.toPx() }
    }
}
