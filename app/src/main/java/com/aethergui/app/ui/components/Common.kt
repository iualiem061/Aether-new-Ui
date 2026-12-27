@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.aethergui.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aethergui.app.R
import com.aethergui.app.core.Method
import com.aethergui.app.core.SpeedSample
import com.aethergui.app.core.methodLabel
import com.aethergui.app.ui.motion.rememberSoftBreathing
import com.aethergui.app.ui.motion.softAppear
import com.aethergui.app.ui.motion.softFloat
import com.aethergui.app.ui.motion.softPopOnChange
import com.aethergui.app.ui.motion.softPressed
import com.aethergui.app.ui.motion.softPulse
import com.aethergui.app.ui.motion.softSpring
import com.aethergui.app.ui.theme.AetherTextStyles
import com.aethergui.app.ui.theme.NAV_ROUNDNESS_COMPOSE
import com.aethergui.app.ui.theme.aetherModule
import com.aethergui.app.ui.theme.methodSeat

/** Mono eyebrow above sections and groups, per the kit's content voice. */
@Composable
fun SectionEyebrow(text: String, modifier: Modifier = Modifier, count: Int? = null) {
    Row(
        modifier = modifier
            .padding(bottom = 8.dp)
            .softAppear(delayMillis = 40, rise = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            softWrap = true,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (count != null) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
    }
}

/**
 * Settings groups per screen pattern 7: rows stacked 2dp apart with big outer
 * and small inner corners, titled in primary.
 */
@Composable
fun GroupedSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        SectionEyebrow(title)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            content()
        }
    }
}

/**
 * Collapsible settings group, v1.0.13 soft edition: the chevron turns on a
 * gentle spring, the header yields under the finger, and the rows glide in
 * beneath it. The header grows with its text (no fixed height), so every
 * language keeps a comfortable line.
 */
@Composable
fun GroupedAccordionSection(
    title: String,
    modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = false,
    icon: ImageVector? = null,
    badgeColor: Color? = null,
    content: @Composable () -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        val headerInteraction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        Surface(
            onClick = { expanded = !expanded },
            shape = androidx.compose.foundation.shape.RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .softPressed(headerInteraction)
                .semantics { contentDescription = title },
            interactionSource = headerInteraction,
        ) {
            Row(
                Modifier
                    .heightIn(min = 72.dp)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icon != null) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(badgeColor ?: MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    // Standard start alignment: right edge in Persian/Arabic,
                    // left edge in English - never centre, never forced.
                    // No maxLines: Persian group names wrap, never truncate.
                    modifier = Modifier.weight(1f),
                )
                // v1.0.15: the chevron swings past its target and settles -
                // the expressive version of "expand".
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    com.aethergui.app.ui.motion.ExpandableChevron(
                        expanded = expanded,
                        modifier = Modifier,
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(
                androidx.compose.animation.core.spring(
                    dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
                    stiffness = 380f,
                ),
            ) + fadeIn(androidx.compose.animation.core.tween(180)),
            exit = shrinkVertically(androidx.compose.animation.core.tween(200)) + fadeOut(androidx.compose.animation.core.tween(140)),
        ) {
            Column(
                Modifier.padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                content()
            }
        }
    }
}

/** A single grouped row; [position] controls which corners stay round. */
@Composable
fun GroupedRow(
    modifier: Modifier = Modifier,
    position: RowPosition = RowPosition.MIDDLE,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    // Board language: every row is its own soft pill card (32dp), separated
    // by the accordion's 8dp gap - no compressed grouped slab.
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(32.dp)
    Surface(
        modifier = modifier.fillMaxWidth().let { m ->
            if (onClick != null) m.clickable(onClick = onClick) else m
        },
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(
            Modifier
                .heightIn(min = 56.dp)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            contentAlignment = Alignment.CenterStart,
        ) { content() }
    }
}

enum class RowPosition { TOP, MIDDLE, BOTTOM, SOLO }

/**
 * The v1.0.19 round title bar, on request ("I want it round like before -
 * even the top bar that carries the page title"). One floating rounded
 * slab per page, in the same shape language as the floating bottom bar, so
 * the top and the bottom of every page finally speak the same design:
 * the aurora tonal surface with its hairline top rim, an optional leading
 * seat (the back arrow on sub-screens), the title in the expressive
 * headline, and the page's actions parked at the far end.
 */
@Composable
fun FloatingTitleBar(
    title: String,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    actions: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .softAppear(rise = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        leading?.invoke()
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMediumEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            // Wrap instead of truncating: long Persian titles keep every word
            // even at 320dp next to the action circles.
            modifier = Modifier.weight(1f),
        )
        actions?.invoke()
    }
}

/** One number plus a label, screen pattern "stats": 2-4 tiles, one strong tone max. The number pops softly whenever its value changes. */
@Composable
fun StatTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    appearDelayMillis: Int = 0,
) {
    Surface(
        modifier = modifier
            .softAppear(delayMillis = appearDelayMillis, rise = 8.dp)
            .softPopOnChange(key = value, scale = 1.02f),
        shape = MaterialTheme.shapes.extraLarge,
        color = if (emphasized) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                text = value,
                style = if (emphasized) AetherTextStyles.numeralMedium else AetherTextStyles.numeralSmall,
                color = if (emphasized) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Start,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (emphasized) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Empty state per the "States" rules: a library shape in a tonal container, a
 * sentence that says what goes here, and the main action as a filled button.
 */
@Composable
fun EmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    shapeSeat: androidx.compose.ui.graphics.Shape = MaterialShapes.SoftBurst.toShape(),
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp)
            .softAppear(rise = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .softFloat()
                .clip(shapeSeat)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {}
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 20.dp),
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        action?.let {
            Box(Modifier.padding(top = 20.dp)) { it() }
        }
    }
}

/** Mono status pill with a dot, per "Badges and value pills"; [pulse] makes the dot breathe (live states). */
@Composable
fun StatusBadge(text: String, color: Color, modifier: Modifier = Modifier, pulse: Boolean = false) {
    val breath = if (pulse) rememberSoftBreathing(periodMillis = 2600) else 0f
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = color.copy(alpha = 0.14f),
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                Modifier
                    .size(6.dp)
                    .graphicsLayer { val s = 1f + 0.8f * breath; scaleX = s; scaleY = s }
                    .clip(CircleShape)
                    .background(color),
            )
            Text(text, style = AetherTextStyles.dataSmall, color = color)
        }
    }
}

/**
 * The WARP state chip, v1.0.18. The exit card used to squeeze the mixed-script
 * "WARP فعال" into one mono-styled token beside the country name, and on a
 * narrow screen the last chip in the row was crushed - the Latin brand word
 * came out compacted. Here "WARP" renders as its own strict-LTR token next
 * to the localized word, with real spacing between the two, and the chip
 * sits on its own centred line so it always has room.
 */
@Composable
fun WarpStatusBadge(active: Boolean, modifier: Modifier = Modifier) {
    val color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    val breath = if (active) rememberSoftBreathing(periodMillis = 2600) else 0f
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = color.copy(alpha = 0.14f),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                Modifier
                    .size(6.dp)
                    .graphicsLayer { val s = 1f + 0.8f * breath; scaleX = s; scaleY = s }
                    .clip(CircleShape)
                    .background(color),
            )
            Text(
                text = "WARP",
                style = AetherTextStyles.ltrDataSmall,
                color = color,
            )
            Text(
                text = stringResource(if (active) R.string.warp_word_on else R.string.warp_word_off),
                style = MaterialTheme.typography.labelMedium,
                color = color,
            )
        }
    }
}

/** Library shape seat per method; each kind of thing keeps its own shape. */
@Composable
fun Method.shapeFor(): androidx.compose.ui.graphics.Shape = when (this) {
    Method.MASQUE -> MaterialShapes.Pill.toShape()
    Method.WG -> MaterialShapes.Arrow.toShape()
    Method.GOOL -> MaterialShapes.Cookie9Sided.toShape()
    Method.GOOL_CLASSIC -> MaterialShapes.Clover8Leaf.toShape()
    Method.MIM -> MaterialShapes.SoftBurst.toShape()
    Method.TOR -> MaterialShapes.Puffy.toShape()
    Method.PSIPHON -> MaterialShapes.Clover4Leaf.toShape()
    Method.PSIPHON_ONLY -> MaterialShapes.Sunny.toShape()
    // v1.0.20: real servers get the classic shield seat.
    // v1.0.22: the two new Xray protocols keep it.
    Method.VLESS, Method.TROJAN, Method.VMESS, Method.SS, Method.HYSTERIA2 ->
        MaterialShapes.Pill.toShape()
}

/**
 * The config profile icon, v1.0.13 soft edition. When [active] the avatar
 * breathes: a slow scale swell plus a glowing ring in the theme primary that
 * softly pulses, and a one-time pop greets the activation itself. Inactive
 * avatars stay perfectly still.
 */
@Composable
fun MethodAvatar(method: Method, size: Dp, modifier: Modifier = Modifier, active: Boolean = false) {
    val breath = if (active) rememberSoftBreathing() else 0f
    val ring = MaterialTheme.colorScheme.primary
    // v1.0.21: on the dark theme each protocol wears its own brand seat -
    // the colour map from the spec; the light theme keeps the container pair.
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    // Board: a saturated circular badge in both themes (method seat colours),
    // white initial - the shape-system's circle, not a flag or a blob seat.
    val seatBg = if (active) Color.White else methodSeat(method).bg
    val seatFg = if (active) methodSeat(method).bg else Color.White
    Box(
        modifier = modifier
            .softPopOnChange(key = active)
            .graphicsLayer {
                val s = 1f + 0.035f * breath
                scaleX = if (active) s else 1f
                scaleY = if (active) s else 1f
            }
            .size(size)
            .clip(CircleShape)
            .background(seatBg)
            .then(
                if (active) {
                    Modifier.border(
                        width = 2.dp,
                        color = ring.copy(alpha = softPulse(breath, floor = 0.35f)),
                        shape = CircleShape,
                    )
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = method.methodLabel.take(1),
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = seatFg,
            maxLines = 1,
        )
    }
}

/**
 * Dual-series throughput chart drawn with plain Canvas: download in primary,
 * upload in tertiary, a soft gradient under the download series, a live dot
 * at the newest point and a quiet max-value caption on the right. The
 * curves are smoothed with quadratic segments, and the whole draw is O(n)
 * over at most 120 samples so it stays smooth on weak phones.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SpeedChart(
    samples: List<SpeedSample>,
    modifier: Modifier = Modifier,
    lineColor: Color = MaterialTheme.colorScheme.primary,
    secondColor: Color = MaterialTheme.colorScheme.tertiary,
    gridColor: Color = MaterialTheme.colorScheme.outlineVariant,
    description: String = "",
    showMaxLabel: Boolean = true,
) {
    val captionColor = MaterialTheme.colorScheme.onSurfaceVariant
    val captionStyle = androidx.compose.ui.text.TextStyle(fontSize = 9.sp, fontFamily = null)
    val textMeasurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 8)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(150.dp)
            .semantics { this.contentDescription = description },
    ) {
        if (samples.size < 2) return@Canvas
        val maxVal = (samples.maxOf { maxOf(it.rxPerSec, it.txPerSec) }).coerceAtLeast(1024.0)
        fun yOf(v: Double) = size.height - (v / maxVal * size.height * 0.9f).toFloat() - size.height * 0.05f
        fun xOf(i: Int) = size.width * i.toFloat() / (samples.size - 1).toFloat()

        // Quiet horizontal guides at quarters.
        for (q in 1..3) {
            val y = size.height * q / 4f
            drawLine(gridColor.copy(alpha = 0.4f), Offset(0f, y), Offset(size.width, y), 1f)
        }

        // Smooth curve through the points (quadratic midpoints).
        fun pathOf(pick: (SpeedSample) -> Double): Path {
            val path = Path()
            val pts = samples.mapIndexed { i, s -> Offset(xOf(i), yOf(pick(s))) }
            path.moveTo(pts.first().x, pts.first().y)
            for (i in 1 until pts.size) {
                val mid = Offset((pts[i - 1].x + pts[i].x) / 2f, (pts[i - 1].y + pts[i].y) / 2f)
                path.quadraticBezierTo(pts[i - 1].x, pts[i - 1].y, mid.x, mid.y)
            }
            path.lineTo(pts.last().x, pts.last().y)
            return path
        }

        val rxPath = pathOf { it.rxPerSec }
        val fill = Path().apply {
            addPath(rxPath)
            lineTo(xOf(samples.size - 1), size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(fill, lineColor.copy(alpha = 0.14f))
        drawPath(rxPath, lineColor, style = Stroke(width = 3f))
        drawPath(pathOf { it.txPerSec }, secondColor, style = Stroke(width = 2.5f))

        // Live dot on the newest download sample.
        val last = samples.last()
        val c = Offset(xOf(samples.size - 1), yOf(last.rxPerSec))
        drawCircle(lineColor.copy(alpha = 0.25f), radius = 9f, center = c)
        drawCircle(lineColor, radius = 4.5f, center = c)

        if (showMaxLabel) {
            // Quiet caption of the chart's peak scale, top-right.
            val units = arrayOf("", "K", "M", "G")
            var exp = 0
            var scaled = maxVal
            while (scaled >= 1024.0 && exp < units.size - 1) {
                scaled /= 1024.0; exp++
            }
            val caption = textMeasurer.measure(
                "${"%.0f".format(scaled)}${units[exp]}B/s",
                captionStyle.copy(color = captionColor),
            )
            drawText(
                caption,
                topLeft = Offset(size.width - caption.size.width - 2f, 4f),
            )
        }
    }
}
