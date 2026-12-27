package com.aethergui.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.Countries
import com.aethergui.app.core.Profile
import com.aethergui.app.core.SpeedSample
import com.aethergui.app.core.TrafficMode
import com.aethergui.app.core.methodLabel
import com.aethergui.app.ui.components.MethodAvatar
import com.aethergui.app.util.Format
import kotlin.math.log10

/**
 * Approved creative Home (2026-12-27 board), real inventory elements only.
 * Anti-regression rules from the user: no compressed cards/text (every card
 * has a min height, Persian labels wrap instead of truncating), no heavy
 * blur or infinite animations (static Canvas shapes, remembered data), and
 * the nav selection is derived from the real tab state in AppRoot.
 */
object HomeTokens {
    val Accent = Color(0xFF0B6BFF)
    val Mint = Color(0xFF22C55E)
    val Danger = Color(0xFFE5484D)
}

private fun ink(dark: Boolean) = if (dark) Color(0xFFF5F7FA) else Color(0xFF0B0D10)
private fun muted(dark: Boolean) = if (dark) Color(0xFF9AA3AF) else Color(0xFF5B6472)
private fun cardBg(dark: Boolean) = if (dark) Color(0xFF101318) else Color.White
private fun hairline(dark: Boolean) = if (dark) Color(0xFF262B34) else Color(0xFFE4E9F1)

@Composable
fun HomeCheckpointHeader(dark: Boolean, versionLabel: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "AETHER",
            color = ink(dark),
            fontSize = 21.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.5.sp,
        )
        Spacer(Modifier.weight(1f))
        Box(
            Modifier.clip(RoundedCornerShape(50))
                .background(HomeTokens.Accent.copy(alpha = if (dark) 0.20f else 0.10f))
                .border(1.dp, HomeTokens.Accent.copy(alpha = 0.35f), RoundedCornerShape(50))
                .padding(horizontal = 11.dp, vertical = 6.dp),
        ) {
            Text(
                versionLabel,
                color = if (dark) Color(0xFF8FC1FF) else HomeTokens.Accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                softWrap = true,
            )
        }
    }
}

/**
 * Blob hero after the approved board: asymmetric blob whose bottom edge
 * sweeps up on the visual left, equalizer bars inside on the left, the
 * diagnosis pill overlapping the bottom-left edge and the power circle
 * overlapping the bottom-right edge. Static Canvas only, no blur.
 */
@Composable
fun HomeHeroCard(
    state: ConnectionState,
    phaseText: String,
    dark: Boolean,
    onToggle: () -> Unit,
    onOpenAdvisor: () -> Unit,
) {
    val connected = state == ConnectionState.CONNECTED
    val connecting = state == ConnectionState.CONNECTING || state == ConnectionState.DISCONNECTING
    // Asymmetric blob: generous top corners, full right side, and a concave
    // sweep that lifts the bottom-left corner (the board's signature cut).
    val blob = remember {
        GenericShape { size, _ ->
            val w = size.width
            val h = size.height
            moveTo(w * 0.16f, 0f)
            lineTo(w * 0.88f, 0f)
            quadraticTo(w, 0f, w, h * 0.16f)
            lineTo(w, h * 0.86f)
            quadraticTo(w, h, w * 0.86f, h)
            cubicTo(w * 0.55f, h, w * 0.20f, h * 0.97f, 0f, h * 0.84f)
            lineTo(0f, h * 0.22f)
            quadraticTo(0f, 0f, w * 0.16f, 0f)
            close()
        }
    }
    val gradient = remember(dark) {
        if (dark) {
            Brush.linearGradient(
                listOf(Color(0xFF10263F), Color(0xFF071222), Color(0xFF04070C)),
            )
        } else {
            Brush.linearGradient(
                listOf(Color(0xFFE3F1FF), Color(0xFF9CCBFF), Color(0xFF2F7FFF)),
            )
        }
    }
    val title = when (state) {
        ConnectionState.CONNECTED -> "متصل"
        ConnectionState.CONNECTING -> "در حال اتصال"
        ConnectionState.DISCONNECTING -> "در حال قطع"
        ConnectionState.ERROR -> "اتصال ناموفق بود"
        else -> "خاموش"
    }
    val hint = when {
        phaseText.isNotBlank() -> phaseText
        connected -> "تونل برقرار شد"
        connecting -> "در حال برقراری تونل…"
        else -> "بکش یا لمس کن تا وصل شه"
    }
    Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
        Box(
            Modifier.fillMaxWidth().heightIn(min = 248.dp)
                .clip(blob).background(gradient)
                .border(1.dp, if (dark) Color(0xFF1D3554) else Color(0xFFB9D9FF), blob),
        ) {
            Column(
                Modifier.widthIn(max = 232.dp)
                    .padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 84.dp),
            ) {
                Box(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(
                            when {
                                connected -> HomeTokens.Mint
                                dark -> Color.White.copy(alpha = 0.14f)
                                else -> Color.White.copy(alpha = 0.80f)
                            },
                        )
                        .padding(horizontal = 11.dp, vertical = 5.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(7.dp).clip(CircleShape)
                                .background(
                                    when {
                                        connected -> Color.White
                                        dark -> Color(0xFF9AA3AF)
                                        else -> Color(0xFF5B6472)
                                    },
                                ),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            title,
                            color = when {
                                connected -> Color.White
                                dark -> Color.White
                                else -> Color(0xFF0B2A4A)
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            softWrap = true,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "تونل",
                    color = if (dark) Color(0xFFB9C9DE) else Color(0xFF173A5E),
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    softWrap = true,
                )
                Text(
                    title,
                    color = if (dark) Color.White else Color(0xFF07182B),
                    fontSize = 44.sp,
                    lineHeight = 52.sp,
                    fontWeight = FontWeight.ExtraBold,
                    softWrap = true,
                )
                Text(
                    hint,
                    color = if (dark) Color(0xFFB9C9DE) else Color(0xFF173A5E),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    softWrap = true,
                )
            }
            // Equalizer inside the hero on the visual left (end in RTL),
            // above the diagnosis pill, exactly like the board.
            EqualizerBars(
                connected = connected,
                dark = dark,
                modifier = Modifier.align(Alignment.BottomEnd)
                    .padding(end = 24.dp, bottom = 56.dp)
                    .width(108.dp),
            )
        }
        // Diagnosis pill overlapping the blob's bottom-left edge.
        Box(
            Modifier.align(Alignment.BottomEnd)
                .offset(x = (-16).dp, y = 10.dp)
                .heightIn(min = 48.dp).clip(RoundedCornerShape(50))
                .background(if (dark) Color(0xFF161B22) else Color.White)
                .border(1.dp, hairline(dark), RoundedCornerShape(50))
                .clickable { onOpenAdvisor() }
                .padding(horizontal = 17.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(7.dp).clip(CircleShape)
                        .background(if (connected) HomeTokens.Mint else muted(dark)),
                )
                Spacer(Modifier.width(7.dp))
                Icon(
                    Icons.Rounded.GraphicEq, null,
                    tint = HomeTokens.Accent,
                    modifier = Modifier.size(17.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    "تشخیص اتصال",
                    color = ink(dark),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    softWrap = true,
                )
                Icon(
                    Icons.Rounded.ChevronLeft, null,
                    tint = muted(dark),
                    modifier = Modifier.size(17.dp),
                )
            }
        }
        // Large power circle exactly like the user's reference: a 92dp
        // black disc (white in dark) with a contrasting glyph, sitting on
        // a soft pale ring and overlapping the blob's bottom-right edge.
        // Tap toggles; a vertical drag past the threshold toggles once,
        // preserving the real drag-or-tap behaviour without animation cost.
        var dragTotal by remember(state) { mutableFloatStateOf(0f) }
        Box(
            Modifier.align(Alignment.BottomStart)
                .offset(x = 22.dp, y = 30.dp)
                .size(104.dp).clip(CircleShape)
                .background(if (dark) Color.White.copy(alpha = 0.10f) else Color(0xFFDCEBFF).copy(alpha = 0.65f)),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(92.dp)
                    .shadow(10.dp, CircleShape, clip = false)
                    .clip(CircleShape)
                    .background(if (dark) Color.White else Color(0xFF050607))
                    .border(2.dp, if (dark) Color(0xFFDCEBFF) else Color.White, CircleShape)
                    .pointerInput(state) {
                        detectVerticalDragGestures(
                            onDragStart = { dragTotal = 0f },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                dragTotal += dragAmount
                                if (kotlin.math.abs(dragTotal) > 56.dp.toPx()) {
                                    dragTotal = 0f
                                    onToggle()
                                }
                            },
                        )
                    }
                    .clickable { onToggle() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.PowerSettingsNew, null,
                    tint = if (dark) Color(0xFF050607) else Color.White,
                    modifier = Modifier.size(43.dp),
                )
            }
        }
    }
    // Clearance for the overlapping pill/circle so the next card never collides.
    Spacer(Modifier.height(38.dp))
}

@Composable
private fun EqualizerBars(connected: Boolean, dark: Boolean, modifier: Modifier = Modifier) {
    val heights = remember {
        listOf(0.38f, 0.62f, 0.46f, 0.88f, 0.56f, 1f, 0.72f, 0.42f, 0.80f, 0.52f, 0.66f)
    }
    Canvas(modifier.height(44.dp)) {
        val bw = 4.5.dp.toPx()
        val gap = if (heights.size > 1) {
            (size.width - bw * heights.size) / (heights.size - 1)
        } else {
            0f
        }
        heights.forEachIndexed { i, h ->
            val frac = if (connected) h else h * 0.45f
            val bh = size.height * frac
            drawRoundRect(
                color = if (dark) Color(0xFF4DA3FF) else Color(0xFF0B6BFF),
                topLeft = Offset(i * (bw + gap), size.height - bh),
                size = Size(bw, bh),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
            )
        }
    }
}

/** Capsule VPN/SOCKS segmented + the real hint line under it. */
@Composable
fun HomeModeSegmented(mode: TrafficMode, socksPort: Int, dark: Boolean, onPick: (TrafficMode) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .clip(RoundedCornerShape(50))
                .background(if (dark) Color(0xFF14171C) else Color(0xFFEEF1F5))
                .border(1.dp, hairline(dark), RoundedCornerShape(50))
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            listOf(TrafficMode.VPN to "VPN", TrafficMode.SOCKS to "SOCKS").forEach { (value, label) ->
                val selected = mode == value
                Box(
                    Modifier.weight(1f).heightIn(min = 46.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            when {
                                selected && dark -> Color.White
                                selected -> Color(0xFF0B0D10)
                                else -> Color.Transparent
                            },
                        )
                        .clickable { onPick(value) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (value == TrafficMode.VPN) {
                            Icon(
                                Icons.Rounded.Shield, null,
                                tint = if (selected) {
                                    if (dark) Color(0xFF0B0D10) else Color.White
                                } else muted(dark),
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            label,
                            color = when {
                                selected && dark -> Color(0xFF0B0D10)
                                selected -> Color.White
                                else -> muted(dark)
                            },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            if (mode == TrafficMode.VPN) {
                "تمام ترافیک دستگاه از تونل رد می‌شود"
            } else {
                "اپ‌ها باید به 127.0.0.1:$socksPort وصل شوند"
            },
            color = muted(dark),
            fontSize = 12.sp,
            lineHeight = 17.sp,
            softWrap = true,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
    }
}

/** Compact circular download/upload stats + duration/latency/method pill row. */
@Composable
fun HomeCircularStats(
    history: List<SpeedSample>,
    totalRx: Long,
    totalTx: Long,
    durationText: String,
    latencyMs: Long?,
    methodLabelText: String,
    dark: Boolean,
) {
    val last = history.lastOrNull()
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Compact true circles like the board (capped diameter, never the
        // huge ovals a full-width row produced); they shrink on 320dp.
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleStat(
                title = "دریافت", down = true,
                value = Format.speed(last?.rxPerSec ?: 0.0),
                total = Format.bytes(totalRx),
                bytesPerSec = last?.rxPerSec ?: 0.0,
                dark = dark,
                modifier = Modifier.weight(1f, fill = false).widthIn(max = 154.dp),
            )
            CircleStat(
                title = "ارسال", down = false,
                value = Format.speed(last?.txPerSec ?: 0.0),
                total = Format.bytes(totalTx),
                bytesPerSec = last?.txPerSec ?: 0.0,
                dark = dark,
                modifier = Modifier.weight(1f, fill = false).widthIn(max = 154.dp),
            )
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp)
                .clip(RoundedCornerShape(50))
                .background(cardBg(dark))
                .border(1.dp, hairline(dark), RoundedCornerShape(50))
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PillCell("مدت اتصال", durationText, Icons.Rounded.Schedule, dark, Modifier.weight(1f))
            PillDivider(dark)
            PillCell(
                "تأخیر تونل",
                latencyMs?.let { "$it ms" } ?: "— ms",
                Icons.Rounded.GraphicEq,
                dark, Modifier.weight(1f),
            )
            PillDivider(dark)
            PillCell("تونل", methodLabelText, Icons.Rounded.Shield, dark, Modifier.weight(1f))
        }
    }
}

@Composable
private fun PillCell(
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = muted(dark), modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                label, color = muted(dark), fontSize = 11.sp, lineHeight = 15.sp,
                textAlign = TextAlign.Center, softWrap = true,
            )
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(
                value, color = ink(dark), fontFamily = FontFamily.Monospace,
                fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, softWrap = true,
            )
        }
    }
}

@Composable
private fun PillDivider(dark: Boolean) {
    Box(Modifier.width(1.dp).height(34.dp).background(hairline(dark)))
}

@Composable
private fun CircleStat(
    title: String,
    down: Boolean,
    value: String,
    total: String,
    bytesPerSec: Double,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    // Log-scale bottom arc like the board: 1 KB/s..100 MB/s -> 0..1 sweep.
    val frac = remember(bytesPerSec) {
        if (bytesPerSec <= 0.0) 0.05f
        else ((log10(bytesPerSec) - 3.0) / 5.0).toFloat().coerceIn(0.05f, 1f)
    }
    val number = value.substringBefore(' ')
    val unit = value.substringAfter(' ', "")
    Box(
        modifier.aspectRatio(1f)
            .clip(CircleShape)
            .background(if (dark) Color(0xFF0C1016) else Color.White)
            .border(1.dp, hairline(dark), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize().padding(5.dp)) {
            val stroke = 4.dp.toPx()
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(stroke / 2, stroke / 2)
            // Board arc: only the bottom sweep is accent, over a faint track.
            drawArc(
                color = hairline(dark), startAngle = 25f, sweepAngle = 130f, useCenter = false,
                topLeft = topLeft, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round),
            )
            drawArc(
                color = HomeTokens.Accent,
                startAngle = 90f - 65f * frac, sweepAngle = 130f * frac, useCenter = false,
                topLeft = topLeft, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (down) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                    null, tint = HomeTokens.Accent, modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    title, color = ink(dark), fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold, softWrap = true,
                )
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        number, color = ink(dark),
                        fontSize = 27.sp, lineHeight = 31.sp, fontWeight = FontWeight.ExtraBold,
                        softWrap = true,
                    )
                    if (unit.isNotBlank()) {
                        Spacer(Modifier.width(4.dp))
                        Text(
                            unit, color = muted(dark), fontSize = 12.sp, lineHeight = 16.sp,
                            fontWeight = FontWeight.Bold, softWrap = true,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "مجموع", color = muted(dark), fontSize = 11.sp, lineHeight = 15.sp,
                    softWrap = true,
                )
                Spacer(Modifier.width(4.dp))
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        total, color = muted(dark), fontSize = 11.sp, lineHeight = 15.sp,
                        softWrap = true,
                    )
                }
            }
        }
    }
}

/**
 * Board speed-test pill bar: blue «تست سرعت» button, live down/up values and
 * a static wave along the bottom. It is wired to the REAL existing speed
 * test card below (expands it and scrolls to it) - never a fake button.
 */
@Composable
fun HomeSpeedPill(
    downText: String,
    upText: String,
    dark: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp).heightIn(min = 64.dp)
            .clip(RoundedCornerShape(50))
            .background(cardBg(dark))
            .border(1.dp, hairline(dark), RoundedCornerShape(50))
            .clickable { onClick() },
    ) {
        // Blue arc hugging the visual-left edge, like the reference.
        Canvas(Modifier.width(64.dp).height(64.dp).align(Alignment.CenterEnd)) {
            drawArc(
                color = HomeTokens.Accent,
                startAngle = 90f, sweepAngle = 180f, useCenter = false,
                topLeft = Offset(6.dp.toPx(), 6.dp.toPx()),
                size = Size(size.height - 12.dp.toPx(), size.height - 12.dp.toPx()),
                style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        // Static wave hugging the bottom edge, like the board.
        Canvas(Modifier.fillMaxWidth().height(16.dp).align(Alignment.BottomCenter)) {
            val path = Path()
            val midY = size.height * 0.55f
            val amp = size.height * 0.42f
            path.moveTo(0f, midY)
            val steps = 6
            for (i in 1..steps) {
                val x0 = size.width * (i - 1) / steps
                val x1 = size.width * i / steps
                val dir = if (i % 2 == 1) -1f else 1f
                path.cubicTo(
                    x0 + (x1 - x0) * 0.33f, midY + dir * amp,
                    x0 + (x1 - x0) * 0.66f, midY + dir * amp,
                    x1, midY,
                )
            }
            drawPath(
                path,
                color = HomeTokens.Accent.copy(alpha = if (dark) 0.65f else 0.55f),
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(50))
                    .background(HomeTokens.Accent)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Speed, null, tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "تست سرعت", color = Color.White, fontSize = 13.sp,
                        fontWeight = FontWeight.Bold, softWrap = true,
                    )
                }
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    "$downText ↓  $upText ↑",
                    color = ink(dark), fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center, softWrap = true,
                    modifier = Modifier.weight(1f).padding(bottom = 10.dp),
                )
            }
        }
    }
}

/** Stadium active-config row: method avatar, name, method · peer, check. */
@Composable
fun HomeActiveConfigPill(profile: Profile, dark: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp).heightIn(min = 72.dp)
            .clip(RoundedCornerShape(50)).background(cardBg(dark))
            .border(1.dp, hairline(dark), RoundedCornerShape(50))
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box {
            MethodAvatar(profile.method, 48.dp)
            Box(
                Modifier.align(Alignment.BottomEnd).offset(x = 3.dp, y = 3.dp)
                    .size(18.dp).clip(CircleShape)
                    .background(HomeTokens.Mint)
                    .border(2.dp, cardBg(dark), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(11.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                "کانفیگ فعال", color = muted(dark), fontSize = 11.sp, lineHeight = 15.sp, softWrap = true,
            )
            Text(
                profile.name, color = ink(dark), fontSize = 15.sp, lineHeight = 20.sp,
                fontWeight = FontWeight.Bold, softWrap = true,
            )
            val subtitle = when {
                profile.peer.isNotBlank() -> profile.methodLabel + " · " + profile.peer
                profile.name.equals(profile.methodLabel, ignoreCase = true) -> "آماده اتصال"
                else -> profile.methodLabel
            }
            Text(
                subtitle,
                color = muted(dark), fontSize = 12.sp, lineHeight = 16.sp, softWrap = true,
            )
        }
        Box(
            Modifier.size(38.dp).clip(CircleShape)
                .background(HomeTokens.Accent.copy(alpha = if (dark) 0.18f else 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.ChevronLeft, null, tint = HomeTokens.Accent, modifier = Modifier.size(21.dp))
        }
    }
}

/** Ticket exit card, connected only: perforated stub + exit facts. */
@Composable
fun HomeExitTicket(
    ip: String,
    countryLabel: String,
    warpOn: Boolean,
    colo: String,
    leakLabel: String,
    dark: Boolean,
    onCopyIp: (String) -> Unit,
) {
    // Ticket silhouette: rounded card with semicircular notches where the
    // perforated stub (visual left) meets the body, like the board.
    val density = LocalDensity.current
    val shape = remember(density) {
        GenericShape { size, _ ->
            val w = size.width
            val h = size.height
            val r = with(density) { 24.dp.toPx() }
            // Stub is fixed-width on the visual left: padding + signal + gap.
            val notchX = with(density) { 53.dp.toPx() }
            val notchR = with(density) { 9.dp.toPx() }
            moveTo(r, 0f)
            lineTo(notchX - notchR, 0f)
            arcTo(
                androidx.compose.ui.geometry.Rect(
                    notchX - notchR, -notchR, notchX + notchR, notchR,
                ),
                180f, -180f, false,
            )
            lineTo(w - r, 0f)
            quadraticTo(w, 0f, w, r)
            lineTo(w, h - r)
            quadraticTo(w, h, w - r, h)
            lineTo(notchX + notchR, h)
            arcTo(
                androidx.compose.ui.geometry.Rect(
                    notchX - notchR, h - notchR, notchX + notchR, h + notchR,
                ),
                0f, -180f, false,
            )
            lineTo(r, h)
            quadraticTo(0f, h, 0f, h - r)
            lineTo(0f, r)
            quadraticTo(0f, 0f, r, 0f)
            close()
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp).heightIn(min = 96.dp)
            .clip(shape).background(cardBg(dark))
            .border(1.dp, hairline(dark), shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape)
                .background(HomeTokens.Accent.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Place, null, tint = HomeTokens.Accent, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("IP خروج", color = muted(dark), fontSize = 11.sp, lineHeight = 15.sp, softWrap = true)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    ip.ifBlank { "—" }, color = ink(dark), fontFamily = FontFamily.Monospace,
                    fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold,
                    softWrap = true,
                    modifier = Modifier.clickable(enabled = ip.isNotBlank()) { onCopyIp(ip) },
                )
            }
            Text(
                countryLabel, color = ink(dark), fontSize = 13.sp, lineHeight = 17.sp,
                fontWeight = FontWeight.SemiBold, softWrap = true,
            )
            Text(
                (if (warpOn) "WARP فعال" else "WARP غیرفعال") +
                    if (colo.isNotBlank()) " · لبه Cloudflare: $colo" else "",
                color = muted(dark), fontSize = 12.sp, lineHeight = 17.sp, softWrap = true,
            )
            Text(
                "بررسی نشتی: $leakLabel",
                color = muted(dark), fontSize = 12.sp, lineHeight = 17.sp, softWrap = true,
            )
        }
        // Perforated stub edge.
        Canvas(Modifier.width(2.dp).height(72.dp)) {
            drawLine(
                color = hairline(dark),
                start = Offset(size.width / 2, 0f),
                end = Offset(size.width / 2, size.height),
                strokeWidth = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())),
            )
        }
        SignalBars()
    }
}

@Composable
private fun SignalBars() {
    Canvas(Modifier.size(width = 24.dp, height = 20.dp)) {
        val heights = listOf(0.35f, 0.55f, 0.78f, 1f)
        heights.forEachIndexed { i, h ->
            val bw = 4.dp.toPx()
            val x = i * (bw + 2.5.dp.toPx())
            drawRoundRect(
                color = HomeTokens.Mint,
                topLeft = Offset(x, size.height * (1 - h)),
                size = Size(bw, size.height * h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
            )
        }
    }
}

/**
 * Screenshot-harness nav mirroring the real island bar: selected tab is an
 * expanded solid pill (icon + label), the rest icon + small label. The real
 * bar lives in NavBar.kt and is driven by AppRoot's tab state.
 */
@Composable
fun HomeBottomNav(dark: Boolean) {
    val items = listOf(
        Triple("خانه", Icons.Rounded.Home, true),
        Triple("کانفیگ‌ها", Icons.Filled.Public, false),
        Triple("لاگ‌ها", Icons.AutoMirrored.Rounded.Article, false),
        Triple("تنظیمات", Icons.Rounded.Settings, false),
    )
    // Mirror of real nav: floating pill, selected raised large circle
    // overlapping top edge (black disc light / white disc dark).
    Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(94.dp)) {
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(66.dp)
                .clip(RoundedCornerShape(50))
                .background(if (dark) Color(0xFF14171C) else Color.White)
                .border(1.dp, hairline(dark), RoundedCornerShape(50)),
        )
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(94.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            items.forEach { (label, icon, selected) ->
                Box(
                    Modifier.weight(1f).height(94.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    if (selected) {
                        Column(
                            Modifier.padding(bottom = 7.dp).size(74.dp)
                                .clip(CircleShape)
                                .background(if (dark) Color.White else Color(0xFF0B0D10))
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                icon, null,
                                tint = if (dark) Color(0xFF0B0D10) else Color.White,
                                modifier = Modifier.size(25.dp),
                            )
                            Text(
                                label,
                                color = if (dark) Color(0xFF0B0D10) else Color.White,
                                fontSize = 11.sp, lineHeight = 14.sp,
                                fontWeight = FontWeight.Bold, softWrap = false,
                            )
                        }
                    } else {
                        Column(
                            Modifier.height(66.dp).padding(horizontal = 2.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(icon, null, tint = muted(dark), modifier = Modifier.size(22.dp))
                            Text(
                                label, color = muted(dark), fontSize = 10.sp, lineHeight = 13.sp,
                                textAlign = TextAlign.Center, softWrap = true,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Country code helper kept for the exit ticket label. */
fun homeCountryCode(ipLoc: String, profile: Profile?): String {
    val fromIp = ipLoc.trim().uppercase()
    if (fromIp.length == 2 && Countries.hasFlag(fromIp)) return fromIp
    val exit = profile?.exitLoc?.split(",")?.firstOrNull()?.trim()?.uppercase().orEmpty()
    if (exit.length == 2 && Countries.hasFlag(exit)) return exit
    return ""
}

@Composable
fun rememberHomeDark(): Boolean {
    val bg = MaterialTheme.colorScheme.background
    return (bg.red * 0.299f + bg.green * 0.587f + bg.blue * 0.114f) < 0.5f ||
        isSystemInDarkTheme() && bg == Color.Black
}
