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
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle

/**
 * «Aether Orbit» - the 2x2 creative one: the big round connect button in the
 * centre with the accent ring around it while connected (the ring drawn as
 * nested tonal circles - a filled halo with the widget's own background cut
 * back out), the indeterminate RemoteViews ProgressBar spinning around the
 * knob while connecting (the one animation widgets are allowed), the status
 * word and the live session Chronometer beneath.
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
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            // The orbit: ring + knob, one overlapping stack.
            Box(
                modifier = GlanceModifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                if (snap.connected) {
                    // The filled accent halo, with the widget's background
                    // cut back out - the "solid ring" of the spec.
                    Box(
                        GlanceModifier
                            .size(84.dp)
                            .background(colors.primary)
                            .cornerRadius(42.dp),
                    ) {}
                    Box(
                        GlanceModifier
                            .size(74.dp)
                            .background(colors.widgetBackground)
                            .cornerRadius(37.dp),
                    ) {}
                }
                if (snap.connecting) {
                    // The legal RemoteViews animation: the indeterminate
                    // spinner riding around the knob.
                    AndroidRemoteViews(WidgetKit.connectingViews(context))
                }
                ToggleKnob(context, snap, colors, size = 56.dp)
            }
            Spacer(GlanceModifier.height(4.dp))
            Text(
                WidgetKit.statusWord(context, snap),
                style = TextStyle(
                    color = colors.onSurface,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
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
