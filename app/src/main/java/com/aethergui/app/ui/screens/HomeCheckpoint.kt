package com.aethergui.app.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Troubleshoot
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.Countries
import com.aethergui.app.core.Method
import com.aethergui.app.core.Profile
import com.aethergui.app.core.SpeedSample
import com.aethergui.app.core.TrafficMode
import com.aethergui.app.core.methodLabel
import com.aethergui.app.ui.components.Flag
import com.aethergui.app.util.Format
import kotlin.math.cos
import kotlin.math.sin

/** Approved map-aurora Home checkpoint tokens (DESIGN-SPEC.md). */
object HomeTokens {
    val Accent = Color(0xFF0B6BFF)
    val Mint = Color(0xFF22C55E)
    val Danger = Color(0xFFE5484D)
}

@Composable
fun HomeCheckpointHeader(dark: Boolean) {
    val text = if (dark) Color(0xFFF5F7FA) else Color(0xFF0B0D10)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "AETHER",
            color = text,
            fontSize = 20.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 2.sp,
        )
        Spacer(Modifier.weight(1f))
        Icon(Icons.Rounded.NotificationsNone, null, tint = text, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier.clip(RoundedCornerShape(50))
                .border(1.dp, HomeTokens.Accent.copy(alpha = 0.55f), RoundedCornerShape(50))
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(HomeTokens.Accent))
                Spacer(Modifier.width(6.dp))
                Text("VPN CLIENT", color = HomeTokens.Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            }
        }
    }
}

@Composable
fun HomeHeroCard(
    state: ConnectionState,
    countryCode: String,
    countryLabel: String,
    endpoint: String,
    timerText: String?,
    phaseText: String,
    dark: Boolean,
    onToggle: () -> Unit,
) {
    val connected = state == ConnectionState.CONNECTED
    val connecting = state == ConnectionState.CONNECTING || state == ConnectionState.DISCONNECTING
    val text = if (dark) Color.White else Color(0xFF0B0D10)
    val muted = if (dark) Color(0xFFB9C4D4) else Color(0xFF5B6472)
    val gradient = if (dark) {
        Brush.linearGradient(listOf(Color(0xFF061A3A), Color(0xFF073B7A), Color(0xFF065F57)))
    } else {
        Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xFFDCEEFF), Color(0xFFD8F7E8)))
    }
    Column {
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(gradient)
            .border(1.dp, if (dark) Color(0xFF1D4E79) else Color(0xFFD7E6F5), RoundedCornerShape(22.dp)),
    ) {
        CountryMapBackground(
            code = countryCode,
            connected = connected,
            dark = dark,
            modifier = Modifier.matchParentSize(),
        )
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!connected) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text("وضعیت", color = muted, fontSize = 11.sp)
                        Text("VPN STATUS", color = muted, fontSize = 9.sp, letterSpacing = 1.5.sp)
                    }
                    Spacer(Modifier.weight(1f))
                }
                if (timerText != null) {
                    Spacer(Modifier.width(8.dp))
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(
                            timerText,
                            color = text,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            modifier = Modifier.clip(RoundedCornerShape(50))
                                .background(Color.Black.copy(alpha = if (dark) 0.35f else 0.06f))
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    }
                }
                StatusChip(
                    label = when {
                        connected -> "متصل"
                        connecting -> "در حال اتصال"
                        state == ConnectionState.ERROR -> "خطا"
                        else -> "قطع"
                    },
                    active = connected,
                )
                if (connected) {
                    Spacer(Modifier.weight(1f))
                    Row(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.10f))
                            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(HomeTokens.Mint))
                        Spacer(Modifier.width(6.dp))
                        Text("وضعیت", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            connected -> "متصل"
                            connecting -> "اتصال…"
                            state == ConnectionState.ERROR -> "خطا"
                            else -> "قطع"
                        },
                        color = text,
                        fontSize = 40.sp,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 44.sp,
                    )
                    Text(
                        if (phaseText.isNotBlank()) phaseText
                        else if (connected) "اتصال امن فعال است." else "اتصال امن فعال نیست.",
                        color = muted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (countryCode.length == 2) {
                            Flag(countryCode, Modifier.size(26.dp).clip(CircleShape))
                            Spacer(Modifier.width(8.dp))
                        }
                        Column {
                            Text(countryLabel, color = text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            if (endpoint.isNotBlank()) {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(endpoint, color = muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                }
                OrbitalPowerButton(connected = connected, connecting = connecting, dark = dark, onClick = onToggle)
            }
            if (connected) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    Row(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.35f))
                            .border(1.dp, HomeTokens.Mint.copy(alpha = 0.55f), RoundedCornerShape(50))
                            .padding(horizontal = 11.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.CloudQueue, null, tint = HomeTokens.Mint, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("WARP", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            if (!connected) Box(
                Modifier.fillMaxWidth().height(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (connected) Color.White else HomeTokens.Accent)
                    .clickable { onToggle() },
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.PowerSettingsNew,
                        null,
                        tint = if (connected) Color(0xFF0B0D10) else Color.White,
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (connected || connecting) "قطع اتصال" else "اتصال",
                        color = if (connected) Color(0xFF0B0D10) else Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
    }
    if (connected) {
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(52.dp)
                .clip(RoundedCornerShape(16.dp)).background(Color.White)
                .clickable { onToggle() },
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PowerSettingsNew, null, tint = Color(0xFF0B0D10), modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(8.dp))
                Text("قطع اتصال", color = Color(0xFF0B0D10), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun StatusChip(label: String, active: Boolean) {
    Row(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (active) HomeTokens.Mint.copy(alpha = 0.22f) else Color(0xFFD9F7E3))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(HomeTokens.Mint))
        Spacer(Modifier.width(6.dp))
        Text(label, color = Color(0xFF067647), fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun OrbitalPowerButton(connected: Boolean, connecting: Boolean, dark: Boolean, onClick: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "orbital")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(if (connecting) 1400 else 9000, easing = LinearEasing), RepeatMode.Restart),
        label = "orbitalAngle",
    )
    val ring = if (connected) HomeTokens.Mint else HomeTokens.Accent
    Box(Modifier.size(104.dp).clickable { onClick() }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 5.dp.toPx()
            drawArc(
                color = ring.copy(alpha = 0.18f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(stroke, stroke),
                size = Size(size.width - stroke * 2, size.height - stroke * 2),
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
            // Segmented orbital arc.
            for (i in 0 until 28) {
                val start = angle + i * 9f
                if (i % 2 == 0) {
                    drawArc(
                        color = ring.copy(alpha = if (connected) 0.95f else 0.75f),
                        startAngle = start,
                        sweepAngle = 5f,
                        useCenter = false,
                        topLeft = Offset(stroke, stroke),
                        size = Size(size.width - stroke * 2, size.height - stroke * 2),
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                }
            }
            val rad = Math.toRadians((angle + 40).toDouble())
            val cx = center.x + cos(rad).toFloat() * (size.width / 2 - stroke)
            val cy = center.y + sin(rad).toFloat() * (size.height / 2 - stroke)
            drawCircle(ring, 5.dp.toPx(), Offset(cx, cy))
            val rad2 = Math.toRadians((angle + 220).toDouble())
            drawCircle(
                ring.copy(alpha = 0.8f),
                3.5.dp.toPx(),
                Offset(center.x + cos(rad2).toFloat() * (size.width / 2 - stroke), center.y + sin(rad2).toFloat() * (size.height / 2 - stroke)),
            )
        }
        Box(
            Modifier.size(62.dp).clip(CircleShape)
                .background(if (dark) Color(0xFF0A1B33) else Color.White)
                .border(1.dp, ring.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.PowerSettingsNew, null, tint = ring, modifier = Modifier.size(30.dp))
        }
    }
}

/** Simplified bundled country outlines, normalized 0..1. Background only. */
private val CountryPaths: Map<String, List<Pair<Float, Float>>> = mapOf(
    "NL" to listOf(
        0.30f to 0.10f, 0.34f to 0.16f, 0.40f to 0.13f, 0.47f to 0.15f, 0.52f to 0.09f,
        0.60f to 0.07f, 0.68f to 0.09f, 0.74f to 0.06f, 0.80f to 0.11f, 0.77f to 0.18f,
        0.81f to 0.25f, 0.75f to 0.32f, 0.79f to 0.40f, 0.72f to 0.47f, 0.76f to 0.55f,
        0.68f to 0.60f, 0.70f to 0.68f, 0.62f to 0.72f, 0.64f to 0.82f, 0.60f to 0.92f,
        0.55f to 0.99f, 0.50f to 0.90f, 0.52f to 0.80f, 0.46f to 0.74f, 0.38f to 0.76f,
        0.32f to 0.71f, 0.26f to 0.76f, 0.20f to 0.84f, 0.12f to 0.82f, 0.15f to 0.74f,
        0.07f to 0.68f, 0.14f to 0.61f, 0.10f to 0.54f, 0.18f to 0.50f, 0.16f to 0.42f,
        0.22f to 0.36f, 0.20f to 0.28f, 0.26f to 0.22f, 0.27f to 0.15f,
    ),
    "DE" to listOf(0.35f to 0.05f, 0.62f to 0.08f, 0.82f to 0.22f, 0.76f to 0.42f, 0.86f to 0.58f, 0.68f to 0.78f, 0.72f to 0.95f, 0.45f to 0.92f, 0.30f to 0.74f, 0.16f to 0.60f, 0.24f to 0.38f, 0.16f to 0.20f),
    "GB" to listOf(0.42f to 0.03f, 0.60f to 0.10f, 0.55f to 0.28f, 0.68f to 0.42f, 0.58f to 0.60f, 0.66f to 0.80f, 0.48f to 0.95f, 0.34f to 0.82f, 0.42f to 0.64f, 0.28f to 0.48f, 0.38f to 0.30f, 0.30f to 0.14f),
    "TR" to listOf(0.05f to 0.38f, 0.24f to 0.28f, 0.48f to 0.24f, 0.74f to 0.28f, 0.95f to 0.40f, 0.88f to 0.58f, 0.64f to 0.68f, 0.38f to 0.70f, 0.14f to 0.62f, 0.04f to 0.50f),
    "US" to listOf(0.04f to 0.30f, 0.24f to 0.18f, 0.52f to 0.14f, 0.82f to 0.20f, 0.96f to 0.34f, 0.86f to 0.52f, 0.72f to 0.62f, 0.74f to 0.84f, 0.58f to 0.78f, 0.42f to 0.86f, 0.22f to 0.78f, 0.08f to 0.58f),
    "FI" to listOf(0.45f to 0.03f, 0.66f to 0.10f, 0.60f to 0.30f, 0.76f to 0.46f, 0.62f to 0.66f, 0.70f to 0.88f, 0.44f to 0.95f, 0.30f to 0.76f, 0.40f to 0.52f, 0.28f to 0.30f),
    "FR" to listOf(0.34f to 0.10f, 0.60f to 0.06f, 0.82f to 0.24f, 0.76f to 0.48f, 0.88f to 0.66f, 0.62f to 0.86f, 0.38f to 0.92f, 0.18f to 0.72f, 0.10f to 0.44f, 0.22f to 0.22f),
)

@Composable
fun CountryMapBackground(code: String, connected: Boolean, dark: Boolean, modifier: Modifier = Modifier) {
    val points = CountryPaths[code.uppercase()] ?: CountryPaths.getValue("NL")
    val line = when {
        connected -> HomeTokens.Mint
        dark -> Color(0xFF38BDF8)
        else -> HomeTokens.Accent
    }
    Canvas(modifier) {
        // Map fills the card background, centered, never cropped.
        val mapW = size.width * 0.52f
        val mapH = size.height * 0.98f
        val ox = size.width * 0.40f
        val oy = -size.height * 0.01f
        val pts = points.map { Offset(ox + it.first * mapW, oy + it.second * mapH) }
        val path = Path()
        // Smooth closed outline through midpoints (recognizable country silhouette).
        val firstMid = Offset((pts.last().x + pts.first().x) / 2, (pts.last().y + pts.first().y) / 2)
        path.moveTo(firstMid.x, firstMid.y)
        pts.forEachIndexed { i, p ->
            val next = pts[(i + 1) % pts.size]
            val mid = Offset((p.x + next.x) / 2, (p.y + next.y) / 2)
            path.quadraticBezierTo(p.x, p.y, mid.x, mid.y)
        }
        path.close()
        drawPath(path, line.copy(alpha = if (dark) 0.14f else 0.09f))
        // Glow passes, then crisp outline.
        listOf(7.dp.toPx() to 0.10f, 4.dp.toPx() to 0.18f).forEach { (w, a) ->
            drawPath(path, line.copy(alpha = a), style = Stroke(w))
        }
        drawPath(path, line.copy(alpha = if (connected) 0.95f else 0.70f), style = Stroke(1.8.dp.toPx()))
        // Faint internal detail lines.
        val detail = Path().apply {
            moveTo(ox + mapW * 0.30f, oy + mapH * 0.30f)
            quadraticBezierTo(ox + mapW * 0.45f, oy + mapH * 0.45f, ox + mapW * 0.40f, oy + mapH * 0.68f)
            moveTo(ox + mapW * 0.62f, oy + mapH * 0.22f)
            quadraticBezierTo(ox + mapW * 0.55f, oy + mapH * 0.45f, ox + mapW * 0.60f, oy + mapH * 0.70f)
        }
        drawPath(detail, line.copy(alpha = 0.28f), style = Stroke(1.dp.toPx()))
        // Location pin (teardrop), Amsterdam-ish position for NL.
        val pinC = Offset(ox + mapW * 0.38f, oy + mapH * 0.36f)
        val r = 9.dp.toPx()
        val pinPath = Path().apply {
            moveTo(pinC.x, pinC.y + r * 1.7f)
            cubicTo(pinC.x - r * 1.1f, pinC.y + r * 0.5f, pinC.x - r, pinC.y - r * 0.4f, pinC.x - r * 0.72f, pinC.y - r * 0.95f)
            cubicTo(pinC.x - r * 0.35f, pinC.y - r * 1.35f, pinC.x + r * 0.35f, pinC.y - r * 1.35f, pinC.x + r * 0.72f, pinC.y - r * 0.95f)
            cubicTo(pinC.x + r, pinC.y - r * 0.4f, pinC.x + r * 1.1f, pinC.y + r * 0.5f, pinC.x, pinC.y + r * 1.7f)
            close()
        }
        drawCircle(line.copy(alpha = 0.22f), r * 1.9f, pinC)
        drawPath(pinPath, if (connected) HomeTokens.Mint else HomeTokens.Accent)
        drawCircle(Color.White, r * 0.38f, Offset(pinC.x, pinC.y - r * 0.45f))
    }
}

@Composable
fun HomeConfigRow(profile: Profile?, countryCode: String, dark: Boolean, onClick: () -> Unit) {
    val card = if (dark) Color(0xFF0E1013) else Color.White
    val text = if (dark) Color(0xFFF5F7FA) else Color(0xFF0B0D10)
    val muted = if (dark) Color(0xFF9AA3AF) else Color(0xFF6B7280)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp)
            .clip(RoundedCornerShape(18.dp)).background(card)
            .border(1.dp, if (dark) Color(0xFF23262D) else Color(0xFFE6E9EF), RoundedCornerShape(18.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (countryCode.length == 2) {
            Box(
                Modifier.size(42.dp).clip(CircleShape)
                    .border(1.5.dp, HomeTokens.Accent.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Flag(countryCode, Modifier.size(38.dp).clip(CircleShape)) }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(profile?.name ?: "کانفیگی انتخاب نشده", color = text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    profile?.peer?.ifBlank { profile.methodLabel } ?: "",
                    color = muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1,
                )
            }
        }
        SignalBars()
    }
}

@Composable
private fun SignalBars() {
    Canvas(Modifier.size(width = 22.dp, height = 18.dp)) {
        val heights = listOf(0.35f, 0.55f, 0.78f, 1f)
        heights.forEachIndexed { i, h ->
            val bw = 3.5.dp.toPx()
            val x = i * (bw + 2.dp.toPx())
            drawRoundRect(
                color = HomeTokens.Accent,
                topLeft = Offset(x, size.height * (1 - h)),
                size = Size(bw, size.height * h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
            )
        }
    }
}

@Composable
fun HomeMethodChips(
    profiles: List<Profile>,
    active: Profile?,
    dark: Boolean,
    onPickMethod: (Method) -> Unit,
) {
    val methods = listOf(Method.WG, Method.GOOL, Method.MASQUE)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        methods.forEach { method ->
            val selected = active?.method == method
            val enabled = profiles.any { it.method == method }
            Box(
                Modifier.height(32.dp).clip(RoundedCornerShape(50))
                    .background(
                        when {
                            selected && dark -> Color.White
                            selected -> Color(0xFF0B0D10)
                            dark -> Color(0xFF14171C)
                            else -> Color.White
                        },
                    )
                    .border(1.dp, if (dark) Color(0xFF2A2E36) else Color(0xFFE1E6EE), RoundedCornerShape(50))
                    .clickable(enabled = enabled) { onPickMethod(method) }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    method.methodLabel,
                    color = when {
                        selected && dark -> Color(0xFF0B0D10)
                        selected -> Color.White
                        dark -> Color(0xFFD5DBE5)
                        else -> Color(0xFF333A45)
                    }.copy(alpha = if (enabled) 1f else 0.45f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
fun HomeModeSegmented(mode: TrafficMode, dark: Boolean, onPick: (TrafficMode) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (dark) Color(0xFF14171C) else Color(0xFFEEF1F5))
            .padding(4.dp),
    ) {
        listOf(TrafficMode.VPN to "VPN", TrafficMode.SOCKS to "SOCKS").forEach { (value, label) ->
            val selected = mode == value
            Box(
                Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(11.dp))
                    .background(
                        when {
                            selected && dark -> HomeTokens.Accent
                            selected -> Color(0xFF0B0D10)
                            else -> Color.Transparent
                        },
                    )
                    .clickable { onPick(value) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = when {
                        selected -> Color.White
                        dark -> Color(0xFF9AA3AF)
                        else -> Color(0xFF5B6472)
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                )
            }
        }
    }
}

@Composable
fun HomeSocksRow(port: Int, dark: Boolean, onCopy: (String) -> Unit) {
    val address = "127.0.0.1:$port"
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (dark) Color(0xFF0E1013) else Color.White)
            .border(1.dp, if (dark) Color(0xFF23262D) else Color(0xFFE6E9EF), RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("آدرس SOCKS", color = if (dark) Color.White else Color(0xFF0B0D10), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(address, color = if (dark) Color(0xFF9AA3AF) else Color(0xFF6B7280), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            }
        }
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(12.dp))
                .background(if (dark) Color(0xFF171B21) else Color(0xFFF1F4F8))
                .clickable { onCopy(address) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.ContentCopy, null, tint = HomeTokens.Accent, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun HomeSpeedCards(
    history: List<SpeedSample>,
    totalRx: Long,
    totalTx: Long,
    dark: Boolean,
    connected: Boolean = false,
) {
    val last = history.lastOrNull()
    val download: @Composable (Modifier) -> Unit = { m ->
        SpeedCard("دانلود", "DOWNLOAD", true, Format.speed(last?.rxPerSec ?: 0.0), Format.bytes(totalRx), history.map { it.rxPerSec }, dark, m)
    }
    val upload: @Composable (Modifier) -> Unit = { m ->
        SpeedCard("آپلود", "UPLOAD", false, Format.speed(last?.txPerSec ?: 0.0), Format.bytes(totalTx), history.map { it.txPerSec }, dark, m)
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Board: light download right/upload left; dark connected download left/upload right.
        if (connected) { upload(Modifier.weight(1f)); download(Modifier.weight(1f)) }
        else { download(Modifier.weight(1f)); upload(Modifier.weight(1f)) }
    }
}

@Composable
private fun SpeedCard(
    title: String,
    micro: String,
    down: Boolean,
    value: String,
    total: String,
    samples: List<Double>,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    val text = if (dark) Color(0xFFF5F7FA) else Color(0xFF0B0D10)
    val muted = if (dark) Color(0xFF9AA3AF) else Color(0xFF6B7280)
    Column(
        modifier.clip(RoundedCornerShape(20.dp))
            .background(if (dark) Color(0xFF0E1013) else Color.White)
            .border(1.dp, if (dark) Color(0xFF23262D) else Color(0xFFE6E9EF), RoundedCornerShape(20.dp))
            .padding(horizontal = 13.dp, vertical = 11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(4.dp))
            Icon(
                if (down) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                null, tint = muted, modifier = Modifier.size(15.dp),
            )
        }
        Text(micro, color = muted, fontSize = 9.sp, letterSpacing = 1.5.sp)
        Spacer(Modifier.height(3.dp))
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column(Modifier.fillMaxWidth()) {
                Text(value, color = text, fontFamily = FontFamily.Monospace, fontSize = 25.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Spacer(Modifier.height(5.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    Column {
                        Text("Total", color = muted, fontSize = 10.sp)
                        Text(if (total == "0 B") "0 MB" else total, color = muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    BarChart(samples = samples, dark = dark)
                }
            }
        }
    }
}

@Composable
private fun BarChart(samples: List<Double>, dark: Boolean) {
    val bars = (samples.takeLast(12).let { if (it.size < 12) List(12 - it.size) { 0.0 } + it else it })
    val max = (bars.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
    Canvas(Modifier.size(width = 74.dp, height = 30.dp)) {
        val bw = 4.dp.toPx()
        val gap = (size.width - bw * 12) / 11
        bars.forEachIndexed { i, v ->
            val h = if (v <= 0) 6.dp.toPx() else (size.height * (0.18f + 0.82f * (v / max).toFloat()))
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(HomeTokens.Mint, HomeTokens.Accent)),
                topLeft = Offset(i * (bw + gap), size.height - h),
                size = Size(bw, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
                alpha = if (v <= 0) 0.55f else 1f,
            )
        }
    }
}

@Composable
fun HomePingLocationCard(
    latencyMs: Long?,
    locationLabel: String,
    connected: Boolean,
    dark: Boolean,
) {
    val text = if (dark) Color(0xFFF5F7FA) else Color(0xFF0B0D10)
    val muted = if (dark) Color(0xFF9AA3AF) else Color(0xFF6B7280)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (dark) Color(0xFF0B1220) else Color.White)
            .border(1.dp, if (dark) Color(0xFF1D2A3F) else Color(0xFFE6E9EF), RoundedCornerShape(20.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Place, null, tint = muted, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("موقعیت", color = text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            Text("LOCATION", color = muted, fontSize = 9.sp, letterSpacing = 1.5.sp)
            Text(locationLabel, color = muted, fontSize = 11.sp, maxLines = 1)
        }
        Spacer(Modifier.weight(1f))
        WaveLine(dark = dark)
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text("پینگ", color = text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    if (latencyMs != null) String.format(java.util.Locale.US, "%d ms", latencyMs) else "— ms",
                    color = text, fontFamily = FontFamily.Monospace,
                    fontSize = 24.sp, fontWeight = FontWeight.Bold,
                )
            }
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(Color(0xFFD9F7E3))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) { Text("پایدار", color = Color(0xFF067647), fontSize = 10.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun WaveLine(dark: Boolean) {
    Canvas(Modifier.size(width = 92.dp, height = 38.dp)) {
        val path = Path()
        val pts = listOf(0.65f, 0.45f, 0.58f, 0.30f, 0.48f, 0.22f, 0.40f, 0.28f)
        pts.forEachIndexed { i, p ->
            val x = size.width * i / (pts.size - 1)
            val y = size.height * p
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val fill = Path().apply {
            addPath(path)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(HomeTokens.Accent.copy(alpha = 0.55f), HomeTokens.Mint.copy(alpha = 0.08f))))
        drawPath(path, HomeTokens.Accent, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
fun HomeDetectRow(dark: Boolean, onClick: () -> Unit) {
    val text = if (dark) Color(0xFFF5F7FA) else Color(0xFF0B0D10)
    val muted = if (dark) Color(0xFF9AA3AF) else Color(0xFF6B7280)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (dark) Color(0xFF0E1013) else Color.White)
            .border(1.dp, if (dark) Color(0xFF23262D) else Color(0xFFE6E9EF), RoundedCornerShape(18.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(12.dp))
                .background(HomeTokens.Accent.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Troubleshoot, null, tint = HomeTokens.Accent, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("تشخیص اتصال", color = text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text("بررسی مسیر و محل خروج", color = muted, fontSize = 11.sp)
        }
        Text("›", color = muted, fontSize = 20.sp)
    }
}

@Composable
fun HomeBottomNav(dark: Boolean) {
    val items = listOf(
        Triple("خانه", Icons.Rounded.Home, true),
        Triple("کانفیگ‌ها", Icons.Rounded.Layers, false),
        Triple("لاگ", Icons.Rounded.Article, false),
        Triple("تنظیمات", Icons.Rounded.Settings, false),
    )
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(64.dp)
            .clip(RoundedCornerShape(50))
            .background(if (dark) Color(0xE6141B26) else Color(0xE6FFFFFF))
            .border(1.dp, if (dark) Color(0xFF2A3648) else Color(0xFFE1E8F2), RoundedCornerShape(50))
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { (label, icon, selected) ->
            Column(
                Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(50))
                    .background(if (selected) HomeTokens.Accent.copy(alpha = if (dark) 0.32f else 0.16f) else Color.Transparent),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(icon, null, tint = if (selected) HomeTokens.Accent else if (dark) Color(0xFF9AA3AF) else Color(0xFF5B6472), modifier = Modifier.size(21.dp))
                Text(label, color = if (selected) HomeTokens.Accent else if (dark) Color(0xFF9AA3AF) else Color(0xFF5B6472), fontSize = 10.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
            }
        }
    }
}

/** Country code for the hero map: exit info first, then profile exit/nat64. */
fun homeCountryCode(ipLoc: String, profile: Profile?): String {
    val fromIp = ipLoc.trim().uppercase()
    if (fromIp.length == 2 && Countries.hasFlag(fromIp)) return fromIp
    val exit = profile?.exitLoc?.split(",")?.firstOrNull()?.trim()?.uppercase().orEmpty()
    if (exit.length == 2 && Countries.hasFlag(exit)) return exit
    val nat = profile?.nat64?.trim()?.uppercase().orEmpty()
    if (nat.length == 2 && Countries.hasFlag(nat)) return nat
    return "NL"
}

@Composable
fun rememberHomeDark(): Boolean {
    // The checkpoint follows the app theme surface luminance.
    val bg = MaterialTheme.colorScheme.background
    return (bg.red * 0.299f + bg.green * 0.587f + bg.blue * 0.114f) < 0.5f || isSystemInDarkTheme() && bg == Color.Black
}
