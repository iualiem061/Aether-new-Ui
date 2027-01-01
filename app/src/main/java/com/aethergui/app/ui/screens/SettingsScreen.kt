// v1.0.22: FlowRow hosts the wrapped palette chips.
@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.aethergui.app.ui.screens

import android.content.Intent
import com.aethergui.app.ui.motion.softPressed
import com.aethergui.app.ui.motion.softPopOnChange
import com.aethergui.app.ui.components.AetherSwitch
import com.aethergui.app.ui.components.AetherAlertDialog
import android.Manifest
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PhoneAndroid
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
import androidx.compose.foundation.selection.toggleable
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
import com.aethergui.app.core.AuroraMode
import com.aethergui.app.core.AetherArgs
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.CoreUpdater
import com.aethergui.app.core.DailyDataLimitMode
import com.aethergui.app.core.LanguageMode
import com.aethergui.app.core.LauncherDisguise
import com.aethergui.app.core.StealthLauncher
import com.aethergui.app.core.NavStyle
import com.aethergui.app.core.PrivacySweep
import com.aethergui.app.core.TcpBufferPreset
import com.aethergui.app.core.ThemeMode
import com.aethergui.app.core.TlsFingerprint
import com.aethergui.app.core.TrafficMode
import com.aethergui.app.ui.components.AetherNavBar
import com.aethergui.app.ui.components.DropdownOption
import com.aethergui.app.ui.components.FloatingTitleBar
import com.aethergui.app.ui.components.GithubIcon
import com.aethergui.app.ui.components.GroupedAccordionSection
import com.aethergui.app.ui.components.GroupedRow
import com.aethergui.app.ui.components.premiumEdge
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
fun SettingsScreen(
    snackbar: SnackbarHostState,
    onOpenLeakShield: () -> Unit = {},
    onOpenBugReport: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    val usageDays by ConnectionManager.stats.days.collectAsStateWithLifecycle()
    val haptic = rememberHaptics()
    var sub by rememberSaveable { mutableStateOf(SubScreen.NONE) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<CoreUpdater.Result?>(null) }
    var confirmResetIdentities by remember { mutableStateOf(false) }
    var confirmClearUsage by remember { mutableStateOf(false) }
    var confirmEraseTraces by remember { mutableStateOf(false) }
    // v1.1.4: the "back to defaults" confirmation - one tap too far to be
    // unconfirmed, since it rewrites every switch in one sweep.
    var confirmResetDefaults by remember { mutableStateOf(false) }

    val back: () -> Unit = { sub = SubScreen.NONE }
    BackHandler(enabled = sub != SubScreen.NONE) { back() }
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
                    .padding(bottom = com.aethergui.app.ui.LocalNavClearance.current + 32.dp),
            ) {
                // v1.0.19: the round floating title bar, like the bottom one.
                FloatingTitleBar(title = stringResource(R.string.settings_title))

                // General -----------------------------------------------------------
                // v1.0.15: the everyday switches that are neither look nor
                // plumbing: what the notification carries, honest link
                // alerts, a guard before disconnect, connect-on-open, and the
                // usage reset.
                GroupedAccordionSection(stringResource(R.string.group_general), initiallyExpanded = true, icon = Icons.Rounded.Tune, badgeColor = androidx.compose.ui.graphics.Color(0xFF0B6BFF)) {
                    // v1.0.23, the user's ask: turning the speed option ON should
                    // be enough - the standard POST_NOTIFICATIONS dialog appears
                    // right here (one tap), no hunting through system settings.
                    val context = LocalContext.current
                    var notifOn by remember {
                        mutableStateOf(com.aethergui.app.service.NotificationHelper.areEnabled(context))
                    }
                    val notifRequest = rememberLauncherForActivityResult(
                        ActivityResultContracts.RequestPermission(),
                    ) { granted -> notifOn = granted }
                    GroupedRow(position = RowPosition.TOP) {
                        SettingSwitch(
                            label = stringResource(R.string.general_notif_speed),
                            hint = stringResource(R.string.general_notif_speed_hint),
                            checked = settings.notifSpeed,
                        ) { checked ->
                            if (checked &&
                                android.os.Build.VERSION.SDK_INT >= 33 &&
                                !notifOn
                            ) {
                                runCatching {
                                    notifRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }
                            ConnectionManager.settings.update { it.copy(notifSpeed = checked) }
                        }
                    }
                    // v1.0.20: the honest catch for "the speed never shows in
                    // the shade" - when the system notification permission is
                    // off, EVERY notification (the live-speed one included) is
                    // hidden no matter what the switches say. v1.0.23: the row
                    // asks through the standard dialog first (Android 13+), and
                    // only when the system already refuses to show it (a
                    // permanently denied ROM) falls back to deep-linking the
                    // system's notification page.
                    if (!notifOn) {
                        GroupedRow(position = RowPosition.MIDDLE) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (android.os.Build.VERSION.SDK_INT >= 33) {
                                            runCatching {
                                                notifRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            }
                                        } else {
                                            runCatching {
                                                context.startActivity(
                                                    android.content.Intent(
                                                        android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS,
                                                    ).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName),
                                                )
                                            }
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
                    // v1.1.0: the quiet quality-drop alert (ping above 400 ms
                    // for three straight minutes) - its own opt-out switch,
                    // next to its link-alert sibling.
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingSwitch(
                            label = stringResource(R.string.settings_health_alerts),
                            hint = stringResource(R.string.settings_health_alerts_hint),
                            checked = settings.healthAlerts,
                        ) { checked ->
                            ConnectionManager.settings.update { it.copy(healthAlerts = checked) }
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
                    // v1.1.7, the new General feature («تأیید خروج»): with the
                    // tunnel up, the system back gesture asks before the app
                    // leaves. The session is a foreground service, so leaving
                    // never kills it - the dialog simply stops the accident.
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingSwitch(
                            label = stringResource(R.string.general_confirm_exit),
                            hint = stringResource(R.string.general_confirm_exit_hint),
                            checked = settings.confirmExit,
                        ) { checked ->
                            ConnectionManager.settings.update { it.copy(confirmExit = checked) }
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
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingSwitch(
                            label = stringResource(R.string.general_remember_last_tab),
                            hint = stringResource(R.string.general_remember_last_tab_hint),
                            checked = settings.rememberLastTab,
                        ) { checked ->
                            ConnectionManager.settings.update { it.copy(rememberLastTab = checked) }
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingSwitch(
                            label = stringResource(R.string.allow_lan_traffic),
                            hint = stringResource(R.string.allow_lan_traffic_hint),
                            checked = settings.allowLanTraffic,
                        ) { checked ->
                            ConnectionManager.settings.update { it.copy(allowLanTraffic = checked) }
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        // v1.0.22: the new-option ask - fresh imports get
                        // swept by the TCP tester automatically.
                        SettingSwitch(
                            label = stringResource(R.string.auto_test_on_import),
                            hint = stringResource(R.string.auto_test_on_import_hint),
                            checked = settings.autoTestOnImport,
                        ) { checked ->
                            ConnectionManager.settings.update { it.copy(autoTestOnImport = checked) }
                        }
                    }
                    // v1.1.4: the static-IP option (the user's «گزینه ایپی
                    // ثابت») - every connect reuses the same pinned gateway so
                    // the exit address stays ONE address instead of wandering.
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingSwitch(
                            label = stringResource(R.string.setting_static_ip),
                            hint = stringResource(R.string.setting_static_ip_hint),
                            checked = settings.staticIp,
                        ) { checked ->
                            ConnectionManager.settings.update { s -> s.copy(staticIp = checked) }
                        }
                    }
                    // Daily data limit: off / 5 GB / 10 GB / custom /
                    // unlimited, judged on the real per-day tunnel counters
                    // (download + upload). 80% and 100% warn on Home and by
                    // notification; traffic is never cut. Picking a finite
                    // cap asks for the notification permission right here,
                    // same as the speed-notification switch above.
                    GroupedRow(position = RowPosition.MIDDLE) {
                        Column {
                            val todayUsed = com.aethergui.app.core.DataUsageLimit
                                .todayUsage(usageDays).total
                            SelectionField(
                                label = stringResource(R.string.data_limit_label),
                                selectedKey = settings.dailyDataLimitMode.name,
                                options = listOf(
                                    DropdownOption(
                                        DailyDataLimitMode.OFF.name,
                                        stringResource(R.string.data_limit_off),
                                    ),
                                    DropdownOption(
                                        DailyDataLimitMode.FIVE_GB.name,
                                        stringResource(R.string.data_limit_5gb),
                                    ),
                                    DropdownOption(
                                        DailyDataLimitMode.TEN_GB.name,
                                        stringResource(R.string.data_limit_10gb),
                                    ),
                                    DropdownOption(
                                        DailyDataLimitMode.CUSTOM.name,
                                        stringResource(R.string.data_limit_custom),
                                    ),
                                    DropdownOption(
                                        DailyDataLimitMode.UNLIMITED.name,
                                        stringResource(R.string.data_limit_unlimited),
                                    ),
                                ),
                                onSelect = { key ->
                                    haptic(ExpressiveHaptic.Tap)
                                    val mode = DailyDataLimitMode.valueOf(key)
                                    if (mode != DailyDataLimitMode.OFF &&
                                        mode != DailyDataLimitMode.UNLIMITED &&
                                        android.os.Build.VERSION.SDK_INT >= 33 &&
                                        !notifOn
                                    ) {
                                        runCatching {
                                            notifRequest.launch(
                                                Manifest.permission.POST_NOTIFICATIONS,
                                            )
                                        }
                                    }
                                    ConnectionManager.settings.update {
                                        it.copy(dailyDataLimitMode = mode)
                                    }
                                },
                                supportingText = stringResource(R.string.data_limit_hint) +
                                    "\n" + stringResource(R.string.data_today_title) +
                                    ": " + Format.bytes(todayUsed),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (settings.dailyDataLimitMode == DailyDataLimitMode.CUSTOM) {
                                var customText by remember(settings.dailyDataLimitMode) {
                                    mutableStateOf(
                                        settings.dailyDataLimitCustomGb.let { gb ->
                                            if (gb % 1.0 == 0.0) {
                                                gb.toInt().toString()
                                            } else {
                                                gb.toString()
                                            }
                                        },
                                    )
                                }
                                OutlinedTextField(
                                    value = customText,
                                    onValueChange = { raw ->
                                        // Accept the decimal separators the
                                        // fa/ar keyboards actually produce.
                                        val normalized = raw
                                            .replace('٫', '.')
                                            .replace(',', '.')
                                            .filter { it.isDigit() || it == '.' }
                                        val cleaned = buildString {
                                            var dotSeen = false
                                            for (c in normalized) {
                                                if (c == '.') {
                                                    if (dotSeen) continue
                                                    dotSeen = true
                                                }
                                                append(c)
                                            }
                                        }.take(7)
                                        customText = cleaned
                                        cleaned.toDoubleOrNull()?.let { gb ->
                                            if (gb > 0.0) {
                                                ConnectionManager.settings.update {
                                                    it.copy(
                                                        dailyDataLimitCustomGb =
                                                            gb.coerceIn(0.1, 1000.0),
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    singleLine = true,
                                    label = {
                                        Text(stringResource(R.string.data_limit_custom_label))
                                    },
                                    supportingText = {
                                        Text(stringResource(R.string.data_limit_custom_hint))
                                    },
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Decimal,
                                    ),
                                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                )
                            }
                        }
                    }
                    GroupedRow(position = RowPosition.BOTTOM) {
                        SoftTextButton(onClick = { confirmClearUsage = true }) {
                            Text(stringResource(R.string.general_clear_usage), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }

                if (confirmClearUsage) {
                    AetherAlertDialog(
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

                // Smart connection: preset, subscription schedule,
                // auto-disconnect, network rule, encrypted backup.
                CleanOptionsSection(snackbar = snackbar)

                // Appearance --------------------------------------------------------
                // v1.0.12: every settings block is a collapsible accordion -
                // the title is a button that folds its rows open, the same
                // language as the config editor's advanced fold.
                GroupedAccordionSection(stringResource(R.string.group_appearance), Modifier.padding(top = 16.dp), initiallyExpanded = true, icon = Icons.Rounded.Palette, badgeColor = androidx.compose.ui.graphics.Color(0xFF7C3AED)) {
                    GroupedRow(position = RowPosition.TOP) {
                        Column {
                            Text(stringResource(R.string.theme), style = MaterialTheme.typography.bodyLarge)
                            // Board: three big theme tiles, selected = blue pill.
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp)
                                    .clip(RoundedCornerShape(28.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .padding(6.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                listOf(
                                    Triple(ThemeMode.SYSTEM, R.string.theme_system, Icons.Rounded.PhoneAndroid),
                                    Triple(ThemeMode.LIGHT, R.string.theme_light, Icons.Rounded.LightMode),
                                    Triple(ThemeMode.DARK, R.string.theme_dark, Icons.Rounded.DarkMode),
                                    Triple(ThemeMode.NOIR, R.string.theme_noir, Icons.Rounded.Contrast),
                                ).forEach { (mode, labelRes, icon) ->
                                    val selected = settings.themeMode == mode
                                    val tileInteraction = remember {
                                        androidx.compose.foundation.interaction.MutableInteractionSource()
                                    }
                                    val tileBg by animateColorAsState(
                                        targetValue = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            androidx.compose.ui.graphics.Color.Transparent
                                        },
                                        label = "themeTileBg",
                                    )
                                    val tileFg by animateColorAsState(
                                        targetValue = if (selected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        label = "themeTileFg",
                                    )
                                    Column(
                                        Modifier
                                            .weight(1f)
                                            .heightIn(min = 64.dp)
                                            .softPressed(tileInteraction, pressedScale = 0.95f)
                                            .softPopOnChange(key = selected, scale = 1.03f)
                                            .clip(RoundedCornerShape(22.dp))
                                            .background(tileBg)
                                            .clickable(
                                                interactionSource = tileInteraction,
                                                indication = null,
                                            ) {
                                                haptic(ExpressiveHaptic.Tap)
                                                ConnectionManager.settings.update { it.copy(themeMode = mode) }
                                            }
                                            .padding(vertical = 10.dp, horizontal = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                    ) {
                                        Icon(
                                            icon,
                                            contentDescription = null,
                                            tint = tileFg,
                                            modifier = Modifier.size(22.dp),
                                        )
                                        Text(
                                            stringResource(labelRes),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = tileFg,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                            modifier = Modifier.padding(top = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    // v1.1.5: the NEW interface option is gone - the glass
                    // look IS the app's look now, so Appearance keeps only
                    // the choices that really change something.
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
                    AccentPickerRow(settings = settings)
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
                                val segInteraction0 = androidx.compose.runtime.remember {
                                    androidx.compose.foundation.interaction.MutableInteractionSource()
                                }
                                SegmentedButton(
                                    selected = settings.auroraMode == AuroraMode.ANIMATED,
                                    interactionSource = segInteraction0,
                                    modifier = Modifier
                                        .softPressed(segInteraction0, pressedScale = 0.96f)
                                        .softPopOnChange(key = settings.auroraMode == AuroraMode.ANIMATED, scale = 1.04f),
                                    onClick = {
                                        haptic(ExpressiveHaptic.Tap)
                                        ConnectionManager.settings.update { it.copy(auroraMode = AuroraMode.ANIMATED) }
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(0, 3),
                                    label = { Text(stringResource(R.string.aurora_mode_animated)) },
                                )
                                val segInteraction1 = androidx.compose.runtime.remember {
                                    androidx.compose.foundation.interaction.MutableInteractionSource()
                                }
                                SegmentedButton(
                                    selected = settings.auroraMode == AuroraMode.STATIC,
                                    interactionSource = segInteraction1,
                                    modifier = Modifier
                                        .softPressed(segInteraction1, pressedScale = 0.96f)
                                        .softPopOnChange(key = settings.auroraMode == AuroraMode.STATIC, scale = 1.04f),
                                    onClick = {
                                        haptic(ExpressiveHaptic.Tap)
                                        ConnectionManager.settings.update { it.copy(auroraMode = AuroraMode.STATIC) }
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(1, 3),
                                    label = { Text(stringResource(R.string.aurora_mode_static)) },
                                )
                                val segInteraction2 = androidx.compose.runtime.remember {
                                    androidx.compose.foundation.interaction.MutableInteractionSource()
                                }
                                SegmentedButton(
                                    selected = settings.auroraMode == AuroraMode.OFF,
                                    interactionSource = segInteraction2,
                                    modifier = Modifier
                                        .softPressed(segInteraction2, pressedScale = 0.96f)
                                        .softPopOnChange(key = settings.auroraMode == AuroraMode.OFF, scale = 1.04f),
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
                GroupedAccordionSection(stringResource(R.string.group_connection), Modifier.padding(top = 16.dp), icon = Icons.Rounded.Link, badgeColor = androidx.compose.ui.graphics.Color(0xFF0284C7)) {
                    GroupedRow(position = RowPosition.TOP) {
                        Column {
                            Text(stringResource(R.string.default_mode), style = MaterialTheme.typography.bodyLarge)
                            SingleChoiceSegmentedButtonRow(
                                Modifier.fillMaxWidth().padding(top = 8.dp),
                            ) {
                                val segInteraction3 = androidx.compose.runtime.remember {
                                    androidx.compose.foundation.interaction.MutableInteractionSource()
                                }
                                SegmentedButton(
                                    selected = settings.defaultMode == TrafficMode.VPN,
                                    interactionSource = segInteraction3,
                                    modifier = Modifier
                                        .softPressed(segInteraction3, pressedScale = 0.96f)
                                        .softPopOnChange(key = settings.defaultMode == TrafficMode.VPN, scale = 1.04f),
                                    onClick = { ConnectionManager.settings.update { it.copy(defaultMode = TrafficMode.VPN) } },
                                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                                    label = { Text(stringResource(R.string.mode_vpn)) },
                                )
                                val segInteraction4 = androidx.compose.runtime.remember {
                                    androidx.compose.foundation.interaction.MutableInteractionSource()
                                }
                                SegmentedButton(
                                    selected = settings.defaultMode == TrafficMode.SOCKS,
                                    interactionSource = segInteraction4,
                                    modifier = Modifier
                                        .softPressed(segInteraction4, pressedScale = 0.96f)
                                        .softPopOnChange(key = settings.defaultMode == TrafficMode.SOCKS, scale = 1.04f),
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
                                        if (n in 1280..9000) {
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
                // v1.0.13: the biometric app lock was removed on request.
                // v1.1.2: the group finally grew its real controls (the
                // creator's "nothing stored" request) - zero-trace storage,
                // third-party IP lookups, a one-tap trace wipe - plus the
                // identity reset it already had.
                GroupedAccordionSection(stringResource(R.string.group_privacy), Modifier.padding(top = 16.dp), icon = Icons.Rounded.Shield, badgeColor = androidx.compose.ui.graphics.Color(0xFF1E9E6A)) {
                    GroupedRow(position = RowPosition.TOP) {
                        SettingSwitch(
                            label = stringResource(R.string.privacy_zero_trace),
                            hint = stringResource(R.string.privacy_zero_trace_hint),
                            checked = settings.zeroTrace,
                        ) { checked ->
                            ConnectionManager.settings.update { s -> s.copy(zeroTrace = checked) }
                            if (checked) {
                                // The promise is immediate: enabling the mode
                                // erases every record already on the device.
                                scope.launch {
                                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        PrivacySweep.wipe(context)
                                    }
                                }
                            }
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingSwitch(
                            label = stringResource(R.string.privacy_ip_lookup),
                            hint = stringResource(R.string.privacy_ip_lookup_hint),
                            checked = settings.ipLookup,
                        ) { checked ->
                            ConnectionManager.settings.update { s -> s.copy(ipLookup = checked) }
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingSwitch(
                            label = stringResource(R.string.privacy_hide_exit_ip),
                            hint = stringResource(R.string.privacy_hide_exit_ip_hint),
                            checked = settings.hideExitIp,
                        ) { checked ->
                            ConnectionManager.settings.update { it.copy(hideExitIp = checked) }
                        }
                    }
                    // v1.1.4: keep the screen to yourself - the app refuses
                    // screenshots and hides itself from the recents preview.
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingSwitch(
                            label = stringResource(R.string.privacy_screen),
                            hint = stringResource(R.string.privacy_screen_hint),
                            checked = settings.privacyScreen,
                        ) { checked ->
                            ConnectionManager.settings.update { s -> s.copy(privacyScreen = checked) }
                        }
                    }
                    // v1.1.7, new Privacy switch («مخفی‌سازی در گزارش‌ها»): IP
                    // addresses and hostnames fold to dots in the core log - on
                    // the screen, in copy, and in share alike.
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingSwitch(
                            label = stringResource(R.string.privacy_redact_logs),
                            hint = stringResource(R.string.privacy_redact_logs_hint),
                            checked = settings.redactLogs,
                        ) { checked ->
                            ConnectionManager.settings.update { s -> s.copy(redactLogs = checked) }
                        }
                    }
                    // Stealth launcher identity: swaps only the enabled
                    // activity-alias (icon + name on the home screen).
                    // MainActivity stays enabled, so deep links,
                    // notifications and the QS tile are untouched.
                    GroupedRow(position = RowPosition.MIDDLE) {
                        Column {
                            SelectionField(
                                label = stringResource(R.string.privacy_stealth_launcher),
                                selectedKey = settings.launcherDisguise.name,
                                options = listOf(
                                    DropdownOption(LauncherDisguise.DEFAULT.name, stringResource(R.string.privacy_stealth_default)),
                                    DropdownOption(LauncherDisguise.CALCULATOR.name, stringResource(R.string.stealth_name_calculator)),
                                    DropdownOption(LauncherDisguise.WEATHER.name, stringResource(R.string.stealth_name_weather)),
                                    DropdownOption(LauncherDisguise.NOTES.name, stringResource(R.string.stealth_name_notes)),
                                    DropdownOption(LauncherDisguise.CLOCK.name, stringResource(R.string.stealth_name_clock)),
                                ),
                                onSelect = { key ->
                                    val mode = LauncherDisguise.valueOf(key)
                                    ConnectionManager.settings.update { it.copy(launcherDisguise = mode) }
                                    runCatching { StealthLauncher.apply(context, mode) }
                                    scope.launch {
                                        snackbar.showSnackbar(context.getString(R.string.privacy_stealth_applied))
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                stringResource(R.string.privacy_stealth_launcher_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                    // Kill switch / always-on: Android owns this switch
                    // (no app can set it for itself), so one honest row
                    // deep-links to the system VPN settings where
                    // "Always-on" + "Block connections without VPN" live.
                    GroupedRow(position = RowPosition.MIDDLE) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    haptic(ExpressiveHaptic.Tap)
                                    val vpnSettings = Intent("android.settings.VPN_SETTINGS")
                                    runCatching { context.startActivity(vpnSettings) }
                                        .recoverCatching {
                                            context.startActivity(
                                                Intent(AndroidSettings.ACTION_SETTINGS),
                                            )
                                        }
                                }
                                .padding(vertical = 4.dp),
                        ) {
                            Text(
                                stringResource(R.string.privacy_kill_switch),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                stringResource(R.string.privacy_kill_switch_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    // Leak shield: what is proven about this connection
                    // (IP/DNS/IPv6/kill switch/split), honestly labelled.
                    GroupedRow(
                        position = RowPosition.MIDDLE,
                        onClick = {
                            haptic(ExpressiveHaptic.Tap)
                            onOpenLeakShield()
                        },
                    ) {
                        SettingLink(
                            title = stringResource(R.string.leak_shield_title),
                            hint = stringResource(R.string.leak_shield_hint),
                            value = "",
                        )
                    }
                    // Sanitized bug report: preview first, private data
                    // hidden by default.
                    GroupedRow(
                        position = RowPosition.MIDDLE,
                        onClick = {
                            haptic(ExpressiveHaptic.Tap)
                            onOpenBugReport()
                        },
                    ) {
                        SettingLink(
                            title = stringResource(R.string.bug_report_title),
                            hint = stringResource(R.string.bug_report_hint),
                            value = "",
                        )
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SoftTextButton(onClick = { confirmEraseTraces = true }) {
                            Text(stringResource(R.string.privacy_erase))
                        }
                    }
                    // v1.1.4: the practical "back to defaults" row the user
                    // asked for - every switch returns to its factory value,
                    // profiles/identities untouched.
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SoftTextButton(onClick = { confirmResetDefaults = true }) {
                            Text(stringResource(R.string.privacy_reset_defaults))
                        }
                    }
                    GroupedRow(position = RowPosition.BOTTOM) {
                        SoftTextButton(onClick = { confirmResetIdentities = true }) {
                            Text(stringResource(R.string.reset_identity), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                Text(
                    stringResource(R.string.privacy_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                )

                // Keep alive ----------------------------------------------------------
                GroupedAccordionSection(stringResource(R.string.group_reliability), Modifier.padding(top = 16.dp), icon = Icons.Rounded.MonitorHeart, badgeColor = androidx.compose.ui.graphics.Color(0xFFF97316)) {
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
                    // v1.0.23, new option: the internet came back but the last
                    // session died with an error - reconnect once instead of
                    // waiting for a tap. Off by default; a manual disconnect
                    // and a clean idle state never surprise-connect.
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingSwitch(
                            label = stringResource(R.string.resume_on_link),
                            hint = stringResource(R.string.resume_on_link_hint),
                            checked = settings.resumeOnLink,
                        ) { checked ->
                            ConnectionManager.settings.update { s -> s.copy(resumeOnLink = checked) }
                        }
                    }
                    // v1.0.23, new option: the ambient animation (aurora, wave,
                    // sparkles) freezes automatically on a low battery or while
                    // the system power saver is on. Pixels only - the tunnel
                    // keeps full speed.
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SettingSwitch(
                            label = stringResource(R.string.battery_saver_motion),
                            hint = stringResource(R.string.battery_saver_motion_hint),
                            checked = settings.batterySaver,
                        ) { checked ->
                            ConnectionManager.settings.update { s -> s.copy(batterySaver = checked) }
                        }
                    }
                    // v1.1.7, new Connection & stability pickers: the two
                    // numbers the stability engine used to hardcode - how long
                    // the watchdog waits between reconnect attempts, and the
                    // ping level the quiet quality alert calls "degraded".
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SelectionField(
                            label = stringResource(R.string.conn_reconnect_cap),
                            selectedKey = settings.reconnectMaxSecs.toString(),
                            options = listOf(15, 30, 60, 120).map { secs ->
                                DropdownOption(
                                    secs.toString(),
                                    stringResource(R.string.conn_secs_fmt, secs),
                                )
                            },
                            onSelect = { key ->
                                haptic(ExpressiveHaptic.Tap)
                                ConnectionManager.settings.update { s -> s.copy(reconnectMaxSecs = key.toInt()) }
                            },
                            supportingText = stringResource(R.string.conn_reconnect_cap_hint),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SelectionField(
                            label = stringResource(R.string.conn_health_ping),
                            selectedKey = settings.healthPingMs.toString(),
                            options = listOf(250, 400, 600).map { ms ->
                                DropdownOption(
                                    ms.toString(),
                                    stringResource(R.string.conn_ms_fmt, ms),
                                )
                            },
                            onSelect = { key ->
                                haptic(ExpressiveHaptic.Tap)
                                ConnectionManager.settings.update { s -> s.copy(healthPingMs = key.toInt()) }
                            },
                            supportingText = stringResource(R.string.conn_health_ping_hint),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    // v1.1.8, the "آپشن های کاربردی برای اتصال پایدارتر"
                    // round: the two through-tunnel patience dials, straight
                    // from the core's own env table - how long a dial inside
                    // the tunnel may take to open (AETHER_TCP_CONNECT_SECS)
                    // and how often an idle connection is probed
                    // (AETHER_TCP_KEEPALIVE_SECS). 0 keeps the core's own
                    // default; both only reach the core when picked.
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SelectionField(
                            label = stringResource(R.string.conn_tcp_connect),
                            selectedKey = settings.tcpConnectSecs.toString(),
                            options = listOf(0, 45, 60, 90).map { secs ->
                                DropdownOption(
                                    secs.toString(),
                                    if (secs == 0) {
                                        stringResource(R.string.conn_core_default_fmt, 30)
                                    } else {
                                        stringResource(R.string.conn_secs_fmt, secs)
                                    },
                                )
                            },
                            onSelect = { key ->
                                haptic(ExpressiveHaptic.Tap)
                                ConnectionManager.settings.update { s -> s.copy(tcpConnectSecs = key.toInt()) }
                            },
                            supportingText = stringResource(R.string.conn_tcp_connect_hint),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SelectionField(
                            label = stringResource(R.string.conn_tcp_keepalive),
                            selectedKey = settings.tcpKeepaliveSecs.toString(),
                            options = listOf(0, 30, 120, 180).map { secs ->
                                DropdownOption(
                                    secs.toString(),
                                    if (secs == 0) {
                                        stringResource(R.string.conn_core_default_fmt, 60)
                                    } else {
                                        stringResource(R.string.conn_secs_fmt, secs)
                                    },
                                )
                            },
                            onSelect = { key ->
                                haptic(ExpressiveHaptic.Tap)
                                ConnectionManager.settings.update { s -> s.copy(tcpKeepaliveSecs = key.toInt()) }
                            },
                            supportingText = stringResource(R.string.conn_tcp_keepalive_hint),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    // Core netstack TCP buffers (AETHER_NETSTACK_TCP_RX/_TX):
                    // the receive buffer is the download window, so a larger
                    // one lifts the speed ceiling on high-latency paths.
                    // Auto sends nothing - the core sizes by device tier.
                    GroupedRow(position = RowPosition.MIDDLE) {
                        SelectionField(
                            label = stringResource(R.string.conn_tcp_buffer),
                            selectedKey = settings.tcpBufferPreset.name,
                            options = listOf(
                                DropdownOption(
                                    TcpBufferPreset.AUTO.name,
                                    stringResource(R.string.conn_tcp_buffer_auto),
                                ),
                                DropdownOption(
                                    TcpBufferPreset.ECO.name,
                                    stringResource(R.string.conn_tcp_buffer_eco),
                                ),
                                DropdownOption(
                                    TcpBufferPreset.LARGE.name,
                                    stringResource(R.string.conn_tcp_buffer_large),
                                ),
                            ),
                            onSelect = { key ->
                                haptic(ExpressiveHaptic.Tap)
                                ConnectionManager.settings.update { s ->
                                    s.copy(
                                        tcpBufferPreset = runCatching {
                                            TcpBufferPreset.valueOf(key)
                                        }.getOrDefault(TcpBufferPreset.AUTO),
                                    )
                                }
                            },
                            supportingText = stringResource(R.string.conn_tcp_buffer_hint),
                            modifier = Modifier.fillMaxWidth(),
                        )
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
                GroupedAccordionSection(stringResource(R.string.group_advanced), Modifier.padding(top = 16.dp), icon = Icons.Rounded.Code, badgeColor = androidx.compose.ui.graphics.Color(0xFF9333EA)) {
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
                    GroupedRow(position = RowPosition.MIDDLE) {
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
                    // v1.1.7, new Advanced picker: the NAT keepalive handed to
                    // every WireGuard-family profile that carries none of its
                    // own - the global answer to "it drops when my phone sleeps"
                    // on carriers that recycle idle mappings fast.
                    GroupedRow(position = RowPosition.BOTTOM) {
                        SelectionField(
                            label = stringResource(R.string.adv_keepalive),
                            selectedKey = settings.keepaliveSecs.toString(),
                            options = listOf(0, 10, 25, 45).map { secs ->
                                DropdownOption(
                                    secs.toString(),
                                    if (secs == 0) stringResource(R.string.adv_keepalive_off)
                                    else stringResource(R.string.adv_keepalive_secs, secs),
                                )
                            },
                            onSelect = { key ->
                                haptic(ExpressiveHaptic.Tap)
                                ConnectionManager.settings.update { s -> s.copy(keepaliveSecs = key.toInt()) }
                            },
                            supportingText = stringResource(R.string.adv_keepalive_hint),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                // Overlay -------------------------------------------------------------
                // v1.0.16: the floating speed bubble is retired on request -
                // it had no purpose of its own. The status notification
                // carries the live numbers now, so no overlay layer is needed.

                // Core --------------------------------------------------------------
                GroupedAccordionSection(stringResource(R.string.group_core), Modifier.padding(top = 16.dp), icon = Icons.Rounded.Memory, badgeColor = androidx.compose.ui.graphics.Color(0xFF334155)) {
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
                GroupedAccordionSection(stringResource(R.string.about), Modifier.padding(top = 16.dp), icon = Icons.Rounded.Info, badgeColor = androidx.compose.ui.graphics.Color(0xFF64748B)) {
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
                                handle = "aliem061",
                                url = "https://instagram.com/aliem061",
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
            updateResult = CoreUpdater.check(context.applicationContext)
        }
    }
    if (showUpdateDialog) {
        AetherAlertDialog(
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
        AetherAlertDialog(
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

    if (confirmEraseTraces) {
        AetherAlertDialog(
            onDismissRequest = { confirmEraseTraces = false },
            title = { Text(stringResource(R.string.privacy_erase)) },
            text = { Text(stringResource(R.string.privacy_erase_confirm)) },
            confirmButton = {
                SoftTextButton(onClick = {
                    confirmEraseTraces = false
                    scope.launch {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            PrivacySweep.wipe(context)
                        }
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.privacy_erase_done),
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                SoftTextButton(onClick = { confirmEraseTraces = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    // v1.1.4: the back-to-defaults confirmation. The body says exactly what
    // the reset touches and what it does NOT, so the tap is never a surprise.
    if (confirmResetDefaults) {
        AetherAlertDialog(
            onDismissRequest = { confirmResetDefaults = false },
            title = { Text(stringResource(R.string.privacy_reset_defaults)) },
            text = { Text(stringResource(R.string.privacy_reset_defaults_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmResetDefaults = false
                    ConnectionManager.settings.resetToDefaults()
                    // The reset also returns the launcher identity to the
                    // real Aether entry, matching the stored default.
                    runCatching { StealthLauncher.apply(context, LauncherDisguise.DEFAULT) }
                    haptic(com.aethergui.app.ui.motion.ExpressiveHaptic.Confirm)
                    scope.launch {
                        snackbar.showSnackbar(context.getString(R.string.privacy_reset_defaults_done))
                    }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                SoftTextButton(onClick = { confirmResetDefaults = false }) { Text(stringResource(R.string.cancel)) }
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
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(
                value = checked, enabled = enabled,
                role = androidx.compose.ui.semantics.Role.Switch,
                onValueChange = onChange,
            ),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (!hint.isNullOrBlank()) {
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        AetherSwitch(checked = checked, enabled = enabled, onCheckedChange = onChange)
    }
}

@Composable
private fun SettingLink(title: String, hint: String?, value: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (!hint.isNullOrBlank()) {
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        AnimatedContent(
            targetState = value,
            transitionSpec = {
                fadeIn(androidx.compose.animation.core.tween(160)) togetherWith
                    fadeOut(androidx.compose.animation.core.tween(110))
            },
            label = "settingLinkValue",
        ) { current ->
            if (current.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.premiumEdge(RoundedCornerShape(50)),
                ) {
                    Text(
                        current,
                        style = com.aethergui.app.ui.theme.AetherTextStyles.dataMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

private fun batteryIgnored(context: android.content.Context): Boolean {
    val pm = context.getSystemService(android.os.PowerManager::class.java) ?: return false
    return pm.isIgnoringBatteryOptimizations(context.packageName)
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
