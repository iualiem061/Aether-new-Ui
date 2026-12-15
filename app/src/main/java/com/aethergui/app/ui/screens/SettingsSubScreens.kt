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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import com.aethergui.app.core.SplitMode
import com.aethergui.app.core.TrafficMode
import com.aethergui.app.ui.components.SectionEyebrow
import com.aethergui.app.ui.motion.SoftIconButton
import com.aethergui.app.util.Qr
import java.net.NetworkInterface

// ---------------------------------------------------------------------------------------
// Split tunneling
// ---------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SplitTunnelScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    var search by rememberSaveable { mutableStateOf("") }
    val apps = remember { loadInstalledApps(context) }
    val filtered = apps.filter {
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
            items(filtered.size) { index ->
                val app = filtered[index]
                val checked = app.packageName in settings.splitPackages
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 1.dp),
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(app.label, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                app.packageName,
                                style = com.aethergui.app.ui.theme.AetherTextStyles.dataSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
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

private fun loadInstalledApps(context: android.content.Context): List<com.aethergui.app.core.AppEntry> {
    val pm = context.packageManager
    val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return runCatching {
        pm.queryIntentActivities(launcherIntent, 0)
            .mapNotNull { info ->
                val app = info.activityInfo?.applicationInfo ?: return@mapNotNull null
                com.aethergui.app.core.AppEntry(
                    packageName = app.packageName,
                    label = app.loadLabel(pm).toString(),
                    uid = app.uid,
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }.getOrDefault(emptyList())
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
                style = com.aethergui.app.ui.theme.AetherTextStyles.dataSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                text = "aether " + parsed.joinToString(" "),
                style = com.aethergui.app.ui.theme.AetherTextStyles.dataSmall,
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
