package com.aethergui.app.core

/**
 * Pure leak-protection decisions for the VPN builder and the leak badge.
 *
 * Two silent-failure shapes used to pass as protection:
 *
 *  - DNS: every entry of the free-text DNS setting was handed to
 *    VpnService.Builder.addDnsServer inside runCatching. A hostname or
 *    a typo is rejected by the builder and was swallowed; when EVERY
 *    entry was invalid the tunnel came up with no DNS server at all,
 *    and name resolution fell back to whatever the system picked.
 *    [sanitizeDnsServers] keeps only IP literals and guarantees at
 *    least one resolver, so the builder always gets a real list.
 *
 *  - The badge: "Protected" was decided by comparing the tunneled exit
 *    IP with the direct IP once at connect time. With split tunneling
 *    active, excluded (or non-selected) apps bypass the tunnel BY
 *    DESIGN and see the real IP - calling that state "Protected"
 *    without qualification is a false claim. [verdict] reports
 *    [Verdict.PARTIAL] there instead, and the UI withholds the badge.
 *
 * What this cannot decide, and does not claim to: DNS-over-TLS
 * (Private DNS) behaviour, WebRTC inside other apps, and traffic after
 * the tunnel drops (Android lockdown is a system switch the app can
 * only deep-link to). Those need on-device tests; see the audit report.
 */
object TunnelLeakGuard {

    enum class Verdict { PROTECTED, LEAKING, PARTIAL, UNKNOWN }

    /** Resolver used when the setting yields nothing usable. */
    const val FALLBACK_DNS = "1.1.1.1"

    /**
     * The DNS servers that may be handed to the VPN builder: IP literals
     * only (the builder rejects hostnames), de-duplicated, order kept.
     * Never empty - an empty list is how resolution escapes the tunnel's
     * own resolver choice.
     */
    fun sanitizeDnsServers(raw: String): List<String> {
        val valid = raw.split(',', ';', ' ', '\n', '\t')
            .map { it.trim() }
            .filter { isIpLiteral(it) }
            .distinct()
        return valid.ifEmpty { listOf(FALLBACK_DNS) }
    }

    fun isIpLiteral(value: String): Boolean {
        if (value.isEmpty()) return false
        return isIpv4Literal(value) || isIpv6Literal(value)
    }

    private fun isIpv4Literal(value: String): Boolean {
        val parts = value.split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            part.isNotEmpty() && part.length <= 3 &&
                part.all { it.isDigit() } &&
                (part.length == 1 || part[0] != '0') &&
                part.toInt() in 0..255
        }
    }

    private fun isIpv6Literal(value: String): Boolean {
        if (!value.contains(':')) return false
        // Zone ids ("fe80::1%wlan0") are interface-scoped; the builder
        // takes plain addresses only.
        if (value.contains('%')) return false
        val halves = value.split("::")
        if (halves.size > 2) return false
        fun groups(side: String): List<String>? {
            if (side.isEmpty()) return emptyList()
            val parts = side.split(':')
            // A trailing embedded IPv4 ("::ffff:1.2.3.4") counts as two
            // groups; accept it only in final position.
            val last = parts.last()
            val head = if (last.contains('.')) parts.dropLast(1) else parts
            if (last.contains('.') && !isIpv4Literal(last)) return null
            if (!head.all { g -> g.length in 1..4 && g.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' } }) {
                return null
            }
            return head + if (last.contains('.')) listOf("0", "0") else emptyList()
        }
        val left = groups(halves[0]) ?: return false
        if (halves.size == 1) return left.size == 8
        val right = groups(halves[1]) ?: return false
        // "::" must stand for at least one all-zero group.
        return left.size + right.size < 8
    }

    /**
     * The leak verdict for one comparison of tunneled vs direct exit.
     * [splitActive] means some apps bypass the tunnel by design (a
     * non-empty blacklist, or whitelist mode at all), so even a perfect
     * tunnel only partially protects the device.
     */
    fun verdict(
        mode: TrafficMode,
        tunneledIp: String?,
        directIp: String?,
        splitActive: Boolean,
    ): Verdict {
        // SOCKS mode tunnels nothing by itself; only apps pointed at the
        // proxy are covered, so no device-wide verdict exists.
        if (mode != TrafficMode.VPN) return Verdict.UNKNOWN
        if (tunneledIp.isNullOrBlank() || directIp.isNullOrBlank()) return Verdict.UNKNOWN
        if (tunneledIp == directIp) return Verdict.LEAKING
        return if (splitActive) Verdict.PARTIAL else Verdict.PROTECTED
    }

    /** True when the split settings let some app traffic bypass by design. */
    fun splitActive(mode: SplitMode, splitPackageCount: Int): Boolean = when (mode) {
        // Whitelist: everything not chosen goes direct, even with an
        // empty selection (then nothing at all is tunneled).
        SplitMode.WHITELIST -> true
        SplitMode.BLACKLIST -> splitPackageCount > 0
    }
}
