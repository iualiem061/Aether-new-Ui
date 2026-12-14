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

    /** Tunnel startup deadline handed to the core (its default is only 30s). */
    const val STARTUP_SECS = 120

    fun build(profile: Profile, settings: Settings, filesDir: File): List<String> {
        val args = mutableListOf<String>()
        val bindAddr = if (settings.socksBindAll) "0.0.0.0" else "127.0.0.1"

        // Keep identities and last-connection files in app storage.
        args += listOf("--config", File(filesDir, "aether.toml").absolutePath)
        // --ip replaces the old hardcoded -4: the profile now owns the choice
        // (verified: "--ip <v4|v6|both>" in the v2.5.0 core help).
        args += listOf(
            "--ip", when (profile.ipVersion) {
                IpVersion.V4 -> "v4"
                IpVersion.V6 -> "v6"
                IpVersion.BOTH -> "both"
            },
        )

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
        // Handshake opener, masque family on HTTP/3 only ("--opener takes
        // auto, stun, quic-v2 or off"). AUTO stays silent so the core probes
        // both on its own.
        if (profile.method != Method.WG && profile.method != Method.GOOL_CLASSIC && !profile.h2 &&
            profile.opener != Opener.AUTO
        ) {
            args += listOf(
                "--opener", when (profile.opener) {
                    Opener.STUN -> "stun"
                    Opener.QUIC_V2 -> "quic-v2"
                    Opener.OFF -> "off"
                    Opener.AUTO -> "auto"
                },
            )
        }
        // Resolvers used INSIDE the tunnel ("--dns <list>"). Empty keeps the
        // core default (1.1.1.1,1.0.0.1); "off" would pass through verbatim.
        if (profile.tunnelDns.isNotBlank()) {
            val list = profile.tunnelDns.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(",")
            if (list.isNotEmpty()) args += listOf("--dns", list)
        }
        // Core v2.5.0 defaults to "firewall" noise on MASQUE and "balanced" on
        // WireGuard/gool, so OFF must be passed explicitly: leaving the flag
        // out silently turned the user's "off" back into the core default.
        args += listOf("--noize", noizeArg(profile.noize))
        if (profile.h2) args += "--h2"
        if (profile.fragment) {
            // Core v2.5.0: "--fragment ... the TLS ClientHello on the HTTP/2
            // transport AND on the calls to the WARP API, whatever the
            // transport". So it does NOT require --h2 (that is the 2.5.1
            // semantic); it already helps on HTTP/3 by splitting the WARP
            // API calls, which is what Iranian networks reset on.
            args += "--fragment"
            if (profile.fragmentSize > 0) args += listOf("--fragment-size", profile.fragmentSize.toString())
            if (profile.fragmentDelay > 0) args += listOf("--fragment-delay", profile.fragmentDelay.toString())
        }
        // ECH hides the server name inside an encrypted ClientHello; only the
        // MASQUE family carries it, and it needs the same methods as --masque-sni.
        if (profile.ech == Ech.OFF ||
            profile.method == Method.WG || profile.method == Method.GOOL_CLASSIC
        ) {
            // off
        } else {
            args += listOf("--ech", "auto")
        }

        args += listOf("--bind", "$bindAddr:${settings.socksPort}")
        if (settings.socksBindAll && profile.method == Method.TOR) {
            args += listOf("--tor-bind", "0.0.0.0:$TOR_PROXY_PORT")
        }

        // The core gives a tunnel 30s by default ("--startup-secs", printed as
        // "[!] tunnel startup timed out"). On throttled networks a fresh MASQUE
        // registration regularly needs longer, which made hand-made profiles
        // die inside the deadline while the built-in scan restarted its own
        // timer per gateway. Give it real room; the GUI keeps its own, longer
        // deadline and reports errors on its own.
        args += listOf("--startup-secs", STARTUP_SECS.toString())

        // Reuse the last endpoint that carried traffic (the -lastconn cache
        // beside the identities) - the session default of aether 2.5.x.
        // Only for scan-driven profiles: with an explicit --peer the user's
        // choice must always win, and "auto-accept the last known working
        // gateway" must never quietly override it.
        if (profile.peer.isBlank()) args += "--quick-reconnect"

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
