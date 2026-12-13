package com.aethergui.app.core

/**
 * Curated SNI suggestions for --masque-sni. Every name here is served on the
 * Cloudflare edge, so the ClientHello keeps validating against the same CDN the
 * tunnel talks to; they are the names the censorship-circumvention community
 * keeps working while plain ones get filtered. Tap-to-fill in the profile
 * editor; comma separated lists are valid for the core.
 */
object SniPresets {
    val DOMAINS: List<String> = listOf(
        "www.cloudflare.com",
        "cdnjs.cloudflare.com",
        "cdn.jsdelivr.net",
        "www.speedtest.net",
        "discord.com",
        "discordapp.com",
        "media.discordapp.net",
        "dash.cloudflare.com",
        "blog.cloudflare.com",
        "community.cloudflare.com",
        "developer.cloudflare.com",
        "workers.cloudflare.com",
        "store.cloudflare.com",
        "www.visa.com.sg",
        "www.shopify.com",
        "pixiv.net",
    )
}
