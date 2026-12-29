package com.aethergui.app.ui.screens

import com.aethergui.app.ui.components.premiumSheenOnce

import com.aethergui.app.ui.components.premiumEdge

import android.content.Intent
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aethergui.app.R
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.LeakShield
import com.aethergui.app.ui.components.FloatingTitleBar
import com.aethergui.app.ui.motion.SoftIconButton
import com.aethergui.app.ui.motion.softAppear

/**
 * Every user-visible string of the leak-shield screen. Injected so the
 * pure [LeakShieldContent] stays previewable/testable with sample
 * strings; production resolves them from resources (FA/EN/AR, exactly
 * one language) via [rememberLeakShieldStrings].
 */
data class LeakShieldStrings(
    val title: String,
    val subtitle: String,
    val backContentDescription: String,
    val stateProven: String,
    val statePartial: String,
    val stateExposed: String,
    val stateUnknown: String,
    val overallProven: String,
    val overallPartial: String,
    val overallExposed: String,
    val overallUnknown: String,
    val rowIp: String,
    val rowDns: String,
    val rowIpv6: String,
    val rowKillSwitch: String,
    val rowSplit: String,
    val ipMeasuredDifferent: String,
    val ipMeasuredSame: String,
    val ipNotMeasured: String,
    val ipLookupOff: String,
    val socksOnlyProxyApps: String,
    val notConnected: String,
    val whitelistEmpty: String,
    val bypassConfigured: String,
    val dnsConfiguredNotProven: String,
    val ipv6RoutedNotProven: String,
    val killSwitchAndroidOwned: String,
    val splitNone: String,
    /** (bypass app count, route-direct entry count) */
    val splitBypassFmt: (Int, Int) -> String,
    /** (tunneled app count) */
    val splitWhitelistFmt: (Int) -> String,
    /** (country code) */
    val exitCountryFmt: (String) -> String,
    /** (comma-joined resolver list) */
    val dnsServersFmt: (String) -> String,
    val openVpnSettings: String,
    val bugReport: String,
)

/** Production strings for the leak shield, from resources (one language). */
@Composable
fun rememberLeakShieldStrings(): LeakShieldStrings {
    val resources = LocalContext.current.resources
    return LeakShieldStrings(
        title = stringResource(R.string.leak_shield_title),
        subtitle = stringResource(R.string.leak_shield_subtitle),
        backContentDescription = stringResource(R.string.back),
        stateProven = stringResource(R.string.leak_shield_state_proven),
        statePartial = stringResource(R.string.leak_shield_state_partial),
        stateExposed = stringResource(R.string.leak_shield_state_exposed),
        stateUnknown = stringResource(R.string.leak_shield_state_unknown),
        overallProven = stringResource(R.string.leak_shield_overall_proven),
        overallPartial = stringResource(R.string.leak_shield_overall_partial),
        overallExposed = stringResource(R.string.leak_shield_overall_exposed),
        overallUnknown = stringResource(R.string.leak_shield_overall_unknown),
        rowIp = stringResource(R.string.leak_shield_row_ip),
        rowDns = stringResource(R.string.leak_shield_row_dns),
        rowIpv6 = stringResource(R.string.leak_shield_row_ipv6),
        rowKillSwitch = stringResource(R.string.leak_shield_row_kill_switch),
        rowSplit = stringResource(R.string.leak_shield_row_split),
        ipMeasuredDifferent = stringResource(R.string.leak_shield_ip_measured_different),
        ipMeasuredSame = stringResource(R.string.leak_shield_ip_measured_same),
        ipNotMeasured = stringResource(R.string.leak_shield_ip_not_measured),
        ipLookupOff = stringResource(R.string.leak_shield_ip_lookup_off),
        socksOnlyProxyApps = stringResource(R.string.leak_shield_socks_only),
        notConnected = stringResource(R.string.leak_shield_not_connected),
        whitelistEmpty = stringResource(R.string.leak_shield_whitelist_empty),
        bypassConfigured = stringResource(R.string.leak_shield_bypass_configured),
        dnsConfiguredNotProven = stringResource(R.string.leak_shield_dns_not_proven),
        ipv6RoutedNotProven = stringResource(R.string.leak_shield_ipv6_not_proven),
        killSwitchAndroidOwned = stringResource(R.string.leak_shield_kill_switch_android),
        splitNone = stringResource(R.string.leak_shield_split_none),
        splitBypassFmt = { bypass, direct ->
            resources.getString(R.string.leak_shield_split_bypass_fmt, bypass, direct)
        },
        splitWhitelistFmt = { count ->
            resources.getString(R.string.leak_shield_split_whitelist_fmt, count)
        },
        exitCountryFmt = { country ->
            resources.getString(R.string.leak_shield_exit_country_fmt, country)
        },
        dnsServersFmt = { servers ->
            resources.getString(R.string.leak_shield_dns_servers_fmt, servers)
        },
        openVpnSettings = stringResource(R.string.leak_shield_open_vpn_settings),
        bugReport = stringResource(R.string.leak_shield_bug_report),
    )
}

/**
 * Leak shield (priority 4): IP / DNS / IPv6 / kill-switch / split,
 * each with its honest state. Unknown reads as "not proven", SOCKS
 * reads as partial, and the kill switch points at the Android
 * Always-on controls instead of pretending the app owns it.
 *
 * Reads only existing app data (connection state, measured exit and
 * origin probes, settings, active profile) through [LeakShield].
 */
@Composable
fun LeakShieldScreen(
    strings: LeakShieldStrings,
    onBack: (() -> Unit)? = null,
    onOpenBugReport: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val state by ConnectionManager.state.collectAsStateWithLifecycle()
    val exitIp by ConnectionManager.ipInfo.collectAsStateWithLifecycle()
    val originIp by ConnectionManager.originIpInfo.collectAsStateWithLifecycle()
    val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()

    val report = LeakShield.evaluate(
        LeakShield.Input(
            connectionState = state,
            mode = ConnectionManager.activeMode,
            exitIp = exitIp,
            originIp = originIp,
            ipLookupEnabled = settings.ipLookup,
            splitMode = settings.splitMode,
            splitPackageCount = settings.splitPackages.size,
            smartIranianBypass = settings.smartIranianBypass,
            routeDirectCount = LeakShield.routeDirectCount(
                ConnectionManager.activeProfile()?.routeDirect.orEmpty(),
            ),
            dnsServersRaw = settings.dnsServers,
        ),
    )

    LeakShieldContent(
        report = report,
        strings = strings,
        onBack = onBack,
        onOpenVpnSettings = {
            // Same deep link as Settings > Privacy: Android owns the
            // Always-on / Block-without-VPN switches.
            runCatching {
                context.startActivity(Intent("android.settings.VPN_SETTINGS"))
            }.recoverCatching {
                context.startActivity(Intent(AndroidSettings.ACTION_SETTINGS))
            }
        },
        onOpenBugReport = onOpenBugReport,
    )
}

/** Pure rendering of a [LeakShield.Report]; previewable and testable. */
@Composable
fun LeakShieldContent(
    report: LeakShield.Report,
    strings: LeakShieldStrings,
    onBack: (() -> Unit)? = null,
    onOpenVpnSettings: () -> Unit = {},
    onOpenBugReport: (() -> Unit)? = null,
) {
    Column(Modifier.fillMaxSize()) {
        FloatingTitleBar(
            title = strings.title,
            leading = {
                if (onBack != null) {
                    SoftIconButton(
                        onClick = onBack,
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = strings.backContentDescription,
                    )
                }
            },
        )
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = strings.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.softAppear(rise = 8.dp),
            )

            // Overall verdict. With today's data this is never
            // "proven": DNS, IPv6 and the kill switch are unmeasured,
            // and the card says exactly that instead of a green badge.
            Surface(
                shape = RoundedCornerShape(32.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().softAppear(delayMillis = 30, rise = 8.dp),
            ) {
                Row(
                    Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(stateColor(report.overall).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = stateColor(report.overall),
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = overallTitle(report.overall, strings),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = reasonText(report.overallReason, null, strings),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    StatePill(report.overall, strings)
                }
            }

            report.rows.forEachIndexed { index, row ->
                ShieldRowCard(
                    row = row,
                    strings = strings,
                    modifier = Modifier.softAppear(
                        delayMillis = 60 + index * 30,
                        rise = 8.dp,
                    ),
                )
            }

            // The kill switch lives in Android, not here: one honest
            // button to the system controls that actually provide it.
            Button(
                onClick = onOpenVpnSettings,
                modifier = Modifier.fillMaxWidth().softAppear(delayMillis = 240, rise = 8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text(strings.openVpnSettings)
            }
            if (onOpenBugReport != null) {
                OutlinedButton(
                    onClick = onOpenBugReport,
                    modifier = Modifier.fillMaxWidth().softAppear(delayMillis = 270, rise = 8.dp),
                ) {
                    Text(strings.bugReport)
                }
            }
            Spacer(
                Modifier.height(
                    com.aethergui.app.ui.LocalNavClearance.current + 16.dp,
                ),
            )
        }
    }
}

@Composable
private fun ShieldRowCard(
    row: LeakShield.Row,
    strings: LeakShieldStrings,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
            .premiumEdge(RoundedCornerShape(32.dp))
            .premiumSheenOnce(RoundedCornerShape(32.dp), key = row.state),
    ) {
        Row(
            Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(stateColor(row.state).copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = rowIcon(row.kind),
                    contentDescription = null,
                    tint = stateColor(row.state),
                    modifier = Modifier.size(24.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = rowTitle(row.kind, strings),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    StatePill(row.state, strings)
                }
                Text(
                    text = reasonText(row.reason, row, strings),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                if (row.kind == LeakShield.RowKind.IP &&
                    row.exitCountry.isNotBlank()
                ) {
                    Text(
                        text = strings.exitCountryFmt(row.exitCountry),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (row.kind == LeakShield.RowKind.DNS &&
                    row.dnsServers.isNotEmpty()
                ) {
                    Text(
                        text = strings.dnsServersFmt(
                            row.dnsServers.joinToString(", "),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatePill(state: LeakShield.ShieldState, strings: LeakShieldStrings) {
    val color = stateColor(state)
    Row(
        Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = when (state) {
                LeakShield.ShieldState.PROVEN -> Icons.Rounded.CheckCircle
                LeakShield.ShieldState.PARTIAL,
                LeakShield.ShieldState.EXPOSED -> Icons.Rounded.WarningAmber
                LeakShield.ShieldState.UNKNOWN -> Icons.Rounded.Info
            },
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = when (state) {
                LeakShield.ShieldState.PROVEN -> strings.stateProven
                LeakShield.ShieldState.PARTIAL -> strings.statePartial
                LeakShield.ShieldState.EXPOSED -> strings.stateExposed
                LeakShield.ShieldState.UNKNOWN -> strings.stateUnknown
            },
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1,
        )
    }
}

@Composable
private fun stateColor(state: LeakShield.ShieldState): Color = when (state) {
    LeakShield.ShieldState.PROVEN -> MaterialTheme.colorScheme.primary
    LeakShield.ShieldState.PARTIAL -> MaterialTheme.colorScheme.tertiary
    LeakShield.ShieldState.EXPOSED -> MaterialTheme.colorScheme.error
    LeakShield.ShieldState.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun rowIcon(kind: LeakShield.RowKind): ImageVector = when (kind) {
    LeakShield.RowKind.IP -> Icons.Rounded.Public
    LeakShield.RowKind.DNS -> Icons.Rounded.Dns
    LeakShield.RowKind.IPV6 -> Icons.Rounded.Router
    LeakShield.RowKind.KILL_SWITCH -> Icons.Rounded.Lock
    LeakShield.RowKind.SPLIT -> Icons.Rounded.CallSplit
}

private fun rowTitle(kind: LeakShield.RowKind, strings: LeakShieldStrings): String =
    when (kind) {
        LeakShield.RowKind.IP -> strings.rowIp
        LeakShield.RowKind.DNS -> strings.rowDns
        LeakShield.RowKind.IPV6 -> strings.rowIpv6
        LeakShield.RowKind.KILL_SWITCH -> strings.rowKillSwitch
        LeakShield.RowKind.SPLIT -> strings.rowSplit
    }

private fun overallTitle(
    state: LeakShield.ShieldState,
    strings: LeakShieldStrings,
): String = when (state) {
    LeakShield.ShieldState.PROVEN -> strings.overallProven
    LeakShield.ShieldState.PARTIAL -> strings.overallPartial
    LeakShield.ShieldState.EXPOSED -> strings.overallExposed
    LeakShield.ShieldState.UNKNOWN -> strings.overallUnknown
}

private fun reasonText(
    reason: LeakShield.Reason,
    row: LeakShield.Row?,
    strings: LeakShieldStrings,
): String = when (reason) {
    LeakShield.Reason.IP_MEASURED_DIFFERENT -> strings.ipMeasuredDifferent
    LeakShield.Reason.IP_MEASURED_SAME -> strings.ipMeasuredSame
    LeakShield.Reason.IP_NOT_MEASURED -> strings.ipNotMeasured
    LeakShield.Reason.IP_LOOKUP_OFF -> strings.ipLookupOff
    LeakShield.Reason.SOCKS_ONLY_PROXY_APPS -> strings.socksOnlyProxyApps
    LeakShield.Reason.NOT_CONNECTED -> strings.notConnected
    LeakShield.Reason.WHITELIST_EMPTY -> strings.whitelistEmpty
    LeakShield.Reason.BYPASS_CONFIGURED -> strings.bypassConfigured
    LeakShield.Reason.DNS_CONFIGURED_NOT_PROVEN -> strings.dnsConfiguredNotProven
    LeakShield.Reason.IPV6_ROUTED_NOT_PROVEN -> strings.ipv6RoutedNotProven
    LeakShield.Reason.KILL_SWITCH_ANDROID_OWNED -> strings.killSwitchAndroidOwned
    LeakShield.Reason.SPLIT_NONE -> strings.splitNone
    LeakShield.Reason.SPLIT_BYPASS -> strings.splitBypassFmt(
        row?.bypassCount ?: 0,
        row?.routeDirectCount ?: 0,
    )
    LeakShield.Reason.SPLIT_WHITELIST -> strings.splitWhitelistFmt(
        row?.bypassCount ?: 0,
    )
}
