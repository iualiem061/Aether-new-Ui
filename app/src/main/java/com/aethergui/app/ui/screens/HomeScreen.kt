package com.aethergui.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import com.aethergui.app.ui.motion.motionSpec
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.components.AetherAlertDialog
import com.aethergui.app.ui.components.labelRes
import com.aethergui.app.ui.motion.accordionEnter
import com.aethergui.app.ui.motion.accordionExit
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Troubleshoot
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.BuildConfig
import com.aethergui.app.R
import com.aethergui.app.core.AetherArgs
import com.aethergui.app.core.AetherProcess
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.Countries
import com.aethergui.app.core.CorePhase
import com.aethergui.app.core.Method
import com.aethergui.app.core.TrafficMode
import com.aethergui.app.core.methodLabel
import com.aethergui.app.core.BestConnectionPlanner
import com.aethergui.app.core.LeakShield
import com.aethergui.app.core.OneTapOutcome
import com.aethergui.app.ui.components.BestConnectionCard
import com.aethergui.app.ui.components.SpeedTestCard
import com.aethergui.app.ui.components.MethodAvatar
import com.aethergui.app.ui.components.SelectedCheck
import com.aethergui.app.ui.components.StatusBadge
import com.aethergui.app.ui.components.WarpStatusBadge
import com.aethergui.app.ui.components.premiumSheenOnce
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.ui.motion.DigitRoll
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.softAppear
import com.aethergui.app.ui.motion.softPressed
import com.aethergui.app.ui.motion.softListItem
import com.aethergui.app.ui.theme.AetherTextStyles
import com.aethergui.app.ui.theme.aetherModule
import com.aethergui.app.ui.theme.Aether
import com.aethergui.app.ui.motion.CountUpText
import com.aethergui.app.ui.motion.MarqueeText
import com.aethergui.app.ui.motion.livelyBounceIn
import com.aethergui.app.ui.motion.livelyGlowPulse
import com.aethergui.app.core.LinkMonitor
import com.aethergui.app.core.LinkQuality
import com.aethergui.app.core.Profile
import com.aethergui.app.core.ProfileTester
import com.aethergui.app.util.Format
import kotlinx.coroutines.launch

/**
 * Home tab, built on the Hub pattern: greeting eyebrow, the hero connect
 * control, mode switch, live readouts and the exit-info card. Detection and
 * the core log are top-level tabs now, so the home stays clean.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    onOpenProfiles: () -> Unit,
    onOpenAdvisor: () -> Unit,
    snackbar: SnackbarHostState,
    onOpenLeakShield: () -> Unit = {},
) {
    val context = LocalContext.current
    val haptic = rememberHaptics()
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val state by ConnectionManager.state.collectAsStateWithLifecycle()
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    val ip by ConnectionManager.ipInfo.collectAsStateWithLifecycle()
    val usageDays by ConnectionManager.stats.days.collectAsStateWithLifecycle()
    val ipProtected by ConnectionManager.ipProtected.collectAsStateWithLifecycle()
    val error by ConnectionManager.lastError.collectAsStateWithLifecycle()
    val errorHint by ConnectionManager.errorHint.collectAsStateWithLifecycle()
    val linkQuality by LinkMonitor.quality.collectAsStateWithLifecycle()
    val phase by AetherProcess.phase.collectAsStateWithLifecycle()
    val session by ConnectionManager.stats.session.collectAsStateWithLifecycle()
    val speeds by ConnectionManager.stats.speeds.collectAsStateWithLifecycle()

    // v1.0.23: the shade's runtime permission, asked the standard way from the
    // blocked-notification banner - one tap, right here, no settings hunt.
    val notifRequest = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { }

    // v1.0.21, Feature B: the quick switcher's data - every profile, the
    // active pick, and the tester's verdicts for the latency badges.
    val allProfiles by ConnectionManager.profiles.profiles.collectAsStateWithLifecycle()
    val healthMap by ProfileTester.health.collectAsStateWithLifecycle()
    var showDetails by remember { mutableStateOf(false) }

    val activeProfile = ConnectionManager.activeProfile()
    val vpnGate = com.aethergui.app.ui.LocalVpnGate.current
    val latency by ConnectionManager.latencyMs.collectAsStateWithLifecycle()
    val originIp by ConnectionManager.originIpInfo.collectAsStateWithLifecycle()

    // One-tap best connection: the planner chain + failover episode,
    // replanned whenever the measured evidence moves (profiles, TCP
    // verdicts, advisor routes, active pick, connection state). The
    // card highlights only a highlightable (measured) plan.
    val bestPlan by ConnectionManager.bestPlan.collectAsStateWithLifecycle()
    val failoverState by ConnectionManager.failoverState.collectAsStateWithLifecycle()
    val advisorRoutes by com.aethergui.app.core.Availability.routes
        .collectAsStateWithLifecycle()
    val testProgress by ProfileTester.progress.collectAsStateWithLifecycle()
    LaunchedEffect(allProfiles, healthMap, advisorRoutes, settings.activeProfileId, state) {
        ConnectionManager.planBestConnection()
    }
    // Honest leak label from the shield model: PARTIAL and UNKNOWN
    // read as themselves, never collapsed into "-" or "Protected".
    val leakReport = if (state == ConnectionState.CONNECTED) {
        LeakShield.evaluate(
            LeakShield.Input(
                connectionState = state,
                mode = ConnectionManager.activeMode,
                exitIp = ip,
                originIp = originIp,
                ipLookupEnabled = settings.ipLookup,
                splitMode = settings.splitMode,
                splitPackageCount = settings.splitPackages.size,
                smartIranianBypass = settings.smartIranianBypass,
                routeDirectCount = LeakShield.routeDirectCount(
                    activeProfile?.routeDirect.orEmpty(),
                ),
                dnsServersRaw = settings.dnsServers,
            ),
        )
    } else {
        null
    }
    val leakLabel = when {
        ipProtected == false -> stringResource(R.string.leak_detected_short)
        leakReport == null -> stringResource(R.string.leak_shield_state_unknown)
        else -> stringResource(
            when (leakReport.overall) {
                LeakShield.ShieldState.PROVEN -> R.string.leak_protected_short
                LeakShield.ShieldState.PARTIAL -> R.string.leak_shield_state_partial
                LeakShield.ShieldState.EXPOSED -> R.string.leak_detected_short
                LeakShield.ShieldState.UNKNOWN -> R.string.leak_shield_state_unknown
            },
        )
    }


    val homeScroll = rememberScrollState()
    var speedExpanded by rememberSaveable { mutableStateOf(false) }
    var speedCardTop by remember { mutableStateOf(0) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(homeScroll)
            .padding(top = 12.dp, bottom = com.aethergui.app.ui.LocalNavClearance.current + 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val homeDark = rememberHomeDark()
        HomeCheckpointHeader(
            dark = homeDark,
            versionLabel = stringResource(
                R.string.core_version_fmt,
                BuildConfig.AETHER_CORE_VERSION,
                BuildConfig.VERSION_NAME,
            ),
        )

        error?.let { message ->
            AnimatedVisibility(
                visible = true,
                enter = accordionEnter(),
                exit = accordionExit(),
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        // v1.0.24: the failure card arrives with the soft rise
                        // every other banner uses, instead of popping in place.
                        .softAppear(rise = 10.dp),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        // v1.0.15: the "what now" line - offline phone, local
                        // engine fault, slow line. One short sentence under
                        // the failure, never guessing.
                        errorHint?.let { hint ->
                            Text(
                                text = hint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f),
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
            }
        }

        // v1.0.20: when the system hides the app's notifications (the Android
        // 13+ runtime permission or an OEM toggle), the whole foreground
        // notification - the live speed row included - is invisible while the
        // tunnel still runs. One soft banner on home says why and jumps
        // straight to the exact setting instead of the user hunting for it.
        if (!com.aethergui.app.service.NotificationHelper.areEnabled(context)) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .softAppear(delayMillis = 30, rise = 8.dp),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.general_notif_blocked_title),
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Text(
                        text = stringResource(R.string.general_notif_blocked_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    TextButton(onClick = {
                        // v1.0.23: the standard dialog first - one tap grants the
                        // shade back; the system settings page stays the fallback
                        // for ROMs that permanently deny the runtime prompt.
                        if (android.os.Build.VERSION.SDK_INT >= 33) {
                            val launched = runCatching {
                                notifRequest.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            }.isSuccess
                            if (!launched) {
                                runCatching {
                                    context.startActivity(
                                        android.content.Intent(
                                            android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS,
                                        ).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName),
                                    )
                                }
                            }
                        } else {
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(
                                        android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS,
                                    ).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName),
                                )
                            }
                        }
                    }) {
                        Text(stringResource(R.string.general_notif_blocked_action))
                    }
                }
            }
        }

        // v1.0.15: honest link chip - the app tells the person when the
        // internet itself is off (no wifi/data) or the line is crawling,
        // instead of letting every failure look the same.
        if (settings.linkAlerts) {
            val offline = linkQuality == LinkQuality.OFFLINE
            val weak = state == ConnectionState.CONNECTED && (latency ?: 0L) > 700L
            val chipRes = when {
                offline -> R.string.link_status_offline
                weak -> R.string.link_status_weak
                else -> null
            }
            chipRes?.let { res ->
                Row(
                    Modifier
                        .padding(horizontal = 16.dp)
                        .softAppear(delayMillis = 60),
                ) {
                    StatusBadge(
                        text = stringResource(res),
                        color = if (offline) {
                            MaterialTheme.colorScheme.error
                        } else {
                            Aether.extended.highlight
                        },
                        pulse = true,
                    )
                }
            }
        }

        var confirmDisconnect by remember { mutableStateOf(false) }
        val toggleConnection: () -> Unit = {
            when (state) {
                ConnectionState.CONNECTED, ConnectionState.CONNECTING,
                ConnectionState.DISCONNECTING,
                -> {
                    if (state == ConnectionState.CONNECTED && settings.confirmDisconnect) {
                        confirmDisconnect = true
                    } else {
                        ConnectionManager.disconnect(context)
                    }
                }
                else -> {
                    // No profiles yet: guide to the configs tab first. The VPN
                    // consent gate must not run before there is anything to
                    // connect with.
                    if (allProfiles.isEmpty()) {
                        haptic(ExpressiveHaptic.Tap)
                        onOpenProfiles()
                    } else {
                        vpnGate {
                            ConnectionManager.connect(context, settings.defaultMode)
                        }
                    }
                }
            }
        }
        val heroCountry = homeCountryCode(ip?.loc ?: "", activeProfile)
        HomeHeroCard(
            state = state,
            phaseText = when (state) {
                ConnectionState.CONNECTING -> phaseLabel(phase)
                ConnectionState.ERROR -> error ?: ""
                else -> ""
            },
            dark = homeDark,
            onToggle = toggleConnection,
            onOpenAdvisor = { haptic(ExpressiveHaptic.Tap); onOpenAdvisor() },
            downloadBytesPerSec = speeds.lastOrNull()?.rxPerSec ?: 0.0,
            uploadBytesPerSec = speeds.lastOrNull()?.txPerSec ?: 0.0,
        )
        if (allProfiles.isEmpty()) {
            HomeEmptyProfilesGuide(
                dark = homeDark,
                onOpenProfiles = { haptic(ExpressiveHaptic.Tap); onOpenProfiles() },
            )
        }
        // One-tap best connection + auto-failover status. Consent goes
        // through the same VPN gate as every connect; the outcome is
        // reported honestly (started / already there / no evidence /
        // consent missing) and nothing launches on a guess.
        BestConnectionCard(
            plan = bestPlan,
            failover = failoverState,
            state = state,
            activeProfileId = settings.activeProfileId,
            testRunning = testProgress.running,
            onConnectBest = {
                haptic(ExpressiveHaptic.Confirm)
                vpnGate {
                    when (val outcome = ConnectionManager.connectBest(context)) {
                        is OneTapOutcome.Started -> scope.launch {
                            snackbar.showSnackbar(
                                if (outcome.alreadyConnected) {
                                    context.getString(R.string.best_already)
                                } else {
                                    context.getString(
                                        R.string.best_started_fmt,
                                        outcome.candidate.profile.name,
                                    )
                                },
                            )
                        }
                        is OneTapOutcome.NoEvidence -> scope.launch {
                            snackbar.showSnackbar(
                                context.getString(
                                    when (outcome.plan.emptyReason) {
                                        BestConnectionPlanner.EmptyReason.NO_PROFILES ->
                                            R.string.best_empty_no_profiles
                                        BestConnectionPlanner.EmptyReason
                                            .ALL_EVIDENCE_STALE_OR_FAILED ->
                                            R.string.best_empty_stale
                                        BestConnectionPlanner.EmptyReason
                                            .NO_AETHER_BASE_PROFILE ->
                                            R.string.best_empty_no_base
                                        else -> R.string.best_empty_no_evidence
                                    },
                                ),
                            )
                        }
                        is OneTapOutcome.NeedsVpnConsent -> scope.launch {
                            snackbar.showSnackbar(
                                context.getString(R.string.error_vpn_permission),
                            )
                        }
                    }
                }
            },
            onRunAdvisor = {
                haptic(ExpressiveHaptic.Tap)
                onOpenAdvisor()
            },
            onTestConfigs = {
                haptic(ExpressiveHaptic.Confirm)
                ProfileTester.testAll(
                    scope,
                    allProfiles,
                    settings.activeProfileId,
                    latency,
                )
            },
            onAddConfig = {
                haptic(ExpressiveHaptic.Tap)
                onOpenProfiles()
            },
            modifier = Modifier.padding(horizontal = 14.dp),
        )
        HomeModeSegmented(
            mode = settings.defaultMode,
            socksPort = settings.socksPort,
            dark = homeDark,
            onPick = { mode ->
                haptic(ExpressiveHaptic.Tap)
                ConnectionManager.settings.update { it.copy(defaultMode = mode) }
            },
        )
        HomeCircularStats(
            history = speeds,
            totalRx = session.rx,
            totalTx = session.tx,
            durationText = Format.duration(
                if (state == ConnectionState.CONNECTED) elapsedFrom(session.startedAt) else 0L,
            ),
            latencyMs = latency,
            methodLabelText = activeProfile?.methodLabel ?: "—",
            dark = homeDark,
        )
        // Board speed pill: expands the REAL speed test card below and
        // scrolls to it; values are the live tunnel speeds.
        HomeSpeedPill(
            downText = Format.speed(speeds.lastOrNull()?.rxPerSec ?: 0.0),
            upText = Format.speed(speeds.lastOrNull()?.txPerSec ?: 0.0),
            dark = homeDark,
            onClick = {
                haptic(ExpressiveHaptic.Tap)
                speedExpanded = true
                scope.launch {
                    homeScroll.animateScrollTo((speedCardTop - 12).coerceAtLeast(0))
                }
            },
        )
        activeProfile?.let { profile ->
            HomeActiveConfigPill(
                profile = profile,
                dark = homeDark,
                onClick = { haptic(ExpressiveHaptic.Tap); showDetails = true },
            )
        }
        if (state == ConnectionState.CONNECTED) {
            HomeExitTicket(
                ip = ip?.ip ?: "",
                countryLabel = if (heroCountry.isNotBlank()) {
                    Countries.displayName(
                        heroCountry,
                        LocalConfiguration.current.locales[0],
                    ) + " · " + heroCountry
                } else {
                    stringResource(R.string.home_checking_exit)
                },
                warpOn = ip?.warpOn == true,
                colo = ip?.colo ?: "",
                leakLabel = leakLabel,
                dark = homeDark,
                onOpenLeakShield = {
                    haptic(ExpressiveHaptic.Tap)
                    onOpenLeakShield()
                },
                onCopyIp = { text ->
                    clipboard.setText(AnnotatedString(text))
                    haptic(ExpressiveHaptic.Confirm)
                    scope.launch { snackbar.showSnackbar(context.getString(R.string.copied_to_clipboard)) }
                },
            )
        }

        // Data used today + daily limit progress/warning, from the real
        // per-day counters. Always shown: today's usage is real in every
        // state, and the warning must be visible before the next connect.
        HomeDataUsageCard(
            today = com.aethergui.app.core.DataUsageLimit.todayUsage(usageDays),
            limitMode = settings.dailyDataLimitMode,
            limitBytes = com.aethergui.app.core.DataUsageLimit.limitBytes(settings),
            dark = homeDark,
        )

        if (confirmDisconnect) {
            AetherAlertDialog(
                onDismissRequest = { confirmDisconnect = false },
                title = { Text(stringResource(R.string.confirm_disconnect_title)) },
                text = { Text(stringResource(R.string.confirm_disconnect_text)) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmDisconnect = false
                        ConnectionManager.disconnect(context)
                    }) { Text(stringResource(R.string.confirm_disconnect_yes)) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDisconnect = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                },
            )
        }

        // v1.0.21, Feature B: the quick switcher - one horizontal row of the
        // profiles, tap = instant switch (even mid-session), hold = single
        // TCP test. Hidden while there is nothing to switch between.
        if (allProfiles.size >= 2) {
            QuickProfileSwitcher(
                profiles = allProfiles,
                activeId = settings.activeProfileId,
                connected = state == ConnectionState.CONNECTED,
                connecting = state == ConnectionState.CONNECTING,
                liveLatencyMs = latency,
                healthMap = healthMap,
                onSwitch = { id ->
                    haptic(ExpressiveHaptic.Confirm)
                    ConnectionManager.switchProfile(context, id)
                },
                onTestOne = { profile ->
                    haptic(ExpressiveHaptic.Tap)
                    ProfileTester.testSingle(
                        scope,
                        profile,
                        isLiveActive = profile.id == settings.activeProfileId && latency != null,
                        liveLatencyMs = latency,
                    )
                },
                onOpenProfiles = onOpenProfiles,
            )
        }

        // v1.0.23: the detection (advisor) module - the old bottom-bar tab
        // moved home as one sliding dropdown field, exactly the pattern the
        // quick switcher uses. Unfolds INLINE into the two actions: the full
        // detection page and the one-tap quick check of this network. No
        // popup windows; the list scrolls with the page and never misplaces
        // itself in RTL.
        AdvisorLauncher(
            onOpen = {
                haptic(ExpressiveHaptic.Tap)
                onOpenAdvisor()
            },
            onQuickCheck = {
                haptic(ExpressiveHaptic.Confirm)
                val base = activeProfile
                    ?: ConnectionManager.profiles.profiles.value.firstOrNull()
                    ?: com.aethergui.app.core.Profile(id = "advisor", name = "Advisor")
                com.aethergui.app.core.NetworkAdvisor.reset()
                com.aethergui.app.core.NetworkAdvisor.start(context, base)
                scope.launch {
                    snackbar.showSnackbar(context.getString(R.string.advisor_started_hint))
                }
            },
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .softAppear(delayMillis = 60, rise = 8.dp),
        )

        // v1.0.26: the REAL speed test card (the user's ask) - Cloudflare
        // measured through the active path (the tunnel in VPN mode, the
        // local proxy in SOCKS mode), the ticked 270-degree dial and the
        // rolling live numeral. It rides under the live readouts so both
        // meters live on the same screen.
        SpeedTestCard(
            mode = settings.defaultMode,
            socksPort = settings.socksPort,
            expandedOverride = speedExpanded,
            onExpandedChange = { speedExpanded = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .onGloballyPositioned { speedCardTop = it.positionInParent().y.toInt() }
                .softAppear(delayMillis = 90, rise = 10.dp),
        )

        // v1.0.20: the measured suggestion. When the advisor has already
        // proven a route on THIS network, one tap applies it to the active
        // profile - a real measurement, not a guess, exactly what the user
        // asked for after the exit-location surprises.
        if (state == ConnectionState.DISCONNECTED) {
            val measured by com.aethergui.app.core.Availability.routes.collectAsStateWithLifecycle()
            // Only a PROVEN route is suggested: fresh, and a pinned exit
            // that really landed in the pinned country (ProvenRoutes).
            val best = com.aethergui.app.core.ProvenRoutes.bestProven(
                measured, System.currentTimeMillis(),
            )
            best?.let { entry ->
                val m = runCatching { Method.valueOf(entry.method) }.getOrNull()
                if (m != null) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .softAppear(delayMillis = 60, rise = 8.dp),
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                text = stringResource(R.string.suggest_title),
                                style = MaterialTheme.typography.titleSmallEmphasized,
                            )
                            Text(
                                text = stringResource(
                                    R.string.suggest_body_fmt,
                                    m.methodLabel,
                                    entry.exitCountry.ifBlank { entry.exit.ifBlank { "-" } },
                                    String.format(java.util.Locale.US, "%.1fs", entry.ms / 1000.0),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                            TextButton(onClick = {
                                haptic(ExpressiveHaptic.Confirm)
                                val p = activeProfile
                                if (p != null) {
                                    // Mirror the exact probed route - a
                                    // MASQUE|DE verdict was proven through
                                    // the DE handshake helper, and applying
                                    // it must keep that helper.
                                    com.aethergui.app.core.ProvenRoutes
                                        .applyToProfile(p, entry)
                                        ?.let { ConnectionManager.profiles.upsert(it) }
                                }
                            }) {
                                Text(stringResource(R.string.suggest_apply))
                            }
                        }
                    }
                }
            }
        }

        // Exit info card.
        if (state == ConnectionState.CONNECTED) {
            ExitCard(
                ip = ip,
                leakLabel = leakLabel,
                onOpenLeakShield = {
                    haptic(ExpressiveHaptic.Tap)
                    onOpenLeakShield()
                },
                requestedExit = activeProfile?.exitLoc ?: "",
                showTorProxy = activeProfile?.method == Method.TOR,
                showPsiphonProxy = activeProfile?.method == Method.PSIPHON,
                socksPort = if (settings.defaultMode == TrafficMode.SOCKS) settings.socksPort else null,
                staticIp = settings.staticIp,
                onCopy = { text ->
                    clipboard.setText(AnnotatedString(text))
                    haptic(ExpressiveHaptic.Confirm)
                    scope.launch { snackbar.showSnackbar(context.getString(R.string.copied_to_clipboard)) }
                },
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .softAppear(delayMillis = 100, rise = 10.dp),
            )
        }

        // Active profile row: the avatar breathes while the tunnel runs and the
        // whole card yields softly under the finger. v1.0.21: the tap opens
        // the connection DETAILS sheet - the full session readout; the configs
        // tab stays one nav-bar tap away.
        activeProfile?.let { profile ->
            val cardInteraction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                interactionSource = cardInteraction,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .softPressed(cardInteraction, pressedScale = 0.97f)
                    .softAppear(delayMillis = 80, rise = 8.dp),
                onClick = { showDetails = true },
            ) {
                Row(
                    Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    MethodAvatar(profile.method, 44.dp, active = state == ConnectionState.CONNECTED)
                    Column(Modifier.weight(1f)) {
                        Text(profile.name, style = MaterialTheme.typography.titleMediumEmphasized)
                        Text(
                            text = profile.methodLabel + " · " +
                                profile.peer.ifBlank {
                                    stringResource(R.string.profile_scan_mode) + ": " +
                                        stringResource(profile.scanMode.labelRes)
                                },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    SelectedCheck()
                }
            }
        }
    }

    // v1.0.21, Feature D: the connection details sheet.
    if (showDetails) {
        ConnectionDetailsSheet(
            onDismiss = { showDetails = false },
            onCopied = {
                haptic(ExpressiveHaptic.Confirm)
                scope.launch { snackbar.showSnackbar(context.getString(R.string.copied_to_clipboard)) }
            },
        )
    }
}


/**
 * Empty state: no profile exists yet, so Home guides straight to the configs
 * tab (free sources / manual import live there) instead of offering a
 * connect that cannot work. Same pill language as the board cards; the text
 * keeps its full width and the action is its own full-width pill below it,
 * so nothing is ever squeezed on a narrow screen.
 */
@Composable
private fun HomeEmptyProfilesGuide(dark: Boolean, onOpenProfiles: () -> Unit) {
    val ink = if (dark) androidx.compose.ui.graphics.Color.White else androidx.compose.ui.graphics.Color(0xFF0B0D10)
    val muted = if (dark) androidx.compose.ui.graphics.Color(0xFF9A9A9A) else androidx.compose.ui.graphics.Color(0xFF5B6472)
    Surface(
        onClick = onOpenProfiles,
        shape = RoundedCornerShape(32.dp),
        color = if (dark) MaterialTheme.colorScheme.surfaceContainerLow else androidx.compose.ui.graphics.Color.White,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (dark) androidx.compose.ui.graphics.Color(0xFF222222) else androidx.compose.ui.graphics.Color(0xFFE4E9F1),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .softAppear(delayMillis = 40, rise = 8.dp),
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(HomeTokens.Accent.copy(alpha = if (dark) 0.18f else 0.10f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Public,
                        contentDescription = null,
                        tint = HomeTokens.Accent,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.home_no_profiles_title),
                        color = ink,
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        softWrap = true,
                    )
                    Text(
                        text = stringResource(R.string.home_no_profiles_body),
                        color = muted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        softWrap = true,
                    )
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(50))
                    .background(HomeTokens.Accent)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.home_no_profiles_action),
                        color = androidx.compose.ui.graphics.Color.White,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        softWrap = true,
                    )
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = androidx.compose.ui.graphics.Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/** One centred stat cell: quiet eyebrow, big rolling value beneath. */
@Composable
private fun StatCell(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    tint: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        DigitRoll(
            text = value,
            style = AetherTextStyles.dataMedium.copy(color = tint),
        )
    }
}

/**
 * The live-readout module: one aurora card carrying a centred 2x2 grid
 * (session clock, tunnel latency, download, upload) plus one airy row of
 * session totals. The latency is the round trip of a REAL request the health
 * monitor pushed through the tunnel - not a ping, the honest number.
 */
@Composable
private fun StatsModule(
    state: ConnectionState,
    startedAt: Long,
    last: com.aethergui.app.core.SpeedSample?,
    history: List<com.aethergui.app.core.SpeedSample>,
    session: com.aethergui.app.core.SessionUsage,
    latencyMs: Long?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            // v1.0.15: the live module breathes a faint accent border while
            // the tunnel is up.
            .livelyGlowPulse(active = state == ConnectionState.CONNECTED)
            .aetherModule(),
    ) {
        Column(Modifier.padding(vertical = 20.dp, horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth()) {
                val clock = if (state == ConnectionState.CONNECTED) elapsedFrom(startedAt) else 0L
                StatCell(
                    icon = Icons.Rounded.Schedule,
                    label = stringResource(R.string.session_time),
                    value = Format.duration(clock),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                StatCell(
                    icon = Icons.Rounded.Speed,
                    label = stringResource(R.string.tunnel_latency),
                    value = latencyMs?.let { "${it}ms" } ?: "-",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
            }
            androidx.compose.material3.HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp, horizontal = 18.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f),
            )
            Row(Modifier.fillMaxWidth()) {
                StatCell(
                    icon = Icons.Rounded.ArrowDownward,
                    label = stringResource(R.string.down_speed),
                    value = Format.speed(last?.rxPerSec ?: 0.0),
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.weight(1f),
                )
                StatCell(
                    icon = Icons.Rounded.ArrowUpward,
                    label = stringResource(R.string.up_speed),
                    value = Format.speed(last?.txPerSec ?: 0.0),
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.weight(1f),
                )
            }
            // v1.0.20: the live speed sparkline - the last minute of real
            // traffic drawn as two soft areas. Zero traffic reads as a flat
            // calm line, bursts read as hills; no numbers duplicated here,
            // the row above owns them.
            if (state == ConnectionState.CONNECTED) {
                SpeedSparkline(history = history, modifier = Modifier.fillMaxWidth())
            }
            androidx.compose.material3.HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp, horizontal = 18.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f),
            )
            // Session totals: one centred, quiet row. v1.0.15: the numbers
            // roll to their new value instead of snapping - the counter feels
            // like a meter, not a printer.
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.DataUsage,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(6.dp))
                CountUpText(
                    value = session.rx,
                    format = { Format.bytes(it) },
                    style = AetherTextStyles.dataSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.stats_totals_separator),
                    style = AetherTextStyles.dataSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                CountUpText(
                    value = session.tx,
                    format = { Format.bytes(it) },
                    style = AetherTextStyles.dataSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** One exit-fact cell: centred eyebrow label over the value. */
@Composable
private fun ExitCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Text(text = value, style = AetherTextStyles.dataMedium, maxLines = 1)
    }
}

/**
 * v1.0.20: the live speed sparkline - one minute of real traffic as two soft
 * gradient areas (download over upload). Drawn with a plain Canvas so the
 * 1 Hz sampler drives it directly; no chart library, no state, no jank.
 */
@Composable
private fun SpeedSparkline(
    history: List<com.aethergui.app.core.SpeedSample>,
    modifier: Modifier = Modifier,
) {
    val lineColor = MaterialTheme.colorScheme.tertiary
    val fillRx = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.28f)
    val fillTx = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f)
    // The sampler keeps a bounded history; show the last 60 samples (~1 min).
    val samples = remember(history) { history.takeLast(60) }
    androidx.compose.animation.AnimatedVisibility(
        visible = samples.isNotEmpty(),
        enter = accordionEnter(),
        exit = accordionExit(),
        modifier = modifier,
    ) {
        androidx.compose.foundation.Canvas(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .height(44.dp),
        ) {
            if (samples.isEmpty()) return@Canvas
            val w = size.width
            val h = size.height
            val maxVal = maxOf(
                samples.maxOf { maxOf(it.rxPerSec, it.txPerSec) },
                64.0 * 1024.0, // a calm floor so idle lines stay visible
            )
            fun y(value: Double): Float =
                (h - (value / maxVal * h * 0.86).toFloat()).coerceIn(0f, h)
            fun path(values: List<Double>, close: Boolean, area: Boolean): Path {
                val p = Path()
                if (values.isEmpty()) return p
                val step = if (values.size == 1) w else w / (values.size - 1)
                values.forEachIndexed { i, v ->
                    val x = i * step
                    if (i == 0) p.moveTo(x, y(v)) else p.lineTo(x, y(v))
                }
                if (area) {
                    p.lineTo(w, h)
                    p.lineTo(0f, h)
                    p.close()
                }
                return p
            }
            val rx = samples.map { it.rxPerSec }
            val tx = samples.map { it.txPerSec }
            // Fill first (upload behind download), then the two crisp lines.
            drawPath(path(tx, close = false, area = true), fillTx)
            drawPath(path(rx, close = false, area = true), fillRx)
            drawPath(path(tx, close = false, area = false), lineColor.copy(alpha = 0.65f), style = Stroke(width = 2f))
            drawPath(path(rx, close = false, area = false), lineColor, style = Stroke(width = 2.5f))
        }
    }
}

/**
 * Exit info card, v1.0.12: the exit address as the hero with a one-tap copy,
 * the localized location name with its country code, the warp state beside
 * it, the SOCKS endpoint ready to copy when the session runs in proxy mode,
 * then PoP and the leak verdict - each fact exactly once, on one tidy row.
 */
@Composable
private fun ExitCard(
    ip: com.aethergui.app.core.IpInfo?,
    leakLabel: String,
    onOpenLeakShield: () -> Unit,
    requestedExit: String,
    showTorProxy: Boolean,
    showPsiphonProxy: Boolean,
    socksPort: Int?,
    staticIp: Boolean,
    onCopy: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val exitCardInteraction = androidx.compose.runtime.remember {
        androidx.compose.foundation.interaction.MutableInteractionSource()
    }
    Box(
        modifier.fillMaxWidth()
            .softPressed(exitCardInteraction, pressedScale = 0.98f)
            .clickable(
                interactionSource = exitCardInteraction,
                indication = null,
            ) { onOpenLeakShield() }
            .livelyBounceIn(ip?.ip).aetherModule()
            // One quiet light sweep when the real exit IP lands - then
            // still; skipped under reduce-motion / battery guard.
            .premiumSheenOnce(
                androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
                key = ip?.ip,
            ),
    ) {
        Column(
            Modifier.padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                ip == null -> Text(
                    text = stringResource(R.string.ip_check_running),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ip.ip.isBlank() -> Text(
                    text = stringResource(R.string.ip_check_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> {
                    // Hero: the exit address, centred and quiet; one tap copies it,
                    // with a soft press answering the finger.
                    val ipPillInteraction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    Surface(
                        onClick = { onCopy(ip.ip) },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        interactionSource = ipPillInteraction,
                        modifier = Modifier.softPressed(ipPillInteraction, pressedScale = 0.96f),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = ip.ip,
                                style = com.aethergui.app.ui.theme.AetherTextStyles.ltrDataMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = stringResource(R.string.copy_ip),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    // Location line, v1.0.18: flag + name alone, centred -
                    // the name keeps its natural width up to 210dp and marquees
                    // past that, so short names stay centred and nothing that
                    // would share the row can ever be squeezed.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        com.aethergui.app.ui.components.Flag(
                            ip.loc,
                            Modifier.size(26.dp, 18.dp),
                        )
                        // v1.0.15: a long localized country name scrolls once
                        // instead of dying mid-word with an ellipsis.
                        MarqueeText(
                            text = if (ip.loc.isBlank()) "-"
                            else Countries.displayName(ip.loc, LocalConfiguration.current.locales[0]) + " · " + ip.loc,
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.widthIn(max = 210.dp),
                        )
                    }
                    // WARP state on its own centred line, v1.0.18: the badge
                    // used to sit beside the country name, where a fixed-width
                    // text chip ran out of row and crushed "WARP" on narrow
                    // screens. WarpStatusBadge renders the Latin word as its
                    // own token and always has room on a dedicated line.
                    WarpStatusBadge(active = ip.warpOn)
                    // v1.1.4: the static-IP promise, visible where it matters -
                    // right under the exit address. A quiet lock chip that
                    // says the exit address is pinned (the app keeps reusing
                    // the same gateway), never a fake claim: the address shown
                    // above is still the measured one.
                    if (staticIp) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(percent = 50))
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                                .livelyBounceIn("static-ip-chip"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = stringResource(R.string.exit_ip_pinned),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                            )
                        }
                    }
                    // v1.0.20: exit honesty - when the profile asks for a
                    // positive country and the measured egress landed
                    // elsewhere, say so instead of pretending the pick held.
                    val asked = requestedExit.split(',')
                        .map { it.trim().uppercase() }
                        .filter { it.length == 2 }
                    if (asked.isNotEmpty() && ip.loc.isNotBlank() &&
                        ip.loc.uppercase() !in asked
                    ) {
                        StatusBadge(
                            text = stringResource(
                                R.string.exit_mismatch_fmt,
                                asked.joinToString(","),
                                ip.loc.uppercase(),
                            ),
                            color = Aether.extended.highlight,
                        )
                        Text(
                            text = stringResource(R.string.exit_mismatch_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                    // Proxy mode: the local SOCKS5 endpoint, ready to paste
                    // into any app that needs it; the pill gives softly on press.
                    socksPort?.let { port ->
                        val socksPillInteraction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                        Surface(
                            onClick = { onCopy("127.0.0.1:$port") },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            interactionSource = socksPillInteraction,
                            modifier = Modifier.softPressed(socksPillInteraction, pressedScale = 0.96f),
                        ) {
                            Row(
                                Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "127.0.0.1:$port",
                                    style = com.aethergui.app.ui.theme.AetherTextStyles.ltrDataSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = stringResource(R.string.copy_endpoint),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.socks_endpoint_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    // The remaining facts, once each: PoP and the leak verdict.
                    Row(Modifier.fillMaxWidth()) {
                        ExitCell(
                            label = stringResource(R.string.exit_colo),
                            value = ip.colo.ifBlank { "-" },
                            modifier = Modifier.weight(1f),
                        )
                        ExitCell(
                            label = stringResource(R.string.leak_label),
                            value = leakLabel,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            if (showTorProxy) {
                Text(
                    text = stringResource(R.string.tor_second_proxy, AetherArgs.TOR_PROXY_PORT),
                    style = AetherTextStyles.dataSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (showPsiphonProxy) {
                Text(
                    text = stringResource(R.string.psiphon_second_proxy, AetherArgs.PSIPHON_PROXY_PORT),
                    style = AetherTextStyles.dataSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun phaseLabel(phase: CorePhase): String = stringResource(
    when (phase) {
        CorePhase.STARTING -> R.string.phase_starting
        CorePhase.SCANNING -> R.string.phase_scanning
        CorePhase.REGISTERING -> R.string.phase_registering
        CorePhase.HANDSHAKE -> R.string.phase_handshake
        CorePhase.READY -> R.string.phase_ready
    },
)

private fun elapsedFrom(startedElapsed: Long): Long =
    if (startedElapsed <= 0) 0L else (android.os.SystemClock.elapsedRealtime() - startedElapsed)

/**
 * v1.0.21: the telemetry strip under the hero. One quiet line: the measured
 * round trip in the display face with its floor as a pill, the last minute
 * of real traffic as a 26dp soft area, and the two live speeds in mono.
 * Everything in it is a real measurement - the strip renders nothing when
 * there is nothing measured yet.
 */
@Composable
private fun TelemetryStrip(
    latencyMs: Long?,
    last: com.aethergui.app.core.SpeedSample?,
    history: List<com.aethergui.app.core.SpeedSample>,
    modifier: Modifier = Modifier,
) {
    val positive = Aether.extended.positive
    val positiveContainer = Aether.extended.positiveContainer
    val onPositiveContainer = Aether.extended.onPositiveContainer
    Column(
        modifier
            .clip(MaterialTheme.shapes.extraLarge)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            // v1.0.22: the strip's rows hugged its own borders - one notch
            // more air on every side (the auditor flagged the refresh row
            // clearance; 12/16dp keeps it readable).
            .padding(vertical = 12.dp, horizontal = 16.dp),
    ) {
        // The upper separator the spec calls for.
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The round trip, honest and display-sized; "-" until measured.
            // v1.0.24: the ms figure now ROLLS between measurements instead
            // of snapping - the same digit ride the traffic strip uses.
            DigitRoll(
                text = latencyMs?.let { "${it}ms" } ?: "-",
                style = AetherTextStyles.numeralSmall.copy(
                    fontSize = 19.sp,
                    color = if (latencyMs != null) positive else MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                contentDescription = latencyMs?.let { "${it}ms" } ?: "",
            )
            // v1.0.23: the green "minimum" pill is gone (the user's ask: the
            // real latency showed twice, keep only the ms). The strip now
            // leads with the one honest round trip and nothing beside it.
            Spacer(Modifier.width(10.dp))
            MiniSparkline(
                history = history,
                modifier = Modifier.weight(1f),
                color = positive,
            )
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                // v1.0.24: the two live speeds roll digit by digit - the
                // counter feels alive in the strip instead of strobing.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDownward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(11.dp),
                    )
                    DigitRoll(
                        text = Format.speed(last?.rxPerSec ?: 0.0),
                        style = AetherTextStyles.dataSmall.copy(color = MaterialTheme.colorScheme.primary),
                        contentDescription = "",
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowUpward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(11.dp),
                    )
                    DigitRoll(
                        text = Format.speed(last?.txPerSec ?: 0.0),
                        style = AetherTextStyles.dataSmall.copy(color = MaterialTheme.colorScheme.primary),
                        contentDescription = "",
                    )
                }
            }
        }
    }
}

/** The 26dp sparkline of the strip: one minute of traffic, area + line. */
@Composable
private fun MiniSparkline(
    history: List<com.aethergui.app.core.SpeedSample>,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    val samples = remember(history) { history.takeLast(60) }
    androidx.compose.foundation.Canvas(modifier.height(26.dp)) {
        if (samples.isEmpty()) return@Canvas
        val w = size.width
        val h = size.height
        val maxVal = maxOf(samples.maxOf { maxOf(it.rxPerSec, it.txPerSec) }, 64.0 * 1024.0)
        fun y(v: Double): Float = (h - (v / maxVal * h * 0.9).toFloat()).coerceIn(0f, h)
        val path = Path()
        val step = if (samples.size == 1) w else w / (samples.size - 1)
        samples.forEachIndexed { i, s ->
            val x = i * step
            if (i == 0) path.moveTo(x, y(s.rxPerSec)) else path.lineTo(x, y(s.rxPerSec))
        }
        val area = Path().apply {
            addPath(path)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(area, color.copy(alpha = 0.10f))
        drawPath(path, color, style = Stroke(width = 2f))
    }
}

/**
 * v1.0.23: the advisor launcher - the old "Detect" bottom-bar tab as one
 * sliding dropdown field on Home (the user: "move its place, keep it clean").
 * The collapsed field carries the troubleshoot glyph and the one honest line
 * about what detection is; expanding it reveals the two actions inline, with
 * the same bounded-height rule the crash fix teaches: ALWAYS cap the height
 * before scrolling, the parent page is itself a scrollable.
 */
@Composable
private fun AdvisorLauncher(
    onOpen: () -> Unit,
    onQuickCheck: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val advisorState by com.aethergui.app.core.NetworkAdvisor.state.collectAsStateWithLifecycle()
    val advisorRunning = advisorState.phase != com.aethergui.app.core.NetworkAdvisor.Phase.IDLE || advisorState.running
    var expanded by rememberSaveable { mutableStateOf(false) }
    val chevron by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = motionSpec(rememberReducedMotion(), stiffness = 520f),
        label = "advisorChevron",
    )
    Column(modifier.fillMaxWidth()) {
        val fieldInteraction = remember { MutableInteractionSource() }
        Surface(
            onClick = { expanded = !expanded },
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .softPressed(fieldInteraction, pressedScale = 0.985f),
            interactionSource = fieldInteraction,
        ) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            if (advisorRunning) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Troubleshoot,
                        contentDescription = null,
                        tint = if (advisorRunning) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.home_advisor_title),
                        style = MaterialTheme.typography.titleSmallEmphasized,
                    )
                    Text(
                        text = stringResource(
                            if (advisorRunning) R.string.home_advisor_running
                            else R.string.home_advisor_idle,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.graphicsLayer { rotationZ = chevron },
                )
            }
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = expanded,
            enter = accordionEnter(),
            exit = accordionExit(),
        ) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            ) {
                Column(
                    Modifier
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    text = stringResource(R.string.home_advisor_open),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    text = stringResource(R.string.home_advisor_open_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        leadingIcon = {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        onClick = {
                            expanded = false
                            onOpen()
                        },
                        modifier = Modifier.softListItem(0, stepMillis = 24),
                    )
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    text = stringResource(R.string.home_advisor_quick),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    text = stringResource(R.string.home_advisor_quick_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Troubleshoot,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        onClick = {
                            expanded = false
                            onQuickCheck()
                        },
                        modifier = Modifier.softListItem(1, stepMillis = 24),
                    )
                }
            }
        }
    }
}

/**
 * v1.0.22, the quick switcher as the user asked for it: a DROPDOWN
 * ("کشویی") instead of the old horizontal card row - one compact field
 * naming the active config, which unfolds into the pickable option list.
 * Each option row carries the brand avatar, the name + protocol, and its
 * latest verdict; the speed icon runs a one-off TCP test. No popup windows
 * (the app-wide rule): the list expands INLINE, exactly like every other
 * selection field, so RTL can never misplace it and it scrolls with the
 * page. Under two profiles the whole module stays hidden.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun QuickProfileSwitcher(
    profiles: List<Profile>,
    activeId: String?,
    connected: Boolean,
    connecting: Boolean,
    liveLatencyMs: Long?,
    healthMap: Map<String, ProfileTester.ProfileHealth>,
    onSwitch: (String) -> Unit,
    onTestOne: (Profile) -> Unit,
    onOpenProfiles: () -> Unit,
) {
    val ordered = remember(profiles) {
        profiles.sortedWith(
            compareByDescending<Profile> { it.favorite }.thenBy { it.name.lowercase() },
        )
    }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val active = ordered.firstOrNull { it.id == activeId }
    val chevron by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = motionSpec(rememberReducedMotion(), stiffness = 520f),
        label = "quickSwitchChevron",
    )
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).softAppear(delayMillis = 40, rise = 8.dp)) {
        // The collapsed field: the active config's own row. Tapping anywhere
        // unfolds the options; the whole surface answers the finger.
        val fieldInteraction = remember { MutableInteractionSource() }
        Surface(
            onClick = { expanded = !expanded },
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .softPressed(fieldInteraction, pressedScale = 0.985f),
            interactionSource = fieldInteraction,
        ) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (active != null) {
                    MethodAvatar(active.method, 38.dp, active = connected)
                } else {
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.Public,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = active?.name ?: stringResource(R.string.quick_switcher_title),
                        style = MaterialTheme.typography.titleSmallEmphasized,
                    )
                    val hintRes = if (expanded) R.string.quick_switch_hint else R.string.quick_switch_tap_hint
                    Text(
                        text = stringResource(hintRes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
                // The live verdict of the active config rides the field's end.
                val liveBadge = when {
                    active == null -> null
                    connected && active.id == activeId -> liveLatencyMs?.let { "${it}ms" }
                    healthMap[active.id]?.healthState == ProfileTester.HealthState.DEAD ->
                        stringResource(R.string.batch_dead)
                    else -> healthMap[active.id]?.latencyMs?.let { "${it}ms" }
                }
                if (liveBadge != null) {
                    Text(
                        text = liveBadge,
                        style = AetherTextStyles.dataSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.graphicsLayer { rotationZ = chevron },
                )
            }
        }
        // The option list: inline, scrollable when long, one row per config.
        androidx.compose.animation.AnimatedVisibility(
            visible = expanded,
            enter = accordionEnter(),
            exit = accordionExit(),
        ) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            ) {
                Column(
                    Modifier
                        // v1.0.23 CRASH FIX: the cap used to exist only when the
                        // list was long, so with <=6 configs the scrollable Column
                        // was measured with the parent's INFINITE max height (the
                        // home screen root Column is itself verticalScroll) and
                        // Compose threw IllegalStateException
                        // ("Vertically scrollable component was measured with an
                        // infinity maximum height constraints") the moment the
                        // dropdown unfolded. The cap is unconditional now: short
                        // lists wrap naturally under it, long ones scroll.
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    ordered.forEachIndexed { profileIndex, profile ->
                        val selected = profile.id == activeId
                        val health = healthMap[profile.id]
                        val badgeText = when {
                            selected && connected -> liveLatencyMs?.let { "${it}ms" }
                            health == null -> null
                            health.healthState == ProfileTester.HealthState.DEAD ->
                                stringResource(R.string.batch_dead)
                            health.healthState == ProfileTester.HealthState.UNKNOWN -> "-"
                            else -> health.latencyMs?.let { "${it}ms" }
                        }
                        val badgeColor = when {
                            selected && connected && liveLatencyMs != null ->
                                when (ProfileTester.bucket(liveLatencyMs)) {
                                    ProfileTester.HealthState.OK -> Aether.extended.positive
                                    ProfileTester.HealthState.SLOW -> Aether.extended.highlight
                                    else -> MaterialTheme.colorScheme.error
                                }
                            health?.healthState == ProfileTester.HealthState.OK -> Aether.extended.positive
                            health?.healthState == ProfileTester.HealthState.SLOW -> Aether.extended.highlight
                            health?.healthState == ProfileTester.HealthState.DEAD -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        DropdownMenuItem(
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = profile.name,
                                            style = MaterialTheme.typography.bodyLarge,
                                        )
                                        Text(
                                            text = profile.methodLabel +
                                                (badgeText?.let { " · $it" } ?: " · " + stringResource(R.string.quick_switch_untested)),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (badgeText != null) badgeColor
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            },
                            leadingIcon = {
                                MethodAvatar(profile.method, 32.dp, active = selected && connected)
                            },
                            trailingIcon = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    if (connecting && selected) {
                                        CircularProgressIndicator(
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    // The one-off test: its own touch target inside
                                    // the row, so a test never switches the config.
                                    IconButton(
                                        onClick = { onTestOne(profile) },
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Speed,
                                            contentDescription = stringResource(R.string.quick_switch_test_cd),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(17.dp),
                                        )
                                    }
                                    if (selected) {
                                        SelectedCheck()
                                    }
                                }
                            },
                            onClick = {
                                expanded = false
                                if (!selected) onSwitch(profile.id)
                            },
                            modifier = Modifier.softListItem(profileIndex, stepMillis = 24),
                        )
                    }
                    // The escape hatch into the full configs tab, as the list's
                    // last option - the old "+N" chip's promise, kept.
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.quick_switcher_more, profiles.size),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        onClick = {
                            expanded = false
                            onOpenProfiles()
                        },
                    )
                }
            }
        }
    }
}
