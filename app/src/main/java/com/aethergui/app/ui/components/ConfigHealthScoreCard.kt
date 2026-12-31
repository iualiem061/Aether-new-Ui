package com.aethergui.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aethergui.app.R
import com.aethergui.app.core.ConfigHealthScore

/**
 * The composite config health score, rendered honestly (priority 6).
 *
 * The evidence label is not decoration: "TCP only" and "tunnel proven"
 * sit in the same pill slot at the same size, so a fast handshake can
 * never visually pose as a proven tunnel. When the score is null the
 * card shows an em dash and "not enough evidence yet" - never 0, never
 * a greyed-out invented number. All labels come from string resources
 * (FA/EN/AR), so exactly one language renders at a time.
 */
@Composable
fun ConfigHealthScoreCard(
    result: ConfigHealthScore.Result,
    modifier: Modifier = Modifier,
    profileName: String? = null,
) {

    val scheme = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(24.dp)
    val evidenceColor = when (result.evidence) {
        ConfigHealthScore.Evidence.TUNNEL_PROVEN -> Color(0xFF22C55E)
        ConfigHealthScore.Evidence.TCP_ONLY -> Color(0xFFF59E0B)
        ConfigHealthScore.Evidence.TUNNEL_MIXED -> Color(0xFFF59E0B)
        ConfigHealthScore.Evidence.TUNNEL_FAILED -> scheme.error
        ConfigHealthScore.Evidence.UNSUPPORTED -> scheme.error
        ConfigHealthScore.Evidence.NONE -> scheme.onSurfaceVariant
    }
    val evidenceLabel = when (result.evidence) {
        ConfigHealthScore.Evidence.TUNNEL_PROVEN ->
            stringResource(R.string.config_health_evidence_tunnel_proven)
        ConfigHealthScore.Evidence.TCP_ONLY ->
            stringResource(R.string.config_health_evidence_tcp_only)
        ConfigHealthScore.Evidence.TUNNEL_MIXED ->
            stringResource(R.string.config_health_evidence_tunnel_mixed)
        ConfigHealthScore.Evidence.TUNNEL_FAILED ->
            stringResource(R.string.config_health_evidence_tunnel_failed)
        ConfigHealthScore.Evidence.UNSUPPORTED ->
            stringResource(R.string.config_health_evidence_unsupported)
        ConfigHealthScore.Evidence.NONE ->
            stringResource(R.string.config_health_evidence_none)
    }
    val gradeLabel = when (result.grade) {
        ConfigHealthScore.Grade.EXCELLENT -> stringResource(R.string.config_health_grade_excellent)
        ConfigHealthScore.Grade.GOOD -> stringResource(R.string.config_health_grade_good)
        ConfigHealthScore.Grade.FAIR -> stringResource(R.string.config_health_grade_fair)
        ConfigHealthScore.Grade.POOR -> stringResource(R.string.config_health_grade_poor)
        ConfigHealthScore.Grade.INSUFFICIENT ->
            stringResource(R.string.config_health_grade_insufficient)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
            .premiumFinish(shape)
            .premiumEdge(shape),
        shape = shape,
        color = scheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Score seat: the number, or an honest dash.
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(
                            androidx.compose.ui.graphics.Brush.linearGradient(
                                listOf(
                                    evidenceColor.copy(alpha = 0.22f),
                                    evidenceColor.copy(alpha = 0.08f),
                                ),
                            ),
                        )
                        .premiumEdge(CircleShape, strength = 0.6f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = result.score?.toString() ?: "—",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (result.hasScore) evidenceColor else scheme.onSurfaceVariant,
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    // Title alone on its line; the grade rides as a
                    // pill in the evidence row below instead of
                    // wrapping the title into a squeezed second line.
                    Text(
                        text = profileName?.takeIf { it.isNotBlank() }?.let {
                            stringResource(R.string.config_health_for_fmt, it)
                        } ?: stringResource(R.string.config_health_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = if (
                                result.evidence == ConfigHealthScore.Evidence.TUNNEL_PROVEN
                            ) {
                                Icons.Rounded.Shield
                            } else {
                                Icons.Rounded.Info
                            },
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = evidenceColor,
                        )
                        Text(
                            text = evidenceLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            softWrap = true,
                        )
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(evidenceColor.copy(alpha = 0.14f))
                                .premiumEdge(CircleShape, strength = 0.5f)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = gradeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = evidenceColor,
                                softWrap = false,
                            )
                        }
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.MonitorHeart,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = scheme.onSurfaceVariant.copy(alpha = 0.6f),
                )
            }

            if (expanded && result.hasScore) {
                // Why this number: the three components, each only when
                // it actually has data behind it.
                val b = result.breakdown
                b.latency?.let {
                    ScoreBar(
                        label = b.medianLatencyMs?.let { ms ->
                            stringResource(R.string.config_health_latency_fmt, ms)
                        } ?: stringResource(R.string.config_health_latency),
                        value = it,
                    )
                }
                b.stability?.let {
                    ScoreBar(
                        label = stringResource(
                            R.string.config_health_stability_fmt,
                            b.tcpSamples - b.tcpFailures,
                            b.tcpSamples,
                        ),
                        value = it,
                    )
                }
                b.tunnel?.let {
                    ScoreBar(
                        label = stringResource(
                            R.string.config_health_tunnel_fmt,
                            b.tunnelSuccesses,
                            b.tunnelSuccesses + b.tunnelFailures,
                        ),
                        value = it,
                    )
                }
            } else if (expanded) {
                Text(
                    text = stringResource(R.string.config_health_empty_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** One quiet component bar: label + value, track in the muted container. */
@Composable
private fun ScoreBar(label: String, value: Int) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(CircleShape)
                .background(scheme.surfaceContainerHighest),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(value.coerceIn(0, 100) / 100f)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(scheme.primary),
            )
        }
    }
}
