package com.aethergui.app.core

import kotlin.math.roundToLong

/**
 * The one honest way this app turns probe attempts into a delay number.
 *
 * Rules, shared by the batch config tester, the tunnel latency readout
 * and the speed-test ping so the three numbers mean the same thing:
 *
 *  - ONE warm-up attempt runs first and is EXCLUDED. It absorbs what is
 *    not delay: DNS cache fill at the exit, TLS session setup, radio
 *    wake-up, a cold SOCKS listener. Timing it would punish whichever
 *    config happened to be measured first.
 *  - Then [SAMPLES] measured attempts; the reported number is their
 *    MEDIAN, never the minimum. Min-of-N flatters jittery lines and is
 *    exactly how a config showed "40 ms" and then loaded nothing; the
 *    median is the delay the user will typically feel.
 *  - Only attempts that actually ANSWERED contribute. No answer at all
 *    is `null` (unreachable / not measured) - never 0, never a guess.
 *    A slow answer is still an answer and keeps its real number.
 *  - The result is ROUNDED to whole milliseconds (not truncated, which
 *    systematically understated every sub-ms remainder) and floored at
 *    1 ms: a real round trip is never "0 ms".
 *
 * Callers own WHAT one attempt is and must keep setup that is not delay
 * (above all DNS resolution) outside the timed section; this object
 * owns the sampling shape and the arithmetic.
 */
object DelayMeasure {

    /** Warm-up attempts before measuring; always excluded. */
    const val WARMUP = 1

    /** Measured attempts whose median is reported. */
    const val SAMPLES = 3

    /**
     * Median of [samplesMs] in whole ms: rounded, minimum 1.
     * Null when there is no usable sample. Negative samples are not
     * durations and are discarded rather than averaged in.
     */
    fun medianMs(samplesMs: List<Double>): Long? {
        val usable = samplesMs.filter { it >= 0.0 && !it.isNaN() && !it.isInfinite() }
        if (usable.isEmpty()) return null
        val sorted = usable.sorted()
        val mid = sorted.size / 2
        val median = if (sorted.size % 2 == 1) {
            sorted[mid]
        } else {
            (sorted[mid - 1] + sorted[mid]) / 2.0
        }
        return median.roundToLong().coerceAtLeast(1L)
    }

    /** [medianMs] for samples timed in nanoseconds. */
    fun medianMsFromNanos(samplesNs: List<Long>): Long? =
        medianMs(samplesNs.filter { it >= 0L }.map { it / 1_000_000.0 })

    /**
     * Runs [probe] [warmup] + [samples] times and returns the median
     * delay of the measured attempts that answered, in whole ms
     * (rounded, min 1), or null when none of them answered.
     *
     * [probe] returns the attempt's own duration in nanoseconds when it
     * answered - the caller times only the delay-bearing section, so
     * DNS/setup stays outside - or null when it did not answer. The
     * warm-up result never contributes, even when it is the only
     * success: one lucky warm-up followed by three silences is an
     * unreachable endpoint, not a fast one.
     */
    fun sampleMedianMs(
        warmup: Int = WARMUP,
        samples: Int = SAMPLES,
        probe: () -> Long?,
    ): Long? {
        repeat(warmup.coerceAtLeast(0)) { attempt(probe) }
        val measured = mutableListOf<Long>()
        repeat(samples.coerceAtLeast(0)) {
            attempt(probe)?.let { measured += it }
        }
        // Loss matters: 1-of-3 answering is not a clean median and
        // must not outrank a reliable 3-of-3. Require a majority.
        if (measured.size * 2 <= samples.coerceAtLeast(0)) return null
        return medianMsFromNanos(measured)
    }

    /** One attempt; a throwing probe is a no-answer, except cancellation
     *  which must always propagate so a cancelled run stops dialling. */
    private fun attempt(probe: () -> Long?): Long? = try {
        probe()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Throwable) {
        null
    }
}
