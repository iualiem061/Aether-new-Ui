package com.aethergui.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Troubleshoot
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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

/** Blob hero: asymmetric corners, overlapping power circle, diagnosis pill. */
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
    val blob = RoundedCornerShape(
        topStart = 38.dp, topEnd = 38.dp, bottomStart = 28.dp, bottomEnd = 96.dp,
    )
    val gradient = remember(dark, connected) {
        if (dark) {
            Brush.linearGradient(listOf(Color(0xFF0A1B33), Color(0xFF06101F), Color(0xFF04070C)))
        } else {
            Brush.linearGradient(listOf(Color(0xFFDCEEFF), Color(0xFF9CCBFF), Color(0xFF3D8BFF)))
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
        Column(
            Modifier.fillMaxWidth().heightIn(min = 226.dp)
                .clip(blob).background(gradient)
                .border(1.dp, if (dark) Color(0xFF1D3554) else Color(0xFFB9D9FF), blob)
                .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(if (dark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.75f))
                        .padding(horizontal = 11.dp, vertical = 5.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(7.dp).clip(CircleShape)
                                .background(if (connected) HomeTokens.Mint else muted(dark)),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            title,
                            color = if (dark) Color.White else Color(0xFF0B2A4A),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                title,
                color = if (dark) Color.White else Color(0xFF07182B),
                fontSize = 42.sp,
                lineHeight = 48.sp,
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
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Space reserved for the overlapping power circle (start side).
                Spacer(Modifier.size(76.dp))
                EqualizerBars(connected = connected, dark = dark, modifier = Modifier.weight(1f))
                Box(
                    Modifier.heightIn(min = 42.dp).clip(RoundedCornerShape(50))
                        .background(if (dark) Color.White else Color(0xFF0B0D10))
                        .clickable { onOpenAdvisor() }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Troubleshoot, null,
                            tint = if (dark) Color(0xFF0B0D10) else Color.White,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "تشخیص اتصال",
                            color = if (dark) Color(0xFF0B0D10) else Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            softWrap = true,
                        )
                        Icon(
                            Icons.Rounded.ChevronLeft, null,
                            tint = if (dark) Color(0xFF0B0D10) else Color.White,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }
        }
        // Overlapping power circle, half over the blob's bottom edge.
        Box(
            Modifier.align(Alignment.BottomStart)
                .offset(x = 20.dp, y = 20.dp)
                .size(76.dp).clip(CircleShape)
                .background(if (dark) Color.White else Color(0xFF0B0D10))
                .border(3.dp, if (dark) Color(0xFF0A1B33) else Color.White, CircleShape)
                .clickable { onToggle() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.PowerSettingsNew, null,
                tint = if (connected) HomeTokens.Mint else if (dark) Color(0xFF0B0D10) else Color.White,
                modifier = Modifier.size(34.dp),
            )
        }
    }
    // Clearance for the overlapping circle so the next card never collides.
    Spacer(Modifier.height(22.dp))
}

@Composable
private fun EqualizerBars(connected: Boolean, dark: Boolean, modifier: Modifier = Modifier) {
    val heights = remember { listOf(0.35f, 0.6f, 0.45f, 0.85f, 0.55f, 1f, 0.7f, 0.4f, 0.8f, 0.5f) }
    Canvas(modifier.height(42.dp)) {
        val bw = 4.dp.toPx()
        val gap = if (heights.size > 1) (size.width - bw * heights.size) / (heights.size - 1) else 0f
        heights.forEachIndexed { i, h ->
            val frac = if (connected) h else h * 0.45f
            val bh = size.height * frac
            drawRoundRect(
                color = if (dark) Color(0xFF4DA3FF) else Color.White.copy(alpha = 0.85f),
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

/** Circular download/upload stats + duration/latency/method pill row. */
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
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            CircleStat(
                title = "دریافت", down = true,
                value = Format.speed(last?.rxPerSec ?: 0.0),
                total = Format.bytes(totalRx),
                bytesPerSec = last?.rxPerSec ?: 0.0,
                dark = dark, modifier = Modifier.weight(1f),
            )
            CircleStat(
                title = "ارسال", down = false,
                value = Format.speed(last?.txPerSec ?: 0.0),
                total = Format.bytes(totalTx),
                bytesPerSec = last?.txPerSec ?: 0.0,
                dark = dark, modifier = Modifier.weight(1f),
            )
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 66.dp)
                .clip(RoundedCornerShape(50))
                .background(cardBg(dark))
                .border(1.dp, hairline(dark), RoundedCornerShape(50))
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PillCell("مدت اتصال", durationText, dark, Modifier.weight(1f))
            PillDivider(dark)
            PillCell(
                "تأخیر تونل",
                latencyMs?.let { "$it ms" } ?: "— ms",
                dark, Modifier.weight(1f),
            )
            PillDivider(dark)
            PillCell("تونل", methodLabelText, dark, Modifier.weight(1f))
        }
    }
}

@Composable
private fun PillCell(label: String, value: String, dark: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            label, color = muted(dark), fontSize = 11.sp, lineHeight = 15.sp,
            textAlign = TextAlign.Center, softWrap = true,
        )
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
    // Log-scale arc: 1 KB/s..100 MB/s maps to a calm 0..1 sweep.
    val frac = remember(bytesPerSec) {
        if (bytesPerSec <= 0.0) 0.04f
        else ((log10(bytesPerSec) - 3.0) / 5.0).toFloat().coerceIn(0.04f, 1f)
    }
    Box(
        modifier.aspectRatio(1f).heightIn(min = 148.dp)
            .clip(CircleShape).background(cardBg(dark))
            .border(1.dp, hairline(dark), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize().padding(7.dp)) {
            val stroke = 5.dp.toPx()
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(stroke / 2, stroke / 2)
            drawArc(
                color = hairline(dark), startAngle = 130f, sweepAngle = 280f, useCenter = false,
                topLeft = topLeft, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round),
            )
            drawArc(
                brush = Brush.sweepGradient(listOf(HomeTokens.Accent, HomeTokens.Mint, HomeTokens.Accent)),
                startAngle = 130f, sweepAngle = 280f * frac, useCenter = false,
                topLeft = topLeft, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        Column(
            Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (down) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                    null, tint = HomeTokens.Accent, modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(title, color = ink(dark), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, softWrap = true)
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    value, color = ink(dark), fontFamily = FontFamily.Monospace,
                    fontSize = 21.sp, lineHeight = 25.sp, fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center, softWrap = true,
                )
                Text(
                    "مجموع $total", color = muted(dark), fontSize = 11.sp, lineHeight = 15.sp,
                    textAlign = TextAlign.Center, softWrap = true,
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
        MethodAvatar(profile.method, 44.dp)
        Column(Modifier.weight(1f)) {
            Text(
                "کانفیگ فعال", color = muted(dark), fontSize = 11.sp, lineHeight = 15.sp, softWrap = true,
            )
            Text(
                profile.name, color = ink(dark), fontSize = 15.sp, lineHeight = 20.sp,
                fontWeight = FontWeight.Bold, softWrap = true,
            )
            Text(
                profile.methodLabel + if (profile.peer.isNotBlank()) " · " + profile.peer else "",
                color = muted(dark), fontSize = 12.sp, lineHeight = 16.sp, softWrap = true,
            )
        }
        Box(
            Modifier.size(34.dp).clip(CircleShape)
                .background(HomeTokens.Mint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Check, null, tint = HomeTokens.Mint, modifier = Modifier.size(19.dp))
        }
        Icon(Icons.Rounded.ChevronLeft, null, tint = muted(dark), modifier = Modifier.size(20.dp))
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
    val shape = RoundedCornerShape(24.dp)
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
                buildString {
                    append(if (warpOn) "WARP فعال" else "WARP غیرفعال")
                    if (colo.isNotBlank()) append(" · لبه Cloudflare: ").append(colo)
                    append(" · بررسی نشتی: ").append(leakLabel)
                },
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
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp).heightIn(min = 72.dp)
            .clip(RoundedCornerShape(50))
            .background(if (dark) Color(0xFF14171C) else Color.White)
            .border(1.dp, hairline(dark), RoundedCornerShape(50))
            .padding(7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items.forEach { (label, icon, selected) ->
            if (selected) {
                Row(
                    Modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(50))
                        .background(if (dark) Color.White else Color(0xFF0B0D10))
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        icon, null,
                        tint = if (dark) Color(0xFF0B0D10) else Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        label,
                        color = if (dark) Color(0xFF0B0D10) else Color.White,
                        fontSize = 13.sp, fontWeight = FontWeight.Bold, softWrap = true,
                    )
                }
            } else {
                Column(
                    Modifier.weight(1f).heightIn(min = 56.dp)
                        .padding(horizontal = 2.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(icon, null, tint = muted(dark), modifier = Modifier.size(21.dp))
                    Text(
                        label, color = muted(dark), fontSize = 10.sp, lineHeight = 13.sp,
                        textAlign = TextAlign.Center, softWrap = true,
                    )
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
