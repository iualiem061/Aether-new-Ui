package com.aethergui.app.core

import android.content.Context

/**
 * v1.0.20: one front door for BOTH bundled cores. Everything downstream -
 * the two services, the watchdog, the health monitor, the tile - asks here
 * instead of [AetherProcess] directly, so the Xray family (VLESS/Trojan/
 * VMess, injected from PattNG) rides the exact same lifecycle: same SOCKS
 * port, same tun2socks engine, same stats sampler, same reconnect story.
 */
object Engines {

    enum class Kind { AETHER, XRAY }

    /** Verdict of the CONNECTED gate; see [connectedGate]. */
    enum class Gate { READY, WAITING, TIMED_OUT }

    /**
     * How long an Xray run may fail traffic verification before the
     * connect attempt is declared dead. The inbound listens within a
     * second, so this window is purely "can the outbound actually dial" -
     * a minute of retries absorbs a slow server handshake without leaving
     * the user in "Connecting" for the full service deadline. Public/free
     * servers on a filtered line can need longer than a minute for the
     * first dial (CDN TLS + WS upgrade + exit dial), so the window is
     * 45 s (emulator-verified: 90 s left a dead server in CONNECTING past
     * two minutes with probe retries); a truly dead server errors honestly.
     */
    const val XRAY_VERIFY_WINDOW_MS = 45_000L

    @Volatile
    var active: Kind = Kind.AETHER
        private set

    /** The profile that decided the active engine; null until a core starts. */
    @Volatile
    var activeProfileId: String? = null
        private set

    fun running(): Boolean = when (active) {
        Kind.XRAY -> XrayProcess.isRunning || AetherProcess.isRunning
        Kind.AETHER -> AetherProcess.isRunning
    }

    /** Phase: Xray has no warm-up story - alive means READY, but READY is
     *  only a phase, never the connected verdict (see [connectedGate]). */
    fun phase(): CorePhase = when {
        active == Kind.XRAY && XrayProcess.isRunning -> CorePhase.READY
        else -> AetherProcess.phase.value
    }

    /** Fatal verdicts only exist for the aether core; Xray reports via
     *  [xrayFatalError] / [xrayErrorDetail]. */
    fun fatal(): AetherProcess.CoreFatal = when {
        active == Kind.XRAY -> AetherProcess.CoreFatal.NONE
        else -> AetherProcess.fatal.value
    }

    /** Non-null when Xray hit the instant-exit cap: stop relaunching and
     *  surface this last log line as the error. */
    fun xrayFatalError(): String? =
        if (active == Kind.XRAY) XrayProcess.fatalErrorLine() else null

    /** Last meaningful Xray log line, for timeout/failure banners. */
    fun xrayErrorDetail(): String? =
        if (active == Kind.XRAY) XrayProcess.errorDetail() else null

    /** True when the running core has earned a clean restart counter:
     *  aether at READY as before; Xray only once traffic-verified and
     *  long-lived (alive alone reset the counter every watchdog tick and
     *  let an instant-exit loop restart forever). */
    fun stable(): Boolean = when (active) {
        Kind.XRAY -> XrayProcess.isStable()
        Kind.AETHER -> AetherProcess.phase.value == CorePhase.READY
    }

    /**
     * The single CONNECTED gate both services, the profile switcher and
     * the watchdog relaunch share.
     *
     * MASQUE/aether path unchanged: SOCKS greeting answered AND the core
     * reports READY. Xray path is traffic-verified: a real CONNECT
     * through the outbound must succeed ([SocksProbe.trafficVerified]) -
     * the greeting alone only proves the inbound listens while a dead
     * server blackholes everything behind it. An Xray run that cannot
     * verify inside [XRAY_VERIFY_WINDOW_MS] reports [Gate.TIMED_OUT] so
     * the caller errors honestly instead of spinning to its deadline.
     * Blocking (probe timeouts); call off the main thread.
     */
    fun connectedGate(port: Int): Gate = when (active) {
        Kind.AETHER ->
            // Same honesty bar as Xray: READY + greeting only prove the
            // inbound listens; a real CONNECT through the tunnel must
            // succeed before anything reads CONNECTED.
            if (phase() == CorePhase.READY && SocksProbe.trafficVerified(port)) {
                Gate.READY
            } else {
                Gate.WAITING
            }
        Kind.XRAY -> when {
            !XrayProcess.isRunning -> Gate.WAITING
            // Fast honest CONNECTED: real HTTP/TLS bytes through the
            // outbound. UDP/Telegram proof is ADVISORY (health monitor,
            // log only) - v1.2.9 gated on it serially and healthy
            // tunnels sat in CONNECTING / got killed by failover.
            SocksProbe.trafficVerified(port) -> {
                XrayProcess.markTrafficVerified()
                Gate.READY
            }
            XrayProcess.uptimeMs() > XRAY_VERIFY_WINDOW_MS -> Gate.TIMED_OUT
            else -> Gate.WAITING
        }
    }

    /**
     * Starts the right core for [profile] on the session SOCKS port. Returns
     * false when the spawn failed (reason in the shared log buffer). A fresh
     * start resets Xray's instant-exit streak; the OTHER engine is always
     * stopped first so two cores can never fight over the SOCKS port.
     */
    fun start(context: Context, mode: TrafficMode, profile: Profile): Boolean =
        startInternal(context, profile, fresh = true)

    /**
     * Watchdog relaunch of [profile] with current settings, keeping the
     * engine choice. [resetXrayStreak] is for the profile switcher (a new
     * profile must not inherit the old one's instant-exit streak); the
     * watchdog leaves it false so the cap can actually trip.
     */
    fun relaunch(
        context: Context,
        profile: Profile,
        resetXrayStreak: Boolean = false,
    ): Boolean = startInternal(context, profile, fresh = resetXrayStreak)

    /**
     * Start/stop are serialized on this object's monitor: a teardown
     * running on IO (afterEngineTeardown) overlapping a fresh start used
     * to kill the NEW core through the shared process fields - one of
     * the ways a fast mode switch or profile switch died seconds in.
     * The waits inside are bounded (process destroy + reap), and every
     * caller already tolerates them off the main thread or in a service
     * start that previously paid the same waits unsynchronized.
     */
    @Synchronized
    private fun startInternal(context: Context, profile: Profile, fresh: Boolean): Boolean {
        val s = ConnectionManager.settings.settings.value
        activeProfileId = profile.id
        // Proof caches belong to THIS config from now on; the previous
        // config's verdict on the same port is void.
        SocksProbe.bindIdentity(profile.identityKey())
        return if (profile.method.xrayFamily) {
            if (!XrayProcess.available(context)) {
                active = Kind.XRAY
                return false
            }
            // v1.0.20: reject an unfinished server section honestly instead
            // of letting Xray die on a broken JSON.
            if (profile.xrayAddress.isBlank() || profile.xrayPort <= 0 || profile.xrayId.isBlank()) {
                active = Kind.XRAY
                AetherProcess.append("[-] xray profile incomplete: fill server, port and id/password")
                return false
            }
            // Plaintext VLESS/Trojan to a public address: the bundled
            // core refuses the config at load and no supported field
            // or env re-allows it (see XrayConfig.unsupportedReason).
            // Refuse here too, so no caller - watchdog included - can
            // spawn a restart loop on it. ConnectionManager surfaces
            // the localized reason before this point.
            XrayConfig.unsupportedReason(profile)?.let { reason ->
                active = Kind.XRAY
                AetherProcess.append(
                    "[-] xray profile unsupported ($reason): " +
                        "${profile.method.methodLabel} without TLS/encryption " +
                        "to ${profile.xrayAddress}:${profile.xrayPort}",
                )
                return false
            }
            // v1.0.22, the protocol-combination option: resolve the saved
            // chain hop (standard proxySettings chaining) at connect time, so
            // an edited/renamed/deleted hop is always the live truth.
            // An unsupported (plaintext public) hop is dropped by
            // XrayConfig/XrayProcess and the session runs direct.
            val hop = ConnectionManager.profiles.byId(profile.chainProfileId)
                ?.takeIf { XrayConfig.unsupportedReason(it) == null }
            // Stop the other engine BEFORE spawning: a leftover aether core
            // holding the SOCKS port made Xray die on its bind (and the
            // watchdog then relaunched it into the same wall).
            AetherProcess.stop()
            active = Kind.XRAY
            if (fresh) XrayProcess.resetInstantExitStreak()
            XrayProcess.start(context, profile, s.socksPort, s.socksBindAll, hop)
        } else {
            // Same rule mirrored: no Xray may outlive a MASQUE start.
            XrayProcess.stop()
            active = Kind.AETHER
            val args = AetherArgs.build(profile, s, context.filesDir)
            AetherProcess.start(context, args, AetherArgs.envFor(s, profile))
        }
    }

    /** Stops whichever core(s) may be alive; always safe. Serialized
     *  with [startInternal] - see its note. */
    @Synchronized
    fun stop() {
        SocksProbe.bindIdentity("")
        XrayProcess.stop()
        AetherProcess.stop()
    }
}
