package com.aethergui.app.ui.screens

import com.aethergui.app.ui.components.premiumSheenOnce

import com.aethergui.app.ui.components.premiumEdge

import android.content.Intent
import com.aethergui.app.ui.motion.softAppear
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.BuildConfig
import com.aethergui.app.R
import com.aethergui.app.core.ConfigHealthScore
import com.aethergui.app.core.ConfigHealthStore
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.LatencyHistory
import com.aethergui.app.core.SplitMode
import com.aethergui.app.core.TlsFingerprint
import com.aethergui.app.core.masqueFamily
import com.aethergui.app.core.methodLabel
import com.aethergui.app.core.xrayFamily
import com.aethergui.app.ui.motion.softListItem
import com.aethergui.app.ui.motion.softPopOnChange
import com.aethergui.app.ui.motion.softPressed
import com.aethergui.app.ui.motion.animateContentSizeSoft
import com.aethergui.app.ui.components.ConfigHealthScoreCard
import com.aethergui.app.ui.components.Flag
import com.aethergui.app.ui.theme.Aether
import com.aethergui.app.ui.theme.AetherTextStyles
import com.aethergui.app.util.Format

/**
 * v1.0.21, Feature D: the connection details sheet. Everything on it is a
 * REAL value: the chain is built from the profile's own fields, the latency
 * spark draws the health monitor's actual round trips (LatencyHistory), and
 * every row carries a copy button. A row with nothing to say does not
 * appear - no placeholder is ever invented here.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ConnectionDetailsSheet(
    onDismiss: () -> Unit,
    onCopied: (String) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val state by ConnectionManager.state.collectAsStateWithLifecycle()
    val ip by ConnectionManager.ipInfo.collectAsStateWithLifecycle()
    val latency by ConnectionManager.latencyMs.collectAsStateWithLifecycle()
    val samples by LatencyHistory.samples.collectAsStateWithLifecycle()
    val session by ConnectionManager.stats.session.collectAsStateWithLifecycle()
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    val profile = ConnectionManager.activeProfile()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        // v1.0.21: the sheet's own surface language - a deep container with
        // 34dp top corners, the roundest of the card family.
        containerColor = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .softAppear(rise = 14.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header: title + the honest core pill - which bundled core is
            // actually carrying (or about to carry) the session.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.details_title),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    modifier = Modifier.weight(1f),
                )
                val corePill = if (profile?.method?.xrayFamily == true) {
                    stringResource(R.string.details_core_xray, BuildConfig.XRAY_CORE_VERSION)
                } else {
                    stringResource(R.string.details_core_aether, BuildConfig.AETHER_CORE_VERSION)
                }
                Text(
                    text = corePill,
                    style = AetherTextStyles.dataSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }

            // Config health for the active config, in every state: the
            // evidence journal is exactly what "is this config good"
            // means, labelled TCP-only vs tunnel-proven.
            if (profile != null) {
                val healthJournals by ConfigHealthStore.journals
                    .collectAsStateWithLifecycle()
                ConfigHealthScoreCard(
                    result = ConfigHealthScore.scoreFor(profile.id, healthJournals),
                    profileName = profile.name,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (profile == null || state == ConnectionState.DISCONNECTED) {
                Text(
                    text = stringResource(R.string.details_idle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                ChainRow(profile = profile, ip = ip)

                LatencyCard(
                    samples = samples,
                    current = latency,
                    modifier = Modifier.fillMaxWidth(),
                )

                // Detail rows - each only when it holds a real value. The
                // list is rebuilt every composition: it is a dozen cheap
                // checks, and the values themselves are the live state.
                val rows = buildList {
                        if (session.startedAt > 0) {
                            add(
                                DetailRowData(
                                    icon = Icons.Rounded.Schedule,
                                    label = stringResource(R.string.details_row_session),
                                    value = Format.duration(
                                        android.os.SystemClock.elapsedRealtime() - session.startedAt,
                                    ),
                                ),
                            )
                        }
                        val endpoint = profile.peer.ifBlank {
                            if (profile.method.xrayFamily && profile.xrayPort > 0) {
                                "${profile.xrayAddress}:${profile.xrayPort}"
                            } else {
                                ""
                            }
                        }
                        if (endpoint.isNotBlank()) {
                            add(
                                DetailRowData(
                                    icon = Icons.Rounded.Public,
                                    label = stringResource(R.string.details_row_endpoint),
                                    value = endpoint,
                                ),
                            )
                        }
                        val sni = profile.sni.ifBlank { profile.xraySni }
                        if (sni.isNotBlank()) {
                            add(
                                DetailRowData(
                                    icon = Icons.Rounded.VpnKey,
                                    label = stringResource(R.string.details_row_sni),
                                    value = sni,
                                ),
                            )
                        }
                        val tls = profile.tlsGroups.ifBlank {
                            when (ConnectionManager.settings.settings.value.tlsFingerprint) {
                                TlsFingerprint.PQ -> "X25519MLKEM768:X25519:P-256"
                                else -> ""
                            }
                        }
                        if (tls.isNotBlank()) {
                            add(
                                DetailRowData(
                                    icon = Icons.Rounded.Fingerprint,
                                    label = stringResource(R.string.details_row_tls),
                                    value = tls,
                                    tag = if (tls.contains("X25519MLKEM768")) stringResource(R.string.details_tls_pq) else "",
                                ),
                            )
                        }
                        val exitIp = ip
                        if (exitIp != null && exitIp.ip.isNotBlank()) {
                            add(
                                DetailRowData(
                                    icon = Icons.Rounded.Link,
                                    label = stringResource(R.string.details_row_exit_ip),
                                    value = exitIp.ip,
                                    tag = if (exitIp.warpOn) "WARP" else "",
                                ),
                            )
                        }
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .animateContentSizeSoft()
                        .clip(RoundedCornerShape(32.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .premiumEdge(RoundedCornerShape(32.dp)),
                ) {
                    rows.forEachIndexed { index, row ->
                        DetailRow(row, index = index) {
                            clipboard.setText(AnnotatedString(row.value))
                            onCopied(row.value)
                        }
                        if (index < rows.lastIndex) {
                            androidx.compose.material3.HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f),
                            )
                        }
                    }
                }

                RoutingSummary(
                    mode = settings.splitMode,
                    splitCount = settings.splitPackages.size,
                    directCount = profile.routeDirect.split(',').count { it.trim().isNotEmpty() },
                    blockCount = profile.routeBlock.split(',').count { it.trim().isNotEmpty() },
                )

                // Actions: copy the whole report, or share it out of the app.
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val copyInteraction = remember {
                        androidx.compose.foundation.interaction.MutableInteractionSource()
                    }
                    Button(
                        interactionSource = copyInteraction,
                        onClick = {
                            val text = buildReportText(context, profile, rows, samples, ip)
                            clipboard.setText(AnnotatedString(text))
                            onCopied(text)
                        },
                        modifier = Modifier.weight(1f).softPressed(copyInteraction, pressedScale = 0.96f),
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.details_action_copy_all))
                    }
                    val shareInteraction = remember {
                        androidx.compose.foundation.interaction.MutableInteractionSource()
                    }
                    OutlinedButton(
                        interactionSource = shareInteraction,
                        onClick = {
                            val text = buildReportText(context, profile, rows, samples, ip)
                            // v1.1.1: guarded - some OEM skins strip the chooser.
                            runCatching {
                                context.startActivity(
                                    Intent.createChooser(
                                        Intent(Intent.ACTION_SEND)
                                            .putExtra(Intent.EXTRA_TEXT, text)
                                            .setType("text/plain"),
                                        null,
                                    ),
                                )
                            }
                        },
                        modifier = Modifier.weight(1f).softPressed(shareInteraction, pressedScale = 0.96f),
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.details_action_save))
                    }
                }
            }
        }
    }
}

/** One fact ready to render (and to copy). */
private data class DetailRowData(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val label: String,
    val value: String,
    val tag: String = "",
)

/** The chain: Device -> method -> (WARP | endpoint) -> exit, colour-coded chips. */
@Composable
private fun ChainRow(profile: com.aethergui.app.core.Profile, ip: com.aethergui.app.core.IpInfo?) {
    val positiveContainer = Aether.extended.positiveContainer
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        // v1.0.25: the whole chain pops softly when the profile behind it
        // changes - a new route reads as a new chain, not a relabel.
        // v1.1.5: the row scrolls sideways - a long chain (device ->
        // MASQUE -> WARP -> exit flag) can overflow one screen width, and
        // nothing of it, the flag least of all, is allowed to clip off.
        modifier = Modifier
            .softPopOnChange(key = profile.id + profile.method.name)
            .horizontalScroll(rememberScrollState()),
    ) {
        ChainChip(
            text = stringResource(R.string.details_chain_device),
            bg = MaterialTheme.colorScheme.surfaceContainerHigh,
            fg = MaterialTheme.colorScheme.onSurface,
        )
        Arrow()
        ChainChip(
            text = profile.methodLabel,
            bg = MaterialTheme.colorScheme.primaryContainer,
            fg = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Arrow()
        if (profile.method.masqueFamily) {
            ChainChip(
                text = "WARP",
                bg = MaterialTheme.colorScheme.secondaryContainer,
                fg = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Arrow()
        }
        val exit = profile.exitLoc.ifBlank { profile.nat64.ifBlank { profile.psiphonRegion } }
        val exitText = if (exit.isBlank()) stringResource(R.string.details_chain_exit_auto) else exit.uppercase()
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChainChip(
                text = exitText,
                bg = positiveContainer,
                fg = Aether.extended.onPositiveContainer,
            )
            ip?.loc?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.width(6.dp))
                Flag(it, Modifier.size(18.dp, 13.dp))
            }
        }
    }
}

/** The chain chips' positive palette comes from the theme's extended roles. */

@Composable
private fun Arrow() {
    Text(
        text = "\u2192",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ChainChip(text: String, bg: androidx.compose.ui.graphics.Color, fg: androidx.compose.ui.graphics.Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = fg,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    )
}

/**
 * The latency card: the ring buffer as a soft line + area, the current value
 * in the display face and the minimum as its quiet companion. Under two
 * samples the card stays honest with an empty-state sentence.
 */
@Composable
private fun LatencyCard(
    samples: List<Long>,
    current: Long?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(32.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .premiumEdge(RoundedCornerShape(32.dp))
            .premiumSheenOnce(RoundedCornerShape(32.dp), key = current)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.tunnel_latency),
                style = MaterialTheme.typography.titleSmallEmphasized,
                modifier = Modifier.weight(1f),
            )
            if (current != null) {
                Text(
                    text = "${current}ms",
                    style = AetherTextStyles.numeralSmall,
                    color = Aether.extended.positive,
                )
            }
            current?.let {
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.details_latency_min_fmt, LatencyHistory.min() ?: it),
                    style = AetherTextStyles.dataSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        if (samples.size < 2) {
            Text(
                text = stringResource(R.string.details_latency_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val lineColor = Aether.extended.positive
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(74.dp),
            ) {
                val w = size.width
                val h = size.height
                val maxVal = (samples.maxOrNull() ?: 1L).coerceAtLeast(1L)
                fun y(v: Long): Float =
                    h - ((v.toFloat() / maxVal) * h * 0.86f).coerceIn(0f, h)
                val path = Path()
                val step = w / (samples.size - 1)
                samples.forEachIndexed { i, v ->
                    if (i == 0) path.moveTo(0f, y(v)) else path.lineTo(i * step, y(v))
                }
                val area = Path().apply {
                    addPath(path)
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
                drawPath(
                    area,
                    Brush.verticalGradient(
                        listOf(lineColor.copy(alpha = 0.25f), lineColor.copy(alpha = 0.02f)),
                        startY = 0f,
                        endY = h,
                    ),
                )
                drawPath(path, lineColor, style = Stroke(width = 2.dp.toPx()))
            }
        }
    }
}

/** One fact row: icon + key on one edge, mono LTR value + copy on the other. */
@Composable
private fun DetailRow(row: DetailRowData, index: Int = 0, onCopy: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            // v1.0.25: each fact row arrives a beat after the one above it -
            // the sheet opens as a cascade instead of one hard block.
            .softListItem(index)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = row.icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(15.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = row.label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = row.value,
                style = AetherTextStyles.dataSmall.copy(textDirection = TextDirection.Ltr),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (row.tag.isNotBlank()) {
            Text(
                text = row.tag,
                style = AetherTextStyles.dataSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        Surface(
            onClick = onCopy,
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = stringResource(R.string.copy_ip),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(6.dp)
                    .size(15.dp),
            )
        }
    }
}

/** v1.0.25: the routing summary, honest in every state. The v1.0.24 bug the
 *  user's screenshot caught: in the default BLACKLIST mode the first box
 *  showed "-" (the count was only wired in WHITELIST mode) and the section
 *  read as "shows nothing". Now every box carries its real number, the
 *  first box is labelled by what the chosen split mode actually means, a
 *  mode chip sits on the header, and when no rules exist at all one plain
 *  sentence says so instead of three dead zeros. */
@Composable
private fun RoutingSummary(mode: SplitMode, splitCount: Int, directCount: Int, blockCount: Int) {
    val everything = splitCount == 0 && directCount == 0 && blockCount == 0
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.details_routing_title),
                style = MaterialTheme.typography.titleSmallEmphasized,
            )
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(horizontal = 10.dp, vertical = 3.dp),
            ) {
                Text(
                    text = stringResource(
                        if (mode == SplitMode.WHITELIST) {
                            R.string.details_routing_mode_whitelist
                        } else {
                            R.string.details_routing_mode_blacklist
                        },
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SummaryBox(
                value = splitCount.toString(),
                label = stringResource(
                    if (mode == SplitMode.WHITELIST) {
                        R.string.details_routing_apps_in_tunnel
                    } else {
                        R.string.details_routing_direct_apps
                    },
                ),
                modifier = Modifier
                    .weight(1f)
                    .softListItem(0),
            )
            SummaryBox(
                value = directCount.toString(),
                label = stringResource(R.string.details_routing_direct_domains),
                modifier = Modifier
                    .weight(1f)
                    .softListItem(1),
            )
            SummaryBox(
                value = blockCount.toString(),
                label = stringResource(R.string.details_routing_block_rules),
                modifier = Modifier
                    .weight(1f)
                    .softListItem(2),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(
                when {
                    everything -> R.string.details_routing_all_through
                    mode == SplitMode.WHITELIST -> R.string.details_routing_whitelist_note
                    else -> R.string.details_routing_blacklist_note
                },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SummaryBox(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            text = value,
            style = AetherTextStyles.numeralSmall.copy(fontSize = 17.sp),
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** The copy-all / share text: every fact the sheet shows, in one block. */
private fun buildReportText(
    context: android.content.Context,
    profile: com.aethergui.app.core.Profile,
    rows: List<DetailRowData>,
    samples: List<Long>,
    ip: com.aethergui.app.core.IpInfo?,
): String = buildString {
    appendLine("Aether ${BuildConfig.VERSION_NAME}")
    appendLine(context.getString(R.string.details_share_profile_fmt, profile.name, profile.methodLabel))
    appendLine(
        context.getString(
            R.string.details_share_core_fmt,
            if (profile.method.xrayFamily) {
                "Xray ${BuildConfig.XRAY_CORE_VERSION}"
            } else {
                "aether ${BuildConfig.AETHER_CORE_VERSION}"
            },
        ),
    )
    rows.forEach { appendLine("${it.label}: ${it.value}") }
    if (samples.isNotEmpty()) {
        appendLine(
            context.getString(
                R.string.details_share_latency_fmt,
                samples.lastOrNull().toString(),
                samples.minOrNull().toString(),
                (samples.sum() / samples.size).toString(),
            ),
        )
    }
    ip?.loc?.takeIf { it.isNotBlank() }?.let { appendLine(context.getString(R.string.details_share_exit_country_fmt, it)) }
}
