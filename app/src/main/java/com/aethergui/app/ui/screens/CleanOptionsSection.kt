@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.aethergui.app.ui.screens

import android.app.Activity
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.R
import com.aethergui.app.core.Accent
import com.aethergui.app.core.AutoDisconnect
import com.aethergui.app.core.CleanOptions
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionPreset
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.EncryptedBackup
import com.aethergui.app.core.LanguageMode
import com.aethergui.app.core.Settings
import com.aethergui.app.core.SubAutoUpdate
import com.aethergui.app.core.ThemeMode
import com.aethergui.app.core.TrafficMode
import com.aethergui.app.ui.components.AetherAlertDialog
import com.aethergui.app.ui.components.AetherSwitch
import com.aethergui.app.ui.components.DropdownOption
import com.aethergui.app.ui.components.GroupedAccordionSection
import com.aethergui.app.ui.components.GroupedRow
import com.aethergui.app.ui.components.RowPosition
import com.aethergui.app.ui.components.SelectionField
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.softPopOnChange
import com.aethergui.app.ui.motion.softPressed
import com.aethergui.app.ui.theme.schemes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The clean-options section of Settings: one collapsed accordion holding
 * the preset, the subscription schedule, the auto-disconnect timer, the
 * Wi-Fi/mobile rule and the encrypted full backup - five rows, no new
 * tab, nothing added to Home or Configs. The accent picker lives in
 * Appearance ([AccentPickerRow]); Stats opens from the Home usage card.
 */
@Composable
fun CleanOptionsSection(snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = rememberHaptics()
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()

    // -- encrypted backup state (passwords never enter saved state) ----------
    var passwordDialog by remember { mutableStateOf<BackupStep?>(null) }
    var password by remember { mutableStateOf("") }
    var passwordAgain by remember { mutableStateOf("") }
    var passwordErrorRes by remember { mutableStateOf<Int?>(null) }
    var pendingExportPassword by remember { mutableStateOf<String?>(null) }
    var pendingRestoreText by remember { mutableStateOf<String?>(null) }
    var pendingPayload by remember { mutableStateOf<EncryptedBackup.Payload?>(null) }
    var backupBusy by remember { mutableStateOf(false) }

    fun closePasswordDialog() {
        passwordDialog = null
        password = ""
        passwordAgain = ""
        passwordErrorRes = null
    }

    val backupSaver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val exportPassword = pendingExportPassword
        pendingExportPassword = null
        if (uri == null || exportPassword == null) return@rememberLauncherForActivityResult
        backupBusy = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val sealed = EncryptedBackup.export(exportPassword)
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(sealed.toByteArray(Charsets.UTF_8))
                    } ?: error("no output stream")
                }.isSuccess
            }
            backupBusy = false
            snackbar.showSnackbar(
                context.getString(
                    if (ok) R.string.enc_backup_saved else R.string.enc_backup_failed,
                ),
            )
        }
    }

    val backupPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        backupBusy = true
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        // A full backup with thousands of configs is a few
                        // MB; anything past 64 MB is not one of ours.
                        val bytes = input.readBytes()
                        check(bytes.size <= 64 * 1024 * 1024)
                        String(bytes, Charsets.UTF_8)
                    }
                }.getOrNull()
            }
            backupBusy = false
            if (text.isNullOrBlank()) {
                snackbar.showSnackbar(context.getString(R.string.enc_restore_not_backup))
            } else {
                pendingRestoreText = text
                passwordDialog = BackupStep.RESTORE
            }
        }
    }

    // -- network rule: VPN consent is asked when the rule is switched
    // on, not discovered missing later on mobile data. Refusing the
    // system dialog leaves the rule off and says why. SOCKS mode opens
    // no TUN interface and needs no consent.
    val vpnConsentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            ConnectionManager.settings.update {
                it.copy(networkRuleWifiMobile = true)
            }
        } else {
            scope.launch {
                snackbar.showSnackbar(
                    context.getString(R.string.error_vpn_permission),
                )
            }
        }
    }

    fun setNetworkRule(checked: Boolean) {
        haptic(ExpressiveHaptic.Tap)
        if (!checked ||
            settings.defaultMode == TrafficMode.SOCKS ||
            ConnectionManager.vpnPrepared(context)
        ) {
            ConnectionManager.settings.update {
                it.copy(networkRuleWifiMobile = checked)
            }
            return
        }
        val prepare = runCatching { VpnService.prepare(context) }.getOrNull()
        if (prepare == null) {
            ConnectionManager.settings.update {
                it.copy(networkRuleWifiMobile = true)
            }
        } else {
            runCatching { vpnConsentLauncher.launch(prepare) }
                .onFailure {
                    scope.launch {
                        snackbar.showSnackbar(
                            context.getString(R.string.error_vpn_permission),
                        )
                    }
                }
        }
    }

    GroupedAccordionSection(
        stringResource(R.string.clean_group),
        Modifier.padding(top = 16.dp),
        icon = Icons.Rounded.AutoAwesome,
        badgeColor = Color(0xFF0F766E),
    ) {
        // 2. One-tap presets over existing settings.
        GroupedRow(position = RowPosition.TOP) {
            SelectionField(
                label = stringResource(R.string.preset_label),
                selectedKey = settings.connectionPreset.name,
                options = listOf(
                    DropdownOption(ConnectionPreset.NONE.name, stringResource(R.string.preset_none)),
                    DropdownOption(ConnectionPreset.FAST.name, stringResource(R.string.preset_fast)),
                    DropdownOption(ConnectionPreset.STABLE.name, stringResource(R.string.preset_stable)),
                    DropdownOption(ConnectionPreset.LOW_POWER.name, stringResource(R.string.preset_low_power)),
                ),
                onSelect = { key ->
                    haptic(ExpressiveHaptic.Tap)
                    val preset = ConnectionPreset.valueOf(key)
                    val before = ConnectionManager.settings.settings.value
                    ConnectionManager.settings.update { CleanOptions.applyPreset(it, preset) }
                    if (preset != ConnectionPreset.NONE) {
                        // Core-facing values are read at core launch.
                        // While connected, offer the existing clean
                        // reconnect (the profile-switch core relaunch
                        // on the same profile) instead of silently
                        // deferring everything to the next connect.
                        val offerReconnect =
                            ConnectionManager.state.value == ConnectionState.CONNECTED &&
                                CleanOptions.presetCoreFacingChanged(
                                    before,
                                    CleanOptions.applyPreset(before, preset),
                                ) &&
                                ConnectionManager.activeProfile() != null
                        scope.launch {
                            if (offerReconnect) {
                                val result = snackbar.showSnackbar(
                                    message = context.getString(
                                        R.string.preset_applied_reconnect,
                                    ),
                                    actionLabel = context.getString(
                                        R.string.preset_reconnect_action,
                                    ),
                                    withDismissAction = true,
                                    duration = SnackbarDuration.Long,
                                )
                                if (result == SnackbarResult.ActionPerformed) {
                                    ConnectionManager.activeProfile()?.id?.let { id ->
                                        ConnectionManager.switchProfile(context, id)
                                    }
                                }
                            } else {
                                snackbar.showSnackbar(
                                    context.getString(R.string.preset_applied),
                                )
                            }
                        }
                    }
                },
                supportingText = stringResource(R.string.preset_hint),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        // 1. Scheduled subscription refresh, tunnel only.
        GroupedRow(position = RowPosition.MIDDLE) {
            SelectionField(
                label = stringResource(R.string.sub_auto_label),
                selectedKey = settings.subAutoUpdate.name,
                options = listOf(
                    DropdownOption(SubAutoUpdate.OFF.name, stringResource(R.string.off)),
                    DropdownOption(SubAutoUpdate.HOURS_6.name, stringResource(R.string.sub_auto_6h)),
                    DropdownOption(SubAutoUpdate.HOURS_12.name, stringResource(R.string.sub_auto_12h)),
                    DropdownOption(SubAutoUpdate.DAILY.name, stringResource(R.string.sub_auto_daily)),
                ),
                onSelect = { key ->
                    haptic(ExpressiveHaptic.Tap)
                    ConnectionManager.settings.update {
                        it.copy(subAutoUpdate = SubAutoUpdate.valueOf(key))
                    }
                },
                supportingText = stringResource(R.string.sub_auto_hint),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        // 3. Auto-disconnect timer.
        GroupedRow(position = RowPosition.MIDDLE) {
            SelectionField(
                label = stringResource(R.string.auto_disconnect_label),
                selectedKey = settings.autoDisconnect.name,
                options = listOf(
                    DropdownOption(AutoDisconnect.OFF.name, stringResource(R.string.off)),
                    DropdownOption(AutoDisconnect.MINUTES_30.name, stringResource(R.string.auto_disconnect_30m)),
                    DropdownOption(AutoDisconnect.HOUR_1.name, stringResource(R.string.auto_disconnect_1h)),
                    DropdownOption(AutoDisconnect.HOURS_2.name, stringResource(R.string.auto_disconnect_2h)),
                ),
                onSelect = { key ->
                    haptic(ExpressiveHaptic.Tap)
                    ConnectionManager.settings.update {
                        it.copy(autoDisconnect = AutoDisconnect.valueOf(key))
                    }
                },
                supportingText = stringResource(R.string.auto_disconnect_hint),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        // 6. Network rule (transport only, no SSID/location).
        GroupedRow(position = RowPosition.MIDDLE) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .toggleable(
                        value = settings.networkRuleWifiMobile,
                        role = Role.Switch,
                        onValueChange = { checked -> setNetworkRule(checked) },
                    ),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.network_rule_label),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        stringResource(R.string.network_rule_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                AetherSwitch(
                    checked = settings.networkRuleWifiMobile,
                    onCheckedChange = { checked -> setNetworkRule(checked) },
                )
            }
        }
        // 4. Encrypted full backup / restore.
        GroupedRow(position = RowPosition.BOTTOM) {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.enc_backup_label),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    stringResource(R.string.enc_backup_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        enabled = !backupBusy,
                        onClick = {
                            haptic(ExpressiveHaptic.Tap)
                            passwordDialog = BackupStep.EXPORT
                        },
                    ) { Text(stringResource(R.string.enc_backup_export)) }
                    TextButton(
                        enabled = !backupBusy,
                        onClick = {
                            haptic(ExpressiveHaptic.Tap)
                            backupPicker.launch(arrayOf("*/*"))
                        },
                    ) { Text(stringResource(R.string.enc_backup_restore)) }
                }
            }
        }
    }

    // Password entry for export (twice) and restore (once).
    val step = passwordDialog
    if (step != null) {
        AetherAlertDialog(
            onDismissRequest = { closePasswordDialog() },
            title = {
                Text(
                    stringResource(
                        if (step == BackupStep.EXPORT) {
                            R.string.enc_backup_export
                        } else {
                            R.string.enc_backup_restore
                        },
                    ),
                )
            },
            text = {
                Column {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; passwordErrorRes = null },
                        label = { Text(stringResource(R.string.enc_backup_password)) },
                        supportingText = {
                            Text(
                                stringResource(
                                    passwordErrorRes ?: R.string.enc_backup_password_hint,
                                ),
                            )
                        },
                        isError = passwordErrorRes != null,
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (step == BackupStep.EXPORT) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = passwordAgain,
                            onValueChange = { passwordAgain = it; passwordErrorRes = null },
                            label = { Text(stringResource(R.string.enc_backup_password_again)) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !backupBusy,
                    onClick = {
                        when {
                            password.length < EncryptedBackup.MIN_PASSWORD_LENGTH ->
                                passwordErrorRes = R.string.enc_backup_password_short
                            step == BackupStep.EXPORT && password != passwordAgain ->
                                passwordErrorRes = R.string.enc_backup_password_mismatch
                            step == BackupStep.EXPORT -> {
                                pendingExportPassword = password
                                closePasswordDialog()
                                backupSaver.launch("aether-backup.json")
                            }
                            else -> {
                                val text = pendingRestoreText
                                val entered = password
                                closePasswordDialog()
                                if (text == null) return@TextButton
                                backupBusy = true
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        runCatching { EncryptedBackup.decrypt(text, entered) }
                                    }
                                    backupBusy = false
                                    result.fold(
                                        onSuccess = { payload -> pendingPayload = payload },
                                        onFailure = { error ->
                                            val reason = (error as? EncryptedBackup.BackupException)
                                                ?.reason
                                            snackbar.showSnackbar(
                                                context.getString(
                                                    if (reason == EncryptedBackup.BackupException.Reason.NOT_A_BACKUP) {
                                                        R.string.enc_restore_not_backup
                                                    } else {
                                                        R.string.enc_restore_wrong
                                                    },
                                                ),
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    },
                ) {
                    Text(
                        stringResource(
                            if (step == BackupStep.EXPORT) {
                                R.string.enc_backup_export
                            } else {
                                R.string.enc_backup_restore
                            },
                        ),
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { closePasswordDialog() }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    // Restore replaces everything: confirm with the real counts first.
    val payload = pendingPayload
    if (payload != null) {
        AetherAlertDialog(
            onDismissRequest = { pendingPayload = null },
            title = { Text(stringResource(R.string.enc_restore_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.enc_restore_body,
                        payload.profiles.size,
                        payload.subscriptions.size,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !backupBusy,
                    onClick = {
                        pendingPayload = null
                        backupBusy = true
                        scope.launch {
                            // Never swap configs/settings under a live
                            // session; the person reconnects when ready.
                            val state = ConnectionManager.state.value
                            if (state == ConnectionState.CONNECTED ||
                                state == ConnectionState.CONNECTING
                            ) {
                                ConnectionManager.disconnect(context)
                            }
                            val counts = withContext(Dispatchers.IO) {
                                runCatching { EncryptedBackup.apply(payload) }.getOrNull()
                            }
                            backupBusy = false
                            if (counts != null) {
                                applyRestoredLanguage(
                                    ConnectionManager.settings.settings.value.language,
                                )
                                haptic(ExpressiveHaptic.Confirm)
                                snackbar.showSnackbar(
                                    context.getString(
                                        R.string.enc_restore_done, counts.first, counts.second,
                                    ),
                                )
                            } else {
                                snackbar.showSnackbar(
                                    context.getString(R.string.enc_backup_failed),
                                )
                            }
                        }
                    },
                ) { Text(stringResource(R.string.enc_restore_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingPayload = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

private enum class BackupStep { EXPORT, RESTORE }

private fun applyRestoredLanguage(mode: LanguageMode) {
    val locales = when (mode) {
        LanguageMode.SYSTEM -> androidx.core.os.LocaleListCompat.getEmptyLocaleList()
        LanguageMode.FA -> androidx.core.os.LocaleListCompat.forLanguageTags("fa")
        LanguageMode.EN -> androidx.core.os.LocaleListCompat.forLanguageTags("en")
        LanguageMode.AR -> androidx.core.os.LocaleListCompat.forLanguageTags("ar")
    }
    androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(locales)
}

/**
 * 7. Accent colour picker for Appearance: one row of swatches drawn
 * from the real palettes, so what is tapped is what the theme paints.
 * Noir keeps its black-and-white scheme by design; the hint says so
 * instead of letting the tap look broken.
 */
@Composable
fun AccentPickerRow(settings: Settings) {
    val haptic = rememberHaptics()
    GroupedRow(position = RowPosition.MIDDLE) {
        Column(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.accent), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(
                    if (settings.themeMode == ThemeMode.NOIR) {
                        R.string.accent_noir_hint
                    } else {
                        R.string.accent_hint
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
            FlowRow(
                Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Accent.entries.forEach { accent ->
                    val selected = settings.accent == accent
                    val name = stringResource(accentNameRes(accent))
                    val interaction = remember {
                        androidx.compose.foundation.interaction.MutableInteractionSource()
                    }
                    Box(
                        Modifier.size(44.dp)
                            .softPressed(interaction, pressedScale = 0.92f)
                            .softPopOnChange(key = selected, scale = 1.08f)
                            .clip(CircleShape)
                            .background(schemes(accent).second.primary)
                            .border(
                                width = if (selected) 3.dp else 1.dp,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                                shape = CircleShape,
                            )
                            .clickable(interactionSource = interaction, indication = null) {
                                haptic(ExpressiveHaptic.Tap)
                                ConnectionManager.settings.update { it.copy(accent = accent) }
                            }
                            .semantics {
                                contentDescription = name
                                stateDescription = if (selected) "selected" else ""
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            androidx.compose.material3.Icon(
                                Icons.Rounded.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.width(0.dp))
            Text(
                stringResource(accentNameRes(settings.accent)),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

private fun accentNameRes(accent: Accent): Int = when (accent) {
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
    Accent.ZED -> R.string.accent_zed
}
