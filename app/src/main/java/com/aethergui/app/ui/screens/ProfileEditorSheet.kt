@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.aethergui.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.matchParentSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.R
import com.aethergui.app.core.Countries
import com.aethergui.app.core.IpScanner
import com.aethergui.app.core.Method
import com.aethergui.app.core.Noize
import com.aethergui.app.core.Profile
import com.aethergui.app.core.ScanMode
import com.aethergui.app.core.SniPresets
import com.aethergui.app.core.methodLabel
import com.aethergui.app.ui.components.Flag
import com.aethergui.app.ui.components.SectionEyebrow
import com.aethergui.app.ui.theme.AetherTextStyles
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

/** Which pane of the profile editor sheet is showing. */
private enum class EditorPane { FORM, COUNTRY, SCANNER }

/**
 * Bottom-sheet capture pattern: name and method first, endpoint details next,
 * extras last, full-width primary action at the bottom. The exit-country
 * picker and the endpoint scanner swap in as second panes of the same sheet
 * instead of stacking sheets on sheets.
 */
@Composable
fun ProfileEditorSheet(
    initial: Profile?,
    onDismiss: () -> Unit,
    onSave: (Profile) -> Unit,
) {
    var pane by remember { mutableStateOf(EditorPane.FORM) }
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
        AnimatedContent(
            targetState = pane,
            transitionSpec = {
                (fadeIn(androidx.compose.animation.core.spring()) + scaleIn(initialScale = 0.96f))
                    .togetherWith(fadeOut() + scaleOut(targetScale = 0.96f))
            },
            label = "editor-pane",
        ) { currentPane ->
            when (currentPane) {
                EditorPane.FORM -> Column(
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
                        trailingIcon = {
                            IconButton(onClick = { pane = EditorPane.SCANNER }) {
                                Icon(
                                    Icons.Rounded.Radar,
                                    contentDescription = stringResource(R.string.scanner_title),
                                )
                            }
                        },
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
                        SectionEyebrow(stringResource(R.string.sni_suggestions))
                        Text(
                            text = stringResource(R.string.sni_suggestions_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SniPresets.DOMAINS.forEach { domain ->
                                SuggestionChip(
                                    onClick = { sni = toggleSuggestion(sni, domain) },
                                    label = {
                                        Text(
                                            domain,
                                            style = AetherTextStyles.dataSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    },
                                )
                            }
                        }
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
                        SectionEyebrow(stringResource(R.string.profile_nat64))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            (listOf("") + Countries.NAT64_CHOICES).forEach { c ->
                                FilterChip(
                                    selected = nat64.equals(c, ignoreCase = true),
                                    onClick = { nat64 = c },
                                    leadingIcon = if (c.isNotEmpty()) {
                                        { Flag(c, Modifier.size(22.dp, 16.dp)) }
                                    } else {
                                        null
                                    },
                                    label = {
                                        Text(
                                            if (c.isEmpty()) stringResource(R.string.off) else c,
                                            style = AetherTextStyles.dataSmall,
                                        )
                                    },
                                )
                            }
                        }
                    }

                    SectionEyebrow(stringResource(R.string.profile_exit_loc))
                    Box(Modifier.fillMaxWidth()) {
                        val interaction = remember { MutableInteractionSource() }
                        OutlinedTextField(
                            value = if (exitLoc.isBlank()) stringResource(R.string.exit_loc_auto)
                            else "${Countries.displayName(exitLoc)} · $exitLoc",
                            onValueChange = {},
                            readOnly = true,
                            singleLine = true,
                            leadingIcon = { Flag(exitLoc, Modifier.size(26.dp, 18.dp)) },
                            trailingIcon = { Icon(Icons.Rounded.Place, contentDescription = null) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Box(
                            Modifier
                                .matchParentSize()
                                .clickable(interactionSource = interaction, indication = null) {
                                    pane = EditorPane.COUNTRY
                                },
                        )
                    }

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
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 24.dp),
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
                                            exitLoc = exitLoc.trim().uppercase(Locale.US),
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

                EditorPane.COUNTRY -> CountryPane(
                    current = exitLoc,
                    onPick = { exitLoc = it },
                    onBack = { pane = EditorPane.FORM },
                )

                EditorPane.SCANNER -> ScannerPane(
                    onPick = { ip, port -> peer = "$ip:$port" },
                    onBack = { pane = EditorPane.FORM },
                )
            }
        }
    }
}

/** Tap a suggestion: adds it, tap again to remove; keeps a comma list. */
private fun toggleSuggestion(current: String, domain: String): String {
    val parts = current.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    return if (parts.any { it.equals(domain, ignoreCase = true) }) {
        parts.filterNot { it.equals(domain, ignoreCase = true) }.joinToString(", ")
    } else {
        (parts + domain).joinToString(", ")
    }
}

/**
 * Full ISO country picker: system-localized names, bundled SVG flags, search
 * by name or code, "automatic" first.
 */
@Composable
private fun CountryPane(
    current: String,
    onPick: (String) -> Unit,
    onBack: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val locale = Locale.getDefault()
    val list = remember(query) {
        val q = query.trim().lowercase(locale)
        if (q.isEmpty()) Countries.CODES
        else Countries.CODES.filter { code ->
            code.lowercase(locale).contains(q) || Countries.displayName(code, locale).lowercase(locale).contains(q)
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
            }
            Text(
                text = stringResource(R.string.exit_loc_title),
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(stringResource(R.string.country_search)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 8.dp),
        )
        LazyColumn(
            modifier = Modifier.heightIn(max = 440.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item(key = "__auto__") {
                CountryRow(
                    code = "",
                    title = stringResource(R.string.exit_loc_auto),
                    selected = current.isBlank(),
                    onClick = { onPick("") },
                )
            }
            items(list, key = { it }) { code ->
                CountryRow(
                    code = code,
                    title = Countries.displayName(code, locale),
                    selected = current.equals(code, ignoreCase = true),
                    onClick = { onPick(code) },
                )
            }
        }
        Spacer8()
    }
}

@Composable
private fun CountryRow(code: String, title: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Flag(code, Modifier.size(26.dp, 18.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            if (code.isNotBlank()) {
                Text(
                    text = code,
                    style = AetherTextStyles.dataSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (selected) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = stringResource(R.string.active_badge),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/**
 * Endpoint scanner pane: preset Cloudflare ranges or a custom CIDR, live
 * latency-sorted findings, tap one to use it as the peer.
 */
@Composable
private fun ScannerPane(
    onPick: (String, Int) -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var rangeSpec by rememberSaveable { mutableStateOf(IpScanner.PRESETS.first().cidr) }
    var presetCidr by rememberSaveable { mutableStateOf(IpScanner.PRESETS.first().cidr) }
    var portText by rememberSaveable { mutableStateOf("443") }
    var job by remember { mutableStateOf<Job?>(null) }

    val results by IpScanner.results.collectAsStateWithLifecycle()
    val progress by IpScanner.progress.collectAsStateWithLifecycle()
    val port = portText.toIntOrNull() ?: 0
    val running = job?.isActive == true

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
            }
            Text(
                text = stringResource(R.string.scanner_title),
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        Text(
            text = stringResource(R.string.scanner_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IpScanner.PRESETS.forEach { preset ->
                FilterChip(
                    selected = presetCidr == preset.cidr && rangeSpec == preset.cidr,
                    onClick = {
                        presetCidr = preset.cidr
                        rangeSpec = preset.cidr
                    },
                    label = { Text(preset.label, style = AetherTextStyles.dataSmall) },
                )
            }
        }

        OutlinedTextField(
            value = rangeSpec,
            onValueChange = {
                rangeSpec = it
                if (it != presetCidr) presetCidr = ""
            },
            label = { Text(stringResource(R.string.scanner_range)) },
            supportingText = { Text(stringResource(R.string.scanner_range_hint)) },
            singleLine = true,
            isError = !running && IpScanner.parseRange(rangeSpec) == null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = portText,
            onValueChange = { raw ->
                portText = raw.filter(Char::isDigit).take(5)
            },
            label = { Text(stringResource(R.string.scanner_port)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )

        if (running) {
            LinearWavyProgressIndicator(
                progress = {
                    if (progress.total > 0) progress.done.toFloat() / progress.total else 0f
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = stringResource(
                    R.string.scanner_progress,
                    progress.done,
                    progress.total,
                    results.size,
                ),
                style = AetherTextStyles.dataSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = {
                    scope.launch {
                        job?.cancelAndJoin()
                        job = null
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.scanner_stop))
            }
        } else {
            Button(
                enabled = IpScanner.parseRange(rangeSpec) != null && port in 1..65535,
                onClick = {
                    scope.launch {
                        job?.cancelAndJoin()
                        job = IpScanner.startScan(scope, rangeSpec, port)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.scanner_start))
            }
        }

        if (!running && progress.total > 0 && !progress.running) {
            Text(
                text = stringResource(R.string.scanner_finished, results.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (results.isEmpty() && running) {
            Text(
                text = stringResource(R.string.scanner_waiting),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (results.isEmpty() && progress.total > 0 && !progress.running) {
            Text(
                text = stringResource(R.string.scanner_none),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(results, key = { it.ip }) { hit ->
                    Surface(
                        onClick = { onPick(hit.ip, port) },
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = hit.ip,
                                style = AetherTextStyles.dataMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = stringResource(R.string.scanner_latency, hit.latencyMs),
                                style = AetherTextStyles.dataSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
        Spacer8()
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

/** Small bottom breathing room inside the sheet panes. */
@Composable
private fun Spacer8() {
    androidx.compose.foundation.layout.Spacer(Modifier.size(24.dp))
}
