package com.aethergui.app.ui.screens

import com.aethergui.app.ui.components.premiumSheenOnce

import com.aethergui.app.ui.components.premiumEdge

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.aethergui.app.R
import com.aethergui.app.core.BugReportCollector
import com.aethergui.app.core.CrashGuard
import com.aethergui.app.ui.components.AetherSwitch
import com.aethergui.app.ui.components.FloatingTitleBar
import com.aethergui.app.ui.motion.SoftIconButton
import com.aethergui.app.ui.motion.softAppear
import com.aethergui.app.ui.theme.AetherTextStyles

/**
 * Every user-visible string of the bug-report screen. Injected for
 * previewability; production resolves them from resources (FA/EN/AR,
 * exactly one language) via [rememberBugReportStrings].
 */
data class BugReportStrings(
    val title: String,
    val subtitle: String,
    val backContentDescription: String,
    val redactLabel: String,
    val redactHint: String,
    val redactOffWarning: String,
    val copy: String,
    val share: String,
)


/** Production strings for the bug report, from resources (one language). */
@Composable
fun rememberBugReportStrings(): BugReportStrings = BugReportStrings(
    title = stringResource(R.string.bug_report_title),
    subtitle = stringResource(R.string.bug_report_subtitle),
    backContentDescription = stringResource(R.string.back),
    redactLabel = stringResource(R.string.bug_report_redact_label),
    redactHint = stringResource(R.string.bug_report_redact_hint),
    redactOffWarning = stringResource(R.string.bug_report_redact_off_warning),
    copy = stringResource(R.string.bug_report_copy),
    share = stringResource(R.string.bug_report_share),
)

/**
 * Sanitized bug report (priority 5).
 *
 * Redaction defaults ON here, per report, independent of the
 * log-screen `redactLogs` switch (which defaults off and only folds
 * IPs/hosts). The preview shows exactly what copy/share will send,
 * so nothing leaves the phone unseen. Turning redaction off is an
 * explicit choice and the warning stays on screen while it is off.
 */
@Composable
fun BugReportScreen(
    strings: BugReportStrings,
    onBack: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var redact by rememberSaveable { mutableStateOf(true) }
    val report = remember(redact) {
        BugReportCollector.collect(context, redact = redact)
    }

    Column(Modifier.fillMaxSize()) {
        FloatingTitleBar(
            title = strings.title,
            leading = {
                if (onBack != null) {
                    SoftIconButton(
                        onClick = onBack,
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = strings.backContentDescription,
                    )
                }
            },
        )
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = strings.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.softAppear(rise = 8.dp),
            )

            Surface(
                shape = RoundedCornerShape(32.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
                    .premiumEdge(RoundedCornerShape(32.dp))
                    .premiumSheenOnce(RoundedCornerShape(32.dp))
                    .softAppear(delayMillis = 30, rise = 8.dp),
            ) {
                Row(
                    Modifier
                        .heightIn(min = 64.dp)
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = strings.redactLabel,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = strings.redactHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    AetherSwitch(checked = redact, onCheckedChange = { redact = it })
                }
            }

            if (!redact) {
                Text(
                    text = strings.redactOffWarning,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.softAppear(rise = 6.dp),
                )
            }

            // Preview = payload. Raw report lines are LTR; keep them
            // left-aligned even in Persian/Arabic layouts.
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalLayoutDirection provides
                    androidx.compose.ui.unit.LayoutDirection.Ltr,
            ) {
                BoxPreview(report)
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = { clipboard.setText(AnnotatedString(report)) },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(strings.copy)
                }
                OutlinedButton(
                    onClick = {
                        val send = Intent(Intent.ACTION_SEND)
                            .putExtra(Intent.EXTRA_TEXT, report)
                            .setType("text/plain")
                        // Guarded like Logs share: some OEM skins strip
                        // the chooser.
                        runCatching {
                            context.startActivity(Intent.createChooser(send, null))
                        }.onFailure {
                            runCatching { CrashGuard.record("share-bug-report", it) }
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(strings.share)
                }
            }
            Spacer(
                Modifier.height(
                    com.aethergui.app.ui.LocalNavClearance.current + 16.dp,
                ),
            )
        }
    }
}

@Composable
private fun BoxPreview(report: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = 420.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(
                MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.55f),
            )
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .softAppear(delayMillis = 60, rise = 8.dp),
    ) {
        Text(
            text = report,
            style = AetherTextStyles.dataSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
