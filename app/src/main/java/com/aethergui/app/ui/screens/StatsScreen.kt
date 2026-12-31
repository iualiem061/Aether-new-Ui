package com.aethergui.app.ui.screens

import com.aethergui.app.ui.components.premiumSheenOnce

import com.aethergui.app.ui.components.premiumEdge

import androidx.compose.animation.AnimatedVisibility
import com.aethergui.app.ui.motion.softPressed
import com.aethergui.app.ui.motion.softPopOnChange
import com.aethergui.app.ui.motion.softListItem
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.motion.rememberAnimatedFloatState
import com.aethergui.app.ui.motion.motionSpec
import com.aethergui.app.ui.components.AetherAlertDialog
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.R
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.DayUsage
import com.aethergui.app.core.HealthLog
import com.aethergui.app.core.SessionUsage
import com.aethergui.app.ui.components.FloatingTitleBar
import com.aethergui.app.ui.components.SectionEyebrow
import com.aethergui.app.ui.motion.softAppear
import com.aethergui.app.ui.components.SpeedChart
import com.aethergui.app.ui.components.StatTile
import com.aethergui.app.ui.components.StatusBadge
import com.aethergui.app.ui.motion.DigitRoll
import com.aethergui.app.ui.motion.rememberBreathing
import com.aethergui.app.ui.theme.AetherTextStyles
import com.aethergui.app.util.Format
import java.time.LocalDate

/**
 * Speed tab, rebuilt around one clear story per block:
 *  1. Live hero - the two current speeds, big and rolling.
 *  2. Live chart - smoothed dual series with the peak scale caption.
 *  3. Session grid - totals, peak and average, all from real byte counters.
 *  4. Daily history - stacked rx/tx bars with weekday labels.
 *  5. Per-app traffic - share bars, sorted, top 12.
 * All values come from the corrected hev counters (rx at [3], tx at [1]).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StatsScreen(snackbar: SnackbarHostState) {
    val state by ConnectionManager.state.collectAsStateWithLifecycle()
    val speeds by ConnectionManager.stats.speeds.collectAsStateWithLifecycle()
    val session by ConnectionManager.stats.session.collectAsStateWithLifecycle()
    val days by ConnectionManager.stats.days.collectAsStateWithLifecycle()
    val apps by ConnectionManager.stats.apps.collectAsStateWithLifecycle()
    var confirmReset by remember { mutableStateOf(false) }

    val connected = state == ConnectionState.CONNECTED
    val last = speeds.lastOrNull()
    val elapsedSec = if (connected && session.startedAt > 0) {
        ((android.os.SystemClock.elapsedRealtime() - session.startedAt) / 1000).coerceAtLeast(0)
    } else 0L
    val avgDown = if (elapsedSec > 0) session.rx.toDouble() / elapsedSec else 0.0

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        FloatingTitleBar(title = stringResource(R.string.stats_title))

        // 1. Live hero ---------------------------------------------------------------
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .softAppear(rise = 10.dp),
        ) {
            Row(
                Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.down_speed),
                        style = AetherTextStyles.eyebrow,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    DigitRoll(
                        text = Format.speed(last?.rxPerSec ?: 0.0),
                        style = AetherTextStyles.numeralMedium,
                        contentDescription = Format.speed(last?.rxPerSec ?: 0.0),
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.up_speed),
                        style = AetherTextStyles.eyebrow,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                    DigitRoll(
                        text = Format.speed(last?.txPerSec ?: 0.0),
                        style = AetherTextStyles.numeralSmall,
                        contentDescription = Format.speed(last?.txPerSec ?: 0.0),
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                LiveDot(connected)
            }
        }

        // 2. Live chart ---------------------------------------------------------------
        SpeedChart(
            samples = speeds,
            modifier = Modifier.padding(top = 16.dp, start = 16.dp, end = 16.dp).softAppear(delayMillis = 60, rise = 10.dp),
            description = if (speeds.isEmpty()) "" else {
                val s = speeds.last()
                stringResource(R.string.down_speed) + " " + Format.speed(s.rxPerSec) + ", " +
                    stringResource(R.string.up_speed) + " " + Format.speed(s.txPerSec)
            },
        )
        if (!connected && speeds.isEmpty()) {
            Text(
                text = stringResource(R.string.no_stats),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        // 3. Session grid -------------------------------------------------------------
        SectionEyebrow(
            stringResource(R.string.stats_session),
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile(
                    value = Format.speed(session.peakRx),
                    label = stringResource(R.string.peak_down),
                    modifier = Modifier.weight(1f),
                    appearDelayMillis = 90,
                )
                StatTile(
                    value = Format.speed(avgDown),
                    label = stringResource(R.string.avg_down),
                    modifier = Modifier.weight(1f),
                    appearDelayMillis = 130,
                )
            }
            if (connected) {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.session_time),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            DigitRoll(
                                text = Format.duration(elapsedSec * 1000),
                                style = AetherTextStyles.numeralSmall,
                                contentDescription = Format.duration(elapsedSec * 1000),
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                        StatusBadge(
                            text = stringResource(R.string.stats_live),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        // 3.5 Connection health (v1.1.0) ---------------------------------------------
        SectionEyebrow(
            stringResource(R.string.health_card_title),
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
        ConnectionHealthCard(Modifier.padding(horizontal = 16.dp))

        // 4. Daily history --------------------------------------------------------------
        SectionEyebrow(
            stringResource(R.string.stats_week),
            Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
        )
        WeeklyBars(days = days, modifier = Modifier.padding(horizontal = 16.dp))

        // 5. Per-app traffic -------------------------------------------------------------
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
            val topTotal = (apps.first().rx + apps.first().tx).coerceAtLeast(1)
            Column(
                Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                apps.take(12).forEachIndexed { appIndex, usage ->
                    val total = usage.rx + usage.tx
                    Column(Modifier.softListItem(appIndex, stepMillis = 32)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                usage.label,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                Format.bytes(usage.rx) + " / " + Format.bytes(usage.tx),
                                style = AetherTextStyles.dataSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        ShareBar(
                            fraction = total.toFloat() / topTotal,
                            downFraction = usage.rx.toFloat() / total.coerceAtLeast(1),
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
    }

    if (confirmReset) {
        AetherAlertDialog(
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

/**
 * v1.1.0: the connection health card. Everything it draws comes from the
 * HealthLog journal - real session boundaries and real aggregated TCP
 * pings, nothing inferred. The timeline is one hour per cell (24 or 168
 * cells), coloured by the honest uptime fraction of that hour; the spark
 * line is the hourly mean ping. Segmented 24 hours / 7 days control on top,
 * numbers under, LTR grid like every other chart in the app.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConnectionHealthCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val state by ConnectionManager.state.collectAsStateWithLifecycle()
    var window by rememberSaveable { mutableStateOf(24) }
    var snap by remember { mutableStateOf<HealthLog.HealthSnapshot?>(null) }
    // Refresh on open, on window change, and whenever the connection state
    // moves (a fresh connect/disconnect is exactly when the journal grew).
    LaunchedEffect(window, state) {
        snap = runCatching { HealthLog.snapshot(context, window) }.getOrNull()
    }
    val scheme = MaterialTheme.colorScheme
    val extended = com.aethergui.app.ui.theme.Aether.extended

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = scheme.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .premiumEdge(MaterialTheme.shapes.extraLarge)
            .premiumSheenOnce(MaterialTheme.shapes.extraLarge, key = window)
            .softAppear(delayMillis = 100, rise = 10.dp),
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
            // Header + the 24h/7d segmented control.
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.health_uptime) +
                        " " + pct(snap?.uptimeFraction),
                    style = AetherTextStyles.dataSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                SingleChoiceSegmentedButtonRow {
                    val segInteraction0 = androidx.compose.runtime.remember {
                        androidx.compose.foundation.interaction.MutableInteractionSource()
                    }
                    SegmentedButton(
                        selected = window == 24,
                        interactionSource = segInteraction0,
                        modifier = Modifier
                            .softPressed(segInteraction0, pressedScale = 0.96f)
                            .softPopOnChange(key = window == 24, scale = 1.04f),
                        onClick = { window = 24 },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    ) {
                        Text(stringResource(R.string.health_window_24h), maxLines = 1)
                    }
                    val segInteraction1 = androidx.compose.runtime.remember {
                        androidx.compose.foundation.interaction.MutableInteractionSource()
                    }
                    SegmentedButton(
                        selected = window == 168,
                        interactionSource = segInteraction1,
                        modifier = Modifier
                            .softPressed(segInteraction1, pressedScale = 0.96f)
                            .softPopOnChange(key = window == 168, scale = 1.04f),
                        onClick = { window = 168 },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    ) {
                        Text(stringResource(R.string.health_window_7d), maxLines = 1)
                    }
                }
            }

            val data = snap
            if (data == null || !data.hasData) {
                Text(
                    text = stringResource(R.string.health_no_data),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp),
                )
                return@Column
            }

            // The hourly timeline. Data grid: LTR like every chart, newest on
            // the right; each cell says its own truth by colour.
            val desc = stringResource(R.string.health_timeline_desc)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                        .softAppear(rise = 6.dp)
                        .semantics { contentDescription = desc },
                ) {
                    val count = data.slots.size
                    val gap = 2.dp.toPx()
                    val cellW = (size.width - gap * (count - 1)) / count
                    val radius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    val empty = scheme.surfaceContainerHighest.copy(alpha = 0.5f)
                    data.slots.forEachIndexed { i, slot ->
                        val color = when {
                            !slot.hadSession -> empty
                            slot.uptime >= 0.95f -> extended.positive
                            slot.uptime >= 0.5f -> extended.highlight
                            else -> scheme.error
                        }
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(i * (cellW + gap), 0f),
                            size = Size(cellW, size.height),
                            cornerRadius = radius,
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Metrics row: drops in the window + the mean ping.
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile(
                    value = data.drops.toString(),
                    label = stringResource(R.string.health_drops),
                    modifier = Modifier.weight(1f),
                    appearDelayMillis = 40,
                )
                StatTile(
                    value = data.avgPing?.let { "$it ms" } ?: "-",
                    label = stringResource(R.string.health_avg_ping),
                    modifier = Modifier.weight(1f),
                    appearDelayMillis = 80,
                )
            }

            // The hourly mean-ping spark line, drawn only where data exists.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                        .padding(top = 6.dp),
                ) {
                    val points = data.slots.mapIndexedNotNull { i, slot ->
                        slot.ping?.let { ping ->
                            Offset(
                                x = size.width * i / (data.slots.size - 1).coerceAtLeast(1),
                                y = size.height * (1f - (ping.toFloat() / 800f).coerceIn(0f, 1f)),
                            )
                        }
                    }
                    if (points.size < 2) return@Canvas
                    for (i in 0 until points.size - 1) {
                        drawLine(
                            color = scheme.primary,
                            start = points[i],
                            end = points[i + 1],
                            strokeWidth = 2.dp.toPx(),
                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                        )
                    }
                }
            }
        }
    }
}

/** 63 -> "63%"; null -> "-" (locale-stable digits for the LTR mono line). */
private fun pct(fraction: Float?): String =
    if (fraction == null) "-" else "${Math.round(fraction * 100)}%"

/** Breathing live indicator; a plain quiet dot when the tunnel is off. */
@Composable
private fun LiveDot(connected: Boolean) {
    val breath = rememberBreathing()
    val color = if (connected) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.outlineVariant
    Box(Modifier.size(14.dp)) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(
                    color.copy(alpha = if (connected) 0.25f + 0.35f * breath else 0.5f),
                ),
        )
        Box(
            Modifier
                .align(Alignment.Center)
                .size(7.dp)
                .clip(CircleShape)
                .background(color),
        )
    }
}

/**
 * Seven-day history: stacked rx (primary, bottom) + tx (tertiary, top) bars,
 * short weekday labels under each day, the current day highlighted with a
 * container ring. RTL layouts read the same because canvas drawing is raw.
 */
@Composable
private fun WeeklyBars(days: List<DayUsage>, modifier: Modifier = Modifier) {
    if (days.isEmpty()) {
        Text(
            text = stringResource(R.string.per_app_none),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier,
        )
        return
    }
    val todayKey = LocalDate.now().toString()
    val last7 = days.take(7).reversed()
    val maxVal = last7.maxOf { it.rx + it.tx }.coerceAtLeast(1L)
    val barColor = MaterialTheme.colorScheme.primary
    val txColor = MaterialTheme.colorScheme.tertiary
    val track = MaterialTheme.colorScheme.surfaceContainerLow

    val reducedBars = rememberReducedMotion()
    val grow = androidx.compose.runtime.remember {
        androidx.compose.animation.core.Animatable(if (reducedBars) 1f else 0f)
    }
    androidx.compose.runtime.LaunchedEffect(maxVal) {
        if (!reducedBars) {
            grow.snapTo(0f)
            grow.animateTo(
                1f,
                androidx.compose.animation.core.tween(
                    520,
                    easing = androidx.compose.animation.core.FastOutSlowInEasing,
                ),
            )
        }
    }
    Column(modifier = modifier.fillMaxWidth().softAppear(delayMillis = 80, rise = 10.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(track),
        ) {
            val gap = 10.dp.toPx()
            val barW = (size.width - gap * (last7.size + 1)) / last7.size.coerceAtLeast(1)
            last7.forEachIndexed { i, day ->
                val total = day.rx + day.tx
                val x = gap + i * (barW + gap)
                val isToday = day.day == todayKey
                if (total <= 0) {
                    // Quiet placeholder tick for days with no traffic.
                    drawRoundRect(
                        color = barColor.copy(alpha = 0.10f),
                        topLeft = androidx.compose.ui.geometry.Offset(x, size.height - 6.dp.toPx()),
                        size = androidx.compose.ui.geometry.Size(barW, 2.dp.toPx()),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
                    )
                    return@forEachIndexed
                }
                val h = (total.toFloat() / maxVal) * (size.height * 0.8f) * grow.value
                val rxH = h * (day.rx.toFloat() / total)
                val txH = h - rxH
                val corner = androidx.compose.ui.geometry.CornerRadius(5.dp.toPx())
                // rx at the bottom, tx stacked on top.
                drawRoundRect(
                    color = barColor.copy(alpha = if (isToday) 1f else 0.7f),
                    topLeft = androidx.compose.ui.geometry.Offset(x, size.height - rxH - 4.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size(barW, rxH.coerceAtLeast(4.dp.toPx())),
                    cornerRadius = corner,
                )
                if (txH > 1f) {
                    drawRoundRect(
                        color = txColor.copy(alpha = if (isToday) 0.9f else 0.6f),
                        topLeft = androidx.compose.ui.geometry.Offset(x, size.height - rxH - txH - 4.dp.toPx()),
                        size = androidx.compose.ui.geometry.Size(barW, txH),
                        cornerRadius = corner,
                    )
                }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val appLocale = LocalConfiguration.current.locales[0]
            last7.forEach { day ->
                val label = runCatching {
                    LocalDate.parse(day.day).dayOfWeek.getDisplayName(
                        java.time.format.TextStyle.NARROW, appLocale,
                    )
                }.getOrNull() ?: day.day.takeLast(2)
                Text(
                    text = label,
                    style = AetherTextStyles.dataSmall,
                    color = if (day.day == todayKey) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Share bar for per-app rows: one track, two-tone fill (down/up of that app). */
@Composable
private fun ShareBar(fraction: Float, downFraction: Float) {
    val down = MaterialTheme.colorScheme.primary
    val up = MaterialTheme.colorScheme.tertiary
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val animate by animateFloatAsState(
        fraction,
        motionSpec(rememberReducedMotion(), stiffness = 420f),
        label = "shareBar",
    )
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp)),
    ) {
        drawRoundRect(
            color = track,
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),
        )
        val w = size.width * animate.coerceIn(0f, 1f)
        if (w > 0f) {
            val downW = w * downFraction.coerceIn(0f, 1f)
            drawRoundRect(
                color = down,
                size = androidx.compose.ui.geometry.Size(downW, size.height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),
            )
            if (w - downW > 1f) {
                drawRoundRect(
                    color = up,
                    topLeft = androidx.compose.ui.geometry.Offset(downW, 0f),
                    size = androidx.compose.ui.geometry.Size(w - downW, size.height),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),
                )
            }
        }
    }
}
