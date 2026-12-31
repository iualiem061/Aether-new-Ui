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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.R
import com.aethergui.app.core.AuroraMode
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.NavStyle
import com.aethergui.app.ui.components.AetherNavBar
import com.aethergui.app.ui.components.barHeight
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.ui.motion.predictiveBack
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.rememberPredictiveBackProgress
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.screens.AdvisorScreen
import com.aethergui.app.ui.screens.BugReportScreen
import com.aethergui.app.ui.screens.HomeScreen
import com.aethergui.app.ui.screens.LeakShieldScreen
import com.aethergui.app.ui.screens.LogsScreen
import com.aethergui.app.ui.screens.ProfilesScreen
import com.aethergui.app.ui.screens.SettingsScreen
import com.aethergui.app.ui.screens.StatsScreen
import com.aethergui.app.ui.screens.rememberBugReportStrings
import com.aethergui.app.ui.screens.rememberLeakShieldStrings
import com.aethergui.app.ui.theme.LocalNeoUi
import com.aethergui.app.ui.theme.NAV_ROUNDNESS_COMPOSE
import com.aethergui.app.ui.theme.auroraBackdrop
import com.aethergui.app.ui.motion.softAppear
import com.aethergui.app.ui.motion.softPressed

/**
 * The four top-level destinations: home, configs, the core log and settings.
 * v1.0.23: the connection diagnosis (Detect) left the bar on the user's ask -
 * six slots crowded it and detection is not an every-day destination - and
 * moved home as a sliding dropdown on the Home screen; it opens as a full
 * sub-page with its own back arrow. Each icon is the thing itself, not a
 * stand-in: the gear for settings (never a person), the globe for configs
 * because an exit location is what a config ultimately picks.
 */
enum class Tab(val labelRes: Int, val icon: ImageVector) {
    HOME(R.string.tab_home, Icons.Filled.Home),
    PROFILES(R.string.tab_profiles, Icons.Filled.Public),
    LOGS(R.string.tab_logs, Icons.AutoMirrored.Rounded.Article),
    SETTINGS(R.string.tab_settings, Icons.Filled.Settings),
}

/** Sub-pages that ride over the tab layout (see AppRoot). */
enum class Overlay { NONE, LEAK_SHIELD, BUG_REPORT, STATS }

/** Composition-local gate for the one-time VpnService consent dialog. */
typealias VpnGate = (onReady: () -> Unit) -> Unit

val LocalVpnGate = androidx.compose.runtime.staticCompositionLocalOf<VpnGate> { { it() } }

/** Bottom clearance screens add INSIDE their scroll content, so the page
 *  itself runs full-height behind/around the floating pill (no empty
 *  band/container behind the nav) while the last item can still scroll
 *  clear of it. */
val LocalNavClearance = androidx.compose.runtime.staticCompositionLocalOf { 0.dp }

/** Total footprint of the floating bar: height plus its bottom margins.
 *  v1.0.26: the footprint is no longer a per-style constant - the bar
 *  REPORTS its measured height (wrap-content styles recompute it whenever
 *  the pills, the labels or the font scale change, moment by moment), the
 *  root keeps the last real number and the content padding follows it
 *  through one soft spring, so the page always clears the bar exactly. */
private val NAV_BAR_MARGIN = 8.dp

/**
 * v1.1.9, the aurora comes home. The v1.1.5 round retired the style picker
 * and, with it, the whole CLASSIC branch below - which quietly took the
 * aurora sky down with the flag: the Appearance dials (متحرک / ثابت /
 * خاموش and شدت شفق) stayed on the shelf but stopped driving anything, and
 * the backdrop froze into a static gradient. The user called it exactly
 * what it was - a deleted thing nobody asked to delete ("انمیشین شفق حذف
 * شد، شدت شفق فیکس کن"). One dispatch now, no style gate: ANIMATED paints
 * the drifting sky, STATIC the same picture frozen, OFF the plain theme
 * - every mode at the intensity the slider asks for, the glass cards
 * floating above it either way. The translucent chrome reads best over
 * something worth showing through it, and the painted sky IS that
 * something; nothing sits behind the navigation island in any mode.
 */
@Composable
private fun Wallpaper(
    auroraMode: AuroraMode,
    intensityPct: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val backdrop = when (auroraMode) {
        AuroraMode.ANIMATED -> Modifier.auroraBackdrop(boost = intensityPct / 100f)
        AuroraMode.STATIC -> Modifier.auroraBackdrop(
            animated = false,
            boost = intensityPct / 100f,
        )
        AuroraMode.OFF -> Modifier
    }
    Box(modifier.then(backdrop)) { content() }
}

@Composable
fun AppRoot() {
    var tab by rememberSaveable {
        val saved = ConnectionManager.settings.settings.value
        mutableStateOf(
            if (saved.rememberLastTab) {
                runCatching { Tab.valueOf(saved.lastTab) }.getOrDefault(Tab.HOME)
            } else {
                Tab.HOME
            },
        )
    }
    // v1.0.23: the advisor as a full-screen sub-page over the tab layout,
    // opened from Home's sliding dropdown. Own state + its own back handling:
    // system back closes it instead of leaving the app.
    var advisorOpen by rememberSaveable { mutableStateOf(false) }
    // Full-screen overlays over the tabs, same pattern as the advisor:
    // leak shield (Home exit card / Settings > Privacy) and bug report
    // (Settings > Privacy, Logs, or from the leak shield).
    var overlay by rememberSaveable { mutableStateOf(Overlay.NONE) }
    var bugReportReturnsToLeak by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val haptic = rememberHaptics()
    val compact = LocalConfiguration.current.screenWidthDp < 840
    val reduced = rememberReducedMotion()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    val state by ConnectionManager.state.collectAsStateWithLifecycle()
    LaunchedEffect(tab, settings.rememberLastTab) {
        if (settings.rememberLastTab && settings.lastTab != tab.name) {
            ConnectionManager.settings.update { it.copy(lastTab = tab.name) }
        }
    }
    val vpnGate = com.aethergui.app.ui.LocalVpnGate.current
    // v1.1.5: the interface style picker is gone - the NEO (glass) look IS
    // the app's look now, provided once for the whole tree: every
    // aetherModule() card reads it. v1.1.9 keeps the glass CARDS but hands
    // the wallpaper back to the aurora sky - the style flip never meant to
    // take the sky down, and the sky never belonged to one style.
    val neo = true

    androidx.compose.runtime.CompositionLocalProvider(LocalNeoUi provides neo) {

    // v1.0.26: the bar's REAL height, reported by its own onSizeChanged -
    // 0 until the first frame, then whatever the chosen style actually
    // occupies (a wrapping capsule, a fixed Material bar, anything).
    var measuredBarPx by remember { mutableStateOf(0) }
    val measuredBarHeight = if (measuredBarPx > 0) {
        with(density) { measuredBarPx.toDp() }
    } else {
        // The per-style estimate fills in only until that first frame.
        com.aethergui.app.core.NavStyle.ISLAND.barHeight()
    }
    // Pixel precision: the floating island sits ABOVE the gesture inset
    // with an 8dp gap, so the honest page-end clearance is the real inset
    // + the gap + the measured bar + 2dp of breathing. No extra reserved
    // strip: that empty band read as a black rectangle behind the bar and
    // stole page space. The old
    // constant (margin*2+8) silently assumed a 20dp inset and buried the
    // last few dp of a page on 3-button phones; this reads the real one.
    val navInsetBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val navBarFootprint by animateDpAsState(
        targetValue = measuredBarHeight + navInsetBottom + NAV_BAR_MARGIN + 2.dp,
        animationSpec = if (reduced) {
            androidx.compose.animation.core.snap()
        } else {
            spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
            )
        },
        label = "nav-footprint",
    )

    // v1.1.7, the new General switch («تأیید خروج"): with the tunnel up,
    // the system back gesture asks before the app leaves - one honest
    // question instead of a surprise exit while a session is alive. The
    // advisor sub-page keeps its own back handling; this arms only while it
    // is closed, so nothing about the v1.1.6 advisor navigation changes.
    var confirmExitOpen by remember { mutableStateOf(false) }
    val askExit = settings.confirmExit && state == ConnectionState.CONNECTED && !advisorOpen && overlay == Overlay.NONE
    if (askExit) {
        androidx.activity.compose.BackHandler { confirmExitOpen = true }
    }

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

    val closeOverlay: () -> Unit = {
        if (overlay == Overlay.BUG_REPORT && bugReportReturnsToLeak) {
            bugReportReturnsToLeak = false
            overlay = Overlay.LEAK_SHIELD
        } else {
            overlay = Overlay.NONE
        }
    }
    if (overlay != Overlay.NONE) {
        androidx.activity.compose.BackHandler { closeOverlay() }
    }

    // v1.0.15: the tab ride. Sliding one slot means the incoming page slides
    // in the travel direction (mirrored for RTL) with a short fade and a
    // subtle settle; jumping several slots (tile, deep link) is a fade so
    // nothing whips across the whole bar.
    val content: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier.fillMaxSize()) {
            // Tab pages ride a short directional slide+fade+settle (transform
            // and alpha only); multi-slot jumps and reduce-motion cross-fade.
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    val from = initialState.ordinal
                    val to = targetState.ordinal
                    if (reduced) {
                        fadeIn(tween(90)) togetherWith fadeOut(tween(90))
                    } else {
                        val forward = (to - from) > 0
                        val travelSign = (if (forward) 1 else -1) * (if (rtl) -1 else 1)
                        // Newer page ride: one soft spring carries slide +
                        // settle, the scale grows from the side the page
                        // arrives from, fades ease instead of snapping.
                        val originX = if (travelSign > 0) 0.72f else 0.28f
                        (
                            fadeIn(
                                tween(
                                    220,
                                    easing = androidx.compose.animation.core.FastOutSlowInEasing,
                                ),
                            ) +
                                slideInHorizontally(
                                    spring(
                                        dampingRatio = 0.92f,
                                        stiffness = 330f,
                                    ),
                                ) { it / 7 * travelSign } +
                                androidx.compose.animation.scaleIn(
                                    initialScale = 0.985f,
                                    transformOrigin = TransformOrigin(originX, 0.5f),
                                    animationSpec = spring(
                                        dampingRatio = 0.92f,
                                        stiffness = 330f,
                                    ),
                                )
                            ) togetherWith (
                            // Exit rides the SAME spring as the enter: the
                            // old fixed 220ms tween finished while the
                            // incoming spring was still travelling, so the
                            // pair visibly separated mid-ride.
                            fadeOut(tween(160)) +
                                slideOutHorizontally(
                                    spring(
                                        dampingRatio = 0.92f,
                                        stiffness = 330f,
                                    ),
                                ) { -it / 10 * travelSign } +
                                androidx.compose.animation.scaleOut(
                                    targetScale = 0.985f,
                                    transformOrigin = TransformOrigin(1f - originX, 0.5f),
                                    animationSpec = spring(
                                        dampingRatio = 0.92f,
                                        stiffness = 330f,
                                    ),
                                )
                            )
                    }
                },
                label = "tab-content",
            ) { current ->
                when (current) {
                    Tab.HOME -> HomeScreen(
                        onOpenProfiles = { tab = Tab.PROFILES },
                        onOpenAdvisor = { advisorOpen = true },
                        onOpenLeakShield = { overlay = Overlay.LEAK_SHIELD },
                        onOpenStats = { overlay = Overlay.STATS },
                        snackbar = snackbar,
                    )
                    Tab.PROFILES -> ProfilesScreen(snackbar = snackbar)
                    Tab.LOGS -> LogsScreen(
                        onOpenBugReport = {
                            bugReportReturnsToLeak = false
                            overlay = Overlay.BUG_REPORT
                        },
                    )
                    Tab.SETTINGS -> SettingsScreen(
                        snackbar = snackbar,
                        onOpenLeakShield = { overlay = Overlay.LEAK_SHIELD },
                        onOpenBugReport = {
                            bugReportReturnsToLeak = false
                            overlay = Overlay.BUG_REPORT
                        },
                    )
                }
            }
            // The detection sub-page slides over the tabs (and back out the
            // same way) instead of swapping in one frame; the tab page stays
            // composed underneath so its scroll/state survive the trip. The
            // predictive-back shrink still rides on top of the enter/exit.
            val advisorBack = rememberPredictiveBackProgress(enabled = advisorOpen) {
                advisorOpen = false
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = advisorOpen,
                enter = if (reduced) {
                    fadeIn(tween(90))
                } else {
                    slideInHorizontally(
                        spring(dampingRatio = 0.92f, stiffness = 330f),
                    ) { if (rtl) -it / 5 else it / 5 } +
                        androidx.compose.animation.scaleIn(
                            initialScale = 0.99f,
                            animationSpec = spring(dampingRatio = 0.92f, stiffness = 330f),
                        ) +
                        fadeIn(
                            tween(
                                220,
                                easing = androidx.compose.animation.core.FastOutSlowInEasing,
                            ),
                        )
                },
                exit = if (reduced) {
                    fadeOut(tween(90))
                } else {
                    // Same spring out as in, so the sub-page leaves with
                    // the weight it arrived with instead of a fixed tween.
                    androidx.compose.animation.slideOutHorizontally(
                        spring(dampingRatio = 0.92f, stiffness = 330f),
                    ) {
                        if (rtl) -it / 5 else it / 5
                    } + androidx.compose.animation.scaleOut(
                        targetScale = 0.99f,
                        animationSpec = spring(dampingRatio = 0.92f, stiffness = 330f),
                    ) + fadeOut(tween(160))
                },
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        // Consume taps on empty areas so the tab page
                        // underneath never answers through the overlay.
                        .clickable(
                            interactionSource = androidx.compose.runtime.remember {
                                androidx.compose.foundation.interaction.MutableInteractionSource()
                            },
                            indication = null,
                        ) {}
                        .predictiveBack(advisorBack),
                ) {
                    AdvisorScreen(
                        snackbar = snackbar,
                        onBack = { advisorOpen = false },
                    )
                }
            }
            // Leak shield / bug report / what's new ride over the tabs
            // exactly like the advisor sub-page: same slide+settle, the
            // tab page stays composed underneath, taps never fall
            // through, system back closes (handled above).
            val overlayBack = rememberPredictiveBackProgress(
                enabled = overlay != Overlay.NONE,
            ) { closeOverlay() }
            androidx.compose.animation.AnimatedVisibility(
                visible = overlay != Overlay.NONE,
                enter = if (reduced) {
                    fadeIn(tween(90))
                } else {
                    slideInHorizontally(
                        spring(dampingRatio = 0.92f, stiffness = 330f),
                    ) { if (rtl) -it / 5 else it / 5 } +
                        androidx.compose.animation.scaleIn(
                            initialScale = 0.99f,
                            animationSpec = spring(dampingRatio = 0.92f, stiffness = 330f),
                        ) +
                        fadeIn(
                            tween(
                                220,
                                easing = androidx.compose.animation.core.FastOutSlowInEasing,
                            ),
                        )
                },
                exit = if (reduced) {
                    fadeOut(tween(90))
                } else {
                    androidx.compose.animation.slideOutHorizontally(
                        spring(dampingRatio = 0.92f, stiffness = 330f),
                    ) {
                        if (rtl) -it / 5 else it / 5
                    } + androidx.compose.animation.scaleOut(
                        targetScale = 0.99f,
                        animationSpec = spring(dampingRatio = 0.92f, stiffness = 330f),
                    ) + fadeOut(tween(160))
                },
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .clickable(
                            interactionSource = androidx.compose.runtime.remember {
                                androidx.compose.foundation.interaction.MutableInteractionSource()
                            },
                            indication = null,
                        ) {}
                        .predictiveBack(overlayBack),
                ) {
                    // Keep the last real overlay composed through the
                    // exit animation instead of blanking mid-slide.
                    var shownOverlay by remember { mutableStateOf(Overlay.NONE) }
                    if (overlay != Overlay.NONE) shownOverlay = overlay
                    when (shownOverlay) {
                        Overlay.LEAK_SHIELD -> LeakShieldScreen(
                            strings = rememberLeakShieldStrings(),
                            onBack = closeOverlay,
                            onOpenBugReport = {
                                bugReportReturnsToLeak = true
                                overlay = Overlay.BUG_REPORT
                            },
                        )
                        Overlay.BUG_REPORT -> BugReportScreen(
                            strings = rememberBugReportStrings(),
                            onBack = closeOverlay,
                        )
                        Overlay.STATS -> Box(
                            Modifier.fillMaxSize()
                                .padding(bottom = LocalNavClearance.current),
                        ) { StatsScreen(snackbar = snackbar) }
                        Overlay.NONE -> Unit
                    }
                }
            }
        }
    }

    // v1.1.9: one wallpaper behind both layouts - the aurora sky at the
    // mode and intensity the Appearance section asks for, the glass cards
    // above it, and nothing behind the navigation island either way.
    Wallpaper(
        auroraMode = settings.auroraMode,
        intensityPct = 100, // fixed: intensity dial removed, mode remains
        modifier = Modifier.fillMaxSize(),
    ) {
        if (compact) {
            Box(Modifier.fillMaxSize()) {
                // v1.1.7's verdict on the v1.1.6 tide stands for good: NO
                // backdrop layer under the navigation, ever ("هیچ بکگراندی
                // پشتش نباشه"). v1.1.8 grew the bar itself into the Aether
                // Island - the rounded glass body, the dashed stitch seams,
                // the sliding pill - so the craft lives IN the bar while the
                // page scrolls under the open gap around it.
                // v1.0.23: the whole root breathes in on every (re)creation - a
                // theme or language switch reads as one soft arrival instead of
                // a hard swap, the smooth feel the user asked for.
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalNavClearance provides navBarFootprint,
                ) {
                    content(
                        Modifier
                            .fillMaxSize()
                            .softAppear(rise = 10.dp)
                            .statusBarsPadding(),
                    )
                }
                SnackbarHost(
                    snackbar,
                    Modifier
                        .align(Alignment.BottomCenter)
                        // On Configs the FAB sits just above the nav; the
                        // snackbar rides above the FAB instead of covering
                        // it (or being covered by it).
                        .padding(
                            bottom = navBarFootprint +
                                if (tab == Tab.PROFILES) 72.dp else 0.dp,
                        ),
                )
                // v1.1.0: the floating Dynamic Island is gone on the user's
                // ask - nothing floats above the bar on ANY tab now. The live
                // numbers stay where they belong: the Home card, the shade's
                // own status notification and the new home-screen widgets.
                AetherNavBar(
                    style = com.aethergui.app.core.NavStyle.ISLAND, // creative nav fixed
                    tabs = Tab.entries.map { it.icon to it.labelRes },
                    current = Tab.entries.indexOf(tab),
                    connected = state == ConnectionState.CONNECTED,
                    showLabels = true,
                    onSelect = { index ->
                        haptic(ExpressiveHaptic.Tap)
                        // v1.1.6, the reported stall: while the advisor sub-page
                        // was open, a tab tap changed the tab state but the
                        // advisor kept covering the screen - the tap looked
                        // swallowed ("میزنم روی تب خانه، نمیره تو صفحه خانه")
                        // and the whole app read as frozen. A tab tap now
                        // ALWAYS lands: the advisor closes and the chosen page
                        // arrives (the analysis itself keeps running and still
                        // posts its completion notification).
                        if (advisorOpen) advisorOpen = false
                        if (overlay != Overlay.NONE) closeOverlay()
                        tab = Tab.entries[index]
                    },
                    onBarHeightPx = { measuredBarPx = it },
                    // Floating pill above the gesture inset; nothing sits
                    // behind it and the page scrolls under the open gap.
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = NAV_BAR_MARGIN),
                )
            }
        } else {
            Box(Modifier.fillMaxSize()) {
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
                                    if (advisorOpen) advisorOpen = false
                                    if (overlay != Overlay.NONE) closeOverlay()
                                    tab = t
                                },
                            )
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        androidx.compose.runtime.CompositionLocalProvider(
                            LocalNavClearance provides 16.dp,
                        ) {
                        content(
                            Modifier
                                // v1.0.23: the whole root breathes in on every
                                // (re)creation - a theme or language switch reads
                                // as one soft arrival instead of a hard swap.
                                .softAppear(rise = 10.dp),
                        )
                        }
                        Box(
                            Modifier.matchParentSize(),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            SnackbarHost(
                                snackbar,
                                Modifier.padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    // Wide layout: clear the Configs FAB too.
                                    bottom = if (tab == Tab.PROFILES) 88.dp else 16.dp,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    // v1.1.7: the confirm-exit dialog itself. «خروج» moves the app to the
    // background the way the home button does - the tunnel is a foreground
    // service, it keeps running either way, and the dialog says exactly
    // that so nobody leaves by accident OR kills anything by leaving.

    val awaitingAccessCode by com.aethergui.app.core.AetherProcess.awaitingAccessCode.collectAsStateWithLifecycle()
    var accessCode by remember { mutableStateOf("") }
    if (awaitingAccessCode) {
        com.aethergui.app.ui.components.AetherAlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.access_code_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.access_code_body))
                    androidx.compose.material3.OutlinedTextField(
                        value = accessCode,
                        onValueChange = { accessCode = it.trim() },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = accessCode.isNotBlank(), onClick = {
                    com.aethergui.app.core.AetherProcess.submitAccessCode(accessCode)
                    accessCode = ""
                }) { Text(stringResource(R.string.access_code_submit)) }
            },
        )
    }
    if (confirmExitOpen) {
        com.aethergui.app.ui.components.AetherAlertDialog(
            onDismissRequest = { confirmExitOpen = false },
            title = { Text(stringResource(R.string.exit_confirm_title)) },
            text = { Text(stringResource(R.string.exit_confirm_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmExitOpen = false
                    (context as? android.app.Activity)?.moveTaskToBack(true)
                }) { Text(stringResource(R.string.exit_confirm_leave)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmExitOpen = false }) {
                    Text(stringResource(R.string.exit_confirm_stay))
                }
            },
        )
    }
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
    val reduced = rememberReducedMotion()
    val pillScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.96f,
        animationSpec = com.aethergui.app.ui.motion.motionSpec(reduced, stiffness = 380f),
        label = "railPillScale",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.1f else 1f,
        animationSpec = com.aethergui.app.ui.motion.motionSpec(reduced, stiffness = 520f),
        label = "railIconScale",
    )
    val railInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .softPressed(railInteraction, pressedScale = 0.94f)
            .graphicsLayer {
                scaleX = pillScale
                scaleY = pillScale
            }
            // v1.0.22: same 60% roundness on the wide-format rail.
            .clip(RoundedCornerShape(percent = NAV_ROUNDNESS_COMPOSE))
            .background(bg)
            .clickable(interactionSource = railInteraction, indication = null, onClick = onClick)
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
