package com.aethergui.app.core

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Ideas 4+5: auto MTU/buffer from measured evidence (explicit user
 * MTU always wins, no evidence = old behaviour) and the cached
 * in-tunnel DNS shape (cache/serveStale bounded, resolver pinned to
 * the proxy, prefetch only ever through the loopback SOCKS inbound).
 */
@RunWith(RobolectricTestRunner::class)
class AutoTuningDnsTest {

    @BeforeTest
    fun cleanStores() {
        AutoTuning.clearForTest()
        LatencyHistory.onSessionStart()
        RuntimeEnvironment.getApplication()
            .getSharedPreferences("settings", 0).edit().clear().commit()
    }

    @AfterTest
    fun resetStores() {
        AutoTuning.clearForTest()
        LatencyHistory.onSessionStart()
    }

    private val gb = 1024L * 1024 * 1024

    // ------------------------------------------------------- idea 4: MTU --

    @Test
    fun noEvidenceKeepsOldBehaviour() {
        val plan = AutoTuning.plan(8500, mtuExplicit = false, AutoTuning.Evidence())
        assertEquals(8500, plan.mtu)
        assertEquals(1_048_576, plan.hevTcpBufferBytes)
        assertEquals(1024, plan.xrayBufferKb)
        // Low-RAM tier unchanged too.
        val lowRam = AutoTuning.plan(
            8500, mtuExplicit = false,
            AutoTuning.Evidence(totalRamBytes = 2 * gb),
        )
        assertEquals(524_288, lowRam.hevTcpBufferBytes)
        assertEquals(512, lowRam.xrayBufferKb)
    }

    @Test
    fun explicitUserMtuAlwaysWins() {
        val poor = AutoTuning.Evidence(
            transport = AutoTuning.Transport.CELLULAR,
            metered = true,
            rttMs = 600,
            linkDownKbps = 1_000,
            advisorOptimalMtu = 1100,
        )
        assertEquals(1400, AutoTuning.plan(8500, false, poor).mtu)
        // The person's own number is verbatim, even on a poor line,
        // and still clamped to the offered range.
        assertEquals(8500, AutoTuning.plan(8500, true, poor).mtu)
        assertEquals(1280, AutoTuning.plan(100, true, poor).mtu)
        assertEquals(9000, AutoTuning.plan(99_999, true, poor).mtu)
    }

    @Test
    fun autoMtuStepsDownOnlyOnEvidence() {
        fun mtu(ev: AutoTuning.Evidence) = AutoTuning.plan(8500, false, ev).mtu
        // Healthy Wi-Fi / ethernet: full size.
        assertEquals(8500, mtu(AutoTuning.Evidence(
            transport = AutoTuning.Transport.WIFI, metered = false,
            rttMs = 80, linkDownKbps = 200_000,
        )))
        assertEquals(8500, mtu(AutoTuning.Evidence(
            transport = AutoTuning.Transport.ETHERNET, rttMs = 120,
        )))
        // Cellular/metered/high-RTT/thin-link alone never shrink the
        // local TUN hop: hev re-originates TCP, so a smaller MTU only
        // multiplies packets and CPU.
        assertEquals(8500, mtu(AutoTuning.Evidence(
            transport = AutoTuning.Transport.CELLULAR, metered = true,
            rttMs = 300, linkDownKbps = 2_000,
        )))
        // Only a measured path MTU steps it down (passed-through UDP).
        assertEquals(1400, mtu(AutoTuning.Evidence(
            transport = AutoTuning.Transport.WIFI, advisorOptimalMtu = 1200,
        )))
        assertEquals(2800, mtu(AutoTuning.Evidence(
            transport = AutoTuning.Transport.WIFI, advisorOptimalMtu = 1300,
        )))
        assertEquals(8500, mtu(AutoTuning.Evidence(
            transport = AutoTuning.Transport.WIFI, advisorOptimalMtu = 1400,
        )))
    }

    // ---------------------------------------------------- idea 4: buffer --

    @Test
    fun bufferFollowsBandwidthDelayProduct() {
        fun buffer(ev: AutoTuning.Evidence) = AutoTuning.bufferBytes(ev)
        // 50 Mbps peak x 200 ms RTT = 1.25 MB BDP: 2 MiB tier on
        // 4 GB+ RAM, capped to 512 KiB on a low-RAM phone.
        val fast = AutoTuning.Evidence(
            rttMs = 200, peakBytesPerSec = 6_250_000.0, totalRamBytes = 8 * gb,
        )
        assertEquals(2_097_152, buffer(fast))
        assertEquals(2_097_152, buffer(fast.copy(totalRamBytes = 4 * gb)))
        assertEquals(524_288, buffer(fast.copy(totalRamBytes = 2 * gb)))
        // Small BDP (8 Mbps x 100 ms = 100 KB) still floors at 1 MiB:
        // evidence sizes buffers up, never below the no-evidence
        // default, or one upload flow caps at tier/RTT.
        assertEquals(1_048_576, buffer(AutoTuning.Evidence(
            rttMs = 100, peakBytesPerSec = 1_000_000.0, totalRamBytes = 8 * gb,
        )))
        // Uplink estimate counts too (not downlink-only sizing).
        assertEquals(4_194_304, buffer(AutoTuning.Evidence(
            rttMs = 200, linkDownKbps = 5_000, linkUpKbps = 866_000,
            totalRamBytes = 8 * gb,
        )))
        // High RTT alone earns 2 MiB (1 MiB at 450 ms caps ~18 Mbps).
        assertEquals(2_097_152, buffer(AutoTuning.Evidence(
            rttMs = 450, totalRamBytes = 8 * gb,
        )))
        // Link estimate is only a fallback and capped at 200 Mbps:
        // an 866 Mbps Wi-Fi rate must not size the buffer by itself.
        assertEquals(4_194_304, buffer(AutoTuning.Evidence(
            rttMs = 200, linkDownKbps = 866_000, totalRamBytes = 8 * gb,
        )))
        // Directional peaks size each side by its own BDP; the shared
        // hop takes the larger side so neither direction bottlenecks.
        val directional = AutoTuning.plan(
            8500, false,
            AutoTuning.Evidence(
                rttMs = 200,
                peakDownBytesPerSec = 12_500_000.0,
                peakUpBytesPerSec = 1_250_000.0,
                totalRamBytes = 8 * gb,
            ),
        )
        assertEquals(4_194_304, directional.rxBufferBytes)
        assertEquals(1_048_576, directional.txBufferBytes)
        assertEquals(4_194_304, directional.hevTcpBufferBytes)
        assertEquals(4096, directional.xrayBufferKb)
        // Presets apply to every hop, RAM-capped.
        val eco = AutoTuning.plan(
            8500, false, fast, bufferPreset = TcpBufferPreset.ECO,
        )
        assertEquals(262_144, eco.rxBufferBytes)
        assertEquals(262_144, eco.txBufferBytes)
        assertEquals(256, eco.xrayBufferKb)
        val largeLowRam = AutoTuning.plan(
            8500, false, fast.copy(totalRamBytes = 2 * gb),
            bufferPreset = TcpBufferPreset.LARGE,
        )
        assertEquals(2_097_152, largeLowRam.hevTcpBufferBytes)
        assertEquals(1_048_576, buffer(AutoTuning.Evidence(
            rttMs = 200, linkDownKbps = 20_000, totalRamBytes = 8 * gb,
        )))
        // hev and Xray always share the tier.
        val plan = AutoTuning.plan(8500, false, fast)
        assertEquals(plan.hevTcpBufferBytes / 1024, plan.xrayBufferKb)
    }

    @Test
    fun xrayBufferReadsPublishedPlanThenMeasuredEvidence() {
        // Nothing measured: the old fixed 1024 KB.
        assertEquals(1024, AutoTuning.xrayBufferKb())
        // A published VPN plan wins (RAM-aware tier).
        AutoTuning.publishPlan(
            AutoTuning.plan(
                8500, false,
                AutoTuning.Evidence(
                    rttMs = 200, peakBytesPerSec = 6_250_000.0,
                    totalRamBytes = 8 * gb,
                ),
            ),
        )
        assertEquals(2048, AutoTuning.xrayBufferKb())
        // SOCKS-only mode (no plan): derive from session peak + RTT.
        AutoTuning.clearForTest()
        AutoTuning.recordPeak(1_000_000.0)
        LatencyHistory.record(100)
        assertEquals(1024, AutoTuning.xrayBufferKb()) // 1 MiB floor
    }

    @Test
    fun settingsStoreMarksDeliberateMtuExplicit() {
        val context = RuntimeEnvironment.getApplication()
        val store = SettingsStore(context)
        assertEquals(8500, store.settings.value.tunMtu)
        assertFalse(store.settings.value.tunMtuExplicit)
        // A deliberate change becomes explicit and persists.
        store.update { it.copy(tunMtu = 1400) }
        assertTrue(store.settings.value.tunMtuExplicit)
        assertTrue(SettingsStore(context).settings.value.tunMtuExplicit)
        // Unrelated updates never clear it.
        store.update { it.copy(autoReconnect = false) }
        assertTrue(store.settings.value.tunMtuExplicit)
    }

    @Test
    fun preFlagInstallsReadExplicitOnlyWhenNonDefault() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("settings", 0)
        // Old install, deliberate 1400, no flag key yet.
        prefs.edit().clear()
            .putInt("settings_version", 5)
            .putInt("tun_mtu", 1400)
            .commit()
        assertTrue(SettingsStore(context).settings.value.tunMtuExplicit)
        // Old install on the factory 8500: still auto-tunable.
        prefs.edit().clear()
            .putInt("settings_version", 5)
            .putInt("tun_mtu", 8500)
            .commit()
        assertFalse(SettingsStore(context).settings.value.tunMtuExplicit)
    }

    // --------------------------------------------------------- idea 5: DNS --

    @Test
    fun xrayDnsCacheShapeAndLeakPinning() {
        val p = Profile(
            id = "a", name = "a", method = Method.VLESS,
            xrayTransport = XrayTransport.WS, xraySecurity = XraySecurity.TLS,
            xrayAddress = "cdn.example.com", xrayPort = 443,
        )
        val doc = XrayConfig.config(p, 10808, bindAll = false)
        val dns = doc["dns"]!!.jsonObject
        assertEquals("false", dns["disableCache"]!!.jsonPrimitive.content)
        assertEquals("false", dns["disableFallback"]!!.jsonPrimitive.content)
        assertEquals("true", dns["serveStale"]!!.jsonPrimitive.content)
        // Bounded stale window, not the core's serve-forever default.
        assertEquals("3600", dns["serveExpiredTTL"]!!.jsonPrimitive.content)
        assertEquals("UseIPv4", dns["queryStrategy"]!!.jsonPrimitive.content)
        // DoH first, TCP fallback, UDP last resort - all IP literals,
        // so resolving the resolver never needs another resolver.
        val servers = dns["servers"]!!.jsonArray
            .map { it.jsonObject["address"]!!.jsonPrimitive.content }
        assertEquals(
            listOf(
                "https://1.1.1.1/dns-query",
                "https://8.8.8.8/dns-query",
                "tcp://1.1.1.1",
                "udp://1.1.1.1",
            ),
            servers,
        )
        // Leak pinning unchanged: resolver queries ride the proxy,
        // app port-53 goes to the dns outbound, never freedom.
        val rules = doc["routing"]!!.jsonObject["rules"]!!.jsonArray
            .map { it.jsonObject }
        assertEquals("proxy", rules[0]["outboundTag"]!!.jsonPrimitive.content)
        assertEquals(
            "dns-in",
            rules[0]["inboundTag"]!!.jsonArray[0].jsonPrimitive.content,
        )
        assertEquals("dns-out", rules[1]["outboundTag"]!!.jsonPrimitive.content)
        assertEquals("53", rules[1]["port"]!!.jsonPrimitive.content)
        // No ECS/clientIP is ever disclosed to the resolver.
        assertNull(dns["clientIP"])
    }

    @Test
    fun xrayConfigBufferComesFromPlan() {
        AutoTuning.publishPlan(
            AutoTuning.plan(
                8500, false,
                AutoTuning.Evidence(
                    rttMs = 200, peakBytesPerSec = 6_250_000.0,
                    totalRamBytes = 8 * gb,
                ),
            ),
        )
        val p = Profile(
            id = "a", name = "a", method = Method.VLESS,
            xrayAddress = "cdn.example.com", xrayPort = 443,
        )
        val level = XrayConfig.config(p, 10808, bindAll = false)["policy"]!!
            .jsonObject["levels"]!!.jsonObject["0"]!!.jsonObject
        assertEquals("2048", level["bufferSize"]!!.jsonPrimitive.content)
    }

    @Test
    fun dnsQueryAndResponseValidation() {
        val query = DnsPrefetch.buildDnsQuery("api.telegram.org", 0x1234)
        assertEquals(0x12, query[0].toInt() and 0xFF)
        assertEquals(0x34, query[1].toInt() and 0xFF)
        assertEquals(1, query[5].toInt()) // QDCOUNT
        assertEquals(1, query[query.size - 3].toInt()) // QTYPE A
        // A valid answer: txid echo, QR set, rcode 0, one answer.
        val answer = query.copyOf().apply {
            this[2] = 0x81.toByte(); this[3] = 0x80.toByte()
            this[6] = 0; this[7] = 1
        }
        assertTrue(DnsPrefetch.isValidResponse(answer, 0x1234))
        assertFalse(DnsPrefetch.isValidResponse(answer, 0x9999))
        // SERVFAIL and answer-less responses do not count as warmed.
        val servfail = answer.copyOf().apply { this[3] = 0x82.toByte() }
        assertFalse(DnsPrefetch.isValidResponse(servfail, 0x1234))
        val empty = answer.copyOf().apply { this[7] = 0 }
        assertFalse(DnsPrefetch.isValidResponse(empty, 0x1234))
    }

    @Test
    fun prefetchSpeaksSocksToDnsPortOnly() {
        // A fake SOCKS inbound: records every CONNECT target and
        // answers the DNS query like Xray's dns outbound would.
        val targets = mutableListOf<String>()
        val server = ServerSocket(0)
        val domains = listOf("api.telegram.org", "www.google.com", "github.com")
        val acceptor = thread(isDaemon = true) {
            repeat(domains.size) {
                val socket: Socket = server.accept()
                thread(isDaemon = true) {
                    socket.use { s ->
                        val input = s.getInputStream()
                        val out = s.getOutputStream()
                        fun read(n: Int): ByteArray {
                            val buf = ByteArray(n)
                            var got = 0
                            while (got < n) {
                                val r = input.read(buf, got, n - got)
                                if (r < 0) break
                                got += r
                            }
                            return buf
                        }
                        read(3) // greeting
                        out.write(byteArrayOf(0x05, 0x00))
                        val connect = read(10)
                        synchronized(targets) {
                            targets += "${connect[4].toInt() and 0xFF}." +
                                "${connect[5].toInt() and 0xFF}." +
                                "${connect[6].toInt() and 0xFF}." +
                                "${connect[7].toInt() and 0xFF}:" +
                                (((connect[8].toInt() and 0xFF) shl 8) or
                                    (connect[9].toInt() and 0xFF))
                        }
                        out.write(
                            byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0),
                        )
                        val lenBytes = read(2)
                        val length = ((lenBytes[0].toInt() and 0xFF) shl 8) or
                            (lenBytes[1].toInt() and 0xFF)
                        val query = read(length)
                        val answer = query.copyOf().apply {
                            this[2] = 0x81.toByte(); this[3] = 0x80.toByte()
                            this[6] = 0; this[7] = 1
                        } + byteArrayOf(
                            0xC0.toByte(), 0x0C, 0, 1, 0, 1, // name ptr, A, IN
                            0, 0, 1, 0x2C.toByte(), // TTL 300
                            0, 4, 93, 184.toByte(), 216.toByte(), 34,
                        )
                        out.write(
                            byteArrayOf(
                                (answer.size shr 8).toByte(), answer.size.toByte(),
                            ),
                        )
                        out.write(answer)
                        out.flush()
                    }
                }
            }
        }
        try {
            val warmed = DnsPrefetch.prefetch(
                server.localPort, domains, timeoutMs = 3_000,
            )
            assertEquals(domains.size, warmed)
            acceptor.join(3_000)
            // Every query went to port 53 through the proxy inbound -
            // the shape Xray routing hijacks into the dns outbound.
            assertEquals(List(domains.size) { "1.1.1.1:53" }, targets.sorted())
        } finally {
            server.close()
        }
    }

    @Test
    fun prefetchFailsClosedWhenProxyDead() {
        // Nothing listening: zero warmed, no direct-DNS fallback, fast.
        val dead = ServerSocket(0).use { it.localPort }
        val started = System.currentTimeMillis()
        assertEquals(0, DnsPrefetch.prefetch(dead, listOf("www.google.com"), 500))
        assertTrue(System.currentTimeMillis() - started < 5_000)
    }
}
