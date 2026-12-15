package com.aethergui.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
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
import com.aethergui.app.ui.components.ConnectControl
import com.aethergui.app.ui.components.MethodAvatar
import com.aethergui.app.ui.components.SelectedCheck
import com.aethergui.app.ui.components.StatusBadge
import com.aethergui.app.ui.components.WarpStatusBadge
import com.aethergui.app.ui.components.SectionEyebrow
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.ui.motion.DigitRoll
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.softAppear
import com.aethergui.app.ui.motion.softPressed
import com.aethergui.app.ui.motion.statePulse
import com.aethergui.app.ui.theme.AetherTextStyles
import com.aethergui.app.ui.theme.auroraCard
import com.aethergui.app.ui.theme.Aether
import com.aethergui.app.ui.motion.CountUpText
import com.aethergui.app.ui.motion.MarqueeText
import com.aethergui.app.ui.motion.livelyBounceIn
import com.aethergui.app.ui.motion.livelyGlowPulse
import com.aethergui.app.core.LinkMonitor
import com.aethergui.app.core.LinkQuality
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
    snackbar: SnackbarHostState,
) {
    val context = LocalContext.current
    val haptic = rememberHaptics()
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val state by ConnectionManager.state.collectAsStateWithLifecycle()
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    val ip by ConnectionManager.ipInfo.collectAsStateWithLifecycle()
    val ipProtected by ConnectionManager.ipProtected.collectAsStateWithLifecycle()
    val error by ConnectionManager.lastError.collectAsStateWithLifecycle()
    val errorHint by ConnectionManager.errorHint.collectAsStateWithLifecycle()
    val linkQuality by LinkMonitor.quality.collectAsStateWithLifecycle()
    val phase by AetherProcess.phase.collectAsStateWithLifecycle()
    val session by ConnectionManager.stats.session.collectAsStateWithLifecycle()
    val speeds by ConnectionManager.stats.speeds.collectAsStateWithLifecycle()

    val activeProfile = ConnectionManager.activeProfile()
    val vpnGate = com.aethergui.app.ui.LocalVpnGate.current
    val latency by ConnectionManager.latencyMs.collectAsStateWithLifecycle()

    val stateLabel = stringResource(
        when (state) {
            ConnectionState.CONNECTED -> R.string.status_connected
            ConnectionState.CONNECTING -> R.string.status_connecting
            ConnectionState.DISCONNECTING -> R.string.status_disconnecting
            ConnectionState.ERROR -> R.string.status_error
            else -> R.string.connect_state_off
        },
    )
    val dragHint = stringResource(
        if (state == ConnectionState.CONNECTED) R.string.drag_hint_disconnect else R.string.drag_hint_connect,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            // One clean identity line: app name eyebrow plus the bundled core
            // and GUI versions as a quiet pill, all safely below the status
            // bar (AppRoot adds the inset).
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SectionEyebrow(
                    stringResource(R.string.app_name).uppercase(),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(
                        R.string.core_version_fmt,
                        BuildConfig.AETHER_CORE_VERSION,
                        BuildConfig.VERSION_NAME,
                    ),
                    style = AetherTextStyles.dataSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(MaterialTheme.shapes.large)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }

        error?.let { message ->
            AnimatedVisibility(
                visible = true,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.padding(horizontal = 16.dp),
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
        ConnectControl(
            state = state,
            phaseLabel = when (state) {
                ConnectionState.CONNECTING -> phaseLabel(phase)
                ConnectionState.CONNECTED ->
                    stringResource(R.string.mode_hint_vpn).let { hint ->
                        if (settings.defaultMode == TrafficMode.SOCKS) stringResource(R.string.mode_hint_socks, settings.socksPort) else hint
                    }
                ConnectionState.ERROR -> error ?: stringResource(R.string.ip_check_failed)
                else -> ""
            },
            stateLabel = stateLabel,
            hintLabel = dragHint,
            // v1.0.15: the wave dances to the real download speed.
            speedBps = speeds.lastOrNull()?.rxPerSec ?: 0.0,
            onToggle = {
                when (state) {
                    ConnectionState.CONNECTED, ConnectionState.CONNECTING,
                    ConnectionState.DISCONNECTING,
                    -> {
                        // v1.0.15: an optional guard before a manual stop.
                        if (state == ConnectionState.CONNECTED && settings.confirmDisconnect) {
                            confirmDisconnect = true
                        } else {
                            ConnectionManager.disconnect(context)
                        }
                    }
                    else -> vpnGate {
                        ConnectionManager.connect(context, settings.defaultMode)
                    }
                }
            },
        )

        if (confirmDisconnect) {
            AlertDialog(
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

        // Mode switch: VPN vs plain SOCKS. The two buttons and the hint below
        // them already say what this is; the old "Default mode" eyebrow only
        // added a question mark.
        Column(Modifier.padding(horizontal = 16.dp).softAppear(delayMillis = 40, rise = 8.dp)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = settings.defaultMode == TrafficMode.VPN,
                    onClick = {
                        haptic(ExpressiveHaptic.Tap)
                        ConnectionManager.settings.update { it.copy(defaultMode = TrafficMode.VPN) }
                    },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    label = { Text(stringResource(R.string.mode_vpn)) },
                )
                SegmentedButton(
                    selected = settings.defaultMode == TrafficMode.SOCKS,
                    onClick = {
                        haptic(ExpressiveHaptic.Tap)
                        ConnectionManager.settings.update { it.copy(defaultMode = TrafficMode.SOCKS) }
                    },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    label = { Text(stringResource(R.string.mode_socks)) },
                )
            }
            Text(
                text = if (settings.defaultMode == TrafficMode.VPN) {
                    stringResource(R.string.mode_hint_vpn)
                } else {
                    stringResource(R.string.mode_hint_socks, settings.socksPort)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        // Live readouts: one aurora module; every row is centred and airy.
        StatsModule(
            state = state,
            startedAt = session.startedAt,
            last = speeds.lastOrNull(),
            session = session,
            latencyMs = latency,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .statePulse(key = state),
        )

        // Exit info card.
        if (state == ConnectionState.CONNECTED) {
            ExitCard(
                ip = ip,
                ipProtected = ipProtected,
                showTorProxy = activeProfile?.method == Method.TOR,
                showPsiphonProxy = activeProfile?.method == Method.PSIPHON,
                socksPort = if (settings.defaultMode == TrafficMode.SOCKS) settings.socksPort else null,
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
        // whole card yields softly under the finger.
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
                onClick = onOpenProfiles,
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
                                profile.peer.ifBlank { stringResource(R.string.profile_scan_mode) + ": " + AetherArgs.scanArg(profile.scanMode) },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    SelectedCheck()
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
    session: com.aethergui.app.core.SessionUsage,
    latencyMs: Long?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            // v1.0.15: the live module breathes a faint accent border while
            // the tunnel is up.
            .livelyGlowPulse(active = state == ConnectionState.CONNECTED)
            .auroraCard(),
    ) {
        Column(Modifier.padding(vertical = 18.dp, horizontal = 12.dp)) {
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
 * Exit info card, v1.0.12: the exit address as the hero with a one-tap copy,
 * the localized location name with its country code, the warp state beside
 * it, the SOCKS endpoint ready to copy when the session runs in proxy mode,
 * then PoP and the leak verdict - each fact exactly once, on one tidy row.
 */
@Composable
private fun ExitCard(
    ip: com.aethergui.app.core.IpInfo?,
    ipProtected: Boolean?,
    showTorProxy: Boolean,
    showPsiphonProxy: Boolean,
    socksPort: Int?,
    onCopy: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth().livelyBounceIn(ip?.ip).auroraCard()) {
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
                            else Countries.displayName(ip.loc) + " · " + ip.loc,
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
                            value = when (ipProtected) {
                                true -> stringResource(R.string.leak_protected_short)
                                false -> stringResource(R.string.leak_detected_short)
                                null -> "-"
                            },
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
