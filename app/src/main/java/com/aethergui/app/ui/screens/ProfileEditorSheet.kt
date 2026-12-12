@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.aethergui.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.aethergui.app.R
import com.aethergui.app.core.Method
import com.aethergui.app.core.Noize
import com.aethergui.app.core.Profile
import com.aethergui.app.core.ScanMode
import com.aethergui.app.core.methodLabel
import com.aethergui.app.ui.components.SectionEyebrow
import java.util.UUID

/**
 * Bottom-sheet capture pattern: name and method first, endpoint details next,
 * extras last, full-width primary action at the bottom.
 */
@Composable
fun ProfileEditorSheet(
    initial: Profile?,
    onDismiss: () -> Unit,
    onSave: (Profile) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var method by remember { mutableStateOf(initial?.method ?: Method.MASQUE) }
    var peer by remember { mutableStateOf(initial?.peer ?: "") }
    var sni by remember { mutableStateOf(initial?.sni ?: "") }
    var scanMode by remember { mutableStateOf(initial?.scanMode ?: ScanMode.BALANCED) }
    var nat64 by remember { mutableStateOf(initial?.nat64 ?: "") }
    var exitLoc by remember { mutableStateOf(initial?.exitLoc ?: "") }
    var noize by remember { mutableStateOf(initial?.noize ?: Noize.OFF) }
    var h2 by remember { mutableStateOf(initial?.h2 ?: false) }
    var fragment by remember { mutableStateOf(initial?.fragment ?: false) }
    var extraArgs by remember { mutableStateOf(initial?.extraArgs ?: "") }

    val nameError = name.isBlank()
    val peerError = peer.isNotBlank() && !Regex("^\\S+:\\d+$").matches(peer.trim())

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(if (initial == null) R.string.add_profile else R.string.edit_profile),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.profile_name)) },
                singleLine = true,
                isError = nameError,
                supportingText = { if (nameError) Text(stringResource(R.string.profiles_missing_name)) },
                modifier = Modifier.fillMaxWidth(),
            )

            SectionEyebrow(stringResource(R.string.profile_method))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(Method.MASQUE, Method.WG, Method.GOOL).forEach { m ->
                        FilterChip(
                            selected = method == m,
                            onClick = { method = m },
                            label = { Text(m.methodLabel) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(Method.GOOL_CLASSIC, Method.MIM, Method.TOR).forEach { m ->
                        FilterChip(
                            selected = method == m,
                            onClick = { method = m },
                            label = { Text(m.methodLabel) },
                        )
                    }
                }
            }

            OutlinedTextField(
                value = peer,
                onValueChange = { peer = it },
                label = { Text(stringResource(R.string.profile_peer)) },
                supportingText = { Text(stringResource(R.string.profile_peer_hint)) },
                singleLine = true,
                isError = peerError,
                modifier = Modifier.fillMaxWidth(),
            )

            if (method != Method.WG && method != Method.GOOL_CLASSIC) {
                OutlinedTextField(
                    value = sni,
                    onValueChange = { sni = it },
                    label = { Text(stringResource(R.string.profile_sni)) },
                    supportingText = { Text(stringResource(R.string.profile_sni_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            SectionEyebrow(stringResource(R.string.profile_scan_mode))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                val modes = listOf(
                    ScanMode.TURBO to R.string.scan_turbo,
                    ScanMode.BALANCED to R.string.scan_balanced,
                    ScanMode.THOROUGH to R.string.scan_thorough,
                )
                modes.forEachIndexed { index, (mode, label) ->
                    SegmentedButton(
                        selected = scanMode == mode,
                        onClick = { scanMode = mode },
                        shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                        label = { Text(stringResource(label)) },
                    )
                }
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                val modes = listOf(
                    ScanMode.STEALTH to R.string.scan_stealth,
                    ScanMode.IRONCLAD to R.string.scan_ironclad,
                )
                modes.forEachIndexed { index, (mode, label) ->
                    SegmentedButton(
                        selected = scanMode == mode,
                        onClick = { scanMode = mode },
                        shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                        label = { Text(stringResource(label)) },
                    )
                }
            }

            if (method == Method.GOOL) {
                OutlinedTextField(
                    value = nat64,
                    onValueChange = { nat64 = it },
                    label = { Text(stringResource(R.string.profile_nat64)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            OutlinedTextField(
                value = exitLoc,
                onValueChange = { exitLoc = it },
                label = { Text(stringResource(R.string.profile_exit_loc)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            SectionEyebrow(stringResource(R.string.profile_noize))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Noize.OFF to R.string.noize_off,
                    Noize.NORMAL to R.string.noize_normal,
                    Noize.AGGRESSIVE to R.string.noize_aggressive,
                    Noize.FIREWALL to R.string.noize_firewall,
                ).forEach { (n, label) ->
                    FilterChip(
                        selected = noize == n,
                        onClick = { noize = n },
                        label = { Text(stringResource(label)) },
                    )
                }
            }

            SwitchRow(stringResource(R.string.profile_h2), h2) { h2 = it }
            SwitchRow(stringResource(R.string.profile_fragment), fragment) { fragment = it }

            OutlinedTextField(
                value = extraArgs,
                onValueChange = { extraArgs = it },
                label = { Text(stringResource(R.string.profile_extra_args)) },
                supportingText = { Text(stringResource(R.string.profile_extra_args_hint)) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                Modifier.fillMaxWidth().padding(bottom = 24.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel))
                }
                Button(
                    enabled = !nameError && !peerError,
                    onClick = {
                        onSave(
                            (initial ?: Profile(id = UUID.randomUUID().toString(), name = ""))
                                .copy(
                                    name = name.trim(),
                                    method = method,
                                    peer = peer.trim(),
                                    sni = sni.trim(),
                                    scanMode = scanMode,
                                    nat64 = nat64.trim(),
                                    exitLoc = exitLoc.trim(),
                                    noize = noize,
                                    h2 = h2,
                                    fragment = fragment,
                                    extraArgs = extraArgs.trim(),
                                ),
                        )
                    },
                    modifier = Modifier.padding(start = 12.dp),
                ) {
                    Text(stringResource(R.string.save))
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
