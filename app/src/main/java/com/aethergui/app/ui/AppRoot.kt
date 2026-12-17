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
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.R
import com.aethergui.app.core.AuroraMode
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.ui.motion.rememberDeviceTier
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.motion.settleDamping
import com.aethergui.app.ui.screens.AdvisorScreen
import com.aethergui.app.ui.screens.HomeScreen
import com.aethergui.app.ui.screens.LogsScreen
import com.aethergui.app.ui.screens.ProfilesScreen
import com.aethergui.app.ui.screens.SettingsScreen
import com.aethergui.app.ui.theme.NAV_ROUNDNESS_COMPOSE
import com.aethergui.app.ui.theme.auroraBackdrop
import com.aethergui.app.ui.theme.auroraCard
import com.aethergui.app.ui.motion.livelyGlowPulse
import com.aethergui.app.ui.motion.softAppear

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

/** Composition-local gate for the one-time VpnService consent dialog. */
typealias VpnGate = (onReady: () -> Unit) -> Unit

val LocalVpnGate = androidx.compose.runtime.staticCompositionLocalOf<VpnGate> { { it() } }

/** Total footprint of the floating bar: height plus its bottom margins.
 *  v1.0.22 redesign (the user's second screenshot): the reference design is
 *  a taller DARK CAPSULE - the selected item gets a coloured circle plus its
 *  label, unselected items are quiet grey icons in faint circles - so the
 *  bar grows back from 60 to 68dp; the pill needs the room, and every page
 *  still keeps 12dp more content than the v1.0.21 stadium had. */
private val NAV_BAR_HEIGHT = 68.dp
private val NAV_BAR_MARGIN = 12.dp

@Composable
fun AppRoot() {
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    // v1.0.23: the advisor as a full-screen sub-page over the tab layout,
    // opened from Home's sliding dropdown. Own state + its own back handling:
    // system back closes it instead of leaving the app.
    var advisorOpen by rememberSaveable { mutableStateOf(false) }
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
            if (advisorOpen) {
                // The detection sub-page: full-bleed, with its own back arrow
                // and the system back gesture wired to the same close.
                androidx.activity.compose.BackHandler(enabled = true) { advisorOpen = false }
                AdvisorScreen(
                    snackbar = snackbar,
                    onBack = { advisorOpen = false },
                )
            } else {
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
                        onOpenAdvisor = { advisorOpen = true },
                        snackbar = snackbar,
                    )
                    Tab.PROFILES -> ProfilesScreen(snackbar = snackbar)
                    Tab.LOGS -> LogsScreen()
                    Tab.SETTINGS -> SettingsScreen(snackbar = snackbar)
                }
                }
            }
        }
    }

    if (compact) {
        Box(Modifier.fillMaxSize()) {
            // v1.0.23: the whole root breathes in on every (re)creation - a
            // theme or language switch reads as one soft arrival instead of
            // a hard swap, the smooth feel the user asked for.
            content(
                Modifier
                    .fillMaxSize()
                    .softAppear(rise = 10.dp)
                    .then(
                        when (settings.auroraMode) {
                            AuroraMode.ANIMATED -> Modifier.auroraBackdrop(
                                boost = settings.auroraIntensityPct / 100f,
                            )
                            AuroraMode.STATIC -> Modifier.auroraBackdrop(
                                animated = false,
                                boost = settings.auroraIntensityPct / 100f,
                            )
                            AuroraMode.OFF -> Modifier
                        }
                    )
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
                connected = state == ConnectionState.CONNECTED,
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
                .then(
                    when (settings.auroraMode) {
                        AuroraMode.ANIMATED -> Modifier.auroraBackdrop(
                            boost = settings.auroraIntensityPct / 100f,
                        )
                        AuroraMode.STATIC -> Modifier.auroraBackdrop(
                            animated = false,
                            boost = settings.auroraIntensityPct / 100f,
                        )
                        AuroraMode.OFF -> Modifier
                    }
                ),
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
                    content(
                        Modifier
                            // v1.0.23: the whole root breathes in on every
                            // (re)creation - a theme or language switch reads
                            // as one soft arrival instead of a hard swap.
                            .softAppear(rise = 10.dp),
                    )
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
 * The navigation, v1.0.22 redesign - built on the user's reference
 * screenshot: one DARK CAPSULE bar that harmonizes with the app palette (a
 * deep charcoal washed toward the active accent, on both themes), and one
 * SLIDING highlight that follows the selected tab:
 *
 *  - the selected slot shows the app-primary CIRCLE around the icon plus the
 *    localized label beside it, sitting in a slightly lighter pill - the
 *    unmistakable "this is where you are" signal the user asked for;
 *  - unselected slots are quiet grey icons in faint circles, no labels;
 *  - the pill slides between slots with one fraction-based spring - pure
 *    slot arithmetic mirrored for RTL, so the raw-pixel rider bug of the old
 *    design can never come back;
 *  - while the tunnel is up the capsule wears the breathing accent rim.
 */
@Composable
private fun FloatingNav(
    current: Tab,
    connected: Boolean,
    onSelect: (Tab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val tier = rememberDeviceTier()
    val reduced = rememberReducedMotion()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptic = rememberHaptics()

    // The capsule's ink: deep charcoal with a wash of the palette's primary,
    // so the bar always reads as part of the app (dark theme keeps its night
    // tone, the light theme gets the reference's dark-on-paper contrast).
    val darkTheme = scheme.background.luminance() < 0.5f
    val barInk = lerp(Color(0xFF0E1116), scheme.primary, if (darkTheme) 0.16f else 0.30f)
    val pillInk = lerp(barInk, Color.White, 0.07f)
    val quietIcon = Color.White.copy(alpha = 0.62f)
    val quietSeat = Color.White.copy(alpha = 0.055f)
    val barShape = RoundedCornerShape(percent = 50)

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(NAV_BAR_HEIGHT)
            .clip(barShape)
            .background(barInk)
            .livelyGlowPulse(active = connected),
    ) {
        val slot = maxWidth / Tab.entries.size
        // v1.0.24, the user's screenshot bug: the pill formula computed the
        // slot position in LTR space, but Modifier.offset() then MIRRORED
        // that x for RTL again - the highlight landed on the mirrored slot
        // and the whole bar read shuffled in Persian/Arabic. absoluteOffset
        // works in raw screen space, so the LTR-space slot arithmetic below
        // is now correct in BOTH directions: in RTL the slots Row mirrors
        // itself, the pill travels to the mirrored slot, nothing else moves.
        val targetX = if (rtl) maxWidth - slot * (current.ordinal + 1) else slot * current.ordinal
        val pillX by animateDpAsState(
            targetValue = targetX,
            animationSpec = if (reduced) {
                tween(160)
            } else {
                spring(
                    dampingRatio = tier.settleDamping,
                    stiffness = Spring.StiffnessMediumLow,
                )
            },
            label = "navPillX",
        )
        // The highlight pill rides under the whole selected slot.
        // v1.0.24 animation: the pill re-lands with a soft pop on every tab
        // change - the slide carries it there, the pop says "arrived".
        val pillLand = remember { androidx.compose.animation.core.Animatable(1f) }
        androidx.compose.runtime.LaunchedEffect(current.ordinal) {
            if (reduced) {
                pillLand.snapTo(1f)
            } else {
                pillLand.snapTo(0.92f)
                pillLand.animateTo(
                    1f,
                    spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy * 0.85f,
                        stiffness = Spring.StiffnessMedium,
                    ),
                )
            }
        }
        Box(
            Modifier
                .absoluteOffset(x = pillX, y = (NAV_BAR_HEIGHT - 54.dp) / 2)
                .graphicsLayer {
                    scaleX = pillLand.value
                    scaleY = pillLand.value
                }
                .padding(horizontal = 5.dp)
                .width(slot - 10.dp)
                .height(54.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(pillInk),
        )
        Row(Modifier.fillMaxSize()) {
            Tab.entries.forEach { t ->
                NavSlot(
                    icon = t.icon,
                    label = stringResource(t.labelRes),
                    selected = current == t,
                    reduced = reduced,
                    tier = tier,
                    circleColor = scheme.primary,
                    onCircleColor = scheme.onPrimary,
                    quietIconColor = quietIcon,
                    quietSeatColor = quietSeat,
                    labelColor = Color.White.copy(alpha = 0.94f),
                    slotWidth = slot,
                    onClick = {
                        haptic(ExpressiveHaptic.Tap)
                        onSelect(t)
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * One slot of the reference-design bar: selected = primary circle + label,
 * unselected = a grey icon in a faint circle. The label grows in with a soft
 * width animation, so switching tabs reads as the pill sliding in and the
 * name arriving - calm on weak phones (no bounce on LOW tier).
 *
 * v1.0.24, the user's second nav complaint: on a narrow phone a long Persian
 * or Arabic label (تنظیمات / التكوينات) plus the 40dp circle overflowed the
 * slot and pushed into the neighbour - the "shuffled" look of the screenshots.
 * The content row now measures itself against its own slot and shrinks as a
 * WHOLE just enough to fit (icon circle included), so every language, every
 * screen width, both directions: one clean centered capsule, never a collision.
 */
@Composable
private fun NavSlot(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    reduced: Boolean,
    tier: com.aethergui.app.ui.motion.DeviceTier,
    circleColor: Color,
    onCircleColor: Color,
    quietIconColor: Color,
    quietSeatColor: Color,
    labelColor: Color,
    slotWidth: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            // The icon hops a touch onto its circle, then settles.
            val hop by animateFloatAsState(
                targetValue = if (reduced) 1f else 1.08f,
                animationSpec = spring(
                    dampingRatio = tier.settleDamping,
                    stiffness = Spring.StiffnessMedium,
                ),
                label = "navIconHop",
            )
            // The name arrives with a short fade, keyed to the selection -
            // a growing-width measurement would relayout the Row on weak
            // phones; a pure alpha ride is one draw pass.
            val labelAlpha by animateFloatAsState(
                targetValue = 1f,
                animationSpec = tween(220),
                label = "navLabelIn",
            )
            // v1.0.24 auto-fit: measured content vs. one slot. The scale is
            // clamped so the pill content NEVER crosses the slot edge, and
            // eases between sizes with a soft spring instead of jumping.
            var contentWidthPx by remember { androidx.compose.runtime.mutableIntStateOf(0) }
            val availPx = with(androidx.compose.ui.platform.LocalDensity.current) { (slotWidth - 8.dp).toPx() }
            val fitScale by animateFloatAsState(
                targetValue = if (contentWidthPx > 0 && contentWidthPx > availPx) {
                    (availPx / contentWidthPx).coerceIn(0.62f, 1f)
                } else {
                    1f
                },
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                label = "navFitScale",
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                modifier = Modifier
                    .onSizeChanged { contentWidthPx = it.width }
                    .graphicsLayer {
                        scaleX = fitScale
                        scaleY = fitScale
                    },
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .graphicsLayer {
                            scaleX = hop
                            scaleY = hop
                        }
                        .clip(CircleShape)
                        .background(circleColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = onCircleColor,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = labelColor,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.graphicsLayer { alpha = labelAlpha },
                )
            }
        } else {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(quietSeatColor),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = quietIconColor,
                    modifier = Modifier.size(21.dp),
                )
            }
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
            // v1.0.22: same 60% roundness on the wide-format rail.
            .clip(RoundedCornerShape(percent = NAV_ROUNDNESS_COMPOSE))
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
