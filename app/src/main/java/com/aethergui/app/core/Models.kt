package com.aethergui.app.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName

/** Tunnel method offered by the aether core. */
enum class Method {
    @SerialName("masque") MASQUE,
    @SerialName("wg") WG,
    @SerialName("gool") GOOL,
    @SerialName("gool_classic") GOOL_CLASSIC,
    @SerialName("mim") MIM,
    @SerialName("tor") TOR,
    /** Plain Tor with no WARP/MASQUE tunnel underneath (--tor-only). */
    @SerialName("tor_only") TOR_ONLY,
    @SerialName("psiphon") PSIPHON,
    @SerialName("psiphon_only") PSIPHON_ONLY,
    @SerialName("tor_reverse") TOR_REVERSE,
    @SerialName("psiphon_reverse") PSIPHON_REVERSE,
    /** Cloudflare Zero Trust over MASQUE; team/auth ride the environment. */
    @SerialName("zero_trust") ZERO_TRUST,
    // v1.0.20, injected from PattNG: the Xray engine (VLESS/Trojan/VMess)
    // runs as a second bundled core and speaks the protocols every Iranian
    // provider hands out as share links. Same SOCKS port, same tun2socks
    // engine, same everything downstream - only the core binary differs.
    @SerialName("vless") VLESS,
    @SerialName("trojan") TROJAN,
    @SerialName("vmess") VMESS,
    // v1.0.22, the "support every protocol" pass: the two families the
    // providers hand out that the bundled Xray also speaks. Shadowsocks is a
    // first-class Xray outbound (settings.servers, all AEAD + 2022 ciphers);
    // Hysteria2 rides the QUIC "hysteria" transport the core implements
    // (protocol "hysteria", hysteriaSettings version 2). Share links parse
    // in XrayConfig and land here as ordinary profiles.
    @SerialName("ss") SS,
    @SerialName("hysteria2") HYSTERIA2,
}

/** v1.0.20: stream security of an Xray outbound (PattNG's options). */
enum class XraySecurity {
    /** Let the link decide: TLS when sni/pbk present, else none. */
    @SerialName("auto") AUTO,
    @SerialName("tls") TLS,
    @SerialName("reality") REALITY,
    /** Unencrypted: private/local servers only - the bundled core
     *  refuses plaintext VLESS/Trojan to a public address. */
    @SerialName("none") NONE,
}

/** v1.0.20: transport of an Xray outbound. XHTTP (the splithttp family)
 *  and HTTPUPGRADE joined later - both ride plain HTTP semantics through
 *  CDNs, which is exactly why providers hand them out; the bundled core
 *  speaks both (xhttpSettings / httpupgradeSettings). */
enum class XrayTransport {
    @SerialName("tcp") TCP,
    @SerialName("ws") WS,
    @SerialName("grpc") GRPC,
    @SerialName("xhttp") XHTTP,
    @SerialName("httpupgrade") HTTPUPGRADE,
    /** Legacy HTTP/2 transport (vmess net=h2 / type=http): the bundled
     *  core still speaks it (httpSettings), and public lists are full
     *  of it; rendering those as plain TCP made them dead on arrival. */
    @SerialName("http") HTTP,
}

/** v1.0.20: uTLS fingerprint of an Xray stream (PattNG's fingerprint list). */
enum class XrayFingerprint {
    /** No uTLS: the Go TLS stack's own hello - PattNG's "unsafe" mode. */
    @SerialName("none") NONE,
    @SerialName("chrome") CHROME,
    @SerialName("firefox") FIREFOX,
    @SerialName("safari") SAFARI,
    @SerialName("ios") IOS,
    @SerialName("android") ANDROID,
    @SerialName("edge") EDGE,
    @SerialName("random") RANDOM,
    @SerialName("randomized") RANDOMIZED,
}

/** Endpoint scan strategies supported by --scan. */
enum class ScanMode {
    TURBO, BALANCED, THOROUGH, VERIFIED, IRONCLAD,

    /** Legacy v1.0.0–v1.0.2 value: the core never accepted "stealth". Kept only
     *  so old profile JSON keeps decoding; mapped to VERIFIED when building args. */
    @Deprecated("Use VERIFIED") STEALTH,
}

/** ClientHello noise profiles supported by --noize. */
enum class Noize {
    OFF, LIGHT, BALANCED, FIREWALL, GFW, AGGRESSIVE,

    /** Legacy v1.0.0–v1.0.2 value: the core never accepted "normal". Kept only
     *  so old profile JSON keeps decoding; mapped to LIGHT when building args. */
    @Deprecated("Use LIGHT") NORMAL,
}

/** How device traffic reaches the tunnel. */
enum class TrafficMode { VPN, SOCKS }

/** Encrypted Client Hello: hides the server name from the DPI. */
enum class Ech { OFF, AUTO }

/** Which IP stack the core scans and connects over (--ip). */
enum class IpVersion { V4, V6, BOTH }

/**
 * What goes ahead of every HTTP/3 handshake (--opener). Networks that
 * throttle plain QUIC v1 often let a STUN request or a QUIC v2 packet
 * through first; the core's auto already tries both, but a hint that a
 * specific opener works (from the Smart Advisor) makes handshakes steadier.
 */
enum class Opener { AUTO, STUN, QUIC_V2, OFF }

/**
 * Tor bridge policy (v1.0.12), the one big core flag the GUI never surfaced:
 * the core fetches obfs4 bridges on its own when plain Tor looks blocked.
 * AUTO leaves that judgment to it, BRIDGES_FIRST skips plain Tor entirely
 * (--tor-bridges), OFF never uses bridges however blocked the line looks
 * (--no-tor-bridges).
 */
enum class TorBridges { AUTO, BRIDGES_FIRST, OFF }

enum class ThemeMode { SYSTEM, LIGHT, DARK, NOIR }

/**
 * Daily data-limit pick (Settings → General). OFF and UNLIMITED both mean
 * "no cap"; they stay distinct because OFF is the untouched default (the
 * feature was never switched on) while UNLIMITED is an explicit choice the
 * home usage card can name honestly. FIVE_GB / TEN_GB are the ready-made
 * caps, CUSTOM reads the person's own GB amount from Settings.
 */
enum class DailyDataLimitMode { OFF, FIVE_GB, TEN_GB, CUSTOM, UNLIMITED }

/** Scheduled subscription refresh; runs only while the tunnel is connected. */
enum class SubAutoUpdate(val intervalMs: Long) {
    OFF(0L),
    HOURS_6(6L * 60 * 60 * 1000),
    HOURS_12(12L * 60 * 60 * 1000),
    DAILY(24L * 60 * 60 * 1000),
}

/** One-tap bundle of existing connection settings (see CleanOptions). */
enum class ConnectionPreset { NONE, FAST, STABLE, LOW_POWER }

/**
 * Core netstack TCP buffer pick (Settings → Connection & stability),
 * handed to the core as AETHER_NETSTACK_TCP_RX / _TX in bytes. The
 * receive buffer is also the TCP window each in-tunnel connection
 * advertises, so it caps speed at window / round-trip time on long
 * paths. The core device tier is download-biased (Low 256/128 KiB,
 * Medium 1 MiB/256 KiB, High 2 MiB/512 KiB), so AUTO overrides both
 * sides with measured directional AutoTuning BDP tiers
 * (512 KiB..4 MiB, RAM-capped; hev/Xray use the larger side).
 * ECO pins symmetric Low
 * sizes to save memory on weak phones; LARGE is symmetric 4 MiB
 * for fast lines with high latency, at more memory per connection.
 */
enum class TcpBufferPreset(val rxBytes: Int?, val txBytes: Int?) {
    AUTO(null, null),
    ECO(256 * 1024, 256 * 1024),
    LARGE(4 * 1024 * 1024, 4 * 1024 * 1024),
}

/** Disconnect automatically this long after a session connects. */
enum class AutoDisconnect(val durationMs: Long) {
    OFF(0L),
    MINUTES_30(30L * 60 * 1000),
    HOUR_1(60L * 60 * 1000),
    HOURS_2(2L * 60 * 60 * 1000),
}

/**
 * The ready-made colour palette combinations. v1.0.22 adds six new ones on
 * the user's request ("add several ready-made palette combinations"):
 * CHERRY (crimson), MINT (fresh green), SAPPHIRE (royal blue), LAVENDER
 * (soft periwinkle), TANGERINE (bright orange) and ONYX (graphite mono with
 * a moonlight glow). Stored by name, so old installs keep their pick.
 */
enum class Accent {
    AETHER, OCEAN, FOREST, SUNSET, ROSE, VIOLET, GOLD, CYAN,
    CHERRY, MINT, SAPPHIRE, LAVENDER, TANGERINE, ONYX,
    // v1.0.26: the ZedSecure signature palette - neon lime on the deep
    // violet-black ground, with cyan and violet as the wing colours.
    ZED,
}
enum class LanguageMode { SYSTEM, FA, EN, AR }
enum class SplitMode { BLACKLIST, WHITELIST }

/**
 * v1.1.4: the two interface styles the Appearance section owns.
 *
 *  - CLASSIC is the v1.0.x look the app grew up with: the aurora painted
 *    sky behind solid tonal cards.
 *  - NEO is the new interface ("رابط کاربری جدید"): the glass wallpaper
 *    with its two accent blooms behind translucent glass modules - the
 *    Liquid-Glass language the nav island already speaks, extended to
 *    every card. Stored by name; old installs keep CLASSIC until they
 *    flip the switch themselves.
 */
enum class UiStyle { CLASSIC, NEO }

/** v1.0.16: the backdrop can be a living glow, the same glow frozen to a
 *  still frame, or turned off entirely - the Appearance section owns the pick. */
enum class AuroraMode { ANIMATED, STATIC, OFF }

/**
 * v1.0.25: the bottom navigation style, ported from the ZedSecure v3.3.0
 * reference at the user's direction. EXPRESSIVE is the new default (expanding
 * pill carrying the selected tab's full label); the picker in Appearance
 * owns the person's own choice. Stored by name - old installs default.
 */
/** v1.1.8: the default style is now ISLAND - the v1.1.7 "clean Telegram"
 *  bar, renamed per the creator's ask («یه نام دیگه یا پیش فرض») and grown
 *  into the app's signature look: a rounded floating glass island with
 *  irregular dashed stitch-lines between the tabs, a sliding selection
 *  pill and live micro-animations. Still NOTHING painted behind it - the
 *  island owns its own surface and the page scrolls under the gap like any
 *  floating style. The stored name migrates: a "TELEGRAM" pick maps onto
 *  ISLAND in SettingsStore, so nobody's choice resets. */
enum class NavStyle { ISLAND, EXPRESSIVE, FLOATING, COMPACT, FULL, UNDERLINE, MINIMAL }

/** v1.0.19: how the config list is ordered on the Profiles tab. v1.0.21 adds
 *  the latency order - the batch test's verdicts, unknowns last. */
enum class ProfileSort { NEWEST, NAME, LATENCY }

/** Honest link verdict for the pre-flight check and the home status chip. */
enum class LinkQuality { UNKNOWN, OFFLINE, ONLINE }

/**
 * Global TLS fingerprint preset (v1.0.11): what key-share groups the
 * handshakes advertise. The core's own default mimics Chrome; PQ puts the
 * post-quantum X25519MLKEM768 first, the strongest blend on censored lines.
 */
enum class TlsFingerprint { DEFAULT, CHROME, PQ }

/** Which exit-route options a method can carry, per the core docs (v2.5.0). */
val Method.routeFamily: Boolean
    get() = this == Method.MASQUE || this == Method.GOOL || this == Method.MIM

/** v1.0.20: Xray servers sit abroad by design - no exit steering exists and
 *  none is needed; the picker hides the exit section for this family. */
val Method.picksOwnExit: Boolean
    get() = this == Method.TOR || this == Method.TOR_ONLY || this == Method.TOR_REVERSE ||
        this == Method.PSIPHON || this == Method.PSIPHON_ONLY ||
        this == Method.TOR_REVERSE || this == Method.PSIPHON_REVERSE ||
        this == Method.ZERO_TRUST || this.xrayFamily

/** True for both Tor shapes: Tor inside WARP and plain Tor alone. */
val Method.torFamily: Boolean
    get() = this == Method.TOR || this == Method.TOR_ONLY || this == Method.TOR_REVERSE

/** True when the method carries a TLS-based MASQUE hop the SNI/opener/ECH
 *  flags apply to (everything in [masqueFamily] except psiphon-only, whose
 *  SOCKS port is psiphon itself and carries no WARP handshake). */
val Method.masqueCarrier: Boolean
    get() = masqueFamily && this != Method.PSIPHON_ONLY

/** True when the method owns a WireGuard keepalive (WG and the classic gool,
 *  plus gool's inner WG hop). */
val Method.wgFamily: Boolean
    get() = this == Method.WG || this == Method.GOOL || this == Method.GOOL_CLASSIC

/** Lifecycle of the whole app connection, not just the core process. */
enum class ConnectionState { DISCONNECTED, CONNECTING, CONNECTED, DISCONNECTING, ERROR }

/** Fine-grained phase reported while the core warms up, parsed from its output. */
enum class CorePhase { STARTING, SCANNING, REGISTERING, HANDSHAKE, READY }

@Serializable
data class Profile(
    val id: String,
    val name: String,
    val method: Method = Method.MASQUE,
    /** ip:port handed to --peer; empty lets the scan find an endpoint. */
    val peer: String = "",
    /** --masque-sni value; comma separated; empty uses the Chrome default. */
    val sni: String = "",
    val scanMode: ScanMode = ScanMode.BALANCED,
    /** gool only: NL, GB, FI, US or off. */
    val nat64: String = "",
    /** --exit-loc value: "DE", "DE,NL", or "!IR" for any-except-Iran. */
    val exitLoc: String = "",
    /** --ip v4|v6|both. */
    val ipVersion: IpVersion = IpVersion.V4,
    /** --opener for the masque family; AUTO adds no flag. */
    val opener: Opener = Opener.AUTO,
    /** --dns resolvers used inside the tunnel; empty keeps the core default. */
    val tunnelDns: String = "",
    val noize: Noize = Noize.OFF,
    val h2: Boolean = false,
    val fragment: Boolean = false,
    /** --fragment-size; 0 keeps the core default. */
    val fragmentSize: Int = 0,
    /** --fragment-delay in milliseconds; 0 keeps the core default. */
    val fragmentDelay: Int = 0,
    /** --ech auto hides the SNI inside an encrypted ClientHello. */
    val ech: Ech = Ech.OFF,
    /** --handshake-via: two-letter region (psiphon helper) or a socks5:// URL;
     *  the HTTP/3 handshake goes abroad so the exit stays in that country. */
    val handshakeVia: String = "",
    /** --upstream: every dial the core makes goes through this proxy (socks5:// or http://). */
    val upstreamProxy: String = "",
    /** --keepalive seconds for the WireGuard-family tunnels; 0 keeps the core default. */
    val keepaliveSecs: Int = 0,
    /** --validate-secs: MASQUE data-plane probe deadline; 0 keeps the core default. */
    val validateSecs: Int = 0,
    /** --reconnect-secs: delay before auto-reconnecting a dropped MASQUE tunnel; 0 = core default. */
    val reconnectSecs: Int = 0,
    /** --tls-groups ordered list, e.g. X25519MLKEM768:X25519:P-256:P-384:P-521. */
    val tlsGroups: String = "",
    /** --ech-dns: resolver that discovers the ECH config; empty keeps the core default. */
    val echDns: String = "",
    /** gool-classic only: --wiw-outer hop the local network sees. */
    val wiwOuter: String = "",
    /** gool-classic only: --wiw-inner hop. */
    val wiwInner: String = "",
    /** MiM only: --mim-outer hop. */
    val mimOuter: String = "",
    /** MiM only: --mim-inner hop. */
    val mimInner: String = "",
    /** Tor only: the bridge policy (--tor-bridges / --no-tor-bridges). */
    val torBridges: TorBridges = TorBridges.AUTO,
    // -- v1.0.15, from PattNG's AetherKeys: a custom registration API
    // frontend, for lines where the built-in enroll endpoint is blocked.
    /** --api-address: host:port of the registration API. */
    val apiAddress: String = "",
    /** --api-sni: server name the registration handshake presents. */
    val apiSni: String = "",
    /** --api-host: Host header for the registration request. */
    val apiHost: String = "",
    /** Psiphon only: --psiphon-region, a preferred exit region (e.g. DE). */
    val psiphonRegion: String = "",
    // -- Zero Trust only. Team and every auth value are handed to the core
    // through its environment (AETHER_TEAM / AETHER_ACCESS_*), never argv,
    // so they cannot surface in a process listing or an args log line.
    /** Team name from <team>.cloudflareaccess.com; env AETHER_TEAM. */
    val zeroTrustTeam: String = "",
    /** One-time-code sign-in address; env AETHER_ACCESS_EMAIL. */
    val zeroTrustAccessEmail: String = "",
    /** Enrolment token already obtained by signing in; env AETHER_ACCESS_TOKEN. */
    val zeroTrustAccessToken: String = "",
    /** Service-token client id; env AETHER_ACCESS_CLIENT_ID. */
    val zeroTrustClientId: String = "",
    /** Service-token client secret; env AETHER_ACCESS_CLIENT_SECRET. */
    val zeroTrustClientSecret: String = "",
    /** Route HTTP/HTTPS through the organization gateway proxy (--gateway). */
    val zeroTrustGateway: Boolean = false,
    // -- v1.0.17, the core's in-tunnel routing lists: block refuses the
    // connection outright, direct sends it out of the REAL interface
    // (banking apps, LAN, domestic sites that reject foreign IPs).
    // Entries: example.com | full: | keyword: | regexp: | 10.0.0.0/8 | port:25.
    /** --route-block: destinations the tunnel refuses outright, comma list. */
    val routeBlock: String = "",
    /** --route-direct: destinations that go out of the real interface, comma list. */
    val routeDirect: String = "",
    val extraArgs: String = "",
    // Advanced core v2.5.0 options (clean grouped UI, empty = core default).
    val torBridgeLines: String = "",
    val torRelays: String = "",
    val torRelayPorts: String = "",
    val torHttpPort: Int = 0,
    val psiphonMode: String = "",
    val psiphonCdnIps: String = "",
    val psiphonCdnSni: String = "",
    val psiphonCdnSets: String = "",
    val psiphonHttpPort: Int = 0,
    val psiphonServerEntries: String = "",
    val psiphonConfigJson: String = "",
    val httpProxyPort: Int = 0,
    val exitLocSecs: Int = 0,
    val statsSecs: Int = 0,
    val logLevel: String = "",
    val perfProfile: String = "",
    val tlsVerify: Boolean = false,
    val insecure: Boolean = false,
    val echDomain: String = "",
    val h2Peer: String = "",
    val goolPeer: String = "",
    val wgPeer: String = "",
    val noProfileRetry: Boolean = false,
    val noQuicV2: Boolean = false,
    val tlsAdvanced: String = "",

    // -- v1.0.20, the Xray engine (PattNG injection): VLESS/Trojan/VMess live
    // on a real server instead of the WARP family, so these fields describe
    // the outbound the core dials. Everything downstream (tun2socks, stats,
    // health monitor, split tunneling) is shared with the aether methods.
    /** Server host the outbound dials (vless/trojan/vmess). */
    val xrayAddress: String = "",
    /** Server port; 0 = not set yet (blocked at connect with a clear error). */
    val xrayPort: Int = 0,
    /** VLESS/VMess user id (UUID) or Trojan password - one field per PattNG's share links. */
    val xrayId: String = "",
    /** VLESS flow, e.g. xtls-rprx-vision; empty = no flow. */
    val xrayFlow: String = "",
    /** VMess cipher (auto/none/zero/aes-128-gcm/chacha20-poly1305); VMess only. */
    val xrayCipher: String = "auto",
    /** Stream security: auto decides from sni/pbk, none = plain. */
    val xraySecurity: XraySecurity = XraySecurity.AUTO,
    /** Wire transport. */
    val xrayTransport: XrayTransport = XrayTransport.TCP,
    /** TLS/REALITY server name; also the WS Host when host is blank. */
    val xraySni: String = "",
    /** WS Host header / gRPC authority override; empty keeps SNI. */
    val xrayHost: String = "",
    /** WS path (with ?query allowed) or gRPC serviceName. */
    val xrayPath: String = "",
    /** uTLS fingerprint; NONE sends the Go default hello. */
    val xrayFp: XrayFingerprint = XrayFingerprint.CHROME,
    /** ALPN comma list for TLS/REALITY; empty keeps the core default. */
    val xrayAlpn: String = "",
    /** v1.0.20 (PattNG): TLS cipher suites, comma separated; empty keeps the
     *  Xray default. PattNG exposes this in its settings and share links. */
    val xrayCipherSuites: String = "",
    /** REALITY public key. */
    val xrayPbk: String = "",
    /** REALITY short id. */
    val xraySid: String = "",
    /** REALITY spiderX. */
    val xraySpx: String = "",
    /** Trust any server certificate (PattNG's unsafe toggle for self-signed servers). */
    val xrayInsecure: Boolean = false,
    // v1.0.22: Hysteria2-only, kept losslessly so a shared link round-trips.
    // Salamander obfs rides the core's finalmask UDP mask (verified in the
    // bundled libxray: transport/internet/finalmask/salamander), so the
    // renderer emits it; any other obfs name stays parsed-only.
    /** Hysteria2 obfs name from the share link ("salamander") when present. */
    val xrayObfs: String = "",
    /** Hysteria2 obfs password from the share link, if any. */
    val xrayObfsPassword: String = "",
    /** Hysteria2 UDP port-hopping spec from mport=/host:443,8443/
     *  host:20000-30000, kept verbatim after validation. Empty = the
     *  single [xrayPort] only. Defaulted for old profile JSON. */
    val xrayPorts: String = "",
    /** gRPC multiMode (share-link mode=multi); false = the classic gun mode. */
    val xrayGrpcMultiMode: Boolean = false,
    /** XHTTP mode (auto/stream-one/stream-up/packet-up); empty = core default. */
    val xrayXhttpMode: String = "",
    /** XHTTP extra= JSON object from the link (xmux/padding/headers),
     *  verbatim; empty = none. Defaulted, old profiles decode unchanged. */
    val xrayXhttpExtra: String = "",
    /** VMess alterId (share-link aid). Legacy public servers still run
     *  aid>0; rendering 0 for them fails auth. Defaulted, so old
     *  profiles.json documents decode unchanged. */
    val xrayAlterId: Int = 0,
    // -- v1.0.22, the protocol-combination option (the standard way):
    // an Xray-family profile may dial THROUGH another saved Xray profile -
    // the documented Xray chaining mechanism (the second outbound plus
    // proxySettings on the main one). Empty string = direct, no chain.
    // The id points at another [Profile]; resolution happens at connect and
    // ignores a hop that is itself chained (single layer, like Xray's own
    // dialerProxy semantics).
    /** Profile id this config tunnels through before reaching its server. */
    val chainProfileId: String = "",
    val favorite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    /** v1.0.21: the subscription that produced this profile; empty = manual.
     *  A defaulted field, so the v1.0.20 profiles.json documents decode
     *  unchanged and the upgrade loses nothing. */
    val subscriptionId: String = "",
    // -- Per-config limits (see ConfigLimits): an expiry duration and a
    // volume cap that belong to THIS config alone, enforced by
    // ConnectionManager before connect and while connected. All four
    // fields are defaulted, so profiles.json documents written before
    // limits existed decode unchanged as unlimited.
    /** Validity duration in hours from [limitStartedAt]; 0 = unlimited. */
    val validityHours: Double = 0.0,
    /** Volume cap in bytes (download + upload); 0 = unlimited. */
    val volumeLimitBytes: Long = 0L,
    /** Bytes already spent against [volumeLimitBytes], persisted across
     *  sessions. Only ever reset when the volume limit itself changes
     *  (or on duplicate/import, which start a fresh allowance). */
    val limitUsedBytes: Long = 0L,
    /** Epoch ms when the validity clock started (the moment the limit
     *  was set in the editor); 0 = no clock running. */
    val limitStartedAt: Long = 0L,
) {
    /** Short label used on the home screen method chip; delegates to [methodLabel]. */
    val methodLabel: String
        get() = method.methodLabel

    /**
     * Stable identity of WHAT this config dials (method + endpoint +
     * credentials + routing), hashed so logs/caches never carry the
     * raw secret. Connection proof caches key on this, not just the
     * SOCKS port: switching configs on the same port must never let
     * the previous config's traffic proof pose as the new one's.
     * Name/favourite/createdAt are deliberately excluded - renaming
     * a config does not change what it dials.
     */
    fun identityKey(): String {
        val material = listOf(
            method.name, peer, sni, exitLoc, nat64, handshakeVia,
            upstreamProxy, wiwOuter, wiwInner, mimOuter, mimInner,
            psiphonRegion, torBridges.name,
            zeroTrustTeam, zeroTrustAccessEmail, zeroTrustAccessToken,
            zeroTrustClientId, zeroTrustClientSecret, zeroTrustGateway.toString(),
            xrayAddress, xrayPort.toString(), xrayId,
            xrayFlow, xrayCipher, xraySecurity.name, xrayTransport.name,
            xraySni, xrayHost, xrayPath, xrayPbk, xraySid, xrayXhttpMode, xrayXhttpExtra,
            xrayObfs, xrayObfsPassword, xrayPorts, chainProfileId,
        ).joinToString("\u0000")
        return java.security.MessageDigest.getInstance("SHA-256")
            .digest(material.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }
}

/** Method short label, usable on raw [Method] values (editor chips, avatars). */
val Method.methodLabel: String
    get() = when (this) {
        Method.MASQUE -> "MASQUE"
        Method.WG -> "WireGuard"
        Method.GOOL -> "gool"
        Method.GOOL_CLASSIC -> "WiW"
        Method.MIM -> "MiM"
        Method.TOR -> "Tor"
        Method.TOR_ONLY -> "Tor only"
        Method.PSIPHON -> "Psiphon"
        Method.PSIPHON_ONLY -> "Psiphon"
        Method.ZERO_TRUST -> "Zero Trust"
        Method.TOR_REVERSE -> "Tor reverse"
        Method.PSIPHON_REVERSE -> "Psiphon reverse"
        Method.VLESS -> "VLESS"
        Method.TROJAN -> "Trojan"
        Method.VMESS -> "VMess"
        Method.SS -> "Shadowsocks"
        Method.HYSTERIA2 -> "Hysteria2"
    }

/**
 * v1.0.22, the protocol-combination option: the label shown where the raw
 * method would appear when this profile tunnels through another one -
 * "VLESS → Trojan". Null when no chain is set or the hop is gone (the UI
 * then shows the plain method, and connect logs the honest direct line).
 */
fun Profile.chainLabel(hops: List<Profile>): String? {
    if (chainProfileId.isBlank()) return null
    val hop = hops.firstOrNull { it.id == chainProfileId } ?: return null
    return "$methodLabel → ${hop.methodLabel}"
}

/** v1.0.20: true when the method runs on the bundled Xray core. */
val Method.xrayFamily: Boolean
    get() = this == Method.VLESS || this == Method.TROJAN || this == Method.VMESS ||
        this == Method.SS || this == Method.HYSTERIA2

/**
 * v1.0.22, the protocol-combination option: true when the method dials its
 * server over a TCP stream, which is exactly what a chain hop needs - the
 * hop carries the main outbound's connection inside its own tunnel. The
 * four TCP Xray protocols qualify (vless, trojan, vmess, shadowsocks);
 * Hysteria2 speaks QUIC/UDP and cannot ride inside a TCP hop, so it only
 * ever works as the final protocol, never as the hop or chained behind one.
 */
val Method.chainableTcp: Boolean
    get() = this == Method.VLESS || this == Method.TROJAN || this == Method.VMESS ||
        this == Method.SS

/** True when the method carries a WARP/MASQUE outer tunnel that the
 *  MASQUE-family flags (SNI, opener, ECH, handshake-via) apply to. Gool's
 *  outer hop is MASQUE, so it belongs here too; the classic gool's is
 *  WireGuard, so it does not. */
val Method.masqueFamily: Boolean
    get() = this == Method.MASQUE || this == Method.GOOL || this == Method.MIM ||
        this == Method.TOR || this == Method.PSIPHON || this == Method.ZERO_TRUST ||
        this == Method.TOR_REVERSE || this == Method.PSIPHON_REVERSE

@Serializable
data class IpInfo(
    val ip: String = "",
    val loc: String = "",
    val warp: String = "",
    /** Cloudflare PoP code (colo) from the trace: the city the session rides. */
    val colo: String = "",
) {
    val warpOn: Boolean get() = warp == "on"
}

@Serializable
data class BackupFile(
    val version: Int = 1,
    val activeProfileId: String? = null,
    val profiles: List<Profile> = emptyList(),
)

/** One day of accumulated traffic, persisted as JSON. */
@Serializable
data class DayUsage(
    val day: String,
    val rx: Long = 0,
    val tx: Long = 0,
) {
    /** Download + upload: the number the daily data limit is judged on. */
    val total: Long get() = rx + tx
}

/** Per-uptime totals for the current connection. */
data class SessionUsage(
    val rx: Long = 0,
    val tx: Long = 0,
    val startedAt: Long = 0,
    /** Highest one-second download/upload seen this session, bytes. */
    val peakRx: Double = 0.0,
    val peakTx: Double = 0.0,
)

/** A live sample of the tunnel throughput. */
data class SpeedSample(
    val rxPerSec: Double,
    val txPerSec: Double,
)

/** An app row in the split tunneling picker. */
data class AppEntry(
    val packageName: String,
    val label: String,
    val uid: Int,
)

/** An app row in the per-app traffic list. */
data class AppUsage(
    val packageName: String,
    val label: String,
    val rx: Long,
    val tx: Long,
)
