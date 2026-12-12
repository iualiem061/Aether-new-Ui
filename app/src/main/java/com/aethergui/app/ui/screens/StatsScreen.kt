package com.aethergui.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.R
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.ui.components.StatTile
import com.aethergui.app.ui.components.SpeedChart
import com.aethergui.app.ui.components.SectionEyebrow
import com.aethergui.app.ui.motion.DigitRoll
import com.aethergui.app.ui.theme.AetherTextStyles
import com.aethergui.app.util.Format
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Traffic tab: live readout, chart, daily history and per-app breakdown. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StatsScreen(snackbar: SnackbarHostState) {
    val state by ConnectionManager.state.collectAsStateWithLifecycle()
    val speeds by ConnectionManager.stats.speeds.collectAsStateWithLifecycle()
    val session by ConnectionManager.stats.session.collectAsStateWithLifecycle()
    val days by ConnectionManager.stats.days.collectAsStateWithLifecycle()
    val apps by ConnectionManager.stats.apps.collectAsStateWithLifecycle()
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    var confirmReset by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        TopAppBar(
            title = { Text(stringResource(R.string.stats_title), style = MaterialTheme.typography.headlineSmall) },
        )

        // Hero: current download speed as a rolling numeral.
        Column(Modifier.padding(horizontal = 16.dp)) {
            val last = speeds.lastOrNull()
            DigitRoll(
                text = Format.speed(last?.rxPerSec ?: 0.0),
                style = AetherTextStyles.numeralMedium,
                contentDescription = Format.speed(last?.rxPerSec ?: 0.0),
            )
            Text(
                text = stringResource(R.string.speed_down_value, Format.speed(last?.txPerSec ?: 0.0)) +
                    " · " + stringResource(R.string.up_speed),
                style = AetherTextStyles.dataMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        SpeedChart(
            samples = speeds,
            modifier = Modifier.padding(16.dp),
            description = if (speeds.isEmpty()) "" else {
                val s = speeds.last()
                stringResource(R.string.down_speed) + " " + Format.speed(s.rxPerSec) + ", " +
                    stringResource(R.string.up_speed) + " " + Format.speed(s.txPerSec)
            },
        )

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatTile(
                value = Format.bytes(session.rx),
                label = stringResource(R.string.total_down),
                emphasized = true,
                modifier = Modifier.weight(1f),
            )
            StatTile(
                value = Format.bytes(session.tx),
                label = stringResource(R.string.total_up),
                modifier = Modifier.weight(1f),
            )
        }

        SectionEyebrow(
            stringResource(R.string.stats_week),
            Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
        )
        DayBars(days = days, modifier = Modifier.padding(horizontal = 16.dp))

        SectionEyebrow(
            stringResource(R.string.per_app_title),
            Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
        )
        Text(
            text = stringResource(R.string.per_app_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        if (apps.isEmpty()) {
            Text(
                text = stringResource(R.string.per_app_none),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        } else {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                apps.take(12).forEach { usage ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(usage.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(
                            Format.bytes(usage.rx) + " / " + Format.bytes(usage.tx),
                            style = AetherTextStyles.dataSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        TextButton(
            onClick = { confirmReset = true },
            modifier = Modifier.padding(16.dp),
        ) {
            Text(stringResource(R.string.reset_stats), color = MaterialTheme.colorScheme.error)
        }
        if (state == ConnectionState.DISCONNECTED && speeds.isEmpty()) {
            Text(
                text = stringResource(R.string.no_stats),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(stringResource(R.string.reset_stats)) },
            text = { Text(stringResource(R.string.delete_confirm, stringResource(R.string.stats_week))) },
            confirmButton = {
                TextButton(onClick = {
                    ConnectionManager.stats.resetHistory()
                    confirmReset = false
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

/** Simple daily bar chart over the stored history (up to the last 7 days). */
@Composable
private fun DayBars(days: List<com.aethergui.app.core.DayUsage>, modifier: Modifier = Modifier) {
    if (days.isEmpty()) {
        Text(
            text = stringResource(R.string.per_app_none),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier,
        )
        return
    }
    val last7 = days.take(7).reversed()
    val maxVal = last7.maxOf { it.rx + it.tx }.coerceAtLeast(1L)
    val barColor = MaterialTheme.colorScheme.primary
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(140.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        val gap = 10.dp.toPx()
        val barW = (size.width - gap * (last7.size + 1)) / last7.size
        last7.forEachIndexed { i, day ->
            val h = ((day.rx + day.tx).toFloat() / maxVal) * (size.height * 0.8f)
            val x = gap + i * (barW + gap)
            drawRoundRect(
                color = barColor,
                topLeft = androidx.compose.ui.geometry.Offset(x, size.height - h - 4.dp.toPx()),
                size = androidx.compose.ui.geometry.Size(barW, h.coerceAtLeast(4.dp.toPx())),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()),
            )
        }
    }
    Row(modifier = modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            text = last7.firstOrNull()?.day ?: "",
            style = AetherTextStyles.dataSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = last7.lastOrNull()?.day ?: "",
            style = AetherTextStyles.dataSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
