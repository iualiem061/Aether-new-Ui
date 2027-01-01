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

    /** The Psiphon exit proxy the core opens next to the main SOCKS listener
     *  with --psiphon (the core's default --psiphon-bind is 127.0.0.1:1821). */
    const val PSIPHON_PROXY_PORT = 1821

    /** Tunnel startup deadline handed to the core (its default is only 30s). */
    const val STARTUP_SECS = 120

    /** Wider startup window for the Psiphon family: a hard line can take minutes. */
    const val PSIPHON_STARTUP_SECS = 240

    /** v1.0.17: directory under the app's files storage where every profile
     *  owns a PRIVATE identity directory. The core writes its registration
     *  (aether.toml, aether-masque.toml, ...) and its cached last endpoint
     *  (*-lastconn.toml) BESIDE the --config path, so a per-profile config
     *  path makes each created config fully independent: two configs with the
     *  same protocol but different locations no longer share one cached
     *  gateway that pins the first config's exit. */
    private const val IDS_DIR = "ids"

    /** The private identity directory of one profile. */
    fun identityDir(filesDir: File, profileId: String): File =
        File(File(filesDir, IDS_DIR), profileId)

    fun build(profile: Profile, settings: Settings, filesDir: File): List<String> {
        val args = mutableListOf<String>()
        val bindAddr = if (settings.socksBindAll) "0.0.0.0" else "127.0.0.1"

        // Keep identities and last-connection files in app storage - one
        // private directory per profile (v1.0.17). Falls back to the legacy
        // shared path only when the directory cannot be created.
        val idDir = identityDir(filesDir, profile.id)
        val configPath = if (idDir.exists() || idDir.mkdirs()) {
            File(idDir, "aether.toml")
        } else {
            File(filesDir, "aether.toml")
        }
        args += listOf("--config", configPath.absolutePath)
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
            // Plain Tor, no WARP underneath: the main SOCKS port IS Tor.
            Method.TOR_ONLY -> args += "--tor-only"
            // Psiphon rides inside the WARP tunnel: the usual proxy keeps the
            // warp exit and a second one (--psiphon-bind, 1821) comes out of
            // psiphon. Psiphon-only drops WARP entirely: the main SOCKS port
            // IS psiphon, so the exit is abroad by design - the real foreign
            // exit that free WARP can never hand out from Iran.
            Method.PSIPHON -> { args += "--masque"; args += "--psiphon" }
            Method.PSIPHON_ONLY -> args += "--psiphon-only"
            Method.TOR_REVERSE -> { args += "--masque"; args += "--tor-reverse" }
            Method.PSIPHON_REVERSE -> { args += "--masque"; args += "--psiphon-reverse" }
            // Zero Trust is MASQUE enrolment into an organization. The
            // team and auth values deliberately do NOT ride argv (see
            // envFor): only the non-secret gateway switch is a flag.
            Method.ZERO_TRUST -> {
                args += "--masque"
                if (profile.zeroTrustGateway) args += "--gateway"
            }
            // v1.0.20: the Xray family never reaches the aether binary -
            // Engines routes it to XrayProcess. Kept explicit so a routing
            // mistake can never silently build an aether argv for it.
            // v1.0.22: Shadowsocks and Hysteria2 ride the same engine.
            Method.VLESS, Method.TROJAN, Method.VMESS, Method.SS, Method.HYSTERIA2 -> {}
        }

        // v1.0.15, from PattNG's AetherKeys: a custom registration API
        // frontend (--api-address/--api-sni/--api-host) for lines where the
        // built-in enroll endpoint is blocked, and a preferred Psiphon exit
        // region. Only passed when the profile actually carries a value, so
        // the core defaults stay untouched otherwise.
        if (profile.method != Method.PSIPHON_ONLY && profile.method != Method.TOR_ONLY) {
            profile.apiAddress.trim().takeIf { it.isNotEmpty() }?.let {
                args += listOf("--api-address", it)
            }
            profile.apiSni.trim().takeIf { it.isNotEmpty() }?.let {
                args += listOf("--api-sni", it)
            }
            profile.apiHost.trim().takeIf { it.isNotEmpty() }?.let {
                args += listOf("--api-host", it)
            }
        }
        if (profile.method == Method.PSIPHON || profile.method == Method.PSIPHON_ONLY || profile.method == Method.PSIPHON_REVERSE) {
            profile.psiphonRegion.trim().takeIf { it.isNotEmpty() }?.let {
                args += listOf("--psiphon-region", it)
            }
        }

        if (profile.method == Method.GOOL && profile.nat64.isNotBlank()) {
            args += listOf("--nat64", profile.nat64)
        }
        // Tor bridge policy (v1.0.12): the core fetches obfs4 bridges on its
        // own when plain Tor looks blocked; the profile only nudges that
        // judgment - straight to bridges, or never at all.
        if (profile.method.torFamily) {
            when (profile.torBridges) {
                TorBridges.BRIDGES_FIRST -> args += "--tor-bridges"
                TorBridges.OFF -> args += "--no-tor-bridges"
                TorBridges.AUTO -> {}
            }
        }
        // v1.0.18: the exit policy goes through Countries.sanitizeExitLoc so
        // the core never sees a positive country the method cannot reach -
        // an unsatisfiable --exit-loc is exactly what made gool+DE and
        // masque+US reconnect forever. "!IR" and a positive "IR" survive.
        val effLoc = Countries.sanitizeExitLoc(profile.method, profile.exitLoc)
        if (effLoc.isNotBlank() && profile.method.routeFamily) {
            args += listOf("--exit-loc", effLoc)
        }
        // Foreign exit at full speed: the HTTP/3 handshake goes abroad via a
        // helper (psiphon in a named region, or the given proxy) and the QUIC
        // connection then moves to this line, keeping the helper's country tag.
        // TCP (h2) cannot move addresses, so the flag is HTTP/3-only, and the
        // core docs pin it to IPv4 gateways. Tor/Psiphon decide their own
        // exit, so only the plain route family carries it.
        if (profile.handshakeVia.isNotBlank() && !profile.h2 &&
            profile.method.routeFamily && profile.ipVersion != IpVersion.V6
        ) {
            args += listOf("--handshake-via", profile.handshakeVia.trim())
        } else if (
            effLoc.isNotBlank() && effLoc != "IR" && profile.handshakeVia.isBlank() &&
            !profile.h2 && profile.ipVersion != IpVersion.V6 &&
            (profile.method == Method.MASQUE || profile.method == Method.MIM)
        ) {
            // A plain WARP session always geolocates to the client's own
            // country (Cloudflare anchors the egress there), so an exit
            // policy alone can never pass from Iran - the verify loop just
            // spins forever. Move the handshake abroad instead: the core
            // docs vouch for DE from Iranian lines ("from Iran, DE does")
            // and --exit-loc then reads the helper's region and passes.
            // v1.0.18: with sanitizeExitLoc the only positives that arrive
            // here are DE (the helper's own region, so the policy matches)
            // and "!IR" (any foreign exit passes, DE included); a positive
            // "IR" deliberately skips the helper and keeps the egress home.
            args += listOf("--handshake-via", "DE")
        }
        // Every dial the core makes (registration, handshake, data) goes
        // through this upstream proxy - chaining aether behind another proxy.
        if (profile.upstreamProxy.isNotBlank()) {
            args += listOf("--upstream", profile.upstreamProxy.trim())
        }
        if (profile.peer.isNotBlank() && profile.method != Method.PSIPHON_ONLY &&
            profile.method != Method.TOR_ONLY
        ) {
            args += listOf("--peer", profile.peer)
        } else if (profile.method != Method.PSIPHON_ONLY && profile.method != Method.TOR_ONLY) {
            // Core accepts: turbo | balanced | thorough | verified | ironclad.
            args += listOf("--scan", scanArg(profile.scanMode))
        }
        if (profile.sni.isNotBlank() && profile.method.masqueCarrier) {
            // Comma list without spaces: the core picks one name per handshake.
            args += listOf("--masque-sni", profile.sni.split(',').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(","))
        }
        // Handshake opener, masque carriers on HTTP/3 only ("--opener takes
        // auto, stun, quic-v2 or off"). AUTO stays silent so the core probes
        // both on its own.
        if (profile.method.masqueCarrier && !profile.h2 && profile.opener != Opener.AUTO) {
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
        if (profile.tunnelDns.isNotBlank() && profile.method != Method.TOR_ONLY) {
            val list = profile.tunnelDns.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(",")
            if (list.isNotEmpty()) args += listOf("--dns", list)
        }
        // Core v2.5.0 defaults to "firewall" noise on MASQUE and "balanced" on
        // WireGuard/gool, so OFF must be passed explicitly: leaving the flag
        // out silently turned the user's "off" back into the core default.
        if (profile.method != Method.TOR_ONLY) {
            args += listOf("--noize", noizeArg(profile.noize))
        }
        if (profile.h2 && profile.method != Method.TOR_ONLY) args += "--h2"
        if (profile.fragment && profile.method != Method.TOR_ONLY) {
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
        // MASQUE carriers have it, and it needs the same methods as --masque-sni.
        if (profile.ech == Ech.OFF || !profile.method.masqueCarrier) {
            // off
        } else {
            args += listOf("--ech", "auto")
        }
        // Custom resolver for the ECH config lookup (cloudflare-ech.com by
        // default); only meaningful when ECH is on.
        if (profile.echDns.isNotBlank() && profile.ech == Ech.AUTO && profile.method.masqueCarrier) {
            args += listOf("--ech-dns", profile.echDns.trim())
        }
        // Ordered TLS key-share groups. The profile wins; otherwise the
        // global fingerprint preset from Settings applies (v1.0.11).
        if (profile.tlsGroups.isNotBlank() && profile.method != Method.TOR_ONLY) {
            args += listOf("--tls-groups", profile.tlsGroups.trim())
        } else if (settings.tlsFingerprint != TlsFingerprint.DEFAULT &&
            profile.method != Method.TOR_ONLY
        ) {
            args += listOf("--tls-groups", tlsGroupsFor(settings.tlsFingerprint))
        }

        // WireGuard-family keepalive: holds the NAT mapping open. The
        // profile's own value always wins; v1.1.7 adds the global fallback
        // (Advanced picker) for every wg-family profile that carries none.
        val keepalive = if (profile.keepaliveSecs > 0) profile.keepaliveSecs else settings.keepaliveSecs
        if (keepalive > 0 && profile.method.wgFamily) {
            args += listOf("--keepalive", keepalive.toString())
        }
        // MASQUE data-plane validation window and auto-reconnect delay.
        if (profile.method == Method.MASQUE || profile.method == Method.ZERO_TRUST) {
            if (profile.validateSecs > 0) args += listOf("--validate-secs", profile.validateSecs.toString())
            if (profile.reconnectSecs > 0) args += listOf("--reconnect-secs", profile.reconnectSecs.toString())
        }
        // v1.0.11: the strict end-to-end data-plane probe can be traded for
        // speed by the user (--no-data-check); on by default because a
        // gateway that answers the handshake and drops data is the classic
        // "connected but nothing loads" trap.
        if (!settings.strictDataCheck && profile.method != Method.TOR_ONLY) {
            args += "--no-data-check"
        }
        // Pre-pinned hops: hand the scanner answers somebody already found.
        if (profile.method == Method.GOOL_CLASSIC) {
            if (profile.wiwOuter.isNotBlank()) args += listOf("--wiw-outer", profile.wiwOuter.trim())
            if (profile.wiwInner.isNotBlank()) args += listOf("--wiw-inner", profile.wiwInner.trim())
        }
        if (profile.method == Method.MIM) {
            if (profile.mimOuter.isNotBlank()) args += listOf("--mim-outer", profile.mimOuter.trim())
            if (profile.mimInner.isNotBlank()) args += listOf("--mim-inner", profile.mimInner.trim())
        }

        // v1.0.17: the core's in-tunnel routing lists. Block is checked first,
        // then direct, otherwise the tunnel is used - verbatim comma lists,
        // formats per Docs: example.com, full:example.com, keyword:doubleclick,
        // regexp:^ad[0-9]+, 10.0.0.0/8 and port:25.
        if (profile.routeBlock.isNotBlank()) {
            args += listOf("--route-block", profile.routeBlock.trim())
        }
        if (profile.routeDirect.isNotBlank()) {
            args += listOf("--route-direct", profile.routeDirect.trim())
        }

        args += listOf("--bind", "$bindAddr:${settings.socksPort}")
        if (settings.socksBindAll && profile.method == Method.TOR) {
            args += listOf("--tor-bind", "0.0.0.0:$TOR_PROXY_PORT")
        }
        if (settings.socksBindAll && profile.method == Method.PSIPHON) {
            args += listOf("--psiphon-bind", "0.0.0.0:$PSIPHON_PROXY_PORT")
        }

        // The core gives a tunnel 30s by default ("--startup-secs", printed as
        // "[!] tunnel startup timed out"). The GUI hands it a wider window so
        // fresh registrations on throttled networks survive; the advanced
        // settings own the exact number now (v1.0.11). Psiphon can
        // legitimately take minutes on a hard line (the core itself waits
        // 180s), so the Psiphon methods keep a wider floor.
        val startupSecs = if (settings.startupSecs > 0) {
            settings.startupSecs.coerceAtLeast(
                if (profile.method == Method.PSIPHON || profile.method == Method.PSIPHON_ONLY || profile.method == Method.PSIPHON_REVERSE ||
                    profile.method == Method.TOR_ONLY
                ) {
                    PSIPHON_STARTUP_SECS
                } else {
                    30
                },
            )
        } else {
            if (profile.method == Method.PSIPHON || profile.method == Method.PSIPHON_ONLY || profile.method == Method.PSIPHON_REVERSE ||
                profile.method == Method.TOR_ONLY
            ) {
                PSIPHON_STARTUP_SECS
            } else {
                STARTUP_SECS
            }
        }
        args += listOf("--startup-secs", startupSecs.toString())

        // Reuse the last endpoint that carried traffic (the -lastconn cache
        // beside the identities), or always scan fresh when the user turned
        // the cache off. Only for scan-driven profiles: with an explicit
        // --peer the user's choice must always win. One of the two flags is
        // ALWAYS passed now - unset, the core prompts on stdin and a
        // GUI-spawned core would sit waiting on a console it does not have.
        if (profile.peer.isBlank() && profile.method != Method.TOR_ONLY) {
            // v1.1.4: the static-IP option FORCES the cache reuse even when
            // the standalone quick-reconnect switch is off - one pinned
            // gateway is the whole point of "the IP must not change".
            args += if (settings.quickReconnect || settings.staticIp) {
                "--quick-reconnect"
            } else {
                "--no-quick-reconnect"
            }
        }


        // Advanced core options; empty/0 keeps core defaults.
        if (profile.method.torFamily) {
            profile.torBridgeLines.lines().map{it.trim()}.filter{it.isNotEmpty()}.forEach{args+=listOf("--tor-bridge",it)}
            if(profile.torRelays.isNotBlank())args+=listOf("--tor-relays",profile.torRelays.trim())
            if(profile.torRelayPorts.isNotBlank())args+=listOf("--tor-relay-ports",profile.torRelayPorts.trim())
            if(profile.torHttpPort>0)args+=listOf("--tor-http","127.0.0.1:${profile.torHttpPort}")
        }
        if (profile.method==Method.PSIPHON||profile.method==Method.PSIPHON_ONLY||profile.method==Method.PSIPHON_REVERSE) {
            if(profile.psiphonMode.isNotBlank())args+=listOf("--psiphon-mode",profile.psiphonMode.trim())
            if(profile.psiphonCdnIps.isNotBlank())args+=listOf("--psiphon-cdn-ips",profile.psiphonCdnIps.trim())
            if(profile.psiphonCdnSni.isNotBlank())args+=listOf("--psiphon-cdn-sni",profile.psiphonCdnSni.trim())
            if(profile.psiphonCdnSets.isNotBlank())args+=listOf("--psiphon-cdn-sets",profile.psiphonCdnSets.trim())
            if(profile.psiphonHttpPort>0)args+=listOf("--psiphon-http","127.0.0.1:${profile.psiphonHttpPort}")
            if(profile.psiphonServerEntries.isNotBlank())args+=listOf("--psiphon-server-entries",profile.psiphonServerEntries.trim())
            if(profile.psiphonConfigJson.isNotBlank())args+=listOf("--psiphon-config",profile.psiphonConfigJson.trim())
        }
        if(profile.httpProxyPort>0)args+=listOf("--http-proxy","$bindAddr:${profile.httpProxyPort}")
        if(profile.exitLocSecs>0)args+=listOf("--exit-loc-secs",profile.exitLocSecs.toString())
        if(profile.statsSecs>0){args+="--stats";args+=listOf("--stats-secs",profile.statsSecs.toString())}
        if(profile.logLevel.isNotBlank())args+=listOf("--log-level",profile.logLevel.trim())
        if(profile.perfProfile.isNotBlank())args+=listOf("--perf",profile.perfProfile.trim())
        if(profile.tlsVerify)args+="--tls-verify"
        if(profile.insecure)args+="--insecure"
        if(profile.echDomain.isNotBlank()&&profile.method.masqueCarrier)args+=listOf("--ech-domain",profile.echDomain.trim())
        if(profile.h2Peer.isNotBlank())args+=listOf("--h2-peer",profile.h2Peer.trim())
        if(profile.goolPeer.isNotBlank())args+=listOf("--gool-peer",profile.goolPeer.trim())
        if(profile.wgPeer.isNotBlank())args+=listOf("--wg-peer",profile.wgPeer.trim())
        if(profile.noProfileRetry)args+="--no-profile-retry"
        if(profile.noQuicV2)args+="--no-quic-v2"
        if(profile.tlsAdvanced.isNotBlank())args+=splitQuoted(profile.tlsAdvanced)

        args += splitQuoted(settings.argsExtra)
        args += splitQuoted(profile.extraArgs)
        return args
    }

    /** Key-share group orders for the TLS fingerprint preset (v1.0.11). The
     *  core's own default mimics Chrome; PQ leads with the post-quantum
     *  X25519MLKEM768, the blend censored lines currently struggle to flag. */
    fun tlsGroupsFor(fp: TlsFingerprint): String = when (fp) {
        TlsFingerprint.DEFAULT -> ""
        TlsFingerprint.CHROME -> "P-256:X25519:P-384"
        TlsFingerprint.PQ -> "X25519MLKEM768:X25519:P-256:P-384:P-521"
    }

    /** Environment variables the core reads per its docs (v2.5.0): the
     *  WireGuard-family endpoint cooldown, benched after two quick deaths;
     *  v1.1.8 adds the two through-tunnel patience dials (AETHER_TCP_CONNECT_SECS,
     *  AETHER_TCP_KEEPALIVE_SECS) - both are only sent when the person picked
     *  a value, so 0 keeps the core's own defaults untouched. The netstack
     *  TCP buffer pick (AETHER_NETSTACK_TCP_RX/_TX, bytes): ECO/LARGE pin
     *  both sides symmetric; AUTO gives RX and TX each their measured
     *  directional AutoTuning BDP tier, so neither download nor upload
     *  is capped by the core tier table on high-RTT exits. */
    fun envFor(settings: Settings, profile: Profile? = null): Map<String, String> = buildMap {
        if (settings.endpointCooldownSecs > 0) {
            put("AETHER_WG_ENDPOINT_COOLDOWN_SECS", settings.endpointCooldownSecs.toString())
        }
        if (settings.tcpConnectSecs > 0) {
            put("AETHER_TCP_CONNECT_SECS", settings.tcpConnectSecs.toString())
        }
        if (settings.tcpKeepaliveSecs > 0) {
            put("AETHER_TCP_KEEPALIVE_SECS", settings.tcpKeepaliveSecs.toString())
        }
        // AUTO is directional and symmetric in opportunity: RX and TX
        // each get their measured BDP tier (never the core table's
        // download-biased TX, and never a guessed smaller RX either).
        val autoRx = AutoTuning.lastPlan?.rxBufferBytes
            ?: (AutoTuning.xrayBufferKb() * 1024)
        val autoTx = AutoTuning.lastPlan?.txBufferBytes
            ?: (AutoTuning.xrayBufferKb() * 1024)
        put(
            "AETHER_NETSTACK_TCP_RX",
            (settings.tcpBufferPreset.rxBytes ?: autoRx).toString(),
        )
        put(
            "AETHER_NETSTACK_TCP_TX",
            (settings.tcpBufferPreset.txBytes ?: autoTx).toString(),
        )
        // Zero Trust team/auth: environment only, never argv (process
        // listings and args logging would expose the secret/token).
        // Blank values stay absent so the core's own prompts/defaults
        // are untouched; non-Zero-Trust profiles never leak them either.
        if (profile?.method == Method.ZERO_TRUST) {
            profile.zeroTrustTeam.trim().takeIf { it.isNotEmpty() }
                ?.let { put("AETHER_TEAM", it) }
            profile.zeroTrustAccessEmail.trim().takeIf { it.isNotEmpty() }
                ?.let { put("AETHER_ACCESS_EMAIL", it) }
            profile.zeroTrustAccessToken.trim().takeIf { it.isNotEmpty() }
                ?.let { put("AETHER_ACCESS_TOKEN", it) }
            profile.zeroTrustClientId.trim().takeIf { it.isNotEmpty() }
                ?.let { put("AETHER_ACCESS_CLIENT_ID", it) }
            profile.zeroTrustClientSecret.trim().takeIf { it.isNotEmpty() }
                ?.let { put("AETHER_ACCESS_CLIENT_SECRET", it) }
        }
    }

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

    /** Deletes registration files; the next start registers a fresh device.
     *  v1.0.17: wipes every per-profile identity directory AND the legacy
     *  shared set, so "reset identities" clears the whole app. */
    fun resetIdentities(filesDir: File) {
        val names = listOf(
            "aether.toml", "aether-masque.toml", "aether-wg.toml",
        )
        names.forEach { File(filesDir, it).delete() }
        clearLastConn(filesDir)
        val idsRoot = File(filesDir, IDS_DIR)
        idsRoot.listFiles()?.forEach { dir ->
            dir.listFiles()?.forEach { it.delete() }
            dir.delete()
        }
        idsRoot.delete()
    }

    /**
     * Drops the cached last-known-good gateway files so the next start scans
     * fresh instead of reusing the endpoint that landed on the wrong exit.
     * v1.0.17: without a profileId the legacy root files are cleaned (all
     * callers since v1.0.17 pass the profile id).
     */
    fun clearLastConn(filesDir: File, profileId: String? = null) {
        val dir = profileId?.let { identityDir(filesDir, it) } ?: filesDir
        dir.listFiles { f -> f.name.endsWith("-lastconn.toml") }?.forEach { it.delete() }
    }

    /**
     * v1.0.17 one-shot migration: until now every profile shared ONE identity
     * set at the storage root, so a second config with the same protocol
     * silently reused the first one's registration and cached endpoint. Each
     * profile now owns a private directory; the shared set moves into the
     * ACTIVE profile's directory so the upgrade never forces a fresh
     * registration for the config the person was actually using.
     */
    fun migrateLegacyIdentity(filesDir: File, activeProfileId: String?): Boolean {
        val targetId = activeProfileId?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val legacy = filesDir.listFiles { f ->
            f.isFile && (
                f.name == "aether.toml" ||
                    (f.name.startsWith("aether-") && f.name.endsWith(".toml"))
                )
        } ?: return false
        if (legacy.isEmpty()) return false
        val dir = identityDir(filesDir, targetId)
        if (!dir.exists() && !dir.mkdirs()) return false
        legacy.forEach { f ->
            runCatching {
                f.copyTo(File(dir, f.name), overwrite = true)
                f.delete()
            }
        }
        return true
    }
}
