package com.aethergui.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aethergui.app.R
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.Countries
import com.aethergui.app.core.DailyDataLimitMode
import com.aethergui.app.core.DataUsageLimit
import com.aethergui.app.core.DayUsage
import com.aethergui.app.ui.components.Flag
import com.aethergui.app.ui.motion.motionSpec
import com.aethergui.app.ui.motion.rememberAnimatedFloatState
import com.aethergui.app.ui.motion.rememberCappedPhaseState
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.motion.softAppear
import com.aethergui.app.util.Format

// Same palette as the approved Home cards (HomeCheckpoint), kept local so
// these two cards can live beside Home without widening its private helpers.
private fun routeInk(dark: Boolean) = if (dark) Color(0xFFF5F7FA) else Color(0xFF0B0D10)
private fun routeMuted(dark: Boolean) = if (dark) Color(0xFF9AA3AF) else Color(0xFF5B6472)
private fun routeCardBg(dark: Boolean) = if (dark) Color(0xFF101318) else Color.White
private fun routeHairline(dark: Boolean) = if (dark) Color(0xFF262B34) else Color(0xFFE4E9F1)
private val RouteAmber = Color(0xFFF59E0B)

/** A measured two-letter country code, or "" - never a guessed one. */
private fun measuredCode(loc: String): String {
    val code = loc.trim().uppercase()
    return if (code.length == 2 && Countries.hasFlag(code)) code else ""
}

/**
 * Animated tunnel route card: origin (this device) on one end, the real
 * measured exit country on the other, dots travelling the arc while the
 * tunnel is up.
 *
 * Honesty rules, by construction:
 *  - the exit is ONLY [exitLoc] from the live IpInfo probe - a profile's
 *    requested exit is never shown as where traffic really leaves;
 *  - the origin country is ONLY [originLoc] from the direct probe; when
 *    that probe has no location (or IP lookup is off) the origin reads
 *    "This device · Location unknown" - no country is invented;
 *  - while connecting, the arc is dashed and the dots crawl; the exit
 *    reads "checking" until the probe actually answers.
 *
 * The diagram is pinned LTR (origin left, exit right on every locale, like
 * the hero gauge readout); labels stay in the app language. Dots ride the
 * frame-capped ambient clock and park still under reduced motion.
 */
@Composable
fun HomeTunnelRouteCard(
    state: ConnectionState,
    originLoc: String,
    exitLoc: String,
    ipLookup: Boolean,
    methodLabelText: String,
    latencyMs: Long?,
    dark: Boolean,
) {
    val connected = state == ConnectionState.CONNECTED
    val connecting = state == ConnectionState.CONNECTING ||
        state == ConnectionState.DISCONNECTING
    if (!connected && !connecting) return

    val originCode = measuredCode(originLoc)
    val exitCode = measuredCode(exitLoc)
    val locale = LocalConfiguration.current.locales[0]
    val reduced = rememberReducedMotion()
    // One lap of the travelling dots; slower while the tunnel negotiates.
    val phase = rememberCappedPhaseState(
        lapMillis = if (connected) 2600 else 4200,
        active = !reduced,
    )
    val arcColor by animateColorAsState(
        targetValue = if (connected) HomeTokens.Mint else HomeTokens.Accent,
        animationSpec = motionSpec(reduced, stiffness = 420f),
        label = "routeArc",
    )

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp)
            .softAppear(delayMillis = 225, rise = 10.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(routeCardBg(dark))
            .border(1.dp, routeHairline(dark), RoundedCornerShape(32.dp))
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.Route, null,
                tint = HomeTokens.Accent, modifier = Modifier.size(19.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.route_title),
                color = routeInk(dark), fontSize = 15.sp, lineHeight = 20.sp,
                fontWeight = FontWeight.Bold, softWrap = true,
                modifier = Modifier.weight(1f),
            )
            // Live/connecting chip: method (+ real latency when measured).
            Box(
                Modifier.clip(RoundedCornerShape(50))
                    .background(arcColor.copy(alpha = if (dark) 0.18f else 0.12f))
                    .padding(horizontal = 11.dp, vertical = 6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(7.dp).clip(CircleShape).background(arcColor),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (connected) R.string.route_live
                            else R.string.route_connecting,
                        ) + if (methodLabelText.isNotBlank()) " · $methodLabelText" else "",
                        color = routeInk(dark), fontSize = 11.sp, lineHeight = 15.sp,
                        fontWeight = FontWeight.Bold, softWrap = true,
                    )
                    if (connected && latencyMs != null) {
                        CompositionLocalProvider(
                            LocalLayoutDirection provides LayoutDirection.Ltr,
                        ) {
                            Text(
                                " · $latencyMs ms",
                                color = routeMuted(dark), fontSize = 11.sp,
                                lineHeight = 15.sp, fontWeight = FontWeight.Bold,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }

        // The arc itself: dashed track, gradient route line, travelling
        // dots, endpoint nodes. Phase is read in the draw phase only.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Canvas(Modifier.fillMaxWidth().height(84.dp).padding(top = 6.dp)) {
                val start = Offset(size.width * 0.07f, size.height * 0.82f)
                val end = Offset(size.width * 0.93f, size.height * 0.82f)
                val control = Offset(size.width * 0.5f, -size.height * 0.55f)
                fun pointAt(t: Float): Offset {
                    val u = 1f - t
                    return Offset(
                        u * u * start.x + 2f * u * t * control.x + t * t * end.x,
                        u * u * start.y + 2f * u * t * control.y + t * t * end.y,
                    )
                }
                val arc = Path().apply {
                    moveTo(start.x, start.y)
                    quadraticTo(control.x, control.y, end.x, end.y)
                }
                // Dashed guide under the route line.
                drawPath(
                    arc,
                    color = routeHairline(dark),
                    style = Stroke(
                        width = 2.dp.toPx(), cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(6.dp.toPx(), 6.dp.toPx()),
                        ),
                    ),
                )
                // Route line: solid gradient once live, dashed while forming.
                drawPath(
                    arc,
                    brush = Brush.horizontalGradient(
                        listOf(HomeTokens.Accent, arcColor),
                    ),
                    style = Stroke(
                        width = 3.dp.toPx(), cap = StrokeCap.Round,
                        pathEffect = if (connected) {
                            null
                        } else {
                            PathEffect.dashPathEffect(
                                floatArrayOf(8.dp.toPx(), 7.dp.toPx()),
                                phase = -phase.value * 30.dp.toPx(),
                            )
                        },
                    ),
                )
                // Travelling dots (parked at fixed fractions when reduced).
                val base = if (reduced) 0f else phase.value
                for (i in 0..2) {
                    val t = (base + i / 3f) % 1f
                    val p = pointAt(t)
                    // Fade in/out at the ends so dots never pop.
                    val fade = (kotlin.math.sin(t * Math.PI)).toFloat()
                        .coerceIn(0f, 1f)
                    drawCircle(
                        color = arcColor.copy(alpha = 0.22f * fade),
                        radius = 8.dp.toPx(), center = p,
                    )
                    drawCircle(
                        color = arcColor.copy(alpha = fade),
                        radius = 3.6.dp.toPx(), center = p,
                    )
                }
                // Endpoint nodes: origin accent, exit mint once measured.
                drawCircle(
                    color = HomeTokens.Accent.copy(alpha = 0.20f),
                    radius = 11.dp.toPx(), center = start,
                )
                drawCircle(color = HomeTokens.Accent, radius = 5.dp.toPx(), center = start)
                drawCircle(color = routeCardBg(dark), radius = 2.dp.toPx(), center = start)
                val exitNode = if (exitCode.isNotBlank()) {
                    HomeTokens.Mint
                } else {
                    routeMuted(dark)
                }
                drawCircle(
                    color = exitNode.copy(alpha = 0.20f),
                    radius = 11.dp.toPx(), center = end,
                )
                drawCircle(color = exitNode, radius = 5.dp.toPx(), center = end)
                drawCircle(color = routeCardBg(dark), radius = 2.dp.toPx(), center = end)
            }
        }

        // Endpoint labels, origin left / exit right like the diagram.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.fillMaxWidth()) {
                RouteEndpoint(
                    eyebrow = stringResource(R.string.route_origin),
                    code = originCode,
                    title = if (originCode.isNotBlank()) {
                        Countries.displayName(originCode, locale)
                    } else {
                        stringResource(R.string.route_origin_local)
                    },
                    subtitle = if (originCode.isNotBlank()) {
                        originCode
                    } else {
                        stringResource(R.string.route_origin_unknown)
                    },
                    dark = dark,
                    alignEnd = false,
                    modifier = Modifier.weight(1f),
                )
                RouteEndpoint(
                    eyebrow = stringResource(R.string.route_exit),
                    code = exitCode,
                    title = when {
                        exitCode.isNotBlank() -> Countries.displayName(exitCode, locale)
                        ipLookup -> stringResource(R.string.route_exit_checking)
                        else -> stringResource(R.string.route_exit_unknown)
                    },
                    subtitle = if (exitCode.isNotBlank()) exitCode else "",
                    dark = dark,
                    alignEnd = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun RouteEndpoint(
    eyebrow: String,
    code: String,
    title: String,
    subtitle: String,
    dark: Boolean,
    alignEnd: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier,
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
    ) {
        Text(
            eyebrow, color = routeMuted(dark), fontSize = 11.sp, lineHeight = 15.sp,
            softWrap = true,
            textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (code.isNotBlank()) {
                Flag(code, Modifier.size(width = 26.dp, height = 18.dp))
                Spacer(Modifier.width(7.dp))
            }
            Text(
                title, color = routeInk(dark), fontSize = 14.sp, lineHeight = 19.sp,
                fontWeight = FontWeight.Bold, softWrap = true,
                textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
            )
        }
        if (subtitle.isNotBlank()) {
            Text(
                subtitle, color = routeMuted(dark), fontSize = 11.sp,
                lineHeight = 15.sp, softWrap = true,
                textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
            )
        }
    }
}

/**
 * Data used today, from the real per-day tunnel counters, with the daily
 * limit's progress and warning. Shown in every state - today's usage is
 * real whether or not the tunnel is up right now. At 80% the card turns
 * amber, at 100% red; the matching notification is fired separately by
 * [DataUsageLimit.checkAndNotify]. OFF/UNLIMITED show the total with no
 * bar and say so plainly.
 */
@Composable
fun HomeDataUsageCard(
    today: DayUsage,
    limitMode: DailyDataLimitMode,
    limitBytes: Long?,
    dark: Boolean,
) {
    val used = today.total
    val level = DataUsageLimit.level(used, limitBytes)
    val fraction = DataUsageLimit.fraction(used, limitBytes)
    val percent = (fraction * 100).toInt()
    val reduced = rememberReducedMotion()
    val barFraction = rememberAnimatedFloatState(
        target = fraction.coerceIn(0f, 1f),
        label = "dataUsageBar",
        stiffness = 320f,
    )
    val levelColor by animateColorAsState(
        targetValue = when (level) {
            DataUsageLimit.Level.REACHED -> HomeTokens.Danger
            DataUsageLimit.Level.WARNING -> RouteAmber
            DataUsageLimit.Level.NONE -> HomeTokens.Accent
        },
        animationSpec = motionSpec(reduced, stiffness = 420f),
        label = "dataUsageLevel",
    )

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp)
            .softAppear(delayMillis = 255, rise = 10.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(routeCardBg(dark))
            .border(1.dp, routeHairline(dark), RoundedCornerShape(32.dp))
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.DataUsage, null,
                tint = levelColor, modifier = Modifier.size(19.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.data_today_title),
                color = routeInk(dark), fontSize = 15.sp, lineHeight = 20.sp,
                fontWeight = FontWeight.Bold, softWrap = true,
                modifier = Modifier.weight(1f),
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    Format.bytes(used),
                    color = routeInk(dark), fontSize = 17.sp, lineHeight = 22.sp,
                    fontWeight = FontWeight.ExtraBold, softWrap = false,
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        // Download / upload split of the same real counters.
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            UsageSplitCell(
                label = stringResource(R.string.data_download),
                value = Format.bytes(today.rx),
                down = true, dark = dark, modifier = Modifier.weight(1f),
            )
            UsageSplitCell(
                label = stringResource(R.string.data_upload),
                value = Format.bytes(today.tx),
                down = false, dark = dark, modifier = Modifier.weight(1f),
            )
        }

        if (limitBytes != null) {
            Spacer(Modifier.height(14.dp))
            // Progress toward the cap; width glides as counters tick.
            Box(
                Modifier.fillMaxWidth().height(10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(routeHairline(dark)),
            ) {
                Box(
                    Modifier.fillMaxWidth(barFraction.value.coerceIn(0f, 1f))
                        .height(10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            Brush.horizontalGradient(
                                listOf(HomeTokens.Accent, levelColor),
                            ),
                        ),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Ltr,
                ) {
                    Text(
                        stringResource(
                            R.string.data_usage_of_limit_fmt,
                            Format.bytes(used), Format.bytes(limitBytes), percent,
                        ),
                        color = routeMuted(dark), fontSize = 12.sp,
                        lineHeight = 17.sp, fontWeight = FontWeight.SemiBold,
                        softWrap = true, modifier = Modifier.weight(1f),
                    )
                }
                if (level == DataUsageLimit.Level.NONE) {
                    Text(
                        stringResource(
                            R.string.data_usage_remaining_fmt,
                            Format.bytes((limitBytes - used).coerceAtLeast(0L)),
                        ),
                        color = routeMuted(dark), fontSize = 12.sp,
                        lineHeight = 17.sp, softWrap = true,
                    )
                }
            }
            if (level != DataUsageLimit.Level.NONE) {
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(levelColor.copy(alpha = if (dark) 0.18f else 0.12f))
                        .border(1.dp, levelColor.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.WarningAmber, null,
                        tint = levelColor, modifier = Modifier.size(19.dp),
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        text = if (level == DataUsageLimit.Level.REACHED) {
                            stringResource(
                                R.string.data_usage_reached_fmt,
                                Format.bytes(used), Format.bytes(limitBytes),
                            )
                        } else {
                            stringResource(
                                R.string.data_usage_warning_fmt,
                                percent, Format.bytes(limitBytes),
                            )
                        },
                        color = routeInk(dark), fontSize = 13.sp, lineHeight = 18.sp,
                        fontWeight = FontWeight.SemiBold, softWrap = true,
                    )
                }
            }
        } else {
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(
                    if (limitMode == DailyDataLimitMode.UNLIMITED) {
                        R.string.data_usage_no_limit_unlimited
                    } else {
                        R.string.data_usage_no_limit_off
                    },
                ),
                color = routeMuted(dark), fontSize = 12.sp, lineHeight = 17.sp,
                softWrap = true,
            )
        }
    }
}

@Composable
private fun UsageSplitCell(
    label: String,
    value: String,
    down: Boolean,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.heightIn(min = 48.dp)
            .clip(RoundedCornerShape(50))
            .background(if (dark) Color(0xFF161B22) else Color(0xFFEEF1F5))
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (down) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
            null, tint = HomeTokens.Accent, modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(7.dp))
        Column {
            Text(
                label, color = routeMuted(dark), fontSize = 11.sp,
                lineHeight = 15.sp, softWrap = true,
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    value, color = routeInk(dark), fontSize = 13.sp,
                    lineHeight = 17.sp, fontWeight = FontWeight.Bold,
                    softWrap = false,
                )
            }
        }
    }
}
