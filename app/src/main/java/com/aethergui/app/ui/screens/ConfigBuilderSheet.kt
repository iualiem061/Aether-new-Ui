package com.aethergui.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.R
import com.aethergui.app.core.ConfigBuilder
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.Countries
import com.aethergui.app.core.Ech
import com.aethergui.app.core.IpVersion
import com.aethergui.app.core.Method
import com.aethergui.app.core.Noize
import com.aethergui.app.core.Opener
import com.aethergui.app.core.Profile
import com.aethergui.app.core.ScanMode
import com.aethergui.app.core.SniPresets
import com.aethergui.app.core.TorBridges
import com.aethergui.app.core.XraySecurity
import com.aethergui.app.core.XrayTransport
import com.aethergui.app.core.masqueCarrier
import com.aethergui.app.core.masqueFamily
import com.aethergui.app.core.methodLabel
import com.aethergui.app.core.xrayFamily
import com.aethergui.app.ui.LocalVpnGate
import com.aethergui.app.ui.components.AetherSwitch
import com.aethergui.app.ui.components.DropdownOption
import com.aethergui.app.ui.components.Flag
import com.aethergui.app.ui.components.MethodAvatar
import com.aethergui.app.ui.components.SectionEyebrow
import com.aethergui.app.ui.components.SelectionField
import com.aethergui.app.ui.components.labelRes
import com.aethergui.app.ui.components.premiumEdge
import com.aethergui.app.ui.motion.ExpressiveHaptic
import com.aethergui.app.ui.motion.rememberHaptics
import com.aethergui.app.ui.motion.softPopOnChange
import com.aethergui.app.ui.motion.softPressed
import com.aethergui.app.ui.motion.softReveal
import com.aethergui.app.ui.motion.softSheenOnce
import java.util.Locale
import java.util.UUID

/**
 * Config builder entry + sheet (auto / manual).
 *
 * The sheet only collects picks and shows the run; every honesty
 * rule lives in [ConfigBuilder]: candidates really run, only a
 * proven pass is saved/selected, failures save nothing, cancel
 * restores the previous session.
 */

/** Entry pill for the Profiles tab, next to the dashboard pill. */
@Composable
fun ConfigBuilderEntryCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val builderState by ConfigBuilder.state.collectAsStateWithLifecycle()
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .premiumEdge(RoundedCornerShape(50))
            .softSheenOnce(builderState.running)
            .softPressed(interaction, pressedScale = 0.98f)
            .clickable(interactionSource = interaction, indication = null) { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("config-builder-open"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .softPopOnChange(builderState.running, scale = 1.12f)
                .size(36.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            if (builderState.running) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.5.dp,
                )
            } else {
                Icon(
                    Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Text(
            stringResource(
                if (builderState.running) R.string.builder_entry_running
                else R.string.builder_open,
            ),
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun methodLabelRes(method: Method): Int = when (method) {
    Method.MASQUE -> R.string.method_masque
    Method.WG -> R.string.method_wg
    Method.GOOL -> R.string.method_gool
    Method.GOOL_CLASSIC -> R.string.method_gool_classic
    Method.MIM -> R.string.method_mim
    Method.TOR -> R.string.method_tor
    Method.TOR_ONLY -> R.string.method_tor_only
    Method.TOR_REVERSE -> R.string.method_tor_reverse
    Method.PSIPHON_REVERSE -> R.string.method_psiphon_reverse
    Method.PSIPHON -> R.string.method_psiphon
    Method.PSIPHON_ONLY -> R.string.method_psiphon_only
    Method.ZERO_TRUST -> R.string.method_zero_trust
    Method.VLESS -> R.string.method_vless
    Method.TROJAN -> R.string.method_trojan
    Method.VMESS -> R.string.method_vmess
    Method.SS -> R.string.method_ss
    Method.HYSTERIA2 -> R.string.method_hysteria2
}

private fun methodHintRes(method: Method): Int = when (method) {
    Method.MASQUE -> R.string.method_masque_hint
    Method.WG -> R.string.method_wg_hint
    Method.GOOL -> R.string.method_gool_hint
    Method.GOOL_CLASSIC -> R.string.method_gool_classic_hint
    Method.MIM -> R.string.method_mim_hint
    Method.TOR -> R.string.method_tor_hint
    Method.TOR_ONLY -> R.string.method_tor_only
    Method.TOR_REVERSE -> R.string.method_tor_reverse
    Method.PSIPHON_REVERSE -> R.string.method_psiphon_reverse_hint
    Method.PSIPHON -> R.string.method_psiphon_hint
    Method.PSIPHON_ONLY -> R.string.method_psiphon_only_hint
    Method.ZERO_TRUST -> R.string.method_zero_trust_hint
    Method.VLESS -> R.string.method_vless_hint
    Method.TROJAN -> R.string.method_trojan_hint
    Method.VMESS -> R.string.method_vmess_hint
    Method.SS -> R.string.method_ss_hint
    Method.HYSTERIA2 -> R.string.method_hysteria2_hint
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfigBuilderSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val haptic = rememberHaptics()
    val vpnGate = LocalVpnGate.current
    val locale = LocalConfiguration.current.locales[0]
    val builderState by ConfigBuilder.state.collectAsStateWithLifecycle()
    val tunnelState by ConnectionManager.state.collectAsStateWithLifecycle()
    val connected = tunnelState == ConnectionState.CONNECTED ||
        tunnelState == ConnectionState.CONNECTING

    var manual by rememberSaveable { mutableStateOf(false) }
    var countryPref by rememberSaveable { mutableStateOf("") }

    // Manual picks.
    var name by rememberSaveable { mutableStateOf("") }
    var methodName by rememberSaveable { mutableStateOf(Method.GOOL.name) }
    val method = Method.valueOf(methodName)
    var country by rememberSaveable { mutableStateOf("US") }
    var sniPick by rememberSaveable { mutableStateOf("chatgpt.com") }
    var sniCustom by rememberSaveable { mutableStateOf("") }
    var scanModeName by rememberSaveable { mutableStateOf(ScanMode.BALANCED.name) }
    var noizeName by rememberSaveable { mutableStateOf(Noize.FIREWALL.name) }
    var ipVersionName by rememberSaveable { mutableStateOf(IpVersion.V4.name) }
    var h2 by rememberSaveable { mutableStateOf(false) }
    var fragment by rememberSaveable { mutableStateOf(false) }
    var openerName by rememberSaveable { mutableStateOf(Opener.AUTO.name) }
    var echName by rememberSaveable { mutableStateOf(Ech.OFF.name) }
    var torBridgesName by rememberSaveable { mutableStateOf(TorBridges.AUTO.name) }
    var showInvalid by rememberSaveable { mutableStateOf(false) }
    var ztTeam by rememberSaveable { mutableStateOf("") }
    var ztEmail by rememberSaveable { mutableStateOf("") }
    var ztToken by remember { mutableStateOf("") }
    var ztId by rememberSaveable { mutableStateOf("") }
    var ztSecret by remember { mutableStateOf("") }
    var ztGateway by rememberSaveable { mutableStateOf(false) }

    // Xray server picks (the five server methods).
    var xrayAddress by rememberSaveable { mutableStateOf("") }
    var xrayPort by rememberSaveable { mutableStateOf("") }
    var xrayId by rememberSaveable { mutableStateOf("") }
    var xrayFlow by rememberSaveable { mutableStateOf("") }
    var xrayCipher by rememberSaveable { mutableStateOf("auto") }
    var xraySecurityName by rememberSaveable { mutableStateOf(XraySecurity.AUTO.name) }
    var xrayTransportName by rememberSaveable { mutableStateOf(XrayTransport.TCP.name) }
    var xraySni by rememberSaveable { mutableStateOf("") }
    var xrayHost by rememberSaveable { mutableStateOf("") }
    var xrayPath by rememberSaveable { mutableStateOf("") }
    var xrayPbk by rememberSaveable { mutableStateOf("") }
    var xraySid by rememberSaveable { mutableStateOf("") }
    var xrayInsecure by rememberSaveable { mutableStateOf(false) }

    fun pickMethod(picked: Method) {
        methodName = picked.name
        showInvalid = false
        // Same defaults the editor applies on a method change.
        noizeName = (if (picked.masqueFamily) Noize.FIREWALL else Noize.BALANCED).name
        val choices = Countries.exitChoices(picked)
        if (country.isNotEmpty() && country !in choices) {
            country = choices.firstOrNull() ?: ""
        }
        xrayCipher = when (picked) {
            Method.SS -> "aes-256-gcm"
            else -> "auto"
        }
    }

    fun manualProfile(): Profile = Profile(
        id = UUID.randomUUID().toString(),
        name = name.trim(),
        method = method,
        sni = if (method.masqueCarrier) {
            sniCustom.trim().ifBlank { sniPick }
        } else {
            ""
        },
        scanMode = ScanMode.valueOf(scanModeName),
        ipVersion = IpVersion.valueOf(ipVersionName),
        opener = Opener.valueOf(openerName),
        noize = Noize.valueOf(noizeName),
        h2 = h2 && method.masqueCarrier,
        fragment = fragment && method.masqueCarrier,
        ech = Ech.valueOf(echName),
        torBridges = TorBridges.valueOf(torBridgesName),
        xrayAddress = xrayAddress.trim(),
        xrayPort = xrayPort.toIntOrNull() ?: 0,
        xrayId = xrayId.trim(),
        xrayFlow = xrayFlow.trim(),
        xrayCipher = xrayCipher,
        xraySecurity = XraySecurity.valueOf(xraySecurityName),
        xrayTransport = XrayTransport.valueOf(xrayTransportName),
        xraySni = xraySni.trim(),
        xrayHost = xrayHost.trim(),
        xrayPath = xrayPath.trim(),
        xrayPbk = xrayPbk.trim(),
        xraySid = xraySid.trim(),
        xrayInsecure = xrayInsecure,
        zeroTrustTeam = if (method == Method.ZERO_TRUST) ztTeam.trim().lowercase() else "",
        zeroTrustAccessEmail = if (method == Method.ZERO_TRUST) ztEmail.trim() else "",
        zeroTrustAccessToken = if (method == Method.ZERO_TRUST) ztToken.trim() else "",
        zeroTrustClientId = if (method == Method.ZERO_TRUST) ztId.trim() else "",
        zeroTrustClientSecret = if (method == Method.ZERO_TRUST) ztSecret.trim() else "",
        zeroTrustGateway = method == Method.ZERO_TRUST && ztGateway,
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
        containerColor = MaterialTheme.colorScheme.background,
        modifier = Modifier.imePadding(),
    ) {
        Column(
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
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.builder_title),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        stringResource(R.string.builder_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Auto / manual segmented pick.
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .premiumEdge(RoundedCornerShape(50))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf(false to R.string.builder_auto, true to R.string.builder_manual)
                    .forEach { (isManual, labelRes) ->
                        val selected = manual == isManual
                        Surface(
                            onClick = {
                                if (!builderState.running) {
                                    haptic(ExpressiveHaptic.Tap)
                                    manual = isManual
                                }
                            },
                            shape = RoundedCornerShape(50),
                            color = androidx.compose.animation.animateColorAsState(
                                targetValue = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                animationSpec = com.aethergui.app.ui.motion.motionFadeSpec(
                                    com.aethergui.app.ui.motion.rememberReducedMotion(), 220,
                                ),
                                label = "fastConfigSegment",
                            ).value,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                stringResource(labelRes),
                                style = MaterialTheme.typography.titleSmall,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(vertical = 10.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
            }

            Text(
                stringResource(
                    if (manual) R.string.builder_manual_body else R.string.builder_auto_body,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.softReveal(manual),
            )

            if (connected && !builderState.running) {
                Text(
                    stringResource(R.string.builder_pause_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            if (!manual) {
                SelectionField(
                    label = stringResource(R.string.builder_country_pref),
                    selectedKey = countryPref,
                    options = listOf(
                        DropdownOption("", stringResource(R.string.builder_country_any)),
                    ) + ConfigBuilder.autoCountries().map { code ->
                        DropdownOption(
                            key = code,
                            title = Countries.displayName(code, locale),
                            subtitle = code,
                            leadingIcon = { Flag(code, Modifier.size(28.dp, 20.dp)) },
                        )
                    },
                    onSelect = { countryPref = it },
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        haptic(ExpressiveHaptic.Confirm)
                        ConfigBuilder.startAuto(context, countryPref)
                    },
                    enabled = !builderState.running,
                    modifier = Modifier.fillMaxWidth().testTag("builder-start-auto"),
                ) {
                    Text(stringResource(R.string.builder_start_auto))
                }
            } else {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.profile_name)) },
                    supportingText = { Text(stringResource(R.string.builder_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                SelectionField(
                    label = stringResource(R.string.profile_method),
                    selectedKey = method.name,
                    options = Method.entries.map { m ->
                        DropdownOption(
                            key = m.name,
                            title = stringResource(methodLabelRes(m)),
                            subtitle = stringResource(methodHintRes(m)),
                            leadingIcon = { MethodAvatar(m, 34.dp) },
                        )
                    },
                    onSelect = { pickMethod(Method.valueOf(it)) },
                    modifier = Modifier.fillMaxWidth(),
                )

                val choices = Countries.exitChoices(method)
                if (choices.isNotEmpty()) {
                    SelectionField(
                        label = stringResource(R.string.exit_loc_title),
                        selectedKey = country,
                        options = listOf(
                            DropdownOption("", stringResource(R.string.builder_country_any)),
                        ) + choices.map { code ->
                            DropdownOption(
                                key = code,
                                title = Countries.displayName(code, locale),
                                subtitle = code,
                                leadingIcon = { Flag(code, Modifier.size(28.dp, 20.dp)) },
                            )
                        },
                        onSelect = { country = it },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(
                        stringResource(R.string.builder_exit_verify_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (method.masqueCarrier) {
                    SelectionField(
                        label = stringResource(R.string.sni_suggestions),
                        selectedKey = sniPick,
                        options = listOf(
                            DropdownOption("", stringResource(R.string.sni_auto)),
                        ) + SniPresets.DOMAINS.map { entry ->
                            DropdownOption(
                                key = entry.domain,
                                title = entry.domain,
                                subtitle = entry.note?.let { stringResource(it) },
                            )
                        },
                        onSelect = { sniPick = it },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = sniCustom,
                        onValueChange = { sniCustom = it },
                        label = { Text(stringResource(R.string.builder_sni_custom)) },
                        supportingText = {
                            Text(stringResource(R.string.builder_sni_custom_hint))
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (method.xrayFamily) {
                    SectionEyebrow(stringResource(R.string.group_editor_xray))
                    Text(
                        stringResource(R.string.builder_xray_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = xrayId,
                        onValueChange = { xrayId = it },
                        label = {
                            Text(
                                stringResource(
                                    if (method == Method.TROJAN || method == Method.SS ||
                                        method == Method.HYSTERIA2
                                    ) {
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
                                "auto", "none", "zero", "aes-128-gcm", "chacha20-poly1305",
                            ).map { c ->
                                DropdownOption(c, c, stringResource(R.string.xray_cipher_hint))
                            },
                            onSelect = { xrayCipher = it },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (method == Method.SS) {
                        SelectionField(
                            label = stringResource(R.string.ss_method_label),
                            selectedKey = xrayCipher,
                            options = listOf(
                                "aes-256-gcm", "aes-128-gcm", "chacha20-ietf-poly1305",
                                "xchacha20-ietf-poly1305", "2022-blake3-aes-128-gcm",
                                "2022-blake3-aes-256-gcm", "2022-blake3-chacha20-poly1305",
                            ).map { c ->
                                DropdownOption(c, c, stringResource(R.string.ss_method_hint))
                            },
                            onSelect = { xrayCipher = it },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (method == Method.VLESS || method == Method.TROJAN ||
                        method == Method.VMESS
                    ) {
                        SelectionField(
                            label = stringResource(R.string.xray_security),
                            selectedKey = xraySecurityName,
                            options = listOf(
                                DropdownOption(
                                    XraySecurity.AUTO.name,
                                    stringResource(R.string.xray_sec_auto),
                                    stringResource(R.string.xray_sec_auto_hint),
                                ),
                                DropdownOption(
                                    XraySecurity.TLS.name,
                                    stringResource(R.string.xray_sec_tls),
                                    stringResource(R.string.xray_sec_tls_hint),
                                ),
                                DropdownOption(
                                    XraySecurity.REALITY.name,
                                    stringResource(R.string.xray_sec_reality),
                                    stringResource(R.string.xray_sec_reality_hint),
                                ),
                                DropdownOption(
                                    XraySecurity.NONE.name,
                                    stringResource(R.string.xray_sec_none),
                                    stringResource(R.string.xray_sec_none_hint),
                                ),
                            ),
                            onSelect = { xraySecurityName = it },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        SelectionField(
                            label = stringResource(R.string.xray_transport),
                            selectedKey = xrayTransportName,
                            options = listOf(
                                DropdownOption(
                                    XrayTransport.TCP.name,
                                    stringResource(R.string.xray_trans_tcp),
                                    stringResource(R.string.xray_trans_tcp_hint),
                                ),
                                DropdownOption(
                                    XrayTransport.WS.name,
                                    stringResource(R.string.xray_trans_ws),
                                    stringResource(R.string.xray_trans_ws_hint),
                                ),
                                DropdownOption(
                                    XrayTransport.GRPC.name,
                                    stringResource(R.string.xray_trans_grpc),
                                    stringResource(R.string.xray_trans_grpc_hint),
                                ),
                                DropdownOption(
                                    XrayTransport.XHTTP.name,
                                    "XHTTP",
                                    stringResource(R.string.xray_trans_ws_hint),
                                ),
                                DropdownOption(
                                    XrayTransport.HTTPUPGRADE.name,
                                    "HTTPUpgrade",
                                    stringResource(R.string.xray_trans_ws_hint),
                                ),
                            ),
                            onSelect = { xrayTransportName = it },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = xraySni,
                            onValueChange = { xraySni = it },
                            label = { Text(stringResource(R.string.xray_sni)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = xrayHost,
                            onValueChange = { xrayHost = it },
                            label = { Text(stringResource(R.string.xray_host)) },
                            supportingText = { Text(stringResource(R.string.xray_host_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = xrayPath,
                            onValueChange = { xrayPath = it },
                            label = { Text(stringResource(R.string.xray_path)) },
                            supportingText = { Text(stringResource(R.string.xray_path_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (xraySecurityName == XraySecurity.REALITY.name) {
                            OutlinedTextField(
                                value = xrayPbk,
                                onValueChange = { xrayPbk = it },
                                label = { Text(stringResource(R.string.builder_reality_pbk)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = xraySid,
                                onValueChange = { xraySid = it },
                                label = { Text(stringResource(R.string.builder_reality_sid)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    BuilderSwitchRow(
                        label = stringResource(R.string.builder_insecure),
                        checked = xrayInsecure,
                        onCheckedChange = { xrayInsecure = it },
                    )
                }

                if (!method.xrayFamily) {
                    SectionEyebrow(stringResource(R.string.builder_options))
                    if (method != Method.PSIPHON_ONLY) {
                        SelectionField(
                            label = stringResource(R.string.profile_scan_mode),
                            selectedKey = scanModeName,
                            options = listOf(
                                ScanMode.TURBO, ScanMode.BALANCED, ScanMode.THOROUGH,
                                ScanMode.VERIFIED, ScanMode.IRONCLAD,
                            ).map { mode ->
                                DropdownOption(mode.name, stringResource(mode.labelRes))
                            },
                            onSelect = { scanModeName = it },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    SelectionField(
                        label = stringResource(R.string.profile_noize),
                        selectedKey = noizeName,
                        options = listOf(
                            Triple(Noize.OFF, R.string.noize_off, R.string.noize_off_hint),
                            Triple(Noize.LIGHT, R.string.noize_light, R.string.noize_light_hint),
                            Triple(
                                Noize.BALANCED, R.string.noize_balanced,
                                R.string.noize_balanced_hint,
                            ),
                            Triple(
                                Noize.FIREWALL, R.string.noize_firewall,
                                R.string.noize_firewall_hint,
                            ),
                            Triple(Noize.GFW, R.string.noize_gfw, R.string.noize_gfw_hint),
                            Triple(
                                Noize.AGGRESSIVE, R.string.noize_aggressive,
                                R.string.noize_aggressive_hint,
                            ),
                        ).map { (value, label, hint) ->
                            DropdownOption(
                                value.name,
                                stringResource(label),
                                stringResource(hint),
                            )
                        },
                        onSelect = { noizeName = it },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    SelectionField(
                        label = stringResource(R.string.editor_ip_version),
                        selectedKey = ipVersionName,
                        options = listOf(
                            DropdownOption(IpVersion.V4.name, "IPv4"),
                            DropdownOption(IpVersion.V6.name, "IPv6"),
                            DropdownOption(IpVersion.BOTH.name, "IPv4 + IPv6"),
                        ),
                        onSelect = { ipVersionName = it },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (method == Method.ZERO_TRUST) {
                        OutlinedTextField(ztTeam,{ztTeam=it},label={Text(stringResource(R.string.zt_team))},singleLine=true,modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(ztEmail,{ztEmail=it},label={Text(stringResource(R.string.zt_email))},singleLine=true,modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(ztToken,{ztToken=it},label={Text(stringResource(R.string.zt_token))},singleLine=true,visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(ztId,{ztId=it},label={Text(stringResource(R.string.zt_client_id))},singleLine=true,modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(ztSecret,{ztSecret=it},label={Text(stringResource(R.string.zt_client_secret))},singleLine=true,visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth())
                        BuilderSwitchRow(label=stringResource(R.string.zt_gateway),checked=ztGateway,onCheckedChange={ztGateway=it})
                    }
                    if (method.masqueCarrier) {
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
                        BuilderSwitchRow(
                            label = stringResource(R.string.profile_fragment),
                            checked = fragment,
                            onCheckedChange = { fragment = it },
                        )
                        if (!h2) {
                            SelectionField(
                                label = stringResource(R.string.editor_opener),
                                selectedKey = openerName,
                                options = listOf(
                                    Triple(
                                        Opener.AUTO, R.string.opener_auto,
                                        R.string.opener_auto_hint,
                                    ),
                                    Triple(
                                        Opener.STUN, R.string.opener_stun,
                                        R.string.opener_stun_hint,
                                    ),
                                    Triple(
                                        Opener.QUIC_V2, R.string.opener_quicv2,
                                        R.string.opener_quicv2_hint,
                                    ),
                                    Triple(
                                        Opener.OFF, R.string.opener_off,
                                        R.string.opener_off_hint,
                                    ),
                                ).map { (value, label, hint) ->
                                    DropdownOption(
                                        value.name,
                                        stringResource(label),
                                        stringResource(hint),
                                    )
                                },
                                onSelect = { openerName = it },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        SelectionField(
                            label = stringResource(R.string.profile_ech),
                            selectedKey = echName,
                            options = listOf(
                                DropdownOption(
                                    Ech.OFF.name,
                                    stringResource(R.string.ech_off),
                                    stringResource(R.string.ech_off_hint),
                                ),
                                DropdownOption(
                                    Ech.AUTO.name,
                                    stringResource(R.string.ech_auto),
                                    stringResource(R.string.ech_auto_hint),
                                ),
                            ),
                            onSelect = { echName = it },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (method == Method.TOR) {
                        SelectionField(
                            label = stringResource(R.string.tor_bridges),
                            selectedKey = torBridgesName,
                            options = listOf(
                                Triple(
                                    TorBridges.AUTO, R.string.tor_bridges_auto,
                                    R.string.tor_bridges_auto_hint,
                                ),
                                Triple(
                                    TorBridges.BRIDGES_FIRST, R.string.tor_bridges_first,
                                    R.string.tor_bridges_first_hint,
                                ),
                                Triple(
                                    TorBridges.OFF, R.string.tor_bridges_off,
                                    R.string.tor_bridges_off_hint,
                                ),
                            ).map { (value, label, hint) ->
                                DropdownOption(
                                    value.name,
                                    stringResource(label),
                                    stringResource(hint),
                                )
                            },
                            onSelect = { torBridgesName = it },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                AnimatedVisibility(visible = showInvalid) {
                    Text(
                        stringResource(R.string.builder_fail_invalid),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Button(
                    onClick = {
                        val profile = manualProfile()
                        val pickedCountry =
                            if (Countries.exitChoices(method).isEmpty()) "" else country
                        if (ConfigBuilder.validateManual(profile, pickedCountry) != null) {
                            showInvalid = true
                            haptic(ExpressiveHaptic.Tap)
                        } else {
                            showInvalid = false
                            haptic(ExpressiveHaptic.Confirm)
                            ConfigBuilder.startManual(
                                context,
                                ConfigBuilder.manualCandidate(profile, pickedCountry),
                            )
                        }
                    },
                    enabled = !builderState.running,
                    modifier = Modifier.fillMaxWidth().testTag("builder-build-test"),
                ) {
                    Text(stringResource(R.string.builder_build_test))
                }
            }

            // Live attempts + result.
            if (builderState.attempts.isNotEmpty() || builderState.refusal != null) {
                SectionEyebrow(
                    stringResource(
                        if (builderState.running) {
                            R.string.builder_testing
                        } else {
                            R.string.builder_title
                        },
                    ),
                )
                builderState.attempts.forEach { attempt ->
                    AttemptRow(attempt, locale)
                }
                if (builderState.running) {
                    OutlinedButton(
                        onClick = {
                            haptic(ExpressiveHaptic.Tap)
                            ConfigBuilder.cancel()
                        },
                        modifier = Modifier.fillMaxWidth().testTag("builder-cancel"),
                    ) {
                        Text(stringResource(R.string.cancel))
                    }
                }
                if (builderState.finished) {
                    BuilderResult(
                        state = builderState,
                        locale = locale,
                        onConnectNow = {
                            haptic(ExpressiveHaptic.Confirm)
                            vpnGate { ConnectionManager.connect(context) }
                            onDismiss()
                        },
                        onClose = {
                            ConfigBuilder.reset()
                            onDismiss()
                        },
                    )
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun BuilderSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        AetherSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun AttemptRow(attempt: ConfigBuilder.Attempt, locale: Locale) {
    val profile = attempt.candidate.profile
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().premiumEdge(RoundedCornerShape(24.dp)),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MethodAvatar(profile.method, 40.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    profile.name.ifBlank { profile.method.methodLabel },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                )
                Text(
                    attemptStatusText(attempt, locale),
                    style = MaterialTheme.typography.bodySmall,
                    color = when (attempt.status) {
                        ConfigBuilder.Status.PASSED -> MaterialTheme.colorScheme.primary
                        ConfigBuilder.Status.FAILED -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                if (attempt.detail.isNotBlank()) {
                    Text(
                        attempt.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                    )
                }
            }
            if (attempt.exitCountry.isNotBlank()) {
                Flag(attempt.exitCountry, Modifier.size(28.dp, 20.dp))
            }
            when (attempt.status) {
                ConfigBuilder.Status.RUNNING -> CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.5.dp,
                )
                ConfigBuilder.Status.PASSED -> Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                ConfigBuilder.Status.FAILED -> Icon(
                    Icons.Filled.Close,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
                ConfigBuilder.Status.PENDING -> {}
            }
        }
    }
}

@Composable
private fun attemptStatusText(attempt: ConfigBuilder.Attempt, locale: Locale): String =
    when (attempt.status) {
        ConfigBuilder.Status.PENDING -> stringResource(R.string.builder_attempt_pending)
        ConfigBuilder.Status.RUNNING -> stringResource(R.string.builder_attempt_running)
        ConfigBuilder.Status.PASSED -> stringResource(
            R.string.builder_attempt_passed,
            Countries.displayName(attempt.exitCountry, locale),
            if (attempt.connectMs >= 0) {
                stringResource(R.string.builder_ms_fmt, attempt.connectMs)
            } else {
                ""
            },
        )
        ConfigBuilder.Status.FAILED -> when (attempt.fail) {
            ConfigBuilder.FailReason.TIMEOUT ->
                stringResource(R.string.builder_fail_timeout)
            ConfigBuilder.FailReason.CORE_FATAL ->
                stringResource(R.string.builder_fail_core)
            ConfigBuilder.FailReason.WRONG_COUNTRY -> stringResource(
                R.string.builder_fail_wrong_country,
                Countries.displayName(attempt.exitCountry, locale),
                Countries.displayName(attempt.candidate.expectedCountry, locale),
            )
            ConfigBuilder.FailReason.EXIT_HOME ->
                stringResource(R.string.builder_fail_exit_home)
            ConfigBuilder.FailReason.UNSTABLE ->
                stringResource(R.string.builder_fail_unstable)
            ConfigBuilder.FailReason.UNSUPPORTED ->
                stringResource(R.string.builder_fail_unsupported)
            ConfigBuilder.FailReason.BUSY ->
                stringResource(R.string.builder_busy)
            ConfigBuilder.FailReason.SUPERSEDED ->
                stringResource(R.string.builder_superseded)
            ConfigBuilder.FailReason.INVALID, null ->
                stringResource(R.string.builder_attempt_failed)
        }
    }

@Composable
private fun BuilderResult(
    state: ConfigBuilder.BuilderState,
    locale: Locale,
    onConnectNow: () -> Unit,
    onClose: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when {
            state.savedProfileId != null -> {
                Text(
                    stringResource(R.string.builder_saved_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    stringResource(
                        R.string.builder_saved_body,
                        state.savedName,
                        Countries.displayName(state.exitCountry, locale),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (state.reconnected) {
                    Text(
                        stringResource(R.string.builder_reconnected),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Button(
                        onClick = onConnectNow,
                        modifier = Modifier.fillMaxWidth().testTag("builder-connect-now"),
                    ) {
                        Text(stringResource(R.string.builder_connect_now))
                    }
                }
            }
            state.cancelled -> {
                Text(
                    stringResource(R.string.builder_cancelled),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (state.reconnected) {
                    Text(
                        stringResource(R.string.builder_restored),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            state.refusal == ConfigBuilder.FailReason.BUSY -> Text(
                stringResource(R.string.builder_busy),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            state.refusal == ConfigBuilder.FailReason.SUPERSEDED -> Text(
                stringResource(R.string.builder_superseded),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            else -> {
                Text(
                    stringResource(R.string.builder_none_passed),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (state.reconnected) {
                    Text(
                        stringResource(R.string.builder_restored),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.close))
        }
    }
}
