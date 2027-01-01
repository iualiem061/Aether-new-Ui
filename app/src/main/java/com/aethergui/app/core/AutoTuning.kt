package com.aethergui.app.core

import kotlin.math.ceil

/**
 * Idea 4: auto MTU / buffer sizing from MEASURED evidence, never from a
 * guess dressed as a measurement.
 *
 * What is actually known at connect time, and where it comes from:
 *  - transport / metered / link-bandwidth estimate: the underlay
 *    network's [android.net.NetworkCapabilities] (read by the VPN
 *    service before the TUN exists, so the caps describe the real
 *    radio/Wi-Fi, not our own tunnel);
 *  - tunnel RTT: the per-network EWMA [NetworkRouteMemory] persisted
 *    from the health monitor's real through-tunnel samples, else the
 *    previous session's [LatencyHistory] median (it is only cleared
 *    at markConnected, so at connect time it still holds the last
 *    session), else the Smart Advisor's direct-TCP median;
 *  - throughput: the previous/current session's measured peak from
 *    [StatsCollector] (published here via [recordPeak] as it samples);
 *  - path MTU: the Smart Advisor's DF-ping result, only when the
 *    advisor ran on the same transport the phone is on now;
 *  - RAM: the existing hev buffer tier input.
 *
 * The TUN MTU is the app<->hev hop (hev re-originates every flow), so
 * 8500 stays the answer on a healthy line: fewer packets/syscalls per
 * byte. It only steps DOWN when evidence says the path is constrained
 * (cellular + metered + high RTT + thin link + a measured small path
 * MTU), where giant UDP datagrams fragment on the real path and a
 * lost packet costs an 8.5 KB retransmit. With no evidence at all the
 * plan is exactly the old behaviour (8500, RAM-tier buffer), so this
 * can never regress a first-ever connect.
 *
 * Buffers follow the bandwidth-delay product: a per-flow buffer below
 * throughput x RTT caps the flow at buffer/RTT no matter how fast the
 * config is. hev's tcp-buffer-size and Xray's policy bufferSize are
 * set to the SAME derived tier so neither hop is the bottleneck.
 *
 * An explicit user MTU always wins (see Settings.tunMtuExplicit);
 * auto-tuning then only sizes the buffers.
 */
object AutoTuning {

    enum class Transport { WIFI, CELLULAR, ETHERNET, UNKNOWN }

    /** Everything the derivation is allowed to look at. Null = unknown. */
    data class Evidence(
        val transport: Transport = Transport.UNKNOWN,
        val metered: Boolean? = null,
        /** Measured RTT in ms (tunnel EWMA/median preferred). */
        val rttMs: Long? = null,
        /** Measured peak throughput, bytes/sec, either direction. */
        val peakBytesPerSec: Double? = null,
        /** Directional measured peaks; each side is sized by its own BDP. */
        val peakDownBytesPerSec: Double? = null,
        val peakUpBytesPerSec: Double? = null,
        /** Android's link estimate; only a fallback when no peak was measured. */
        val linkDownKbps: Int? = null,
        /** Android's uplink estimate; upload sizing must not be downlink-only. */
        val linkUpKbps: Int? = null,
        /** Smart Advisor DF-ping optimum, same-transport only. */
        val advisorOptimalMtu: Int? = null,
        val totalRamBytes: Long = 0L,
    )

    data class Plan(
        val mtu: Int,
        val mtuExplicit: Boolean,
        /** Directional Aether netstack buffers, bytes. */
        val rxBufferBytes: Int,
        val txBufferBytes: Int,
        /** hev tcp-buffer-size, bytes (shared: the larger direction). */
        val hevTcpBufferBytes: Int,
        /** Xray policy bufferSize, KB - the same tier as hev. */
        val xrayBufferKb: Int,
        /** One-line evidence summary for the Logs screen. */
        val reason: String,
    )

    const val DEFAULT_MTU = 8500
    const val MIN_MTU = 1280
    const val MAX_MTU = 9000

    private const val KIB = 1024
    private val BUFFER_TIERS = intArrayOf(512 * KIB, 1024 * KIB, 2048 * KIB, 4096 * KIB)

    // ------------------------------------------------------------- store --

    /** The plan the VPN service computed for the current connect. Xray
     *  renders its buffer from here, so a watchdog relaunch mid-session
     *  keeps the same tier the TUN/hev were built with. */
    @Volatile
    var lastPlan: Plan? = null
        private set

    /** Measured peak throughput of the running/last session. */
    @Volatile
    private var recordedPeakBytesPerSec: Double = 0.0
    @Volatile private var recordedPeakDownBytesPerSec: Double = 0.0
    @Volatile private var recordedPeakUpBytesPerSec: Double = 0.0

    fun publishPlan(plan: Plan) {
        lastPlan = plan
    }

    /** A plan belongs to one session/network; never size the next
     *  session (or SOCKS mode) from a stale VPN plan. */
    fun clearPlan() {
        lastPlan = null
    }

    /** [StatsCollector] feeds every sampled peak here. */
    fun recordPeak(bytesPerSec: Double) {
        if (bytesPerSec.isFinite() && bytesPerSec > recordedPeakBytesPerSec) {
            recordedPeakBytesPerSec = bytesPerSec
        }
    }

    fun recordDirectionalPeaks(downBytesPerSec: Double, upBytesPerSec: Double) {
        if (downBytesPerSec.isFinite() && downBytesPerSec > recordedPeakDownBytesPerSec) {
            recordedPeakDownBytesPerSec = downBytesPerSec
        }
        if (upBytesPerSec.isFinite() && upBytesPerSec > recordedPeakUpBytesPerSec) {
            recordedPeakUpBytesPerSec = upBytesPerSec
        }
        recordPeak(maxOf(downBytesPerSec, upBytesPerSec))
    }

    /** A new session re-measures: last session's peak must not size
     *  this session's buffers once sampling has started again. The
     *  connect-time plan is computed BEFORE stats restart, so the
     *  previous peak is still readable exactly when it is needed. */
    fun resetPeak() {
        recordedPeakBytesPerSec = 0.0
        recordedPeakDownBytesPerSec = 0.0
        recordedPeakUpBytesPerSec = 0.0
    }

    fun peakBytesPerSec(): Double? = recordedPeakBytesPerSec.takeIf { it > 0.0 }
    fun peakDownBytesPerSec(): Double? = recordedPeakDownBytesPerSec.takeIf { it > 0.0 }
    fun peakUpBytesPerSec(): Double? = recordedPeakUpBytesPerSec.takeIf { it > 0.0 }

    /** Test hook: forget plan + peak so config rendering is pristine. */
    fun clearForTest() {
        lastPlan = null
        resetPeak()
    }

    /**
     * The Xray policy buffer for the next config render. With a VPN
     * plan published, that plan's tier (RAM-aware). In SOCKS-only mode
     * there is no TUN plan, so derive from whatever measured evidence
     * exists (session peak + live latency median); with none, the old
     * fixed 1024 KB.
     */
    fun xrayBufferKb(): Int {
        lastPlan?.let { return it.xrayBufferKb }
        val rtt = medianRttMs(LatencyHistory.samples.value)
        val peak = peakBytesPerSec()
        if (rtt == null && peak == null) return 1024
        return bufferBytes(
            Evidence(
                rttMs = rtt,
                peakBytesPerSec = peak,
                peakDownBytesPerSec = peakDownBytesPerSec(),
                peakUpBytesPerSec = peakUpBytesPerSec(),
            ),
        ) / KIB
    }

    /** Median of real RTT samples; null when there is nothing honest. */
    fun medianRttMs(samples: List<Long>): Long? {
        val clean = samples.filter { it > 0 }.sorted()
        if (clean.isEmpty()) return null
        return clean[clean.size / 2]
    }

    // -------------------------------------------------------- derivation --

    fun plan(
        settingsMtu: Int,
        mtuExplicit: Boolean,
        evidence: Evidence,
        bufferPreset: TcpBufferPreset = TcpBufferPreset.AUTO,
    ): Plan {
        // One preset decision for every hop (Aether RX/TX, hev, Xray):
        // ECO really saves memory everywhere, LARGE really lifts the
        // shared hops too, RAM-capped so many flows cannot balloon.
        val presetBytes = when (bufferPreset) {
            TcpBufferPreset.AUTO -> null
            TcpBufferPreset.ECO -> 256 * KIB
            TcpBufferPreset.LARGE -> minOf(
                4096 * KIB,
                maxOf(ramCapBytes(evidence.totalRamBytes), 2048 * KIB),
            )
        }
        val rxBuffer = presetBytes ?: directionalBufferBytes(evidence, download = true)
        val txBuffer = presetBytes ?: directionalBufferBytes(evidence, download = false)
        val buffer = maxOf(rxBuffer, txBuffer)
        val mtu = if (mtuExplicit) {
            settingsMtu.coerceIn(MIN_MTU, MAX_MTU)
        } else {
            autoMtu(evidence)
        }
        return Plan(
            mtu = mtu,
            mtuExplicit = mtuExplicit,
            rxBufferBytes = rxBuffer,
            txBufferBytes = txBuffer,
            hevTcpBufferBytes = buffer,
            xrayBufferKb = buffer / KIB,
            reason = describe(evidence, mtuExplicit),
        )
    }

    /**
     * Evidence-gated step-down from [DEFAULT_MTU]. Each constraint the
     * line actually shows adds a point; the tiers are the packet sizes
     * the app<->hev hop then speaks. A measured path MTU under 1250
     * (the advisor really DF-pinged it) jumps straight to 1400: UDP
     * datagrams bigger than the path fragment, and fragmentation on a
     * lossy radio is how "connected, nothing loads" happens.
     */
    fun autoMtu(evidence: Evidence): Int {
        // TUN MTU is only the app<->hev hop; hev re-originates TCP, so
        // cellular/metered/high-RTT alone must not shrink it (that only
        // multiplies packets, syscalls and CPU). Only a measured path
        // MTU steps it down, for passed-through UDP datagrams.
        val advisor = evidence.advisorOptimalMtu?.takeIf { it > 0 } ?: return DEFAULT_MTU
        return when {
            advisor < 1250 -> 1400
            advisor < 1350 -> 2800
            else -> DEFAULT_MTU
        }
    }

    /**
     * Per-flow buffer tier from the bandwidth-delay product, clamped
     * by RAM. Throughput evidence is the measured session peak when
     * there is one; Android's link estimate is only a fallback and is
     * capped at 100 Mbps because Wi-Fi link rates (866 Mbps and up)
     * say nothing about the tunnel's real speed. The peak is the
     * aggregate of all flows, so using it whole for one flow is
     * deliberately generous - the tier ceiling and RAM cap keep it
     * honest. No evidence at all = the old RAM tier, unchanged.
     */
    /** Shared-hop buffer: the larger of the two directional BDPs. */
    fun bufferBytes(evidence: Evidence): Int = maxOf(
        directionalBufferBytes(evidence, download = true),
        directionalBufferBytes(evidence, download = false),
    )

    fun directionalBufferBytes(evidence: Evidence, download: Boolean): Int {
        val ramCap = ramCapBytes(evidence.totalRamBytes)
        val directionalPeak = if (download) {
            evidence.peakDownBytesPerSec
        } else {
            evidence.peakUpBytesPerSec
        }
        val peakBps = (directionalPeak ?: evidence.peakBytesPerSec)
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?.times(8.0)
        val linkKbps = if (download) evidence.linkDownKbps else evidence.linkUpKbps
        val linkBps = linkKbps?.takeIf { it > 0 }
            ?.let { minOf(it.toLong() * 1000L, 200_000_000L).toDouble() }
        val throughputBps = peakBps ?: linkBps
        val rttMs = evidence.rttMs?.takeIf { it > 0 }
        if (throughputBps == null && rttMs == null) {
            // Exactly the pre-auto-tuning behaviour.
            return minOf(1024 * KIB, ramCap)
        }
        // Unknown RTT with known throughput: assume a typical public
        // exit (200 ms) rather than pretending the path is local.
        val effectiveRttMs = (rttMs ?: 200L).coerceIn(10L, 2000L)
        var needed = if (throughputBps != null) {
            throughputBps / 8.0 * (effectiveRttMs / 1000.0)
        } else {
            0.0
        }
        // A genuinely high-RTT path earns at least 2 MiB when RAM
        // allows, even before a throughput peak exists: 1 MiB at
        // 450 ms still caps one flow near 18 Mbps in either direction.
        if (effectiveRttMs >= 400) needed = maxOf(needed, (2048 * KIB).toDouble())
        val tier = BUFFER_TIERS.firstOrNull { it >= ceil(needed).toLong() }
            ?: BUFFER_TIERS.last()
        // Floor at the no-evidence default: a small computed BDP
        // (e.g. link rate x a short local RTT) must not shrink the
        // buffer below 1 MiB, because one upload flow to a far exit
        // then caps at tier/RTT (~21 Mbps at 200 ms) while download
        // aggregates many flows and looks strong. Evidence sizes
        // buffers up, never down; low-RAM cap still applies.
        return maxOf(minOf(tier, ramCap), minOf(1024 * KIB, ramCap))
    }

    /**
     * RAM ceiling for one flow's buffer (hev task stack carries it,
     * and many flows multiply it): under 3 GB keeps 512 KiB, 4 GB
     * and up may use 2 MiB when the BDP asks, 8 GB and up may use
     * 4 MiB on a proven large BDP. Unknown RAM stays at 1 MiB.
     */
    fun ramCapBytes(totalRamBytes: Long): Int = when {
        totalRamBytes in 1 until 3L * 1024 * 1024 * 1024 -> 512 * KIB
        totalRamBytes >= 8L * 1024 * 1024 * 1024 -> 4096 * KIB
        totalRamBytes >= 4L * 1024 * 1024 * 1024 -> 2048 * KIB
        else -> 1024 * KIB
    }

    private fun describe(evidence: Evidence, mtuExplicit: Boolean): String {
        val parts = mutableListOf<String>()
        parts += if (mtuExplicit) "mtu=user" else "mtu=auto"
        parts += "net=" + evidence.transport.name.lowercase()
        if (evidence.metered == true) parts += "metered"
        evidence.rttMs?.takeIf { it > 0 }?.let { parts += "rtt=${it}ms" }
        evidence.peakBytesPerSec?.takeIf { it > 0 }
            ?.let { parts += "peak=${(it * 8 / 1_000_000).toInt()}Mbps" }
        evidence.linkDownKbps?.takeIf { it > 0 }
            ?.let { parts += "linkDown=${it / 1000}Mbps" }
        evidence.linkUpKbps?.takeIf { it > 0 }
            ?.let { parts += "linkUp=${it / 1000}Mbps" }
        evidence.advisorOptimalMtu?.takeIf { it > 0 }
            ?.let { parts += "pathMtu=$it" }
        return parts.joinToString(" ")
    }
}
