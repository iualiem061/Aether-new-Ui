package com.aethergui.app.core

/**
 * Curated SNI suggestions for --masque-sni.
 *
 * Every entry was re-verified on 2026-12-14 by a live automated check
 * (scripts/test_sni_v2.py) and re-verified again on 2026-12-19 (the v1.1.6
 * protocol audit): DNS resolves, TCP 443 answers and the TLS handshake
 * validates. Entries in the Cloudflare groups additionally sit on
 * the Cloudflare edge (verified with /cdn-cgi/trace), which is what the WARP
 * MASQUE gateway needs: the handshake is sent to the WARP endpoint address
 * with this name inside the ClientHello, and only an edge that owns the name
 * answers with the right certificate.
 *
 * The "other" group keeps names that are NOT on the Cloudflare edge
 * (github.com on Azure, speedtest.net on Fastly, yahoo.com, verizon.com on
 * Akamai, hyundai.com, elsevier.com on AWS, tgju.org on Hetzner). They stay
 * in the list because they were asked for, but they carry an honest warning:
 * a WARP MASQUE handshake with these names can fail on some networks.
 */
object SniPresets {

    data class Entry(
        val domain: String,
        /** Grouping key shown as a sticky header inside the picker. */
        val group: String,
        /** Short note about how the name behaves in restricted networks. */
        val note: Int? = null,
    )

    const val GROUP_AI = "ai"
    const val GROUP_CLOUDFLARE = "cloudflare"
    const val GROUP_POPULAR = "popular"
    const val GROUP_STUDY = "study"
    const val GROUP_IRAN = "iran"
    const val GROUP_DISCORD = "discord"
    const val GROUP_OTHER = "other"

    /** Verified 2026-12-14: DNS + TLS for every entry; Cloudflare-edge for all but GROUP_OTHER. */
    val DOMAINS: List<Entry> = listOf(
        // AI / ChatGPT family - all on the Cloudflare edge, verified.
        Entry("chatgpt.com", GROUP_AI, com.aethergui.app.R.string.sni_note_default),
        Entry("www.chatgpt.com", GROUP_AI),
        Entry("chat.openai.com", GROUP_AI),
        Entry("ws.chatgpt.com", GROUP_AI),
        Entry("android.chat.openai.com", GROUP_AI),
        Entry("tcr9i.chat.openai.com", GROUP_AI),
        Entry("grok.com", GROUP_AI),
        // Cloudflare's own names - safest group, same owner as the gateway.
        Entry("www.cloudflare.com", GROUP_CLOUDFLARE, com.aethergui.app.R.string.sni_note_default),
        Entry("cdnjs.cloudflare.com", GROUP_CLOUDFLARE),
        Entry("dash.cloudflare.com", GROUP_CLOUDFLARE),
        Entry("blog.cloudflare.com", GROUP_CLOUDFLARE),
        Entry("community.cloudflare.com", GROUP_CLOUDFLARE),
        Entry("developer.cloudflare.com", GROUP_CLOUDFLARE),
        Entry("workers.cloudflare.com", GROUP_CLOUDFLARE),
        Entry("cloudflareinsights.com", GROUP_CLOUDFLARE),
        // Popular sites fronted by the same edge, verified.
        Entry("chess.com", GROUP_POPULAR),
        Entry("hcaptcha.com", GROUP_POPULAR),
        Entry("app.hubspot.com", GROUP_POPULAR),
        Entry("ilovepdf.com", GROUP_POPULAR),
        Entry("speedtest.org", GROUP_POPULAR),
        Entry("www.speedtest.net", GROUP_POPULAR),
        Entry("npmjs.com", GROUP_POPULAR),
        Entry("www.shopify.com", GROUP_POPULAR),
        Entry("www.visa.com.sg", GROUP_POPULAR),
        Entry("www.okta.com", GROUP_POPULAR),
        Entry("sso.teachable.com", GROUP_POPULAR),
        // Study / research names on the edge, verified.
        Entry("sciencedirect.com", GROUP_STUDY),
        Entry("scopus.com", GROUP_STUDY),
        Entry("researchgate.net", GROUP_STUDY),
        Entry("tandfonline.com", GROUP_STUDY),
        Entry("sourceforge.net", GROUP_STUDY),
        // Iranian sites on the edge (qaraati, iranva, masterwow verified;
        // tgju is kept in this group but is NOT on the edge, see note).
        Entry("qaraati.ir", GROUP_IRAN),
        Entry("iranva.ir", GROUP_IRAN),
        Entry("masterwow.ir", GROUP_IRAN),
        Entry("tgju.org", GROUP_IRAN, com.aethergui.app.R.string.sni_note_not_cf),
        // Discord names: they live on the edge but are commonly filtered by
        // national DPI, so they are kept separate with a warning note.
        Entry("discord.com", GROUP_DISCORD, com.aethergui.app.R.string.sni_note_filtered),
        Entry("discordapp.com", GROUP_DISCORD, com.aethergui.app.R.string.sni_note_filtered),
        Entry("discord.gg", GROUP_DISCORD, com.aethergui.app.R.string.sni_note_filtered),
        Entry("media.discordapp.net", GROUP_DISCORD, com.aethergui.app.R.string.sni_note_filtered),
        Entry("cdn.discordapp.com", GROUP_DISCORD, com.aethergui.app.R.string.sni_note_filtered),
        // Asked for, but NOT on the Cloudflare edge (verified 2026-12-14):
        // the WARP MASQUE handshake may fail with these on some networks.
        Entry("github.com", GROUP_OTHER, com.aethergui.app.R.string.sni_note_not_cf),
        Entry("speedtest.net", GROUP_OTHER, com.aethergui.app.R.string.sni_note_not_cf),
        Entry("yahoo.com", GROUP_OTHER, com.aethergui.app.R.string.sni_note_not_cf),
        Entry("verizon.com", GROUP_OTHER, com.aethergui.app.R.string.sni_note_not_cf),
        Entry("hyundai.com", GROUP_OTHER, com.aethergui.app.R.string.sni_note_not_cf),
        Entry("elsevier.com", GROUP_OTHER, com.aethergui.app.R.string.sni_note_not_cf),
    )

    /** Group order used by the picker: safest groups first, risky last. */
    val GROUP_ORDER = listOf(
        GROUP_AI, GROUP_CLOUDFLARE, GROUP_POPULAR, GROUP_STUDY,
        GROUP_IRAN, GROUP_DISCORD, GROUP_OTHER,
    )
}
