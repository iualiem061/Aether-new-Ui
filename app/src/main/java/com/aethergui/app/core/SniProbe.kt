package com.aethergui.app.core

import android.os.Build
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket

/**
 * SNI tooling for the Sky Radio "جعل SNI" page.
 *
 * Three tiers, matching what Android actually allows:
 *  1. Mask — an allowed SNI on the MASQUE handshake (core --masque-sni).
 *  2. Fragment + ECH + noise — core flags, no root.
 *  3. Real spoofing — fake ClientHello with a wrong TCP sequence number
 *     (patterniha's SNI-Spoofing technique). That needs raw packet
 *     injection, which unrooted Android forbids; the UI gates it on root
 *     and this object only reports whether root looks present.
 *
 * [probe] checks whether a candidate SNI passes the local network by
 * completing a real TLS handshake to a Cloudflare edge address while
 * presenting that SNI. Blocking; call from IO.
 */
object SniProbe {

    data class Result(
        val sni: String,
        val passed: Boolean,
        val millis: Long,
        val detail: String = "",
    )

    /** Cloudflare anycast edge used as the probe target. */
    const val EDGE_IP = "162.159.198.2"
    const val EDGE_PORT = 443

    fun probe(sni: String, timeoutMs: Int = 6_000): Result {
        val clean = sni.trim().lowercase()
        if (clean.isBlank()) return Result(clean, false, 0, "empty")
        val started = System.currentTimeMillis()
        var socket: SSLSocket? = null
        return try {
            val plain = Socket()
            plain.connect(InetSocketAddress(EDGE_IP, EDGE_PORT), timeoutMs)
            val factory = SSLContext.getDefault().socketFactory
            socket = factory.createSocket(plain, EDGE_IP, EDGE_PORT, true) as SSLSocket
            val params = socket.sslParameters
            params.serverNames = listOf(SNIHostName(clean))
            params.endpointIdentificationAlgorithm = "HTTPS"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                params.applicationProtocols = arrayOf("h2", "http/1.1")
            }
            socket.sslParameters = params
            socket.soTimeout = timeoutMs
            socket.startHandshake()
            val alpn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                socket.applicationProtocol ?: ""
            } else ""
            Result(clean, true, System.currentTimeMillis() - started, alpn)
        } catch (e: Exception) {
            Result(
                clean, false, System.currentTimeMillis() - started,
                e.message?.take(120) ?: e.javaClass.simpleName,
            )
        } finally {
            runCatching { socket?.close() }
        }
    }

    /** Best-effort root detection; never executes su (no prompt, no side effects). */
    fun rootLikelyPresent(): Boolean {
        if (Build.TAGS?.contains("test-keys") == true) return true
        val paths = listOf(
            "/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su",
            "/data/local/xbin/su", "/data/local/bin/su", "/system/sd/xbin/su",
            "/system/bin/failsafe/su", "/data/local/su",
        )
        return paths.any { runCatching { File(it).exists() }.getOrDefault(false) }
    }

    enum class Mode { OFF, MASK, FRAGMENT_ECH, REAL }

    /** The mode a profile is currently configured for, derived from its fields. */
    fun modeOf(profile: Profile): Mode = when {
        profile.fragment && profile.ech == Ech.AUTO -> Mode.FRAGMENT_ECH
        profile.sni.isNotBlank() || profile.xraySni.isNotBlank() -> Mode.MASK
        else -> Mode.OFF
    }

    /**
     * Returns a copy of [profile] with the chosen SNI tier applied.
     * REAL is intentionally not applied here: without the native injection
     * engine it would be a fake toggle, so callers must gate it in the UI.
     */
    fun apply(profile: Profile, mode: Mode, fakeSni: String): Profile {
        val sni = fakeSni.trim()
        return when (mode) {
            Mode.OFF -> profile.copy(
                sni = "", fragment = false, ech = Ech.OFF,
                noize = if (profile.noize == Noize.FIREWALL) Noize.OFF else profile.noize,
            )
            Mode.MASK -> if (profile.method.xrayFamily) {
                profile.copy(xraySni = sni)
            } else {
                profile.copy(sni = sni)
            }
            Mode.FRAGMENT_ECH -> profile.copy(
                sni = if (profile.method.xrayFamily) profile.sni else sni,
                xraySni = if (profile.method.xrayFamily) sni else profile.xraySni,
                fragment = true,
                fragmentSize = if (profile.fragmentSize > 0) profile.fragmentSize else 16,
                fragmentDelay = if (profile.fragmentDelay > 0) profile.fragmentDelay else 2,
                ech = Ech.AUTO,
                noize = if (profile.noize == Noize.OFF) Noize.FIREWALL else profile.noize,
            )
            Mode.REAL -> profile
        }
    }
}
