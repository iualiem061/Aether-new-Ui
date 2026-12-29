package com.aethergui.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aethergui.app.R
import com.aethergui.app.core.AutoFailoverMachine
import com.aethergui.app.core.BestConnectionPlanner
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.methodLabel
import com.aethergui.app.ui.motion.softAppear
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween

/**
 * Home one-tap best connection (priorities 1-2).
 *
 * Honesty contract, rendered literally: a candidate is only ever
 * highlighted when [BestConnectionPlanner.Plan.highlightable] - i.e.
 * measured evidence exists - and its evidence kind is always labelled,
 * so a TCP-only dial can never pose as a traffic-proven route. An
 * empty plan highlights nothing and offers the two ways to earn
 * evidence (run detection / test configs) instead of a guessed pick.
 * The failover episode state is shown while it walks the chain, and
 * while it stands armed behind a live tunnel.
 */
@Composable
fun BestConnectionCard(
    plan: BestConnectionPlanner.Plan,
    failover: AutoFailoverMachine.Snapshot,
    state: ConnectionState,
    activeProfileId: String?,
    testRunning: Boolean,
    onConnectBest: () -> Unit,
    onRunAdvisor: () -> Unit,
    onTestConfigs: () -> Unit,
    onAddConfig: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(32.dp)
    val best = plan.best?.takeIf { plan.highlightable }
    val walking = failover.phase == AutoFailoverMachine.Phase.TRYING ||
        failover.phase == AutoFailoverMachine.Phase.COOLING_DOWN
    val alreadyOnBest = state == ConnectionState.CONNECTED && best != null &&
        activeProfileId == best.profile.id && !best.requiresProfileUpsert

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .premiumEdge(shape)
            .softAppear(delayMillis = 45, rise = 8.dp),
        shape = shape,
        color = scheme.surfaceContainerLow,
    ) {
        Column(
            Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            (if (best != null) scheme.primary else scheme.onSurfaceVariant)
                                .copy(alpha = 0.14f),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = if (best != null) scheme.primary else scheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.best_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.best_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }

            if (best != null) {
                // The measured pick: name, method, evidence label and
                // the measured number - each exactly as proven.
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    AnimatedContent(
                        targetState = best.profile.name,
                        transitionSpec = {
                            (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 3 })
                                .togetherWith(
                                    fadeOut(tween(140)) +
                                        slideOutVertically(tween(140)) { -it / 3 },
                                )
                        },
                        label = "bestCandidate",
                    ) { name ->
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                    )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        val tcpOnly =
                            best.evidence == BestConnectionPlanner.Evidence.CONFIG_TCP_MEASURED
                        Icon(
                            imageVector = if (tcpOnly) {
                                Icons.Rounded.Speed
                            } else {
                                Icons.Rounded.CheckCircle
                            },
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = if (tcpOnly) scheme.tertiary else scheme.primary,
                        )
                        Text(
                            text = stringResource(
                                when (best.evidence) {
                                    BestConnectionPlanner.Evidence.MEMORY_TRAFFIC_PROVEN ->
                                        R.string.best_evidence_memory
                                    BestConnectionPlanner.Evidence.ROUTE_TRAFFIC_PROVEN ->
                                        R.string.best_evidence_route
                                    BestConnectionPlanner.Evidence.CONFIG_TCP_MEASURED ->
                                        R.string.best_evidence_tcp
                                },
                            ) + measuredSuffix(best),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    if (plan.candidates.size > 1) {
                        Text(
                            text = stringResource(
                                R.string.best_chain_fmt,
                                plan.candidates.size,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                Text(
                    text = stringResource(
                        when (plan.emptyReason) {
                            BestConnectionPlanner.EmptyReason.NO_PROFILES ->
                                R.string.best_empty_no_profiles
                            BestConnectionPlanner.EmptyReason.ALL_EVIDENCE_STALE_OR_FAILED ->
                                R.string.best_empty_stale
                            BestConnectionPlanner.EmptyReason.NO_AETHER_BASE_PROFILE ->
                                R.string.best_empty_no_base
                            BestConnectionPlanner.EmptyReason.NO_MEASURED_EVIDENCE,
                            null -> R.string.best_empty_no_evidence
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }

            // Failover episode status: walking, armed, or exhausted.
            val failoverText = when (failover.phase) {
                AutoFailoverMachine.Phase.TRYING -> stringResource(
                    R.string.best_failover_trying_fmt,
                    failover.attempt.coerceAtLeast(1),
                    failover.maxAttempts,
                )
                AutoFailoverMachine.Phase.COOLING_DOWN -> stringResource(
                    R.string.best_failover_cooling_fmt,
                    failover.attempt.coerceAtLeast(1),
                    failover.maxAttempts,
                )
                AutoFailoverMachine.Phase.CONNECTED ->
                    stringResource(R.string.best_failover_armed)
                AutoFailoverMachine.Phase.EXHAUSTED ->
                    stringResource(R.string.best_failover_exhausted)
                AutoFailoverMachine.Phase.IDLE,
                AutoFailoverMachine.Phase.STOPPED -> null
            }
            if (failoverText != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (walking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                    Text(
                        text = failoverText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (
                            failover.phase == AutoFailoverMachine.Phase.EXHAUSTED
                        ) {
                            scheme.error
                        } else {
                            scheme.onSurfaceVariant
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            } else if (alreadyOnBest) {
                Text(
                    text = stringResource(R.string.best_already),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.primary,
                )
            }

            if (best != null) {
                Button(
                    onClick = onConnectBest,
                    enabled = !walking &&
                        state != ConnectionState.CONNECTING &&
                        state != ConnectionState.DISCONNECTING,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = stringResource(R.string.best_connect),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
            } else {
                // No measured evidence: earn it, never guess it.
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (plan.emptyReason == BestConnectionPlanner.EmptyReason.NO_PROFILES ||
                        plan.emptyReason ==
                        BestConnectionPlanner.EmptyReason.NO_AETHER_BASE_PROFILE
                    ) {
                        Button(
                            onClick = onAddConfig,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(18.dp),
                        ) {
                            Text(stringResource(R.string.best_add_config))
                        }
                    } else {
                        Button(
                            onClick = onRunAdvisor,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(18.dp),
                        ) {
                            Text(stringResource(R.string.best_run_advisor))
                        }
                    }
                    OutlinedButton(
                        onClick = onTestConfigs,
                        enabled = !testRunning &&
                            plan.emptyReason != BestConnectionPlanner.EmptyReason.NO_PROFILES,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(18.dp),
                    ) {
                        if (testRunning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.size(8.dp))
                        }
                        Text(
                            stringResource(
                                if (testRunning) R.string.best_testing
                                else R.string.best_test_configs,
                            ),
                        )
                    }
                }
            }
        }
    }
}

/** " · METHOD · 84 ms measured · NL" suffix, only with real values. */
@Composable
private fun measuredSuffix(candidate: BestConnectionPlanner.Candidate): String {
    val method = candidate.profile.methodLabel
    val measured = candidate.measuredMs?.let { ms ->
        " · " + stringResource(R.string.best_measured_fmt, method, ms)
    } ?: " · $method"
    val exit = candidate.exitCountry.takeIf { it.isNotBlank() }
        ?.let { " · $it" } ?: ""
    return measured + exit
}
