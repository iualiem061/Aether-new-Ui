// v1.0.22: FlowRow hosts the wrapped palette chips.
@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.aethergui.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.clickable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.BuildConfig
import com.aethergui.app.R
import com.aethergui.app.core.Accent
import com.aethergui.app.core.AuroraMode
import com.aethergui.app.core.AetherArgs
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.CoreUpdater
import com.aethergui.app.core.LanguageMode
import com.aethergui.app.core.ThemeMode
import com.aethergui.app.core.TlsFingerprint
import com.aethergui.app.core.TrafficMode
import com.aethergui.app.ui.components.DropdownOption
import com.aethergui.app.ui.components.FloatingTitleBar
import com.aethergui.app.ui.components.GithubIcon
import com.aethergui.app.ui.components.GroupedAccordionSection
import com.aethergui.app.ui.components.GroupedRow
import com.aethergui.app.ui.components.InstagramIcon
import com.aethergui.app.ui.components.RowPosition
import com.aethergui.app.ui.components.SelectionField
import com.aethergui.app.ui.components.TelegramIcon
import com.aethergui.app.ui.motion.SoftTextButton
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.util.Format
import kotlinx.coroutines.launch

/** Which settings sub-screen, if any, is open. */
private enum class SubScreen { NONE, SPLIT, HOTSPOT, ARGS }

/**
 * Settings tab, screen pattern 7: grouped lists titled in primary, switches
 * and button groups, sub-screens pushed with predictive back.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    val haptic = rememberHaptics()
    var sub by rememberSaveable { mutableStateOf(SubScreen.NONE) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<CoreUpdater.Result?>(null) }
    var confirmResetIdentities by remember { mutableStateOf(false) }
    var confirmClearUsage by remember { mutableStateOf(false) }

    val back: () -> Unit = { sub = SubScreen.NONE }
    val reduced = com.aethergui.app.ui.motion.rememberReducedMotion()

    // v1.0.17: sub-screens (split tunnel, hotspot, args) glide in from the
    // end edge and settle with a soft spring instead of hard-swapping;
    // leaving slides them back the way they came. Reduced motion = plain fade.
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current ==
        androidx.compose.ui.unit.LayoutDirection.Rtl
    androidx.compose.animation.AnimatedContent(
        targetState = sub,
        transitionSpec = {
            if (reduced) {
                androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(150))
                    .togetherWith(androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)))
            } else if (targetState == SubScreen.NONE) {
                (
                    androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180)) +
                        androidx.compose.animation.slideInHorizontally(
                            androidx.compose.animation.core.spring(
                                dampingRatio = androidx.compose.animation.core.Spring.DampingRatioLowBouncy,
                                stiffness = 380f,
                            ),
                        ) { if (rtl) it / 4 else -it / 4 } +
                        androidx.compose.animation.scaleIn(initialScale = 0.98f, animationSpec = androidx.compose.animation.core.tween(200))
                    ) togetherWith (
                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(140)) +
                        androidx.compose.animation.slideOutHorizontally(
                            androidx.compose.animation.core.tween(200),
                        ) { if (rtl) -it / 4 else it / 4 }
                )
            } else {
                (
                    androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180)) +
                        androidx.compose.animation.slideInHorizontally(
                            androidx.compose.animation.core.spring(
                                dampingRatio = androidx.compose.animation.core.Spring.DampingRatioLowBouncy,
                                stiffness = 380f,
                            ),
                        ) { if (rtl) -it / 4 else it / 4 } +
                        androidx.compose.animation.scaleIn(initialScale = 0.98f, animationSpec = androidx.compose.animation.core.tween(200))
                    ) togetherWith (
                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(140)) +
                        androidx.compose.animation.slideOutHorizontally(
                            androidx.compose.animation.core.tween(200),
                        ) { if (rtl) it / 4 else -it / 4 }
                )
            }
        },
        label = "settings-sub",
    ) { current ->
        when (current) {
            SubScreen.SPLIT -> SplitTunnelScreen(onBack = back)
            SubScreen.HOTSPOT -> HotspotScreen(onBack = back)
            SubScreen.ARGS -> ArgsEditorScreen(onBack = back)
            SubScreen.NONE -> {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 32.dp),
            ) {
                // v1.0.19: the round floating title bar, like the bottom one.
                FloatingTitleBar(title = stringResource(R.string.settings_title))

                // General -----------------------------------------------------------
                // v1.0.15: the everyday switches that are neither look nor
                // plumbing: what the notification carries, honest link
                // alerts, a guard before disconnect, connect-on-open, and the
                // usage reset.
                GroupedAccordionSection(stringResource(R.string.group_general), initiallyExpanded = true) {
                    GroupedRow(position = RowPosition.TOP) {
                        SettingSwitch(
                            label = stringResource(R.string.general_notif_speed),
                            hint = stringResource(R.string.general_notif_speed_hint),
                            checked = settings.notifSpeed,
                        ) { checked ->
                            ConnectionManager.settings.update { it.copy(notifSpeed = checked) }
                        }
                    }
                    // v1.0.20: the honest catch for "the speed never shows in
                    // the shade" - when the system notification permission is
                    // off, EVERY notification (the live-speed one included) is
                    // hidden no matter what the switches say. One tappable row
                    // deep-links into the system's notification page.
                    val context = LocalContext.current
                    val notifOn = remember { com.aethergui.app.service.NotificationHelper.areEnabled(context) }
                    if (!notifOn) {
                        GroupedRow(position = RowPosition.MIDDLE) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        runCatching {
                                            context.startActivity(
                                                android.content.Intent(
                                                    android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS,
                                                ).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName),
                                            )
                                        }
                                    }
                                    .padding(vertical = 10.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.general_notif_blocked_title),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.error,
                                )
                                Text(
                                    text = stringResource(R.string.general_notif_blocked_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingSwitch(
                            label = stringResource(R.string.general_confirm_delete),
                            hint = stringResource(R.string.general_confirm_delete_hint),
                            checked = settings.confirmDelete,
                        ) { checked ->
                            ConnectionManager.settings.update { it.copy(confirmDelete = checked) }
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingSwitch(
                            label = stringResource(R.string.general_link_alerts),
                            hint = stringResource(R.string.general_link_alerts_hint),
                            checked = settings.linkAlerts,
                        ) { checked ->
                            ConnectionManager.settings.update { it.copy(linkAlerts = checked) }
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingSwitch(
                            label = stringResource(R.string.general_confirm_disconnect),
                            hint = stringResource(R.string.general_confirm_disconnect_hint),
                            checked = settings.confirmDisconnect,
                        ) { checked ->
                            ConnectionManager.settings.update { it.copy(confirmDisconnect = checked) }
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingSwitch(
                            label = stringResource(R.string.general_auto_connect_open),
                            hint = stringResource(R.string.general_auto_connect_open_hint),
                            checked = settings.autoConnectOpen,
                        ) { checked ->
                            ConnectionManager.settings.update { it.copy(autoConnectOpen = checked) }
                        }
                    }
                    GroupedRow(position = RowPosition.BOTTOM) {
                        SoftTextButton(onClick = { confirmClearUsage = true }) {
                            Text(stringResource(R.string.general_clear_usage), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }

                if (confirmClearUsage) {
                    AlertDialog(
                        onDismissRequest = { confirmClearUsage = false },
                        title = { Text(stringResource(R.string.general_clear_usage)) },
                        text = { Text(stringResource(R.string.general_clear_usage_confirm)) },
                        confirmButton = {
                            TextButton(onClick = {
                                confirmClearUsage = false
                                ConnectionManager.stats.resetHistory()
                                scope.launch { snackbar.showSnackbar(context.getString(R.string.usage_cleared)) }
                            }) { Text(stringResource(R.string.delete)) }
                        },
                        dismissButton = {
                            TextButton(onClick = { confirmClearUsage = false }) {
                                Text(stringResource(R.string.cancel))
                            }
                        },
                    )
                }

                // Appearance --------------------------------------------------------
                // v1.0.12: every settings block is a collapsible accordion -
                // the title is a button that folds its rows open, the same
                // language as the config editor's advanced fold.
                GroupedAccordionSection(stringResource(R.string.group_appearance), Modifier.padding(top = 16.dp), initiallyExpanded = true) {
                    GroupedRow(position = RowPosition.TOP) {
                        SelectionField(
                            label = stringResource(R.string.theme),
                            selectedKey = settings.themeMode.name,
                            options = listOf(
                                DropdownOption(ThemeMode.SYSTEM.name, stringResource(R.string.theme_system)),
                                DropdownOption(ThemeMode.LIGHT.name, stringResource(R.string.theme_light)),
                                DropdownOption(ThemeMode.DARK.name, stringResource(R.string.theme_dark)),
                            ),
                            onSelect = { key ->
                                haptic(ExpressiveHaptic.Tap)
                                ConnectionManager.settings.update { it.copy(themeMode = ThemeMode.valueOf(key)) }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        Column {
                            SettingSwitch(
                                label = stringResource(R.string.amoled),
                                hint = stringResource(R.string.amoled_hint),
                                checked = settings.amoled,
                                enabled = settings.themeMode != ThemeMode.LIGHT,
                            ) { checked ->
                                ConnectionManager.settings.update { it.copy(amoled = checked) }
                            }
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingSwitch(
                            label = stringResource(R.string.dynamic_color),
                            hint = stringResource(R.string.dynamic_color_hint),
                            checked = settings.dynamicColor,
                        ) { checked ->
                            ConnectionManager.settings.update { it.copy(dynamicColor = checked) }
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        Column {
                            Text(stringResource(R.string.accent), style = MaterialTheme.typography.bodyLarge)
                            // v1.0.22: the picker became a wrapped grid of
                            // COMBINATION chips - three signature hues plus the
                            // localized name each - because fourteen single dots
                            // cannot fit one row, and a lone dot never showed
                            // what the palette actually combines.
                            androidx.compose.foundation.layout.FlowRow(
                                Modifier.padding(top = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Accent.entries.forEach { accent ->
                                    val selected = settings.accent == accent
                                    Surface(
                                        onClick = {
                                            haptic(ExpressiveHaptic.Tap)
                                            ConnectionManager.settings.update { it.copy(accent = accent, dynamicColor = false) }
                                        },
                                        shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHigh
                                        },
                                        border = if (selected) {
                                            androidx.compose.foundation.BorderStroke(
                                                2.dp,
                                                MaterialTheme.colorScheme.primary,
                                            )
                                        } else {
                                            null
                                        },
                                    ) {
                                        Column(
                                            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                accentCombo(accent).forEach { color ->
                                                    Box(
                                                        Modifier
                                                            .size(12.dp)
                                                            .clip(CircleShape)
                                                            .background(color),
                                                    )
                                                }
                                            }
                                            Text(
                                                text = stringResource(accentLabelRes(accent)),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (selected) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                maxLines = 1,
                                                modifier = Modifier.padding(top = 6.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SelectionField(
                            label = stringResource(R.string.language),
                            selectedKey = settings.language.name,
                            options = listOf(
                                DropdownOption(LanguageMode.SYSTEM.name, stringResource(R.string.language_system)),
                                DropdownOption(LanguageMode.FA.name, stringResource(R.string.language_fa)),
                                DropdownOption(LanguageMode.EN.name, stringResource(R.string.language_en)),
                                DropdownOption(LanguageMode.AR.name, stringResource(R.string.language_ar)),
                            ),
                            onSelect = { key ->
                                val mode = LanguageMode.valueOf(key)
                                ConnectionManager.settings.update { it.copy(language = mode) }
                                applyLanguage(mode)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    // v1.0.16: the font size is a manual stepped slider -
                    // 85% to 130% of the system scale in 5% clicks, live
                    // percent readout on the row's other end.
                    GroupedRow(position = RowPosition.MIDDLE) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(R.string.appearance_font_size),
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = stringResource(R.string.font_scale_pct_fmt, settings.fontScalePct),
                                    style = com.aethergui.app.ui.theme.AetherTextStyles.dataMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Slider(
                                value = settings.fontScalePct.toFloat(),
                                onValueChange = { v ->
                                    val pct = ((v / 5f).toInt() * 5).coerceIn(85, 130)
                                    if (pct != settings.fontScalePct) {
                                        haptic(ExpressiveHaptic.Confirm)
                                        ConnectionManager.settings.update { it.copy(fontScalePct = pct) }
                                    }
                                },
                                valueRange = 85f..130f,
                                steps = 8,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                            )
                            Text(
                                text = stringResource(R.string.font_scale_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingSwitch(
                            label = stringResource(R.string.appearance_reduce_motion),
                            hint = stringResource(R.string.appearance_reduce_motion_hint),
                            checked = settings.reduceMotion,
                        ) { checked ->
                            ConnectionManager.settings.update { it.copy(reduceMotion = checked) }
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingSwitch(
                            label = stringResource(R.string.appearance_keep_screen_on),
                            hint = stringResource(R.string.appearance_keep_screen_on_hint),
                            checked = settings.keepScreenOn,
                        ) { checked ->
                            ConnectionManager.settings.update { it.copy(keepScreenOn = checked) }
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingSwitch(
                            label = stringResource(R.string.appearance_haptics),
                            hint = stringResource(R.string.appearance_haptics_hint),
                            checked = settings.hapticFeedback,
                        ) { checked ->
                            ConnectionManager.settings.update { it.copy(hapticFeedback = checked) }
                        }
                    }
                    // v1.0.19: the two-column config list, on request - more
                    // content per screen for people with long config lists.
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingSwitch(
                            label = stringResource(R.string.appearance_two_column),
                            hint = stringResource(R.string.appearance_two_column_hint),
                            checked = settings.twoColumnProfiles,
                        ) { checked ->
                            ConnectionManager.settings.update { it.copy(twoColumnProfiles = checked) }
                        }
                    }
                    GroupedRow(position = RowPosition.BOTTOM) {
                        Column {
                            Text(
                                stringResource(R.string.appearance_aurora),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                text = stringResource(R.string.appearance_aurora_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            // v1.0.16: the backdrop is a three-way pick - a
                            // living glow, the same glow frozen still, or none
                            // at all - instead of a single on/off switch.
                            SingleChoiceSegmentedButtonRow(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp),
                            ) {
                                SegmentedButton(
                                    selected = settings.auroraMode == AuroraMode.ANIMATED,
                                    onClick = {
                                        haptic(ExpressiveHaptic.Tap)
                                        ConnectionManager.settings.update { it.copy(auroraMode = AuroraMode.ANIMATED) }
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(0, 3),
                                    label = { Text(stringResource(R.string.aurora_mode_animated)) },
                                )
                                SegmentedButton(
                                    selected = settings.auroraMode == AuroraMode.STATIC,
                                    onClick = {
                                        haptic(ExpressiveHaptic.Tap)
                                        ConnectionManager.settings.update { it.copy(auroraMode = AuroraMode.STATIC) }
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(1, 3),
                                    label = { Text(stringResource(R.string.aurora_mode_static)) },
                                )
                                SegmentedButton(
                                    selected = settings.auroraMode == AuroraMode.OFF,
                                    onClick = {
                                        haptic(ExpressiveHaptic.Tap)
                                        ConnectionManager.settings.update { it.copy(auroraMode = AuroraMode.OFF) }
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(2, 3),
                                    label = { Text(stringResource(R.string.aurora_mode_off)) },
                                )
                            }
                        }
                    }
                }

                // Connection --------------------------------------------------------
                GroupedAccordionSection(stringResource(R.string.group_connection), Modifier.padding(top = 16.dp)) {
                    GroupedRow(position = RowPosition.TOP) {
                        Column {
                            Text(stringResource(R.string.default_mode), style = MaterialTheme.typography.bodyLarge)
                            SingleChoiceSegmentedButtonRow(
                                Modifier.fillMaxWidth().padding(top = 8.dp),
                            ) {
                                SegmentedButton(
                                    selected = settings.defaultMode == TrafficMode.VPN,
                                    onClick = { ConnectionManager.settings.update { it.copy(defaultMode = TrafficMode.VPN) } },
                                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                                    label = { Text(stringResource(R.string.mode_vpn)) },
                                )
                                SegmentedButton(
                                    selected = settings.defaultMode == TrafficMode.SOCKS,
                                    onClick = { ConnectionManager.settings.update { it.copy(defaultMode = TrafficMode.SOCKS) } },
                                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                                    label = { Text(stringResource(R.string.mode_socks)) },
                                )
                            }
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        Column {
                            var portText by remember(settings.socksPort) { mutableStateOf(settings.socksPort.toString()) }
                            Text(stringResource(R.string.socks_port), style = MaterialTheme.typography.bodyLarge)
                            OutlinedTextField(
                                value = portText,
                                onValueChange = { raw ->
                                    portText = raw.filter(Char::isDigit).take(5)
                                    portText.toIntOrNull()?.let { n ->
                                        if (n in 1..65535) {
                                            ConnectionManager.settings.update { s -> s.copy(socksPort = n) }
                                        }
                                    }
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            )
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        Column {
                            var dnsText by remember(settings.dnsServers) { mutableStateOf(settings.dnsServers) }
                            Text(stringResource(R.string.dns_servers), style = MaterialTheme.typography.bodyLarge)
                            OutlinedTextField(
                                value = dnsText,
                                onValueChange = { raw ->
                                    dnsText = raw
                                    ConnectionManager.settings.update { s -> s.copy(dnsServers = raw.trim()) }
                                },
                                singleLine = true,
                                supportingText = { Text(stringResource(R.string.dns_servers_hint)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            )
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        Column {
                            // MTU of the virtual tunnel interface: 8500 (default)
                            // moves a big payload per syscall; lossy radio paths
                            // often run smoother around 1400. The Smart Advisor's
                            // path-MTU discovery gives the number that fits.
                            var mtuText by remember(settings.tunMtu) { mutableStateOf(settings.tunMtu.toString()) }
                            Text(stringResource(R.string.tun_mtu), style = MaterialTheme.typography.bodyLarge)
                            OutlinedTextField(
                                value = mtuText,
                                onValueChange = { raw ->
                                    mtuText = raw.filter(Char::isDigit).take(4)
                                    mtuText.toIntOrNull()?.let { n ->
                                        if (n in 576..9000) {
                                            ConnectionManager.settings.update { s -> s.copy(tunMtu = n) }
                                        }
                                    }
                                },
                                singleLine = true,
                                supportingText = { Text(stringResource(R.string.tun_mtu_hint)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            )
                        }
                    }
                    GroupedRow(
                        position = RowPosition.MIDDLE,
                        onClick = { sub = SubScreen.SPLIT },
                    ) {
                        SettingLink(
                            title = stringResource(R.string.split_tunneling),
                            hint = stringResource(R.string.split_tunneling_hint),
                            value = settings.splitPackages.size.toString(),
                        )
                    }
                    GroupedRow(
                        position = RowPosition.BOTTOM,
                        onClick = { sub = SubScreen.HOTSPOT },
                    ) {
                        SettingLink(
                            title = stringResource(R.string.group_hotspot),
                            hint = stringResource(R.string.hotspot_hint),
                            value = if (settings.socksBindAll) stringResource(R.string.on) else stringResource(R.string.off),
                        )
                    }
                }

                // Privacy & security -------------------------------------------------
                // v1.0.13: the biometric app lock was removed on request; the
                // group keeps the identity reset.
                GroupedAccordionSection(stringResource(R.string.group_privacy), Modifier.padding(top = 16.dp)) {
                    GroupedRow(position = RowPosition.SOLO) {
                        SoftTextButton(onClick = { confirmResetIdentities = true }) {
                            Text(stringResource(R.string.reset_identity), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }

                // Keep alive ----------------------------------------------------------
                GroupedAccordionSection(stringResource(R.string.group_reliability), Modifier.padding(top = 16.dp)) {
                    GroupedRow(position = RowPosition.TOP) {
                        SettingSwitch(
                            label = stringResource(R.string.auto_reconnect),
                            hint = stringResource(R.string.auto_reconnect_hint),
                            checked = settings.autoReconnect,
                        ) { checked ->
                            ConnectionManager.settings.update { s -> s.copy(autoReconnect = checked) }
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingSwitch(
                            label = stringResource(R.string.auto_connect_boot),
                            hint = stringResource(R.string.auto_connect_boot_hint),
                            checked = settings.autoConnectBoot,
                        ) { checked ->
                            ConnectionManager.settings.update { s -> s.copy(autoConnectBoot = checked) }
                        }
                    }
                    GroupedRow(position = RowPosition.BOTTOM) {
                        SettingSwitch(
                            label = stringResource(R.string.battery_optim),
                            hint = stringResource(R.string.battery_optim_hint),
                            checked = batteryIgnored(context),
                        ) { _ ->
                            runCatching {
                                context.startActivity(
                                    Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                                        .setData(Uri.parse("package:" + context.packageName)),
                                )
                            }
                        }
                    }
                }

                // Advanced (v1.0.11) -------------------------------------------------------
                // Every option here maps onto a real core flag or environment
                // variable from the v2.5.0 manual; nothing invented. v1.0.12:
                // the cramped fixed-width segmented rows are gone - each pick
                // is a dropdown field that sizes itself to its own words.
                GroupedAccordionSection(stringResource(R.string.group_advanced), Modifier.padding(top = 16.dp)) {
                    GroupedRow(position = RowPosition.TOP) {
                        SettingSwitch(
                            label = stringResource(R.string.adv_quick_reconnect),
                            hint = stringResource(R.string.adv_quick_reconnect_hint),
                            checked = settings.quickReconnect,
                        ) { checked ->
                            ConnectionManager.settings.update { s -> s.copy(quickReconnect = checked) }
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingSwitch(
                            label = stringResource(R.string.adv_data_check),
                            hint = stringResource(R.string.adv_data_check_hint),
                            checked = settings.strictDataCheck,
                        ) { checked ->
                            ConnectionManager.settings.update { s -> s.copy(strictDataCheck = checked) }
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingSwitch(
                            label = stringResource(R.string.adv_h2_fallback),
                            hint = stringResource(R.string.adv_h2_fallback_hint),
                            checked = settings.autoH2Fallback,
                        ) { checked ->
                            ConnectionManager.settings.update { s -> s.copy(autoH2Fallback = checked) }
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        // v1.0.12: a dropdown that sizes to its own words.
                        // The old fixed-width segmented row clipped its
                        // "پیش‌فرض" labels mid-word in Persian.
                        SelectionField(
                            label = stringResource(R.string.adv_health),
                            selectedKey = settings.healthCheckSecs.toString(),
                            options = listOf(0, 15, 30, 60).map { secs ->
                                DropdownOption(
                                    secs.toString(),
                                    if (secs == 0) stringResource(R.string.adv_health_off)
                                    else stringResource(R.string.adv_health_secs, secs),
                                )
                            },
                            onSelect = { key ->
                                haptic(ExpressiveHaptic.Tap)
                                ConnectionManager.settings.update { s -> s.copy(healthCheckSecs = key.toInt()) }
                            },
                            supportingText = stringResource(R.string.adv_health_hint),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SelectionField(
                            label = stringResource(R.string.adv_startup),
                            selectedKey = settings.startupSecs.toString(),
                            options = listOf(0, 60, 120, 180, 240).map { secs ->
                                DropdownOption(
                                    secs.toString(),
                                    if (secs == 0) stringResource(R.string.adv_startup_core) else "${secs}s",
                                )
                            },
                            onSelect = { key ->
                                haptic(ExpressiveHaptic.Tap)
                                ConnectionManager.settings.update { s -> s.copy(startupSecs = key.toInt()) }
                            },
                            supportingText = stringResource(R.string.adv_startup_hint),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SelectionField(
                            label = stringResource(R.string.adv_cooldown),
                            selectedKey = settings.endpointCooldownSecs.toString(),
                            options = listOf(0, 60, 300, 900).map { secs ->
                                DropdownOption(
                                    secs.toString(),
                                    if (secs == 0) stringResource(R.string.adv_cooldown_core)
                                    else stringResource(R.string.adv_cooldown_secs, secs / 60),
                                )
                            },
                            onSelect = { key ->
                                haptic(ExpressiveHaptic.Tap)
                                ConnectionManager.settings.update { s -> s.copy(endpointCooldownSecs = key.toInt()) }
                            },
                            supportingText = stringResource(R.string.adv_cooldown_hint),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    GroupedRow(position = RowPosition.BOTTOM) {
                        SelectionField(
                            label = stringResource(R.string.adv_tls_fp),
                            selectedKey = settings.tlsFingerprint.name,
                            options = TlsFingerprint.entries.map { fp ->
                                DropdownOption(
                                    fp.name,
                                    when (fp) {
                                        TlsFingerprint.DEFAULT -> stringResource(R.string.adv_tls_default)
                                        TlsFingerprint.CHROME -> stringResource(R.string.adv_tls_chrome)
                                        TlsFingerprint.PQ -> stringResource(R.string.adv_tls_pq)
                                    },
                                )
                            },
                            onSelect = { key ->
                                haptic(ExpressiveHaptic.Tap)
                                ConnectionManager.settings.update { s -> s.copy(tlsFingerprint = TlsFingerprint.valueOf(key)) }
                            },
                            supportingText = stringResource(R.string.adv_tls_fp_hint),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                // Overlay -------------------------------------------------------------
                // v1.0.16: the floating speed bubble is retired on request -
                // it had no purpose of its own. The status notification
                // carries the live numbers now, so no overlay layer is needed.

                // Automation -----------------------------------------------------------
                GroupedAccordionSection(stringResource(R.string.group_automation), Modifier.padding(top = 16.dp)) {
                    GroupedRow(position = RowPosition.SOLO) {
                        Column {
                            Text(stringResource(R.string.tasker_title), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = stringResource(R.string.tasker_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }

                // Core --------------------------------------------------------------
                GroupedAccordionSection(stringResource(R.string.group_core), Modifier.padding(top = 16.dp)) {
                    GroupedRow(
                        position = RowPosition.TOP,
                        onClick = { sub = SubScreen.ARGS },
                    ) {
                        SettingLink(
                            title = stringResource(R.string.args_editor),
                            hint = stringResource(R.string.args_editor_hint),
                            value = if (settings.argsExtra.isBlank()) "" else "…",
                        )
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingLink(
                            title = stringResource(R.string.core_version),
                            hint = null,
                            value = BuildConfig.AETHER_CORE_VERSION,
                        )
                    }
                    GroupedRow(
                        position = RowPosition.BOTTOM,
                        onClick = {
                            showUpdateDialog = true
                            updateResult = null
                        },
                    ) {
                        SettingLink(
                            title = stringResource(R.string.check_updates),
                            hint = null,
                            value = "",
                        )
                    }
                }

                // About -------------------------------------------------------------
                GroupedAccordionSection(stringResource(R.string.about), Modifier.padding(top = 16.dp)) {
                    GroupedRow(position = RowPosition.TOP) {
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                // The core's own seat: the GitHub octocat in a
                                // tonal square, the standard mark for the repo.
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(MaterialTheme.shapes.large)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = GithubIcon,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                                Column {
                                    Text(
                                        text = stringResource(R.string.about_core_name, BuildConfig.AETHER_CORE_VERSION),
                                        style = MaterialTheme.typography.titleSmallEmphasized,
                                    )
                                    Text(
                                        text = stringResource(R.string.about_core_by),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            // Repository chip: GitHub mark + the repo path in
                            // mono, opening the core's repository.
                            Surface(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.AETHER_REPO_URL)),
                                        )
                                    }
                                },
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp),
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = GithubIcon,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = "CluvexStudio/Aether",
                                        style = com.aethergui.app.ui.theme.AetherTextStyles.dataSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        Column {
                            // v1.0.12: the about says what the app IS - an
                            // open-source client on the aether core and the
                            // tunnels it speaks - and stays silent about how
                            // it was designed or built.
                            Text(
                                text = stringResource(R.string.about_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    GroupedRow(position = RowPosition.BOTTOM) {
                        Column {
                            Text(
                                text = stringResource(R.string.about_creator),
                                style = MaterialTheme.typography.titleSmallEmphasized,
                            )
                            ContactRow(
                                icon = TelegramIcon,
                                label = stringResource(R.string.about_telegram),
                                handle = "Aliem_061",
                                url = "https://t.me/Aliem_061",
                            )
                            ContactRow(
                                icon = InstagramIcon,
                                label = stringResource(R.string.about_instagram),
                                handle = "Aliem061",
                                url = "https://instagram.com/Aliem061",
                            )
                        }
                    }
                }
            }
        }
    }
    }

    // Update check dialog -----------------------------------------------------
    LaunchedEffect(showUpdateDialog) {
        if (showUpdateDialog) {
            updateResult = null
            updateResult = CoreUpdater.check()
        }
    }
    if (showUpdateDialog) {
        AlertDialog(
            onDismissRequest = { showUpdateDialog = false },
            title = { Text(stringResource(R.string.check_updates)) },
            text = {
                when (val result = updateResult) {
                    null -> Text(stringResource(R.string.loading))
                    is CoreUpdater.Result.UpToDate -> Text(stringResource(R.string.core_up_to_date))
                    is CoreUpdater.Result.Newer -> Text(stringResource(R.string.new_core_available, result.tag))
                    CoreUpdater.Result.Failed -> Text(stringResource(R.string.update_check_failed))
                }
            },
            confirmButton = {
                SoftTextButton(onClick = {
                    showUpdateDialog = false
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.AETHER_RELEASES_URL)))
                    }
                }) { Text(stringResource(R.string.open_release_page)) }
            },
            dismissButton = {
                SoftTextButton(onClick = { showUpdateDialog = false }) { Text(stringResource(R.string.close)) }
            },
        )
    }

    if (confirmResetIdentities) {
        AlertDialog(
            onDismissRequest = { confirmResetIdentities = false },
            title = { Text(stringResource(R.string.reset_identity)) },
            text = { Text(stringResource(R.string.reset_identity_confirm)) },
            confirmButton = {
                SoftTextButton(onClick = {
                    AetherArgs.resetIdentities(context.filesDir)
                    confirmResetIdentities = false
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                SoftTextButton(onClick = { confirmResetIdentities = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

// Helpers -------------------------------------------------------------------------

/** One creator-contact row: icon, service label, handle; opens the profile. */
@Composable
private fun ContactRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    handle: String,
    url: String,
) {
    val context = LocalContext.current
    Surface(
        onClick = {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        },
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = "@$handle",
                    style = com.aethergui.app.ui.theme.AetherTextStyles.dataSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SettingSwitch(
    label: String,
    hint: String?,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(checked = checked, enabled = enabled, onCheckedChange = onChange)
        }
        if (!hint.isNullOrBlank()) {
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingLink(title: String, hint: String?, value: String) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            if (value.isNotBlank()) {
                Text(value, style = com.aethergui.app.ui.theme.AetherTextStyles.dataMedium)
            }
        }
        if (!hint.isNullOrBlank()) {
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun batteryIgnored(context: android.content.Context): Boolean {
    val pm = context.getSystemService(android.os.PowerManager::class.java) ?: return false
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

@Composable
private fun accentPreviewColor(accent: Accent) = when (accent) {
    Accent.AETHER -> MaterialTheme.colorScheme.primary
    Accent.OCEAN -> androidx.compose.ui.graphics.Color(0xFF00696B)
    Accent.FOREST -> androidx.compose.ui.graphics.Color(0xFF1B6B4A)
    Accent.SUNSET -> androidx.compose.ui.graphics.Color(0xFF8A5000)
    Accent.ROSE -> androidx.compose.ui.graphics.Color(0xFFAF295A)
    Accent.VIOLET -> androidx.compose.ui.graphics.Color(0xFF6D31B0)
    Accent.GOLD -> androidx.compose.ui.graphics.Color(0xFF8A6500)
    Accent.CYAN -> androidx.compose.ui.graphics.Color(0xFF006590)
    // v1.0.22: the six new ready-made combinations.
    Accent.CHERRY -> androidx.compose.ui.graphics.Color(0xFFA31D3B)
    Accent.MINT -> androidx.compose.ui.graphics.Color(0xFF00805C)
    Accent.SAPPHIRE -> androidx.compose.ui.graphics.Color(0xFF1749CE)
    Accent.LAVENDER -> androidx.compose.ui.graphics.Color(0xFF5B63A8)
    Accent.TANGERINE -> androidx.compose.ui.graphics.Color(0xFFC43C00)
    Accent.ONYX -> androidx.compose.ui.graphics.Color(0xFF39414D)
}

/**
 * v1.0.22: the combo preview - each palette chip shows its three signature
 * hues (primary, secondary, tertiary) so the person picks a COMBINATION,
 * not a single dot.
 */
private fun accentCombo(accent: Accent): List<androidx.compose.ui.graphics.Color> = when (accent) {
    Accent.AETHER -> listOf(0xFF3B54C4, 0xFF2C6765, 0xFF7A4E8F)
    Accent.OCEAN -> listOf(0xFF00696B, 0xFF3B54C4, 0xFF7A4E8F)
    Accent.FOREST -> listOf(0xFF1B6B4A, 0xFF2C6765, 0xFF7A4E8F)
    Accent.SUNSET -> listOf(0xFF8A5000, 0xFF2C3A8F, 0xFF7A4E8F)
    Accent.ROSE -> listOf(0xFFAF295A, 0xFF2C6765, 0xFF7A4E8F)
    Accent.VIOLET -> listOf(0xFF6D31B0, 0xFF655A6F, 0xFF824D9C)
    Accent.GOLD -> listOf(0xFF8A6500, 0xFF6E5D30, 0xFF4C6546)
    Accent.CYAN -> listOf(0xFF006590, 0xFF4E616D, 0xFF605A7F)
    Accent.CHERRY -> listOf(0xFFA31D3B, 0xFF7C5460, 0xFF8A6500)
    Accent.MINT -> listOf(0xFF00805C, 0xFF4F616D, 0xFF605A7F)
    Accent.SAPPHIRE -> listOf(0xFF1749CE, 0xFF8E4956, 0xFF00696B)
    Accent.LAVENDER -> listOf(0xFF5B63A8, 0xFF984062, 0xFF006A6A)
    Accent.TANGERINE -> listOf(0xFFC43C00, 0xFF00696B, 0xFF8F4A38)
    Accent.ONYX -> listOf(0xFF39414D, 0xFF535F72, 0xFF6D5677)
}.map { androidx.compose.ui.graphics.Color(it) }

/** The localized palette name chip by chip. */
private fun accentLabelRes(accent: Accent) = when (accent) {
    Accent.AETHER -> R.string.accent_aether
    Accent.OCEAN -> R.string.accent_ocean
    Accent.FOREST -> R.string.accent_forest
    Accent.SUNSET -> R.string.accent_sunset
    Accent.ROSE -> R.string.accent_rose
    Accent.VIOLET -> R.string.accent_violet
    Accent.GOLD -> R.string.accent_gold
    Accent.CYAN -> R.string.accent_cyan
    Accent.CHERRY -> R.string.accent_cherry
    Accent.MINT -> R.string.accent_mint
    Accent.SAPPHIRE -> R.string.accent_sapphire
    Accent.LAVENDER -> R.string.accent_lavender
    Accent.TANGERINE -> R.string.accent_tangerine
    Accent.ONYX -> R.string.accent_onyx
}

private fun applyLanguage(mode: LanguageMode) {
    val locales = when (mode) {
        LanguageMode.SYSTEM -> androidx.core.os.LocaleListCompat.getEmptyLocaleList()
        LanguageMode.FA -> androidx.core.os.LocaleListCompat.forLanguageTags("fa")
        LanguageMode.EN -> androidx.core.os.LocaleListCompat.forLanguageTags("en")
        LanguageMode.AR -> androidx.core.os.LocaleListCompat.forLanguageTags("ar")
    }
    androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(locales)
}
