package com.aethergui.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Emergency
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.R
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.EmergencyConnection
import com.aethergui.app.core.TrafficMode
import com.aethergui.app.ui.LocalVpnGate
import com.aethergui.app.ui.components.SectionEyebrow
import com.aethergui.app.ui.components.premiumEdge
import com.aethergui.app.ui.motion.softPopOnChange
import com.aethergui.app.ui.motion.softPressed
import com.aethergui.app.ui.motion.softReveal
import com.aethergui.app.ui.motion.softSheenOnce
import kotlinx.coroutines.launch

/**
 * Emergency connection entry + sheet. Deliberately separate from the
 * normal connect flow, Fast config, and presets: opening the sheet
 * starts nothing, and the run only begins on the explicit start tap.
 */

@Composable
fun EmergencyConnectionEntryCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by EmergencyConnection.state.collectAsStateWithLifecycle()
    EmergencyConnectionEntryCardContent(
        running = state.running,
        onClick = onClick,
        modifier = modifier,
    )
}

@Composable
fun EmergencyConnectionEntryCardContent(
    running: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    // Compact entry row: inset by the caller's page padding (never
    // edge-to-edge), shorter than the main Home cards, same texts.
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .premiumEdge(RoundedCornerShape(24.dp))
            .softSheenOnce(running)
            .softPressed(interaction, pressedScale = 0.98f)
            .clickable(interactionSource = interaction, indication = null) { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("emergency-open"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(
            modifier = Modifier
                .softPopOnChange(running, scale = 1.12f)
                .size(34.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.error),
            contentAlignment = Alignment.Center,
        ) {
            if (running) {
                CircularProgressIndicator(
                    modifier = Modifier.size(17.dp),
                    strokeWidth = 2.5.dp,
                    color = MaterialTheme.colorScheme.onError,
                )
            } else {
                Icon(
                    Icons.Rounded.Emergency,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onError,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(
                    if (running) R.string.emergency_entry_running
                    else R.string.emergency_open,
                ),
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!running) {
                Text(
                    stringResource(R.string.emergency_entry_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmergencyConnectionSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val vpnGate = LocalVpnGate.current
    val state by EmergencyConnection.state.collectAsStateWithLifecycle()
    var preparing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        EmergencyConnection.refreshVaultInfo(context)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
        containerColor = MaterialTheme.colorScheme.background,
        modifier = Modifier.imePadding(),
    ) {
        EmergencyConnectionSheetContent(
            state = state,
            preparing = preparing,
            onPrepareVault = {
                if (!preparing) {
                    preparing = true
                    scope.launch {
                        runCatching { EmergencyConnection.prepareVault(context) }
                        preparing = false
                    }
                }
            },
            onDeleteVault = { EmergencyConnection.deleteVault(context) },
            onStart = {
                val mode = ConnectionManager.activeMode
                    ?: ConnectionManager.settings.settings.value.defaultMode
                if (mode == TrafficMode.VPN) {
                    vpnGate { EmergencyConnection.start(context) }
                } else {
                    EmergencyConnection.start(context)
                }
            },
            onCancel = { EmergencyConnection.cancel() },
            onClose = onDismiss,
        )
    }
}

@Composable
fun EmergencyConnectionSheetContent(
    state: EmergencyConnection.EmergencyState,
    preparing: Boolean = false,
    onPrepareVault: () -> Unit = {},
    onDeleteVault: () -> Unit = {},
    onStart: () -> Unit = {},
    onCancel: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.error),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Emergency,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onError,
                    modifier = Modifier.size(26.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.emergency_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    stringResource(R.string.emergency_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Text(
            stringResource(R.string.emergency_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            stringResource(R.string.emergency_limit_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            stringResource(R.string.emergency_privacy_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SectionEyebrow(stringResource(R.string.emergency_vault_title))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .premiumEdge(RoundedCornerShape(24.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                when {
                    !state.vault.exists ->
                        stringResource(R.string.emergency_vault_missing)
                    !state.vault.fresh ->
                        stringResource(R.string.emergency_vault_stale)
                    else -> stringResource(
                        R.string.emergency_vault_ready_fmt,
                        state.vault.profileCount,
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onPrepareVault,
                    enabled = !preparing && !state.running,
                ) {
                    if (preparing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(
                            stringResource(
                                if (state.vault.exists) {
                                    R.string.emergency_vault_refresh
                                } else {
                                    R.string.emergency_vault_prepare
                                },
                            ),
                        )
                    }
                }
                if (state.vault.exists) {
                    TextButton(
                        onClick = onDeleteVault,
                        enabled = !state.running,
                    ) {
                        Text(
                            stringResource(R.string.emergency_vault_delete),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        if (state.phase != EmergencyConnection.Phase.IDLE) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .softReveal(state.phase)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .premiumEdge(RoundedCornerShape(24.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    phaseText(state),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (state.manifestVerified) {
                    Text(
                        stringResource(
                            if (state.manifestFromCache) {
                                R.string.emergency_manifest_cached
                            } else {
                                R.string.emergency_manifest_verified
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (state.phase != EmergencyConnection.Phase.FETCHING_MANIFEST) {
                    Text(
                        stringResource(R.string.emergency_manifest_missing),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.mirrorCandidateCount > 0) {
                    Text(
                        stringResource(
                            R.string.emergency_mirror_count_fmt,
                            state.mirrorCandidateCount,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.diagnosis.measured) {
                    Text(
                        outageText(state.diagnosis.outage),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.diagnosis.probes.isNotEmpty()) {
                        Text(
                            stringResource(R.string.emergency_probe_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        ProbeMatrix(state.diagnosis.probes)
                        if (state.diagnosis.udpProbes.isNotEmpty()) {
                            Text(
                                stringResource(
                                    R.string.emergency_udp_matrix_title,
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            UdpProbeMatrix(state.diagnosis.udpProbes)
                        }
                        Text(
                            stringResource(R.string.emergency_probe_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (state.portScan.phase !=
                    EmergencyConnection.PortScanPhase.IDLE
                ) {
                    val scan = state.portScan
                    Text(
                        stringResource(
                            R.string.emergency_port_scan_title,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    LinearProgressIndicator(
                        progress = { scan.fraction },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        stringResource(
                            R.string.emergency_port_scan_fmt,
                            scan.scanned,
                            scan.total,
                            scan.tcpOpenCount,
                            scan.udpAnsweredCount,
                            scan.udpReachedCount,
                            scan.ratePerSec,
                        ) + if (scan.throttled) {
                            " · " + stringResource(
                                R.string.emergency_port_scan_throttled,
                            )
                        } else {
                            ""
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (scan.phase ==
                        EmergencyConnection.PortScanPhase.RUNNING
                    ) {
                        TextButton(
                            onClick = {
                                EmergencyConnection.cancelPortScan()
                            },
                        ) {
                            Text(
                                stringResource(
                                    R.string.emergency_port_scan_cancel,
                                ),
                            )
                        }
                    }
                }
                state.attempts.forEach { attempt ->
                    AttemptRow(attempt)
                }
                if (state.restoredPrevious) {
                    Text(
                        stringResource(R.string.emergency_restored),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (state.running) {
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.emergency_cancel))
            }
        } else {
            Button(
                onClick = onStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("emergency-start"),
            ) {
                Text(stringResource(R.string.emergency_start))
            }
            TextButton(
                onClick = onClose,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.emergency_close))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProbeMatrix(probes: List<EmergencyConnection.ProbeResult>) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        probes.forEach { probe ->
            val label = when (probe.kind) {
                EmergencyConnection.ProbeKind.SYSTEM_DNS -> "DNS"
                EmergencyConnection.ProbeKind.UDP_DNS_53 -> "UDP 53"
                EmergencyConnection.ProbeKind.TCP_80 -> "TCP 80"
                EmergencyConnection.ProbeKind.TCP_443 -> "TCP 443"
                EmergencyConnection.ProbeKind.TCP_53 -> "TCP 53"
                EmergencyConnection.ProbeKind.TCP_853 -> "TCP 853"
                EmergencyConnection.ProbeKind.TLS_443 -> "TLS 443"
                EmergencyConnection.ProbeKind.DOH_443 -> "DoH 443"
                EmergencyConnection.ProbeKind.DOT_853 -> "DoT 853"
                EmergencyConnection.ProbeKind.TCP_IPV6_443 -> "IPv6 443"
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (probe.ok) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                    )
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    if (probe.ok) Icons.Filled.Check else Icons.Filled.Close,
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                    tint = if (probe.ok) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onErrorContainer
                    },
                )
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (probe.ok) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onErrorContainer
                    },
                )
            }
        }
    }
}

/**
 * Provider x port UDP evidence. One row per destination network,
 * one chip per sampled port, best state when a literal-IP probe
 * and a hostname probe measured the same port. Answered, reached
 * (ICMP refusal) and no-answer are different states and look
 * different; nothing here is labelled simply "open".
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UdpProbeMatrix(
    probes: List<EmergencyConnection.UdpProbeResult>,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EmergencyConnection.UdpProvider.entries
            .filter { it != EmergencyConnection.UdpProvider.UNKNOWN }
            .forEach { provider ->
                val rows = probes.filter { it.provider == provider }
                if (rows.isEmpty()) return@forEach
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        when (provider) {
                            EmergencyConnection.UdpProvider.CLOUDFLARE ->
                                "Cloudflare"
                            EmergencyConnection.UdpProvider.GOOGLE -> "Google"
                            EmergencyConnection.UdpProvider.HETZNER ->
                                "Hetzner"
                            else -> stringResource(
                                R.string.emergency_udp_other,
                            )
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(76.dp),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        rows.groupBy { it.port }
                            .entries.sortedBy { it.key }
                            .forEach { (port, portRows) ->
                                val state = portRows
                                    .minBy { it.state.ordinal }.state
                                val (bg, fg, icon) = when (state) {
                                    EmergencyConnection.UdpProbeState
                                        .ANSWERED -> Triple(
                                        MaterialTheme.colorScheme
                                            .primaryContainer,
                                        MaterialTheme.colorScheme
                                            .onPrimaryContainer,
                                        Icons.Filled.Check,
                                    )
                                    EmergencyConnection.UdpProbeState
                                        .REACHED -> Triple(
                                        MaterialTheme.colorScheme
                                            .tertiaryContainer,
                                        MaterialTheme.colorScheme
                                            .onTertiaryContainer,
                                        Icons.Filled.Check,
                                    )
                                    EmergencyConnection.UdpProbeState
                                        .INCONCLUSIVE -> Triple(
                                        MaterialTheme.colorScheme
                                            .surfaceVariant,
                                        MaterialTheme.colorScheme
                                            .onSurfaceVariant,
                                        Icons.Filled.Close,
                                    )
                                    EmergencyConnection.UdpProbeState
                                        .NO_ANSWER -> Triple(
                                        MaterialTheme.colorScheme
                                            .errorContainer,
                                        MaterialTheme.colorScheme
                                            .onErrorContainer,
                                        Icons.Filled.Close,
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(bg)
                                        .padding(
                                            horizontal = 8.dp,
                                            vertical = 4.dp,
                                        ),
                                    verticalAlignment =
                                        Alignment.CenterVertically,
                                    horizontalArrangement =
                                        Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(12.dp),
                                        tint = fg,
                                    )
                                    Text(
                                        port.toString(),
                                        style = MaterialTheme.typography
                                            .labelMedium,
                                        color = fg,
                                    )
                                }
                            }
                    }
                }
            }
    }
}

@Composable
private fun phaseText(state: EmergencyConnection.EmergencyState): String =
    when (state.phase) {
        EmergencyConnection.Phase.IDLE -> stringResource(R.string.emergency_title)
        EmergencyConnection.Phase.FETCHING_MANIFEST ->
            stringResource(R.string.emergency_phase_fetching)
        EmergencyConnection.Phase.DIAGNOSING ->
            stringResource(R.string.emergency_phase_diagnosing)
        EmergencyConnection.Phase.RACING -> stringResource(
            R.string.emergency_phase_racing_fmt,
            state.waveIndex.coerceAtLeast(1),
            state.waveCount.coerceAtLeast(1),
        )
        EmergencyConnection.Phase.CONNECTING ->
            stringResource(R.string.emergency_phase_connecting)
        EmergencyConnection.Phase.SCANNING ->
            stringResource(R.string.emergency_phase_scanning)
        EmergencyConnection.Phase.SUCCEEDED -> stringResource(
            R.string.emergency_success_fmt,
            state.winnerName,
            state.exitCountry,
        )
        EmergencyConnection.Phase.FAILED ->
            if (state.busy) {
                stringResource(R.string.emergency_busy)
            } else {
                stringResource(R.string.emergency_failed)
            }
        EmergencyConnection.Phase.CANCELLED ->
            stringResource(R.string.emergency_cancelled)
    }

@Composable
private fun outageText(outage: EmergencyConnection.Outage): String =
    stringResource(
        when (outage) {
            EmergencyConnection.Outage.FILTERED -> R.string.emergency_outage_filtered
            EmergencyConnection.Outage.DNS_DOWN -> R.string.emergency_outage_dns
            EmergencyConnection.Outage.UDP_DOWN -> R.string.emergency_outage_udp
            EmergencyConnection.Outage.NO_NETWORK -> R.string.emergency_outage_no_network
            EmergencyConnection.Outage.NO_FOREIGN_ROUTE -> R.string.emergency_outage_no_route
            EmergencyConnection.Outage.UNKNOWN -> R.string.emergency_outage_unknown
        },
    )

@Composable
private fun AttemptRow(attempt: EmergencyConnection.Attempt) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(
                    when (attempt.status) {
                        EmergencyConnection.AttemptStatus.PASSED ->
                            MaterialTheme.colorScheme.primaryContainer
                        EmergencyConnection.AttemptStatus.FAILED ->
                            MaterialTheme.colorScheme.errorContainer
                        else -> MaterialTheme.colorScheme.surfaceContainer
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            when (attempt.status) {
                EmergencyConnection.AttemptStatus.RUNNING ->
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                EmergencyConnection.AttemptStatus.PASSED -> Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                EmergencyConnection.AttemptStatus.FAILED -> Icon(
                    Icons.Filled.Close,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onError,
                )
                else -> Text(
                    "·",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                attempt.label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
            )
            Text(
                listOf(originText(attempt.origin), attempt.detail)
                    .filter { it.isNotBlank() }
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
        Text(
            when (attempt.status) {
                EmergencyConnection.AttemptStatus.PENDING ->
                    stringResource(R.string.emergency_attempt_pending)
                EmergencyConnection.AttemptStatus.RUNNING ->
                    stringResource(R.string.emergency_attempt_running)
                EmergencyConnection.AttemptStatus.PASSED -> stringResource(
                    R.string.emergency_attempt_passed_fmt,
                    attempt.exitCountry,
                )
                EmergencyConnection.AttemptStatus.FAILED ->
                    stringResource(R.string.emergency_attempt_failed)
                EmergencyConnection.AttemptStatus.SKIPPED ->
                    stringResource(R.string.emergency_attempt_skipped)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun originText(origin: EmergencyConnection.Origin): String =
    stringResource(
        when (origin) {
            EmergencyConnection.Origin.VAULT -> R.string.emergency_origin_vault
            EmergencyConnection.Origin.EXISTING -> R.string.emergency_origin_existing
            EmergencyConnection.Origin.MIRROR -> R.string.emergency_origin_mirror
            EmergencyConnection.Origin.AETHER_LADDER -> R.string.emergency_origin_ladder
            EmergencyConnection.Origin.IP_FALLBACK -> R.string.emergency_origin_ip
        },
    )
