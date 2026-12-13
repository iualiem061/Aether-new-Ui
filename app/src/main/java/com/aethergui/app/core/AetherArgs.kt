package com.aethergui.app.core

import java.io.File

/**
 * Turns a [Profile] plus user settings into the exact command line for the
 * aether core. Flag behaviour follows Docs/DOCS.en.md of Aether v2.5.0:
 *
 *  - transports: --masque (default), --wg, --gool, --gool-classic, --mim
 *  - tor: --tor rides inside the tunnel (you -> WARP -> Tor -> internet)
 *  - endpoints: --peer ip:port, or --scan <mode> when the profile has none
 *  - identities: --config <dir>/aether.toml keeps registration beside the path
 */
object AetherArgs {

    /** The Tor exit proxy the core opens next to the main SOCKS listener. */
    const val TOR_PROXY_PORT = 1820

    fun build(profile: Profile, settings: Settings, filesDir: File): List<String> {
        val args = mutableListOf<String>()
        val bindAddr = if (settings.socksBindAll) "0.0.0.0" else "127.0.0.1"

        // Keep identities and last-connection files in app storage.
        args += listOf("--config", File(filesDir, "aether.toml").absolutePath)
        args += "-4"

        when (profile.method) {
            Method.MASQUE -> args += "--masque"
            Method.WG -> args += "--wg"
            Method.GOOL -> args += "--gool"
            Method.GOOL_CLASSIC -> args += "--gool-classic"
            Method.MIM -> args += "--mim"
            Method.TOR -> { args += "--masque"; args += "--tor" }
        }

        if (profile.method == Method.GOOL && profile.nat64.isNotBlank()) {
            args += listOf("--nat64", profile.nat64)
        }
        if (profile.exitLoc.isNotBlank()) {
            args += listOf("--exit-loc", profile.exitLoc)
        }
        if (profile.peer.isNotBlank()) {
            args += listOf("--peer", profile.peer)
        } else {
            // Core accepts: turbo | balanced | thorough | verified | ironclad.
            args += listOf("--scan", scanArg(profile.scanMode))
        }
        if (profile.sni.isNotBlank() && profile.method != Method.WG && profile.method != Method.GOOL_CLASSIC) {
            // Comma list without spaces: the core picks one name per handshake.
            args += listOf("--masque-sni", profile.sni.split(',').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(","))
        }
        when (noizeArg(profile.noize)) {
            "off" -> {}
            else -> args += listOf("--noize", noizeArg(profile.noize))
        }
        if (profile.h2) args += "--h2"
        if (profile.fragment) args += "--fragment"

        args += listOf("--bind", "$bindAddr:${settings.socksPort}")
        if (settings.socksBindAll && profile.method == Method.TOR) {
            args += listOf("--tor-bind", "0.0.0.0:$TOR_PROXY_PORT")
        }

        args += splitQuoted(settings.argsExtra)
        args += splitQuoted(profile.extraArgs)
        return args
    }

    /** Splits a flag string on whitespace, honouring double quotes. */

    /** Core spellings for --scan; legacy GUI values are folded onto real ones. */
    fun scanArg(mode: ScanMode): String = when (mode) {
        ScanMode.TURBO -> "turbo"
        ScanMode.BALANCED -> "balanced"
        ScanMode.THOROUGH -> "thorough"
        ScanMode.VERIFIED -> "verified"
        ScanMode.IRONCLAD -> "ironclad"
        @Suppress("DEPRECATION")
        ScanMode.STEALTH -> "verified"
    }

    /** Core spellings for --noize: off | light | firewall | balanced | gfw | aggressive. */
    fun noizeArg(profile: Noize): String = when (profile) {
        Noize.OFF -> "off"
        Noize.LIGHT -> "light"
        Noize.BALANCED -> "balanced"
        Noize.FIREWALL -> "firewall"
        Noize.GFW -> "gfw"
        Noize.AGGRESSIVE -> "aggressive"
        @Suppress("DEPRECATION")
        Noize.NORMAL -> "light"
    }

    fun splitQuoted(line: String): List<String> {
        val out = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var hasToken = false
        for (c in line) {
            when {
                c == '"' -> { inQuotes = !inQuotes; hasToken = true }
                c.isWhitespace() && !inQuotes -> {
                    if (hasToken || current.isNotEmpty()) { out += current.toString(); current.clear(); hasToken = false }
                }
                else -> { current.append(c); hasToken = true }
            }
        }
        if (current.isNotEmpty() || hasToken) out += current.toString()
        return out
    }

    /** Deletes registration files; the next start registers a fresh device. */
    fun resetIdentities(filesDir: File) {
        val names = listOf(
            "aether.toml", "aether-masque.toml", "aether-wg.toml",
        )
        names.forEach { File(filesDir, it).delete() }
        filesDir.listFiles { f -> f.name.endsWith("-lastconn.toml") }?.forEach { it.delete() }
    }
}
