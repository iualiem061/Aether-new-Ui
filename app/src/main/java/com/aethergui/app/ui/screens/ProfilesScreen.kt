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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import com.aethergui.app.core.Profile
import com.aethergui.app.core.ProfileSort
import com.aethergui.app.core.xrayFamily
import com.aethergui.app.ui.components.EmptyState
import com.aethergui.app.ui.components.FloatingTitleBar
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
 * Profiles tab, v1.0.19: search that finally says what it searches (the old
 * placeholder said "search installed apps" - split-tunneling's label - and
 * nobody could tell what the box was for), a sort pick, optional two-column
 * grid, an optional second confirmation before deleting, and a one-tap
 * duplicate action. QR import/export and file backup stay as they were.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ProfilesScreen(snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = rememberHaptics()
    val clipboard = LocalClipboardManager.current
    val profiles by ConnectionManager.profiles.profiles.collectAsStateWithLifecycle()
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    val activeId = settings.activeProfileId
    var search by remember { mutableStateOf("") }
    var editorFor by remember { mutableStateOf<Profile?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var qrProfile by remember { mutableStateOf<Profile?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<Profile?>(null) }
    var deleteFor by remember { mutableStateOf<Profile?>(null) }
    var sortMenu by remember { mutableStateOf(false) }

    val filtered = profiles.filter {
        search.isBlank() || it.name.contains(search, ignoreCase = true) ||
            it.methodLabel.contains(search, ignoreCase = true)
    }
    // v1.0.19: the sort pick from the toolbar - newest first (default) or
    // plain alphabetical. Favourites keep their own group above the rest.
    val comparator = when (settings.profileSort) {
        ProfileSort.NEWEST -> compareByDescending<Profile> { it.createdAt }
        ProfileSort.NAME -> compareBy<Profile> { it.name.lowercase() }
    }
    val favourites = filtered.filter { it.favorite }.sortedWith(comparator)
    val others = filtered.filterNot { it.favorite }.sortedWith(comparator)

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
        // v1.0.20, injected from PattNG: vless:// / trojan:// / vmess:// share
        // links land as ready-to-connect configs; a line can carry SEVERAL
        // links (subscriptions pasted as text) - import them all.
        val links = text.split('\n')
            .map { it.trim() }
            .filter { com.aethergui.app.core.XrayConfig.isXrayLink(it) }
        if (links.isNotEmpty()) {
            val profiles = links.mapNotNull { com.aethergui.app.core.XrayConfig.parseLink(it) }
            if (profiles.isNotEmpty()) {
                profiles.forEach { ConnectionManager.profiles.upsert(it) }
                scope.launch {
                    snackbar.showSnackbar(
                        context.getString(
                            R.string.import_links_done,
                            profiles.size,
                        ),
                    )
                }
                return
            }
        }
        val added = ConnectionManager.profiles.importJson(text)
        scope.launch {
            snackbar.showSnackbar(
                if (added != null) context.getString(R.string.import_done)
                else context.getString(R.string.qr_invalid),
            )
        }
    }

    /** v1.0.19: the delete path; the second confirmation is optional. */
    fun performDelete(profile: Profile) {
        ConnectionManager.profiles.delete(profile.id)
        if (ConnectionManager.settings.settings.value.activeProfileId == profile.id) {
            ConnectionManager.setActiveProfile(null)
        }
        haptic(ExpressiveHaptic.Confirm)
        scope.launch { snackbar.showSnackbar(context.getString(R.string.profile_deleted_snackbar)) }
    }

    fun requestDelete(profile: Profile) {
        if (settings.confirmDelete) {
            deleteFor = profile
        } else {
            performDelete(profile)
        }
    }

    /** v1.0.19: a one-tap working copy with a fresh identity, off by default
     *  a favourite - same protocol, same endpoint, its own registration. */
    fun duplicate(profile: Profile) {
        ConnectionManager.profiles.add(
            profile.copy(id = "", favorite = false, createdAt = System.currentTimeMillis()),
        )
        haptic(ExpressiveHaptic.Confirm)
        scope.launch { snackbar.showSnackbar(context.getString(R.string.profile_duplicated)) }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // v1.0.19: the round floating title bar - the same slab language
            // as the bottom bar, carrying the page's actions at its end.
            FloatingTitleBar(
                title = stringResource(R.string.profiles_title),
                actions = {
                    Row {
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
                    }
                },
            )

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // v1.0.19: the search box finally says what it searches - the
                // old placeholder borrowed split-tunneling's "search installed
                // apps" line and made a useful feature look pointless.
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    placeholder = { Text(stringResource(R.string.profiles_search)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    modifier = Modifier.weight(1f),
                )
                Box {
                    SoftIconButton(
                        onClick = { sortMenu = true },
                        icon = Icons.Filled.Sort,
                        contentDescription = stringResource(R.string.profile_sort_cd),
                        modifier = Modifier.softPopOnChange(key = settings.profileSort),
                    )
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.profile_sort_newest)) },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.Schedule,
                                    contentDescription = null,
                                    tint = if (settings.profileSort == ProfileSort.NEWEST) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            },
                            onClick = {
                                sortMenu = false
                                haptic(ExpressiveHaptic.Tap)
                                ConnectionManager.settings.update { it.copy(profileSort = ProfileSort.NEWEST) }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.profile_sort_name)) },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.SortByAlpha,
                                    contentDescription = null,
                                    tint = if (settings.profileSort == ProfileSort.NAME) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            },
                            onClick = {
                                sortMenu = false
                                haptic(ExpressiveHaptic.Tap)
                                ConnectionManager.settings.update { it.copy(profileSort = ProfileSort.NAME) }
                            },
                        )
                    }
                }
            }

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
            } else if (settings.twoColumnProfiles) {
                // v1.0.19: the two-column grid - more configs per screen on
                // request, with the same grouped headers as the list.
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (favourites.isNotEmpty()) {
                        item(key = "fav-header", span = { GridItemSpan(2) }) {
                            SectionEyebrow(stringResource(R.string.favorites_header), Modifier.padding(top = 16.dp))
                        }
                        items(favourites, key = { "fav" + it.id }) { profile ->
                            Box(Modifier.softListItem(favourites.indexOf(profile))) {
                                ProfileGridCell(
                                    profile = profile,
                                    active = profile.id == activeId,
                                    menuOpen = menuFor?.id == profile.id,
                                    onMenuToggle = { menuFor = if (menuFor?.id == profile.id) null else profile },
                                    onMenuDismiss = { menuFor = null },
                                    onActivate = {
                                        haptic(ExpressiveHaptic.Confirm)
                                        ConnectionManager.setActiveProfile(profile.id)
                                    },
                                    onEdit = { editorFor = profile; showEditor = true },
                                    onDuplicate = { duplicate(profile) },
                                    onQr = { qrProfile = profile },
                                    onCopy = {
                                        clipboard.setText(
                                            androidx.compose.ui.text.AnnotatedString(
                                                com.aethergui.app.core.ProfileStore.encodePayload(profile),
                                            ),
                                        )
                                        scope.launch { snackbar.showSnackbar(context.getString(R.string.copy_config_done)) }
                                    },
                                    onToggleFavorite = { ConnectionManager.profiles.toggleFavorite(profile.id) },
                                    onDelete = { requestDelete(profile) },
                                )
                            }
                        }
                    }
                    item(key = "all-header", span = { GridItemSpan(2) }) {
                        SectionEyebrow(
                            stringResource(R.string.tab_profiles).uppercase(),
                            Modifier.padding(top = if (favourites.isEmpty()) 16.dp else 24.dp),
                        )
                    }
                    items(others, key = { "all" + it.id }) { profile ->
                        Box(Modifier.softListItem(others.indexOf(profile) + (if (favourites.isEmpty()) 0 else 3))) {
                            ProfileGridCell(
                                profile = profile,
                                active = profile.id == activeId,
                                menuOpen = menuFor?.id == profile.id,
                                onMenuToggle = { menuFor = if (menuFor?.id == profile.id) null else profile },
                                onMenuDismiss = { menuFor = null },
                                onActivate = {
                                    haptic(ExpressiveHaptic.Confirm)
                                    ConnectionManager.setActiveProfile(profile.id)
                                },
                                onEdit = { editorFor = profile; showEditor = true },
                                onDuplicate = { duplicate(profile) },
                                onQr = { qrProfile = profile },
                                onCopy = {
                                    clipboard.setText(
                                        androidx.compose.ui.text.AnnotatedString(
                                            com.aethergui.app.core.ProfileStore.encodePayload(profile),
                                        ),
                                    )
                                    scope.launch { snackbar.showSnackbar(context.getString(R.string.copy_config_done)) }
                                },
                                onToggleFavorite = { ConnectionManager.profiles.toggleFavorite(profile.id) },
                                onDelete = { requestDelete(profile) },
                            )
                        }
                    }
                    item(key = "grid-tail", span = { GridItemSpan(2) }) { Spacer(Modifier.height(96.dp)) }
                }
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
                                    onDuplicate = { duplicate(favourites[i]) },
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
                                    onDelete = { requestDelete(favourites[i]) },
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
                                    onDuplicate = { duplicate(others[i]) },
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
                                    onDelete = { requestDelete(others[i]) },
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
            // v1.0.20: Xray profiles share as REAL links (PattNG-compatible,
            // importable anywhere); the aether family keeps its own payload.
            text = if (profile.method.xrayFamily) {
                com.aethergui.app.core.XrayConfig.shareLink(profile)
                    .ifBlank { com.aethergui.app.core.ProfileStore.encodePayload(profile) }
            } else {
                com.aethergui.app.core.ProfileStore.encodePayload(profile)
            },
            title = profile.name,
            onDismiss = { qrProfile = null },
        )
    }

    // v1.0.19: the confirmation dialog only appears when its switch is on;
    // with the switch off the delete is immediate and the snackbar confirms.
    deleteFor?.let { profile ->
        AlertDialog(
            onDismissRequest = { deleteFor = null },
            title = { Text(stringResource(R.string.delete_profile)) },
            text = { Text(stringResource(R.string.delete_confirm, profile.name)) },
            confirmButton = {
                SoftTextButton(onClick = {
                    performDelete(profile)
                    deleteFor = null
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                SoftTextButton(onClick = { deleteFor = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

/** The shared action menu of a config row: edit, duplicate, copy, QR, favourite, delete. */
@Composable
private fun ProfileMenuItems(
    profile: Profile,
    onMenuDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onCopy: () -> Unit,
    onQr: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(stringResource(R.string.edit_profile)) },
        leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
        onClick = { onMenuDismiss(); onEdit() },
    )
    // v1.0.19: one tap makes a working copy with its own identity - the
    // "same protocol, different location" workflow no longer needs a full
    // manual re-entry.
    DropdownMenuItem(
        text = { Text(stringResource(R.string.profile_duplicate)) },
        leadingIcon = { Icon(Icons.Filled.FileCopy, contentDescription = null) },
        onClick = { onMenuDismiss(); onDuplicate() },
    )
    // v1.0.13: copy the config as an aether:// link with one standard
    // action, the same payload the QR shows.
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

/** One config row: swipe-to-reveal delete, tap to activate, menu for the rest. */
@Composable
private fun ProfileRow(
    profile: Profile,
    active: Boolean,
    menuOpen: Boolean,
    onMenuToggle: () -> Unit,
    onMenuDismiss: () -> Unit,
    onActivate: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onQr: () -> Unit,
    onCopy: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: () -> Unit,
) {
    // v1.0.15: the active profile's globe spins while the handshake runs.
    val tunnelState by ConnectionManager.state.collectAsStateWithLifecycle()
    val negotiating = active && tunnelState == ConnectionState.CONNECTING
    // v1.0.20: Xray servers get a real TCP reachability verdict - the probe
    // is memoised in the availability store, so the badge is there the moment
    // the list opens if this server was checked before.
    val tcpVerdicts by com.aethergui.app.core.Availability.tcp.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(profile.id, profile.xrayAddress, profile.xrayPort) {
        if (profile.method.xrayFamily && profile.xrayPort > 0 && profile.xrayAddress.isNotBlank()) {
            com.aethergui.app.core.Availability.probeTcp(profile.xrayAddress, profile.xrayPort)
        }
    }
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
                    // v1.0.20: the "does this protocol really reach the outside"
                    // badge - measured, not promised.
                    if (profile.method.xrayFamily && profile.xrayPort > 0 && profile.xrayAddress.isNotBlank()) {
                        val t = tcpVerdicts["${profile.xrayAddress}:${profile.xrayPort}"]
                        val (verdictText, verdictColor) = when {
                            t == null -> stringResource(R.string.reach_unknown) to MaterialTheme.colorScheme.onSurfaceVariant
                            t.ok -> stringResource(R.string.reach_ok) to MaterialTheme.colorScheme.primary
                            else -> stringResource(R.string.reach_fail) to MaterialTheme.colorScheme.error
                        }
                        Text(
                            text = verdictText,
                            style = MaterialTheme.typography.labelSmall,
                            color = verdictColor,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
                Box {
                    IconButton(onClick = onMenuToggle) {
                        Icon(Icons.Filled.MoreVert, contentDescription = null)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = onMenuDismiss) {
                        ProfileMenuItems(
                            profile = profile,
                            onMenuDismiss = onMenuDismiss,
                            onEdit = onEdit,
                            onDuplicate = onDuplicate,
                            onCopy = onCopy,
                            onQr = onQr,
                            onToggleFavorite = onToggleFavorite,
                            onDelete = onDelete,
                        )
                    }
                }
            }
        }
    }
}

/**
 * One config tile for the two-column grid, v1.0.19: a compact stack (avatar
 * and menu on the top line, name and method under it) that keeps every
 * action of the full row - swipe-delete is the one thing a grid cell cannot
 * offer, so delete stays in the menu there.
 */
@Composable
private fun ProfileGridCell(
    profile: Profile,
    active: Boolean,
    menuOpen: Boolean,
    onMenuToggle: () -> Unit,
    onMenuDismiss: () -> Unit,
    onActivate: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onQr: () -> Unit,
    onCopy: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: () -> Unit,
) {
    val tunnelState by ConnectionManager.state.collectAsStateWithLifecycle()
    val negotiating = active && tunnelState == ConnectionState.CONNECTING
    val interaction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Surface(
        shape = MaterialTheme.shapes.largeIncreased,
        color = if (active) MaterialTheme.colorScheme.secondaryContainer
        else MaterialTheme.colorScheme.surfaceContainerLow,
        interactionSource = interaction,
        modifier = Modifier
            .fillMaxWidth()
            .softPressed(interaction, pressedScale = 0.96f),
        onClick = onActivate,
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.livelyOrbit(negotiating)) {
                    MethodAvatar(profile.method, 38.dp, active = active)
                }
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(onClick = onMenuToggle) {
                        Icon(Icons.Filled.MoreVert, contentDescription = null, modifier = Modifier.size(20.dp))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = onMenuDismiss) {
                        ProfileMenuItems(
                            profile = profile,
                            onMenuDismiss = onMenuDismiss,
                            onEdit = onEdit,
                            onDuplicate = onDuplicate,
                            onCopy = onCopy,
                            onQr = onQr,
                            onToggleFavorite = onToggleFavorite,
                            onDelete = onDelete,
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = profile.name,
                style = MaterialTheme.typography.titleSmallEmphasized,
                maxLines = 1,
                modifier = Modifier.padding(start = 2.dp),
            )
            Text(
                text = profile.methodLabel + " · " +
                    profile.peer.ifBlank { stringResource(R.string.profile_scan_mode) },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(start = 2.dp),
            )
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
