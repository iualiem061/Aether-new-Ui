package com.aethergui.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.aethergui.app.core.AetherArgs
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.CoreUpdater
import com.aethergui.app.core.LanguageMode
import com.aethergui.app.core.ThemeMode
import com.aethergui.app.core.TlsFingerprint
import com.aethergui.app.core.TrafficMode
import com.aethergui.app.ui.components.DropdownOption
import com.aethergui.app.ui.components.GithubIcon
import com.aethergui.app.ui.components.GroupedRow
import com.aethergui.app.ui.components.GroupedSection
import com.aethergui.app.ui.components.InstagramIcon
import com.aethergui.app.ui.components.RowPosition
import com.aethergui.app.ui.components.SelectionField
import com.aethergui.app.ui.components.TelegramIcon
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.util.Format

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
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    val haptic = rememberHaptics()
    var sub by rememberSaveable { mutableStateOf(SubScreen.NONE) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<CoreUpdater.Result?>(null) }
    var confirmResetIdentities by remember { mutableStateOf(false) }

    val back: () -> Unit = { sub = SubScreen.NONE }

    when (sub) {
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
                TopAppBar(
                    title = { Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineSmall) },
                )

                // Appearance --------------------------------------------------------
                GroupedSection(stringResource(R.string.group_appearance)) {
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
                            Row(
                                Modifier.padding(top = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Accent.entries.forEach { accent ->
                                    Surface(
                                        shape = CircleShape,
                                        color = accentPreviewColor(accent),
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape),
                                        onClick = {
                                            haptic(ExpressiveHaptic.Tap)
                                            ConnectionManager.settings.update { it.copy(accent = accent, dynamicColor = false) }
                                        },
                                        border = if (settings.accent == accent) {
                                            androidx.compose.foundation.BorderStroke(
                                                3.dp,
                                                MaterialTheme.colorScheme.primary,
                                            )
                                        } else {
                                            null
                                        },
                                    ) {}
                                }
                            }
                        }
                    }
                    GroupedRow(position = RowPosition.BOTTOM) {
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
                }

                // Connection --------------------------------------------------------
                GroupedSection(stringResource(R.string.group_connection), Modifier.padding(top = 24.dp)) {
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
                GroupedSection(stringResource(R.string.group_privacy), Modifier.padding(top = 24.dp)) {
                    GroupedRow(position = RowPosition.TOP) {
                        SettingSwitch(
                            label = stringResource(R.string.app_lock),
                            hint = stringResource(R.string.app_lock_hint),
                            checked = settings.appLock,
                        ) { checked ->
                            ConnectionManager.settings.update { s -> s.copy(appLock = checked) }
                        }
                    }
                    GroupedRow(position = RowPosition.BOTTOM) {
                        TextButton(onClick = { confirmResetIdentities = true }) {
                            Text(stringResource(R.string.reset_identity), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }

                // Keep alive ----------------------------------------------------------
                GroupedSection(stringResource(R.string.group_reliability), Modifier.padding(top = 24.dp)) {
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
                // variable from the v2.5.0 manual; nothing invented.
                GroupedSection(stringResource(R.string.group_advanced), Modifier.padding(top = 24.dp)) {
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
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text(
                                text = stringResource(R.string.adv_health),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                text = stringResource(R.string.adv_health_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                                listOf(0, 15, 30, 60).forEachIndexed { i, secs ->
                                    SegmentedButton(
                                        selected = settings.healthCheckSecs == secs,
                                        onClick = {
                                            haptic(ExpressiveHaptic.Tap)
                                            ConnectionManager.settings.update { s -> s.copy(healthCheckSecs = secs) }
                                        },
                                        shape = SegmentedButtonDefaults.itemShape(i, 4),
                                        label = {
                                            Text(
                                                if (secs == 0) stringResource(R.string.adv_health_off)
                                                else stringResource(R.string.adv_health_secs, secs),
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text(
                                text = stringResource(R.string.adv_startup),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                text = stringResource(R.string.adv_startup_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                                listOf(0, 60, 120, 180, 240).forEachIndexed { i, secs ->
                                    SegmentedButton(
                                        selected = settings.startupSecs == secs,
                                        onClick = {
                                            haptic(ExpressiveHaptic.Tap)
                                            ConnectionManager.settings.update { s -> s.copy(startupSecs = secs) }
                                        },
                                        shape = SegmentedButtonDefaults.itemShape(i, 5),
                                        label = {
                                            Text(
                                                if (secs == 0) stringResource(R.string.adv_startup_core)
                                                else "${secs}s",
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                    GroupedRow(position = RowPosition.MIDDLE) {
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text(
                                text = stringResource(R.string.adv_cooldown),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                text = stringResource(R.string.adv_cooldown_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                                listOf(0, 60, 300, 900).forEachIndexed { i, secs ->
                                    SegmentedButton(
                                        selected = settings.endpointCooldownSecs == secs,
                                        onClick = {
                                            haptic(ExpressiveHaptic.Tap)
                                            ConnectionManager.settings.update { s -> s.copy(endpointCooldownSecs = secs) }
                                        },
                                        shape = SegmentedButtonDefaults.itemShape(i, 4),
                                        label = {
                                            Text(
                                                if (secs == 0) stringResource(R.string.adv_cooldown_core)
                                                else stringResource(R.string.adv_cooldown_secs, secs / 60),
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                    GroupedRow(position = RowPosition.BOTTOM) {
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text(
                                text = stringResource(R.string.adv_tls_fp),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                text = stringResource(R.string.adv_tls_fp_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                                TlsFingerprint.entries.forEachIndexed { i, fp ->
                                    SegmentedButton(
                                        selected = settings.tlsFingerprint == fp,
                                        onClick = {
                                            haptic(ExpressiveHaptic.Tap)
                                            ConnectionManager.settings.update { s -> s.copy(tlsFingerprint = fp) }
                                        },
                                        shape = SegmentedButtonDefaults.itemShape(i, TlsFingerprint.entries.size),
                                        label = {
                                            Text(
                                                when (fp) {
                                                    TlsFingerprint.DEFAULT -> stringResource(R.string.adv_tls_default)
                                                    TlsFingerprint.CHROME -> stringResource(R.string.adv_tls_chrome)
                                                    TlsFingerprint.PQ -> stringResource(R.string.adv_tls_pq)
                                                },
                                                maxLines = 1,
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                // Overlay -------------------------------------------------------------
                GroupedSection(stringResource(R.string.group_overlay), Modifier.padding(top = 24.dp)) {
                    GroupedRow(position = RowPosition.SOLO) {
                        SettingSwitch(
                            label = stringResource(R.string.floating_stats),
                            hint = stringResource(R.string.floating_stats_hint),
                            checked = settings.floatingStats,
                        ) { checked ->
                            ConnectionManager.settings.update { s -> s.copy(floatingStats = checked) }
                        }
                    }
                }

                // Automation -----------------------------------------------------------
                GroupedSection(stringResource(R.string.group_automation), Modifier.padding(top = 24.dp)) {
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
                GroupedSection(stringResource(R.string.group_core), Modifier.padding(top = 24.dp)) {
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
                GroupedSection(stringResource(R.string.about), Modifier.padding(top = 24.dp)) {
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
                TextButton(onClick = {
                    showUpdateDialog = false
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.AETHER_RELEASES_URL)))
                    }
                }) { Text(stringResource(R.string.open_release_page)) }
            },
            dismissButton = {
                TextButton(onClick = { showUpdateDialog = false }) { Text(stringResource(R.string.close)) }
            },
        )
    }

    if (confirmResetIdentities) {
        AlertDialog(
            onDismissRequest = { confirmResetIdentities = false },
            title = { Text(stringResource(R.string.reset_identity)) },
            text = { Text(stringResource(R.string.reset_identity_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    AetherArgs.resetIdentities(context.filesDir)
                    confirmResetIdentities = false
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmResetIdentities = false }) { Text(stringResource(R.string.cancel)) }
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
