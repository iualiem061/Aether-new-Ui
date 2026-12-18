package com.aethergui.app.widget

import android.content.Context
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle

/**
 * «Aether Nano» - the 4x1 strip for the person who wants nothing but a slim
 * bar beside the clock: the status dot, the active profile's name, the live
 * session clock (a system Chronometer - the app process can be dead and it
 * still ticks) and the round connect knob at the end of the row.
 */
object NanoWidget : BaseAetherWidget() {

    override val sizeMode = SizeMode.Responsive(
        setOf(
            DpSize(180.dp, 40.dp),
            DpSize(250.dp, 40.dp),
            DpSize(320.dp, 40.dp),
        ),
    )

    @androidx.compose.runtime.Composable
    override fun Content(context: Context, snap: WidgetKit.Snapshot) {
        val colors = GlanceTheme.colors
        Row(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(colors.widgetBackground)
                .cornerRadius(20.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            StatusDot(snap, colors)
            Spacer(GlanceModifier.width(8.dp))
            Text(
                snap.profileName,
                modifier = GlanceModifier.defaultWeight(),
                style = TextStyle(
                    color = colors.onSurface,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
            if (snap.connected) {
                Spacer(GlanceModifier.width(6.dp))
                AndroidRemoteViews(WidgetKit.chronoViews(context, snap.startedAt))
            }
            Spacer(GlanceModifier.width(10.dp))
            ToggleKnob(context, snap, colors, size = 34.dp)
        }
    }
}

/** The launcher receiver of the Nano strip. */
class NanoWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = NanoWidget
}
