package com.aethergui.app.widget

import android.content.Context
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.Text
import androidx.glance.text.TextStyle

/**
 * «Aether Pill» - the 2x1 pure toggle: the round knob and one status word,
 * nothing else. The most minimal member of the pack.
 */
object PillWidget : BaseAetherWidget() {

    @androidx.compose.runtime.Composable
    override fun Content(context: Context, snap: WidgetKit.Snapshot) {
        val colors = GlanceTheme.colors
        Row(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(colors.widgetBackground)
                .cornerRadius(28.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            ToggleKnob(context, snap, colors, size = 40.dp)
            Spacer(GlanceModifier.width(10.dp))
            Text(
                WidgetKit.statusWord(context, snap),
                style = TextStyle(
                    color = colors.onSurface,
                    fontSize = 13.sp,
                ),
            )
        }
    }
}

/** The launcher receiver of the Pill. */
class PillWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = PillWidget
}
