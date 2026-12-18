@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.aethergui.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Troubleshoot
import androidx.compose.material3.Button
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.R
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.NetworkAdvisor
import com.aethergui.app.core.methodLabel
import com.aethergui.app.ui.components.Flag
import com.aethergui.app.ui.components.FloatingTitleBar
import com.aethergui.app.ui.components.SectionEyebrow
import com.aethergui.app.ui.components.StatusBadge
import com.aethergui.app.ui.motion.SoftIconButton
import com.aethergui.app.ui.motion.SoftTextButton
import com.aethergui.app.ui.motion.softAppear
import com.aethergui.app.ui.motion.softPopOnChange
import com.aethergui.app.ui.motion.softPressed
import com.aethergui.app.ui.theme.AetherTextStyles
import com.aethergui.app.util.Format
import kotlinx.coroutines.launch

/**
 * Connection-diagnosis screen (formerly Smart Advisor): the network-driven
 * configuration recommender. Fingerprint of the live network, real
 * protocol-combination tests (each one actually starts the core and pushes a
 * request through it), MTU discovery, DNS benchmark, then a ranked table and a
 * one-tap apply onto the profile. Lives in the navigation bar; the optional
 * [onBack] only exists for deep links.
 */
@Composable
fun AdvisorScreen(
    snackbar: SnackbarHostState,
    onBack: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val state by NetworkAdvisor.state.collectAsStateWithLifecycle()
    val connState by ConnectionManager.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var enforceForeign by rememberSaveable { mutableStateOf(true) }

    val busy = NetworkAdvisor.sessionBusy(connState)
    val started = state.phase != NetworkAdvisor.Phase.IDLE || state.running

    fun startAdvisor() {
        // Seed with the active config when there is one; an empty profile list
        // gets an in-memory seed (only its SNI defaults are read, never saved).
        val base = ConnectionManager.activeProfile()
            ?: ConnectionManager.profiles.profiles.value.firstOrNull()
            ?: com.aethergui.app.core.Profile(id = "advisor", name = "Advisor")
        NetworkAdvisor.reset()
        NetworkAdvisor.start(context, base)
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        // v1.0.19: the round floating title bar.
        FloatingTitleBar(
            title = stringResource(R.string.tab_advisor),
            leading = {
                if (onBack != null) {
                    SoftIconButton(
                        onClick = onBack,
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.back),
                    )
                }
            },
        )

        // ---------------------------------------------------------------- hero
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (state.running) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerLow,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .softAppear(rise = 10.dp),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(
                        Icons.Rounded.Troubleshoot,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(28.dp)
                            .softPopOnChange(key = state.running),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.advisor_title),
                            style = MaterialTheme.typography.titleLargeEmphasized,
                        )
                        Text(
                            text = stringResource(R.string.advisor_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (state.running) {
                    LinearWavyProgressIndicator(
                        progress = { state.progressPercent / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                        )
                        Column {
                            Text(
                                text = state.stepRes?.let { stringResource(it) } ?: "",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            // The combination currently under test, with its own label.
                            state.comboResults.firstOrNull { it.status == NetworkAdvisor.ProbeStatus.RUNNING }
                                ?.let { running ->
                                    Text(
                                        text = stringResource(running.combo.labelRes),
                                        style = AetherTextStyles.dataSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                        }
                    }
                    val stopInteraction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    OutlinedButton(
                        onClick = { NetworkAdvisor.stop() },
                        interactionSource = stopInteraction,
                        modifier = Modifier.fillMaxWidth().softPressed(stopInteraction),
                    ) {
                        Text(stringResource(R.string.advisor_stop))
                    }
                } else {
                    if (busy) {
                        Text(
                            text = stringResource(R.string.advisor_need_disconnect),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    val startInteraction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    Button(
                        enabled = !busy,
                        onClick = { startAdvisor() },
                        interactionSource = startInteraction,
                        modifier = Modifier.fillMaxWidth().softPressed(startInteraction),
                    ) {
                        Text(
                            text = if (state.recommendation == null) stringResource(R.string.advisor_start)
                            else stringResource(R.string.advisor_run_again),
                        )
                    }
                    if (state.aborted) {
                        Text(
                            text = stringResource(R.string.advisor_aborted),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        state.fingerprint?.let { fp ->
            AdvisorSection(stringResource(R.string.advisor_phase_fingerprint)) {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        // Line 1: the two headline facts as quiet chips.
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FpChip(
                                text = fp.networkType.ifBlank { "-" },
                                modifier = Modifier.weight(1f),
                            )
                            FpChip(
                                text = if (fp.tcpMs > 0) stringResource(R.string.advisor_ms_fmt, fp.tcpMs) else "-",
                                modifier = Modifier.weight(1f),
                            )
                        }
                        // Line 2: who and from where.
                        if (fp.realIp.isNotBlank()) {
                            InfoRow(stringResource(R.string.advisor_real_ip), fp.realIp)
                            if (fp.isp.isNotBlank()) InfoRow("ISP", fp.isp)
                        }
                        // Line 3: the three verdicts, one tidy row each - no
                        // cramped pill soup, no mystery values.
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        FpStatusRow(
                            label = "IPv6",
                            value = stringResource(
                                if (fp.ipv6) R.string.advisor_ipv6_on else R.string.advisor_ipv6_off,
                            ),
                            good = fp.ipv6,
                        )
                        FpStatusRow(
                            label = "UDP",
                            value = stringResource(
                                if (fp.udp) R.string.advisor_udp_on else R.string.advisor_udp_off,
                            ),
                            good = fp.udp,
                        )
                        FpStatusRow(
                            label = "DPI",
                            value = stringResource(
                                if (fp.dpi) R.string.advisor_dpi_on else R.string.advisor_dpi_off,
                            ),
                            good = !fp.dpi,
                        )
                    }
                }
            }
        }

        state.mtu?.let { mtu ->
            if (mtu.optimal > 0) {
                AdvisorSection(stringResource(R.string.advisor_phase_mtu)) {
                    Surface(
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.advisor_mtu_optimal, mtu.optimal),
                                    style = AetherTextStyles.dataMedium,
                                )
                                Text(
                                    text = stringResource(R.string.advisor_mtu_path, mtu.pathMtu),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                Icons.Rounded.Bolt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }

        // -------------------------------------------------------- combination rows
        if (state.comboResults.isNotEmpty()) {
            AdvisorSection(stringResource(R.string.advisor_phase_combos)) {
                if (state.recommendation != null) {
                    Text(
                        text = stringResource(R.string.advisor_ranked_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.comboResults.forEachIndexed { index, result ->
                        ComboRow(
                            rank = index + 1,
                            result = result,
                            isBest = state.recommendation?.combo?.id == result.combo.id,
                        )
                    }
                }
            }

            // v1.0.20: the direct answer to "which protocols can actually
            // reach a foreign IP on THIS line" - one badge per protocol that
            // was really spawned and really answered, plus the exit it landed.
            // Protocols never tested show as untested instead of being hidden.
            val testedMethods = state.comboResults.map { it.combo.method }.distinct()
            if (testedMethods.size >= 2) {
                AdvisorSection(stringResource(R.string.advisor_verdicts_title)) {
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        testedMethods.forEach { m ->
                            val rows = state.comboResults.filter { it.combo.method == m }
                            val ok = rows.filter { it.status == NetworkAdvisor.ProbeStatus.OK }
                            val running = rows.any { it.status == NetworkAdvisor.ProbeStatus.RUNNING }
                            val best = ok.minByOrNull { it.handshakeMs }
                            AssistChip(
                                onClick = {},
                                label = {
                                    Text(
                                        text = when {
                                            running -> stringResource(R.string.advisor_verdict_testing, m.methodLabel)
                                            best != null -> stringResource(
                                                R.string.advisor_verdict_connects,
                                                m.methodLabel,
                                            )
                                            else -> stringResource(R.string.advisor_verdict_no, m.methodLabel)
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = when {
                                            running -> Icons.Rounded.Refresh
                                            best != null -> Icons.Rounded.CheckCircle
                                            else -> Icons.Rounded.Cancel
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = when {
                                            running -> MaterialTheme.colorScheme.tertiary
                                            best != null -> MaterialTheme.colorScheme.primary
                                            else -> MaterialTheme.colorScheme.error
                                        },
                                    )
                                },
                            )
                            best?.exitCountry?.takeIf { it.isNotBlank() }?.let { exit ->
                                Flag(exit, Modifier.size(24.dp, 16.dp).align(Alignment.CenterVertically))
                            }
                        }
                    }
                    if (testedMethods.any { m -> state.comboResults.filter { it.combo.method == m }.none { it.status == NetworkAdvisor.ProbeStatus.OK } }) {
                        Text(
                            text = stringResource(R.string.advisor_verdicts_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // ------------------------------------------------------------ DNS rows
        if (state.dnsResults.isNotEmpty()) {
            AdvisorSection(stringResource(R.string.advisor_phase_dns)) {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.dnsResults.take(6).forEach { entry ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "${entry.label} · ${entry.ip}",
                                    style = AetherTextStyles.dataSmall,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (entry.ok) stringResource(R.string.advisor_ms_fmt, entry.medianMs) else "-",
                                    style = AetherTextStyles.dataSmall,
                                    color = if (entry.ok) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        SoftTextButton(onClick = {
                            val best = NetworkAdvisor.bestDns(state.dnsResults)
                            if (best.isNotBlank()) {
                                ConnectionManager.settings.update { it.copy(dnsServers = best) }
                                scope.launch { snackbar.showSnackbar(context.getString(R.string.advisor_dns_applied, best)) }
                            }
                        }) {
                            Text(stringResource(R.string.advisor_dns_apply))
                        }
                    }
                }
            }
        }

        // ---------------------------------------------------- recommendation card
        val rec = state.recommendation
        if (rec != null) {
            AdvisorSection(stringResource(R.string.advisor_recommended)) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .softAppear(rise = 12.dp),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(24.dp)
                                    .softPopOnChange(key = rec, scale = 1.2f),
                            )
                            Text(
                                text = stringResource(rec.combo.labelRes),
                                style = MaterialTheme.typography.titleMediumEmphasized,
                            )
                        }
                        if (rec.exitCountry.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.advisor_exit_fmt),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Flag(rec.exitCountry, Modifier.size(26.dp, 18.dp))
                                Text(rec.exitCountry, style = AetherTextStyles.dataMedium)
                                if (rec.warp) {
                                    StatusBadge(
                                        text = stringResource(R.string.warp_status_on),
                                        color = MaterialTheme.colorScheme.primary,
                                        pulse = true,
                                    )
                                }
                            }
                        }
                        if (rec.foreignAvailable) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.advisor_enforce_foreign),
                                        style = MaterialTheme.typography.bodyLarge,
                                    )
                                    Text(
                                        text = stringResource(R.string.advisor_enforce_foreign_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(checked = enforceForeign, onCheckedChange = { enforceForeign = it })
                            }
                        }
                        val applyInteraction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                        Button(
                            onClick = {
                                val active = ConnectionManager.activeProfile()
                                if (active != null) {
                                    val updated = NetworkAdvisor.applyRecommendation(
                                        profile = active,
                                        combo = rec.combo,
                                        enforceForeign = enforceForeign && rec.foreignAvailable,
                                        ipv6Available = state.fingerprint?.ipv6 == true,
                                    )
                                    ConnectionManager.profiles.replace(updated)
                                    ConnectionManager.setActiveProfile(updated.id)
                                    scope.launch { snackbar.showSnackbar(context.getString(R.string.advisor_applied)) }
                                }
                            },
                            interactionSource = applyInteraction,
                            modifier = Modifier.fillMaxWidth().softPressed(applyInteraction),
                        ) {
                            Text(stringResource(R.string.advisor_apply))
                        }
                    }
                }
            }
        } else if (state.phase == NetworkAdvisor.Phase.DONE && state.comboResults.all { it.status == NetworkAdvisor.ProbeStatus.FAIL }) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text = stringResource(R.string.advisor_none_worked),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        // ---------------------------------------------- exit-location ladder (v1.0.11)
        LocationLadderSection(
            state = state,
            busy = busy,
            onStart = { NetworkAdvisor.startLocationTest(context) },
            onStop = { NetworkAdvisor.stop() },
            onApply = { result ->
                val active = ConnectionManager.activeProfile()
                if (active != null) {
                    val updated = NetworkAdvisor.applyLocation(active, result)
                    ConnectionManager.profiles.replace(updated)
                    ConnectionManager.setActiveProfile(updated.id)
                    scope.launch { snackbar.showSnackbar(context.getString(R.string.advisor_loc_applied)) }
                }
            },
        )

        Spacer(Modifier.height(24.dp))
    }
}

/**
 * "Which exit location connects best?" - answered by actually starting
 * each route (a handshake helper in Germany, gool through each public NAT64
 * country) and pushing a real request through it. Only routes whose exit
 * really landed abroad are ranked; the fastest wins and applies in one tap.
 */
@Composable
private fun LocationLadderSection(
    state: NetworkAdvisor.AdvisorState,
    busy: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onApply: (NetworkAdvisor.LocationResult) -> Unit,
) {
    AdvisorSection(stringResource(R.string.advisor_loc_section)) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.advisor_loc_intro),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // v1.0.12: the verdict starts from a fresh read of THIS network -
            // its type, its UDP reachability and its raw TCP round-trip are
            // the facts every ranking below stands on.
            state.fingerprint?.let { fp ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FpChip(
                        text = fp.networkType.ifBlank { "-" },
                        modifier = Modifier.weight(1f),
                    )
                    FpChip(
                        text = stringResource(
                            if (fp.udp) R.string.advisor_udp_on else R.string.advisor_udp_off,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    FpChip(
                        text = if (fp.tcpMs > 0) stringResource(R.string.advisor_ms_fmt, fp.tcpMs) else "-",
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            val running = state.locationRunning
            when {
                running -> OutlinedButton(onClick = onStop, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.advisor_loc_stop))
                }
                busy -> Text(
                    text = stringResource(R.string.advisor_need_disconnect),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.advisor_loc_start))
                }
            }

            state.locationResults.forEach { result ->
                LocationProbeRow(result)
            }

            state.locationBest?.let { best ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Flag(best.exitCountry, Modifier.size(30.dp, 20.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.advisor_loc_best),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                text = locationRouteLabel(best.probe) + " · " +
                                    stringResource(
                                        R.string.advisor_loc_time_fmt,
                                        java.lang.String.format(java.util.Locale.US, "%.1f", best.connectMs / 1000.0),
                                    ) +
                                    if (best.steadyMs > 0) {
                                        " · " + stringResource(R.string.advisor_loc_steady, best.steadyMs)
                                    } else {
                                        ""
                                    },
                                style = AetherTextStyles.dataSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        TextButton(onClick = { onApply(best) }) {
                            Text(stringResource(R.string.advisor_loc_apply))
                        }
                    }
                }
            }

            if (!running && state.locationResults.isNotEmpty() && state.locationBest == null) {
                Text(
                    text = stringResource(R.string.advisor_loc_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun locationRouteLabel(probe: NetworkAdvisor.LocationProbe): String = when {
    probe.method == com.aethergui.app.core.Method.MASQUE ||
        probe.method == com.aethergui.app.core.Method.MIM ->
        stringResource(R.string.advisor_loc_hv, probe.handshakeVia)
    probe.method == com.aethergui.app.core.Method.PSIPHON_ONLY ->
        stringResource(R.string.advisor_loc_psiphon, probe.region)
    else ->
        stringResource(R.string.advisor_loc_nat64, probe.nat64)
}

/** One ladder row: route, live status, and the exit it really reached. */
@Composable
private fun LocationProbeRow(result: NetworkAdvisor.LocationResult) {
    val statusColor = when (result.status) {
        NetworkAdvisor.ProbeStatus.OK -> MaterialTheme.colorScheme.primary
        NetworkAdvisor.ProbeStatus.RUNNING -> MaterialTheme.colorScheme.tertiary
        NetworkAdvisor.ProbeStatus.FAIL -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = locationRouteLabel(result.probe),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                )
                Text(
                    text = when (result.status) {
                        NetworkAdvisor.ProbeStatus.PENDING -> stringResource(R.string.advisor_loc_pending)
                        NetworkAdvisor.ProbeStatus.RUNNING -> stringResource(R.string.advisor_loc_running)
                        NetworkAdvisor.ProbeStatus.OK -> stringResource(
                            R.string.advisor_loc_exit_fmt,
                            java.lang.String.format(java.util.Locale.US, "%.1f", result.connectMs / 1000.0),
                            result.exitCountry,
                        ) + if (result.steadyMs > 0) {
                            " · " + stringResource(R.string.advisor_loc_steady, result.steadyMs)
                        } else {
                            ""
                        }
                        NetworkAdvisor.ProbeStatus.SKIPPED ->
                            stringResource(result.skipRes ?: R.string.advisor_loc_pending)
                        NetworkAdvisor.ProbeStatus.FAIL -> result.failReason?.take(48)
                            ?: stringResource(R.string.advisor_combo_fail)
                    },
                    style = AetherTextStyles.dataSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (result.status == NetworkAdvisor.ProbeStatus.OK) {
                Flag(result.exitCountry, Modifier.size(26.dp, 18.dp))
            } else if (result.status == NetworkAdvisor.ProbeStatus.RUNNING) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
            }
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(statusColor),
            )
        }
    }
}

/** Section wrapper: eyebrow title plus content, horizontal screen padding. */
@Composable
private fun AdvisorSection(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        SectionEyebrow(title, Modifier.padding(top = 16.dp))
        content()
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(value, style = AetherTextStyles.dataMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** One verdict row: a colored check/cross, the fact name, its value. */
@Composable
private fun FpStatusRow(label: String, value: String, good: Boolean) {
    val tint = if (good) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = if (good) Icons.Rounded.CheckCircle else Icons.Rounded.Cancel,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = AetherTextStyles.dataSmall,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Quiet rounded chip used for the headline facts (network type, latency). */
@Composable
private fun FpChip(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = AetherTextStyles.dataSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** One measured protocol combination: rank, label, status, latency, exit. */
@Composable
private fun ComboRow(
    rank: Int,
    result: NetworkAdvisor.ComboResult,
    isBest: Boolean,
) {
    val ok = result.status == NetworkAdvisor.ProbeStatus.OK
    val running = result.status == NetworkAdvisor.ProbeStatus.RUNNING
    val container = when {
        isBest -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = container,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (running) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
            } else {
                Icon(
                    imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Cancel,
                    contentDescription = null,
                    tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(result.combo.labelRes),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                when {
                    ok -> Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = Format.duration(result.handshakeMs),
                            style = AetherTextStyles.dataSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (result.exitCountry.isNotBlank()) {
                            Flag(result.exitCountry, Modifier.size(18.dp, 12.dp))
                            Text(
                                text = result.exitCountry,
                                style = AetherTextStyles.dataSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    running -> Text(
                        text = stringResource(R.string.advisor_combo_testing),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    else -> Text(
                        text = result.failReason ?: stringResource(R.string.advisor_combo_fail),
                        style = AetherTextStyles.dataSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (ok && isBest) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "#$rank",
                        style = AetherTextStyles.dataSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

/** Breathing globe used as the empty-state seat of the advisor hero. */
@Composable
private fun AdvisorPulse() {
    val pulse by animateFloatAsState(1f, tween(900), label = "advisorPulse")
    Box(
        Modifier
            .size(64.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f + 0.2f * pulse)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Rounded.Public,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(28.dp),
        )
    }
}
