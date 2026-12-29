package com.aethergui.app.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

/**
 * v1.0.20: the persistent memory of what THIS network really answered.
 *
 * The advisor already measures the truth - it spawns the actual core per
 * protocol combination and per exit route and pushes a real HTTPS request
 * through each. Until now those verdicts lived only in the advisor's in-memory
 * state, so the rest of the UI (country picker badges, profile list, home
 * suggestion) could never see them. Everything measured now lands here, is
 * persisted to files/availability.json, and is keyed "METHOD|EXIT":
 *
 *  - the protocol sweep fills METHOD|"" (that stage pins no exit);
 *  - the location ladder fills MASQUE|DE, GOOL|NL ... PSIPHON_ONLY|TR;
 *  - a later run overwrites the older verdict for the same key.
 *
 * On top of the core-probe verdicts, [probeTcp] answers the second ask -
 * "list every protocol that can actually reach the outside": a VLESS/Trojan/
 * VMess profile is checked with a plain TCP dial to its server, cheap and
 * honest, and the answer is memoised for ten minutes.
 */
object Availability {

    /** One measured verdict of a route on this network. */
    @Serializable
    data class Entry(
        val method: String,
        val exit: String = "",
        val ok: Boolean = false,
        /** Spawn -> first real byte through the tunnel; -1 when it failed. */
        val ms: Long = -1,
        /** The country the exit REALLY landed in, from the trace answer. */
        val exitCountry: String = "",
        val at: Long = 0,
    )

    /** One TCP reachability verdict for an Xray server endpoint. */
    @Serializable
    data class TcpEntry(
        val host: String,
        val port: Int,
        val ok: Boolean,
        val ms: Long = -1,
        val at: Long = 0,
    )

    private val json = Json { ignoreUnknownKeys = true }
    private const val FILE = "availability.json"
    private const val TCP_TTL_MS = 10 * 60 * 1000L

    private val _routes = MutableStateFlow<Map<String, Entry>>(emptyMap())
    val routes: StateFlow<Map<String, Entry>> = _routes.asStateFlow()

    private val _tcp = MutableStateFlow<Map<String, TcpEntry>>(emptyMap())
    val tcp: StateFlow<Map<String, TcpEntry>> = _tcp.asStateFlow()

    /** Absolute files dir captured once at app start, for persistence. */
    private var filesDir: String? = null

    fun key(method: String, exit: String): String =
        "$method|${exit.trim().uppercase()}"

    /** Loads the persisted verdicts at app start; a corrupt file resets it. */
    fun init(context: Context) {
        filesDir = context.filesDir.absolutePath
        runCatching {
            val f = File(filesDir, FILE)
            if (!f.exists()) return
            val stored = json.decodeFromString(Stored.serializer(), f.readText())
            _routes.value = stored.routes.associateBy { key(it.method, it.exit) }
            _tcp.value = stored.tcp.associateBy { "${it.host}:${it.port}" }
        }
    }

    @Serializable
    private data class Stored(
        val routes: List<Entry> = emptyList(),
        val tcp: List<TcpEntry> = emptyList(),
    )

    private fun persist() {
        // v1.1.2 privacy: zero-trace mode keeps the caches for this session
        // but writes nothing to the disk.
        if (PrivacySweep.zeroTrace()) return
        runCatching {
            val dir = filesDir ?: return
            val stored = Stored(
                routes = _routes.value.values.toList(),
                tcp = _tcp.value.values.toList(),
            )
            File(dir, FILE).writeText(json.encodeToString(Stored.serializer(), stored))
        }
    }

    /** v1.1.2 privacy (PrivacySweep): drop the in-memory gateway caches. */
    fun clearMemory() {
        _routes.value = emptyMap()
        _tcp.value = emptyMap()
    }

    /** Called when the advisor's protocol sweep finishes. */
    fun saveComboResults(results: List<NetworkAdvisor.ComboResult>) {
        if (results.isEmpty()) return
        val now = System.currentTimeMillis()
        val map = _routes.value.toMutableMap()
        results.forEach { r ->
            if (r.status == NetworkAdvisor.ProbeStatus.OK || r.status == NetworkAdvisor.ProbeStatus.FAIL) {
                // Several combos share one method key; merge instead of
                // letting the last combo erase a working sibling.
                val k = key(r.combo.method.name, "")
                map[k] = ProvenRoutes.mergeCombo(
                    map[k],
                    Entry(
                        method = r.combo.method.name,
                        exit = "",
                        ok = r.status == NetworkAdvisor.ProbeStatus.OK,
                        ms = r.handshakeMs,
                        exitCountry = r.exitCountry,
                        at = now,
                    ),
                )
            }
        }
        _routes.value = map
        persist()
    }

    /** Called when the advisor's exit-location ladder finishes. */
    fun saveLocationResults(results: List<NetworkAdvisor.LocationResult>) {
        if (results.isEmpty()) return
        val now = System.currentTimeMillis()
        val map = _routes.value.toMutableMap()
        results.forEach { r ->
            if (r.status == NetworkAdvisor.ProbeStatus.OK || r.status == NetworkAdvisor.ProbeStatus.FAIL) {
                val exit = r.probe.nat64.ifBlank { r.probe.handshakeVia.ifBlank { r.probe.region } }
                map[key(r.probe.method.name, exit)] = Entry(
                    method = r.probe.method.name,
                    exit = exit.uppercase(),
                    ok = r.status == NetworkAdvisor.ProbeStatus.OK,
                    ms = if (r.steadyMs > 0) r.steadyMs else r.connectMs,
                    exitCountry = r.exitCountry,
                    at = now,
                )
            }
        }
        _routes.value = map
        persist()
    }

    /** The measured verdict for a method+exit route, null when untested. */
    fun route(method: Method, exit: String): Entry? = _routes.value[key(method.name, exit)]

    /**
     * The best PROVEN route for the suggestion: fresh, really carried
     * traffic, and - when an exit was pinned - really landed there.
     * Stale or wrong-country verdicts stay stored but are never
     * suggested as if they were measured on this network just now.
     */
    fun bestWorking(nowMs: Long = System.currentTimeMillis()): Entry? =
        ProvenRoutes.bestProven(_routes.value, nowMs)

    /**
     * A quick, honest reachability answer for an Xray server: a TCP dial to
     * host:port with a 3.5s cap. It cannot vouch for the handshake inside,
     * but a server that refuses TCP will never carry traffic, so "no
     * connection" is a real verdict. Memoised for [TCP_TTL_MS].
     */
    suspend fun probeTcp(host: String, port: Int): TcpEntry = withContext(Dispatchers.IO) {
        val k = "$host:$port"
        _tcp.value[k]?.let { cached ->
            if (System.currentTimeMillis() - cached.at < TCP_TTL_MS) return@withContext cached
        }
        val t0 = System.currentTimeMillis()
        val ok = runCatching {
            Socket().use { s ->
                s.connect(InetSocketAddress(host, port), 3_500)
                true
            }
        }.getOrDefault(false)
        val entry = TcpEntry(
            host = host,
            port = port,
            ok = ok,
            ms = if (ok) System.currentTimeMillis() - t0 else -1,
            at = System.currentTimeMillis(),
        )
        _tcp.value = _tcp.value + (k to entry)
        persist()
        entry
    }
}
