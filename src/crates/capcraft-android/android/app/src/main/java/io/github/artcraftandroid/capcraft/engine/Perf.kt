package io.github.artcraftandroid.capcraft.engine

import io.github.artcraftandroid.capcraft.core.debugPerfEnabled

/**
 * Per-second p50/p95/max summaries under the CCBR_PERF tag, for the frames the
 * Kotlin side makes and copies: on only while the engine's performance log is on
 * (`adb shell setprop debug.capcraft.perf 1`), like the Rust lines.
 */
object Perf {
    private val on: Boolean by lazy { debugPerfEnabled() }
    private val lock = Any()
    private val windows = HashMap<String, Window>()

    /** Samples kept per window; past it p50/p95 are approximate and [Window.over] says it. */
    private const val KEPT = 512
    private const val WINDOW_NS = 1_000_000_000L

    private class Window {
        val samples = LongArray(KEPT)
        var len = 0
        var count = 0
        var over = 0
        var max = 0L
        var started = System.nanoTime()

        fun add(us: Long) {
            count++
            if (us > max) max = us
            if (len < samples.size) samples[len++] = us else over++
        }

        fun reset() {
            len = 0
            count = 0
            over = 0
            max = 0
            started = System.nanoTime()
        }
    }

    /** The p-th percentile (nearest rank) of a sorted array. */
    private fun percentile(sorted: LongArray, p: Int): Long {
        if (sorted.isEmpty()) return 0
        val rank = ((p * sorted.size + 99) / 100).coerceAtLeast(1) - 1
        return sorted[rank.coerceAtMost(sorted.size - 1)]
    }

    /** Adds one sample; writes the second's line under CCBR_PERF when the window closes. */
    fun sample(label: String, tookNs: Long, extra: () -> String) {
        if (!on) return
        var samples: LongArray? = null
        var count = 0
        var max = 0L
        var over = 0
        synchronized(lock) {
            val window = windows.getOrPut(label) { Window() }
            window.add(tookNs / 1_000)
            if (System.nanoTime() - window.started >= WINDOW_NS) {
                samples = window.samples.copyOf(window.len)
                count = window.count
                max = window.max
                over = window.over
                window.reset()
            }
        }
        // Sorting and formatting outside the lock: the other lanes only wait
        // for the counter update.
        val kept = samples ?: return
        kept.sort()
        android.util.Log.i(
            "CCBR_PERF",
            "$label n=$count p50_us=${percentile(kept, 50)} p95_us=${percentile(kept, 95)} " +
                "max_us=$max over=$over ${extra()}",
        )
    }
}
