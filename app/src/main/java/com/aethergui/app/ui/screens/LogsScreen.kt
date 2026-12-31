package com.aethergui.app.ui.screens

import android.content.Intent
import com.aethergui.app.ui.motion.softPressed
import com.aethergui.app.ui.components.AetherSwitch
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.R
import com.aethergui.app.core.AetherProcess
import com.aethergui.app.core.CrashGuard
import com.aethergui.app.core.LogRedactor
import com.aethergui.app.ui.components.EmptyState
import com.aethergui.app.ui.components.FloatingTitleBar
import com.aethergui.app.ui.components.SectionEyebrow
import com.aethergui.app.ui.components.premiumEdge
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.ui.motion.SoftIconButton
import com.aethergui.app.ui.motion.SoftTextButton
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.softAppear
import com.aethergui.app.ui.motion.softPopOnChange
import com.aethergui.app.ui.theme.AetherTextStyles

/**
 * Log level buckets, AetherST's filter pattern: everything, warnings,
 * errors, plus free-text search on top. Key events (gateway selected,
 * tunnel up) stay visible in ALL.
 */
enum class LogFilter(val matches: (String) -> Boolean) {
    ALL({ true }),
    WARN({ l -> l.contains("warn", true) || l.contains("rejected", true) || l.contains("retry", true) }),
    ERROR({ l ->
        l.startsWith("[-]") || l.contains("error", true) || l.contains("fatal", true) ||
            l.contains("fail", true) || l.contains("panic", true) || l.contains("timeout", true)
    }),
}

/**
 * Core log viewer: bounded ring buffer of core output, level filter chips,
 * follow switch, copy/share/clear. Lines render in mono with mixed Latin/Persian.
 * Shown as a sub-page now, so it carries a back arrow when [onBack] is set.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LogsScreen(
    onBack: (() -> Unit)? = null,
    onOpenBugReport: (() -> Unit)? = null,
) {
    val haptic = rememberHaptics()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val logVersion by AetherProcess.logVersion.collectAsStateWithLifecycle()
    val lines = remember(logVersion) { AetherProcess.logSnapshot() }
    // Privacy («مخفی‌سازی در گزارش‌ها»): the switch decides what is SHOWN
    // on screen; copy/share/crash-copy always go through LogRedactor by
    // default (see exportText below), so a pasted log never carries an
    // endpoint or credential by accident. Search runs on the raw lines.
    val settingsState by com.aethergui.app.core.ConnectionManager.settings.settings
        .collectAsStateWithLifecycle()
    val redact = settingsState.redactLogs
    var filter by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(LogFilter.ALL) }
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var follow by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(true) }
    val listState = rememberLazyListState()
    var crashReport by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { crashReport = runCatching { CrashGuard.lastReport(context) }.getOrNull() }

    val filteredRaw = remember(lines, filter, query) {
        val q = query.trim().lowercase()
        lines.filter { line -> filter.matches(line) }
            .filter { line -> q.isEmpty() || line.lowercase().contains(q) }
    }
    // On screen the switch decides; the full LogRedactor (IPs, hosts,
    // UUIDs, passwords, tokens, URLs, config links) replaces the old
    // first-label folding, which let credentials through.
    val visible = remember(filteredRaw, redact) {
        if (redact) LogRedactor.redactLines(filteredRaw) else filteredRaw
    }
    // Copy/share ALWAYS leave through the redactor by default, switch
    // or no switch: a pasted log must never carry an endpoint or a
    // credential by accident. The bug-report screen is the explicit,
    // warned path to an unredacted report.
    val exportText: () -> String = { LogRedactor.redact(filteredRaw.joinToString("\n")) }

    val reducedLogs = com.aethergui.app.ui.motion.rememberReducedMotion()
    val visibleSize by androidx.compose.runtime.rememberUpdatedState(visible.size)
    LaunchedEffect(listState) {
        androidx.compose.runtime.snapshotFlow {
            listState.isScrollInProgress to
                (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1)
        }.collect { (scrolling, lastVisible) ->
            if (scrolling && visibleSize > 0 && lastVisible < visibleSize - 6) follow = false
            if (!scrolling && visibleSize > 0 && lastVisible >= visibleSize - 1) follow = true
        }
    }
    // Pin to the very END of the log, not the top of its last line:
    // scrollToItem(last) alone top-aligns that line, so a wrapped last
    // line (and the nav-clearance tail under it) stayed below the fold
    // and the list never quite reached its bottom. The MAX offset asks
    // for the last line's bottom edge; the list clamps it to its true
    // max scroll, which is exactly the end. Keyed on the visible count
    // (not the raw log tick) so filter/search changes re-pin too, and
    // toggling follow back on lands at the end immediately.
    LaunchedEffect(visible.size, follow) {
        if (follow && visible.isNotEmpty() && !listState.isScrollInProgress) {
            listState.scrollToItem(visible.size - 1, Int.MAX_VALUE)
        }
    }

    Column(Modifier.fillMaxSize()) {
        // v1.0.19: the round floating title bar - same slab language as the
        // bottom bar, with the log's actions parked at its end.
        FloatingTitleBar(
            title = stringResource(R.string.logs_title),
            leading = {
                if (onBack != null) {
                    SoftIconButton(
                        onClick = onBack,
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.back),
                    )
                }
            },
            actions = {
                Row {
                    SoftIconButton(
                        onClick = {
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(exportText()))
                        },
                        icon = Icons.Filled.ContentCopy,
                        contentDescription = stringResource(R.string.copy_logs),
                    )
                    SoftIconButton(
                        onClick = {
                            val send = Intent(Intent.ACTION_SEND)
                                .putExtra(Intent.EXTRA_TEXT, exportText())
                                .setType("text/plain")
                            // v1.1.1: guarded - some OEM skins strip the chooser.
                            runCatching { context.startActivity(Intent.createChooser(send, null)) }
                                .onFailure {
                                    runCatching { com.aethergui.app.core.CrashGuard.record("share-logs", it) }
                                }
                        },
                        icon = Icons.Filled.Share,
                        contentDescription = stringResource(R.string.share_logs),
                    )
                    SoftIconButton(
                        onClick = { AetherProcess.clearLog() },
                        icon = Icons.Filled.Delete,
                        contentDescription = stringResource(R.string.clear_logs),
                    )
                }
            },
        )

        // v1.0.23: the plain-language narrator - a clean collapsible box,
        // separate from the raw log, that says in the selected language what
        // is happening right now and why (the user's ask). The raw log below
        // stays the source of truth; this is its translation.
        com.aethergui.app.ui.components.PlainStatusBox(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .softAppear(rise = 8.dp),
        )

        // Crash banner: the newest force-close reason, always on top so a
        // "the app threw me out" report can be read straight off the phone.
        crashReport?.let { report ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .softAppear(rise = 8.dp)
                    .clip(RoundedCornerShape(32.dp))
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .premiumEdge(RoundedCornerShape(32.dp))
                    .padding(14.dp),
            ) {
                SectionEyebrow(stringResource(R.string.crash_report_title))
                Text(
                    text = stringResource(R.string.crash_report_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = (if (redact) LogRedactor.redact(report) else report)
                        .lineSequence().take(26).joinToString("\n"),
                    style = AetherTextStyles.dataSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    maxLines = 12,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SoftTextButton(onClick = {
                        clipboard.setText(
                            androidx.compose.ui.text.AnnotatedString(
                                LogRedactor.redact(report),
                            ),
                        )
                    }) { Text(stringResource(R.string.crash_copy)) }
                    SoftTextButton(onClick = {
                        runCatching { CrashGuard.clear(context) }
                        crashReport = null
                    }) { Text(stringResource(R.string.crash_clear)) }
                }
            }
        }

        // Search box (AetherST LogsScreen): free-text filter across the whole
        // ring buffer, so a specific gateway, SNI or error is findable in a
        // 2000-line log without scrolling.
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            shape = RoundedCornerShape(50),
            // ONE layer only: a single container fill and the field's own
            // single border (quiet at rest, accent while focused). The old
            // stack - fill + stock indicator + premiumEdge hairline - drew
            // a box inside a box, worst while focused.
            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
            ),
            placeholder = { Text(stringResource(R.string.logs_search_hint)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    SoftIconButton(
                        onClick = { query = "" },
                        icon = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cancel),
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .softAppear(delayMillis = 30, rise = 8.dp),
        )

        // Filter chips scroll sideways (M3 pattern) so they never push the
        // follow toggle off-screen on narrow devices; the toggle row keeps the
        // label weighted, so the switch itself is always fully visible.
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .softAppear(delayMillis = 60)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LogFilter.entries.forEach { f ->
                val chipInteraction = androidx.compose.runtime.remember {
                    androidx.compose.foundation.interaction.MutableInteractionSource()
                }
                // v1.0.24: the picked chip pops softly - the selection is
                // answered in the filter row too, not only in the list.
                // ONE clean layer per chip: a single fill, plus a single
                // quiet hairline only while unselected (so the white chip
                // still reads on the light page). No finish overlay and no
                // second edge stacked on top - that layer-in-layer stack
                // is what made the filter row look boxed twice.
                FilterChip(
                    selected = filter == f,
                    interactionSource = chipInteraction,
                    modifier = Modifier
                        .softPressed(chipInteraction, pressedScale = 0.94f),
                    shape = RoundedCornerShape(50),
                    colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        selectedContainerColor = MaterialTheme.colorScheme.onSurface,
                        selectedLabelColor = MaterialTheme.colorScheme.background,
                    ),
                    border = if (filter == f) {
                        null
                    } else {
                        androidx.compose.foundation.BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                        )
                    },
                    onClick = {
                        haptic(com.aethergui.app.ui.motion.ExpressiveHaptic.Tap)
                        filter = f
                    },
                    label = {
                        Text(
                            stringResource(
                                when (f) {
                                    LogFilter.ALL -> R.string.logs_filter_all
                                    LogFilter.WARN -> R.string.logs_filter_warnings
                                    LogFilter.ERROR -> R.string.logs_filter_errors
                                }
                            ),
                            modifier = Modifier.softPopOnChange(key = filter == f, scale = 1.08f),
                        )
                    },
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.logs_count_fmt, visible.size, lines.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                // v1.0.25: the count pops as fresh lines land - the buffer's
                // heartbeat is visible even while scrolled away.
                
            )
        }

        androidx.compose.material3.Surface(
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                .premiumEdge(RoundedCornerShape(32.dp))
                .softAppear(delayMillis = 90, rise = 8.dp),
        ) {
            Row(
                Modifier.heightIn(min = 40.dp).padding(horizontal = 18.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.autoscroll),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                AetherSwitch(checked = follow, onCheckedChange = { follow = it })
            }
        }

        if (onOpenBugReport != null) {
            androidx.compose.material3.Surface(
                shape = RoundedCornerShape(32.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                    .premiumEdge(RoundedCornerShape(32.dp))
                    .softAppear(delayMillis = 105, rise = 8.dp),
                onClick = {
                    haptic(com.aethergui.app.ui.motion.ExpressiveHaptic.Tap)
                    onOpenBugReport()
                },
            ) {
                Row(
                    Modifier.heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BugReport,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.bug_report_title),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = stringResource(R.string.logs_export_redacted_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (visible.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.logs_title),
                body = stringResource(R.string.empty_logs),
                modifier = Modifier.weight(1f),
            )
        } else {
            androidx.compose.animation.AnimatedVisibility(
                visible = !follow,
                enter = androidx.compose.animation.fadeIn() +
                    androidx.compose.animation.slideInVertically { it / 2 },
                exit = androidx.compose.animation.fadeOut() +
                    androidx.compose.animation.slideOutVertically { it / 2 },
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    SoftTextButton(onClick = { follow = true }) {
                        Text(stringResource(R.string.autoscroll) + " ↓")
                    }
                }
            }
            LazyColumn(
                state = listState,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 14.dp, end = 14.dp, top = 10.dp,
                    bottom = com.aethergui.app.ui.LocalNavClearance.current + 10.dp,
                ),
                modifier = Modifier
                    .testTag("logs-scroll")
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .softAppear(delayMillis = 120, rise = 10.dp)
                    .clip(RoundedCornerShape(32.dp))
                    // Solid single fill (the translucent 0.55 fill let the
                    // page tone bleed through as a second inner layer).
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .premiumEdge(RoundedCornerShape(32.dp)),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(
                    count = visible.size,
                    // Index identity is stable for append/clear/filter; placement
                    // springs instead of rows teleporting when lines arrive.
                    key = { it },
                    contentType = { "log" },
                ) { index ->
                    // Raw core lines are LTR: keep "[+]" at the left edge.
                    androidx.compose.runtime.CompositionLocalProvider(
                        androidx.compose.ui.platform.LocalLayoutDirection provides
                            androidx.compose.ui.unit.LayoutDirection.Ltr,
                    ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            Modifier
                                .padding(top = 6.dp)
                                .width(7.dp)
                                .height(7.dp)
                                .clip(CircleShape)
                                .background(logColor(visible[index])),
                        )
                        Text(
                            text = visible[index],
                            style = AetherTextStyles.dataSmall,
                            color = logColor(visible[index]),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    }
                }
            }
        }
    }
}

/** AetherST's level coloring: errors read instantly red, warnings amber,
 * happy events primary, everything else stays muted. */

@Composable
private fun logColor(line: String): androidx.compose.ui.graphics.Color {
    val l = line.lowercase()
    return when {
        l.startsWith("[-]") || l.contains("error", true) ||
            l.contains("fatal", true) || l.contains("panic", true) -> MaterialTheme.colorScheme.error
        l.contains("warn", true) || l.contains("rejected", true) || l.contains("retry", true) ->
            MaterialTheme.colorScheme.tertiary
        l.contains("selected", true) || l.contains("ready", true) ||
            l.contains("exposing socks5", true) || l.contains("tunnel", true) && l.contains("up", true) ->
            MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}
