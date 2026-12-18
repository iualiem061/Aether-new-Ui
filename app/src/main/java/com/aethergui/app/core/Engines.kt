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

    /** Phase: Xray has no warm-up story - alive means READY, the SOCKS probe
     *  in the service loop stays the real connected gate. */
    fun phase(): CorePhase = when {
        active == Kind.XRAY && XrayProcess.isRunning -> CorePhase.READY
        else -> AetherProcess.phase.value
    }

    /** Fatal verdicts only exist for the aether core; Xray reports via logs. */
    fun fatal(): AetherProcess.CoreFatal = when {
        active == Kind.XRAY -> AetherProcess.CoreFatal.NONE
        else -> AetherProcess.fatal.value
    }

    /**
     * Starts the right core for [profile] on the session SOCKS port. Returns
     * false when the spawn failed (reason in the shared log buffer).
     */
    fun start(context: Context, mode: TrafficMode, profile: Profile): Boolean {
        val s = ConnectionManager.settings.settings.value
        activeProfileId = profile.id
        return if (profile.method.xrayFamily) {
            active = Kind.XRAY
            if (!XrayProcess.available(context)) return false
            // v1.0.20: reject an unfinished server section honestly instead
            // of letting Xray die on a broken JSON.
            if (profile.xrayAddress.isBlank() || profile.xrayPort <= 0 || profile.xrayId.isBlank()) {
                AetherProcess.append("[-] xray profile incomplete: fill server, port and id/password")
                return false
            }
            // v1.0.22, the protocol-combination option: resolve the saved
            // chain hop (standard proxySettings chaining) at connect time, so
            // an edited/renamed/deleted hop is always the live truth.
            val hop = ConnectionManager.profiles.byId(profile.chainProfileId)
            XrayProcess.start(context, profile, s.socksPort, s.socksBindAll, hop)
        } else {
            active = Kind.AETHER
            val args = AetherArgs.build(profile, s, context.filesDir)
            AetherProcess.start(context, args, AetherArgs.envFor(s))
        }
    }

    /** Watchdog relaunch of [profile] with current settings, keeping the engine choice. */
    fun relaunch(context: Context, profile: Profile): Boolean {
        val s = ConnectionManager.settings.settings.value
        return if (profile.method.xrayFamily) {
            active = Kind.XRAY
            // v1.0.22: same chain resolution as [start] - the watchdog must
            // rebuild the exact same tunnel the user asked for.
            val hop = ConnectionManager.profiles.byId(profile.chainProfileId)
            XrayProcess.start(context, profile, s.socksPort, s.socksBindAll, hop)
        } else {
            active = Kind.AETHER
            val args = AetherArgs.build(profile, s, context.filesDir)
            AetherProcess.start(context, args, AetherArgs.envFor(s))
        }
    }

    /** Stops whichever core(s) may be alive; always safe. */
    fun stop() {
        XrayProcess.stop()
        AetherProcess.stop()
    }
}
