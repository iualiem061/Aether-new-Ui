package com.aethergui.app.widget

import android.content.Context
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
import androidx.compose.ui.graphics.Color
import com.aethergui.app.MainActivity
import com.aethergui.app.R
import com.aethergui.app.util.Format

/**
 * «Aether Board» - the 4x2 full dashboard: the header (status dot + word,
 * the active profile, the public IP), the body (the live session Chronometer,
 * the current TCP ping, the session's usage totals) and the big connect bar
 * at the foot. The bar toggles through the same path as the tile; a tap on
 * the stats opens the app.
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
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(colors.widgetBackground)
                .cornerRadius(24.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            // Header: dot + status word, then the profile, then the IP.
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
                Text(
                    snap.ip ?: "-",
                    style = TextStyle(color = colors.onSurfaceVariant, fontSize = 11.sp),
                )
            }
            Spacer(GlanceModifier.height(10.dp))

            // Body: the three metric columns; the session clock is the
            // system Chronometer (free ticking, battery-neutral).
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .clickable(actionStartActivity<MainActivity>()),
                verticalAlignment = Alignment.Vertical.CenterVertically,
            ) {
                // 1. Session clock.
                Column(
                    modifier = GlanceModifier.defaultWeight(),
                    horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
                ) {
                    Text(
                        context.getString(R.string.widget_session),
                        style = TextStyle(color = colors.onSurfaceVariant, fontSize = 10.sp),
                    )
                    Spacer(GlanceModifier.height(2.dp))
                    if (snap.connected) {
                        AndroidRemoteViews(WidgetKit.chronoViews(context, snap.startedAt))
                    } else {
                        Text(
                            "-",
                            style = TextStyle(color = colors.onSurface, fontSize = 12.sp),
                        )
                    }
                }
                // 2. Current TCP ping through the tunnel.
                Column(
                    modifier = GlanceModifier.defaultWeight(),
                    horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
                ) {
                    Text(
                        context.getString(R.string.speed_test_phase_ping),
                        style = TextStyle(color = colors.onSurfaceVariant, fontSize = 10.sp),
                    )
                    Spacer(GlanceModifier.height(2.dp))
                    Text(
                        snap.pingMs?.let { "$it ms" } ?: "-",
                        style = TextStyle(color = colors.onSurface, fontSize = 12.sp),
                    )
                }
                // 3. Session usage, down / up.
                Column(
                    modifier = GlanceModifier.defaultWeight(),
                    horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
                ) {
                    Text(
                        context.getString(R.string.widget_usage_label),
                        style = TextStyle(color = colors.onSurfaceVariant, fontSize = 10.sp),
                    )
                    Spacer(GlanceModifier.height(2.dp))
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
            Spacer(GlanceModifier.height(12.dp))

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
