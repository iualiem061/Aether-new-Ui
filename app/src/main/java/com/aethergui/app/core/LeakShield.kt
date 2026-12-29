package com.aethergui.app.core

/**
 * Honest leak-shield model (priority 4).
 *
 * The old badge collapsed everything into `ipProtected: Boolean?`, so
 * PARTIAL (split tunneling), UNKNOWN (no measurement), SOCKS mode and
 * "IP lookup switched off" all rendered as the same "-" on the exit
 * card, and a single connect-time IP comparison could read as blanket
 * "Protected" while DNS, IPv6 and the kill switch had never been
 * measured at all.
 *
 * This model keeps those states apart and never upgrades configuration
 * into proof:
 *
 *  - [ShieldState.PROVEN] is used only where something was actually
 *    measured (tunneled exit != direct exit) or is a plain settings
 *    fact (no split bypass configured).
 *  - DNS and IPv6 are [ShieldState.UNKNOWN] in VPN mode: the builder
 *    is fail-closed (sanitized DNS list, `::/0` route or no connect),
 *    but Private DNS (DoT) behaviour and per-method IPv6 forwarding
 *    are not proven on this device, and the exit trace is
 *    single-family. Configured is not the same as proven.
 *  - The kill switch is always [ShieldState.UNKNOWN] from inside the
 *    app: only Android's Always-on VPN + "Block connections without
 *    VPN" provides it, the app can neither set nor reliably read it,
 *    and after a final error / disconnect / revoke traffic goes
 *    direct. The screen deep-links to the system VPN settings.
 *  - SOCKS mode is [ShieldState.PARTIAL] everywhere: only apps pointed
 *    at the proxy are covered; everything else, DNS and IPv6 included,
 *    goes direct.
 *  - The overall verdict can therefore never be PROVEN with the data
 *    the app has today. That is deliberate honesty, not a bug: the
 *    day a real DNS/IPv6/lockdown measurement exists, it can earn it.
 *
 * Pure logic, no Android types, so every state is unit-testable.
 * The UI maps [Reason] to localized strings; nothing here is user text.
 */
object LeakShield {

    enum class ShieldState {
        /** Measured, or a plain settings fact. */
        PROVEN,

        /** Some traffic is covered, some bypasses by design. */
        PARTIAL,

        /** Traffic is going direct / the tunnel is not carrying it. */
        EXPOSED,

        /** Not measured. Never render this as protection. */
        UNKNOWN,
    }

    enum class RowKind { IP, DNS, IPV6, KILL_SWITCH, SPLIT }

    /** Why a row is in its state; the UI owns the wording. */
    enum class Reason {
        /** VPN up, tunneled exit measured different from direct exit. */
        IP_MEASURED_DIFFERENT,

        /** VPN up, tunneled exit equals the direct address. */
        IP_MEASURED_SAME,

        /** Connected, but no usable exit/direct comparison exists. */
        IP_NOT_MEASURED,

        /** The person switched IP lookups off; nothing was asked. */
        IP_LOOKUP_OFF,

        /** SOCKS: only apps using the proxy are covered. */
        SOCKS_ONLY_PROXY_APPS,

        /** No live session to judge. */
        NOT_CONNECTED,

        /** Whitelist split with an empty selection tunnels nothing. */
        WHITELIST_EMPTY,

        /** Split / route-direct bypass exists; see the split row. */
        BYPASS_CONFIGURED,

        /** Builder DNS is fail-closed, resolution itself unmeasured. */
        DNS_CONFIGURED_NOT_PROVEN,

        /** TUN routes ::/0 fail-closed, forwarding unmeasured. */
        IPV6_ROUTED_NOT_PROVEN,

        /** Only Android Always-on + Block-without-VPN provides this. */
        KILL_SWITCH_ANDROID_OWNED,

        /** No split bypass configured (own app excluded for the core). */
        SPLIT_NONE,

        /** Blacklist / smart bypass / route-direct lets apps go direct. */
        SPLIT_BYPASS,

        /** Whitelist: only chosen apps are tunneled. */
        SPLIT_WHITELIST,
    }

    data class Row(
        val kind: RowKind,
        val state: ShieldState,
        val reason: Reason,
        /** Measured exit country (IP row), when known. Never an address. */
        val exitCountry: String = "",
        /** Sanitized resolver list handed to the builder (DNS row). */
        val dnsServers: List<String> = emptyList(),
        /** Bypass package count (split row). */
        val bypassCount: Int = 0,
        /** `--route-direct` entry count (split row). */
        val routeDirectCount: Int = 0,
    )

    data class Report(
        val overall: ShieldState,
        val overallReason: Reason,
        val rows: List<Row>,
    ) {
        fun row(kind: RowKind): Row = rows.first { it.kind == kind }
    }

    /**
     * Everything the model may look at, all of it already-existing app
     * data. [exitIp]/[originIp] are the measured tunneled/direct
     * probes; addresses are compared here and never copied into the
     * report (only the exit country leaves this function).
     */
    data class Input(
        val connectionState: ConnectionState,
        /** Live session mode; null when no session owns one. */
        val mode: TrafficMode?,
        val exitIp: IpInfo?,
        val originIp: IpInfo?,
        val ipLookupEnabled: Boolean,
        val splitMode: SplitMode,
        val splitPackageCount: Int,
        val smartIranianBypass: Boolean,
        /** Entries in the active profile's `--route-direct` list. */
        val routeDirectCount: Int,
        /** Raw free-text DNS setting; sanitized exactly like the builder. */
        val dnsServersRaw: String,
    )

    fun evaluate(input: Input): Report {
        val connected = input.connectionState == ConnectionState.CONNECTED
        val mode = input.mode
        val splitActive = TunnelLeakGuard.splitActive(
            input.splitMode,
            input.splitPackageCount,
        )
        // Smart bypass folds its packages into splitPackages at connect,
        // so a non-empty blacklist already counts it; the flag alone
        // (before the first sync) still means bypass is intended.
        val bypassConfigured = splitActive ||
            input.smartIranianBypass ||
            input.routeDirectCount > 0
        val whitelistEmpty = input.splitMode == SplitMode.WHITELIST &&
            input.splitPackageCount == 0

        val ipRow = ipRow(input, connected, mode, bypassConfigured, whitelistEmpty)
        val dnsRow = Row(
            kind = RowKind.DNS,
            state = when {
                !connected || mode == null -> ShieldState.UNKNOWN
                mode == TrafficMode.SOCKS -> ShieldState.PARTIAL
                else -> ShieldState.UNKNOWN
            },
            reason = when {
                !connected || mode == null -> Reason.NOT_CONNECTED
                mode == TrafficMode.SOCKS -> Reason.SOCKS_ONLY_PROXY_APPS
                else -> Reason.DNS_CONFIGURED_NOT_PROVEN
            },
            dnsServers = TunnelLeakGuard.sanitizeDnsServers(input.dnsServersRaw),
        )
        val ipv6Row = Row(
            kind = RowKind.IPV6,
            state = when {
                !connected || mode == null -> ShieldState.UNKNOWN
                mode == TrafficMode.SOCKS -> ShieldState.PARTIAL
                else -> ShieldState.UNKNOWN
            },
            reason = when {
                !connected || mode == null -> Reason.NOT_CONNECTED
                mode == TrafficMode.SOCKS -> Reason.SOCKS_ONLY_PROXY_APPS
                else -> Reason.IPV6_ROUTED_NOT_PROVEN
            },
        )
        // Android owns Always-on / Block-without-VPN. The app cannot
        // set it and must not claim it, connected or not.
        val killSwitchRow = Row(
            kind = RowKind.KILL_SWITCH,
            state = ShieldState.UNKNOWN,
            reason = Reason.KILL_SWITCH_ANDROID_OWNED,
        )
        val splitRow = splitRow(input, whitelistEmpty)

        val (overall, overallReason) = when {
            !connected || mode == null ->
                ShieldState.UNKNOWN to Reason.NOT_CONNECTED
            ipRow.state == ShieldState.EXPOSED ->
                ShieldState.EXPOSED to ipRow.reason
            mode == TrafficMode.SOCKS ->
                ShieldState.PARTIAL to Reason.SOCKS_ONLY_PROXY_APPS
            bypassConfigured ->
                ShieldState.PARTIAL to Reason.BYPASS_CONFIGURED
            ipRow.state == ShieldState.UNKNOWN ->
                ShieldState.UNKNOWN to ipRow.reason
            // IP measured different, no bypass: still only PARTIAL
            // overall, because DNS / IPv6 / kill switch are unproven.
            else -> ShieldState.PARTIAL to Reason.DNS_CONFIGURED_NOT_PROVEN
        }

        return Report(
            overall = overall,
            overallReason = overallReason,
            rows = listOf(ipRow, dnsRow, ipv6Row, killSwitchRow, splitRow),
        )
    }

    private fun ipRow(
        input: Input,
        connected: Boolean,
        mode: TrafficMode?,
        bypassConfigured: Boolean,
        whitelistEmpty: Boolean,
    ): Row {
        val exitCountry = input.exitIp?.loc.orEmpty()
        if (!connected || mode == null) {
            return Row(RowKind.IP, ShieldState.UNKNOWN, Reason.NOT_CONNECTED)
        }
        if (mode == TrafficMode.SOCKS) {
            return Row(
                RowKind.IP, ShieldState.PARTIAL,
                Reason.SOCKS_ONLY_PROXY_APPS, exitCountry = exitCountry,
            )
        }
        // Whitelist with nothing chosen: the VPN is up but no app is
        // inside it. The SOCKS exit probe still differs from direct,
        // which used to read as PARTIAL; the device is in fact exposed.
        if (whitelistEmpty) {
            return Row(
                RowKind.IP, ShieldState.EXPOSED,
                Reason.WHITELIST_EMPTY, exitCountry = exitCountry,
            )
        }
        if (!input.ipLookupEnabled) {
            return Row(
                RowKind.IP, ShieldState.UNKNOWN,
                Reason.IP_LOOKUP_OFF, exitCountry = exitCountry,
            )
        }
        val verdict = TunnelLeakGuard.verdict(
            mode = mode,
            tunneledIp = input.exitIp?.ip,
            directIp = input.originIp?.ip,
            splitActive = bypassConfigured,
        )
        return when (verdict) {
            TunnelLeakGuard.Verdict.PROTECTED -> Row(
                RowKind.IP, ShieldState.PROVEN,
                Reason.IP_MEASURED_DIFFERENT, exitCountry = exitCountry,
            )
            TunnelLeakGuard.Verdict.PARTIAL -> Row(
                RowKind.IP, ShieldState.PARTIAL,
                Reason.BYPASS_CONFIGURED, exitCountry = exitCountry,
            )
            TunnelLeakGuard.Verdict.LEAKING -> Row(
                RowKind.IP, ShieldState.EXPOSED,
                Reason.IP_MEASURED_SAME, exitCountry = exitCountry,
            )
            TunnelLeakGuard.Verdict.UNKNOWN -> Row(
                RowKind.IP, ShieldState.UNKNOWN,
                Reason.IP_NOT_MEASURED, exitCountry = exitCountry,
            )
        }
    }

    private fun splitRow(input: Input, whitelistEmpty: Boolean): Row {
        val bypassCount = input.splitPackageCount
        return when {
            whitelistEmpty -> Row(
                kind = RowKind.SPLIT,
                state = ShieldState.EXPOSED,
                reason = Reason.WHITELIST_EMPTY,
                bypassCount = bypassCount,
                routeDirectCount = input.routeDirectCount,
            )
            input.splitMode == SplitMode.WHITELIST -> Row(
                kind = RowKind.SPLIT,
                state = ShieldState.PARTIAL,
                reason = Reason.SPLIT_WHITELIST,
                bypassCount = bypassCount,
                routeDirectCount = input.routeDirectCount,
            )
            bypassCount > 0 || input.smartIranianBypass ||
                input.routeDirectCount > 0 -> Row(
                kind = RowKind.SPLIT,
                state = ShieldState.PARTIAL,
                reason = Reason.SPLIT_BYPASS,
                bypassCount = bypassCount,
                routeDirectCount = input.routeDirectCount,
            )
            else -> Row(
                kind = RowKind.SPLIT,
                state = ShieldState.PROVEN,
                reason = Reason.SPLIT_NONE,
            )
        }
    }

    /** `--route-direct` entries in a profile's comma list. */
    fun routeDirectCount(routeDirect: String): Int =
        routeDirect.split(',', ';', '\n')
            .count { it.trim().isNotEmpty() }
}
