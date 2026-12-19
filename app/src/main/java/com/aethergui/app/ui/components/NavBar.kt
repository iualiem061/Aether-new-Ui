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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aethergui.app.core.NavStyle
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.ui.motion.livelyGlowPulse
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.theme.glassChrome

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
            NavStyle.TELEGRAM -> TelegramBar(tabs, current, connected, onSelect, showLabels)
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
    NavStyle.TELEGRAM -> 68.dp
    NavStyle.EXPRESSIVE -> 62.dp
    NavStyle.FLOATING -> 62.dp
    NavStyle.COMPACT -> 54.dp
    NavStyle.FULL -> 80.dp
    NavStyle.UNDERLINE -> 80.dp
    NavStyle.MINIMAL -> 64.dp
}

/**
 * v1.1.7, the user's screenshot: the clean Telegram-style bottom bar.
 * The v1.1.6 water under the navigation never read on the device, and the
 * ask flipped to the OPPOSITE extreme: «هیچ بکگراندی پشتش نباشه» - NO
 * background layer behind the navigation at all, like the reference shot.
 * So this style is deliberately the quietest thing in the app:
 *
 *  - one SOLID surface, full width, flush with the bottom edge - it paints
 *    down through the gesture-inset area itself (the root places it with
 *    no margins, the bar adds navigationBarsPadding INSIDE its paint), so
 *    the page scrolls behind it and nothing else is ever drawn under it;
 *  - a single hairline above the bar - the one divider Telegram's own bar
 *    carries - instead of a glow, a shadow or a tide;
 *  - four even slots, icon over label; the selected item simply turns the
 *    accent colour (with a whisper of a spring on the icon), the reference
 *    screenshot's language exactly;
 *  - one Aether accent, kept tiny and on the icon itself (never a backdrop):
 *    a 5dp live dot on the home tab while the tunnel is up - the same
 *    "something is happening here" signal as the screenshot's unread badge,
 *    but honest: it means CONNECTED, not unread.
 *
 * Cost discipline: no draws of its own, no ambient loops, no blur - the
 * lightest navigation in the app while the advisor churns.
 */
@Composable
private fun TelegramBar(
    tabs: List<Pair<ImageVector, Int>>,
    current: Int,
    connected: Boolean,
    onSelect: (Int) -> Unit,
    showLabels: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = rememberHaptics()
    val reduced = rememberReducedMotion()
    Column(
        Modifier
            .fillMaxWidth()
            .background(scheme.surfaceContainer)
            // The hairline: one 1dp line in the outline tone, the only
            // thing that separates the bar from the page.
            .drawBehind {
                drawLine(
                    color = scheme.outlineVariant.copy(alpha = 0.55f),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, 0f),
                    strokeWidth = 1.dp.toPx(),
                )
            },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { index, (icon, labelRes) ->
                val selected = current == index
                val tint by animateColorAsState(
                    if (selected) scheme.primary else scheme.onSurfaceVariant,
                    animationSpec = tween(220),
                    label = "tg-tint",
                )
                // The whisper: the selected icon breathes up 6% - a spring
                // so soft it reads as settling, never a bounce.
                val iconScale by animateFloatAsState(
                    targetValue = if (selected) 1.06f else 1f,
                    animationSpec = if (reduced) {
                        tween(150)
                    } else {
                        spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium,
                        )
                    },
                    label = "tg-icon-scale",
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            haptic(ExpressiveHaptic.Tap)
                            onSelect(index)
                        }
                        .padding(top = 4.dp, bottom = if (showLabels) 4.dp else 6.dp),
                ) {
                    Box {
                        androidx.compose.material3.Icon(
                            imageVector = icon,
                            contentDescription = stringResource(labelRes),
                            tint = tint,
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .size(24.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                },
                        )
                        // The connected dot: only on the first tab (home),
                        // only while the tunnel is up.
                        if (connected && index == 0) {
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(end = 8.dp, top = 0.dp)
                                    .size(5.dp)
                                    .background(scheme.primary, CircleShape),
                            )
                        }
                    }
                    if (showLabels) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelMedium,
                            color = tint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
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

    // Liquid Glass chrome (the ZedSecure Glass tab-bar language): a
    // translucent fill over the aurora, the bright top rim fading to the
    // sides, the hairline specular under the top edge and a soft shadow -
    // but on the AMOLED/very-dark theme the fill leans on solid ink so the
    // capsule stays a confident dark island instead of a grey veil.
    val ink = lerp(Color(0xFF0E1116), scheme.primary, if (dark) 0.16f else 0.30f)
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
                            (fadeIn(tween(200)) + scaleIn(initialScale = 0.9f, animationSpec = tween(200))) togetherWith
                                (fadeOut(tween(140)) + scaleOut(targetScale = 0.9f, animationSpec = tween(140)))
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
                        (scaleIn(initialScale = 0.85f) + fadeIn()) togetherWith
                            (scaleOut(targetScale = 0.85f) + fadeOut())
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
                Box(
                    Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(
                            if (selected) scheme.primary else Color.Transparent,
                        ),
                )
            }
        }
    }
}
