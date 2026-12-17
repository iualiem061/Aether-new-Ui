package com.aethergui.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aethergui.app.core.NavStyle
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.ui.motion.livelyGlowPulse
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.rememberReducedMotion

/**
 * v1.0.25 - the navigation, rebuilt on the ZedSecure (v3.3.0) reference at the
 * user's direction: its NavBar.kt defines SIX bar styles, and the whole set is
 * ported here 1:1 (ExpressivePill, FloatingPill/Dock, CompactDock, FullBar,
 * Underline, Minimal) and wired to a style picker in Appearance so the person
 * chooses their own navigation.
 *
 * The port kills the old bar's two bug classes for good:
 *  - NO sliding indicator anywhere. Every style animates its items in place
 *    (color, padding, size) with Row's built-in RTL mirroring, so a raw-pixel
 *    offset computed in the wrong direction cannot exist - RTL and LTR both
 *    render from the very same code.
 *  - NO squeezed labels. The Expressive default gives the WHOLE width of its
 *    expanding pill to the selected tab's name - maxLines = 1 with ellipsis
 *    only as a last-resort guard, and with four short tabs the text is never
 *    clipped mid-word the way the old slot arithmetic clipped it.
 */
@Composable
fun AetherNavBar(
    style: NavStyle,
    tabs: List<Pair<ImageVector, Int>>,
    current: Int,
    connected: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (style) {
        NavStyle.EXPRESSIVE -> ExpressivePillBar(tabs, current, connected, onSelect, modifier)
        NavStyle.FLOATING -> FloatingDockBar(tabs, current, onSelect, modifier, compact = false)
        NavStyle.COMPACT -> FloatingDockBar(tabs, current, onSelect, modifier, compact = true)
        NavStyle.FULL -> MaterialFullBar(tabs, current, onSelect, modifier, underline = false)
        NavStyle.UNDERLINE -> MaterialFullBar(tabs, current, onSelect, modifier, underline = true)
        NavStyle.MINIMAL -> MinimalBar(tabs, current, onSelect, modifier)
    }
}

/** Height each style occupies, so the root can pad its content correctly. */
fun NavStyle.barHeight(): Dp = when (this) {
    NavStyle.EXPRESSIVE -> 64.dp
    NavStyle.FLOATING -> 64.dp
    NavStyle.COMPACT -> 56.dp
    NavStyle.FULL -> 80.dp
    NavStyle.UNDERLINE -> 80.dp
    NavStyle.MINIMAL -> 60.dp
}

/**
 * The ExpressivePill port - the new default. One rounded container; each tab
 * is a circle pill whose background and content colour animate between rest
 * and primary; the SELECTED pill expands to carry the tab's full localized
 * name beside the icon (AnimatedContent grows the label in), so the name is
 * never truncated and never collides with its neighbours - the unselected
 * pills stay icon-only and yield the room.
 */
@Composable
private fun ExpressivePillBar(
    tabs: List<Pair<ImageVector, Int>>,
    current: Int,
    connected: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    // Keep Aether's identity: the deep charcoal capsule washed toward the
    // active accent (the v1.0.22 look the user picked), on both themes.
    val barInk = lerp(Color(0xFF0E1116), scheme.primary, if (dark) 0.16f else 0.30f)
    val haptic = rememberHaptics()

    Surface(
        shape = RoundedCornerShape(32.dp),
        color = barInk,
        shadowElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .livelyGlowPulse(active = connected)
            .height(64.dp),
    ) {
        Row(
            Modifier
                .fillMaxSize()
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
                    if (selected) scheme.onPrimary else Color.White.copy(alpha = 0.66f),
                    animationSpec = tween(280),
                    label = "exp-fg",
                )
                // NO weight here - exactly ZedSecure's ExpressivePill: each
                // pill wraps its own content, so the selected pill OWNS all
                // the room its full label needs (the unselected ones are
                // icon-only and yield it). The equal-slot weight of the old
                // Aether bar is what squeezed labels into ellipses.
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
                                        maxLines = 1,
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
}

/**
 * The FloatingPill/Dock port: ZedSecure's HorizontalFloatingToolbar style,
 * drawn by hand so no experimental API is needed - a floating pill row with
 * one FilledIconButton for the selected tab and quiet IconButtons around it,
 * the selected icon itself growing (fast spatial spring, ZedSecure's
 * nav-icon-size motion) and answered with the scale+fade AnimatedContent.
 */
@Composable
private fun FloatingDockBar(
    tabs: List<Pair<ImageVector, Int>>,
    current: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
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
        modifier = modifier
            .padding(horizontal = 18.dp)
            .then(if (compact) Modifier else Modifier.fillMaxWidth())
            .height(64.dp),
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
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
 * icon (Underline), exactly ZedSecure's MaterialBar pair. Labels render on
 * the full NavigationBarItem width - never truncated on four short tabs.
 */
@Composable
private fun MaterialFullBar(
    tabs: List<Pair<ImageVector, Int>>,
    current: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    underline: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = rememberHaptics()
    NavigationBar(
        modifier = modifier,
        tonalElevation = 3.dp,
        // The root already applies navigationBarsPadding() to every style;
        // without this the M3 bar would add its own bottom insets on top and
        // sit twice as high on gesture-nav phones.
        windowInsets = androidx.compose.foundation.layout.WindowInsets(0),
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
 * The Minimal port: quiet icon buttons spread evenly, the active tint riding
 * the icon colour, and a small dot beneath the selected tab - the lightest
 * of ZedSecure's six styles.
 */
@Composable
private fun MinimalBar(
    tabs: List<Pair<ImageVector, Int>>,
    current: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = rememberHaptics()
    Row(
        modifier
            .fillMaxWidth()
            .height(60.dp)
            .padding(horizontal = 24.dp),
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
