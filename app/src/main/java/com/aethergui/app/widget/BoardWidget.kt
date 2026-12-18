package com.aethergui.app.widget

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.aethergui.app.MainActivity
import com.aethergui.app.R
import com.aethergui.app.util.Format

/**
 * «Aether Board» - the 4x2 full dashboard, v1.1.1 refresh: the header (status
 * dot + word, the active profile, the exit-country badge, the public IP) over
 * the brand accent line, the body as THREE TONAL METRIC TILES (the session
 * Chronometer, the current TCP ping, the session usage - each in its soft
 * rounded cell) and the big connect bar at the foot. The bar toggles through
 * the same path as the tile; a tap on the stats opens the app.
 */
object BoardWidget : BaseAetherWidget() {

    override val sizeMode = SizeMode.Responsive(
        setOf(
            DpSize(250.dp, 100.dp),
            DpSize(320.dp, 110.dp),
            DpSize(400.dp, 130.dp),
        ),
    )

    @androidx.compose.runtime.Composable
    override fun Content(context: Context, snap: WidgetKit.Snapshot) {
        val colors = GlanceTheme.colors
        // The tonal tile ink: a whisper of the foreground over the card -
        // white-over-ink in the dark shade, ink-over-paper in the light one.
        val dark = WidgetKit.isSystemDark(context)
        val cellBg = ColorProvider(if (dark) Color(0x16FFFFFF) else Color(0x12000000))
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(colors.widgetBackground)
                .cornerRadius(24.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            // Header: dot + status word, then the profile, the exit badge
            // and the IP - one tap opens the app.
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .clickable(actionStartActivity<MainActivity>()),
                verticalAlignment = Alignment.Vertical.CenterVertically,
            ) {
                StatusDot(snap, colors)
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    WidgetKit.statusWord(context, snap),
                    style = TextStyle(
                        color = colors.onSurface,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
                Spacer(GlanceModifier.width(8.dp))
                Text(
                    snap.profileName,
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(color = colors.onSurfaceVariant, fontSize = 11.sp),
                )
                ExitBadge(snap, colors)
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    snap.ip ?: "-",
                    style = TextStyle(color = colors.onSurfaceVariant, fontSize = 11.sp),
                )
            }
            Spacer(GlanceModifier.height(6.dp))
            // The brand accent line - the pack's one ornament.
            AccentLine(colors)
            Spacer(GlanceModifier.height(8.dp))

            // Body: three tonal metric tiles; the session clock is the
            // system Chronometer (free ticking, battery-neutral).
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .clickable(actionStartActivity<MainActivity>()),
                verticalAlignment = Alignment.Vertical.CenterVertically,
            ) {
                MetricCell(
                    GlanceModifier.defaultWeight(),
                    cellBg,
                    context.getString(R.string.widget_session),
                    colors,
                ) {
                    if (snap.connected) {
                        AndroidRemoteViews(WidgetKit.chronoViews(context, snap.startedAt))
                    } else {
                        Text(
                            "-",
                            style = TextStyle(color = colors.onSurface, fontSize = 12.sp),
                        )
                    }
                }
                Spacer(GlanceModifier.width(6.dp))
                MetricCell(
                    GlanceModifier.defaultWeight(),
                    cellBg,
                    context.getString(R.string.speed_test_phase_ping),
                    colors,
                ) {
                    Text(
                        snap.pingMs?.let { "$it ms" } ?: "-",
                        style = TextStyle(
                            color = if (snap.pingMs != null) colors.primary else colors.onSurface,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                }
                Spacer(GlanceModifier.width(6.dp))
                MetricCell(
                    GlanceModifier.defaultWeight(),
                    cellBg,
                    context.getString(R.string.widget_usage_label),
                    colors,
                ) {
                    val usage = if (snap.connected) {
                        context.getString(
                            R.string.widget_usage,
                            Format.bytes(snap.rx),
                            Format.bytes(snap.tx),
                        )
                    } else {
                        "-"
                    }
                    Text(
                        usage,
                        style = TextStyle(color = colors.onSurface, fontSize = 12.sp),
                    )
                }
            }
            Spacer(GlanceModifier.height(10.dp))

            // The big connect bar - the same toggle as every other surface.
            Box(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .background(statusColor(snap, colors))
                    .cornerRadius(20.dp)
                    .clickable(knobAction(snap)),
                contentAlignment = Alignment.Center,
            ) {
                val actionWord = context.getString(
                    if (snap.connected || snap.connecting) {
                        R.string.notif_action_disconnect
                    } else {
                        R.string.notif_action_connect
                    },
                )
                Text(
                    actionWord,
                    style = TextStyle(
                        color = when {
                            snap.connecting -> ColorProvider(Color(0xFF231A00))
                            snap.connected -> colors.onPrimary
                            else -> colors.onSurface
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
            }
        }
    }
}

/** The launcher receiver of the Board. */
class BoardWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = BoardWidget
}
