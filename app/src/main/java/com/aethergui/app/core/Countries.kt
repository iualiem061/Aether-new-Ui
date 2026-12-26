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
     * v1.0.22: the regions Psiphon itself offers as egress picks
     * (--psiphon-region). Straight from Psiphon's published region list; the
     * core forwards the code verbatim and Psiphon picks the nearest server
     * that can land there. A region outside this list is politely ignored by
     * Psiphon, so the picker only offers real ones.
     */
    val PSIPHON_REGIONS: List<String> = listOf(
        "AT", "AU", "BE", "BR", "CA", "CH", "DE", "DK", "ES", "FI", "FR",
        "GB", "IN", "IT", "JP", "NL", "NO", "PL", "SE", "SG", "TR", "US",
    )

    /**
     * v1.0.18: the positive exit-country picks a method can actually reach,
     * straight from the core's own rules ("Leaving from another country" in
     * the v2.5.0 docs) - now per METHOD (the user's v1.0.22 ask: choosing a
     * protocol must list exactly the locations it can connect through):
     *  - masque and mim steer the exit only through the handshake helper,
     *    and the docs vouch for DE alone from Iranian lines ("from Iran,
     *    DE does"); any other positive pick used to spin the core forever
     *    on an --exit-loc it could never satisfy;
     *  - gool steers it through its public NAT64 list: NL, GB, FI, US;
     *  - psiphon / psiphon-only pick from Psiphon's own region list
     *    (--psiphon-region, dozens of countries);
     *  - everything else (wg, gool-classic, tor, the Xray family) picks its
     *    own exit and carries no exit country at all.
     */
    fun exitChoices(method: Method): List<String> = when (method) {
        Method.MASQUE, Method.MIM -> listOf("DE")
        Method.GOOL -> NAT64_CHOICES
        Method.PSIPHON, Method.PSIPHON_ONLY -> PSIPHON_REGIONS
        else -> emptyList()
    }

    /**
     * v1.0.22: the method-aware reachability answer. The picker puts these
     * FIRST with the "connects fine" divider; the connect-time gate refuses
     * a positive pick outside the list honestly (unchanged v1.0.18 contract).
     */
    fun methodReaches(method: Method, code: String): Boolean {
        val c = code.trim().uppercase(Locale.US)
        return exitChoices(method).contains(c)
    }

    /**
     * v1.0.19: the protocols that can positively land a session in [code],
     * used by the exit picker to badge every country with the tunnel that
     * actually reaches it. MASQUE/MiM ride the German handshake helper, gool
     * rides its public NAT64 list, and since v1.0.22 the Psiphon family rides
     * its own region list.
     */
    fun exitProtocols(code: String): List<Method> {
        val c = code.trim().uppercase(Locale.US)
        return buildList {
            when (c) {
                "DE" -> {
                    add(Method.MASQUE); add(Method.MIM)
                }
                "NL", "GB", "FI", "US" -> add(Method.GOOL)
                else -> {}
            }
            if (PSIPHON_REGIONS.contains(c)) add(Method.PSIPHON)
        }.distinct()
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
        if (t.startsWith("!")) {
            val blocked = t.drop(1).split(',').map { it.trim() }
                .filter { c -> c.length == 2 && c[0] in 'A'..'Z' && c[1] in 'A'..'Z' }
                .distinct()
            return if (blocked.isEmpty()) "" else "!" + blocked.joinToString(",")
        }
        val reachable = exitChoices(method).toSet() + "IR"
        return t.split(',').map { it.trim() }
            .filter { it in reachable }
            .distinct()
            .joinToString(",")
    }

    /** Short Persian display name for cards; never a long English truncation. */
    fun displayNameFa(code: String): String {
        val c = code.trim().uppercase(Locale.US)
        return when (c) {
            "US" -> "آمریکا"; "GB" -> "بریتانیا"; "AE" -> "امارات"; "DE" -> "آلمان"
            "NL" -> "هلند"; "FI" -> "فنلاند"; "FR" -> "فرانسه"; "TR" -> "ترکیه"
            "IR" -> "ایران"; "CA" -> "کانادا"; "CH" -> "سوئیس"; "SE" -> "سوئد"
            "NO" -> "نروژ"; "DK" -> "دانمارک"; "ES" -> "اسپانیا"; "IT" -> "ایتالیا"
            "PL" -> "لهستان"; "SG" -> "سنگاپور"; "JP" -> "ژاپن"; "IN" -> "هند"
            "BR" -> "برزیل"; "AU" -> "استرالیا"; "BE" -> "بلژیک"; "AT" -> "اتریش"
            else -> displayName(c, Locale("fa"))
        }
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
