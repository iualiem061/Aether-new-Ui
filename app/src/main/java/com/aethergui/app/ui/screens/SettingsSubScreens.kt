package com.aethergui.app.ui.screens

import com.aethergui.app.ui.components.premiumSheenOnce

import com.aethergui.app.ui.components.premiumEdge

import android.content.Intent
import com.aethergui.app.ui.motion.softPressed
import androidx.compose.animation.togetherWith
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.clickable
import com.aethergui.app.ui.motion.AnimatedSection
import com.aethergui.app.ui.motion.softListItem
import com.aethergui.app.ui.motion.softAppear
import com.aethergui.app.ui.motion.softPopOnChange
import com.aethergui.app.ui.motion.motionSpec
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.components.AetherSwitch
import com.aethergui.app.ui.components.AetherAlertDialog
import com.aethergui.app.ui.motion.accordionEnter
import com.aethergui.app.ui.motion.accordionExit
import android.provider.Settings as AndroidSettings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.KeyboardArrowDown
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import com.aethergui.app.R
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.SmartBypass
import com.aethergui.app.core.SplitMode
import com.aethergui.app.core.TrafficMode
import com.aethergui.app.ui.components.FloatingTitleBar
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
 * The per-app picker, v1.0.16 edition.
 *
 * The layout now follows the same card law as the rest of the app:
 *  - the two modes are equal-width selection cards (64dp tall, one accent
 *    border on the chosen one) instead of two cramped segments;
 *  - every app row is the same height with the same paddings, so the list
 *    reads as one clean ledger;
 *  - the launcher inventory runs off the main thread inside its own
 *    try/catch AND falls back to an honest empty list, so no device
 *    quirk (a themed label that throws, a stuck PackageManager) can ever
 *    throw the person out of the screen again.
 *
 * The Iranian-apps assist keeps both layers: the one-tap "add all installed
 * Iranian apps" button and the automatic re-detect at every connect.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SplitTunnelScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
    var search by rememberSaveable { mutableStateOf("") }
    // Off-thread launcher inventory; null = still scanning. The producer is
    // armoured end to end: anything unexpected settles as an empty list
    // instead of a crash (the "entering split tunneling throws me out" bug).
    val apps by produceState<List<com.aethergui.app.core.AppEntry>?>(
        initialValue = null,
        key1 = Unit,
    ) {
        value = runCatching {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                SmartBypass.installedApps(context)
            }
        }.getOrDefault(emptyList())
    }
    val list = apps ?: emptyList<com.aethergui.app.core.AppEntry>()
    val filtered = list.filter {
        it.label.contains(search, true) || it.packageName.contains(search, true)
    }

    Column(Modifier.fillMaxSize()) {
        // v1.0.19: the round floating title bar, like every other page.
        FloatingTitleBar(
            title = stringResource(R.string.split_title),
            leading = {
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
        // Leak honesty: whichever mode is picked, apps outside the
        // tunnel go direct with the real IP. Say it where the choice
        // is made, not only in a report.
        Text(
            text = stringResource(R.string.split_leak_warning),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )

        // v1.0.16: the two modes as proper selection cards - equal width,
        // equal height, the chosen one in the accent, the quiet one plain.
        // Radio semantics stay: exactly one mode can be active.
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ModeCard(
                title = stringResource(R.string.split_mode_blacklist),
                selected = settings.splitMode == SplitMode.BLACKLIST,
                onClick = { ConnectionManager.settings.update { s -> s.copy(splitMode = SplitMode.BLACKLIST) } },
                modifier = Modifier.weight(1f),
            )
            ModeCard(
                title = stringResource(R.string.split_mode_whitelist),
                selected = settings.splitMode == SplitMode.WHITELIST,
                onClick = { ConnectionManager.settings.update { s -> s.copy(splitMode = SplitMode.WHITELIST) } },
                modifier = Modifier.weight(1f),
            )
        }

        // v1.0.15: the Iranian-apps assist. The smart toggle re-detects at
        // every connect; the button is the one-tap manual sweep. Both are
        // additive - they never remove a person's own choices.
        Surface(
            shape = RoundedCornerShape(32.dp),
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
                    AetherSwitch(
                        checked = settings.smartIranianBypass,
                        enabled = settings.splitMode == SplitMode.BLACKLIST,
                        onCheckedChange = { on ->
                            ConnectionManager.settings.update { s -> s.copy(smartIranianBypass = on) }
                        },
                    )
                }
                TextButton(
                    onClick = {
                        // v1.0.16: the sweep leaves the main thread too; a big
                        // drawer on an old phone has no business freezing the
                        // tap that started it.
                        scope.launch {
                            val added = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                SmartBypass.addIranianToBypass(context)
                            }
                            android.widget.Toast.makeText(
                                context,
                                context.getString(
                                    if (added > 0) R.string.split_iranian_added else R.string.split_iranian_zero,
                                    added,
                                ),
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        }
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
            shape = RoundedCornerShape(50),
            placeholder = { Text(stringResource(R.string.split_search)) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        )
        Text(
            text = stringResource(R.string.split_selected, settings.splitPackages.size),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        LazyColumn(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (apps == null) {
                // The PackageManager scan can take a beat on older devices;
                // shimmer rows say "working", not "broken".
                items(6) { _ ->
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .livelyShimmer(),
                    ) {}
                }
            } else if (filtered.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.split_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            } else {
                items(filtered.size, key = { filtered[it].packageName }) { index ->
                    val app = filtered[index]
                    val checked = app.packageName in settings.splitPackages
                    val iranian = SmartBypass.isIranian(app)
                    val rowColor by animateColorAsState(
                        targetValue = if (checked) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        label = "splitRowColor",
                    )
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = rowColor,
                        modifier = Modifier
                            .animateItem(
                                fadeInSpec = tween(160),
                                placementSpec = androidx.compose.animation.core.spring(
                                    dampingRatio = 1f,
                                    stiffness = 420f,
                                ),
                                fadeOutSpec = tween(120),
                            )
                            .fillMaxWidth()
                            .clickable {
                                val next = settings.splitPackages.toMutableSet()
                                if (checked) next -= app.packageName else next += app.packageName
                                ConnectionManager.settings.update { st -> st.copy(splitPackages = next) }
                            },
                    ) {
                        Row(
                            Modifier
                                .heightIn(min = 64.dp)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    app.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    app.packageName,
                                    style = com.aethergui.app.ui.theme.AetherTextStyles.ltrDataSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (iranian) {
                                Spacer8()
                                StatusBadge(
                                    text = stringResource(R.string.split_iranian_badge),
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                            }
                            Box {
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
            item { androidx.compose.foundation.layout.Spacer(Modifier.height(16.dp)) }
        }
    }
}

/**
 * One mode card of the split picker: a fixed 64dp seat, the title on its
 * own single line, a small radio dot that fills when chosen. The accent
 * border belongs to the chosen card alone, so the eye finds the answer
 * before it reads the words.
 */
@Composable
private fun ModeCard(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val borderColor by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.surfaceContainerHighest,
        label = "splitModeBorder",
    )
    val bg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.surfaceContainerLow,
        label = "splitModeBg",
    )
    val modeInteraction = androidx.compose.runtime.remember {
        androidx.compose.foundation.interaction.MutableInteractionSource()
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(32.dp),
        color = bg,
        border = androidx.compose.foundation.BorderStroke(1.5.dp, borderColor),
        interactionSource = modeInteraction,
        modifier = modifier.heightIn(min = 76.dp)
            .premiumEdge(RoundedCornerShape(32.dp), strength = if (selected) 0f else 1f)
            .premiumSheenOnce(RoundedCornerShape(32.dp), key = selected)
            .softPressed(modeInteraction, pressedScale = 0.97f),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .size(18.dp)
                    .softPopOnChange(key = selected, scale = 1.25f)
                    .clip(CircleShape)
                    .background(
                        if (selected) MaterialTheme.colorScheme.onPrimary
                        else androidx.compose.ui.graphics.Color.Transparent,
                    )
                    .border(
                        width = 2.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape,
                    ),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.Bold else null,
                color = if (selected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurface,
            )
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
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp),
    ) {
        FloatingTitleBar(
            title = stringResource(R.string.group_hotspot),
            leading = {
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
                AetherSwitch(
                    checked = settings.socksBindAll,
                    onCheckedChange = { on ->
                        ConnectionManager.settings.update { s -> s.copy(socksBindAll = on) }
                    },
                )
            }

            Surface(
                shape = RoundedCornerShape(32.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().softAppear(delayMillis = 30, rise = 8.dp),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.hotspot_ip),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    AnimatedContent(
                        targetState = if (settings.socksBindAll) {
                            (address ?: stringResource(R.string.hotspot_no_address)) + ":" + port
                        } else {
                            stringResource(R.string.hotspot_need_bind)
                        },
                        transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(110)) },
                        label = "hotspotAddress",
                    ) { current ->
                        Text(
                            text = current,
                            style = com.aethergui.app.ui.theme.AetherTextStyles.numeralSmall,
                        )
                    }
                    AnimatedSection(visible = settings.socksBindAll && address != null) {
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
                shape = RoundedCornerShape(32.dp),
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
            // v1.0.23, the user's ask: each device family gets its own
            // collapsible guide card, every step rendered as a STANDARD QUOTE
            // (the accent bar + quiet slab) - precise, numbered, readable.
            GuideCard(
                title = stringResource(R.string.hotspot_guide_android_title),
                steps = stringResource(R.string.hotspot_steps_android, port).split("\n"),
            )
            GuideCard(
                title = stringResource(R.string.hotspot_guide_ios_title),
                steps = stringResource(R.string.hotspot_steps_ios, port).split("\n"),
            )
            GuideCard(
                title = stringResource(R.string.hotspot_guide_pc_title),
                steps = stringResource(R.string.hotspot_steps_pc, port).split("\n"),
            )
        }
    }

    if (showQr && address != null) {
        AetherAlertDialog(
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

/**
 * v1.0.23: one collapsible device guide - the header answers a tap, every
 * step is a STANDARD QUOTE row (a slim accent bar on the leading edge, like
 * a blockquote) with its own number inside the localized string. Expanded by
 * default: a person opening this screen came here for the steps.
 */
@Composable
private fun GuideCard(title: String, steps: List<String>) {
    var open by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(true) }
    val chevron by animateFloatAsState(
        targetValue = if (open) 180f else 0f,
        animationSpec = motionSpec(rememberReducedMotion(), stiffness = 520f),
        label = "guideChevron",
    )
    androidx.compose.material3.Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
            .premiumEdge(RoundedCornerShape(32.dp))
            .premiumSheenOnce(RoundedCornerShape(32.dp), key = open),
    ) {
        Column {
            val guideInteraction = remember {
                androidx.compose.foundation.interaction.MutableInteractionSource()
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .softPressed(guideInteraction, pressedScale = 0.985f)
                    .clickable(
                        interactionSource = guideInteraction,
                        indication = null,
                    ) { open = !open }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmallEmphasized,
                    )
                    Text(
                        text = stringResource(R.string.hotspot_guide_steps_fmt, steps.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { open = !open }) {
                    Icon(
                        Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(22.dp)
                            .graphicsLayer { rotationZ = chevron },
                    )
                }
            }
            AnimatedVisibility(
                visible = open,
                enter = accordionEnter(),
                exit = accordionExit(),
            ) {
                Column(
                    Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    steps.filter { it.isNotBlank() }.forEachIndexed { index, step ->
                        Row(Modifier.height(IntrinsicSize.Min).softListItem(index, stepMillis = 28)) {
                            // The quote bar: the leading accent edge that makes
                            // every step read as a cited instruction.
                            Box(
                                Modifier
                                    .width(3.dp)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = step,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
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
        // v1.0.19: the round floating title bar, like every other page.
        FloatingTitleBar(
            title = stringResource(R.string.args_editor),
            leading = {
                SoftIconButton(
                    onClick = onBack,
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.close),
                )
            },
        )
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .softAppear(rise = 10.dp),
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.profile_extra_args)) },
                supportingText = { Text(stringResource(R.string.args_editor_hint)) },
                minLines = 5,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = stringResource(R.string.args_flags_count, parsed.size),
                style = com.aethergui.app.ui.theme.AetherTextStyles.ltrDataSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp).softPopOnChange(key = parsed.size, scale = 1.08f),
            )
            Text(
                text = "aether " + parsed.joinToString(" "),
                style = com.aethergui.app.ui.theme.AetherTextStyles.ltrDataSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            val argsSaveInteraction = remember {
                androidx.compose.foundation.interaction.MutableInteractionSource()
            }
            androidx.compose.material3.Button(
                interactionSource = argsSaveInteraction,
                onClick = {
                    ConnectionManager.settings.update { s -> s.copy(argsExtra = text.trim()) }
                    onBack()
                },
                shape = RoundedCornerShape(50),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.onSurface,
                    contentColor = MaterialTheme.colorScheme.background,
                ),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(top = 12.dp)
                    .softPressed(argsSaveInteraction, pressedScale = 0.97f),
            ) {
                Text(stringResource(R.string.save))
            }
        }
    }
}
