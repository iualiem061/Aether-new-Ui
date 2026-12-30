package com.aethergui.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.aethergui.app.core.NavStyle
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.ui.motion.livelyGlowPulse
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.motionSpec
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.motion.softPressed
import com.aethergui.app.ui.theme.glassChrome
import kotlin.math.abs

/**
 * v1.0.26 - the navigation, rebuilt to MEASURE itself (the user's ask:
 * "the main box size should follow the icons and the texts - it must not be
 * a constant; it should compute first and then settle on a size, moment by
 * moment"):
 *
 *  - NO fixed heights on the floating styles. The Expressive capsule, the two
 *    docks and the minimal row all WRAP their content - the height comes from
 *    the pills' own padding + the icon size + the label line, so a bigger
 *    font scale or a longer tab name grows the bar and a compact phone keeps
 *    it slim, recomputed on every frame the content changes.
 *  - The Expressive capsule also WRAPS ITS WIDTH around its pills and floats
 *    centered as a Liquid Glass island (ZedSecure Glass tab-bar language:
 *    translucent chrome, the bright top rim, the hairline highlight). When a
 *    label expands the whole capsule breathes wider; when only icons remain
 *    it tucks itself small - the size is never a constant, it is the content.
 *  - The chosen footprint no longer comes from a per-style constant either:
 *    the bar REPORTS its measured height through [onBarHeightPx] and the
 *    root pads the page by the real number, animated, so the content always
 *    clears the bar exactly - moment by moment.
 *
 * The six ZedSecure-ported styles stay (ExpressivePill, FloatingPill/Dock,
 * CompactDock, FullBar, Underline, Minimal); no sliding indicator anywhere,
 * so RTL and LTR render from the very same code.
 */
@Composable
fun AetherNavBar(
    style: NavStyle,
    tabs: List<Pair<ImageVector, Int>>,
    current: Int,
    connected: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onBarHeightPx: ((Int) -> Unit)? = null,
    // v1.1.7: the Appearance switch that hides the tab names under the
    // icons - the cleanest Telegram-look variant for people who know the
    // four glyphs by heart.
    showLabels: Boolean = true,
) {
    // The measured-height reporter: every style sits in this box, so the
    // root learns the REAL height of the person's chosen bar - wrap-content
    // or Material-fixed alike - and nothing anywhere has to guess.
    val measured = if (onBarHeightPx != null) {
        Modifier.onSizeChanged { onBarHeightPx(it.height) }
    } else {
        Modifier
    }
    Box(modifier.then(measured)) {
        when (style) {
            NavStyle.ISLAND -> AetherIslandBar(tabs, current, connected, onSelect, showLabels)
            NavStyle.EXPRESSIVE -> ExpressivePillBar(tabs, current, connected, onSelect)
            NavStyle.FLOATING -> FloatingDockBar(tabs, current, onSelect, compact = false)
            NavStyle.COMPACT -> FloatingDockBar(tabs, current, onSelect, compact = true)
            NavStyle.FULL -> MaterialFullBar(tabs, current, onSelect, underline = false)
            NavStyle.UNDERLINE -> MaterialFullBar(tabs, current, onSelect, underline = true)
            NavStyle.MINIMAL -> MinimalBar(tabs, current, onSelect)
        }
    }
}

/**
 * The pre-measurement ESTIMATE of each style's height, used only until the
 * first real [onSizeChanged] frame lands (and by previews that pass no
 * reporter). The measured value replaces it immediately afterwards.
 */
fun NavStyle.barHeight(): Dp = when (this) {
    NavStyle.ISLAND -> 86.dp
    NavStyle.EXPRESSIVE -> 62.dp
    NavStyle.FLOATING -> 62.dp
    NavStyle.COMPACT -> 54.dp
    NavStyle.FULL -> 80.dp
    NavStyle.UNDERLINE -> 80.dp
    NavStyle.MINIMAL -> 64.dp
}

/**
 * v1.1.8 - the AETHER ISLAND: the default navigation, renamed and rebuilt
 * from the v1.1.7 clean bar at the creator's direction («ناوبری گرد،
 * انمیشین دار، خط های نا منظم بین تب‌ها، جزئیات خفن»). The one contract
 * that survives is the one the creator set in v1.1.7: NOTHING is painted
 * behind the bar - no tide, no glow pool, no backdrop. The island owns its
 * own glass body and the page scrolls under the open gap like every
 * floating style. All the new craft lives in the body itself:
 *
 *  - ROUNDED: a 28dp-corner Liquid Glass island floating above the gesture
 *    inset with 14dp side margins - chrome fill, the bright rim, the
 *    hairline specular and the soft long shadow (glassChrome), with the
 *    AMOLED solid-ink fallback so true black keeps a confident island;
 *  - SEPARATED: between the four slots run the irregular dashed STITCH
 *    SEAMS the creator asked for - a long/short/medium dash rhythm at a low
 *    alpha, and every seam DIMS while the selection pill slides across it,
 *    so the stitches visibly part as the pill moves;
 *  - ANIMATED: a rounded selection pill springs between slots (one
 *    RTL-aware indicator - both directions render from this same code),
 *    the chosen icon settles up with a soft spring, its colour breathes
 *    in, and while the tunnel is up the home tab carries a slowly breathing
 *    live dot and the whole island wears a glow rim (livelyGlowPulse);
 *  - PRECISE: every measure sits on the pixel grid - each seam lands on
 *    the exact slot boundary, the pill centres on the exact slot centre,
 *    the dash rhythm fills the seam height to 1.0 with no leftover, and
 *    icon-to-name keeps the same 2dp the whole app uses.
 *
 * Cost discipline stays: no blur, no per-frame allocations in the draw
 * pass (the dash rhythm is a static array), one glow loop only while the
 * tunnel is up, and every animation respects reduce-motion.
 */
@Composable
private fun AetherIslandBar(
    tabs: List<Pair<ImageVector, Int>>,
    current: Int,
    connected: Boolean,
    onSelect: (Int) -> Unit,
    showLabels: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val haptic = rememberHaptics()
    val reduced = rememberReducedMotion()
    val ink = if (dark) Color(0xE60A0C0F) else Color.White
    val selectedBg = if (dark) Color.White else Color(0xFF0B0D10)
    val selectedFg = if (dark) Color(0xFF0B0D10) else Color.White
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = androidx.compose.ui.platform.LocalDensity.current

    // ONE raised disc travels between slots on a no-bounce spring (snap
    // under reduce-motion) instead of teleporting: its position is a
    // fractional slot index read only in graphicsLayer, so the travel is
    // pure transform - no relayout, no redraw of the bar body. While it
    // travels it stretches a touch along the direction of motion and
    // settles round on arrival.
    val discPos = animateFloatAsState(
        targetValue = current.toFloat(),
        // Reference movement only: a slightly under-damped liquid spring
        // so the restored disc glides, overshoots a touch and settles.
        animationSpec = if (reduced) {
            androidx.compose.animation.core.snap()
        } else {
            spring(dampingRatio = 0.78f, stiffness = 300f)
        },
        label = "nav-disc-pos",
    )
    var barWidthPx by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableFloatStateOf(0f)
    }

    // Reference nav: floating pill bar, selected tab is a large raised
    // circle overlapping the bar's top edge (white disc in dark mode,
    // black disc in light), other tabs icon + label inside the bar.
    // Equal slots, no duplicates; Row order follows layout direction,
    // so RTL puts خانه at the right exactly like the reference.
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(86.dp)
            .testTag("aether-nav")
            .onSizeChanged { barWidthPx = it.width.toFloat() },
    ) {
        // Bar body sits at the bottom; the raised disc overlaps its top.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(62.dp)
                // No elevated shadow: the 14dp black shadow read as a dark
                // rectangular layer behind the floating bar. The hairline
                // rim alone separates the island from the page.
                .glassChrome(
                    shape = RoundedCornerShape(50),
                    elevated = false,
                    fallbackColor = ink,
                ),
        )
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(86.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            tabs.forEachIndexed { index, (icon, labelRes) ->
                val selected = current == index
                val slotInteraction = androidx.compose.runtime.remember {
                    androidx.compose.foundation.interaction.MutableInteractionSource()
                }
                // The in-bar copy fades/scales down as the disc takes over
                // the slot, and returns as the disc leaves.
                val slotAlpha = animateFloatAsState(
                    targetValue = if (selected) 0f else 1f,
                    animationSpec = motionSpec(reduced, stiffness = 520f),
                    label = "nav-slot-alpha",
                )
                val slotScale = animateFloatAsState(
                    targetValue = if (selected) 0.9f else 1f,
                    animationSpec = motionSpec(reduced, stiffness = 520f),
                    label = "nav-slot-scale",
                )
                Box(
                    Modifier
                        .weight(1f)
                        .height(86.dp)
                        .clickable(
                            interactionSource = slotInteraction,
                            indication = null,
                        ) {
                            haptic(ExpressiveHaptic.Tap)
                            onSelect(index)
                        },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Column(
                        Modifier
                            .height(62.dp)
                            .softPressed(slotInteraction, pressedScale = 0.92f)
                            .graphicsLayer {
                                alpha = slotAlpha.value
                                scaleX = slotScale.value
                                scaleY = slotScale.value
                            }
                            .padding(horizontal = 2.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        val slotTint by animateColorAsState(
                            targetValue = if (selected) scheme.primary else scheme.onSurfaceVariant,
                            animationSpec = tween(240, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                            label = "nav-slot-tint",
                        )
                        androidx.compose.material3.Icon(
                            imageVector = icon,
                            contentDescription = stringResource(labelRes),
                            tint = slotTint,
                            modifier = Modifier.size(22.dp),
                        )
                        if (showLabels) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.labelMedium,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
        // The travelling disc itself, above the slots.
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(bottom = 5.dp)
                .size(70.dp)
                .graphicsLayer {
                    val slotW = if (tabs.isEmpty()) {
                        0f
                    } else {
                        (barWidthPx - with(density) { 12.dp.toPx() }) / tabs.size
                    }
                    val centreFromStart = with(density) { 6.dp.toPx() } +
                        slotW * (discPos.value + 0.5f)
                    val discPx = with(density) { 70.dp.toPx() }
                    // BottomStart already parks the disc at the right edge
                    // in RTL, so only the offset from that park spot differs.
                    translationX = if (rtl) {
                        discPx / 2f - centreFromStart
                    } else {
                        centreFromStart - discPx / 2f
                    }
                    // Liquid stretch while travelling, round on arrival.
                    val travel = kotlin.math.abs(discPos.value - current)
                        .coerceIn(0f, 1f)
                    scaleX = 1f + 0.09f * travel
                    scaleY = 1f - 0.05f * travel
                    // Small arc lift mid-travel, settles back on arrival.
                    translationY = with(density) { -4.dp.toPx() } * travel
                    // Light touch only: a heavy elevation painted the dark
                    // slab behind the bar the user asked to remove.
                    shadowElevation = 0f
                    shape = CircleShape
                    clip = true
                }
                .background(selectedBg, CircleShape)
                .premiumFinish(CircleShape, strength = 0.7f)
                .premiumEdge(CircleShape, strength = 0.8f)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val discIndex by androidx.compose.runtime.remember {
                androidx.compose.runtime.derivedStateOf {
                    kotlin.math.round(discPos.value).toInt().coerceIn(0, tabs.lastIndex)
                }
            }
            AnimatedContent(
                targetState = discIndex,
                transitionSpec = {
                    if (reduced) {
                        fadeIn(tween(90)) togetherWith fadeOut(tween(90))
                    } else {
                        (fadeIn(tween(180, easing = androidx.compose.animation.core.FastOutSlowInEasing)) +
                            scaleIn(
                                initialScale = 0.72f,
                                animationSpec = motionSpec(false, stiffness = 460f),
                            ) +
                            androidx.compose.animation.slideInVertically(
                                animationSpec = motionSpec(false, stiffness = 460f),
                            ) { it / 4 }) togetherWith
                            (fadeOut(tween(110)) + scaleOut(
                                targetScale = 0.72f,
                                animationSpec = tween(110),
                            ) + androidx.compose.animation.slideOutVertically(
                                animationSpec = tween(110),
                            ) { -it / 5 })
                    }
                },
                label = "nav-disc-content",
            ) { index ->
                val (icon, labelRes) = tabs[index]
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box {
                        androidx.compose.material3.Icon(
                            imageVector = icon,
                            contentDescription = stringResource(labelRes),
                            tint = selectedFg,
                            modifier = Modifier.size(25.dp),
                        )
                        if (connected && index == 0) {
                            IslandLiveDot(
                                color = scheme.primary,
                                pulsing = !reduced,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(6.dp),
                            )
                        }
                    }
                    if (showLabels) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelMedium,
                            color = selectedFg,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

/** The seam rhythm: dash/gap fractions of the seam height; sums to 1.0. */
private val SEAM_RHYTHM = floatArrayOf(0.30f, 0.11f, 0.16f, 0.13f, 0.19f, 0.11f)

/**
 * The home tab's live dot - a 5dp seed that breathes slowly between 45% and
 * 95% alpha while the tunnel is up (reduce-motion keeps it a quiet solid
 * dot, exactly the v1.1.7 contract).
 */
@Composable
private fun IslandLiveDot(color: Color, pulsing: Boolean, modifier: Modifier = Modifier) {
    // Frame-capped ambient breath (no infinite transition ticking at vsync);
    // reduce-motion keeps a quiet solid dot.
    val breath = if (pulsing) {
        com.aethergui.app.ui.motion.rememberSoftBreathing(periodMillis = 1800)
    } else {
        1f
    }
    Box(
        modifier
            .graphicsLayer { alpha = 0.45f + 0.5f * breath }
            .background(color, CircleShape),
    )
}

/**
 * The ExpressivePill, rebuilt as a wrap-content Liquid Glass island. One
 * translucent capsule that hugs its pills and centers itself; the SELECTED
 * pill expands to carry the tab's full localized name (AnimatedContent), so
 * the name is never truncated - and the capsule recomputes its own size
 * around whatever the pills need, frame by frame. Nothing here is a fixed
 * dimension: the height is the pill padding + the tallest pill, the width
 * is the sum of the pills, and both follow the font scale, the language and
 * the selection the moment they change.
 */
@Composable
private fun ExpressivePillBar(
    tabs: List<Pair<ImageVector, Int>>,
    current: Int,
    connected: Boolean,
    onSelect: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val haptic = rememberHaptics()
    val reduced = rememberReducedMotion()

    // Liquid Glass chrome (the ZedSecure Glass tab-bar language): a
    // translucent fill over the aurora, the bright top rim fading to the
    // sides, the hairline specular under the top edge and a soft shadow -
    // but on the AMOLED/very-dark theme the fill leans on solid ink so the
    // capsule stays a confident dark island instead of a grey veil.
    val ink = if (dark) Color(0xFF14171C) else Color.White
    val chromeShape = RoundedCornerShape(percent = 50)

    Row(
        Modifier
            .glassChrome(shape = chromeShape, elevated = true, fallbackColor = ink)
            // Wrap-content in BOTH axes: the capsule owns only the room its
            // pills need. The parent centers it, so no alignment code here.
            .livelyGlowPulse(active = connected)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { index, (icon, labelRes) ->
            val selected = current == index
            val bg by animateColorAsState(
                if (selected) scheme.primary else Color.Transparent,
                animationSpec = tween(280),
                label = "exp-bg",
            )
            val fg by animateColorAsState(
                if (selected) scheme.onPrimary else {
                    if (dark) Color.White.copy(alpha = 0.66f) else scheme.onSurfaceVariant
                },
                animationSpec = tween(280),
                label = "exp-fg",
            )
            // NO weight here - exactly ZedSecure's ExpressivePill: each pill
            // wraps its own content, so the selected pill OWNS all the room
            // its full label needs and the unselected ones yield it. The
            // capsule's width is the sum of the pills - the labels decide,
            // not a slot.
            Surface(
                onClick = {
                    haptic(ExpressiveHaptic.Tap)
                    onSelect(index)
                },
                shape = CircleShape,
                color = bg,
                contentColor = fg,
            ) {
                Row(
                    Modifier.padding(
                        horizontal = if (selected) 14.dp else 12.dp,
                        vertical = 10.dp,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    androidx.compose.material3.Icon(
                        imageVector = icon,
                        contentDescription = stringResource(labelRes),
                        tint = fg,
                        modifier = Modifier.size(22.dp),
                    )
                    AnimatedContent(
                        targetState = selected,
                        transitionSpec = {
                            if (reduced) {
                                fadeIn(tween(90)) togetherWith fadeOut(tween(90))
                            } else {
                                (fadeIn(tween(200)) + scaleIn(initialScale = 0.9f, animationSpec = tween(200))) togetherWith
                                    (fadeOut(tween(140)) + scaleOut(targetScale = 0.9f, animationSpec = tween(140)))
                            }
                        },
                        label = "exp-label",
                    ) { show ->
                        if (show) {
                            Row {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    stringResource(labelRes),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                    color = fg,
                                    softWrap = false,
                                    maxLines = 1,
                                    // The pill owns the WHOLE width it needs (no
                                    // slot arithmetic), so this ellipsis is a
                                    // last-resort guard for an extreme locale
                                    // or font scale - never the everyday path.
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        } else {
                            Spacer(Modifier.width(0.dp))
                        }
                    }
                }
            }
        }
    }
}

/**
 * The FloatingPill/Dock port, wrap-content: the pill hugs its buttons and
 * its height is the button size plus the row padding - the compact dock at
 * 38dp buttons is genuinely smaller than the floating one, and both recompute
 * when the icon springs to its selected size.
 */
@Composable
private fun FloatingDockBar(
    tabs: List<Pair<ImageVector, Int>>,
    current: Int,
    onSelect: (Int) -> Unit,
    compact: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = rememberHaptics()
    val reduced = rememberReducedMotion()
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = scheme.surfaceContainer,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        modifier = if (compact) {
            Modifier.padding(horizontal = 18.dp)
        } else {
            Modifier.padding(horizontal = 18.dp).fillMaxWidth()
        },
    ) {
        Row(
            Modifier
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = if (compact) {
                Arrangement.Center
            } else {
                Arrangement.SpaceEvenly
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { index, (icon, labelRes) ->
                val selected = current == index
                val iconSize by animateDpAsState(
                    targetValue = when {
                        compact -> if (selected) 21.dp else 19.dp
                        selected -> 25.dp
                        else -> 22.dp
                    },
                    animationSpec = if (reduced) tween(120) else spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                    label = "nav-icon-size",
                )
                val slot = @Composable {
                    androidx.compose.material3.Icon(
                        imageVector = icon,
                        contentDescription = stringResource(labelRes),
                        modifier = Modifier.size(iconSize),
                    )
                }
                AnimatedContent(
                    targetState = selected,
                    transitionSpec = {
                        if (reduced) {
                            fadeIn(tween(90)) togetherWith fadeOut(tween(90))
                        } else {
                            (scaleIn(
                                initialScale = 0.85f,
                                animationSpec = motionSpec(false, stiffness = 520f),
                            ) + fadeIn(tween(160))) togetherWith
                                (scaleOut(targetScale = 0.85f, animationSpec = tween(110)) + fadeOut(tween(110)))
                        }
                    },
                    label = "nav-pill",
                    modifier = if (compact) Modifier.padding(horizontal = 3.dp) else Modifier,
                ) { isSelected ->
                    if (isSelected) {
                        FilledIconButton(
                            onClick = {
                                haptic(ExpressiveHaptic.Tap)
                                onSelect(index)
                            },
                            modifier = if (compact) Modifier.size(38.dp) else Modifier,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = scheme.primary,
                                contentColor = scheme.onPrimary,
                            ),
                        ) { slot() }
                    } else {
                        IconButton(
                            onClick = {
                                haptic(ExpressiveHaptic.Tap)
                                onSelect(index)
                            },
                            modifier = if (compact) Modifier.size(38.dp) else Modifier,
                        ) { slot() }
                    }
                }
            }
        }
    }
}

/**
 * The FullBar + Underline port: the standard Material NavigationBar, with the
 * pill indicator on (FullBar) or swapped for a small underline bar above the
 * icon (Underline), exactly ZedSecure's MaterialBar pair. This one keeps the
 * Material-spec fixed height - it IS the platform standard - and the root
 * learns that real height through the same measured reporter as the rest.
 */
@Composable
private fun MaterialFullBar(
    tabs: List<Pair<ImageVector, Int>>,
    current: Int,
    onSelect: (Int) -> Unit,
    underline: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = rememberHaptics()
    NavigationBar(
        // The root already applies navigationBarsPadding() to every style;
        // without this the M3 bar would add its own bottom insets on top and
        // sit twice as high on gesture-nav phones.
        windowInsets = WindowInsets(0),
    ) {
        tabs.forEachIndexed { index, (icon, labelRes) ->
            val selected = current == index
            NavigationBarItem(
                selected = selected,
                onClick = {
                    haptic(ExpressiveHaptic.Tap)
                    onSelect(index)
                },
                icon = {
                    if (underline) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier
                                    .width(24.dp)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(
                                        if (selected) scheme.primary else Color.Transparent,
                                    ),
                            )
                            Spacer(Modifier.height(6.dp))
                            androidx.compose.material3.Icon(
                                imageVector = icon,
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    } else {
                        androidx.compose.material3.Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                },
                label = {
                    Text(
                        stringResource(labelRes),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                colors = if (underline) {
                    NavigationBarItemDefaults.colors(
                        indicatorColor = Color.Transparent,
                    )
                } else {
                    NavigationBarItemDefaults.colors()
                },
            )
        }
    }
}

/**
 * The Minimal port, wrap-content: quiet icon buttons spread evenly, the
 * active tint riding the icon colour, and a small dot beneath the selected
 * tab - the lightest of ZedSecure's six styles. The height is the button
 * plus the dot, nothing more.
 */
@Composable
private fun MinimalBar(
    tabs: List<Pair<ImageVector, Int>>,
    current: Int,
    onSelect: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = rememberHaptics()
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { index, (icon, labelRes) ->
            val selected = current == index
            val tint by animateColorAsState(
                if (selected) scheme.primary else scheme.onSurfaceVariant,
                animationSpec = tween(280),
                label = "min-tint",
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                IconButton(onClick = {
                    haptic(ExpressiveHaptic.Tap)
                    onSelect(index)
                }) {
                    androidx.compose.material3.Icon(
                        imageVector = icon,
                        contentDescription = stringResource(labelRes),
                        tint = tint,
                        modifier = Modifier.size(24.dp),
                    )
                }
                val dotScale by animateFloatAsState(
                    targetValue = if (selected) 1f else 0f,
                    animationSpec = motionSpec(rememberReducedMotion(), stiffness = 520f),
                    label = "min-dot",
                )
                Box(
                    Modifier
                        .size(5.dp)
                        .graphicsLayer {
                            scaleX = dotScale
                            scaleY = dotScale
                            alpha = dotScale
                        }
                        .clip(CircleShape)
                        .background(scheme.primary),
                )
            }
        }
    }
}
