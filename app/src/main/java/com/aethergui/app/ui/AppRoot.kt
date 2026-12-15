package com.aethergui.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.rounded.Troubleshoot
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.R
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.screens.AdvisorScreen
import com.aethergui.app.ui.screens.HomeScreen
import com.aethergui.app.ui.screens.LogsScreen
import com.aethergui.app.ui.screens.ProfilesScreen
import com.aethergui.app.ui.screens.SettingsScreen
import com.aethergui.app.ui.theme.auroraBackdrop

/**
 * The five top-level destinations: home, the connection diagnosis, configs,
 * the core log and settings. Each icon is the thing itself, not a stand-in:
 * the gear for settings (never a person), the globe for configs because an
 * exit location is what a config ultimately picks.
 */
enum class Tab(val labelRes: Int, val icon: ImageVector) {
    HOME(R.string.tab_home, Icons.Filled.Home),
    ADVISOR(R.string.tab_advisor, Icons.Rounded.Troubleshoot),
    PROFILES(R.string.tab_profiles, Icons.Filled.Public),
    LOGS(R.string.tab_logs, Icons.AutoMirrored.Rounded.Article),
    SETTINGS(R.string.tab_settings, Icons.Filled.Settings),
}

/** Composition-local gate for the one-time VpnService consent dialog. */
typealias VpnGate = (onReady: () -> Unit) -> Unit

val LocalVpnGate = androidx.compose.runtime.staticCompositionLocalOf<VpnGate> { { it() } }

/** Total footprint of the floating bar: height plus its bottom margins. */
private val NAV_BAR_HEIGHT = 76.dp
private val NAV_BAR_MARGIN = 16.dp

@Composable
fun AppRoot() {
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    val snackbar = remember { SnackbarHostState() }
    val haptic = rememberHaptics()
    val compact = LocalConfiguration.current.screenWidthDp < 840
    val reduced = rememberReducedMotion()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    val state by ConnectionManager.state.collectAsStateWithLifecycle()
    val vpnGate = com.aethergui.app.ui.LocalVpnGate.current

    // v1.0.15 "connect on app open": one attempt right after the tree is up,
    // through the same consent gate as every other connect. Runs once per
    // process; a turned-off switch or a missing profile makes it a no-op.
    var autoConnectDone by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        if (autoConnectDone) return@LaunchedEffect
        autoConnectDone = true
        if (settings.autoConnectOpen &&
            ConnectionManager.activeProfile() != null &&
            (state == ConnectionState.DISCONNECTED || state == ConnectionState.ERROR)
        ) {
            vpnGate { ConnectionManager.connect(context) }
        }
    }

    // v1.0.15: the tab ride. Sliding one slot means the incoming page slides
    // in the travel direction (mirrored for RTL) with a short fade and a
    // subtle settle; jumping several slots (tile, deep link) is a fade so
    // nothing whips across the whole bar.
    val content: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    val from = initialState.ordinal
                    val to = targetState.ordinal
                    val directional = kotlin.math.abs(to - from) == 1
                    if (reduced || !directional) {
                        fadeIn(tween(150)) togetherWith fadeOut(tween(120))
                    } else {
                        val forward = (to - from) > 0
                        val travelSign = (if (forward) 1 else -1) * (if (rtl) -1 else 1)
                        (
                            fadeIn(tween(200)) +
                                slideInHorizontally(tween(260)) { it / 5 * travelSign } +
                                androidx.compose.animation.scaleIn(
                                    initialScale = 0.985f,
                                    animationSpec = tween(260),
                                )
                            ) togetherWith (
                            fadeOut(tween(140)) +
                                slideOutHorizontally(tween(200)) { -it / 5 * travelSign }
                        )
                    }
                },
                label = "tab-content",
            ) { current ->
                when (current) {
                    Tab.HOME -> HomeScreen(
                        onOpenProfiles = { tab = Tab.PROFILES },
                        snackbar = snackbar,
                    )
                    Tab.ADVISOR -> AdvisorScreen(snackbar = snackbar)
                    Tab.PROFILES -> ProfilesScreen(snackbar = snackbar)
                    Tab.LOGS -> LogsScreen()
                    Tab.SETTINGS -> SettingsScreen(snackbar = snackbar)
                }
            }
        }
    }

    if (compact) {
        Box(Modifier.fillMaxSize()) {
            // The Aurora glow: two breathing accent discs drifting behind the
            // layout, over a plain theme surface. Cards above stay opaque.
            // v1.0.15: the Appearance switch can calm it to a flat surface.
            content(
                Modifier
                    .fillMaxSize()
                    .then(if (settings.auroraBackground) Modifier.auroraBackdrop() else Modifier)
                    .statusBarsPadding()
                    .padding(bottom = NAV_BAR_HEIGHT + NAV_BAR_MARGIN * 2 + 8.dp),
            )
            SnackbarHost(
                snackbar,
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = NAV_BAR_HEIGHT + NAV_BAR_MARGIN * 2 + 8.dp),
            )
            FloatingNav(
                current = tab,
                onSelect = {
                    haptic(ExpressiveHaptic.Tap)
                    tab = it
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = NAV_BAR_MARGIN)
                    .navigationBarsPadding()
                    .padding(bottom = NAV_BAR_MARGIN),
            )
        }
    } else {
        Box(
            Modifier
                .fillMaxSize()
                .then(if (settings.auroraBackground) Modifier.auroraBackdrop() else Modifier),
        ) {
            Row(Modifier.fillMaxSize().statusBarsPadding()) {
                Column(
                    Modifier
                        .width(96.dp)
                        .padding(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    Tab.entries.forEach { t ->
                        RailButton(
                            selected = tab == t,
                            icon = t.icon,
                            label = stringResource(t.labelRes),
                            onClick = {
                                haptic(ExpressiveHaptic.Tap)
                                tab = t
                            },
                        )
                    }
                }
                Box(Modifier.weight(1f)) {
                    content(Modifier)
                    Box(
                        Modifier.matchParentSize(),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        SnackbarHost(snackbar, Modifier.padding(16.dp))
                    }
                }
            }
        }
    }
}

/**
 * The floating capsule, v1.0.15 edition: a solid surfaceContainerHighest
 * pill (no glass), evenly spaced destinations - and now the selection is a
 * single accent squircle that SLIDES from slot to slot under the icons
 * with a soft spring overshoot, while each icon does its little hop. The
 * position math is raw-pixel (absoluteOffset) so RTL puts slot zero on the
 * right and the pill still lands exactly under it.
 */
@Composable
private fun FloatingNav(
    current: Tab,
    onSelect: (Tab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val count = Tab.entries.size
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(NAV_BAR_HEIGHT)
            .clip(RoundedCornerShape(38.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        val slot = (maxWidth - 8.dp) / count
        val index = Tab.entries.indexOf(current).coerceAtLeast(0)
        // Raw offset (no RTL mirroring): slot zero sits on the LEFT in LTR
        // and on the RIGHT in RTL.
        val target = if (rtl) {
            4.dp + slot * (count - 1 - index)
        } else {
            4.dp + slot * index
        }
        val pillX by animateDpAsState(
            targetValue = target,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
            label = "navPillX",
        )
        // The rider pill, sliding between destinations.
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .absoluteOffset(x = pillX)
                .size(width = slot, height = 64.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer),
        )
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Tab.entries.forEach { t ->
                val selected = current == t
                NavItem(
                    icon = t.icon,
                    label = stringResource(t.labelRes),
                    selected = selected,
                    onClick = { onSelect(t) },
                    interactionSource = if (selected) source else null,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun NavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    interactionSource: MutableInteractionSource?,
    modifier: Modifier = Modifier,
) {
    // The icon does a small scale hop the moment its tab becomes active;
    // the sliding pill behind carries the selection highlight.
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.12f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "navIconScale",
    )
    val fg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onSecondaryContainer
        else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "navFg",
    )
    Column(
        modifier = modifier
            .height(64.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                },
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = fg,
            maxLines = 1,
        )
        // The rider dot: a 4dp accent bead that appears only under the
        // active destination, giving the bar its own quiet pulse.
        Box(
            Modifier
                .padding(top = 2.dp)
                .size(4.dp)
                .clip(CircleShape)
                .background(
                    if (selected) MaterialTheme.colorScheme.primary
                    else androidx.compose.ui.graphics.Color.Transparent,
                ),
        )
    }
}

/** Wide-format side destination used instead of the floating bar on tablets. */
@Composable
private fun RailButton(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val fg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "railFg",
    )
    val bg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.surfaceContainerHigh
        else androidx.compose.ui.graphics.Color.Transparent,
        label = "railBg",
    )
    // v1.0.13: the rail answer the finger the same soft way the floating
    // bar does - the active pill swells gently, the icon hops a little.
    val pillScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.96f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy * 0.92f,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "railPillScale",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.1f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy * 0.92f,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "railIconScale",
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pillScale
                scaleY = pillScale
            }
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier
                .size(26.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                },
        )
        Spacer(Modifier.height(4.dp))
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = fg, maxLines = 1)
    }
}
