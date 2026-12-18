package com.aethergui.app.widget

import android.content.Context
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle

/**
 * «Aether Orbit» - the 2x2 creative one, v1.1.1 refresh: the big round
 * connect button in the centre wrapped in a LAYERED orbit - three
 * concentric accent rings (6dp each, separated by background cut-outs)
 * while connected, the legal RemoteViews indeterminate spinner riding
 * around the knob while connecting, and under it the status word, the
 * exit-country badge and the live session Chronometer.
 */
object OrbitWidget : BaseAetherWidget() {

    @androidx.compose.runtime.Composable
    override fun Content(context: Context, snap: WidgetKit.Snapshot) {
        val colors = GlanceTheme.colors
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(colors.widgetBackground)
                .cornerRadius(28.dp)
                .padding(vertical = 10.dp),
            horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            // The layered orbit: three accent rings + knob, one stack.
            Box(
                modifier = GlanceModifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                if (snap.connected) {
                    // Ring 1 (outermost) - full accent disc...
                    Box(
                        GlanceModifier
                            .size(88.dp)
                            .background(colors.primary)
                            .cornerRadius(44.dp),
                    ) {}
                    // ...cut back out...
                    Box(
                        GlanceModifier
                            .size(76.dp)
                            .background(colors.widgetBackground)
                            .cornerRadius(38.dp),
                    ) {}
                    // Ring 2...
                    Box(
                        GlanceModifier
                            .size(70.dp)
                            .background(colors.primary)
                            .cornerRadius(35.dp),
                    ) {}
                    // ...cut out again...
                    Box(
                        GlanceModifier
                            .size(58.dp)
                            .background(colors.widgetBackground)
                            .cornerRadius(29.dp),
                    ) {}
                    // Ring 3 - the innermost halo hugging the knob.
                    Box(
                        GlanceModifier
                            .size(58.dp)
                            .background(colors.primary)
                            .cornerRadius(29.dp),
                    ) {}
                }
                if (snap.connecting) {
                    // The legal RemoteViews animation: the indeterminate
                    // spinner riding around the knob.
                    AndroidRemoteViews(WidgetKit.connectingViews(context))
                }
                ToggleKnob(context, snap, colors, size = 48.dp)
            }
            Spacer(GlanceModifier.height(4.dp))
            Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                Text(
                    WidgetKit.statusWord(context, snap),
                    style = TextStyle(
                        color = colors.onSurface,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                )
                Spacer(GlanceModifier.width(6.dp))
                ExitBadge(snap, colors)
            }
            if (snap.connected) {
                Spacer(GlanceModifier.height(2.dp))
                AndroidRemoteViews(WidgetKit.chronoViews(context, snap.startedAt))
            }
        }
    }
}

/** The launcher receiver of the Orbit. */
class OrbitWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = OrbitWidget
}
