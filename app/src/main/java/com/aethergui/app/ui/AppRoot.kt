package com.aethergui.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aethergui.app.R
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.screens.AdvisorScreen
import com.aethergui.app.ui.screens.HomeScreen
import com.aethergui.app.ui.screens.LogsScreen
import com.aethergui.app.ui.screens.ProfilesScreen
import com.aethergui.app.ui.screens.SettingsScreen

/**
 * The three top-level destinations: home, locations, settings. The old
 * "engines" and "speed" tabs are gone on request - the core log and the
 * Smart Advisor are one tap away from the home quick-tools row instead, and
 * both keep their own back arrow.
 */
enum class Tab(val labelRes: Int, val icon: ImageVector) {
    HOME(R.string.tab_home, Icons.Filled.Home),
    PROFILES(R.string.tab_profiles, Icons.Filled.Public),
    SETTINGS(R.string.tab_settings, Icons.Filled.Person),
}

/** Full-screen sub-pages opened from the home screen. */
private enum class SubPage { LOGS, ADVISOR }

/** Composition-local gate for the one-time VpnService consent dialog. */
typealias VpnGate = (onReady: () -> Unit) -> Unit

val LocalVpnGate = androidx.compose.runtime.staticCompositionLocalOf<VpnGate> { { it() } }

/** Total footprint of the floating bar: height plus its bottom margins. */
private val NAV_BAR_HEIGHT = 76.dp
private val NAV_BAR_MARGIN = 16.dp

@Composable
fun AppRoot() {
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var subPage by rememberSaveable { mutableStateOf<SubPage?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val haptic = rememberHaptics()
    val compact = LocalConfiguration.current.screenWidthDp < 840
    val reduced = rememberReducedMotion()

    val content: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = subPage ?: tab,
                transitionSpec = {
                    if (reduced) {
                        fadeIn(tween(90)) togetherWith fadeOut(tween(90))
                    } else {
                        (fadeIn(tween(180)) +
                            slideInVertically(tween(220)) { it / 24 }) togetherWith
                            (fadeOut(tween(140)) +
                                slideOutVertically(tween(180)) { -it / 24 })
                    }
                },
                label = "tab-content",
            ) { current ->
                @Suppress("ENUM_ENTRANCE")
                when (current) {
                    SubPage.LOGS -> LogsScreen(onBack = { subPage = null })
                    SubPage.ADVISOR -> AdvisorScreen(onBack = { subPage = null }, snackbar = snackbar)
                    Tab.HOME -> HomeScreen(
                        onOpenProfiles = { tab = Tab.PROFILES },
                        onOpenAdvisor = { subPage = SubPage.ADVISOR },
                        onOpenLogs = { subPage = SubPage.LOGS },
                        snackbar = snackbar,
                    )
                    Tab.PROFILES -> ProfilesScreen(snackbar = snackbar)
                    Tab.SETTINGS -> SettingsScreen(snackbar = snackbar)
                    else -> {}
                }
            }
        }
    }

    if (compact) {
        Box(Modifier.fillMaxSize()) {
            // Content starts clear of the status bar (the old layout let the
            // header texts collide with the system clock) and clear of the
            // floating bar at the bottom.
            content(
                Modifier
                    .fillMaxSize()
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
                    subPage = null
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
                            subPage = null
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

/**
 * The pill-shaped floating bar from the reference design: dark capsule with
 * evenly spaced destinations; the selected one sits inside a softer capsule
 * highlight with a filled icon and bold label.
 */
@Composable
private fun FloatingNav(
    current: Tab,
    onSelect: (Tab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(NAV_BAR_HEIGHT)
            .clip(RoundedCornerShape(38.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 10.dp),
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

@Composable
private fun NavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    interactionSource: MutableInteractionSource?,
    modifier: Modifier = Modifier,
) {
    val bg = if (selected) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        androidx.compose.ui.graphics.Color.Transparent
    }
    val fg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "navFg",
    )
    Column(
        modifier = modifier
            .height(64.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(bg)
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
            modifier = Modifier.size(26.dp),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = fg,
            maxLines = 1,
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = fg, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(4.dp))
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = fg, maxLines = 1)
    }
}
