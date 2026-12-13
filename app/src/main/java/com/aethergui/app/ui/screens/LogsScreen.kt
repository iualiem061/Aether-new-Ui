package com.aethergui.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.R
import com.aethergui.app.core.AetherProcess
import com.aethergui.app.core.CrashGuard
import com.aethergui.app.ui.components.EmptyState
import com.aethergui.app.ui.components.SectionEyebrow
import com.aethergui.app.ui.theme.AetherTextStyles

enum class LogFilter { ALL, ISSUES }

/**
 * Logs tab: bounded ring buffer of core output, level filter chips, follow
 * switch, copy/share/clear. Lines render in mono with mixed Latin/Persian.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LogsScreen() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val logVersion by AetherProcess.logVersion.collectAsStateWithLifecycle()
    val lines = remember(logVersion) { AetherProcess.logSnapshot() }
    var filter by remember { mutableStateOf(LogFilter.ALL) }
    var follow by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()
    var crashReport by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { crashReport = runCatching { CrashGuard.lastReport(context) }.getOrNull() }

    val visible = when (filter) {
        LogFilter.ALL -> lines
        LogFilter.ISSUES -> lines.filter {
            it.contains("[-]", ignoreCase = false) || it.contains("error", true) ||
                it.contains("warn", true) || it.contains("fail", true)
        }
    }

    LaunchedEffect(logVersion, follow) {
        if (follow && visible.isNotEmpty()) {
            listState.animateScrollToItem(visible.size - 1)
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.logs_title), style = MaterialTheme.typography.headlineSmall) },
            actions = {
                IconButton(onClick = {
                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(visible.joinToString("\n")))
                }) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.copy_logs))
                }
                IconButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND)
                        .putExtra(Intent.EXTRA_TEXT, visible.joinToString("\n"))
                        .setType("text/plain")
                    context.startActivity(Intent.createChooser(send, null))
                }) {
                    Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.share_logs))
                }
                IconButton(onClick = { AetherProcess.clearLog() }) {
                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.clear_logs))
                }
            },
        )

        // Crash banner: the newest force-close reason, always on top so a
        // "the app threw me out" report can be read straight off the phone.
        crashReport?.let { report ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(14.dp),
            ) {
                SectionEyebrow(stringResource(R.string.crash_report_title))
                Text(
                    text = stringResource(R.string.crash_report_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = report.lineSequence().take(26).joinToString("\n"),
                    style = AetherTextStyles.dataSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    maxLines = 12,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(onClick = {
                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(report))
                    }) { Text(stringResource(R.string.crash_copy)) }
                    TextButton(onClick = {
                        runCatching { CrashGuard.clear(context) }
                        crashReport = null
                    }) { Text(stringResource(R.string.crash_clear)) }
                }
            }
        }

        // Filter chips scroll sideways (M3 pattern) so they never push the
        // follow toggle off-screen on narrow devices; the toggle row keeps the
        // label weighted, so the switch itself is always fully visible.
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = filter == LogFilter.ALL,
                onClick = { filter = LogFilter.ALL },
                label = { Text(stringResource(R.string.tab_logs)) },
            )
            FilterChip(
                selected = filter == LogFilter.ISSUES,
                onClick = { filter = LogFilter.ISSUES },
                label = { Text(stringResource(R.string.status_error)) },
            )
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.autoscroll),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = follow, onCheckedChange = { follow = it })
        }

        if (visible.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.logs_title),
                body = stringResource(R.string.empty_logs),
                modifier = Modifier.weight(1f),
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                items(visible.size) { index ->
                    Text(
                        text = visible[index],
                        style = AetherTextStyles.dataSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .padding(vertical = 2.dp, horizontal = 6.dp),
                    )
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}
