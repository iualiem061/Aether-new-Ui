package com.aethergui.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.aethergui.app.R
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.screens.HomeScreen
import com.aethergui.app.ui.screens.LogsScreen
import com.aethergui.app.ui.screens.ProfilesScreen
import com.aethergui.app.ui.screens.SettingsScreen
import com.aethergui.app.ui.screens.StatsScreen

/** The five top-level destinations. */
enum class Tab(val labelRes: Int) {
    HOME(R.string.tab_home),
    PROFILES(R.string.tab_profiles),
    STATS(R.string.tab_stats),
    LOGS(R.string.tab_logs),
    SETTINGS(R.string.tab_settings),
}

/** Composition-local gate for the one-time VpnService consent dialog. */
typealias VpnGate = (onReady: () -> Unit) -> Unit

val LocalVpnGate = androidx.compose.runtime.staticCompositionLocalOf<VpnGate> { { it() } }

@Composable
fun AppRoot() {
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    val snackbar = remember { SnackbarHostState() }
    val haptic = rememberHaptics()
    val compact = LocalConfiguration.current.screenWidthDp < 840

    val content: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier.fillMaxSize()) {
            when (tab) {
                Tab.HOME -> HomeScreen(onOpenProfiles = { tab = Tab.PROFILES }, snackbar = snackbar)
                Tab.PROFILES -> ProfilesScreen(snackbar = snackbar)
                Tab.STATS -> StatsScreen(snackbar = snackbar)
                Tab.LOGS -> LogsScreen()
                Tab.SETTINGS -> SettingsScreen(snackbar = snackbar)
            }
        }
    }

    if (compact) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                NavigationBar {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = {
                                haptic(ExpressiveHaptic.Tap)
                                tab = t
                            },
                            icon = {
                                Icon(
                                    imageVector = tabIcon(t),
                                    contentDescription = stringResource(t.labelRes),
                                )
                            },
                            label = { Text(stringResource(t.labelRes)) },
                        )
                    }
                }
            },
        ) { inner ->
            content(Modifier.padding(inner))
        }
    } else {
        Row(Modifier.fillMaxSize()) {
            NavigationRail {
                Tab.entries.forEach { t ->
                    NavigationRailItem(
                        selected = tab == t,
                        onClick = {
                            haptic(ExpressiveHaptic.Tap)
                            tab = t
                        },
                        icon = {
                            Icon(
                                imageVector = tabIcon(t),
                                contentDescription = stringResource(t.labelRes),
                            )
                        },
                        label = { Text(stringResource(t.labelRes)) },
                    )
                }
            }
            Box(Modifier.weight(1f)) {
                content(Modifier)
            }
            SnackbarHost(snackbar, Modifier.align(androidx.compose.ui.Alignment.BottomCenter).padding(16.dp))
        }
    }
}

private fun tabIcon(tab: Tab) = when (tab) {
    Tab.HOME -> Icons.Filled.Home
    Tab.PROFILES -> Icons.AutoMirrored.Filled.ListAlt
    Tab.STATS -> Icons.Filled.ShowChart
    Tab.LOGS -> Icons.Filled.Shield
    Tab.SETTINGS -> Icons.Filled.Settings
}
