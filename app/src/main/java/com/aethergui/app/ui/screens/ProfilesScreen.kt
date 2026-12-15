package com.aethergui.app.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu

import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.ui.motion.livelyOrbit
import com.aethergui.app.core.Method
import com.aethergui.app.core.Noize
import com.aethergui.app.core.Profile
import com.aethergui.app.core.ScanMode
import com.aethergui.app.ui.components.EmptyState
import com.aethergui.app.ui.components.MethodAvatar
import com.aethergui.app.ui.components.SectionEyebrow
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.ui.motion.SoftIconButton
import com.aethergui.app.ui.motion.SoftTextButton
import com.aethergui.app.ui.motion.SwipeToRevealRow
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.softAppear
import com.aethergui.app.ui.motion.softListItem
import com.aethergui.app.ui.motion.softPopOnChange
import com.aethergui.app.ui.motion.softPressed
import com.aethergui.app.util.Qr
import kotlinx.coroutines.launch

/**
 * Profiles tab: search, grouped list (favourites first), swipe-to-reveal
 * delete, add/edit sheet, QR import/export and file backup.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ProfilesScreen(snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = rememberHaptics()
    val clipboard = LocalClipboardManager.current
    val profiles by ConnectionManager.profiles.profiles.collectAsStateWithLifecycle()
    val activeId = ConnectionManager.settings.settings.collectAsStateWithLifecycle().value.activeProfileId
    var search by remember { mutableStateOf("") }
    var editorFor by remember { mutableStateOf<Profile?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var qrProfile by remember { mutableStateOf<Profile?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<Profile?>(null) }
    var deleteFor by remember { mutableStateOf<Profile?>(null) }

    val filtered = profiles.filter {
        search.isBlank() || it.name.contains(search, ignoreCase = true) ||
            it.methodLabel.contains(search, ignoreCase = true)
    }
    val favourites = filtered.filter { it.favorite }
    val others = filtered.filterNot { it.favorite }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (text != null) {
                val ok = (ConnectionManager.profiles.importJson(text) != null) ||
                    (ConnectionManager.profiles.importBackup(text) > 0)
                scope.launch {
                    snackbar.showSnackbar(
                        if (ok) context.getString(R.string.import_done)
                        else context.getString(R.string.qr_invalid),
                    )
                }
            } else {
                scope.launch { snackbar.showSnackbar(context.getString(R.string.error_file_read)) }
            }
        }
    }
    val fileSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use {
                    it.write(ConnectionManager.profiles.exportAll())
                }
            }
            scope.launch { snackbar.showSnackbar(context.getString(R.string.backup_done)) }
        }
    }

    fun importPayload(text: String?) {
        if (text.isNullOrBlank()) return
        val added = ConnectionManager.profiles.importJson(text)
        scope.launch {
            snackbar.showSnackbar(
                if (added != null) context.getString(R.string.import_done)
                else context.getString(R.string.qr_invalid),
            )
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopAppBar(
                title = { Text(stringResource(R.string.profiles_title), style = MaterialTheme.typography.headlineSmall) },
                actions = {
                    SoftIconButton(
                        onClick = { scanning = true },
                        icon = Icons.Filled.QrCodeScanner,
                        contentDescription = stringResource(R.string.qr_import),
                    )
                    SoftIconButton(
                        onClick = { importPayload(clipboard.getText()?.toString()) },
                        icon = Icons.Filled.ContentCopy,
                        contentDescription = stringResource(R.string.clipboard_import),
                    )
                    SoftIconButton(
                        onClick = { filePicker.launch(arrayOf("application/json", "text/*", "application/octet-stream")) },
                        icon = Icons.Filled.FileOpen,
                        contentDescription = stringResource(R.string.file_import),
                    )
                    SoftIconButton(
                        onClick = { fileSaver.launch("aethergui-profiles.json") },
                        icon = Icons.Filled.Save,
                        contentDescription = stringResource(R.string.file_export),
                    )
                },
            )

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

            if (profiles.isEmpty()) {
                EmptyState(
                    title = stringResource(R.string.empty_profiles_title),
                    body = stringResource(R.string.empty_profiles_body),
                    modifier = Modifier.weight(1f),
                    action = {
                        Button(onClick = { editorFor = null; showEditor = true }) {
                            Text(stringResource(R.string.add_profile))
                        }
                    },
                )
            } else {
                LazyColumn(
                    Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (favourites.isNotEmpty()) {
                        item(key = "fav-header") { SectionEyebrow(stringResource(R.string.favorites_header), Modifier.padding(top = 16.dp)) }
                        items(favourites.size, key = { "fav" + favourites[it].id }) { i ->
                            Box(Modifier.softListItem(i)) {
                                ProfileRow(
                                    profile = favourites[i],
                                    active = favourites[i].id == activeId,
                                    menuOpen = menuFor?.id == favourites[i].id,
                                    onMenuToggle = { menuFor = if (menuFor?.id == favourites[i].id) null else favourites[i] },
                                    onMenuDismiss = { menuFor = null },
                                    onActivate = { haptic(ExpressiveHaptic.Confirm); ConnectionManager.setActiveProfile(favourites[i].id) },
                                    onEdit = { editorFor = favourites[i]; showEditor = true },
                                    onQr = { qrProfile = favourites[i] },
                                    onCopy = {
                                        clipboard.setText(
                                            androidx.compose.ui.text.AnnotatedString(
                                                com.aethergui.app.core.ProfileStore.encodePayload(favourites[i]),
                                            ),
                                        )
                                        scope.launch { snackbar.showSnackbar(context.getString(R.string.copy_config_done)) }
                                    },
                                    onToggleFavorite = { ConnectionManager.profiles.toggleFavorite(favourites[i].id) },
                                    onDelete = { deleteFor = favourites[i] },
                                )
                            }
                        }
                    }
                    if (others.isNotEmpty()) {
                        item(key = "all-header") {
                            SectionEyebrow(
                                stringResource(R.string.tab_profiles).uppercase(),
                                Modifier.padding(top = if (favourites.isEmpty()) 16.dp else 24.dp),
                            )
                        }
                        items(others.size, key = { "all" + others[it].id }) { i ->
                            Box(Modifier.softListItem(i + (if (favourites.isEmpty()) 0 else 3))) {
                                ProfileRow(
                                    profile = others[i],
                                    active = others[i].id == activeId,
                                    menuOpen = menuFor?.id == others[i].id,
                                    onMenuToggle = { menuFor = if (menuFor?.id == others[i].id) null else others[i] },
                                    onMenuDismiss = { menuFor = null },
                                    onActivate = { haptic(ExpressiveHaptic.Confirm); ConnectionManager.setActiveProfile(others[i].id) },
                                    onEdit = { editorFor = others[i]; showEditor = true },
                                    onQr = { qrProfile = others[i] },
                                    onCopy = {
                                        clipboard.setText(
                                            androidx.compose.ui.text.AnnotatedString(
                                                com.aethergui.app.core.ProfileStore.encodePayload(others[i]),
                                            ),
                                        )
                                        scope.launch { snackbar.showSnackbar(context.getString(R.string.copy_config_done)) }
                                    },
                                    onToggleFavorite = { ConnectionManager.profiles.toggleFavorite(others[i].id) },
                                    onDelete = { deleteFor = others[i] },
                                )
                            }
                        }
                    }
                    item { Spacer(Modifier.height(96.dp)) }
                }
            }
        }

        val fabInteraction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        ExtendedFloatingActionButton(
            onClick = { editorFor = null; showEditor = true },
            interactionSource = fabInteraction,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(24.dp)
                .softPressed(fabInteraction, pressedScale = 0.95f),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.add_profile))
        }

        if (scanning) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                QrScanScreen(
                    onResult = { text ->
                        scanning = false
                        importPayload(text)
                    },
                    onDismiss = { scanning = false },
                )
            }
        }
    }

    if (showEditor) {
        ProfileEditorSheet(
            initial = editorFor,
            onDismiss = { showEditor = false },
            onSave = { profile ->
                ConnectionManager.profiles.upsert(profile)
                // A saved profile must become the active one, otherwise Connect
                // keeps using the previous profile and a hand-made profile
                // silently never runs - the "manual config won't connect" bug.
                ConnectionManager.setActiveProfile(profile.id)
                showEditor = false
            },
        )
    }

    qrProfile?.let { profile ->
        QrDialog(
            text = com.aethergui.app.core.ProfileStore.encodePayload(profile),
            title = profile.name,
            onDismiss = { qrProfile = null },
        )
    }

    deleteFor?.let { profile ->
        AlertDialog(
            onDismissRequest = { deleteFor = null },
            title = { Text(stringResource(R.string.delete_profile)) },
            text = { Text(stringResource(R.string.delete_confirm, profile.name)) },
            confirmButton = {
                SoftTextButton(onClick = {
                    ConnectionManager.profiles.delete(profile.id)
                    if (ConnectionManager.settings.settings.value.activeProfileId == profile.id) {
                        ConnectionManager.setActiveProfile(null)
                    }
                    deleteFor = null
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                SoftTextButton(onClick = { deleteFor = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun ProfileRow(
    profile: Profile,
    active: Boolean,
    menuOpen: Boolean,
    onMenuToggle: () -> Unit,
    onMenuDismiss: () -> Unit,
    onActivate: () -> Unit,
    onEdit: () -> Unit,
    onQr: () -> Unit,
    onCopy: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: () -> Unit,
) {
    // v1.0.15: the active profile's globe spins while the handshake runs.
    val tunnelState by ConnectionManager.state.collectAsStateWithLifecycle()
    val negotiating = active && tunnelState == ConnectionState.CONNECTING
    SwipeToRevealRow(
        onDelete = onDelete,
        action = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = stringResource(R.string.delete),
                    tint = MaterialTheme.colorScheme.onError,
                )
            }
        },
    ) {
        Surface(
            shape = MaterialTheme.shapes.largeIncreased,
            color = if (active) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
            onClick = onActivate,
        ) {
            Row(
                Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // v1.0.16: a satellite circles the negotiating avatar instead
                // of spinning the whole globe - the face stays readable and the
                // motion reads as "reaching the network", not a loading wheel.
                Box(Modifier.livelyOrbit(negotiating)) {
                    MethodAvatar(profile.method, 44.dp, active = active)
                }
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(profile.name, style = MaterialTheme.typography.titleMediumEmphasized)
                        if (active) {
                            Text(
                                text = stringResource(R.string.active_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Text(
                        text = profile.methodLabel + " · " +
                            profile.peer.ifBlank { stringResource(R.string.profile_scan_mode) + ": " + profile.scanMode.name.lowercase() },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box {
                    IconButton(onClick = onMenuToggle) {
                        Icon(Icons.Filled.MoreVert, contentDescription = null)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = onMenuDismiss) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.edit_profile)) },
                            leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                            onClick = { onMenuDismiss(); onEdit() },
                        )
                        // v1.0.13: copy the config as an aether:// link with one
                        // standard action, the same payload the QR shows.
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.copy_config)) },
                            leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                            onClick = { onMenuDismiss(); onCopy() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.qr_export)) },
                            leadingIcon = { Icon(Icons.Filled.QrCode2, contentDescription = null) },
                            onClick = { onMenuDismiss(); onQr() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.profile_favorite)) },
                            leadingIcon = {
                                Icon(
                                    if (profile.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                    contentDescription = null,
                                    modifier = Modifier.softPopOnChange(key = profile.favorite, scale = 1.25f),
                                )
                            },
                            onClick = { onMenuDismiss(); onToggleFavorite() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                            onClick = { onMenuDismiss(); onDelete() },
                        )
                    }
                }
            }
        }
    }
}

/** QR dialog with the payload as aether://profile link, plus share. */
@Composable
fun QrDialog(text: String, title: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.qr_title)) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val bitmap = remember(text) { Qr.bitmap(text) }
                if (bitmap != null) {
                    androidx.compose.foundation.Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = title,
                        modifier = Modifier
                            .fillMaxWidth()
                            .softAppear(rise = 6.dp),
                    )
                } else {
                    Text(stringResource(R.string.error_generic))
                }
            }
        },
        confirmButton = {
            SoftTextButton(onClick = {
                val send = Intent(Intent.ACTION_SEND)
                    .putExtra(Intent.EXTRA_TEXT, text)
                    .setType("text/plain")
                context.startActivity(Intent.createChooser(send, null))
            }) {
                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.width(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.share))
            }
        },
        dismissButton = {
            SoftTextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
    )
}
