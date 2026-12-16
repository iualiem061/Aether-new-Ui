package com.aethergui.app.core

import java.util.Locale

/**
 * The full ISO 3166-1 alpha-2 list. Country flags ship as vector SVG assets in
 * assets/flags/<code>.svg (flagcdn, public domain); names come from the
 * system's own locale data, so they display localized in fa/ar/en with no
 * bundled translation tables. Emoji flags are deliberately not used.
 */
object Countries {

    val CODES: List<String> = listOf(
        "AD", "AE", "AF", "AG", "AI", "AL", "AM", "AO", "AQ", "AR", "AS", "AT", "AU", "AW", "AX", "AZ",
        "BA", "BB", "BD", "BE", "BF", "BG", "BH", "BI", "BJ", "BL", "BM", "BN", "BO", "BQ", "BR", "BS", "BT", "BV", "BW", "BY", "BZ",
        "CA", "CC", "CD", "CF", "CG", "CH", "CI", "CK", "CL", "CM", "CN", "CO", "CR", "CU", "CV", "CW", "CX", "CY", "CZ",
        "DE", "DJ", "DK", "DM", "DO", "DZ",
        "EC", "EE", "EG", "EH", "ER", "ES", "ET",
        "FI", "FJ", "FK", "FM", "FO", "FR",
        "GA", "GB", "GD", "GE", "GF", "GG", "GH", "GI", "GL", "GM", "GN", "GP", "GQ", "GR", "GS", "GT", "GU", "GW", "GY",
        "HK", "HM", "HN", "HR", "HT", "HU",
        "ID", "IE", "IL", "IM", "IN", "IO", "IQ", "IR", "IS", "IT",
        "JE", "JM", "JO", "JP",
        "KE", "KG", "KH", "KI", "KM", "KN", "KP", "KR", "KW", "KY", "KZ",
        "LA", "LB", "LC", "LI", "LK", "LR", "LS", "LT", "LU", "LV", "LY",
        "MA", "MC", "MD", "ME", "MF", "MG", "MH", "MK", "ML", "MM", "MN", "MO", "MP", "MQ", "MR", "MS", "MT", "MU", "MV", "MW", "MX", "MY", "MZ",
        "NA", "NC", "NE", "NF", "NG", "NI", "NL", "NO", "NP", "NR", "NU", "NZ",
        "OM",
        "PA", "PE", "PF", "PG", "PH", "PK", "PL", "PM", "PN", "PR", "PS", "PT", "PW", "PY",
        "QA",
        "RE", "RO", "RS", "RU", "RW",
        "SA", "SB", "SC", "SD", "SE", "SG", "SH", "SI", "SJ", "SK", "SL", "SM", "SN", "SO", "SR", "SS", "ST", "SV", "SX", "SY", "SZ",
        "TC", "TD", "TF", "TG", "TH", "TJ", "TK", "TL", "TM", "TN", "TO", "TR", "TT", "TV", "TW", "TZ",
        "UA", "UG", "UM", "US", "UY", "UZ",
        "VA", "VC", "VE", "VG", "VI", "VN", "VU",
        "WF", "WS",
        "YE", "YT",
        "ZA", "ZM", "ZW",
    )

    /** gool --nat64 accepts only these (plus "off"). */
    val NAT64_CHOICES: List<String> = listOf("NL", "GB", "FI", "US")

    /**
     * v1.0.18: the positive exit-country picks a method can actually reach,
     * straight from the core's own rules ("Leaving from another country" in
     * the v2.5.0 docs):
     *  - masque and mim steer the exit only through the handshake helper,
     *    and the docs vouch for DE alone from Iranian lines ("from Iran,
     *    DE does"); any other positive pick used to spin the core forever
     *    on an --exit-loc it could never satisfy;
     *  - gool steers it through its public NAT64 list: NL, GB, FI, US;
     *  - everything else (wg, gool-classic, tor, psiphon) picks its own exit
     *    and carries no exit country at all.
     */
    fun exitChoices(method: Method): List<String> = when (method) {
        Method.MASQUE, Method.MIM -> listOf("DE")
        Method.GOOL -> NAT64_CHOICES
        else -> emptyList()
    }

    /**
     * v1.0.19: the protocols that can positively land a session in [code],
     * used by the exit picker to badge every country with the tunnel that
     * actually reaches it. MASQUE/MiM ride the German handshake helper,
     * gool rides its public NAT64 list.
     */
    fun exitProtocols(code: String): List<Method> {
        val c = code.trim().uppercase(Locale.US)
        return when (c) {
            "DE" -> listOf(Method.MASQUE, Method.MIM)
            "NL", "GB", "FI", "US" -> listOf(Method.GOOL)
            else -> emptyList()
        }
    }

    /**
     * v1.0.19: format hygiene only. The picker now lists every ISO country
     * (badged with the protocol that reaches it), so the store must keep the
     * person's picks verbatim: silently dropping a country they chose rewrote
     * their config. The allow-list semantics of --exit-loc ("try each until
     * one answers") mean a mixed pick still settles on a reachable country;
     * a FULLY unreachable pick is refused honestly at connect time instead
     * (ConnectionManager). "!XX" block-lists and positive "IR" survive.
     */
    fun sanitizeExitLoc(method: Method, exitLoc: String): String {
        val t = exitLoc.trim().uppercase(Locale.US)
        if (t.isEmpty()) return ""
        if (t.startsWith("!")) return t
        return t.split(',').map { it.trim() }
            .filter { c -> c.length == 2 && c[0] in 'A'..'Z' && c[1] in 'A'..'Z' }
            .distinct()
            .joinToString(",")
    }

    /**
     * Localized country name from the system locale data; falls back to the
     * code itself when the platform has no entry.
     */
    fun displayName(code: String, inLocale: Locale = Locale.getDefault()): String {
        val c = code.trim().uppercase(Locale.US)
        if (c.length != 2) return code
        val name = Locale("", c).getDisplayCountry(inLocale)
        return if (name.isNullOrBlank() || name.equals(c, ignoreCase = true)) c else name
    }

    /** True when a bundled flag SVG exists for [code]. */
    fun hasFlag(code: String): Boolean {
        val c = code.trim().uppercase(Locale.US)
        return c.length == 2 && c[0] in 'A'..'Z' && c[1] in 'A'..'Z'
    }
}
