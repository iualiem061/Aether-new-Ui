package com.aethergui.app.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * v1.0.21, Feature D: the session's latency ring buffer.
 *
 * Every REAL round trip the health monitor pushes through the tunnel lands
 * here (the same measurement the home card shows - never a synthetic ping).
 * The buffer holds the last [MAX] samples of the session; the previous
 * session's page stays readable until the next connect erases it, so a
 * dropped session can still be studied in the Details sheet.
 */
object LatencyHistory {

    /** 60 real samples - the health monitor's cadence makes this ~30 min. */
    const val MAX = 60

    private val _samples = MutableStateFlow<List<Long>>(emptyList())
    val samples: StateFlow<List<Long>> = _samples.asStateFlow()

    /** New session: the page turns. */
    fun onSessionStart() {
        _samples.value = emptyList()
    }

    /** One honest measurement; non-positive stamps are ignored. */
    fun record(ms: Long) {
        if (ms <= 0) return
        _samples.update { current ->
            (current + ms).let { if (it.size > MAX) it.takeLast(MAX) else it }
        }
    }

    fun current(): Long? = _samples.value.lastOrNull()

    fun min(): Long? = _samples.value.minOrNull()

    /** Enough data for a line, or an empty-state in the sheet? */
    fun drawable(): Boolean = _samples.value.size >= 2
}
