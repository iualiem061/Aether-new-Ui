@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.aethergui.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import com.aethergui.app.ui.motion.motionSpec
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.components.AetherSwitch
import com.aethergui.app.ui.components.premiumEdge
import com.aethergui.app.ui.motion.accordionEnter
import com.aethergui.app.ui.motion.accordionExit
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.R
import com.aethergui.app.core.ConfigLimits
import com.aethergui.app.core.Countries
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.Ech
import com.aethergui.app.core.IpScanner
import com.aethergui.app.core.IpVersion
import com.aethergui.app.core.Method
import com.aethergui.app.core.methodLabel
import com.aethergui.app.core.Noize
import com.aethergui.app.core.Opener
import com.aethergui.app.core.Profile
import com.aethergui.app.core.ScanMode
import com.aethergui.app.core.SniPresets
import com.aethergui.app.core.TorBridges
import com.aethergui.app.core.XrayFingerprint
import com.aethergui.app.core.XraySecurity
import com.aethergui.app.core.XrayTransport
import com.aethergui.app.core.chainableTcp
import com.aethergui.app.core.masqueCarrier
import com.aethergui.app.core.masqueFamily
import com.aethergui.app.core.routeFamily
import com.aethergui.app.core.torFamily
import com.aethergui.app.core.wgFamily
import com.aethergui.app.core.xrayFamily
import com.aethergui.app.ui.components.MethodAvatar
import com.aethergui.app.ui.components.DropdownGroupHeader
import com.aethergui.app.ui.components.DropdownOption
import com.aethergui.app.ui.components.Flag
import com.aethergui.app.ui.components.SectionEyebrow
import com.aethergui.app.ui.components.SelectionField
import com.aethergui.app.ui.components.SelectedCheck
import com.aethergui.app.ui.motion.softFloat
import com.aethergui.app.ui.motion.softPopOnChange
import com.aethergui.app.ui.motion.softPressed
import com.aethergui.app.ui.motion.softSpring
import com.aethergui.app.ui.theme.AetherTextStyles
import com.aethergui.app.util.Format
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalConfiguration
import java.util.Locale
import java.util.UUID

/** Which pane of the profile editor sheet is showing. */
private enum class EditorPane { FORM, COUNTRY, SCANNER, SNI }

/** v1.0.22: the "no chain / direct" key of the protocol-combination picker. */
private const val CHAIN_NONE = "__direct__"

/**
 * Bottom-sheet capture pattern, rebuilt around dropdowns: every multi-choice
 * option is a single tidy field, options are grouped into titled sections and
 * the exit-country picker / endpoint scanner swap in as second panes.
 */
@Composable
fun ProfileEditorSheet(
    initial: Profile?,
    onDismiss: () -> Unit,
    onSave: (Profile) -> Unit,
    // v1.0.22, the protocol-combination option: the saved configs a chain
    // hop can be picked from (the caller passes the live list; empty keeps
    // the picker out when no other config exists).
    profiles: List<Profile> = emptyList(),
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
    var fragmentSize by remember { mutableStateOf((initial?.fragmentSize ?: 0).toString()) }
    var fragmentDelay by remember { mutableStateOf((initial?.fragmentDelay ?: 0).toString()) }
    var ech by remember { mutableStateOf(initial?.ech ?: Ech.OFF) }
    var extraArgs by remember { mutableStateOf(initial?.extraArgs ?: "") }
    var ipVersion by remember { mutableStateOf(initial?.ipVersion ?: IpVersion.V4) }
    var opener by remember { mutableStateOf(initial?.opener ?: Opener.AUTO) }
    var tunnelDns by remember { mutableStateOf(initial?.tunnelDns ?: "") }
    var handshakeVia by remember { mutableStateOf(initial?.handshakeVia ?: "") }
    var upstreamProxy by remember { mutableStateOf(initial?.upstreamProxy ?: "") }
    var torBridges by remember { mutableStateOf(initial?.torBridges ?: TorBridges.AUTO) }
    var keepaliveSecs by remember { mutableStateOf((initial?.keepaliveSecs ?: 0).toString()) }
    var validateSecs by remember { mutableStateOf((initial?.validateSecs ?: 0).toString()) }
    var reconnectSecs by remember { mutableStateOf((initial?.reconnectSecs ?: 0).toString()) }
    var tlsGroups by remember { mutableStateOf(initial?.tlsGroups ?: "") }
    var echDns by remember { mutableStateOf(initial?.echDns ?: "") }
    var wiwOuter by remember { mutableStateOf(initial?.wiwOuter ?: "") }
    var wiwInner by remember { mutableStateOf(initial?.wiwInner ?: "") }
    var mimOuter by remember { mutableStateOf(initial?.mimOuter ?: "") }
    var mimInner by remember { mutableStateOf(initial?.mimInner ?: "") }
    // v1.0.15, from PattNG's AetherKeys: custom registration API + Psiphon region.
    var apiAddress by remember { mutableStateOf(initial?.apiAddress ?: "") }
    var apiSni by remember { mutableStateOf(initial?.apiSni ?: "") }
    var apiHost by remember { mutableStateOf(initial?.apiHost ?: "") }
    var psiphonRegion by remember { mutableStateOf(initial?.psiphonRegion ?: "") }
    // v1.0.17: the core's in-tunnel routing lists (--route-block/--route-direct).
    var routeBlock by remember { mutableStateOf(initial?.routeBlock ?: "") }
    var routeDirect by remember { mutableStateOf(initial?.routeDirect ?: "") }
    // v1.0.20, injected from PattNG: the Xray engine fields (VLESS/Trojan/VMess).
    var xrayAddress by remember { mutableStateOf(initial?.xrayAddress ?: "") }
    var xrayPort by remember { mutableStateOf(if ((initial?.xrayPort ?: 0) > 0) (initial?.xrayPort ?: 0).toString() else "") }
    var xrayId by remember { mutableStateOf(initial?.xrayId ?: "") }
    var xrayFlow by remember { mutableStateOf(initial?.xrayFlow ?: "") }
    var xrayCipher by remember { mutableStateOf(initial?.xrayCipher ?: "auto") }
    var xraySecurity by remember { mutableStateOf(initial?.xraySecurity ?: XraySecurity.AUTO) }
    var xrayTransport by remember { mutableStateOf(initial?.xrayTransport ?: XrayTransport.TCP) }
    var xraySni by remember { mutableStateOf(initial?.xraySni ?: "") }
    var xrayHost by remember { mutableStateOf(initial?.xrayHost ?: "") }
    var xrayPath by remember { mutableStateOf(initial?.xrayPath ?: "") }
    var xrayFp by remember { mutableStateOf(initial?.xrayFp ?: XrayFingerprint.CHROME) }
    var xrayAlpn by remember { mutableStateOf(initial?.xrayAlpn ?: "") }
    var xrayCipherSuites by remember { mutableStateOf(initial?.xrayCipherSuites ?: "") }
    var xrayPbk by remember { mutableStateOf(initial?.xrayPbk ?: "") }
    var xraySid by remember { mutableStateOf(initial?.xraySid ?: "") }
    var xraySpx by remember { mutableStateOf(initial?.xraySpx ?: "") }
    var xrayInsecure by remember { mutableStateOf(initial?.xrayInsecure ?: false) }
    // v1.0.22: the Hysteria2 obfs pair rides along read-only (the bundled core
    // does not speak salamander, but the share link stays lossless).
    var xrayObfs by remember { mutableStateOf(initial?.xrayObfs ?: "") }
    var xrayObfsPassword by remember { mutableStateOf(initial?.xrayObfsPassword ?: "") }
    // v1.0.22, the protocol-combination option: the profile id this config
    // tunnels through (standard Xray proxySettings chaining); "" = direct.
    var chainPick by remember { mutableStateOf(initial?.chainProfileId ?: "") }
    // Per-config limits: blank/0 = unlimited. The text round-trips the
    // stored values exactly (ConfigLimits), so an untouched save is
    // never read as a limit change that would reset spent bytes.
    var validityHoursText by remember {
        mutableStateOf(ConfigLimits.formatHoursInput(initial?.validityHours ?: 0.0))
    }
    var volumeGbText by remember {
        mutableStateOf(ConfigLimits.formatGbInput(initial?.volumeLimitBytes ?: 0L))
    }
    var ztTeam by remember { mutableStateOf(initial?.zeroTrustTeam ?: "") }
    var ztEmail by remember { mutableStateOf(initial?.zeroTrustAccessEmail ?: "") }
    var ztToken by remember { mutableStateOf(initial?.zeroTrustAccessToken ?: "") }
    var ztId by remember { mutableStateOf(initial?.zeroTrustClientId ?: "") }
    var ztSecret by remember { mutableStateOf(initial?.zeroTrustClientSecret ?: "") }
    var ztGateway by remember { mutableStateOf(initial?.zeroTrustGateway ?: false) }
    var advancedCore by remember { mutableStateOf(initial?.tlsAdvanced ?: "") }
    var adv_torBridgeLines by remember { mutableStateOf(initial?.torBridgeLines ?: "") }
    var adv_torRelays by remember { mutableStateOf(initial?.torRelays ?: "") }
    var adv_torRelayPorts by remember { mutableStateOf(initial?.torRelayPorts ?: "") }
    var adv_psiphonMode by remember { mutableStateOf(initial?.psiphonMode ?: "") }
    var adv_psiphonCdnIps by remember { mutableStateOf(initial?.psiphonCdnIps ?: "") }
    var adv_psiphonCdnSni by remember { mutableStateOf(initial?.psiphonCdnSni ?: "") }
    var adv_psiphonCdnSets by remember { mutableStateOf(initial?.psiphonCdnSets ?: "") }
    var adv_psiphonServerEntries by remember { mutableStateOf(initial?.psiphonServerEntries ?: "") }
    var adv_psiphonConfigJson by remember { mutableStateOf(initial?.psiphonConfigJson ?: "") }
    var adv_logLevel by remember { mutableStateOf(initial?.logLevel ?: "") }
    var adv_perfProfile by remember { mutableStateOf(initial?.perfProfile ?: "") }
    var adv_echDomain by remember { mutableStateOf(initial?.echDomain ?: "") }
    var adv_h2Peer by remember { mutableStateOf(initial?.h2Peer ?: "") }
    var adv_goolPeer by remember { mutableStateOf(initial?.goolPeer ?: "") }
    var adv_wgPeer by remember { mutableStateOf(initial?.wgPeer ?: "") }
    var adv_torHttpPort by remember { mutableStateOf((initial?.torHttpPort ?: 0).toString()) }
    var adv_psiphonHttpPort by remember { mutableStateOf((initial?.psiphonHttpPort ?: 0).toString()) }
    var adv_httpProxyPort by remember { mutableStateOf((initial?.httpProxyPort ?: 0).toString()) }
    var adv_exitLocSecs by remember { mutableStateOf((initial?.exitLocSecs ?: 0).toString()) }
    var adv_statsSecs by remember { mutableStateOf((initial?.statsSecs ?: 0).toString()) }
    var adv_tlsVerify by remember { mutableStateOf(initial?.tlsVerify ?: false) }
    var adv_insecure by remember { mutableStateOf(initial?.insecure ?: false) }
    var adv_noProfileRetry by remember { mutableStateOf(initial?.noProfileRetry ?: false) }
    var adv_noQuicV2 by remember { mutableStateOf(initial?.noQuicV2 ?: false) }

    // ---------------------------------------------------------- compatibility --
    // v1.0.11: the editor never shows a flag the chosen method cannot carry.
    // The core docs are explicit about which options belong to which family,
    // so the UI reflects exactly that matrix - a config built here is a
    // compatible config by construction.
    val carrier = method.masqueCarrier
    val wgFamily = method.wgFamily
    val routeFamily = method.routeFamily
    val h2Allowed = carrier
    val handshakeAllowed = routeFamily && !h2 && ipVersion != IpVersion.V6
    val xray = method.xrayFamily

    // Switching methods resets whatever the old method was carrying that the
    // new one cannot (or folds it onto its recommended default), so a stale
    // value can never silently ride along in the saved profile.
    LaunchedEffect(method) {
        // v1.0.20: the Xray family has no endpoint scan, no exit policy and
        // no WARP handshake - clear the aether-only picks on entry.
        if (xray) {
            if (peer.isNotBlank()) peer = ""
            if (exitLoc.isNotBlank()) exitLoc = ""
            if (handshakeVia.isNotBlank()) handshakeVia = ""
            if (sni.isNotBlank()) sni = ""
        }
        if (!method.masqueCarrier) {
            if (h2) h2 = false
            if (fragment) fragment = false
            if (ech != Ech.OFF) ech = Ech.OFF
            if (sni.isNotBlank()) sni = ""
            if (opener != Opener.AUTO) opener = Opener.AUTO
        }
        if (!method.routeFamily) {
            if (exitLoc.isNotBlank()) exitLoc = ""
            if (handshakeVia.isNotBlank()) handshakeVia = ""
        } else {
            // v1.0.19: the exit picks ride along on a method switch, verbatim:
            // the picker lists every country (badged with the protocol that
            // reaches it) and the connect-time guard refuses only a list
            // nothing can satisfy, so the editor never rewrites a choice.
            val sanitized = Countries.sanitizeExitLoc(method, exitLoc)
            if (sanitized != exitLoc.trim().uppercase(Locale.US)) exitLoc = sanitized
        }
        // Tor's bridge policy rides along only with Tor.
        if (!method.torFamily && torBridges != TorBridges.AUTO) torBridges = TorBridges.AUTO
        if (method != Method.GOOL && nat64.isNotBlank()) nat64 = ""
        if (!wgFamily && keepaliveSecs != "0") keepaliveSecs = "0"
        if (method != Method.MASQUE) {
            if (validateSecs != "0") validateSecs = "0"
            if (reconnectSecs != "0") reconnectSecs = "0"
        }
        if (method != Method.GOOL_CLASSIC) {
            if (wiwOuter.isNotBlank()) wiwOuter = ""
            if (wiwInner.isNotBlank()) wiwInner = ""
        }
        if (method != Method.MIM) {
            if (mimOuter.isNotBlank()) mimOuter = ""
            if (mimInner.isNotBlank()) mimInner = ""
        }
        // v1.0.22: a chain pick only rides a TCP-stream Xray method - switch
        // to anything else (or to hysteria2) and the chain clears itself.
        if (!method.chainableTcp && chainPick.isNotBlank()) chainPick = ""
        // Noise profiles are family-bound (core guide): firewall/gfw/off for
        // the MASQUE family, balanced/aggressive/light/off for WireGuard's.
        val allowedNoize = if (method.masqueFamily) {
            setOf(Noize.OFF, Noize.FIREWALL, Noize.GFW)
        } else {
            setOf(Noize.OFF, Noize.LIGHT, Noize.BALANCED, Noize.AGGRESSIVE)
        }
        if (noize !in allowedNoize) {
            noize = if (method.masqueFamily) Noize.FIREWALL else Noize.BALANCED
        }
    }

    val nameError = name.isBlank()
    val peerError = peer.isNotBlank() && !Regex("^\\S+:\\d+$").matches(peer.trim())
    val xrayPortValue = xrayPort.toIntOrNull() ?: 0
    val xrayPortError = xray && xrayPort.isNotBlank() && (xrayPortValue < 1 || xrayPortValue > 65535)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
        containerColor = MaterialTheme.colorScheme.background,
        modifier = Modifier.imePadding(),
    ) {
        val reducedPane = rememberReducedMotion()
        val rtlPane = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
        AnimatedContent(
            targetState = pane,
            transitionSpec = {
                if (reducedPane) {
                    fadeIn(tween(90)) togetherWith fadeOut(tween(90))
                } else {
                    val forward = (targetState.ordinal > initialState.ordinal) != rtlPane
                    (fadeIn(tween(200)) + slideInHorizontally(
                        motionSpec(false, stiffness = 420f),
                    ) { if (forward) it / 8 else -it / 8 } +
                        scaleIn(
                            initialScale = 0.98f,
                            animationSpec = motionSpec(false, stiffness = 420f),
                        )) togetherWith
                        (fadeOut(tween(130)) + slideOutHorizontally(tween(200)) {
                            if (forward) -it / 8 else it / 8
                        })
                }
            },
            label = "editor-pane",
        ) { currentPane ->
            when (currentPane) {
                EditorPane.FORM -> Column(
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        AnimatedContent(
                            targetState = method,
                            transitionSpec = {
                                (fadeIn(tween(160)) + scaleIn(
                                    initialScale = 0.88f,
                                    animationSpec = motionSpec(false, stiffness = 520f),
                                )) togetherWith
                                    (fadeOut(tween(110)) + scaleOut(
                                        targetScale = 0.88f,
                                        animationSpec = tween(110),
                                    ))
                            },
                            label = "editorMethodAvatar",
                        ) { currentMethod ->
                            MethodAvatar(currentMethod, 60.dp)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(if (initial == null) R.string.add_profile else R.string.edit_profile),
                                style = MaterialTheme.typography.headlineSmallEmphasized,
                            )
                            AnimatedContent(
                                targetState = method.methodLabel,
                                transitionSpec = {
                                    fadeIn(tween(160)) togetherWith fadeOut(tween(110))
                                },
                                label = "editorMethodLabel",
                            ) { label ->
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.profile_name)) },
                        singleLine = true,
                        isError = nameError,
                        supportingText = { if (nameError) Text(stringResource(R.string.profiles_missing_name)) },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // -- Limits ------------------------------------------------------
                    // Per-config expiry duration + volume cap, for every
                    // method. Blank/0 = unlimited; enforcement lives in
                    // ConnectionManager (block before connect, cut while
                    // connected), the verdicts in ConfigLimits.
                    SectionEyebrow(stringResource(R.string.group_editor_limits))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedTextField(
                            value = validityHoursText,
                            onValueChange = { input ->
                                validityHoursText = input.filter { c ->
                                    c.isDigit() || c == '.' || c == ',' || c == '٫'
                                }.take(12)
                            },
                            label = { Text(stringResource(R.string.editor_validity_hours)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = volumeGbText,
                            onValueChange = { input ->
                                volumeGbText = input.filter { c ->
                                    c.isDigit() || c == '.' || c == ',' || c == '٫'
                                }.take(12)
                            },
                            label = { Text(stringResource(R.string.editor_volume_gb)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Text(
                        text = stringResource(R.string.editor_limits_hint) +
                            if ((initial?.limitUsedBytes ?: 0L) > 0L) {
                                " · " + stringResource(
                                    R.string.config_limit_used,
                                    Format.bytes(initial?.limitUsedBytes ?: 0L),
                                )
                            } else {
                                ""
                            },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    // -- Connection ------------------------------------------------
                    SectionEyebrow(stringResource(R.string.group_editor_connection))

                    SelectionField(
                        label = stringResource(R.string.profile_method),
                        selectedKey = method.name,
                        options = listOf(
                            DropdownOption(
                                Method.MASQUE.name,
                                stringResource(R.string.method_masque),
                                stringResource(R.string.method_masque_hint),
                            ),
                            DropdownOption(
                                Method.WG.name,
                                stringResource(R.string.method_wg),
                                stringResource(R.string.method_wg_hint),
                            ),
                            DropdownOption(
                                Method.GOOL.name,
                                stringResource(R.string.method_gool),
                                stringResource(R.string.method_gool_hint),
                            ),
                            DropdownOption(
                                Method.GOOL_CLASSIC.name,
                                stringResource(R.string.method_gool_classic),
                                stringResource(R.string.method_gool_classic_hint),
                            ),
                            DropdownOption(
                                Method.MIM.name,
                                stringResource(R.string.method_mim),
                                stringResource(R.string.method_mim_hint),
                            ),
                            DropdownOption(
                                Method.TOR.name,
                                stringResource(R.string.method_tor),
                                stringResource(R.string.method_tor_hint),
                            ),
                            DropdownOption(Method.TOR_ONLY.name, stringResource(R.string.method_tor_only), stringResource(R.string.method_tor_only_hint)),
                            DropdownOption(Method.TOR_REVERSE.name, stringResource(R.string.method_tor_reverse), stringResource(R.string.method_tor_reverse_hint)),
                            DropdownOption(
                                Method.PSIPHON.name,
                                stringResource(R.string.method_psiphon),
                                stringResource(R.string.method_psiphon_hint),
                            ),
                            DropdownOption(
                                Method.PSIPHON_ONLY.name,
                                stringResource(R.string.method_psiphon_only),
                                stringResource(R.string.method_psiphon_only_hint),
                            ),
                            DropdownOption(Method.PSIPHON_REVERSE.name, stringResource(R.string.method_psiphon_reverse), stringResource(R.string.method_psiphon_reverse_hint)),
                            DropdownOption(Method.ZERO_TRUST.name, stringResource(R.string.method_zero_trust), stringResource(R.string.method_zero_trust_hint)),
                            DropdownOption(
                                Method.VLESS.name,
                                stringResource(R.string.method_vless),
                                stringResource(R.string.method_vless_hint),
                            ),
                            DropdownOption(
                                Method.TROJAN.name,
                                stringResource(R.string.method_trojan),
                                stringResource(R.string.method_trojan_hint),
                            ),
                            DropdownOption(
                                Method.VMESS.name,
                                stringResource(R.string.method_vmess),
                                stringResource(R.string.method_vmess_hint),
                            ),
                            // v1.0.22: the "every protocol" pass - the Xray
                            // family grows by the two the providers actually
                            // hand out next.
                            DropdownOption(
                                Method.SS.name,
                                stringResource(R.string.method_ss),
                                stringResource(R.string.method_ss_hint),
                            ),
                            DropdownOption(
                                Method.HYSTERIA2.name,
                                stringResource(R.string.method_hysteria2),
                                stringResource(R.string.method_hysteria2_hint),
                            ),
                        ),
                        onSelect = { key -> method = Method.valueOf(key) },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // -- v1.0.25, the built-in trio as ONE clean dropdown ---------
                    // The user's redesign: no "free methods" headline, no "no
                    // server no subscription" copy - just the three names the
                    // person knows (Psiphon / Tor / WARP) as a dropdown exactly
                    // like the connection-method field above it, PLUS a manual
                    // combination entry that opens two chained pickers ("this
                    // method + that method") and applies the combination the
                    // core genuinely supports - nothing fake is offered.
                    BuiltInMethodPicker(
                        method = method,
                        onPick = { picked, label ->
                            method = picked
                            if (picked == Method.PSIPHON_ONLY) exitLoc = ""
                            // A blank name gets the pick's own - the person
                            // saves in one tap, tuning stays possible.
                            if (name.isBlank()) name = label
                        },
                    )


                    if (method == Method.ZERO_TRUST) {
                        SectionEyebrow(stringResource(R.string.method_zero_trust))
                        OutlinedTextField(ztTeam,{ztTeam=it},label={Text(stringResource(R.string.zt_team))},singleLine=true,modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(ztEmail,{ztEmail=it},label={Text(stringResource(R.string.zt_email))},singleLine=true,modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(ztToken,{ztToken=it},label={Text(stringResource(R.string.zt_token))},singleLine=true,visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(ztId,{ztId=it},label={Text(stringResource(R.string.zt_client_id))},singleLine=true,modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(ztSecret,{ztSecret=it},label={Text(stringResource(R.string.zt_client_secret))},singleLine=true,visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth())
                        SwitchRow(stringResource(R.string.zt_gateway), ztGateway) { ztGateway = it }
                        if (ztTeam.isBlank() || (ztEmail.isBlank() && ztToken.isBlank() && (ztId.isBlank() || ztSecret.isBlank()))) {
                            Text(stringResource(R.string.zt_invalid), color = MaterialTheme.colorScheme.error)
                        }
                    }
                    // -- v1.0.20, the Xray server section (PattNG injection) ------
                    if (xray) {
                        SectionEyebrow(stringResource(R.string.group_editor_xray))
                        OutlinedTextField(
                            value = xrayAddress,
                            onValueChange = { xrayAddress = it },
                            label = { Text(stringResource(R.string.xray_server)) },
                            supportingText = { Text(stringResource(R.string.xray_server_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = xrayPort,
                            onValueChange = { xrayPort = it.filter(Char::isDigit).take(5) },
                            label = { Text(stringResource(R.string.xray_port)) },
                            singleLine = true,
                            isError = xrayPortError,
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = xrayId,
                            onValueChange = { xrayId = it },
                            label = {
                                Text(
                                    stringResource(
                                        if (method == Method.TROJAN || method == Method.SS || method == Method.HYSTERIA2) {
                                            R.string.xray_password
                                        } else {
                                            R.string.xray_id
                                        },
                                    ),
                                )
                            },
                            supportingText = { Text(stringResource(R.string.xray_id_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (method == Method.VLESS) {
                            OutlinedTextField(
                                value = xrayFlow,
                                onValueChange = { xrayFlow = it },
                                label = { Text(stringResource(R.string.xray_flow)) },
                                supportingText = { Text(stringResource(R.string.xray_flow_hint)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (method == Method.VMESS) {
                            SelectionField(
                                label = stringResource(R.string.xray_cipher),
                                selectedKey = xrayCipher,
                                options = listOf(
                                    DropdownOption("auto", "auto", stringResource(R.string.xray_cipher_hint)),
                                    DropdownOption("none", "none", stringResource(R.string.xray_cipher_hint)),
                                    DropdownOption("zero", "zero", stringResource(R.string.xray_cipher_hint)),
                                    DropdownOption("aes-128-gcm", "aes-128-gcm", stringResource(R.string.xray_cipher_hint)),
                                    DropdownOption("chacha20-poly1305", "chacha20-poly1305", stringResource(R.string.xray_cipher_hint)),
                                ),
                                onSelect = { xrayCipher = it },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        // v1.0.22: Shadowsocks picks its AEAD/2022 cipher -
                        // the same field the share link parser fills.
                        if (method == Method.SS) {
                            SelectionField(
                                label = stringResource(R.string.ss_method_label),
                                selectedKey = xrayCipher,
                                options = listOf(
                                    "aes-256-gcm", "aes-128-gcm", "chacha20-ietf-poly1305",
                                    "xchacha20-ietf-poly1305", "2022-blake3-aes-128-gcm",
                                    "2022-blake3-aes-256-gcm", "2022-blake3-chacha20-poly1305",
                                ).map { m -> DropdownOption(m, m, stringResource(R.string.ss_method_hint)) },
                                onSelect = { xrayCipher = it },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        // v1.0.22: the VLESS/Trojan/VMess stream stack -
                        // Shadowsocks and Hysteria2 carry no security/
                        // transport choices of their own.
                        if (method == Method.VLESS || method == Method.TROJAN || method == Method.VMESS) {
                            SelectionField(
                                label = stringResource(R.string.xray_security),
                                selectedKey = xraySecurity.name,
                                options = listOf(
                                    DropdownOption(XraySecurity.AUTO.name, stringResource(R.string.xray_sec_auto), stringResource(R.string.xray_sec_auto_hint)),
                                    DropdownOption(XraySecurity.TLS.name, stringResource(R.string.xray_sec_tls), stringResource(R.string.xray_sec_tls_hint)),
                                    DropdownOption(XraySecurity.REALITY.name, stringResource(R.string.xray_sec_reality), stringResource(R.string.xray_sec_reality_hint)),
                                    DropdownOption(XraySecurity.NONE.name, stringResource(R.string.xray_sec_none), stringResource(R.string.xray_sec_none_hint)),
                                ),
                                onSelect = { xraySecurity = XraySecurity.valueOf(it) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            SelectionField(
                                label = stringResource(R.string.xray_transport),
                                selectedKey = xrayTransport.name,
                                options = listOf(
                                    DropdownOption(XrayTransport.TCP.name, stringResource(R.string.xray_trans_tcp), stringResource(R.string.xray_trans_tcp_hint)),
                                    DropdownOption(XrayTransport.WS.name, stringResource(R.string.xray_trans_ws), stringResource(R.string.xray_trans_ws_hint)),
                                    DropdownOption(XrayTransport.GRPC.name, stringResource(R.string.xray_trans_grpc), stringResource(R.string.xray_trans_grpc_hint)),
                                ),
                                onSelect = { xrayTransport = XrayTransport.valueOf(it) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = xraySni,
                                onValueChange = { xraySni = it },
                                label = { Text(stringResource(R.string.xray_sni)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (xrayTransport == XrayTransport.WS) {
                                OutlinedTextField(
                                    value = xrayHost,
                                    onValueChange = { xrayHost = it },
                                    label = { Text(stringResource(R.string.xray_host)) },
                                    supportingText = { Text(stringResource(R.string.xray_host_hint)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (xrayTransport != XrayTransport.TCP) {
                                OutlinedTextField(
                                    value = xrayPath,
                                    onValueChange = { xrayPath = it },
                                    label = { Text(stringResource(R.string.xray_path)) },
                                    supportingText = { Text(stringResource(R.string.xray_path_hint)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (xraySecurity == XraySecurity.TLS || xraySecurity == XraySecurity.REALITY || xraySecurity == XraySecurity.AUTO) {
                                SelectionField(
                                    label = stringResource(R.string.xray_fp),
                                    selectedKey = xrayFp.name,
                                    options = listOf(
                                        DropdownOption(XrayFingerprint.NONE.name, stringResource(R.string.xray_fp_none), stringResource(R.string.xray_fp_none_hint)),
                                        DropdownOption(XrayFingerprint.CHROME.name, "Chrome", ""),
                                        DropdownOption(XrayFingerprint.FIREFOX.name, "Firefox", ""),
                                        DropdownOption(XrayFingerprint.SAFARI.name, "Safari", ""),
                                        DropdownOption(XrayFingerprint.IOS.name, "iOS", ""),
                                        DropdownOption(XrayFingerprint.ANDROID.name, "Android", ""),
                                        DropdownOption(XrayFingerprint.EDGE.name, "Edge", ""),
                                        DropdownOption(XrayFingerprint.RANDOM.name, stringResource(R.string.xray_fp_random), ""),
                                        DropdownOption(XrayFingerprint.RANDOMIZED.name, stringResource(R.string.xray_fp_randomized), ""),
                                    ),
                                    onSelect = { xrayFp = XrayFingerprint.valueOf(it) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (xraySecurity == XraySecurity.TLS || (xraySecurity == XraySecurity.AUTO && xrayPbk.isBlank())) {
                                OutlinedTextField(
                                    value = xrayAlpn,
                                    onValueChange = { xrayAlpn = it },
                                    label = { Text(stringResource(R.string.xray_alpn)) },
                                    supportingText = { Text(stringResource(R.string.xray_alpn_hint)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                // v1.0.20 (PattNG): the TLS cipher suite list.
                                OutlinedTextField(
                                    value = xrayCipherSuites,
                                    onValueChange = { xrayCipherSuites = it },
                                    label = { Text(stringResource(R.string.xray_cipher_suites)) },
                                    supportingText = { Text(stringResource(R.string.xray_cipher_suites_hint)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(stringResource(R.string.xray_insecure), style = MaterialTheme.typography.bodyLarge)
                                        Text(
                                            stringResource(R.string.xray_insecure_hint),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    AetherSwitch(checked = xrayInsecure, onCheckedChange = { xrayInsecure = it })
                                }
                            }
                            if (xraySecurity == XraySecurity.REALITY || (xraySecurity == XraySecurity.AUTO && xrayPbk.isNotBlank())) {
                                OutlinedTextField(
                                    value = xrayPbk,
                                    onValueChange = { xrayPbk = it },
                                    label = { Text(stringResource(R.string.xray_pbk)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = xraySid,
                                    onValueChange = { xraySid = it },
                                    label = { Text(stringResource(R.string.xray_sid)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = xraySpx,
                                    onValueChange = { xraySpx = it },
                                    label = { Text(stringResource(R.string.xray_spx)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        // v1.0.22: Hysteria2 = QUIC + TLS with password
                        // auth; SNI and the trust-any switch are the only
                        // knobs, exactly what the share link carries.
                        if (method == Method.HYSTERIA2) {
                            OutlinedTextField(
                                value = xraySni,
                                onValueChange = { xraySni = it },
                                label = { Text(stringResource(R.string.xray_sni)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(R.string.xray_insecure), style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        stringResource(R.string.xray_insecure_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                AetherSwitch(checked = xrayInsecure, onCheckedChange = { xrayInsecure = it })
                            }
                            if (xrayObfs.isNotBlank()) {
                                Text(
                                    text = stringResource(R.string.hy2_obfs_note, xrayObfs),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                        }

                        // v1.0.22, the protocol-combination option (the standard
                        // way): any TCP-stream config (VLESS/Trojan/VMess/SS) may
                        // dial THROUGH another saved config - the documented Xray
                        // proxySettings chaining, no custom tricks. Hysteria2 stays
                        // out (QUIC cannot ride a TCP hop) and a chained config is
                        // never offered as a hop, one layer like Xray's dialerProxy.
                        if (method.chainableTcp) {
                            val chainCandidates = profiles.filter {
                                it.id != (initial?.id ?: "") &&
                                    it.method.chainableTcp &&
                                    it.chainProfileId.isBlank() &&
                                    it.xrayAddress.isNotBlank() && it.xrayPort > 0
                            }
                            SelectionField(
                                label = stringResource(R.string.editor_chain_label),
                                selectedKey = chainPick.takeIf { pick ->
                                    chainCandidates.any { it.id == pick }
                                } ?: CHAIN_NONE,
                                options = listOf(
                                    DropdownOption(
                                        CHAIN_NONE,
                                        stringResource(R.string.editor_chain_none),
                                        stringResource(R.string.editor_chain_none_hint),
                                    ),
                                ) + chainCandidates.map { hp ->
                                    DropdownOption(
                                        hp.id,
                                        "${hp.name} — ${hp.method.methodLabel}",
                                        "${hp.xrayAddress}:${hp.xrayPort}",
                                    )
                                },
                                onSelect = { key -> chainPick = if (key == CHAIN_NONE) "" else key },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                text = stringResource(R.string.editor_chain_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            // v1.0.23, the user's ask: the combination may also be
                            // composed BY HAND - same standard Xray proxySettings
                            // chaining, but the hop is typed here instead of being
                            // picked from saved configs. Applying builds a real
                            // saved profile ("Hop · VLESS" ...), which keeps it
                            // testable, shareable and visible in the configs list.
                            var manualOpen by remember { mutableStateOf(false) }
                            var manualProto by remember { mutableStateOf(Method.VLESS) }
                            var manualAddr by remember { mutableStateOf("") }
                            var manualPort by remember { mutableStateOf("") }
                            var manualId by remember { mutableStateOf("") }
                            var manualSni by remember { mutableStateOf("") }
                            val manualChevron by androidx.compose.animation.core.animateFloatAsState(
                                targetValue = if (manualOpen) 180f else 0f,
                                animationSpec = motionSpec(
                                    rememberReducedMotion(), stiffness = 520f,
                                ),
                                label = "manualChainChevron",
                            )
                            Surface(
                                onClick = { manualOpen = !manualOpen },
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(32.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                tonalElevation = 0.dp,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.AccountTree,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.editor_chain_manual),
                                            style = MaterialTheme.typography.bodyLarge,
                                        )
                                        Text(
                                            text = stringResource(R.string.editor_chain_manual_hint),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Icon(
                                        Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.graphicsLayer { rotationZ = manualChevron },
                                    )
                                }
                            }
                            androidx.compose.animation.AnimatedVisibility(
                                visible = manualOpen,
                                enter = accordionEnter(),
                                exit = accordionExit(),
                            ) {
                                Column(
                                    Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    SelectionField(
                                        label = stringResource(R.string.editor_chain_manual_proto),
                                        selectedKey = manualProto.name,
                                        options = listOf(
                                            Method.VLESS, Method.TROJAN, Method.VMESS, Method.SS,
                                        ).map { m ->
                                            DropdownOption(m.name, m.methodLabel, null)
                                        },
                                        onSelect = { key ->
                                            manualProto = Method.valueOf(key)
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedTextField(
                                            value = manualAddr,
                                            onValueChange = { manualAddr = it },
                                            label = { Text(stringResource(R.string.editor_chain_manual_addr)) },
                                            singleLine = true,
                                            modifier = Modifier.weight(1.6f),
                                        )
                                        OutlinedTextField(
                                            value = manualPort,
                                            onValueChange = { manualPort = it.filter { ch -> ch.isDigit() }.take(5) },
                                            label = { Text(stringResource(R.string.editor_chain_manual_port)) },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    OutlinedTextField(
                                        value = manualId,
                                        onValueChange = { manualId = it },
                                        label = { Text(stringResource(R.string.editor_chain_manual_id)) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    OutlinedTextField(
                                        value = manualSni,
                                        onValueChange = { manualSni = it },
                                        label = { Text(stringResource(R.string.editor_chain_manual_sni)) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    val manualReady = manualAddr.trim().isNotBlank() &&
                                        (manualPort.toIntOrNull() ?: 0) in 1..65535 &&
                                        manualId.trim().isNotBlank()
                                    // Resolved OUTSIDE the click handler: stringResource is
                                    // a composable call and may not run inside onClick.
                                    val hopName = stringResource(
                                        R.string.editor_chain_manual_name,
                                        manualProto.methodLabel,
                                    )
                                    TextButton(
                                        enabled = manualReady,
                                        onClick = {
                                            val hop = Profile(
                                                id = java.util.UUID.randomUUID().toString(),
                                                name = hopName,
                                                method = manualProto,
                                                xrayAddress = manualAddr.trim(),
                                                xrayPort = manualPort.toIntOrNull() ?: 0,
                                                xrayId = manualId.trim(),
                                                xraySni = manualSni.trim(),
                                                xrayFp = XrayFingerprint.CHROME,
                                            )
                                            ConnectionManager.profiles.upsert(hop)
                                            chainPick = hop.id
                                            manualOpen = false
                                            manualAddr = ""
                                            manualPort = ""
                                            manualId = ""
                                            manualSni = ""
                                        },
                                    ) {
                                        Text(stringResource(R.string.editor_chain_manual_apply))
                                    }
                                }
                            }
                        }
                    }

                    // Psiphon-only picks its own endpoint; a peer and a scan
                    // mode have nothing to say to it. Same for the Xray family:
                    // the server IS the endpoint (v1.0.20).
                    if (method != Method.PSIPHON_ONLY && !xray) {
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
                        SelectionField(
                            label = stringResource(R.string.profile_scan_mode),
                            selectedKey = scanMode.name,
                            options = listOf(
                                DropdownOption(
                                    ScanMode.TURBO.name,
                                    stringResource(R.string.scan_turbo),
                                    stringResource(R.string.scan_turbo_hint),
                                ),
                                DropdownOption(
                                    ScanMode.BALANCED.name,
                                    stringResource(R.string.scan_balanced),
                                    stringResource(R.string.scan_balanced_hint),
                                ),
                                DropdownOption(
                                    ScanMode.THOROUGH.name,
                                    stringResource(R.string.scan_thorough),
                                    stringResource(R.string.scan_thorough_hint),
                                ),
                                DropdownOption(
                                    ScanMode.VERIFIED.name,
                                    stringResource(R.string.scan_verified),
                                    stringResource(R.string.scan_verified_hint),
                                ),
                                DropdownOption(
                                    ScanMode.IRONCLAD.name,
                                    stringResource(R.string.scan_ironclad),
                                    stringResource(R.string.scan_ironclad_hint),
                                ),
                            ),
                            onSelect = { key -> scanMode = ScanMode.valueOf(key) },
                            supportingText = stringResource(R.string.profile_scan_mode_hint),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    // Tor bridge policy (v1.0.12): the one big core flag the
                    // editor never surfaced. The core judges on its own by
                    // default; on a strict line the person can go straight to
                    // bridges - or insist on plain Tor forever.
                    if (method.torFamily) {
                        SelectionField(
                            label = stringResource(R.string.tor_bridges),
                            selectedKey = torBridges.name,
                            options = listOf(
                                DropdownOption(
                                    TorBridges.AUTO.name,
                                    stringResource(R.string.tor_bridges_auto),
                                    stringResource(R.string.tor_bridges_auto_hint),
                                ),
                                DropdownOption(
                                    TorBridges.BRIDGES_FIRST.name,
                                    stringResource(R.string.tor_bridges_first),
                                    stringResource(R.string.tor_bridges_first_hint),
                                ),
                                DropdownOption(
                                    TorBridges.OFF.name,
                                    stringResource(R.string.tor_bridges_off),
                                    stringResource(R.string.tor_bridges_off_hint),
                                ),
                            ),
                            onSelect = { key -> torBridges = TorBridges.valueOf(key) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    SelectionField(
                        label = stringResource(R.string.editor_ip_version),
                        selectedKey = ipVersion.name,
                        options = listOf(
                            DropdownOption(IpVersion.V4.name, stringResource(R.string.ip_v4), stringResource(R.string.ip_v4_hint)),
                            DropdownOption(IpVersion.V6.name, stringResource(R.string.ip_v6), stringResource(R.string.ip_v6_hint)),
                            DropdownOption(IpVersion.BOTH.name, stringResource(R.string.ip_both), stringResource(R.string.ip_both_hint)),
                        ),
                        onSelect = { key -> ipVersion = IpVersion.valueOf(key) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    // v1.0.20: the field above is aether-only (it steers the
                    // core's --ip scan); the Xray family dials a fixed server.

                    // -- Identity & SNI ---------------------------------------------
                    if (carrier) {
                        SectionEyebrow(stringResource(R.string.group_editor_identity))
                        // The tested-name picker opens as its own pane, not a popup:
                        // the old popup menu is what crashed the app inside the
                        // bottom sheet, and a pane also gives the grouped names
                        // room for their notes.
                        Box(Modifier.fillMaxWidth()) {
                            val sniInteraction = remember { MutableInteractionSource() }
                            OutlinedTextField(
                                value = sni.ifBlank { stringResource(R.string.sni_auto) },
                                onValueChange = {},
                                readOnly = true,
                                singleLine = true,
                                label = { Text(stringResource(R.string.sni_suggestions)) },
                                supportingText = { Text(stringResource(R.string.sni_suggestions_hint)) },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            // Transparent tap layer on top: a read-only field
                            // swallows taps itself, so a plain clickable on its
                            // modifier would never fire.
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .clickable(
                                        interactionSource = sniInteraction,
                                        indication = null,
                                    ) { pane = EditorPane.SNI },
                            )
                        }
                        OutlinedTextField(
                            value = sni,
                            onValueChange = { sni = it },
                            label = { Text(stringResource(R.string.profile_sni)) },
                            supportingText = { Text(stringResource(R.string.profile_sni_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        // Handshake opener: only meaningful for the masque
                        // family on HTTP/3, so it hides while --h2 is on.
                        if (!h2) {
                            SelectionField(
                                label = stringResource(R.string.editor_opener),
                                selectedKey = opener.name,
                                options = listOf(
                                    DropdownOption(Opener.AUTO.name, stringResource(R.string.opener_auto), stringResource(R.string.opener_auto_hint)),
                                    DropdownOption(Opener.STUN.name, stringResource(R.string.opener_stun), stringResource(R.string.opener_stun_hint)),
                                    DropdownOption(Opener.QUIC_V2.name, stringResource(R.string.opener_quicv2), stringResource(R.string.opener_quicv2_hint)),
                                    DropdownOption(Opener.OFF.name, stringResource(R.string.opener_off), stringResource(R.string.opener_off_hint)),
                                ),
                                onSelect = { key -> opener = Opener.valueOf(key) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    // -- Exit route ---------------------------------------------------
                    // Only the route family (MASQUE/gool/mim) negotiates its
                    // exit country; tor and psiphon pick their own.
                    if (routeFamily) {
                        SectionEyebrow(stringResource(R.string.group_editor_route))
                        Box(Modifier.fillMaxWidth()) {
                        val interaction = remember { MutableInteractionSource() }
                        val exitLabel = when {
                            exitLoc.isBlank() -> stringResource(R.string.exit_loc_auto)
                            exitLoc.startsWith("!") -> stringResource(R.string.exit_loc_foreign_short)
                            else -> {
                                // v1.1.1: firstOrNull - exitLoc like "," (imported
                                // backup/QR payload) used to throw
                                // NoSuchElementException on editor open.
                                val codes = exitLoc.split(',').map { it.trim().uppercase(Locale.US) }.filter { it.isNotEmpty() }
                                val firstCode = codes.firstOrNull() ?: "IR"
                                val first = Countries.displayName(firstCode, LocalConfiguration.current.locales[0])
                                if (codes.size > 1) "$first (+${codes.size - 1})" else "$first · $firstCode"
                            }
                        }
                        OutlinedTextField(
                            value = exitLabel,
                            onValueChange = {},
                            readOnly = true,
                            singleLine = true,
                            leadingIcon = {
                                // The three seats: a GLOBE for "automatic"
                                // (the core picks the exit itself), a globe
                                // in the accent for "!IR" (anywhere but
                                // here is not one country), the flag of the
                                // chosen country otherwise.
                                when {
                                    exitLoc.isBlank() -> Icon(
                                        Icons.Rounded.Public,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.softFloat(amplitude = 2.dp, periodMillis = 3600),
                                    )
                                    exitLoc.startsWith("!") -> Icon(
                                        Icons.Rounded.Public,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                    else -> Flag(
                                        exitLoc.filter { c -> c.isLetter() }.take(2),
                                        Modifier.size(26.dp, 18.dp),
                                    )
                                }
                            },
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
                    Text(
                        text = stringResource(R.string.profile_exit_loc_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (method == Method.GOOL) {
                        SelectionField(
                            label = stringResource(R.string.profile_nat64),
                            selectedKey = nat64,
                            options = (listOf("") + Countries.NAT64_CHOICES).map { c ->
                                DropdownOption(
                                    c,
                                    if (c.isEmpty()) stringResource(R.string.nat64_off) else c,
                                )
                            },
                            onSelect = { nat64 = it },
                            leadingIcon = if (nat64.isNotEmpty()) {
                                { Flag(nat64, Modifier.size(22.dp, 16.dp)) }
                            } else {
                                null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    } // route family

                    // -- Obfuscation --------------------------------------------------
                    SectionEyebrow(stringResource(R.string.group_editor_obfuscation))
                    // The core guide binds noise profiles to a family:
                    // firewall/gfw/off for MASQUE-style hops, and
                    // balanced/aggressive/light/off for WireGuard ones. Only
                    // the ones the chosen method actually accepts are offered,
                    // with the family's recommended default first.
                    val noizeOptions = if (method.masqueFamily) {
                        listOf(
                            Triple(Noize.FIREWALL, R.string.noize_firewall, R.string.noize_firewall_hint),
                            Triple(Noize.GFW, R.string.noize_gfw, R.string.noize_gfw_hint),
                            Triple(Noize.OFF, R.string.noize_off, R.string.noize_off_hint),
                        )
                    } else {
                        listOf(
                            Triple(Noize.BALANCED, R.string.noize_balanced, R.string.noize_balanced_hint),
                            Triple(Noize.AGGRESSIVE, R.string.noize_aggressive, R.string.noize_aggressive_hint),
                            Triple(Noize.LIGHT, R.string.noize_light, R.string.noize_light_hint),
                            Triple(Noize.OFF, R.string.noize_off, R.string.noize_off_hint),
                        )
                    }
                    SelectionField(
                        label = stringResource(R.string.profile_noize),
                        selectedKey = noize.name,
                        options = noizeOptions.map { (n, label, hint) ->
                            DropdownOption(n.name, stringResource(label), stringResource(hint))
                        },
                        onSelect = { key -> noize = Noize.valueOf(key) },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (h2Allowed) {
                        SelectionField(
                            label = stringResource(R.string.profile_carrier),
                            selectedKey = if (h2) "H2" else "H3",
                            options = listOf(
                                DropdownOption("H3", stringResource(R.string.carrier_h3), stringResource(R.string.carrier_h3_hint)),
                                DropdownOption("H2", stringResource(R.string.carrier_h2), stringResource(R.string.carrier_h2_hint)),
                            ),
                            onSelect = { h2 = it == "H2" },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (carrier) {
                        SwitchRow(stringResource(R.string.profile_fragment), fragment) { fragment = it }
                    }
                    if (fragment) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = fragmentSize,
                                onValueChange = { fragmentSize = it.filter(Char::isDigit).take(4) },
                                label = { Text(stringResource(R.string.fragment_size)) },
                                supportingText = { Text(stringResource(R.string.fragment_size_hint)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = fragmentDelay,
                                onValueChange = { fragmentDelay = it.filter(Char::isDigit).take(4) },
                                label = { Text(stringResource(R.string.fragment_delay)) },
                                supportingText = { Text(stringResource(R.string.fragment_delay_hint)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    if (method != Method.WG && method != Method.GOOL_CLASSIC) {
                        SelectionField(
                            label = stringResource(R.string.profile_ech),
                            selectedKey = ech.name,
                            options = listOf(
                                DropdownOption(Ech.OFF.name, stringResource(R.string.ech_off), stringResource(R.string.ech_off_hint)),
                                DropdownOption(Ech.AUTO.name, stringResource(R.string.ech_auto), stringResource(R.string.ech_auto_hint)),
                            ),
                            onSelect = { key -> ech = Ech.valueOf(key) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    // -- Advanced -------------------------------------------------------
                    // v1.0.12: the advanced block folds shut behind its own
                    // title button - the editor opens tidy, and the deep core
                    // options wait one tap away.
                    EditorFold(
                        title = stringResource(R.string.editor_advanced_fold),
                        subtitle = stringResource(R.string.editor_advanced_fold_hint),
                    ) {
                        OutlinedTextField(
                            value = tunnelDns,
                            onValueChange = { tunnelDns = it },
                            label = { Text(stringResource(R.string.editor_tunnel_dns)) },
                            supportingText = { Text(stringResource(R.string.editor_tunnel_dns_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        // Core options the aether manual exposes but the old GUI
                        // never surfaced (the v1.0.9 audit): foreign-exit handshake,
                        // upstream chaining, WireGuard keepalive, MASQUE validation
                        // windows, TLS-group order, ECH resolver, pinned hops.
                        SectionEyebrow(stringResource(R.string.editor_adv_core))
                    // The foreign-exit helper: route family only, HTTP/3 only,
                    // IPv4 only - exactly the core's constraints. When the
                    // current combination cannot carry it (h2 on, or IPv6),
                    // the field explains why it is hidden instead of
                    // silently disappearing.
                    if (!handshakeAllowed) {
                        if (routeFamily) {
                            Text(
                                text = stringResource(
                                    if (h2) R.string.editor_handshake_h2 else R.string.editor_handshake_v6,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        OutlinedTextField(
                            value = handshakeVia,
                            onValueChange = { handshakeVia = it },
                            label = { Text(stringResource(R.string.editor_handshake_via)) },
                            supportingText = { Text(stringResource(R.string.editor_handshake_via_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (!xray) {
                        OutlinedTextField(
                            value = upstreamProxy,
                            onValueChange = { upstreamProxy = it },
                            label = { Text(stringResource(R.string.editor_upstream)) },
                            supportingText = { Text(stringResource(R.string.editor_upstream_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    // v1.0.15, from PattNG's AetherKeys: the registration API
                    // can be pointed at a custom frontend - address, SNI and
                    // Host - the standard trick when the stock enroll endpoint
                    // is blocked on the local line. Only the tunnel-registering
                    // methods need it (psiphon-only drops WARP entirely).
                    if (method != Method.PSIPHON_ONLY && !xray) {
                        SectionEyebrow(stringResource(R.string.editor_api_section))
                        OutlinedTextField(
                            value = apiAddress,
                            onValueChange = { apiAddress = it },
                            label = { Text(stringResource(R.string.editor_api_address)) },
                            supportingText = { Text(stringResource(R.string.editor_api_address_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = apiSni,
                            onValueChange = { apiSni = it },
                            label = { Text(stringResource(R.string.editor_api_sni)) },
                            supportingText = { Text(stringResource(R.string.editor_api_sni_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = apiHost,
                            onValueChange = { apiHost = it },
                            label = { Text(stringResource(R.string.editor_api_host)) },
                            supportingText = { Text(stringResource(R.string.editor_api_host_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    // v1.0.15, from PattNG: Psiphon's preferred exit region.
                    // v1.0.22: the free-text field became the honest PICK LIST -
                    // Psiphon answers only its own published regions, so the
                    // editor offers exactly those (plus automatic), and a typo
                    // can never again quietly become "no region".
                    if (method == Method.PSIPHON || method == Method.PSIPHON_ONLY) {
                        SelectionField(
                            label = stringResource(R.string.editor_psiphon_region),
                            selectedKey = psiphonRegion,
                            options = (listOf("") + Countries.PSIPHON_REGIONS).map { c ->
                                DropdownOption(
                                    c,
                                    if (c.isEmpty()) stringResource(R.string.psiphon_region_auto)
                                    else Countries.displayName(c, LocalConfiguration.current.locales[0]) + " \u00b7 " + c,
                                )
                            },
                            onSelect = { psiphonRegion = it },
                            supportingText = stringResource(R.string.editor_psiphon_region_hint),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    // v1.0.17: the core's in-tunnel routing lists. Block refuses
                    // a destination outright (ads, trackers); direct sends it
                    // out of the REAL interface - what banking apps, LAN
                    // services and domestic sites that reject foreign IPs need.
                    // Works for every method: the lists live inside the tunnel.
                    if (!xray) {
                        SectionEyebrow(stringResource(R.string.editor_routes_section))
                        OutlinedTextField(
                            value = routeBlock,
                            onValueChange = { routeBlock = it },
                            label = { Text(stringResource(R.string.editor_route_block)) },
                            supportingText = { Text(stringResource(R.string.editor_route_block_hint)) },
                            minLines = 1,
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = routeDirect,
                            onValueChange = { routeDirect = it },
                            label = { Text(stringResource(R.string.editor_route_direct)) },
                            supportingText = { Text(stringResource(R.string.editor_route_direct_hint)) },
                            minLines = 1,
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        // Keepalive belongs to the WireGuard family only.
                        if (wgFamily) {
                            OutlinedTextField(
                                value = keepaliveSecs,
                                onValueChange = { keepaliveSecs = it.filter(Char::isDigit).take(4) },
                                label = { Text(stringResource(R.string.editor_keepalive)) },
                                supportingText = { Text(stringResource(R.string.editor_zero_default)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        // The validation and reconnect windows are MASQUE's.
                        if (method == Method.MASQUE) {
                            OutlinedTextField(
                                value = validateSecs,
                                onValueChange = { validateSecs = it.filter(Char::isDigit).take(3) },
                                label = { Text(stringResource(R.string.editor_validate_secs)) },
                                supportingText = { Text(stringResource(R.string.editor_zero_default)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (method == Method.MASQUE) {
                            OutlinedTextField(
                                value = reconnectSecs,
                                onValueChange = { reconnectSecs = it.filter(Char::isDigit).take(3) },
                                label = { Text(stringResource(R.string.editor_reconnect_secs)) },
                                supportingText = { Text(stringResource(R.string.editor_zero_default)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (carrier && ech == Ech.AUTO) {
                            OutlinedTextField(
                                value = echDns,
                                onValueChange = { echDns = it },
                                label = { Text(stringResource(R.string.editor_ech_dns)) },
                                supportingText = { Text(stringResource(R.string.editor_zero_default)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    OutlinedTextField(
                        value = tlsGroups,
                        onValueChange = { tlsGroups = it },
                        label = { Text(stringResource(R.string.editor_tls_groups)) },
                        supportingText = { Text(stringResource(R.string.editor_tls_groups_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (method == Method.GOOL_CLASSIC) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = wiwOuter,
                                onValueChange = { wiwOuter = it },
                                label = { Text(stringResource(R.string.editor_wiw_outer)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = wiwInner,
                                onValueChange = { wiwInner = it },
                                label = { Text(stringResource(R.string.editor_wiw_inner)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    if (method == Method.MIM) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = mimOuter,
                                onValueChange = { mimOuter = it },
                                label = { Text(stringResource(R.string.editor_mim_outer)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = mimInner,
                                onValueChange = { mimInner = it },
                                label = { Text(stringResource(R.string.editor_mim_inner)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    SectionEyebrow(stringResource(R.string.advanced_core))
                    OutlinedTextField(adv_torBridgeLines,{adv_torBridgeLines=it},label={Text("torBridgeLines")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(adv_torRelays,{adv_torRelays=it},label={Text("torRelays")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(adv_torRelayPorts,{adv_torRelayPorts=it},label={Text("torRelayPorts")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(adv_psiphonMode,{adv_psiphonMode=it},label={Text("psiphonMode")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(adv_psiphonCdnIps,{adv_psiphonCdnIps=it},label={Text("psiphonCdnIps")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(adv_psiphonCdnSni,{adv_psiphonCdnSni=it},label={Text("psiphonCdnSni")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(adv_psiphonCdnSets,{adv_psiphonCdnSets=it},label={Text("psiphonCdnSets")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(adv_psiphonServerEntries,{adv_psiphonServerEntries=it},label={Text("psiphonServerEntries")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(adv_psiphonConfigJson,{adv_psiphonConfigJson=it},label={Text("psiphonConfigJson")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(adv_logLevel,{adv_logLevel=it},label={Text("logLevel")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(adv_perfProfile,{adv_perfProfile=it},label={Text("perfProfile")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(adv_echDomain,{adv_echDomain=it},label={Text("echDomain")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(adv_h2Peer,{adv_h2Peer=it},label={Text("h2Peer")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(adv_goolPeer,{adv_goolPeer=it},label={Text("goolPeer")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(adv_wgPeer,{adv_wgPeer=it},label={Text("wgPeer")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(adv_torHttpPort,{adv_torHttpPort=it.filter(Char::isDigit)},label={Text("torHttpPort")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(adv_psiphonHttpPort,{adv_psiphonHttpPort=it.filter(Char::isDigit)},label={Text("psiphonHttpPort")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(adv_httpProxyPort,{adv_httpProxyPort=it.filter(Char::isDigit)},label={Text("httpProxyPort")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(adv_exitLocSecs,{adv_exitLocSecs=it.filter(Char::isDigit)},label={Text("exitLocSecs")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(adv_statsSecs,{adv_statsSecs=it.filter(Char::isDigit)},label={Text("statsSecs")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    SwitchRow("tlsVerify", adv_tlsVerify) { adv_tlsVerify = it }
                    SwitchRow("insecure", adv_insecure) { adv_insecure = it }
                    SwitchRow("noProfileRetry", adv_noProfileRetry) { adv_noProfileRetry = it }
                    SwitchRow("noQuicV2", adv_noQuicV2) { adv_noQuicV2 = it }
                    OutlinedTextField(
                        value = advancedCore,
                        onValueChange = { advancedCore = it },
                        label = { Text(stringResource(R.string.advanced_core)) },
                        supportingText = { Text(stringResource(R.string.advanced_core_hint)) },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = extraArgs,
                        onValueChange = { extraArgs = it },
                        label = { Text(stringResource(R.string.profile_extra_args)) },
                        supportingText = { Text(stringResource(R.string.profile_extra_args_hint)) },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    } // EditorFold

                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val cancelInteraction = remember { MutableInteractionSource() }
                        val saveInteraction = remember { MutableInteractionSource() }
                        androidx.compose.material3.FilledTonalButton(
                            onClick = onDismiss,
                            interactionSource = cancelInteraction,
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                            colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                            modifier = Modifier.weight(1f).heightIn(min = 56.dp)
                                .softPressed(cancelInteraction, pressedScale = 0.96f),
                        ) {
                            Text(stringResource(R.string.cancel))
                        }
                        Button(
                            enabled = !nameError && !peerError,
                            interactionSource = saveInteraction,
                            onClick = {
                                // Per-config limits: judge against the
                                // LIVE stored profile, not the editor's
                                // opening snapshot - a connected config
                                // persists spent bytes while the editor
                                // is open, and an unrelated edit must
                                // never roll them back.
                                val freshInitial = initial?.let { opening ->
                                    profiles.firstOrNull { it.id == opening.id }
                                        ?: opening
                                }
                                val limitFields = ConfigLimits.applyEditorLimits(
                                    initial = freshInitial,
                                    validityHours = ConfigLimits.parseHours(
                                        validityHoursText,
                                    ),
                                    volumeLimitBytes = ConfigLimits.parseGbToBytes(
                                        volumeGbText,
                                    ),
                                    nowMs = System.currentTimeMillis(),
                                )
                                onSave(
                                    (initial ?: Profile(id = UUID.randomUUID().toString(), name = ""))
                                        .copy(
                                            name = name.trim(),
                                            method = method,
                                            peer = peer.trim(),
                                            sni = sni.trim(),
                                            scanMode = scanMode,
                                            nat64 = nat64.trim(),
                                            exitLoc = Countries.sanitizeExitLoc(method, exitLoc),
                                            ipVersion = ipVersion,
                                            opener = opener,
                                            tunnelDns = tunnelDns.trim(),
                                            noize = noize,
                                            h2 = h2,
                                            fragment = fragment,
                                            fragmentSize = fragmentSize.toIntOrNull() ?: 0,
                                            fragmentDelay = fragmentDelay.toIntOrNull() ?: 0,
                                            ech = ech,
                                            handshakeVia = handshakeVia.trim(),
                                            upstreamProxy = upstreamProxy.trim(),
                                            keepaliveSecs = keepaliveSecs.toIntOrNull() ?: 0,
                                            validateSecs = validateSecs.toIntOrNull() ?: 0,
                                            reconnectSecs = reconnectSecs.toIntOrNull() ?: 0,
                                            tlsGroups = tlsGroups.trim(),
                                            echDns = echDns.trim(),
                                            wiwOuter = wiwOuter.trim(),
                                            wiwInner = wiwInner.trim(),
                                            mimOuter = mimOuter.trim(),
                                            mimInner = mimInner.trim(),
                                            apiAddress = apiAddress.trim(),
                                            apiSni = apiSni.trim(),
                                            apiHost = apiHost.trim(),
                                            psiphonRegion = if (method == Method.PSIPHON || method == Method.PSIPHON_ONLY) {
                                                psiphonRegion.trim().uppercase()
                                            } else {
                                                ""
                                            },
                                            routeBlock = routeBlock.trim(),
                                            routeDirect = routeDirect.trim(),
                                            torBridges = torBridges,
                                            extraArgs = extraArgs.trim(),
                                            tlsAdvanced = advancedCore.trim(),
                                            torBridgeLines = adv_torBridgeLines.trim(),
                                            torRelays = adv_torRelays.trim(),
                                            torRelayPorts = adv_torRelayPorts.trim(),
                                            psiphonMode = adv_psiphonMode.trim(),
                                            psiphonCdnIps = adv_psiphonCdnIps.trim(),
                                            psiphonCdnSni = adv_psiphonCdnSni.trim(),
                                            psiphonCdnSets = adv_psiphonCdnSets.trim(),
                                            psiphonServerEntries = adv_psiphonServerEntries.trim(),
                                            psiphonConfigJson = adv_psiphonConfigJson.trim(),
                                            logLevel = adv_logLevel.trim(),
                                            perfProfile = adv_perfProfile.trim(),
                                            echDomain = adv_echDomain.trim(),
                                            h2Peer = adv_h2Peer.trim(),
                                            goolPeer = adv_goolPeer.trim(),
                                            wgPeer = adv_wgPeer.trim(),
                                            torHttpPort = adv_torHttpPort.toIntOrNull() ?: 0,
                                            psiphonHttpPort = adv_psiphonHttpPort.toIntOrNull() ?: 0,
                                            httpProxyPort = adv_httpProxyPort.toIntOrNull() ?: 0,
                                            exitLocSecs = adv_exitLocSecs.toIntOrNull() ?: 0,
                                            statsSecs = adv_statsSecs.toIntOrNull() ?: 0,
                                            tlsVerify = adv_tlsVerify,
                                            insecure = adv_insecure,
                                            noProfileRetry = adv_noProfileRetry,
                                            noQuicV2 = adv_noQuicV2,
                                            zeroTrustTeam = if (method == Method.ZERO_TRUST) ztTeam.trim().lowercase() else "",
                                            zeroTrustAccessEmail = if (method == Method.ZERO_TRUST) ztEmail.trim() else "",
                                            zeroTrustAccessToken = if (method == Method.ZERO_TRUST) ztToken.trim() else "",
                                            zeroTrustClientId = if (method == Method.ZERO_TRUST) ztId.trim() else "",
                                            zeroTrustClientSecret = if (method == Method.ZERO_TRUST) ztSecret.trim() else "",
                                            zeroTrustGateway = method == Method.ZERO_TRUST && ztGateway,
                                            // v1.0.20: the Xray engine fields. Cleared
                                            // for non-xray methods so a method switch
                                            // never drags a stale server along.
                                            xrayAddress = if (xray) xrayAddress.trim() else "",
                                            xrayPort = if (xray) xrayPortValue else 0,
                                            xrayId = if (xray) xrayId.trim() else "",
                                            xrayFlow = if (xray && method == Method.VLESS) xrayFlow.trim() else "",
                                            xrayCipher = if (xray && (method == Method.VMESS || method == Method.SS)) xrayCipher else "auto",
                                            // v1.0.22: the Hysteria2 pair - saved for the
                                            // family, blank for everyone else.
                                            xrayObfs = if (method == Method.HYSTERIA2) xrayObfs.trim() else "",
                                            xrayObfsPassword = if (method == Method.HYSTERIA2) xrayObfsPassword.trim() else "",
                                            xraySecurity = if (xray) xraySecurity else XraySecurity.AUTO,
                                            xrayTransport = if (xray) xrayTransport else XrayTransport.TCP,
                                            xraySni = if (xray) xraySni.trim() else "",
                                            xrayHost = if (xray) xrayHost.trim() else "",
                                            xrayPath = if (xray) xrayPath.trim() else "",
                                            xrayFp = if (xray) xrayFp else XrayFingerprint.CHROME,
                                            xrayAlpn = if (xray) xrayAlpn.trim() else "",
                                            xrayCipherSuites = if (xray) xrayCipherSuites.trim() else "",
                                            xrayPbk = if (xray) xrayPbk.trim() else "",
                                            xraySid = if (xray) xraySid.trim() else "",
                                            xraySpx = if (xray) xraySpx.trim() else "",
                                            xrayInsecure = xray && xrayInsecure,
                                            // v1.0.22: the chain hop - saved only when
                                            // the pick is still a live, eligible config;
                                            // anything stale falls back to direct.
                                            chainProfileId = if (method.chainableTcp &&
                                                chainPick != (initial?.id ?: "") &&
                                                profiles.any {
                                                    it.id == chainPick && it.method.chainableTcp &&
                                                        it.chainProfileId.isBlank()
                                                }
                                            ) {
                                                chainPick
                                            } else {
                                                ""
                                            },
                                            // Per-config limits (see the
                                            // limitFields verdict above):
                                            // unchanged limits preserve the
                                            // spent bytes and running clock.
                                            validityHours = limitFields.validityHours,
                                            volumeLimitBytes = limitFields.volumeLimitBytes,
                                            limitUsedBytes = limitFields.limitUsedBytes,
                                            limitStartedAt = limitFields.limitStartedAt,
                                        ),
                                )
                            },
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.onSurface,
                                contentColor = MaterialTheme.colorScheme.background,
                            ),
                            modifier = Modifier.weight(1f).heightIn(min = 56.dp)
                                .softPressed(saveInteraction, pressedScale = 0.96f),
                        ) {
                            Text(stringResource(R.string.save))
                        }
                    }
                }

                EditorPane.COUNTRY -> CountryPane(
                    method = method,
                    current = exitLoc,
                    onPick = { exitLoc = it },
                    onBack = { pane = EditorPane.FORM },
                )

                EditorPane.SCANNER -> ScannerPane(
                    currentPeer = peer,
                    onPick = { ip, port -> peer = "$ip:$port" },
                    onBack = { pane = EditorPane.FORM },
                )

                EditorPane.SNI -> SniPane(
                    current = sni,
                    onPick = { sni = it },
                    onBack = { pane = EditorPane.FORM },
                )
            }
        }
    }
}

/**
 * The SNI picker pane: search, an "automatic" row that clears the override,
 * then the tested names grouped by category with their notes. A check mark
 * marks the active name. Tap a row to pick it and return to the form.
 */
@Composable
private fun SniPane(
    current: String,
    onPick: (String) -> Unit,
    onBack: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val selectedDomain = SniPresets.DOMAINS.firstOrNull { it.domain.equals(current.trim(), ignoreCase = true) }?.domain

    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
            }
            Text(
                text = stringResource(R.string.sni_suggestions),
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        Text(
            text = stringResource(R.string.sni_pane_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, top = 2.dp),
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(stringResource(R.string.sni_search)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 8.dp),
        )
        val q = query.trim().lowercase(Locale.US)
        val visibleGroups = SniPresets.GROUP_ORDER.filter { group ->
            SniPresets.DOMAINS.any { it.group == group && (q.isEmpty() || it.domain.lowercase(Locale.US).contains(q)) }
        }
        LazyColumn(
            modifier = Modifier.heightIn(max = 440.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (q.isEmpty()) {
                item(key = "__auto__") {
                    SniRow(
                        title = stringResource(R.string.sni_auto),
                        subtitle = stringResource(R.string.sni_auto_hint),
                        selected = current.isBlank(),
                        onClick = { onPick("") },
                    )
                }
            }
            visibleGroups.forEach { group ->
                item(key = "header_$group") {
                    DropdownGroupHeader(
                        when (group) {
                            SniPresets.GROUP_AI -> stringResource(R.string.sni_group_ai)
                            SniPresets.GROUP_CLOUDFLARE -> stringResource(R.string.sni_group_cloudflare)
                            SniPresets.GROUP_POPULAR -> stringResource(R.string.sni_group_popular)
                            SniPresets.GROUP_STUDY -> stringResource(R.string.sni_group_study)
                            SniPresets.GROUP_IRAN -> stringResource(R.string.sni_group_iran)
                            SniPresets.GROUP_DISCORD -> stringResource(R.string.sni_group_discord)
                            else -> stringResource(R.string.sni_group_other)
                        },
                    )
                }
                items(
                    SniPresets.DOMAINS.filter {
                        it.group == group && (q.isEmpty() || it.domain.lowercase(Locale.US).contains(q))
                    },
                    key = { it.domain },
                ) { entry ->
                    SniRow(
                        title = entry.domain,
                        subtitle = entry.note?.let { stringResource(it) },
                        selected = entry.domain == selectedDomain,
                        onClick = { onPick(entry.domain) },
                    )
                }
            }
        }
        Spacer8()
    }
}

/** One pickable row inside [SniPane]. */
@Composable
private fun SniRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = AetherTextStyles.dataMedium)
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (selected) SelectedCheck()
        }
    }
}

/**
 * Exit-country picker, multi-select. The core's --exit-loc spec has two
 * shapes: "!IR" (block-list - accept any country except Iran, the
 * "foreign IP" mode) or "DE,NL,..." (allow-list - try each until one
 * answers). Tapping several countries builds the allow-list; "Foreign"
 * is exclusive with it; "automatic" clears everything.
 *
 * v1.0.18: the list offers ONLY the countries [method] can actually reach
 * (Countries.exitChoices - masque/mim get the DE helper, gool gets its
 * public NAT64 set). The full ISO list produced picks the core could only
 * refuse forever, which read as "selected one country, got another".
 */
@Composable
private fun CountryPane(
    method: Method,
    current: String,
    onPick: (String) -> Unit,
    onBack: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val locale = LocalConfiguration.current.locales[0]
    val foreign = current.startsWith("!")
    // In foreign (block-list) mode NO country is selected - without this the
    // "!IR" rule used to light the Iran row up as if it were picked.
    val selected = remember(current) {
        if (foreign) emptySet()
        else current.split(',').map { it.trim().uppercase(Locale.US) }
            .filter { it.length == 2 }.toSet()
    }
    // v1.0.22, the user's protocol-location ask: the picker is METHOD-AWARE
    // now. The countries THIS protocol can actually connect through sit at
    // the top under a drawn divider that says they connect fine; everything
    // else stays below a second divider, selectable (allow-list semantics -
    // the core tries each pick until one answers, and a fully unreachable
    // list is refused at connect time with an honest error).
    val reachable = remember(method) { Countries.exitChoices(method).toSet() }
    // Measured truth, kept apart from the static reachability list above:
    // only exits the advisor really probed on this network, landed in the
    // pinned country, and measured recently may carry the proven badge.
    val measuredRoutes by com.aethergui.app.core.Availability.routes
        .collectAsStateWithLifecycle()
    val proven = remember(measuredRoutes, method) {
        com.aethergui.app.core.ProvenRoutes.provenExits(
            measuredRoutes, method, System.currentTimeMillis(),
        )
    }
    val list = remember(query, method, proven) {
        val q = query.trim().lowercase(locale)
        fun search(codes: List<String>) =
            if (q.isEmpty()) codes
            else codes.filter { code ->
                code.lowercase(locale).contains(q) ||
                    Countries.displayName(code, locale).lowercase(locale).contains(q)
            }
        val supported = search(
            // Proven exits first; the rest keep name order. Reachable is
            // a static property of the method, proven is a measurement.
            Countries.exitChoices(method).sortedWith(
                compareByDescending<String> { it in proven }
                    .thenBy { Countries.displayName(it, locale) },
            ),
        )
        val rest = search(
            Countries.CODES.filter { it !in reachable }
                .sortedBy { Countries.displayName(it, locale) },
        )
        supported to rest
    }
    val (supported, rest) = list
    fun emit(newForeign: Boolean, codes: Set<String>) {
        onPick(
            when {
                newForeign -> "!IR"
                codes.isEmpty() -> ""
                else -> codes.joinToString(",")
            },
        )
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
        Text(
            text = stringResource(
                if (method == Method.GOOL) R.string.exit_loc_hint_gool
                else R.string.exit_loc_hint_masque
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, top = 2.dp),
        )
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
                // The automatic row, v1.0.12: a globe seat instead of the
                // empty flag frame - "let the core pick" reads as the whole
                // world, not as nothing.
                Surface(
                    onClick = { emit(false, emptySet()) },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
                    color = if (current.isBlank()) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Public,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp, 18.dp),
                        )
                        Text(
                            text = stringResource(R.string.exit_loc_auto),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        if (current.isBlank()) SelectedCheck()
                    }
                }
            }
            item(key = "__foreign__") {
                // Globe row instead of a flag: "anywhere but here" is not one country.
                Surface(
                    onClick = { emit(!foreign, emptySet()) },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
                    color = if (foreign) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Public,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp, 18.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.exit_loc_foreign),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                stringResource(R.string.exit_loc_foreign_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = "!IR",
                            style = AetherTextStyles.dataSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (foreign) SelectedCheck()
                    }
                }
            }
            if (supported.isNotEmpty()) {
                item(key = "__supported__") {
                    // The user's line: one drawn rule that says these
                    // locations connect fine with the chosen protocol.
                    SectionDivider(
                        label = stringResource(
                            R.string.exit_loc_supported,
                            method.methodLabel,
                        ),
                    )
                }
            }
            items(supported, key = { "s" + it }) { code ->
                val isOn = selected.contains(code)
                CountryRow(
                    code = code,
                    title = Countries.displayName(code, locale),
                    protocols = Countries.exitProtocols(code),
                    emphasize = method,
                    proven = code in proven,
                    selected = isOn,
                    onClick = { emit(false, if (isOn) selected - code else selected + code) },
                )
            }
            if (rest.isNotEmpty()) {
                item(key = "__others__") {
                    SectionDivider(label = stringResource(R.string.exit_loc_others))
                }
            }
            items(rest, key = { "o" + it }) { code ->
                val isOn = selected.contains(code)
                CountryRow(
                    code = code,
                    title = Countries.displayName(code, locale),
                    protocols = Countries.exitProtocols(code),
                    emphasize = method,
                    proven = code in proven,
                    selected = isOn,
                    onClick = { emit(false, if (isOn) selected - code else selected + code) },
                )
            }
        }
        Spacer8()
    }
}

/**
 * v1.0.22: the section line the user drew in their ask - one small label and
 * a hairline that stretches to the panel's edge, with a soft grow-in so the
 * split reads as intentional, not as a stray border.
 */
@Composable
private fun SectionDivider(label: String) {
    val grow = remember { androidx.compose.animation.core.Animatable(0f) }
    val reduced = com.aethergui.app.ui.motion.rememberReducedMotion()
    LaunchedEffect(Unit) {
        if (reduced) {
            grow.snapTo(1f)
        } else {
            grow.animateTo(
                1f,
                androidx.compose.animation.core.tween(320),
            )
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .graphicsLayer {
                    val appear = grow.value
                    scaleX = 0.25f + 0.75f * appear
                    alpha = 0.5f + 0.5f * appear
                }
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        )
    }
}

/**
 * v1.0.19: the protocol badge - the tunnel(s) that actually reach this
 * country, printed on the row ("mark the protocol that connects to this
 * location"). A country without a badge is still selectable; the hint above
 * the list explains what happens then.
 */
@Composable
private fun MethodBadge(label: String, strong: Boolean = false) {
    Surface(
        shape = androidx.compose.foundation.shape.CircleShape,
        color = if (strong) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.primaryContainer
        },
    ) {
        Text(
            text = label,
            style = AetherTextStyles.dataSmall,
            color = if (strong) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onPrimaryContainer
            },
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun CountryRow(
    code: String,
    title: String,
    protocols: List<Method>,
    selected: Boolean,
    /** v1.0.22: the method being edited - its badge fills so "which
     *  protocol connects here" reads at a glance. */
    emphasize: Method? = null,
    /** True only for a measured, fresh, correctly-landed exit. */
    proven: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            Modifier.heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Flag(code, Modifier.size(26.dp, 18.dp))
            Column(Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.bodyLarge)
                if (proven) {
                    Text(
                        text = stringResource(R.string.exit_loc_proven),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (protocols.isNotEmpty()) {
                    Row(
                        Modifier.padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        protocols.forEach { m ->
                            MethodBadge(m.methodLabel, strong = m == emphasize)
                        }
                    }
                }
            }
            if (code.isNotBlank()) {
                Text(
                    text = code,
                    style = AetherTextStyles.dataSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (selected) {
                SelectedCheck()
            }
        }
    }
}

/**
 * Endpoint scanner pane: preset Cloudflare ranges or a custom CIDR, live
 * latency-sorted findings. The address already used as the peer is marked
 * with a filled container and a check so the choice is visible.
 */
@Composable
private fun ScannerPane(
    currentPeer: String,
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
    val currentIp = currentPeer.substringBefore(':')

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

        IpScanner.PRESETS.forEach { preset ->
            val selected = presetCidr == preset.cidr && rangeSpec == preset.cidr
            Surface(
                onClick = {
                    presetCidr = preset.cidr
                    rangeSpec = preset.cidr
                },
                shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
                color = if (selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = preset.label,
                        style = AetherTextStyles.dataMedium,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) SelectedCheck()
                }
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
                        // v1.1.1: guarded - parseRange inside startScan throws
                        // on a malformed spec; the editor stays up instead.
                        runCatching {
                            job?.cancelAndJoin()
                            job = IpScanner.startScan(scope, rangeSpec, port)
                        }.onFailure {
                            runCatching { com.aethergui.app.core.CrashGuard.record("ip-scanner", it) }
                        }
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
                    val picked = hit.ip == currentIp
                    Surface(
                        onClick = { onPick(hit.ip, port) },
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
                        color = if (picked) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = hit.ip,
                                style = com.aethergui.app.ui.theme.AetherTextStyles.ltrDataMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = stringResource(R.string.scanner_latency, hit.latencyMs),
                                style = AetherTextStyles.dataSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            if (picked) SelectedCheck()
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
    Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().premiumEdge(androidx.compose.foundation.shape.RoundedCornerShape(32.dp)).toggleable(value = checked, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = onChange),
    ) {
        Row(
            Modifier.heightIn(min = 64.dp).padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            AetherSwitch(checked = checked, onCheckedChange = onChange)
        }
    }
}

/**
 * Collapsible block for the profile editor's advanced options, v1.0.12: the
 * title as a tidy tonal button with a flipping chevron, the fields sliding
 * in beneath. Collapsed by default so the form opens quiet.
 */
@Composable
private fun EditorFold(
    title: String,
    subtitle: String,
    initiallyExpanded: Boolean = false,
    content: @Composable () -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val chevron by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = motionSpec(rememberReducedMotion(), stiffness = 520f),
        label = "editorFoldChevron",
    )
    Column(Modifier.fillMaxWidth()) {
        val foldInteraction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        Surface(
            onClick = { expanded = !expanded },
            shape = androidx.compose.foundation.shape.RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            interactionSource = foldInteraction,
            modifier = Modifier.fillMaxWidth().premiumEdge(androidx.compose.foundation.shape.RoundedCornerShape(32.dp)).softPressed(foldInteraction),
        ) {
            Row(
                Modifier.heightIn(min = 72.dp).padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.graphicsLayer { rotationZ = chevron },
                )
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = accordionEnter(),
            exit = accordionExit(),
        ) {
            Column(
                Modifier.padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                content()
            }
        }
    }
}

/** Small bottom breathing room inside the sheet panes. */
@Composable
private fun Spacer8() {
    androidx.compose.foundation.layout.Spacer(Modifier.size(24.dp))
}

/**
 * v1.0.25 - the built-in trio (WARP / Tor / Psiphon) as ONE clean dropdown,
 * on the user's redesign: no headline, no marketing copy - the three names
 * the person knows, exactly like the connection-method field above, plus a
 * manual-combination entry that opens two chained pickers ("this method +
 * that method") and applies only the combinations the aether core genuinely
 * supports:
 *
 *   WARP alone            -> MASQUE
 *   WARP + Tor            -> TOR
 *   WARP + Psiphon        -> PSIPHON
 *   WARP + gool / MiM / WG-> GOOL / MIM / WG
 *   Psiphon alone         -> PSIPHON_ONLY
 *
 * Psiphon admits no second layer (the core has no psiphon+tor), and the
 * picker says so instead of offering a fake. Picking a quick entry keeps
 * working with every honest foreign-location control below (WARP's country,
 * Psiphon's published regions, Tor's bridge policy).
 */
@Composable
private fun BuiltInMethodPicker(
    method: Method,
    onPick: (Method, String) -> Unit,
) {
    val haptic = com.aethergui.app.ui.motion.rememberHaptics()

    // Which dropdown entry matches the method the sheet is editing now.
    val currentKey = when (method) {
        Method.MASQUE -> "WARP"
        Method.TOR -> "TOR"
        Method.PSIPHON -> "PSIPHON_WARP"
        Method.PSIPHON_ONLY -> "PSIPHON"
        Method.GOOL, Method.MIM, Method.WG -> "MANUAL"
        else -> "FOLLOW"
    }
    var manualOpen by rememberSaveable { mutableStateOf(false) }

    // Resolved once per composition - the quick-pick labels ride into the
    // non-composable onSelect callback as plain values.
    val warpLabel = stringResource(R.string.builtin_warp_label)
    val torLabel = stringResource(R.string.builtin_tor_label)
    val psiphonWarpLabel = stringResource(R.string.builtin_psiphon_warp_label)
    val psiphonLabel = stringResource(R.string.builtin_psiphon_label)

    Column {
        SelectionField(
            label = stringResource(R.string.builtin_picker_label),
            selectedKey = currentKey,
            options = listOf(
                DropdownOption("FOLLOW", stringResource(R.string.builtin_follow), stringResource(R.string.builtin_follow_hint)),
                DropdownOption("WARP", stringResource(R.string.builtin_warp_label), stringResource(R.string.builtin_warp_hint)),
                DropdownOption("TOR", stringResource(R.string.builtin_tor_label), stringResource(R.string.builtin_tor_hint)),
                DropdownOption("PSIPHON_WARP", stringResource(R.string.builtin_psiphon_warp_label), stringResource(R.string.builtin_psiphon_warp_hint)),
                DropdownOption("PSIPHON", stringResource(R.string.builtin_psiphon_label), stringResource(R.string.builtin_psiphon_hint)),
                DropdownOption("MANUAL", stringResource(R.string.builtin_manual_label), stringResource(R.string.builtin_manual_hint)),
            ),
            onSelect = { key ->
                haptic(com.aethergui.app.ui.motion.ExpressiveHaptic.Tap)
                when (key) {
                    "WARP" -> { manualOpen = false; onPick(Method.MASQUE, warpLabel) }
                    "TOR" -> { manualOpen = false; onPick(Method.TOR, torLabel) }
                    "PSIPHON_WARP" -> { manualOpen = false; onPick(Method.PSIPHON, psiphonWarpLabel) }
                    "PSIPHON" -> { manualOpen = false; onPick(Method.PSIPHON_ONLY, psiphonLabel) }
                    "MANUAL" -> manualOpen = true
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )

        // The manual combination panel: two chained pickers whose result
        // applies live, the "combine this method with that method" the user
        // asked for. Only genuine core combos produce a result; the
        // impossible psiphon+layer pair says so and offers nothing.
        AnimatedVisibility(
            visible = manualOpen,
            enter = accordionEnter(),
            exit = accordionExit(),
        ) {
            var baseKey by rememberSaveable {
                mutableStateOf(
                    if (method == Method.PSIPHON || method == Method.PSIPHON_ONLY) "PSIPHON" else "WARP",
                )
            }
            var secondKey by rememberSaveable {
                mutableStateOf(
                    when (method) {
                        Method.TOR -> "TOR"
                        Method.PSIPHON -> "PSIPHON"
                        Method.GOOL -> "GOOL"
                        Method.MIM -> "MIM"
                        Method.WG -> "WG"
                        else -> "NONE"
                    },
                )
            }
            val result: Method? = when {
                baseKey == "WARP" && secondKey == "NONE" -> Method.MASQUE
                baseKey == "WARP" && secondKey == "TOR" -> Method.TOR
                baseKey == "WARP" && secondKey == "PSIPHON" -> Method.PSIPHON
                baseKey == "WARP" && secondKey == "GOOL" -> Method.GOOL
                baseKey == "WARP" && secondKey == "MIM" -> Method.MIM
                baseKey == "WARP" && secondKey == "WG" -> Method.WG
                baseKey == "PSIPHON" && secondKey == "NONE" -> Method.PSIPHON_ONLY
                else -> null
            }
            val resultLabel = when (result) {
                Method.MASQUE -> stringResource(R.string.builtin_warp_label)
                Method.TOR -> stringResource(R.string.builtin_tor_label)
                Method.PSIPHON -> stringResource(R.string.builtin_psiphon_warp_label)
                Method.PSIPHON_ONLY -> stringResource(R.string.builtin_psiphon_label)
                Method.GOOL -> stringResource(R.string.builtin_result_gool)
                Method.MIM -> stringResource(R.string.builtin_result_mim)
                Method.WG -> stringResource(R.string.builtin_result_wg)
                else -> ""
            }
            // Live apply: a valid combination rides straight into the sheet.
            LaunchedEffect(result) {
                if (result != null) onPick(result, resultLabel)
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SelectionField(
                    label = stringResource(R.string.builtin_base_label),
                    selectedKey = baseKey,
                    options = listOf(
                        DropdownOption("WARP", stringResource(R.string.builtin_warp_label)),
                        DropdownOption("PSIPHON", stringResource(R.string.builtin_psiphon_label)),
                    ),
                    onSelect = { key ->
                        haptic(com.aethergui.app.ui.motion.ExpressiveHaptic.Tap)
                        baseKey = key
                        // Psiphon admits no second layer; a stale pick clears.
                        if (key == "PSIPHON") secondKey = "NONE"
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                SelectionField(
                    label = stringResource(R.string.builtin_second_label),
                    selectedKey = secondKey,
                    options = listOf(
                        DropdownOption("NONE", stringResource(R.string.builtin_layer_none)),
                        DropdownOption("TOR", stringResource(R.string.builtin_layer_tor)),
                        DropdownOption("PSIPHON", stringResource(R.string.builtin_layer_psiphon)),
                        DropdownOption("GOOL", stringResource(R.string.builtin_layer_gool)),
                        DropdownOption("MIM", stringResource(R.string.builtin_layer_mim)),
                        DropdownOption("WG", stringResource(R.string.builtin_layer_wg)),
                    ),
                    onSelect = { key ->
                        haptic(com.aethergui.app.ui.motion.ExpressiveHaptic.Tap)
                        secondKey = key
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.builtin_result_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (result != null) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                // v1.0.25: the combination result pops as it
                                // lands - the chip answers the two picks.
                                .softPopOnChange(key = resultLabel, scale = 1.14f)
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = resultLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.builtin_psiphon_alone),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

