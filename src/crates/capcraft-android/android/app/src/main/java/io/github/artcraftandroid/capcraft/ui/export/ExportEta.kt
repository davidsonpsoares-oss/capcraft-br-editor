package io.github.artcraftandroid.capcraft.ui.export

import kotlin.math.roundToLong

/**
 * Time left in an export, from its progress reports alone.
 *
 * The engine reports a fraction of the work done; this keeps the last half
 * minute of those reports and turns their slope into "seconds left". A
 * window rather than the whole run, so a stretch slowed by heat drags the
 * estimate down instead of leaving a stale average, and a slow exponential
 * smoother, so the number does not jump between reports.
 */
internal class ExportEta(
    private val windowMs: Long = 30_000,
    private val minSpanMs: Long = 8_000,
    private val stallMs: Long = 20_000,
) {
    private class Sample(val at: Long, val fraction: Float)

    private val samples = ArrayDeque<Sample>()
    private var smoothed = Float.NaN

    fun reset() {
        samples.clear()
        smoothed = Float.NaN
    }

    /** Adds a report; a fraction that goes backwards means a new try. */
    fun report(fraction: Float, nowMs: Long) {
        val f = fraction.coerceIn(0f, 1f)
        if (samples.isNotEmpty() && f + 0.0001f < samples.last().fraction) reset()
        samples.addLast(Sample(nowMs, f))
        while (samples.size > 2 && nowMs - samples.first().at > windowMs) samples.removeFirst()
    }

    /** Seconds left at [nowMs], or null while the reports do not say yet. */
    fun secondsLeft(nowMs: Long): Long? {
        if (samples.isEmpty()) return null
        val last = samples.last().fraction
        if (last >= 0.999f) return 0
        // reports that stopped: say nothing rather than an ever-growing guess
        if (nowMs - samples.last().at > stallMs) return null
        val span = (nowMs - samples.first().at) / 1000f
        val gained = last - samples.first().fraction
        if (span * 1000f < minSpanMs || gained <= 0.0001f) return null
        val raw = (1f - last) / (gained / span)
        if (!raw.isFinite() || raw < 0f) return null
        smoothed = if (smoothed.isNaN()) raw else smoothed * 0.65f + raw * 0.35f
        return smoothed.roundToLong().coerceIn(0L, 2L * 60 * 60)
    }
}
