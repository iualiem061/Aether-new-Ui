package com.aethergui.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.aethergui.app.ui.motion.ambientFps
import com.aethergui.app.ui.motion.rememberCappedBreath
import com.aethergui.app.ui.motion.rememberCappedPhase
import com.aethergui.app.ui.motion.rememberDeviceTier
import com.aethergui.app.ui.motion.rememberReducedMotion
import kotlin.math.sin

/**
 * Aether Tide — the v1.1.6 navigation backdrop, the user's ask:
 * «لایه بک زیر ناوبری … یا حذف کن یا خلاقانه‌تر کن، حرفه‌ای، بعنوان ناوبری
 * جدید اضافه کن» — the plain gradient under the floating bar was dead
 * weight; the previous build's quiet wave was right but too faint. So the
 * dead layer is GONE and in its place the navigation now carries its own
 * living water:
 *
 *  - two layered tide bands rise from the bottom edge of the screen, one
 *    in the accent hue, one in the tertiary hue, drifting in opposite
 *    directions on slow, coprime laps (they never loop visibly);
 *  - a soft glow pool hugs the bottom behind the glass island - depth,
 *    not decoration;
 *  - the tide's signature: a crest light, a small luminous bloom riding
 *    the top of the first wave, that GLIDES to whichever tab the person
 *    picks - the same traveling-light idea as the hero's wave, so the
 *    navigation and the connect hero finally speak one language;
 *  - connected, the water warms: the bands lean toward the tertiary hue,
 *    the pool breathes on the capped ambient clock, the crest light
 *    brightens. Disconnected, everything settles quiet and cool.
 *
 * Cost discipline (the v1.1.6 lightness contract): ONE drawBehind, two
 * sampled paths (~28 points each), three gradients, zero blur, zero extra
 * layers, phases advanced on the SAME frame-capped ambient clock as every
 * other loop (60/30/20 fps by device tier) - and a single still frame
 * under reduced motion. The tide never redraws faster than the tier can
 * afford.
 */
@Composable
fun NavTideBackdrop(
    tabCount: Int,
    selectedIndex: Int,
    connected: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val tier = rememberDeviceTier()
    val reduced = rememberReducedMotion()
    val fps = tier.ambientFps

    // Two coprime laps: the pair of crests takes 247s to realign, so the
    // water never reads as a loop.
    val tA = rememberCappedPhase(13_000, active = !reduced, fps = fps)
    val tB = rememberCappedPhase(19_000, active = !reduced, fps = fps)
    // The pool's breathing exists only while the tunnel is up.
    val breath = rememberCappedBreath(4_400, active = connected && !reduced, fps = fps)

    // The crest light glides to the selected tab (a soft, weighty spring -
    // never a bounce). RTL mirrors the fraction so the light lands under
    // the same pill the finger pressed.
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val target = ((selectedIndex.coerceIn(0, tabCount.coerceAtLeast(1) - 1) + 0.5f) /
        tabCount.coerceAtLeast(1))
    val crest = if (rtl) 1f - target else target
    val crestX by animateFloatAsState(
        targetValue = crest,
        animationSpec = if (reduced) {
            snap()
        } else {
            spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessLow)
        },
        label = "tide-crest-x",
    )

    val boost = if (connected) 1.25f else 1f
    val waveA = scheme.primary.copy(alpha = ((if (dark) 0.20f else 0.15f)) * boost)
    val waveB = scheme.tertiary.copy(alpha = ((if (dark) 0.13f else 0.10f)) * boost)
    val poolColor = lerp(scheme.primary, scheme.tertiary, if (connected) 0.30f else 0.0f)
        .copy(alpha = ((if (dark) 0.13f else 0.10f) + if (connected) 0.05f * breath else 0f))
    val crestColor = lerp(scheme.primary, Color.White, if (dark) 0.35f else 0.15f)
        .copy(alpha = (if (connected) 0.34f else 0.20f) + 0.10f * breath)

    modifier.drawBehind {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@drawBehind
        val twoPi = (2f * Math.PI).toFloat()

        // 1. The glow pool: depth behind the island, hugging the bottom.
        val poolR = h * 0.95f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(poolColor, Color.Transparent),
                center = Offset(w * 0.5f, h),
                radius = poolR,
            ),
            radius = poolR,
            center = Offset(w * 0.5f, h),
        )

        // 2. The two tide bands. Sampled at ~26 points - the sine cost of a
        //    slow swell, nothing more. Each band fades upward from its
        //    crest so the water dissolves before it reaches the page.
        fun tide(
            baseY: Float,
            amp: Float,
            freq: Float,
            phase: Float,
            color: Color,
        ) {
            val step = w / 26f
            val path = Path().apply {
                moveTo(0f, baseY + amp * sin(phase))
                var x = 0f
                while (x <= w) {
                    lineTo(x, baseY + amp * sin(x / w * freq * twoPi + phase))
                    x += step
                }
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(
                path,
                Brush.verticalGradient(
                    colors = listOf(color, Color.Transparent),
                    startY = baseY - amp,
                    endY = h,
                ),
            )
        }
        tide(
            baseY = h * 0.46f,
            amp = h * 0.10f,
            freq = 1.7f,
            phase = tA * twoPi,
            color = waveA,
        )
        tide(
            baseY = h * 0.55f,
            amp = h * 0.085f,
            freq = 2.3f,
            phase = -tB * twoPi,
            color = waveB,
        )

        // 3. The crest light: the traveling bloom on the first wave's back,
        //    parked over the selected tab.
        val cx = w * crestX
        val cy = h * 0.46f + h * 0.10f * sin(tA * twoPi)
        val crestR = h * 0.34f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(crestColor, Color.Transparent),
                center = Offset(cx, cy),
                radius = crestR,
            ),
            radius = crestR,
            center = Offset(cx, cy),
        )
    }
}
