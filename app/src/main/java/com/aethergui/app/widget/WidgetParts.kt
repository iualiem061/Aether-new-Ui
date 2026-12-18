package com.aethergui.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.background
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.color.ColorProviders
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.aethergui.app.MainActivity
import com.aethergui.app.R

/**
 * The shared visual parts of the widget pack: the toggle knob, the status
 * dot, the metric column and the health strip. One language across all five
 * widgets - tonal rounded surfaces, the app's own monochrome glyph as the
 * connect knob, and the three honest status colours (accent connected /
 * amber connecting / neutral outline off).
 *
 * Glance cannot tint vectors at render time, so the knob swaps between two
 * pre-tinted glyph drawables (the white brand glyph and its dark twin)
 * picked for the system shade - always legible on the accent, the amber and
 * the outline alike.
 */

/** The amber the connecting state wears, fixed by the pack's spec. */
val CONNECTING_AMBER = Color(0xFFF5B840)

/** The parameter key the consent hand-off opens the app with. */
private val KEY_CONNECT = ActionParameters.Key<Boolean>("connect")

@Composable
fun statusColor(snap: WidgetKit.Snapshot, colors: ColorProviders): ColorProvider = when {
    snap.connected -> colors.primary
    snap.connecting -> ColorProvider(CONNECTING_AMBER)
    else -> colors.outline
}

/** The right pre-tinted glyph for the knob's current background. */
private fun glyphRes(context: Context, snap: WidgetKit.Snapshot): Int {
    val dark = WidgetKit.isSystemDark(context)
    return when {
        snap.connected -> if (dark) R.drawable.widget_glyph_dark else R.drawable.ic_aether_glyph
        snap.connecting -> R.drawable.widget_glyph_dark
        else -> if (dark) R.drawable.ic_aether_glyph else R.drawable.widget_glyph_dark
    }
}

/**
 * The round connect/disconnect knob. Before the one-time VPN consent it
 * becomes the safe hand-off instead: it opens the app (an activity is the
 * only surface that may show the system dialog) - exactly like the tile.
 */
@Composable
fun ToggleKnob(
    context: Context,
    snap: WidgetKit.Snapshot,
    colors: ColorProviders,
    size: Dp,
) {
    val bg = statusColor(snap, colors)
    val word = WidgetKit.statusWord(context, snap)
    Box(
        modifier = GlanceModifier
            .size(size)
            .background(bg)
            .cornerRadius(size)
            .clickable(knobAction(snap)),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(glyphRes(context, snap)),
            contentDescription = word,
        )
    }
}

/** Toggle, or the consent hand-off when the VPN dialog has not passed yet. */
fun knobAction(snap: WidgetKit.Snapshot): Action = if (snap.vpnPrepared) {
    actionRunCallback<WidgetToggleAction>()
} else {
    actionStartActivity<MainActivity>(parameters = actionParametersOf(KEY_CONNECT to true))
}

/** The small status dot of the pack's shared language. */
@Composable
fun StatusDot(snap: WidgetKit.Snapshot, colors: ColorProviders) {
    Box(
        GlanceModifier
            .size(10.dp)
            .background(statusColor(snap, colors))
            .cornerRadius(10.dp),
    ) {}
}

/** One quiet label/value column of the Board/Pulse body. */
@Composable
fun RowScope.MetricColumn(
    label: String,
    value: String,
    colors: ColorProviders,
    emphasized: Boolean = false,
) {
    Column(
        modifier = GlanceModifier.defaultWeight(),
        horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
    ) {
        Text(
            label,
            style = TextStyle(color = colors.onSurfaceVariant, fontSize = 10.sp),
        )
        Spacer(GlanceModifier.height(2.dp))
        Text(
            value,
            style = TextStyle(
                color = colors.onSurface,
                fontSize = if (emphasized) 13.sp else 12.sp,
                fontWeight = FontWeight.Medium,
            ),
        )
    }
}

/**
 * The 24-slot health strip of Pulse: one mini bar per hour, green >=95%
 * uptime, amber 50-95%, red <50%, quiet grey when the hour had no session.
 * Rendered from the SAME HealthLog journal the Stats card reads.
 */
@Composable
fun HealthStrip(slots: List<com.aethergui.app.core.HealthLog.HourSlot>, tall: Boolean = false) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().height(if (tall) 10.dp else 6.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        slots.forEach { slot ->
            Box(
                GlanceModifier
                    .defaultWeight()
                    .height(if (tall) 10.dp else 6.dp)
                    .padding(horizontal = 0.5.dp)
                    .background(
                        ColorProvider(WidgetKit.healthColor(slot.uptime, slot.hadSession)),
                    )
                    .cornerRadius(2.dp),
            ) {}
        }
    }
}

/** Every widget's still-frame composition root: theme + one capture. */
abstract class BaseAetherWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snap = WidgetKit.capture(context)
        provideContent {
            GlanceTheme(colors = WidgetKit.colorProviders(context)) {
                Content(context, snap)
            }
        }
    }

    /** The widget's own still frame, rendered inside the widget theme. */
    @Composable
    abstract fun Content(context: Context, snap: WidgetKit.Snapshot)
}

/** Pushes one widget to every instance of it (WidgetKit uses this). */
suspend fun GlanceAppWidget.push(context: Context) {
    runCatching { updateAll(context.applicationContext) }
}
