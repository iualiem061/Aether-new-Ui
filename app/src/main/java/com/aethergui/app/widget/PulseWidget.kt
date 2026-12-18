package com.aethergui.app.widget

import android.content.Context
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.aethergui.app.core.HealthLog

/**
 * «Aether Pulse» - the 4x3 command centre: the whole Board (header, body
 * metrics, the big connect bar) PLUS the 24-hour health strip from the same
 * HealthLog journal the Stats card reads (hidden while there is nothing to
 * show - never a fake row) and the smart proxy-vs-direct verdict beneath.
 */
object PulseWidget : BaseAetherWidget() {

    override val sizeMode = SizeMode.Responsive(
        setOf(
            DpSize(250.dp, 180.dp),
            DpSize(320.dp, 220.dp),
            DpSize(400.dp, 260.dp),
        ),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snap = WidgetKit.capture(context)
        // The health journal read happens once per repaint - the strip is a
        // still frame, like everything else in the pack.
        val health = runCatching { HealthLog.snapshot(context, 24) }.getOrNull()
        provideContent {
            GlanceTheme(colors = WidgetKit.colorProviders(context)) {
                Frame(context, snap, health)
            }
        }
    }

    @androidx.compose.runtime.Composable
    override fun Content(context: Context, snap: WidgetKit.Snapshot) {
        // The real frame comes through provideGlance's three-arg path.
        Frame(context, snap, null)
    }

    @androidx.compose.runtime.Composable
    private fun Frame(
        context: Context,
        snap: WidgetKit.Snapshot,
        health: HealthLog.HealthSnapshot?,
    ) {
        val colors = GlanceTheme.colors
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .padding(bottom = 6.dp),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            // The Board's whole composition rides on top.
            BoardWidget.Content(context, snap)
            Spacer(GlanceModifier.height(8.dp))

            // The 24-hour health strip - only when the journal has anything.
            val slots = health?.slots
            if (slots != null && health.hasData) {
                HealthStrip(slots, tall = false)
            }
            // The smart verdict line - only when it could be measured.
            snap.verdict?.let { verdict ->
                Spacer(GlanceModifier.height(6.dp))
                Text(
                    verdict,
                    style = TextStyle(color = colors.onSurfaceVariant, fontSize = 10.sp),
                )
            }
        }
    }
}

/** The launcher receiver of the Pulse. */
class PulseWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = PulseWidget
}
