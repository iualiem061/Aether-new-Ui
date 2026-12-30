package com.aethergui.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import com.aethergui.app.ui.motion.motionSpec
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.motion.accordionEnter
import com.aethergui.app.ui.motion.accordionExit
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.R
import com.aethergui.app.core.AetherProcess
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.CorePhase
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.softPressed
import com.aethergui.app.ui.theme.AetherTextStyles

/**
 * v1.0.23, the user's ask: a clean box on the Logs page - separate from the
 * raw log - that says, in the app's selected language and in SIMPLE words,
 * what is going on: why the connection is not up, what the engine is doing
 * right now, what just failed and what the app did about it.
 *
 * The raw core log stays untouched above/below; this box is the translation
 * layer: the current connection state leads, then the newest notable events
 * (newest first, at most five) mapped from the core's own lines into one
 * honest sentence each. No guessing, no optimism - only what the log says.
 */
object PlainStatus {

    /** One plain-language line, newest first. */
    fun explanations(context: android.content.Context): List<String> {
        val res = mutableListOf<String>()
        val state = ConnectionManager.state.value
        val phase = AetherProcess.phase.value

        // The leading line: the state itself, in simple words.
        res += when (state) {
            ConnectionState.CONNECTED ->
                // Never claim traffic flows on state alone: only the
                // health monitor's real HTTP proof earns that sentence.
                if (ConnectionManager.tunnelAlive.value) {
                    context.getString(R.string.plain_state_connected)
                } else {
                    context.getString(R.string.plain_state_connecting)
                }
            ConnectionState.CONNECTING -> context.getString(R.string.plain_state_connecting)
            ConnectionState.DISCONNECTING -> context.getString(R.string.plain_state_disconnecting)
            ConnectionState.ERROR -> context.getString(R.string.plain_state_error)
            else -> context.getString(R.string.plain_state_off)
        }
        // While connecting, the phase adds the "what is it doing now" line.
        if (state == ConnectionState.CONNECTING) {
            res += when (phase) {
                CorePhase.SCANNING -> context.getString(R.string.plain_phase_scanning)
                CorePhase.REGISTERING -> context.getString(R.string.plain_phase_registering)
                CorePhase.HANDSHAKE -> context.getString(R.string.plain_phase_handshake)
                CorePhase.READY -> context.getString(R.string.plain_phase_ready)
                else -> context.getString(R.string.plain_phase_starting)
            }
        }
        // The failure the user can see on Home, translated once more here.
        ConnectionManager.errorHint.value?.let { hint ->
            if (state == ConnectionState.ERROR) res += hint
        }

        // The newest notable core events, newest first, each mapped to one
        // sentence. Scanning the tail of the ring buffer keeps the box about
        // NOW, not about yesterday's session.
        val lines = AetherProcess.logSnapshot().takeLast(120).reversed()
        for (line in lines) {
            val l = line.lowercase()
            val said = when {
                "internet is back; reconnecting" in l -> R.string.plain_resumed
                "no usable masque gateway" in l || "no usable warp endpoint" in l ||
                    "no usable wireguard endpoint" in l -> R.string.plain_no_gateway
                "socks port" in l && "busy" in l -> R.string.plain_port_busy
                "previous core still alive" in l -> R.string.plain_force_stop
                "reaping orphaned core" in l -> R.string.plain_reaped
                "never verified" in l && "retrying once" in l -> R.string.plain_peer_fallback
                "exit landed in ir" in l -> R.string.plain_exit_ir
                "no foreign exit found" in l -> R.string.plain_no_foreign
                "health check missed" in l -> R.string.plain_health_miss
                "tunnel stopped carrying traffic" in l -> R.string.plain_tunnel_dead
                "watchdog: relaunching" in l -> R.string.plain_watchdog
                "network changed and the tunnel stopped" in l -> R.string.plain_net_switch
                "core exited with code" in l -> R.string.plain_core_exit
                "scan mode=" in l -> R.string.plain_phase_scanning
                else -> null
            }
            if (said != null) {
                val sentence = context.getString(said)
                if (res.none { it == sentence }) res += sentence
            }
            if (res.size >= 6) break
        }
        return res
    }
}

/**
 * The collapsible card itself. Collapsed: the one leading line (what is
 * happening now). Expanded: every mapped sentence, newest first, with the
 * same bounded-height rule the v1.0.23 crash fix teaches - ALWAYS cap before
 * scrolling.
 *
 * v1.0.24, the user's bug: the header was drawn as if tappable but carried
 * NO click handler at all - tapping the card did nothing and the story stayed
 * hidden. The whole header row now toggles (with the soft press answer and
 * its haptic), the sheet grows/shrinks with animateContentSize so the open
 * and close read as one smooth motion, and the chevron already spins.
 */
@Composable
fun PlainStatusBox(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val haptic = rememberHaptics()
    var expanded by rememberSaveable { mutableStateOf(false) }
    val headerInteraction = remember { MutableInteractionSource() }
    // Re-derive on every log tick + state change; cheap (bounded buffer scan).
    val logVersion by AetherProcess.logVersion.collectAsStateWithLifecycle()
    val state by ConnectionManager.state.collectAsStateWithLifecycle()
    val lines = remember(logVersion, state) { PlainStatus.explanations(context) }
    val chevron by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = motionSpec(rememberReducedMotion(), stiffness = 520f),
        label = "plainChevron",
    )
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth().premiumEdge(RoundedCornerShape(32.dp)),
    ) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .softPressed(headerInteraction, pressedScale = 0.975f)
                    .clickable(
                        interactionSource = headerInteraction,
                        indication = null,
                    ) {
                        haptic(ExpressiveHaptic.Tap)
                        expanded = !expanded
                    }
                    .heightIn(min = 72.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.RecordVoiceOver,
                        contentDescription = null,
                        // onPrimary, never plain white: in dark the primary
                        // seat is light blue (white washed out on it) and
                        // in Noir it IS white, so the glyph vanished.
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.plain_title),
                        style = MaterialTheme.typography.titleSmallEmphasized,
                    )
                    Text(
                        text = lines.firstOrNull() ?: stringResource(R.string.plain_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.graphicsLayer { rotationZ = chevron },
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = accordionEnter(),
                exit = accordionExit(),
            ) {
                Column(
                    Modifier
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    (lines.ifEmpty { listOf(stringResource(R.string.plain_empty)) })
                        .forEachIndexed { index, sentence ->
                            Row(verticalAlignment = Alignment.Top) {
                                Box(
                                    Modifier
                                        .padding(top = 7.dp)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (index == 0) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                        ),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = sentence,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (index == 0) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                }
            }
        }
    }
}
