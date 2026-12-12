package com.aethergui.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.ripple
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.CorePhase
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.ui.motion.rememberBreathing
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.statePulse
import com.aethergui.app.ui.theme.AetherTextStyles

/**
 * The home screen hero: one big control whose corners morph with the
 * connection state (rounded square -> looser while negotiating -> circle when
 * protected), pulses once on each state change, breathes a live dot and fires
 * start/stop haptics. This is the single expressive moment of the home screen.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ConnectControl(
    state: ConnectionState,
    phaseLabel: String,
    connectedLabel: String,
    connectingLabel: String,
    disconnectedLabel: String,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }

    // Shape morph on state change.
    val targetCorner = when (state) {
        ConnectionState.CONNECTED -> 110.dp
        ConnectionState.CONNECTING, ConnectionState.DISCONNECTING -> 68.dp
        else -> 30.dp
    }
    val corner by animateDpAsState(targetCorner, label = "connectCorner")

    val container by animateColorAsState(
        when (state) {
            ConnectionState.CONNECTED -> MaterialTheme.colorScheme.primary
            ConnectionState.CONNECTING, ConnectionState.DISCONNECTING -> MaterialTheme.colorScheme.secondaryContainer
            ConnectionState.ERROR -> MaterialTheme.colorScheme.errorContainer
            else -> MaterialTheme.colorScheme.primaryContainer
        },
        label = "connectContainer",
    )
    val content by animateColorAsState(
        when (state) {
            ConnectionState.CONNECTED -> MaterialTheme.colorScheme.onPrimary
            ConnectionState.CONNECTING, ConnectionState.DISCONNECTING -> MaterialTheme.colorScheme.onSecondaryContainer
            ConnectionState.ERROR -> MaterialTheme.colorScheme.onErrorContainer
            else -> MaterialTheme.colorScheme.onPrimaryContainer
        },
        label = "connectContent",
    )

    // One ambient loop, only while actually protected.
    val breathe = if (state == ConnectionState.CONNECTED) rememberBreathing() else 0f

    val label = when (state) {
        ConnectionState.CONNECTED -> connectedLabel
        ConnectionState.CONNECTING, ConnectionState.DISCONNECTING -> connectingLabel
        else -> disconnectedLabel
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .size(220.dp)
                .clip(RoundedCornerShape(corner))
                .background(container)
                .clickable(
                    interactionSource = interaction,
                    indication = ripple(),
                    role = Role.Switch,
                ) {
                    haptic(if (state == ConnectionState.CONNECTED) ExpressiveHaptic.Stop else ExpressiveHaptic.Start)
                    onToggle()
                }
                .statePulse(key = state)
                .semantics { stateDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxSize(),
            ) {
                Icon(
                    imageVector = Icons.Filled.PowerSettingsNew,
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    tint = content,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = content,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (state == ConnectionState.CONNECTED) {
                    // Live dot breathes; static under reduced motion.
                    val dotSize = 8.dp + 3.dp * breathe
                    Box(
                        Modifier
                            .padding(top = 10.dp)
                            .size(dotSize)
                            .clip(CircleShape)
                            .background(content),
                    )
                }
            }
        }

        Text(
            text = phaseLabel,
            style = AetherTextStyles.eyebrow,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 20.dp),
        )
        if (state == ConnectionState.CONNECTING || state == ConnectionState.DISCONNECTING) {
            LinearWavyProgressIndicator(
                modifier = Modifier
                    .padding(top = 12.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 48.dp),
            )
        }
    }
}
