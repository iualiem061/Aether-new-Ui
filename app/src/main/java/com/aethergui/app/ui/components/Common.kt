@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.aethergui.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Inbox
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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aethergui.app.R
import com.aethergui.app.core.Method
import com.aethergui.app.core.ScanMode
import com.aethergui.app.core.SpeedSample
import com.aethergui.app.core.methodLabel
import com.aethergui.app.ui.motion.DigitRoll
import com.aethergui.app.ui.motion.accordionEnter
import com.aethergui.app.ui.motion.accordionExit
import com.aethergui.app.ui.motion.motionSpec
import com.aethergui.app.ui.motion.popEntrance
import com.aethergui.app.ui.motion.rememberAnimatedFloat
import com.aethergui.app.ui.motion.rememberAnimatedFloatState
import com.aethergui.app.ui.motion.animateContentSizeSoft
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.motion.rememberSoftBreathing
import com.aethergui.app.ui.motion.rememberSoftBreathingState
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
        // Premium detail: the gradient dash opens every section title,
        // the fading rule closes the row - same voice in every tab.
        PremiumTick()
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            softWrap = true,
            // No weight: the title keeps its full intrinsic width (never
            // compressed by the hairline, which takes only what is left).
            modifier = Modifier,
        )
        if (count != null) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.premiumEdge(CircleShape),
            ) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        PremiumHairline(Modifier.weight(1f))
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
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp).softAppear(rise = 8.dp)) {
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
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp).softAppear(rise = 8.dp)) {
        val headerInteraction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        Surface(
            onClick = { expanded = !expanded },
            shape = androidx.compose.foundation.shape.RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .premiumFinish(androidx.compose.foundation.shape.RoundedCornerShape(32.dp))
                .premiumEdge(androidx.compose.foundation.shape.RoundedCornerShape(32.dp))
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
                            .softPopOnChange(key = expanded, scale = 1.08f)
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
            enter = accordionEnter(),
            exit = accordionExit(),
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
    val rowInteraction = androidx.compose.runtime.remember { MutableInteractionSource() }
    Surface(
        modifier = modifier.fillMaxWidth().premiumFinish(shape).premiumEdge(shape).animateContentSizeSoft().let { m ->
            if (onClick != null) {
                m.softPressed(rowInteraction, pressedScale = 0.98f)
                    .clickable(
                        interactionSource = rowInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = onClick,
                    )
            } else {
                m
            }
        },
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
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
    // Header compression fix: the title must stay on ONE line in EN and FA
    // next to up to four action circles. The row gives the title every dp it
    // can (16dp page padding, 6dp gaps) and the type steps down one notch
    // on narrow phones instead of wrapping/compressing ("Locations" /
    // «مکان‌ها» squeezed into two lines beside the icons).
    val narrow = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 380
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .softAppear(rise = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        leading?.invoke()
        // Premium detail: a short vertical gradient tick anchors the
        // page title, mirroring the section dash below it.
        Box(
            Modifier
                .width(4.dp)
                .height(26.dp)
                .clip(CircleShape)
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
                        ),
                    ),
                ),
        )
        Text(
            text = title,
            style = if (narrow) {
                MaterialTheme.typography.headlineSmallEmphasized
            } else {
                MaterialTheme.typography.headlineMediumEmphasized
            },
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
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
            .premiumFinish(MaterialTheme.shapes.extraLarge)
            .premiumEdge(MaterialTheme.shapes.extraLarge)
            .premiumSheenOnce(MaterialTheme.shapes.extraLarge, key = emphasized),
        shape = MaterialTheme.shapes.extraLarge,
        color = if (emphasized) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            // Auto-fit: a long reading ("18.7 MB" at 40sp) must shrink
            // inside its half-width tile, never spill past the card.
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val base = if (emphasized) {
                    AetherTextStyles.numeralMedium
                } else {
                    AetherTextStyles.numeralSmall
                }
                val fitted = (maxWidth.value / (value.length * 0.60f))
                    .coerceAtMost(base.fontSize.value)
                    .coerceAtLeast(15f)
                DigitRoll(
                text = value,
                style = base.copy(fontSize = fitted.sp, lineHeight = (fitted * 1.1f).sp)
                    .copy(
                        color = if (emphasized) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    ),
                contentDescription = value,
                )
            }
            Text(
                text = label,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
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
    icon: ImageVector = Icons.Rounded.Inbox,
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
                .background(
                    androidx.compose.ui.graphics.Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.secondaryContainer,
                        ),
                    ),
                )
                .premiumFinish(shapeSeat)
                .premiumEdge(shapeSeat, strength = 0.7f),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon, contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                modifier = Modifier.size(40.dp),
            )
        }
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
    val breath = rememberSoftBreathingState(periodMillis = 2600, active = pulse, parked = 0f)
    Surface(
        modifier = modifier.premiumEdge(CircleShape),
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
                    .graphicsLayer { val s = 1f + 0.8f * breath.value; scaleX = s; scaleY = s }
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
    val breath = rememberSoftBreathingState(periodMillis = 2600, active = active, parked = 0f)
    Surface(
        modifier = modifier.premiumEdge(CircleShape),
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
                    .graphicsLayer { val s = 1f + 0.8f * breath.value; scaleX = s; scaleY = s }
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
    Method.TOR, Method.TOR_ONLY, Method.TOR_REVERSE -> MaterialShapes.Puffy.toShape()
    Method.PSIPHON -> MaterialShapes.Clover4Leaf.toShape()
    Method.PSIPHON_ONLY, Method.PSIPHON_REVERSE -> MaterialShapes.Sunny.toShape()
    Method.ZERO_TRUST -> MaterialShapes.Pill.toShape()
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
    val breath = rememberSoftBreathingState(active = active, parked = 0f)
    val ring = MaterialTheme.colorScheme.primary
    // v1.0.21: on the dark theme each protocol wears its own brand seat -
    // the colour map from the spec; the light theme keeps the container pair.
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    // Original app avatar (Aether-original Common.kt): each method keeps its
    // own distinctive MaterialShapes seat (shapeFor) with a two-letter label,
    // brand seat colours on dark, container pair on light. Not a plain circle.
    val seatBg = if (dark) methodSeat(method).bg else MaterialTheme.colorScheme.secondaryContainer
    val seatFg = if (dark) methodSeat(method).fg else MaterialTheme.colorScheme.onSecondaryContainer
    val seatShape = method.shapeFor()
    Box(
        modifier = modifier
            .softPopOnChange(key = active)
            .graphicsLayer {
                val s = 1f + 0.035f * breath.value
                scaleX = if (active) s else 1f
                scaleY = if (active) s else 1f
            }
            .size(size)
            .clip(seatShape)
            .background(seatBg)
            .premiumEdge(seatShape, strength = if (active) 0f else 0.55f)
            .then(
                if (active) {
                    Modifier.border(
                        width = 2.dp,
                        color = ring.copy(alpha = 0.55f),
                        shape = seatShape,
                    )
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = method.methodLabel.take(2),
            style = MaterialTheme.typography.labelMedium,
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
    val reduced = rememberReducedMotion()
    // The peak scale glides between samples instead of rescaling in one
    // jump, and the curve reveals left-to-right once on entry. Both are
    // draw-phase values; reduce-motion snaps them.
    val rawMax = if (samples.size < 2) {
        1024.0
    } else {
        samples.maxOf { maxOf(it.rxPerSec, it.txPerSec) }.coerceAtLeast(1024.0)
    }
    val animatedMax = rememberAnimatedFloatState(rawMax.toFloat(), label = "chartMax", stiffness = 260f)
    val reveal = androidx.compose.runtime.remember {
        androidx.compose.animation.core.Animatable(if (reduced) 1f else 0f)
    }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (!reduced) {
            reveal.animateTo(
                1f,
                androidx.compose.animation.core.tween(
                    480,
                    easing = androidx.compose.animation.core.FastOutSlowInEasing,
                ),
            )
        }
    }
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(150.dp)
            .semantics { this.contentDescription = description },
    ) {
        if (samples.size < 2) return@Canvas
        val maxVal = animatedMax.value.toDouble().coerceAtLeast(1024.0)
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
        clipRect(
            right = size.width * reveal.value.coerceIn(0f, 1f),
        ) {
            drawPath(fill, lineColor.copy(alpha = 0.14f))
            drawPath(rxPath, lineColor, style = Stroke(width = 3f))
            drawPath(pathOf { it.txPerSec }, secondColor, style = Stroke(width = 2.5f))
        }

        // Live dot on the newest download sample.
        val last = samples.last()
        val c = Offset(xOf(samples.size - 1), yOf(last.rxPerSec))
        drawCircle(lineColor.copy(alpha = 0.25f * reveal.value), radius = 9f, center = c)
        drawCircle(lineColor.copy(alpha = reveal.value.coerceIn(0f, 1f)), radius = 4.5f, center = c)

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

/**
 * The app toggle: M3 switch metrics (52x32 track, growing thumb) with the
 * motion owned here so every toggle in the app glides the same way - thumb
 * travel, track colour and thumb size on one no-bounce spring, a soft press
 * squeeze, and an instant snap under reduce-motion (the stock Switch keeps
 * animating even when the person turned animations off). Transform/colour
 * only; semantics stay a real switch for accessibility.
 */
@Composable
fun AetherSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val reduced = rememberReducedMotion()
    val scheme = MaterialTheme.colorScheme
    // Pure-black dark: checked switch is a white track with a black thumb
    // (reference selected segment); light keeps the blue accent switch.
    val dark = scheme.background.luminance() < 0.5f
    val interaction = androidx.compose.runtime.remember { MutableInteractionSource() }
    val trackColor by animateColorAsState(
        targetValue = when {
            checked && enabled && dark -> Color.White
            checked && enabled -> scheme.primary
            checked -> scheme.onSurface.copy(alpha = 0.28f)
            enabled -> scheme.surfaceContainerHighest
            else -> scheme.onSurface.copy(alpha = 0.08f)
        },
        animationSpec = motionSpec(reduced, stiffness = 520f),
        label = "switchTrack",
    )
    val thumbColor by animateColorAsState(
        targetValue = when {
            checked && enabled && dark -> Color.Black
            checked && enabled -> scheme.onPrimary
            checked -> scheme.onSurface.copy(alpha = 0.55f)
            enabled -> scheme.outline
            else -> scheme.onSurface.copy(alpha = 0.38f)
        },
        animationSpec = motionSpec(reduced, stiffness = 520f),
        label = "switchThumb",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            checked -> Color.Transparent
            enabled -> scheme.outline
            else -> scheme.onSurface.copy(alpha = 0.22f)
        },
        animationSpec = motionSpec(reduced, stiffness = 520f),
        label = "switchBorder",
    )
    // Thumb travel 0..1; read in graphicsLayer so frames skip recomposition.
    val travel = rememberAnimatedFloatState(
        target = if (checked) 1f else 0f,
        label = "switchTravel",
        stiffness = 520f,
    )
    val density = androidx.compose.ui.platform.LocalDensity.current
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current ==
        androidx.compose.ui.unit.LayoutDirection.Rtl
    Box(
        modifier = modifier
            .size(width = 52.dp, height = 48.dp)
            .softPressed(interaction, pressedScale = 0.94f)
            .toggleable(
                value = checked,
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(vertical = 8.dp)
            .clip(CircleShape)
            .background(trackColor)
            .border(2.dp, borderColor, CircleShape),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .padding(start = 4.dp)
                .graphicsLayer {
                    // 52 - 4*2 padding/border room - 24 thumb = 20dp travel.
                    // Scale (16dp -> 24dp look) instead of size: no relayout.
                    val dx = with(density) { 20.dp.toPx() } * travel.value
                    translationX = if (rtl) -dx else dx
                    val sc = 0.67f + 0.33f * travel.value
                    scaleX = sc
                    scaleY = sc
                }
                .size(24.dp)
                .clip(CircleShape)
                .background(thumbColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = when {
                    !enabled -> scheme.onSurface.copy(alpha = 0.38f)
                    dark -> Color.White
                    else -> scheme.primary
                },
                modifier = Modifier.size(16.dp).graphicsLayer {
                    val p = ((travel.value - 0.45f) / 0.4f).coerceIn(0f, 1f)
                    alpha = p; scaleX = 0.6f + 0.4f * p; scaleY = 0.6f + 0.4f * p
                },
            )
        }
    }
}

/**
 * The app dialog: M3 alert metrics with the entrance owned here - a small
 * scale/fade settle ([popEntrance]) that collapses to instant under
 * reduce-motion, where the stock AlertDialog keeps animating. Same slots
 * every call site already passes.
 */
@Composable
fun AetherAlertDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismissRequest) {
        val dialogShape = androidx.compose.foundation.shape.RoundedCornerShape(32.dp)
        Surface(
            shape = dialogShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .widthIn(min = 280.dp, max = 560.dp)
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .premiumFinish(dialogShape)
                .premiumEdge(dialogShape)
                .premiumSheenOnce(dialogShape)
                .popEntrance(),
        ) {
            Column(Modifier.padding(24.dp)) {
                // Premium detail: the same gradient dash that opens
                // every section title opens the dialog - one voice.
                PremiumTick(width = 28.dp)
                Spacer(Modifier.height(14.dp))
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.material3.LocalContentColor provides
                        MaterialTheme.colorScheme.onSurface,
                ) {
                    Box {
                        androidx.compose.material3.ProvideTextStyle(
                            MaterialTheme.typography.headlineSmall,
                        ) { title() }
                    }
                }
                Spacer(Modifier.height(16.dp))
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.material3.LocalContentColor provides
                        MaterialTheme.colorScheme.onSurfaceVariant,
                ) {
                    Box(
                        Modifier.heightIn(max = 420.dp)
                            .verticalScroll(androidx.compose.foundation.rememberScrollState()),
                    ) {
                        androidx.compose.material3.ProvideTextStyle(
                            MaterialTheme.typography.bodyMedium,
                        ) { text() }
                    }
                }
                Spacer(Modifier.height(24.dp))
                androidx.compose.foundation.layout.FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    dismissButton?.invoke()
                    confirmButton()
                }
            }
        }
    }
}

/** Localized scan-mode label (the core arg spelling stays in AetherArgs). */
val ScanMode.labelRes: Int
    get() = when (this) {
        ScanMode.TURBO -> R.string.scan_turbo
        ScanMode.BALANCED -> R.string.scan_balanced
        ScanMode.THOROUGH -> R.string.scan_thorough
        ScanMode.VERIFIED, ScanMode.STEALTH -> R.string.scan_verified
        ScanMode.IRONCLAD -> R.string.scan_ironclad
    }
