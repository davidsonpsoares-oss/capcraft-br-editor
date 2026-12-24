package io.github.artcraftandroid.capcraft.ui.export

import android.content.Context
import io.github.artcraftandroid.capcraft.core.resolveExportFlags
import io.github.artcraftandroid.capcraft.engine.DeviceCapabilities

internal object Astra {
    const val RELEASE = 1
    const val MEMORY = 2
    const val P010 = 4
    const val READBACK = 8
    const val NV12 = 16
    const val PIPELINE = 32
    const val ADAPTIVE = 64
    const val TRIPLE = 128
    const val DEFAULT = RELEASE or MEMORY or P010 or READBACK or NV12 or PIPELINE or ADAPTIVE

    fun select(ram: Long, free: Long, low: Boolean, seats: Int, cores: Int, pixels: Long): Int {
        val safe = DEFAULT and (RELEASE or MEMORY or P010 or ADAPTIVE)
        if (low || ram <= 4096 || free < 1024 || seats < 2 || cores < 4) return safe
        if (pixels > 4_194_304L) {
            // A 4K picture is four times the memory of a 1080p one: only a strong phone with room
            // to spare queues it, two frames deep and never three.
            val roomy = ram >= 7000 && free >= 2500 && seats >= 4 && cores >= 6 && pixels <= 8_900_000L
            return if (roomy) DEFAULT else safe
        }
        val full = ram >= 7000 && free >= 2500 && seats >= 4 && cores >= 6 && pixels <= 2_100_000L
        return when {
            full -> DEFAULT or TRIPLE
            ram < 6000 || free < 1600 -> DEFAULT and PIPELINE.inv()
            else -> DEFAULT
        }
    }

    /**
     * The mask an export asks for: 0 with the fast mode off, whatever the device; a GIF only releases the
     * editor's work; a video takes what [select] allows this device, or the safest bits when it cannot
     * be told. The engine may only take bits away from it (a QA build's property), never add one.
     */
    fun maskFor(fast: Boolean, gif: Boolean, selected: () -> Int): Int = when {
        !fast -> 0
        gif -> DEFAULT and RELEASE
        else -> runCatching(selected).getOrDefault(DEFAULT and (RELEASE or MEMORY))
    }

    /** The mask for this export, resolved by the engine as its job will be: RELEASE agrees on both sides. */
    fun profile(ctx: Context, fast: Boolean, gif: Boolean, pixels: Long): Int {
        val asked = maskFor(fast, gif) {
            val d = DeviceCapabilities.probe(ctx)
            select(d.totalMemMb, d.availMemMb, d.lowRam || d.lowMemory,
                d.instances, Runtime.getRuntime().availableProcessors(), pixels)
        }
        return if (asked == 0) 0 else runCatching { resolveExportFlags(asked.toUInt()).toInt() }.getOrDefault(asked)
    }
}
