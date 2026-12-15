package com.aethergui.app.ui.screens

import android.content.Intent
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.R
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.SmartBypass
import com.aethergui.app.core.SplitMode
import com.aethergui.app.core.TrafficMode
import com.aethergui.app.ui.components.SectionEyebrow
import com.aethergui.app.ui.components.StatusBadge
import com.aethergui.app.ui.motion.SoftIconButton
import com.aethergui.app.ui.motion.livelyShimmer
import com.aethergui.app.ui.motion.livelyStagger
import com.aethergui.app.ui.motion.livelyWobbleOnChange
import com.aethergui.app.util.Qr
import java.net.NetworkInterface

// ---------------------------------------------------------------------------------------
// Split tunneling
// ---------------------------------------------------------------------------------------

/**
 * The per-app picker, v1.0.15 edition. Two layers live here:
 *
 *  - the manual picker that always existed: blacklist/whitelist, search,
 *    checkboxes;
 *  - the Iranian-apps assist: a one-tap "add all installed Iranian apps"
 *    button and an automatic mode that re-detects them at every connect,
 *    so bank, taxi and shop apps ride the home network directly while the
 *    tunnel handles the rest.
 *
 * The list loads off the main thread now (PackageManager can take a beat on
 * older devices): a quiet shimmer stands in until the rows are real.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SplitTunnelScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    var search by rememberSaveable { mutableStateOf("") }
    // Off-thread launcher inventory; null = still scanning.
    val apps by produceState<List<com.aethergui.app.core.AppEntry>?>(
        initialValue = null,
        key1 = Unit,
    ) {
        // Off the main thread: label loading on a big app drawer can take a
        // beat, and the shimmer rows cover exactly this wait.
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            SmartBypass.installedApps(context)
        }
    }
    val filtered = apps?.filter {
        it.label.contains(search, true) || it.packageName.contains(search, true)
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.split_title), style = MaterialTheme.typography.headlineSmall) },
            navigationIcon = {
                SoftIconButton(
                    onClick = onBack,
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.close),
                )
            },
        )
        Text(
            text = stringResource(R.string.split_vpn_only),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        SingleChoiceSegmentedButtonRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            SegmentedButton(
                selected = settings.splitMode == SplitMode.BLACKLIST,
                onClick = { ConnectionManager.settings.update { s -> s.copy(splitMode = SplitMode.BLACKLIST) } },
                shape = SegmentedButtonDefaults.itemShape(0, 2),
                label = { Text(stringResource(R.string.split_mode_blacklist)) },
            )
            SegmentedButton(
                selected = settings.splitMode == SplitMode.WHITELIST,
                onClick = { ConnectionManager.settings.update { s -> s.copy(splitMode = SplitMode.WHITELIST) } },
                shape = SegmentedButtonDefaults.itemShape(1, 2),
                label = { Text(stringResource(R.string.split_mode_whitelist)) },
            )
        }

        // v1.0.15: the Iranian-apps assist. The smart toggle re-detects at
        // every connect; the button is the one-tap manual sweep. Both are
        // additive - they never remove a person's own choices.
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BrightnessAuto,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Column(
                        Modifier
                            .weight(1f)
                            .padding(horizontal = 10.dp),
                    ) {
                        Text(
                            stringResource(R.string.split_iranian_smart),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = if (settings.splitMode == SplitMode.BLACKLIST) {
                                stringResource(R.string.split_iranian_smart_hint)
                            } else {
                                stringResource(R.string.split_iranian_whitelist_note)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = settings.smartIranianBypass,
                        enabled = settings.splitMode == SplitMode.BLACKLIST,
                        onCheckedChange = { on ->
                            ConnectionManager.settings.update { s -> s.copy(smartIranianBypass = on) }
                        },
                    )
                }
                TextButton(
                    onClick = {
                        val added = SmartBypass.addIranianToBypass(context)
                        android.widget.Toast.makeText(
                            context,
                            context.getString(
                                if (added > 0) R.string.split_iranian_added else R.string.split_iranian_zero,
                                added,
                            ),
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    },
                    enabled = settings.splitMode == SplitMode.BLACKLIST,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddCircleOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer8()
                    Text(stringResource(R.string.split_add_iranian))
                }
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            placeholder = { Text(stringResource(R.string.split_search)) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )
        Text(
            text = stringResource(R.string.split_selected, settings.splitPackages.size),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(16.dp),
        )
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            if (apps == null) {
                // v1.0.15: the PackageManager scan can take a beat on older
                // devices; shimmer rows say "working", not "broken".
                items(7) { _ ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 1.dp)
                            .livelyShimmer(),
                    ) {
                        Box(Modifier.fillMaxWidth().height(52.dp))
                    }
                }
            } else if (filtered!!.isEmpty()) {
                items(1) { _ ->
                    Text(
                        text = stringResource(R.string.split_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            } else {
                items(filtered!!.size) { index ->
                    val app = filtered!![index]
                    val checked = app.packageName in settings.splitPackages
                    val iranian = SmartBypass.isIranian(app)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 1.dp)
                            .livelyStagger(index),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(app.label, style = MaterialTheme.typography.bodyLarge)
                                    if (iranian) {
                                        Spacer4()
                                        // v1.0.15: the "this one is Iranian"
                                        // marker, so the smart sweep can be
                                        // reviewed at a glance.
                                        StatusBadge(
                                            text = stringResource(R.string.split_iranian_badge),
                                            color = MaterialTheme.colorScheme.tertiary,
                                        )
                                    }
                                }
                                Text(
                                    app.packageName,
                                    style = com.aethergui.app.ui.theme.AetherTextStyles.ltrDataSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Box(Modifier.livelyWobbleOnChange(checked)) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { on ->
                                        val next = settings.splitPackages.toMutableSet()
                                        if (on) next += app.packageName else next -= app.packageName
                                        ConnectionManager.settings.update { s -> s.copy(splitPackages = next) }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Spacer8() {
    androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
}

@Composable
private fun Spacer4() {
    androidx.compose.foundation.layout.Spacer(Modifier.size(4.dp))
}

// ---------------------------------------------------------------------------------------
// Hotspot sharing (phone-to-phone)
// ---------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HotspotScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    var showQr by remember { mutableStateOf(false) }
    val port = settings.socksPort
    val address = localProxyAddress()

    Column(
        Modifier
            .fillMaxSize()
            .padding(bottom = 24.dp),
    ) {
        TopAppBar(
            title = { Text(stringResource(R.string.group_hotspot), style = MaterialTheme.typography.headlineSmall) },
            navigationIcon = {
                SoftIconButton(
                    onClick = onBack,
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.close),
                )
            },
        )
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.socks_bind_all), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = stringResource(R.string.socks_bind_all_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.socksBindAll,
                    onCheckedChange = { on ->
                        ConnectionManager.settings.update { s -> s.copy(socksBindAll = on) }
                    },
                )
            }

            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.hotspot_ip),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = if (settings.socksBindAll) {
                            (address ?: stringResource(R.string.hotspot_no_address)) + ":" + port
                        } else {
                            stringResource(R.string.hotspot_need_bind)
                        },
                        style = com.aethergui.app.ui.theme.AetherTextStyles.numeralSmall,
                    )
                    if (settings.socksBindAll && address != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TextButton(onClick = {
                                clipboard.setText(
                                    androidx.compose.ui.text.AnnotatedString("$address:$port"),
                                )
                            }) { Text(stringResource(R.string.hotspot_copy)) }
                            TextButton(onClick = { showQr = true }) { Text(stringResource(R.string.hotspot_qr)) }
                        }
                    }
                }
            }

            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.hotspot_warning),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(16.dp),
                )
            }

            SectionEyebrow(stringResource(R.string.hotspot_title))
            InstructionRow(stringResource(R.string.hotspot_instructions_android, port))
            InstructionRow(stringResource(R.string.hotspot_instructions_ios))
            InstructionRow(stringResource(R.string.hotspot_instructions_pc))
        }
    }

    if (showQr && address != null) {
        AlertDialog(
            onDismissRequest = { showQr = false },
            title = { Text(stringResource(R.string.hotspot_qr)) },
            text = {
                val bitmap = remember(address, port) { Qr.bitmap("socks5://$address:$port") }
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "$address:$port",
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showQr = false }) { Text(stringResource(R.string.close)) }
            },
        )
    }
}

@Composable
private fun InstructionRow(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    )
}

/** First site-local IPv4 address of a Wi-Fi/hotspot interface. */
private fun localProxyAddress(): String? {
    return runCatching {
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
        for (iface in interfaces.asSequence()) {
            val name = iface.name ?: continue
            if (name.startsWith("lo") || name.startsWith("rmnet") || name.startsWith("tun")) continue
            for (addr in iface.inetAddresses.asSequence()) {
                if (!addr.isLoopbackAddress && addr is java.net.Inet4Address) {
                    return addr.hostAddress
                }
            }
        }
        null
    }.getOrNull()
}

// ---------------------------------------------------------------------------------------
// Argument editor
// ---------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ArgsEditorScreen(onBack: () -> Unit) {
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf(settings.argsExtra) }
    val parsed = remember(text) { com.aethergui.app.core.AetherArgs.splitQuoted(text) }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.args_editor), style = MaterialTheme.typography.headlineSmall) },
            navigationIcon = {
                SoftIconButton(
                    onClick = onBack,
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.close),
                )
            },
        )
        Column(Modifier.padding(16.dp)) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.profile_extra_args)) },
                supportingText = { Text(stringResource(R.string.args_editor_hint)) },
                minLines = 5,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = "${parsed.size} flags",
                style = com.aethergui.app.ui.theme.AetherTextStyles.ltrDataSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                text = "aether " + parsed.joinToString(" "),
                style = com.aethergui.app.ui.theme.AetherTextStyles.ltrDataSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            TextButton(
                onClick = {
                    ConnectionManager.settings.update { s -> s.copy(argsExtra = text.trim()) }
                    onBack()
                },
                modifier = Modifier.padding(top = 8.dp),
            ) {
                Text(stringResource(R.string.save))
            }
        }
    }
}
