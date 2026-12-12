package com.aethergui.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.BuildConfig
import com.aethergui.app.R
import com.aethergui.app.core.AetherArgs
import com.aethergui.app.core.AetherProcess
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.CorePhase
import com.aethergui.app.core.Method
import com.aethergui.app.core.TrafficMode
import com.aethergui.app.ui.components.ConnectControl
import com.aethergui.app.ui.components.MethodAvatar
import com.aethergui.app.ui.components.StatusBadge
import com.aethergui.app.ui.components.SectionEyebrow
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.ui.motion.DigitRoll
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.statePulse
import com.aethergui.app.ui.theme.AetherTextStyles
import com.aethergui.app.util.Format

/**
 * Home tab, built on the Hub pattern: greeting eyebrow, the hero connect
 * control, mode switch, live readouts and the exit-info card.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    onOpenProfiles: () -> Unit,
    snackbar: SnackbarHostState,
) {
    val context = LocalContext.current
    val haptic = rememberHaptics()
    val state by ConnectionManager.state.collectAsStateWithLifecycle()
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    val ip by ConnectionManager.ipInfo.collectAsStateWithLifecycle()
    val error by ConnectionManager.lastError.collectAsStateWithLifecycle()
    val phase by AetherProcess.phase.collectAsStateWithLifecycle()
    val session by ConnectionManager.stats.session.collectAsStateWithLifecycle()
    val speeds by ConnectionManager.stats.speeds.collectAsStateWithLifecycle()

    val activeProfile = ConnectionManager.activeProfile()
    val vpnGate = com.aethergui.app.ui.LocalVpnGate.current

    val stateLabel = stringResource(
        when (state) {
            ConnectionState.CONNECTED -> R.string.status_connected
            ConnectionState.CONNECTING -> R.string.status_connecting
            ConnectionState.DISCONNECTING -> R.string.status_disconnecting
            ConnectionState.ERROR -> R.string.status_error
            else -> R.string.status_disconnected
        },
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            SectionEyebrow(stringResource(R.string.app_name).uppercase() + " · " + BuildConfig.AETHER_CORE_VERSION)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stateLabel,
                    style = MaterialTheme.typography.headlineMediumEmphasized,
                )
                StatusBadge(
                    text = stateLabel,
                    color = when (state) {
                        ConnectionState.CONNECTED -> MaterialTheme.colorScheme.primary
                        ConnectionState.CONNECTING -> MaterialTheme.colorScheme.secondary
                        ConnectionState.ERROR -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.outline
                    },
                )
            }
        }

        error?.let { message ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.padding(horizontal = 16.dp),
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        ConnectControl(
            state = state,
            phaseLabel = when (state) {
                ConnectionState.CONNECTING -> phaseLabel(phase)
                ConnectionState.CONNECTED ->
                    stringResource(R.string.mode_hint_vpn).let { hint ->
                        if (settings.defaultMode == TrafficMode.SOCKS) stringResource(R.string.mode_hint_socks, settings.socksPort) else hint
                    }
                ConnectionState.ERROR -> error ?: stringResource(R.string.ip_check_failed)
                else -> stringResource(R.string.status_disconnected)
            },
            connectedLabel = stringResource(R.string.action_disconnect),
            connectingLabel = stringResource(R.string.status_connecting),
            disconnectedLabel = stringResource(R.string.action_connect),
            onToggle = {
                when (state) {
                    ConnectionState.CONNECTED, ConnectionState.CONNECTING ->
                        ConnectionManager.disconnect(context)
                    else -> vpnGate {
                        ConnectionManager.connect(context, settings.defaultMode)
                    }
                }
            },
        )

        // Mode switch: VPN vs plain SOCKS.
        Column(Modifier.padding(horizontal = 16.dp)) {
            SectionEyebrow(stringResource(R.string.default_mode))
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

        // Live readouts: session clock and throughput.
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .statePulse(key = state),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.weight(1f),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.session_time),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val clock = if (state == ConnectionState.CONNECTED) elapsedFrom(session.startedAt) else 0L
                    // Session clock rolls digit by digit; value announced once for screen readers.
                    DigitRoll(
                        text = Format.duration(clock),
                        style = AetherTextStyles.numeralSmall,
                        modifier = Modifier.padding(top = 6.dp),
                        contentDescription = Format.duration(clock),
                    )
                }
            }
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.weight(1f),
            ) {
                Column(Modifier.padding(16.dp)) {
                    val last = speeds.lastOrNull()
                    Text(
                        text = stringResource(R.string.down_speed) + " " + Format.speed(last?.rxPerSec ?: 0.0),
                        style = AetherTextStyles.dataMedium,
                    )
                    Text(
                        text = stringResource(R.string.up_speed) + " " + Format.speed(last?.txPerSec ?: 0.0),
                        style = AetherTextStyles.dataMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Text(
                        text = stringResource(R.string.stats_session) + ": " +
                            Format.bytes(session.rx) + " / " + Format.bytes(session.tx),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }

        // Exit info card.
        if (state == ConnectionState.CONNECTED) {
            Card(
                modifier = Modifier.padding(horizontal = 16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                ),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val ipValue = ip
                    when {
                        ipValue == null -> Text(
                            text = stringResource(R.string.ip_check_running),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        ipValue.ip.isBlank() -> Text(
                            text = stringResource(R.string.ip_check_failed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        else -> {
                            ExitRow(stringResource(R.string.ip_address), ipValue.ip)
                            ExitRow(stringResource(R.string.ip_country), ipValue.loc)
                            StatusBadge(
                                text = if (ipValue.warpOn) stringResource(R.string.warp_status_on)
                                else stringResource(R.string.warp_status_off),
                                color = if (ipValue.warpOn) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    if (activeProfile?.method == Method.TOR) {
                        Text(
                            text = stringResource(R.string.tor_second_proxy, AetherArgs.TOR_PROXY_PORT),
                            style = AetherTextStyles.dataSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
        }

        // Active profile row.
        activeProfile?.let { profile ->
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth(),
                onClick = onOpenProfiles,
            ) {
                Row(
                    Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    MethodAvatar(profile.method, 44.dp)
                    Column(Modifier.weight(1f)) {
                        Text(profile.name, style = MaterialTheme.typography.titleMediumEmphasized)
                        Text(
                            text = profile.methodLabel + " · " +
                                profile.peer.ifBlank { stringResource(R.string.profile_scan_mode) + ": " + profile.scanMode.name.lowercase() },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = stringResource(R.string.profiles_title),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun ExitRow(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        Text(text = value, style = AetherTextStyles.dataMedium)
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
