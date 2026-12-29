package com.aethergui.app.ui.screens

import android.content.Intent
import com.aethergui.app.ui.motion.motionSpec
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.components.AetherAlertDialog
import com.aethergui.app.core.ConfigHealthStore
import com.aethergui.app.ui.components.ConfigHealthScoreCard
import com.aethergui.app.ui.components.PremiumDropdownMenu
import com.aethergui.app.ui.components.PremiumMenuItem
import com.aethergui.app.ui.components.labelRes
import com.aethergui.app.ui.motion.accordionEnter
import com.aethergui.app.ui.motion.accordionExit
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.R
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.Method
import com.aethergui.app.core.ScanMode
import com.aethergui.app.core.ProfileTester
import com.aethergui.app.core.XrayConfig
import com.aethergui.app.core.Subscriptions
import com.aethergui.app.ui.motion.livelyOrbit
import com.aethergui.app.core.Profile
import com.aethergui.app.core.ProfileSort
import com.aethergui.app.core.chainLabel
import com.aethergui.app.core.xrayFamily
import com.aethergui.app.ui.theme.AetherTextStyles
import com.aethergui.app.ui.components.EmptyState
import com.aethergui.app.ui.components.FloatingTitleBar
import com.aethergui.app.ui.components.MethodAvatar
import com.aethergui.app.ui.components.SectionEyebrow
import com.aethergui.app.ui.components.premiumEdge
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.ui.motion.SoftIconButton
import com.aethergui.app.ui.motion.SoftTextButton
import com.aethergui.app.ui.motion.SwipeToRevealRow
import com.aethergui.app.ui.motion.livelyBounceIn
import com.aethergui.app.ui.motion.livelyFabAura
import com.aethergui.app.ui.motion.livelySheen
import com.aethergui.app.ui.motion.livelyShimmer
import com.aethergui.app.ui.motion.predictiveBack
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.rememberPredictiveBackProgress
import com.aethergui.app.ui.motion.softAppear
import com.aethergui.app.ui.motion.softListItem
import com.aethergui.app.ui.motion.softPopOnChange
import com.aethergui.app.ui.motion.softPressed
import com.aethergui.app.util.Qr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    val reducedMotion = rememberReducedMotion()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = rememberHaptics()
    val clipboard = LocalClipboardManager.current
    val profiles by ConnectionManager.profiles.profiles.collectAsStateWithLifecycle()
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    val activeId = settings.activeProfileId
    var search by rememberSaveable { mutableStateOf("") }
    var editorFor by remember { mutableStateOf<Profile?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var qrProfile by remember { mutableStateOf<Profile?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<Profile?>(null) }
    var deleteFor by remember { mutableStateOf<Profile?>(null) }
    var sortMenu by remember { mutableStateOf(false) }
    // v1.0.21, Feature A: the subscription import card's state.
    var subUrl by remember { mutableStateOf("") }
    var showRepoDialog by remember { mutableStateOf(false) }
    var subBusy by remember { mutableStateOf(false) }
    var subBusyUrl by remember { mutableStateOf<String?>(null) }
    var subMenuFor by remember { mutableStateOf<String?>(null) }
    // v1.0.24: the import and batch cards fold away by default, so the
    // configs list owns the screen until they are needed.
    var subCardOpen by rememberSaveable { mutableStateOf(profiles.isEmpty()) }
    var batchCardOpen by rememberSaveable { mutableStateOf(false) }
    // v1.0.21, Feature C: the tester's verdicts and progress.
    val healthMap by ProfileTester.health.collectAsStateWithLifecycle()
    val testProgress by ProfileTester.progress.collectAsStateWithLifecycle()
    val tunnelState by ConnectionManager.state.collectAsStateWithLifecycle()
    // FAB shrink-on-scroll: expanded at the top, icon-only once the list
    // is moving, so it never covers config rows while browsing.
    val listState = rememberLazyListState()
    val fabExpanded = listState.firstVisibleItemIndex == 0 &&
        listState.firstVisibleItemScrollOffset < 24

    fun norm(v: String) = v.trim().lowercase()
        .replace('ي', 'ی').replace('ك', 'ک').replace("\u200c", " ")
    val filtered = remember(profiles, search) {
        val q = norm(search)
        profiles.filter {
            q.isBlank() || norm(it.name).contains(q) || norm(it.methodLabel).contains(q) ||
                norm(it.peer).contains(q) || norm(it.sni).contains(q)
        }
    }
    // v1.0.21: the LATENCY order - the batch test's verdicts, unknowns last.
    val comparator = when (settings.profileSort) {
        ProfileSort.NEWEST -> compareByDescending<Profile> { it.createdAt }
        ProfileSort.NAME -> compareBy<Profile> { it.name.lowercase() }
        ProfileSort.LATENCY -> compareBy<Profile> {
            healthMap[it.id]?.latencyMs ?: Long.MAX_VALUE
        }
    }
    val favourites = remember(filtered, settings.profileSort, healthMap) { filtered.filter { it.favorite }.sortedWith(comparator) }
    // v1.0.21, Feature A: the list splits by source once subscriptions exist.
    val subs = remember(filtered, settings.profileSort, healthMap) { filtered.filter { it.subscriptionId.isNotEmpty() && !it.favorite }.sortedWith(comparator) }
    val others = remember(filtered, settings.profileSort, healthMap) { filtered.filter { it.favorite.not() && it.subscriptionId.isEmpty() }.sortedWith(comparator) }
    val subscriptions by ConnectionManager.subscriptions.subscriptions.collectAsStateWithLifecycle()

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
                        else context.getString(R.string.sub_import_invalid),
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

    /** v1.0.19: the delete path; the second confirmation is optional. */
    fun performDelete(profile: Profile) {
        ConnectionManager.profiles.delete(profile.id)
        ProfileTester.forget(profile.id)
        if (ConnectionManager.settings.settings.value.activeProfileId == profile.id) {
            ConnectionManager.setActiveProfile(null)
        }
        haptic(ExpressiveHaptic.Confirm)
        scope.launch { snackbar.showSnackbar(context.getString(R.string.profile_deleted_snackbar)) }
    }

    /**
     * v1.0.21, Feature A: the subscription import. The URL is fetched OUTSIDE
     * the tunnel (plain HttpURLConnection), every healthy link lands as a
     * profile of that subscription, and the snackbar reports exactly what
     * happened - added, updated, removed. Nothing is left half-applied.
     */
    /**
     * v1.0.22: the new General option - sweep the fresh configs with the TCP
     * tester right after they land (the batch owns its own scope, so a tab
     * switch mid-run can never wedge the button).
     */
    fun maybeAutoTest() {
        if (!settings.autoTestOnImport) return
        val fresh = ConnectionManager.profiles.profiles.value
        if (fresh.isEmpty()) return
        ProfileTester.testAll(
            scope,
            fresh,
            settings.activeProfileId,
            ConnectionManager.latencyMs.value,
        )
    }

    /** The refresh itself; true when the source landed cleanly. */
    suspend fun refreshOne(
        sub: Subscriptions.Subscription,
        quiet: Boolean = false,
    ): Boolean {
        var landed = false
        run {
            // Fetch + parse + apply on IO: a free source is up to ~5,000
            // links / 1.7 MB, and parsing that on the main thread froze
            // the screen (and the spinner) for the whole import.
            val outcome = runCatching {
                withContext(Dispatchers.IO) {
                    var body = ""
                    var lastError: Exception? = null
                    for (cand in Subscriptions.candidateSubscriptionUrls(sub.url)) {
                        try {
                            val b = Subscriptions.fetchBody(context.applicationContext, cand)
                            if (Subscriptions.parseSubscriptionBody(b).isNotEmpty()) { body = b; break }
                            if (body.isEmpty()) body = b
                        } catch (e: Exception) { lastError = e }
                    }
                    if (body.isEmpty() && lastError != null) throw lastError
                    Subscriptions.applySubscriptionBody(ConnectionManager.profiles, sub.id, body)
                }
            }
            outcome.fold(
                onSuccess = { res ->
                    if (res.error != null) {
                        if (!quiet) {
                            snackbar.showSnackbar(
                                context.getString(R.string.sub_import_invalid_detail, res.failedLines),
                            )
                        }
                    } else {
                        landed = true
                        ConnectionManager.subscriptions.markRefreshed(sub.id)
                        if (!quiet) {
                            haptic(ExpressiveHaptic.Confirm)
                            snackbar.showSnackbar(
                                context.getString(R.string.sub_import_done, res.added, res.updated, res.removed),
                            )
                            maybeAutoTest()
                        }
                    }
                },
                onFailure = { e ->
                    // The reason, not a bare "failed": route + error per
                    // attempt (tunnel/direct), so a blocked domain, a dead
                    // tunnel and an HTTP 503 no longer look identical.
                    if (!quiet) {
                        snackbar.showSnackbar(
                            context.getString(
                                R.string.sub_import_failed_detail,
                                e.message?.take(160) ?: e.javaClass.simpleName,
                            ),
                        )
                    }
                },
            )
        }
        return landed
    }

    /** Refresh one saved subscription through the same honest path. */
    fun refreshSubscription(sub: Subscriptions.Subscription) {
        if (subBusy) return
        subBusy = true
        subBusyUrl = sub.url.trim()
        scope.launch {
            refreshOne(sub)
            subBusy = false
            subBusyUrl = null
        }
    }

    /** Update every saved subscription, one after another (never in
     *  parallel: free sources are big and the radio is one). One summary
     *  snackbar at the end; per-source failures don't stop the rest. */
    fun updateAllSubscriptions() {
        if (subBusy) return
        val all = subscriptions.filter { it.url.isNotBlank() }
        if (all.isEmpty()) return
        subBusy = true
        scope.launch {
            var ok = 0
            for (sub in all) {
                subBusyUrl = sub.url.trim()
                if (refreshOne(sub, quiet = true)) ok++
            }
            subBusy = false
            subBusyUrl = null
            haptic(ExpressiveHaptic.Confirm)
            snackbar.showSnackbar(
                context.getString(R.string.sub_update_all_done, ok, all.size),
            )
            maybeAutoTest()
        }
    }

    fun importSubscription(urlRaw: String, displayName: String? = null) {
        val url = urlRaw.trim()
        if (url.isBlank() || subBusy) return
        // A URL that is already saved refreshes in place - never a duplicate
        // subscription row for the same source.
        val candidates = Subscriptions.candidateSubscriptionUrls(url)
        val existing = ConnectionManager.subscriptions.subscriptions.value
            .firstOrNull { sub -> candidates.any { normalizeSubUrl(it) == normalizeSubUrl(sub.url) } }
        if (existing != null) {
            subUrl = ""
            refreshSubscription(existing)
            return
        }
        subBusy = true
        subBusyUrl = url
        scope.launch {
            val outcome = runCatching {
                withContext(Dispatchers.IO) {
                    // Manual repository link: try raw candidates until one
                    // parses (GitHub blob -> raw, Clash/plain/base64 auto).
                    var canonical = candidates.first()
                    var body = ""
                    var lastError: Exception? = null
                    for (cand in candidates) {
                        try {
                            val b = Subscriptions.fetchBody(context.applicationContext, cand)
                            if (Subscriptions.parseSubscriptionBody(b).isNotEmpty()) { canonical = cand; body = b; break }
                            if (body.isEmpty()) body = b
                        } catch (e: Exception) { lastError = e }
                    }
                    if (body.isEmpty() && lastError != null) throw lastError
                    // v1.0.22 honesty fix: the subscription is SAVED only when its
                    // body actually parses. Until now an unusable body still left
                    // an empty subscription row behind, which read as a broken
                    // import on every later screen.
                    if (Subscriptions.parseSubscriptionBody(body).isEmpty()) {
                        Subscriptions.RefreshResult(
                            0, 0, 0, Subscriptions.countFailedLines(body), error = "no-valid-links",
                        )
                    } else {
                        val name = displayName?.trim()?.takeIf { it.isNotEmpty() }
                            ?: runCatching { java.net.URI(canonical).path.trim('/').split('/').take(2).joinToString("/").ifBlank { java.net.URI(canonical).host ?: "" } }.getOrDefault("")
                                .ifBlank { "Subscription" }
                        val sub = ConnectionManager.subscriptions.add(name = name, url = canonical)
                        val res = Subscriptions.applySubscriptionBody(
                            ConnectionManager.profiles, sub.id, body,
                        )
                        ConnectionManager.subscriptions.markRefreshed(sub.id)
                        res
                    }
                }
            }
            subBusy = false
            subBusyUrl = null
            subUrl = ""
            outcome.fold(
                onSuccess = { res ->
                    if (res.error != null) {
                        snackbar.showSnackbar(
                            context.getString(R.string.sub_import_invalid_detail, res.failedLines),
                        )
                    } else {
                        haptic(ExpressiveHaptic.Confirm)
                        snackbar.showSnackbar(
                            context.getString(R.string.sub_import_done, res.added, res.updated, res.removed),
                        )
                        // v1.0.22: the auto-test option - the fresh batch is
                        // TCP-swept immediately, badges ready on the rows.
                        maybeAutoTest()
                    }
                },
                onFailure = { e ->
                    // The reason, not a bare "failed": route + error per
                    // attempt (tunnel/direct), so a blocked domain, a dead
                    // tunnel and an HTTP 503 no longer look identical.
                    snackbar.showSnackbar(
                        context.getString(
                            R.string.sub_import_failed_detail,
                            e.message?.take(160) ?: e.javaClass.simpleName,
                        ),
                    )
                },
            )
        }
    }

    fun removeSubscription(sub: Subscriptions.Subscription) {
        if (ConnectionManager.profiles.profiles.value.any {
                it.subscriptionId == sub.id &&
                    it.id == ConnectionManager.settings.settings.value.activeProfileId
            }) ConnectionManager.setActiveProfile(null)
        // Bulk + off the main thread: a public subscription holds
        // thousands of configs; deleting one by one rewrote the whole
        // store each time and the screen looked stuck on delete.
        val ids = ConnectionManager.profiles.profiles.value
            .filter { it.subscriptionId == sub.id }
            .map { it.id }.toSet()
        scope.launch {
            withContext(Dispatchers.IO) {
                ConnectionManager.profiles.deleteMany(ids)
                ProfileTester.forgetMany(ids)
                ConnectionManager.subscriptions.remove(sub.id)
            }
            haptic(ExpressiveHaptic.Confirm)
            snackbar.showSnackbar(context.getString(R.string.sub_removed))
        }
    }

    fun importPayload(text: String?, invalidRes: Int = R.string.sub_import_invalid) {
        if (text.isNullOrBlank()) return
        // v1.0.21, Feature A: a pasted or scanned subscription URL goes to the
        // SAME honest path as the card - fetch outside the tunnel, one group,
        // full replace of that group on refresh.
        val trimmed = text.trim()
        if ((trimmed.startsWith("http://") || trimmed.startsWith("https://")) &&
            !com.aethergui.app.core.XrayConfig.isXrayLink(trimmed)
        ) {
            importSubscription(trimmed)
            return
        }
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
                // v1.0.22: freshly pasted share links ride the auto-test too.
                maybeAutoTest()
                return
            }
        }
        val added = ConnectionManager.profiles.importJson(text)
        scope.launch {
            snackbar.showSnackbar(
                // v1.0.24: pasted text gets the honest "nothing usable in
                // this text" line; the QR path still says its own sentence.
                if (added != null) context.getString(R.string.import_done)
                else context.getString(invalidRes),
            )
        }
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
                    // Compact 40dp circles (was 44dp + 3dp padding each):
                    // four actions no longer squeeze the one-line title in
                    // EN ("Locations") or FA («مکان‌ها») on narrow phones.
                    Row {
                        SoftIconButton(
                            onClick = { scanning = true },
                            icon = Icons.Filled.QrCodeScanner,
                            contentDescription = stringResource(R.string.qr_import),
                            buttonSize = 40.dp, iconSize = 20.dp, outerPadding = 2.dp,
                            modifier = Modifier.softAppear(delayMillis = 30, rise = 6.dp),
                        )
                        SoftIconButton(
                            onClick = { importPayload(clipboard.getText()?.toString()) },
                            icon = Icons.Filled.ContentCopy,
                            contentDescription = stringResource(R.string.clipboard_import),
                            buttonSize = 40.dp, iconSize = 20.dp, outerPadding = 2.dp,
                            modifier = Modifier.softAppear(delayMillis = 70, rise = 6.dp),
                        )
                        SoftIconButton(
                            onClick = { filePicker.launch(arrayOf("application/json", "text/*", "application/octet-stream")) },
                            icon = Icons.Filled.FileOpen,
                            contentDescription = stringResource(R.string.file_import),
                            buttonSize = 40.dp, iconSize = 20.dp, outerPadding = 2.dp,
                            modifier = Modifier.softAppear(delayMillis = 110, rise = 6.dp),
                        )
                        SoftIconButton(
                            onClick = { fileSaver.launch("aethergui-profiles.json") },
                            icon = Icons.Filled.Save,
                            contentDescription = stringResource(R.string.file_export),
                            buttonSize = 40.dp, iconSize = 20.dp, outerPadding = 2.dp,
                            modifier = Modifier.softAppear(delayMillis = 150, rise = 6.dp),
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
                    shape = RoundedCornerShape(50),
                    colors = androidx.compose.material3.TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        focusedIndicatorColor = MaterialTheme.colorScheme.primary,
                        unfocusedIndicatorColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                    placeholder = { Text(stringResource(R.string.profiles_search)) },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        imeAction = androidx.compose.ui.text.input.ImeAction.Search,
                        autoCorrectEnabled = false,
                    ),
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        // The clear button springs in/out (scale+fade)
                        // instead of popping the field's trailing slot.
                        androidx.compose.animation.AnimatedVisibility(
                            visible = search.isNotEmpty(),
                            enter = androidx.compose.animation.fadeIn(tween(160)) +
                                androidx.compose.animation.scaleIn(
                                    initialScale = 0.6f,
                                    animationSpec = motionSpec(reducedMotion, stiffness = 520f),
                                ),
                            exit = androidx.compose.animation.fadeOut(tween(110)) +
                                androidx.compose.animation.scaleOut(
                                    targetScale = 0.6f,
                                    animationSpec = tween(110),
                                ),
                        ) {
                            IconButton(onClick = { search = "" }) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.profiles_search_clear),
                                )
                            }
                        }
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                )
                Box {
                    SoftIconButton(
                        onClick = { sortMenu = true },
                        icon = Icons.Filled.Sort,
                        contentDescription = stringResource(R.string.profile_sort_cd),
                        modifier = Modifier.softPopOnChange(key = settings.profileSort),
                    )
                    PremiumDropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        PremiumMenuItem(
                            text = stringResource(R.string.profile_sort_newest),
                            index = 0,
                            selected = settings.profileSort == ProfileSort.NEWEST,
                            icon = { Icon(Icons.Filled.Schedule, contentDescription = null) },
                            onClick = {
                                sortMenu = false
                                haptic(ExpressiveHaptic.Tap)
                                ConnectionManager.settings.update { it.copy(profileSort = ProfileSort.NEWEST) }
                            },
                        )
                        PremiumMenuItem(
                            text = stringResource(R.string.profile_sort_name),
                            index = 1,
                            selected = settings.profileSort == ProfileSort.NAME,
                            icon = { Icon(Icons.Filled.SortByAlpha, contentDescription = null) },
                            onClick = {
                                sortMenu = false
                                haptic(ExpressiveHaptic.Tap)
                                ConnectionManager.settings.update { it.copy(profileSort = ProfileSort.NAME) }
                            },
                        )
                        PremiumMenuItem(
                            text = stringResource(R.string.profile_sort_latency),
                            index = 2,
                            selected = settings.profileSort == ProfileSort.LATENCY,
                            icon = { Icon(Icons.Filled.Speed, contentDescription = null) },
                            onClick = {
                                sortMenu = false
                                haptic(ExpressiveHaptic.Tap)
                                ConnectionManager.settings.update { it.copy(profileSort = ProfileSort.LATENCY) }
                            },
                        )
                    }
                }
            }

            // v1.0.21, Feature A: the subscription import card - dashed frame,
            // mono LTR field, one honest button. Fetch happens OUTSIDE the
            // tunnel; the snackbar reports added/updated/removed exactly.
            // Web dashboard: a separate site (same design language) where
            // the user browses free public configs and taps
            // "Add to Aether" - the aether://import deep link lands the
            // config here, selected and ready. Opens in the browser.
            // Concise premium pill: globe disc, short title + hint, chevron.
            val dashboardInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .heightIn(min = 64.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
                            ),
                        ),
                    )
                    .premiumEdge(RoundedCornerShape(50))
                    .softPressed(dashboardInteraction, pressedScale = 0.98f)
                    .clickable(interactionSource = dashboardInteraction, indication = null) {
                        haptic(ExpressiveHaptic.Tap)
                        runCatching {
                            context.startActivity(
                                android.content.Intent(
                                    android.content.Intent.ACTION_VIEW,
                                    android.net.Uri.parse(DASHBOARD_URL),
                                ),
                            )
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("dashboard-open"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Public,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.dashboard_open),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimary,
                        maxLines = 1,
                    )
                    Text(
                        stringResource(R.string.dashboard_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.82f),
                        maxLines = 1,
                    )
                }
                Icon(
                    Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = -90f },
                )
            }

            SubscriptionImportCard(
                url = subUrl,
                busy = subBusy,
                expanded = subCardOpen,
                onToggle = {
                    haptic(ExpressiveHaptic.Tap)
                    subCardOpen = !subCardOpen
                },
                onUrlChange = { subUrl = it },
                // v1.0.24, the user's report: pasting a vless:// (or any share
                // link) into this card called the SUBSCRIPTION fetcher, which
                // can only read http(s) - so every manual config landed as
                // "یافته نشد". The card now routes through the SAME import
                // path as the clipboard/QR buttons: http(s) = subscription,
                // share links = ready configs, JSON = a backup. One field,
                // every shape it advertises actually works.
                onImport = { importPayload(subUrl) },
                existingUrls = subscriptions.map { normalizeSubUrl(it.url) }.toSet(),
                busyUrl = subBusyUrl,
                onAddRepository = { showRepoDialog = true },
                onUpdateAll = { updateAllSubscriptions() },
                onFreeSource = { source ->
                    haptic(ExpressiveHaptic.Tap)
                    val existing = subscriptions.firstOrNull { normalizeSubUrl(it.url) == normalizeSubUrl(source.url) }
                    if (existing != null) refreshSubscription(existing)
                    else importSubscription(source.url, displayName = source.name)
                },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )

            // v1.0.21, Feature C: the batch tester - a TCP handshake sweep over
            // every config, real progress, persisted verdicts. The tunnel, if
            // live, is never touched (no second core is spawned).
            // v1.0.24: the card is collapsible like the import card, and it
            // opens ITSELF while a sweep is running so the progress is always
            // visible; collapse again to give the list room.
            BatchTestCard(
                progress = testProgress,
                totalCount = profiles.size,
                expanded = batchCardOpen || testProgress.running,
                onToggle = {
                    haptic(ExpressiveHaptic.Tap)
                    batchCardOpen = !batchCardOpen
                },
                onRun = {
                    haptic(ExpressiveHaptic.Confirm)
                    ProfileTester.testAll(
                        scope,
                        profiles,
                        activeId,
                        ConnectionManager.latencyMs.value,
                    )
                },
                onCancel = { ProfileTester.cancel() },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                fastestName = ProfileTester.fastestProfile(profiles, healthMap)?.name,
                fastestMs = ProfileTester.fastestProfile(profiles, healthMap)
                    ?.let { healthMap[it.id]?.latencyMs },
                onPickFastest = {
                    val fastest = ProfileTester.fastestProfile(profiles, healthMap)
                    if (fastest != null) {
                        haptic(ExpressiveHaptic.Confirm)
                        ConnectionManager.selectProfile(context, fastest.id)
                        scope.launch {
                            snackbar.showSnackbar(
                                context.getString(
                                    R.string.batch_fastest_picked,
                                    fastest.name,
                                    healthMap[fastest.id]?.latencyMs ?: 0L,
                                ),
                            )
                        }
                    }
                },
            )

            // Config health for the ACTIVE config only - one clean card,
            // evidence-labelled (TCP only vs tunnel proven), never a
            // score on every row. Selecting another config moves it.
            val activeProfileForHealth = profiles.firstOrNull { it.id == activeId }
            if (activeProfileForHealth != null) {
                val healthJournals by ConfigHealthStore.journals
                    .collectAsStateWithLifecycle()
                ConfigHealthScoreCard(
                    result = com.aethergui.app.core.ConfigHealthScore.scoreFor(
                        activeProfileForHealth.id,
                        healthJournals,
                    ),
                    profileName = activeProfileForHealth.name,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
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
            } else if (false) { // two-column option removed; board list layout fixed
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
                            Box(
                                Modifier
                                    .animateItem(
                                        fadeInSpec = motionSpec(reducedMotion, stiffness = 460f),
                                        placementSpec = motionSpec(reducedMotion, stiffness = 330f),
                                        fadeOutSpec = motionSpec(reducedMotion, stiffness = 460f),
                                    )) {
                                ProfileGridCell(
                                    profile = profile,
                                    active = profile.id == activeId,
                                    sourceName = subscriptions.firstOrNull { it.id == profile.subscriptionId }?.name,
                                    health = healthMap[profile.id],
                                    menuOpen = menuFor?.id == profile.id,
                                    onMenuToggle = { menuFor = if (menuFor?.id == profile.id) null else profile },
                                    onMenuDismiss = { menuFor = null },
                                    onActivate = {
                                        haptic(ExpressiveHaptic.Confirm)
                                        ConnectionManager.selectProfile(context, profile.id)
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
                                    confirmDelete = settings.confirmDelete,
                                )
                            }
                        }
                    }
                    if (subs.isNotEmpty()) {
                        item(key = "sub-header", span = { GridItemSpan(2) }) {
                            SectionEyebrow(stringResource(R.string.sub_group_title), Modifier.padding(top = 16.dp))
                        }
                        items(subs, key = { "sub" + it.id }) { profile ->
                            Box(
                                Modifier
                                    .animateItem(
                                        fadeInSpec = motionSpec(reducedMotion, stiffness = 460f),
                                        placementSpec = motionSpec(reducedMotion, stiffness = 330f),
                                        fadeOutSpec = motionSpec(reducedMotion, stiffness = 460f),
                                    )) {
                                ProfileGridCell(
                                    profile = profile,
                                    active = profile.id == activeId,
                                    sourceName = subscriptions.firstOrNull { it.id == profile.subscriptionId }?.name,
                                    health = healthMap[profile.id],
                                    menuOpen = menuFor?.id == profile.id,
                                    onMenuToggle = { menuFor = if (menuFor?.id == profile.id) null else profile },
                                    onMenuDismiss = { menuFor = null },
                                    onActivate = {
                                        haptic(ExpressiveHaptic.Confirm)
                                        ConnectionManager.selectProfile(context, profile.id)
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
                                    confirmDelete = settings.confirmDelete,
                                )
                            }
                        }
                    }
                    item(key = "all-header", span = { GridItemSpan(2) }) {
                        SectionEyebrow(
                            stringResource(R.string.tab_profiles).uppercase(),
                            Modifier.padding(top = if (favourites.isEmpty() && subs.isEmpty()) 16.dp else 24.dp),
                        )
                    }
                    items(others, key = { "all" + it.id }) { profile ->
                        Box(
                                Modifier
                                    .animateItem(
                                        fadeInSpec = motionSpec(reducedMotion, stiffness = 460f),
                                        placementSpec = motionSpec(reducedMotion, stiffness = 330f),
                                        fadeOutSpec = motionSpec(reducedMotion, stiffness = 460f),
                                    )) {
                            ProfileGridCell(
                                profile = profile,
                                active = profile.id == activeId,
                                    sourceName = subscriptions.firstOrNull { it.id == profile.subscriptionId }?.name,
                                health = healthMap[profile.id],
                                menuOpen = menuFor?.id == profile.id,
                                    onMenuToggle = { menuFor = if (menuFor?.id == profile.id) null else profile },
                                    onMenuDismiss = { menuFor = null },
                                    onActivate = {
                                        haptic(ExpressiveHaptic.Confirm)
                                        ConnectionManager.selectProfile(context, profile.id)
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
                                    confirmDelete = settings.confirmDelete,
                                )
                            }
                        }
                    item(key = "grid-tail", span = { GridItemSpan(2) }) { Spacer(Modifier.height(84.dp)) }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        bottom = com.aethergui.app.ui.LocalNavClearance.current + 72.dp,
                    ),
                    // v1.0.22: the cards used to sit 2dp apart - the crammed
                    // stack the user flagged on the Locations screenshot. A
                    // full 8dp gutter lets every card breathe on its own.
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (favourites.isNotEmpty()) {
                        item(key = "fav-header") { SectionEyebrow(stringResource(R.string.favorites_header), Modifier.padding(top = 16.dp), count = favourites.size) }
                        items(favourites.size, key = { "fav" + favourites[it].id }) { i ->
                            Box(
                                Modifier
                                    .animateItem(
                                        fadeInSpec = motionSpec(reducedMotion, stiffness = 460f),
                                        placementSpec = motionSpec(reducedMotion, stiffness = 330f),
                                        fadeOutSpec = motionSpec(reducedMotion, stiffness = 460f),
                                    )) {
                                ProfileRow(
                                    profile = favourites[i],
                                    active = favourites[i].id == activeId,
                                    sourceName = subscriptions.firstOrNull { it.id == favourites[i].subscriptionId }?.name,
                                    health = healthMap[favourites[i].id],
                                    menuOpen = menuFor?.id == favourites[i].id,
                                    onMenuToggle = { menuFor = if (menuFor?.id == favourites[i].id) null else favourites[i] },
                                    onMenuDismiss = { menuFor = null },
                                    onActivate = { haptic(ExpressiveHaptic.Confirm); ConnectionManager.selectProfile(context, favourites[i].id) },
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
                                    confirmDelete = settings.confirmDelete,
                                )
                            }
                        }
                    }
                    // Grouped by subscription: each source gets its own
                    // header (name + refresh/remove for THAT source), so a
                    // config's origin is never ambiguous.
                    val subsBySource = subs.groupBy { it.subscriptionId }
                    val orderedSources = subscriptions.filter { subsBySource.containsKey(it.id) } +
                        subsBySource.keys.filter { id -> subscriptions.none { it.id == id } }
                            .map { Subscriptions.Subscription(it, context.getString(R.string.sub_group_title), "") }
                    orderedSources.forEach { sub ->
                        val group = subsBySource[sub.id].orEmpty()
                        if (group.isEmpty()) return@forEach
                        // Public configs flow in the ONE outer list.
                        // The old bounded 408dp inner LazyColumn trapped
                        // every drag/fling that started on a config card:
                        // the inner list consumed the gesture, hit its
                        // edge, and the outer page never took over
                        // smoothly - "scrolling between cards is hard".
                        // Flattening keeps the source header + count,
                        // every config stays reachable, and there is a
                        // single scroll with a single fling and clean
                        // gesture handoff from any card.
                        item(key = "sub-header-" + sub.id) {
                            Box(Modifier.padding(top = 16.dp)) {
                                SubscriptionGroupHeader(
                                    subscription = sub,
                                    count = group.size,
                                    menuOpen = subMenuFor == sub.id,
                                    onMenuToggle = { subMenuFor = if (subMenuFor == sub.id) null else sub.id },
                                    onMenuDismiss = { subMenuFor = null },
                                    onRefresh = ::refreshSubscription,
                                    onRemove = ::removeSubscription,
                                )
                            }
                        }
                        items(group.size, key = { "sub" + group[it].id }) { i ->
                            Box(
                                Modifier.animateItem(
                                    fadeInSpec = motionSpec(reducedMotion, stiffness = 460f),
                                    placementSpec = motionSpec(reducedMotion, stiffness = 330f),
                                    fadeOutSpec = motionSpec(reducedMotion, stiffness = 460f),
                                ),
                            ) {
                                ProfileRow(
                                    profile = group[i],
                                    active = group[i].id == activeId,
                                    sourceName = sub.name,
                                    health = healthMap[group[i].id],
                                    menuOpen = menuFor?.id == group[i].id,
                                    onMenuToggle = { menuFor = if (menuFor?.id == group[i].id) null else group[i] },
                                    onMenuDismiss = { menuFor = null },
                                    onActivate = { haptic(ExpressiveHaptic.Confirm); ConnectionManager.selectProfile(context, group[i].id) },
                                    onEdit = { editorFor = group[i]; showEditor = true },
                                    onDuplicate = { duplicate(group[i]) },
                                    onQr = { qrProfile = group[i] },
                                    onCopy = {
                                        clipboard.setText(
                                            androidx.compose.ui.text.AnnotatedString(
                                                com.aethergui.app.core.ProfileStore.encodePayload(group[i]),
                                            ),
                                        )
                                        scope.launch { snackbar.showSnackbar(context.getString(R.string.copy_config_done)) }
                                    },
                                    onToggleFavorite = { ConnectionManager.profiles.toggleFavorite(group[i].id) },
                                    onDelete = { requestDelete(group[i]) },
                                    confirmDelete = settings.confirmDelete,
                                )
                            }
                        }
                    }
                    if (others.isNotEmpty()) {
                        item(key = "all-header") {
                            SectionEyebrow(
                                stringResource(R.string.tab_profiles).uppercase(),
                                Modifier.padding(top = if (favourites.isEmpty() && subs.isEmpty()) 16.dp else 24.dp),
                                count = others.size,
                            )
                        }
                        items(others.size, key = { "all" + others[it].id }) { i ->
                            Box(
                                Modifier
                                    .animateItem(
                                        fadeInSpec = motionSpec(reducedMotion, stiffness = 460f),
                                        placementSpec = motionSpec(reducedMotion, stiffness = 330f),
                                        fadeOutSpec = motionSpec(reducedMotion, stiffness = 460f),
                                    )) {
                                ProfileRow(
                                    profile = others[i],
                                    active = others[i].id == activeId,
                                    sourceName = subscriptions.firstOrNull { it.id == others[i].subscriptionId }?.name,
                                    health = healthMap[others[i].id],
                                    menuOpen = menuFor?.id == others[i].id,
                                    onMenuToggle = { menuFor = if (menuFor?.id == others[i].id) null else others[i] },
                                    onMenuDismiss = { menuFor = null },
                                    onActivate = { haptic(ExpressiveHaptic.Confirm); ConnectionManager.selectProfile(context, others[i].id) },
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
                                    confirmDelete = settings.confirmDelete,
                                )
                            }
                        }
                    }
                    if (filtered.isEmpty()) {
                        item(key = "search-empty") {
                            Column(
                                Modifier.fillMaxWidth().padding(vertical = 40.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.profiles_search_empty),
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                )
                                Text(
                                    text = search,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Button(onClick = { search = "" }, shape = RoundedCornerShape(50)) {
                                    Text(stringResource(R.string.profiles_search_clear))
                                }
                            }
                        }
                    }
                    // No dead tail: contentPadding above already
                    // clears the floating nav + FAB, so the last card
                    // rests one small gap above them, fully tappable.
                    item { Spacer(Modifier.height(4.dp)) }
                }
            }
        }

        val fabInteraction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        ExtendedFloatingActionButton(
            text = { Text(stringResource(R.string.add_profile)) },
            icon = { Icon(Icons.Filled.Add, contentDescription = null) },
            expanded = fabExpanded || profiles.isEmpty(),
            onClick = { editorFor = null; showEditor = true },
            shape = RoundedCornerShape(50),
            containerColor = MaterialTheme.colorScheme.onSurface,
            contentColor = MaterialTheme.colorScheme.background,
            interactionSource = fabInteraction,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                // Sits LOW, hugging the floating navigation island:
                // clearance covers bar + margin + breathing, so -4dp
                // parks the pill one small gap above the raised disc -
                // fully visible and tappable, never hidden behind the
                // nav, never floating high over the list. The 16dp
                // floor is the wide/rail layout, where clearance is
                // small and the pill must still clear the screen edge.
                .testTag("profiles-fab")
                .padding(
                    end = 16.dp,
                    bottom = (com.aethergui.app.ui.LocalNavClearance.current - 4.dp)
                        .coerceAtLeast(16.dp),
                )
                // Not a plain slab: a soft gradient pulse ring + light
                // sweep - but only while it is inviting (empty list or
                // connecting); a settled list keeps a still ring so no
                // perpetual clock burns battery over the configs.
                .premiumEdge(RoundedCornerShape(50))
                .livelyFabAura(
                    active = profiles.isEmpty() ||
                        tunnelState == ConnectionState.CONNECTING,
                )
                .livelyBounceIn(key = profiles.size == 0)
                .softPressed(fabInteraction, pressedScale = 0.94f),
        )

        if (showRepoDialog) {
            AddRepositoryDialog(
                busy = subBusy,
                onDismiss = { showRepoDialog = false },
                onAdd = { name, url ->
                    showRepoDialog = false
                    importSubscription(url, displayName = name.ifBlank { null })
                },
            )
        }

        if (scanning) {
            // v1.1.0: the scanner is a full-screen sub-page, so it rides the
            // motion kit's predictive back pattern now - the page shrinks
            // and rounds under the finger, and back CLOSES the scanner
            // instead of leaving the app.
            val scanBack = rememberPredictiveBackProgress(enabled = true) { scanning = false }
            Surface(
                Modifier
                    .fillMaxSize()
                    .predictiveBack(scanBack.value),
                color = MaterialTheme.colorScheme.background,
            ) {
                QrScanScreen(
                    onResult = { text ->
                        scanning = false
                        importPayload(text, invalidRes = R.string.qr_invalid)
                    },
                    onDismiss = { scanning = false },
                )
            }
        }
    }

    if (showEditor) {
        ProfileEditorSheet(
            initial = editorFor,
            // v1.0.22, the protocol-combination option: the live list feeds the
            // chain-hop picker and validates the pick at save time.
            profiles = profiles,
            onDismiss = { showEditor = false },
            onSave = { profile ->
                ConnectionManager.profiles.upsert(profile)
                // A saved profile must become the active one, otherwise Connect
                // keeps using the previous profile and a hand-made profile
                // silently never runs - the "manual config won't connect" bug.
                ConnectionManager.selectProfile(context, profile.id)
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
        AetherAlertDialog(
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
    PremiumMenuItem(
        text = stringResource(R.string.edit_profile),
        index = 0,
        icon = { Icon(Icons.Filled.Edit, contentDescription = null) },
        onClick = { onMenuDismiss(); onEdit() },
    )
    PremiumMenuItem(
        text = stringResource(R.string.profile_duplicate),
        index = 1,
        icon = { Icon(Icons.Filled.FileCopy, contentDescription = null) },
        onClick = { onMenuDismiss(); onDuplicate() },
    )
    PremiumMenuItem(
        text = stringResource(R.string.copy_config),
        index = 2,
        icon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
        onClick = { onMenuDismiss(); onCopy() },
    )
    PremiumMenuItem(
        text = stringResource(R.string.qr_export),
        index = 3,
        icon = { Icon(Icons.Filled.QrCode2, contentDescription = null) },
        onClick = { onMenuDismiss(); onQr() },
    )
    PremiumMenuItem(
        text = stringResource(R.string.profile_favorite),
        index = 4,
        selected = profile.favorite,
        icon = {
            Icon(
                if (profile.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = null,
                modifier = Modifier.softPopOnChange(key = profile.favorite, scale = 1.25f),
            )
        },
        onClick = { onMenuDismiss(); onToggleFavorite() },
    )
    PremiumMenuItem(
        text = stringResource(R.string.delete),
        index = 5,
        destructive = true,
        icon = { Icon(Icons.Filled.Delete, contentDescription = null) },
        onClick = { onMenuDismiss(); onDelete() },
    )
}

/** One config row: swipe-to-reveal delete, tap to activate, menu for the rest. */
@Composable
private fun ProfileRow(
    profile: Profile,
    active: Boolean,
    sourceName: String? = null,
    health: ProfileTester.ProfileHealth?,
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
    confirmDelete: Boolean = false,
) {
    // v1.0.15: the active profile's globe spins while the handshake runs.
    val tunnelState by ConnectionManager.state.collectAsStateWithLifecycle()
    val negotiating = active && tunnelState == ConnectionState.CONNECTING
    val rowInteraction = remember { MutableInteractionSource() }
    val reduced = rememberReducedMotion()
    // Active gradient fades in/out over the quiet card instead of swapping
    // in one frame when another config is picked.
    val activeAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = motionSpec(reduced, stiffness = 420f),
        label = "profileActiveAlpha",
    )
    val titleColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
        animationSpec = motionSpec(reduced, stiffness = 420f),
        label = "profileTitleColor",
    )
    val subColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (active) {
            Color.White.copy(alpha = 0.85f)
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = motionSpec(reduced, stiffness = 420f),
        label = "profileSubColor",
    )
    SwipeToRevealRow(
        onDelete = onDelete,
        confirmBeforeDelete = confirmDelete,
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
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 1f - activeAlpha),
            interactionSource = rowInteraction,
            modifier = Modifier
                .fillMaxWidth()
                // Premium gradient edge on the quiet card; it fades out
                // exactly as the active gradient fades in.
                .premiumEdge(RoundedCornerShape(32.dp), strength = 1f - activeAlpha)
                .softPressed(rowInteraction, pressedScale = 0.98f)
                .clip(RoundedCornerShape(32.dp))
                .background(
                    Brush.horizontalGradient(
                        // Dark: neutral lifted card; blue stays a sparing
                        // accent (avatar/badge), never a full blue slab.
                        if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
                            listOf(
                                Color(0xFF1C1C1C).copy(alpha = activeAlpha),
                                Color(0xFF111111).copy(alpha = activeAlpha),
                            )
                        } else {
                            listOf(
                                Color(0xFF2F7FFF).copy(alpha = activeAlpha),
                                Color(0xFF0B6BFF).copy(alpha = activeAlpha),
                            )
                        },
                    ),
                )
                // The active config wears one slow light sweep over its
                // gradient (capped clock, only this row); inactive rows
                // stay perfectly still.
                .livelySheen(active = active, bandAlpha = 0.06f),
            onClick = onActivate,
        ) {
            Row(
                Modifier
                    .heightIn(min = 84.dp)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // v1.0.16: a satellite circles the negotiating avatar instead
                // of spinning the whole globe - the face stays readable and the
                // motion reads as "reaching the network", not a loading wheel.
                Box(Modifier.livelyOrbit(negotiating)) {
                    MethodAvatar(profile.method, 48.dp, active = active)
                }
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            profile.name,
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = titleColor,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        androidx.compose.animation.AnimatedVisibility(
                            visible = active,
                            enter = androidx.compose.animation.fadeIn(tween(180)) +
                                androidx.compose.animation.scaleIn(
                                    initialScale = 0.8f,
                                    animationSpec = motionSpec(reduced, stiffness = 520f),
                                ),
                            exit = androidx.compose.animation.fadeOut(tween(120)) +
                                androidx.compose.animation.scaleOut(
                                    targetScale = 0.8f,
                                    animationSpec = tween(120),
                                ),
                        ) {
                            Surface(shape = RoundedCornerShape(50), color = Color.White) {
                                Row(
                                    Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        Modifier.size(7.dp).clip(CircleShape)
                                            .background(Color(0xFF22C55E)),
                                    )
                                    Text(
                                        text = stringResource(R.string.active_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF0B0D10),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                    // Two lines total, clean: name above, one meta line
                    // below - method/peer, source when present, and the
                    // health verdict riding the same line's end instead
                    // of stacking third/fourth lines per row.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            // v1.0.22: the protocol-combination badge -
                            // "VLESS → Trojan" when chained.
                            text = (profile.chainLabel(ConnectionManager.profiles.profiles.value) ?: profile.methodLabel) + " · " +
                                profile.peer.ifBlank {
                                    stringResource(R.string.profile_scan_mode) + ": " +
                                        stringResource(profile.scanMode.labelRes)
                                } +
                                if (!sourceName.isNullOrBlank()) {
                                    " · " + subscriptionDisplayName(sourceName)
                                } else {
                                    ""
                                },
                            style = MaterialTheme.typography.bodySmall,
                            color = subColor,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        HealthBadge(
                            health = health,
                            activeLive = active && tunnelState == ConnectionState.CONNECTED,
                            unsupported = XrayConfig.unsupportedReason(profile) != null,
                        )
                    }
                }
                Box {
                    val menuRotation by androidx.compose.animation.core.animateFloatAsState(
                        targetValue = if (menuOpen) 90f else 0f,
                        animationSpec = motionSpec(reduced, stiffness = 520f),
                        label = "profileMenuRotation",
                    )
                    IconButton(
                        onClick = onMenuToggle,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) Color.White.copy(alpha = 0.18f)
                                else MaterialTheme.colorScheme.surfaceContainer,
                            ),
                    ) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = null,
                            tint = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.graphicsLayer { rotationZ = menuRotation },
                        )
                    }
                    PremiumDropdownMenu(expanded = menuOpen, onDismissRequest = onMenuDismiss) {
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
    sourceName: String? = null,
    health: ProfileTester.ProfileHealth?,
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
    confirmDelete: Boolean = false,
) {
    val tunnelState by ConnectionManager.state.collectAsStateWithLifecycle()
    val negotiating = active && tunnelState == ConnectionState.CONNECTING
    val interaction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val cellColor by androidx.compose.animation.animateColorAsState(
        targetValue = when {
            active && MaterialTheme.colorScheme.background.luminance() < 0.5f -> Color(0xFF161616)
            active -> Color(0xFF0B6BFF)
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = motionSpec(rememberReducedMotion(), stiffness = 420f),
        label = "profileCellColor",
    )
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = cellColor,
        border = if (active) null else androidx.compose.foundation.BorderStroke(
            1.dp, MaterialTheme.colorScheme.outlineVariant,
        ),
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
                    PremiumDropdownMenu(expanded = menuOpen, onDismissRequest = onMenuDismiss) {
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
                color = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 2.dp),
            )
            Text(
                // v1.0.22: the protocol-combination badge on the grid cell too.
                text = (profile.chainLabel(ConnectionManager.profiles.profiles.value) ?: profile.methodLabel) + " · " +
                    profile.peer.ifBlank { stringResource(R.string.profile_scan_mode) },
                style = MaterialTheme.typography.labelSmall,
                color = if (active) Color.White.copy(alpha = 0.85f)
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 2.dp),
            )
            if (!sourceName.isNullOrBlank()) {
                Text(
                    text = stringResource(R.string.profile_source, subscriptionDisplayName(sourceName)),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (active) Color.White.copy(alpha = 0.85f)
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 2.dp),
                )
            }
            HealthBadge(
                health = health,
                activeLive = active && tunnelState == ConnectionState.CONNECTED,
                unsupported = XrayConfig.unsupportedReason(profile) != null,
                modifier = Modifier.padding(start = 2.dp, top = 2.dp),
            )
        }
    }
}

/** QR dialog with the payload as aether://profile link, plus share. */
@Composable
fun QrDialog(text: String, title: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AetherAlertDialog(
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
                // v1.1.1: guarded - some OEM skins strip the chooser.
                runCatching { context.startActivity(Intent.createChooser(send, null)) }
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

/**
 * v1.0.21: the verdict pill every config row wears - the batch tester's last
 * honest answer. Green/amber/red thresholds (150/300 ms), a timeout is DEAD,
 * and a profile with no fixed endpoint says "endpoint is found at connect"
 * instead of carrying an invented number. The live active profile shows the
 * health monitor's REAL end-to-end round trip.
 */
@Composable
private fun HealthBadge(
    health: ProfileTester.ProfileHealth?,
    activeLive: Boolean,
    modifier: Modifier = Modifier,
    unsupported: Boolean = false,
) {
    val liveLatencyState = ConnectionManager.latencyMs.collectAsStateWithLifecycle()
    val liveLatency = liveLatencyState.value
    val ms = when {
        activeLive && liveLatency != null -> liveLatency
        else -> health?.latencyMs
    }
    val state = when {
        // Marked before connect and before any batch run: the core
        // refuses plaintext public VLESS/Trojan outright, so no
        // stale TCP verdict may dress it up as reachable.
        unsupported -> ProfileTester.HealthState.UNSUPPORTED
        activeLive && liveLatency != null -> ProfileTester.bucket(liveLatency)
        health == null -> null
        else -> health.healthState
    }
    // TCP-only batch verdicts are labelled TCP so a green badge never
    // implies a working tunnel; the live active row is tunnel latency.
    val live = activeLive && liveLatency != null
    val text = when (state) {
        null -> null
        ProfileTester.HealthState.OK, ProfileTester.HealthState.SLOW ->
            if (live) stringResource(R.string.tunnel_latency) + " ${ms}ms" else "TCP ${ms}ms"
        ProfileTester.HealthState.DEAD -> "TCP · " + stringResource(R.string.batch_dead)
        ProfileTester.HealthState.UNKNOWN -> stringResource(R.string.batch_unknown)
        ProfileTester.HealthState.UNSUPPORTED -> stringResource(R.string.batch_unsupported)
    }
    if (text == null) return
    val color = when (state) {
        ProfileTester.HealthState.OK -> MaterialTheme.colorScheme.primary
        ProfileTester.HealthState.SLOW -> com.aethergui.app.ui.theme.Aether.extended.highlight
        ProfileTester.HealthState.DEAD,
        ProfileTester.HealthState.UNSUPPORTED -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        // A fresh verdict pops softly into place during the batch sweep
        // instead of snapping; steady state never moves.
        modifier = modifier.softPopOnChange(key = state to ms, scale = 1.12f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            Modifier
                .size(5.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(color),
        )
        Text(
            text = text,
            style = AetherTextStyles.dataSmall,
            color = color,
        )
    }
}


/**
 * v1.0.21, Feature A: the subscription import card. A dashed aurora frame, a
 * mono LTR field for the URL (or share links), one button - the entry the
 * mockup asked for at the top of the configs list.
 *
 * v1.0.24, the user's ask: the card FOLDS to its header line so the configs
 * list keeps the screen; open it (animated height + spinning chevron) when
 * something needs importing. The field accepts BOTH a subscription URL and
 * ready share links - the import path routes each shape to its own reader.
 */
@Composable
private fun SubscriptionImportCard(
    url: String,
    busy: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    onUrlChange: (String) -> Unit,
    onImport: () -> Unit,
    existingUrls: Set<String>,
    busyUrl: String?,
    onAddRepository: () -> Unit = {},
    onUpdateAll: () -> Unit = {},
    onFreeSource: (FreeSource) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 7f))
    val borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
    val headerInteraction = remember { MutableInteractionSource() }
    val chevron by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = motionSpec(rememberReducedMotion(), stiffness = 520f),
        label = "subChevron",
    )
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .drawBehind {
                val path = Path().apply {
                    addOutline(RoundedCornerShape(32.dp).createOutline(size, layoutDirection, this@drawBehind))
                }
                drawPath(path, color = borderColor, style = Stroke(width = 1.5.dp.toPx(), pathEffect = dash))
            }
            // v1.0.22: the cramped 12dp box the user flagged - the import
            // card now carries the same 16dp breathing room as every other
            // card on the page.
            .padding(0.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .softPressed(headerInteraction, pressedScale = 0.975f)
                .clickable(interactionSource = headerInteraction, indication = null, onClick = onToggle),
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF0B6BFF)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Link,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(21.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.sub_import_title),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.sub_import_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.graphicsLayer { rotationZ = chevron },
            )
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = expanded,
            enter = accordionEnter(),
            exit = accordionExit(),
        ) {
            // Bounded + internally scrolling: expanded, this card used to
            // fill the whole screen above the configs LazyColumn, leaving
            // the list no room and its sources unreachable ("can't scroll
            // when repos/configs grow"). The card now caps at 440dp and
            // scrolls inside; the config list always keeps its space.
            Column(
                Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = url,
                        onValueChange = onUrlChange,
                        singleLine = true,
                        enabled = !busy,
                        shape = RoundedCornerShape(24.dp),
                        placeholder = {
                            Text(
                                text = stringResource(R.string.sub_import_placeholder),
                                style = AetherTextStyles.dataSmall,
                            )
                        },
                        textStyle = AetherTextStyles.dataSmall.copy(
                            textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = onImport,
                        enabled = !busy && url.isNotBlank(),
                        shape = RoundedCornerShape(24.dp),
                    ) {
                        // Spinner here only for a manual import; a free
                        // source spins on its own row instead.
                        if (busy && FREE_SOURCES.none { normalizeSubUrl(it.url) == normalizeSubUrl(busyUrl ?: "") }) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(stringResource(R.string.sub_import_action))
                    }
                }
                Spacer(Modifier.height(12.dp))
                androidx.compose.material3.OutlinedButton(
                    onClick = onAddRepository,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.repo_add_action))
                }
                // One tap refreshes every saved subscription in turn;
                // only shown once something is actually saved.
                androidx.compose.animation.AnimatedVisibility(
                    visible = existingUrls.isNotEmpty(),
                    enter = androidx.compose.animation.fadeIn(tween(180)) +
                        androidx.compose.animation.scaleIn(
                            initialScale = 0.96f,
                            animationSpec = motionSpec(rememberReducedMotion(), stiffness = 460f),
                        ),
                    exit = androidx.compose.animation.fadeOut(tween(120)),
                ) {
                    Column {
                        Spacer(Modifier.height(8.dp))
                        androidx.compose.material3.OutlinedButton(
                            onClick = onUpdateAll,
                            enabled = !busy,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.sub_update_all))
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.sub_free_title),
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    val addedCount = FREE_SOURCES.count { normalizeSubUrl(it.url) in existingUrls }
                    if (addedCount > 0) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        ) {
                            Text(
                                text = "$addedCount/${FREE_SOURCES.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                // The built-in sources scroll INSIDE the card. This card sits in a
                // plain (non-scrolling) Column above the configs LazyColumn,
                // so an unbounded 14-row column (~810dp) overflowed the
                // screen and every source past the fourth was clipped and
                // unreachable - no gesture could ever reveal it. A bounded
                // viewport (5 rows + a peek of the next, which is the
                // scroll affordance) with its own verticalScroll fixes it
                // without moving the card into the LazyColumn.
                // No inner scroll trap: the whole expanded card scrolls
                // as one (see above), so every source is reachable with
                // a single gesture and no nested-scroll fight.
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FREE_SOURCES.forEach { source ->
                        FreeSourceRow(
                            source = source,
                            added = normalizeSubUrl(source.url) in existingUrls,
                            busy = busy,
                            spinning = busyUrl == source.url,
                            onClick = { onFreeSource(source) },
                        )
                    }
                }
            }
        }
        }
    }
}


/** One named free source: display name + its subscription URL. Nothing is
 *  fetched or added until the user taps that source's own button. */
private data class FreeSource(val name: String, val url: String)

/** Display-only localization of the two country-tagged source names; the
 *  stored subscription name keeps the canonical source name. */
@Composable
private fun freeSourceDisplayName(name: String): String = when (name) {
    "10ium Iran" -> stringResource(R.string.free_source_iran_fmt, "10ium")
    "Argh94 Germany" -> stringResource(R.string.free_source_germany_fmt, "Argh94")
    else -> name
}

/** Stored name from before the rename still displays consistently. */
private fun subscriptionDisplayName(name: String): String =
    if (name == "liketolivefree") "kobabi" else name


/** Same source, typed differently (case / trailing slash), is the same
 *  subscription: compare normalized, never duplicate the row. */
private fun normalizeSubUrl(raw: String): String {
    val t = raw.trim()
    val uri = runCatching { java.net.URI(t) }.getOrNull() ?: return t.lowercase().trimEnd('/')
    val scheme = (uri.scheme ?: "").lowercase()
    val host = (uri.host ?: "").lowercase()
    if (scheme.isEmpty() || host.isEmpty()) return t.lowercase().trimEnd('/')
    val port = if (uri.port == -1) "" else ":${uri.port}"
    val path = (uri.rawPath ?: "").trimEnd('/')
    val query = uri.rawQuery?.let { "?$it" } ?: ""
    return "$scheme://$host$port$path$query"
}

private const val DASHBOARD_URL =
    "https://muse.ai/s/dshbwrd-khnfyg-xny7axsxpxlx0xkxht/RSKDCmihZ-VC1RAvoqBor1lBP5-TgyzuRwylc8Mzg9Q"

private val FREE_SOURCES = listOf(
    FreeSource("barry-far Sub1", "https://raw.githubusercontent.com/barry-far/V2ray-config/main/Sub1.txt"),
    FreeSource("Pawdroid", "https://raw.githubusercontent.com/Pawdroid/Free-servers/refs/heads/main/sub"),
    FreeSource("Surfboardv2ray VLESS", "https://raw.githubusercontent.com/Surfboardv2ray/TGParse/main/splitted/vless"),
    FreeSource("Surfboardv2ray SS", "https://raw.githubusercontent.com/Surfboardv2ray/TGParse/main/splitted/ss"),
    FreeSource("10ium Iran", "https://raw.githubusercontent.com/10ium/base64-encoder/main/encoded/10ium_mixed_iran.txt"),
    FreeSource("Argh94 Hysteria2", "https://raw.githubusercontent.com/Argh94/V2RayAutoConfig/refs/heads/main/configs/Hysteria2.txt"),
    FreeSource("Argh94 Germany", "https://raw.githubusercontent.com/Argh94/V2RayAutoConfig/refs/heads/main/configs/Germany.txt"),
    FreeSource("kobabi", "https://raw.githubusercontent.com/liketolivefree/kobabi/main/sub.txt"),
    FreeSource("roosterkid", "https://raw.githubusercontent.com/roosterkid/openproxylist/main/V2RAY_BASE64.txt"),
    FreeSource("MhdiTaheri", "https://raw.githubusercontent.com/MhdiTaheri/V2rayCollector_Py/refs/heads/main/sub/Mix/mix.txt"),
)

/**
 * One free-source pill: the source name keeps the full row width and the
 * add/update action is its own pill - neither side is ever compressed.
 * A source already saved shows update (refresh in place), a new one add.
 */
@Composable
private fun FreeSourceRow(
    source: FreeSource,
    added: Boolean,
    busy: Boolean,
    spinning: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (added) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        border = if (added) {
            androidx.compose.foundation.BorderStroke(
                1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
            )
        } else {
            null
        },
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
    ) {
        Row(
            Modifier.padding(start = 14.dp, end = 5.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier.size(26.dp).clip(CircleShape).background(
                    if (added) Color(0xFF22C55E)
                    else MaterialTheme.colorScheme.surfaceContainerHighest,
                ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (added) Icons.Filled.Check else Icons.Filled.Link,
                    contentDescription = null,
                    tint = if (added) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = freeSourceDisplayName(source.name),
                style = MaterialTheme.typography.titleSmallEmphasized,
                softWrap = true,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = onClick,
                enabled = !busy,
                shape = RoundedCornerShape(50),
                // While THIS source fetches, its button stays full-strength
                // (disabled colours would grey the spinner out); the other
                // rows keep the normal disabled look.
                colors = when {
                    spinning -> androidx.compose.material3.ButtonDefaults.buttonColors(
                        disabledContainerColor = MaterialTheme.colorScheme.primary,
                        disabledContentColor = MaterialTheme.colorScheme.onPrimary,
                    )
                    added -> androidx.compose.material3.ButtonDefaults.filledTonalButtonColors()
                    else -> androidx.compose.material3.ButtonDefaults.buttonColors()
                },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = 14.dp,
                    vertical = 8.dp,
                ),
                modifier = Modifier.heightIn(min = 42.dp),
            ) {
                if (spinning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    Icon(
                        if (added) Icons.Filled.Refresh else Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(
                        when {
                            spinning -> R.string.sub_free_fetching
                            added -> R.string.sub_free_update
                            else -> R.string.sub_free_add
                        },
                    ),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/** The subscription group's header row: title + per-subscription refresh menu. */
@Composable
private fun SubscriptionGroupHeader(
    subscription: Subscriptions.Subscription,
    count: Int,
    menuOpen: Boolean,
    onMenuToggle: () -> Unit,
    onMenuDismiss: () -> Unit,
    onRefresh: (Subscriptions.Subscription) -> Unit,
    onRemove: (Subscriptions.Subscription) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SectionEyebrow(
            subscriptionDisplayName(subscription.name),
            Modifier.weight(1f).padding(bottom = 0.dp),
            count = count,
        )
        Box {
            IconButton(onClick = onMenuToggle) {
                Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.sub_group_refresh))
            }
            PremiumDropdownMenu(expanded = menuOpen, onDismissRequest = onMenuDismiss) {
                PremiumMenuItem(
                    text = stringResource(
                        R.string.sub_group_refresh_named,
                        subscriptionDisplayName(subscription.name),
                    ),
                    index = 0,
                    icon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                    onClick = { onMenuDismiss(); onRefresh(subscription) },
                )
                PremiumMenuItem(
                    text = stringResource(
                        R.string.sub_group_remove_named,
                        subscriptionDisplayName(subscription.name),
                    ),
                    index = 1,
                    destructive = true,
                    icon = { Icon(Icons.Filled.DeleteForever, contentDescription = null) },
                    onClick = { onMenuDismiss(); onRemove(subscription) },
                )
            }
        }
    }
}

/**
 * v1.0.21, Feature C: the batch test card - gradient progress, the honest
 * "X of Y · Z healthy" counter, and one button that starts or stops the
 * sweep. The label says TCP so nobody mistakes it for a tunnel test.
 * v1.0.24: folds to its header like the import card, and pops itself open
 * while a sweep runs (the parent passes expanded = open || running).
 */
@Composable
private fun BatchTestCard(
    progress: ProfileTester.Progress,
    totalCount: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    onRun: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    fastestName: String? = null,
    fastestMs: Long? = null,
    onPickFastest: () -> Unit = {},
) {
    val headerInteraction = remember { MutableInteractionSource() }
    val chevron by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = motionSpec(rememberReducedMotion(), stiffness = 520f),
        label = "batchChevron",
    )
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.premiumEdge(RoundedCornerShape(32.dp)).animateContentSize(
            animationSpec = androidx.compose.animation.core.spring(
                dampingRatio = 0.9f,
                stiffness = 380f,
            ),
        ),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
        // v1.0.22: the title, the hint and the button used to share ONE row,
        // so on a narrow screen the Persian words shattered letter by letter
        // (the worst defect on the Locations screenshot). The card now splits
        // in two rows: the headline keeps its full width, the hint wraps
        // freely beside the button.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .softPressed(headerInteraction, pressedScale = 0.975f)
                .clickable(interactionSource = headerInteraction, indication = null, onClick = onToggle),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.batch_title),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                )
                if (!progress.running && totalCount > 0) {
                    Text(
                        text = stringResource(R.string.batch_idle_hint, totalCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (progress.running) {
                Text(
                    text = stringResource(
                        R.string.batch_progress_fmt,
                        progress.done,
                        progress.total,
                        progress.okCount,
                    ),
                    style = AetherTextStyles.dataSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Icon(
                Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.graphicsLayer { rotationZ = chevron },
            )
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = expanded,
            enter = accordionEnter(),
            exit = accordionExit(),
        ) {
            Column {
                Spacer(Modifier.height(8.dp))
                // FlowRow, not Row: the pick-fastest + test-all pair must
                // wrap on a narrow phone instead of compressing Persian.
                androidx.compose.foundation.layout.FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (progress.running) {
                        Button(onClick = onCancel, shape = RoundedCornerShape(50), modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.batch_cancel))
                        }
                    } else {
                        // Fastest measured config, one tap to select it.
                        // Selection only - connecting still has to prove
                        // real traffic through the tunnel.
                        if (fastestName != null && fastestMs != null) {
                            Button(
                                onClick = onPickFastest,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Icon(
                                    Icons.Filled.Speed,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.batch_pick_fastest))
                            }
                        }
                        Button(
                            onClick = onRun,
                            enabled = totalCount > 0,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.batch_run))
                        }
                    }
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = !progress.running && fastestName != null && fastestMs != null,
                    enter = accordionEnter(),
                    exit = accordionExit(),
                ) {
                    Text(
                        text = stringResource(
                            R.string.batch_fastest_fmt,
                            fastestName.orEmpty(),
                            fastestMs ?: 0L,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp)
                            .softPopOnChange(key = fastestName to fastestMs, scale = 1.04f),
                    )
                }
                if (progress.running && progress.total > 0) {
                    Spacer(Modifier.height(10.dp))
                    // The gradient progress bar: primary into tertiary over the
                    // surface track, 6dp tall with 3dp corners. v1.0.24: the
                    // fill GLIDES to its new width instead of stepping.
                    val fraction by androidx.compose.animation.core.animateFloatAsState(
                        targetValue = (progress.done.toFloat() / progress.total.toFloat()).coerceIn(0.02f, 1f),
                        animationSpec = androidx.compose.animation.core.spring(
                            dampingRatio = 1f,
                            stiffness = 220f,
                        ),
                        label = "batchFill",
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            // The sweep is alive: one light band rides the
                            // track while probes run (capped clock).
                            .livelyShimmer(enabled = progress.running, bandAlpha = 0.14f),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(fraction)
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(
                                    androidx.compose.ui.graphics.Brush.horizontalGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.primary,
                                            MaterialTheme.colorScheme.tertiary,
                                        ),
                                    ),
                                ),
                        )
                    }
                }
            }
        }
    }
}
    }

/** Manual repository: paste any subscription/repository link; format
 *  (plain / base64 / Clash YAML, GitHub blob or raw) is auto-detected,
 *  configs become usable, and the source can be updated/deleted. */
@Composable
internal fun AddRepositoryDialog(
    busy: Boolean,
    onDismiss: () -> Unit,
    onAdd: (name: String, url: String) -> Unit,
    readOnlyFields: Boolean = false,
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        AddRepositoryDialogContent(busy, onDismiss, onAdd, readOnlyFields)
    }
}

@Composable
internal fun AddRepositoryDialogContent(
    busy: Boolean,
    onDismiss: () -> Unit,
    onAdd: (name: String, url: String) -> Unit,
    readOnlyFields: Boolean = false,
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
    ) {
        Column(
            Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.repo_add_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                stringResource(R.string.repo_add_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                readOnly = readOnlyFields,
                shape = RoundedCornerShape(20.dp),
                label = { Text(stringResource(R.string.repo_name_label)) },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                singleLine = true,
                readOnly = readOnlyFields,
                shape = RoundedCornerShape(20.dp),
                label = { Text(stringResource(R.string.repo_url_label)) },
                placeholder = { Text("https://github.com/…/sub.txt", style = AetherTextStyles.dataSmall) },
                textStyle = AetherTextStyles.dataSmall.copy(
                    textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.material3.TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel))
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { onAdd(name.trim(), url.trim()) },
                    enabled = !busy && url.isNotBlank(),
                    shape = RoundedCornerShape(50),
                ) { Text(stringResource(R.string.repo_add_action)) }
            }
        }
    }
}
