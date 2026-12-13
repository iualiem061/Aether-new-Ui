package com.aethergui.app.core

/**
 * Curated SNI suggestions for --masque-sni.
 *
 * Every name here was verified on 2026-12-13 by an automated check
 * (scripts/test_sni_domains.py): DNS resolves, TCP 443 answers, the TLS
 * handshake validates with the right certificate AND the address sits on
 * the Cloudflare edge, which is what the WARP MASQUE gateway requires.
 * Names that failed that check were removed - cdn.jsdelivr.net (Fastly,
 * not Cloudflare), pixiv.net (not on the edge) and store.cloudflare.com
 * (dead DNS) all silently broke every profile that used them.
 */
object SniPresets {

    data class Entry(
        val domain: String,
        /** Grouping key shown as a sticky header inside the picker. */
        val group: String,
        /** Short note about how the name behaves in restricted networks. */
        val note: Int? = null,
    )

    const val GROUP_CLOUDFLARE = "cloudflare"
    const val GROUP_POPULAR = "popular"
    const val GROUP_DISCORD = "discord"

    /** Verified 2026-12-13: DNS + TLS + Cloudflare-edge for every entry. */
    val DOMAINS: List<Entry> = listOf(
        // Cloudflare's own names - safest group, same owner as the gateway.
        Entry("www.cloudflare.com", GROUP_CLOUDFLARE, com.aethergui.app.R.string.sni_note_default),
        Entry("cdnjs.cloudflare.com", GROUP_CLOUDFLARE),
        Entry("dash.cloudflare.com", GROUP_CLOUDFLARE),
        Entry("blog.cloudflare.com", GROUP_CLOUDFLARE),
        Entry("community.cloudflare.com", GROUP_CLOUDFLARE),
        Entry("developer.cloudflare.com", GROUP_CLOUDFLARE),
        Entry("workers.cloudflare.com", GROUP_CLOUDFLARE),
        // Popular sites fronted by the same edge.
        Entry("www.speedtest.net", GROUP_POPULAR),
        Entry("www.shopify.com", GROUP_POPULAR),
        Entry("www.visa.com.sg", GROUP_POPULAR),
        Entry("www.paypal.com", GROUP_POPULAR),
        Entry("www.okta.com", GROUP_POPULAR),
        Entry("sso.teachable.com", GROUP_POPULAR),
        // Discord names: they live on the edge but are commonly filtered by
        // national DPI, so they are kept separate with a warning note.
        Entry("discord.com", GROUP_DISCORD, com.aethergui.app.R.string.sni_note_filtered),
        Entry("discordapp.com", GROUP_DISCORD, com.aethergui.app.R.string.sni_note_filtered),
        Entry("discord.gg", GROUP_DISCORD, com.aethergui.app.R.string.sni_note_filtered),
        Entry("media.discordapp.net", GROUP_DISCORD, com.aethergui.app.R.string.sni_note_filtered),
        Entry("cdn.discordapp.com", GROUP_DISCORD, com.aethergui.app.R.string.sni_note_filtered),
    )

    /** Group order used by the picker. */
    val GROUP_ORDER = listOf(GROUP_CLOUDFLARE, GROUP_POPULAR, GROUP_DISCORD)
}
