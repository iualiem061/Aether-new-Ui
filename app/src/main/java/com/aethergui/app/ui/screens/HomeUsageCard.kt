package com.aethergui.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aethergui.app.R
import com.aethergui.app.core.DailyDataLimitMode
import com.aethergui.app.core.DataUsageLimit
import com.aethergui.app.core.DayUsage
import com.aethergui.app.ui.components.premiumEdge
import com.aethergui.app.ui.components.premiumFinish
import com.aethergui.app.ui.motion.motionSpec
import com.aethergui.app.ui.motion.rememberAnimatedFloatState
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.motion.softAppear
import com.aethergui.app.util.Format

private fun usageInk(dark: Boolean) = if (dark) Color.White else Color(0xFF0B0D10)
private fun usageMuted(dark: Boolean) = if (dark) Color(0xFF9A9A9A) else Color(0xFF5B6472)
private fun usageCardBg(dark: Boolean) = if (dark) Color(0xFF111111) else Color.White
private fun usageHairline(dark: Boolean) = if (dark) Color(0xFF222222) else Color(0xFFE4E9F1)
private val UsageAmber = Color(0xFFF59E0B)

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
    onClick: () -> Unit = {},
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
            DataUsageLimit.Level.WARNING -> UsageAmber
            DataUsageLimit.Level.NONE -> HomeTokens.Accent
        },
        animationSpec = motionSpec(reduced, stiffness = 420f),
        label = "dataUsageLevel",
    )

    val openStatsLabel = stringResource(R.string.home_usage_open_stats)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp)
            .softAppear(delayMillis = 255, rise = 10.dp)
            .clip(RoundedCornerShape(32.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = openStatsLabel }
            .background(usageCardBg(dark))
            .premiumFinish(RoundedCornerShape(32.dp))
            .premiumEdge(RoundedCornerShape(32.dp))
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
                color = usageInk(dark), fontSize = 15.sp, lineHeight = 20.sp,
                fontWeight = FontWeight.Bold, softWrap = true,
                modifier = Modifier.weight(1f),
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    Format.bytes(used),
                    color = usageInk(dark), fontSize = 17.sp, lineHeight = 22.sp,
                    fontWeight = FontWeight.ExtraBold, softWrap = false,
                )
            }
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight, null,
                tint = usageMuted(dark), modifier = Modifier.size(20.dp),
            )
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
                    .background(usageHairline(dark)),
            ) {
                Box(
                    Modifier.fillMaxWidth(barFraction.value.coerceIn(0f, 1f))
                        .height(10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            Brush.horizontalGradient(
                                listOf(if (com.aethergui.app.ui.theme.LocalNoir.current) Color.White else HomeTokens.Accent, levelColor),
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
                        color = usageMuted(dark), fontSize = 12.sp,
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
                        color = usageMuted(dark), fontSize = 12.sp,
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
                        color = usageInk(dark), fontSize = 13.sp, lineHeight = 18.sp,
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
                color = usageMuted(dark), fontSize = 12.sp, lineHeight = 17.sp,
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
            .background(if (dark) Color(0xFF1A1A1A) else Color(0xFFEEF1F5))
            .premiumFinish(RoundedCornerShape(50), strength = 0.8f)
            .premiumEdge(RoundedCornerShape(50), strength = 0.55f)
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
                label, color = usageMuted(dark), fontSize = 11.sp,
                lineHeight = 15.sp, softWrap = true,
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    value, color = usageInk(dark), fontSize = 13.sp,
                    lineHeight = 17.sp, fontWeight = FontWeight.Bold,
                    softWrap = false,
                )
            }
        }
    }
}
