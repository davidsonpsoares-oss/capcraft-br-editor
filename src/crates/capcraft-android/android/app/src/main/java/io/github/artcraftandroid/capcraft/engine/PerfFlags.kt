package io.github.artcraftandroid.capcraft.engine

import io.github.artcraftandroid.capcraft.core.setPerfFlags

internal object PerfFlags {
    const val EARLY_OPEN = 1
    const val SEAT_RECOVER = 2
    const val PREP_TIMELINE = 4
    const val THUMB_RETRY = 8
    const val PERF_LOG = 16
    const val HDR_DIRECT = 1024
    const val HDR_CHIP = 2048
    const val PROXY_CHIP = 4096
    const val HDR_GPU = 8192
    const val HDR_AHEAD = 16384
    const val PLAY_WARM = 32768
    const val PLAY_LEAN = 65536
    const val OPEN_ONCE = 131072
    const val DEFAULT = EARLY_OPEN or SEAT_RECOVER or PREP_TIMELINE or THUMB_RETRY or HDR_DIRECT or HDR_CHIP or PROXY_CHIP or HDR_GPU or HDR_AHEAD or
        PLAY_WARM or PLAY_LEAN or OPEN_ONCE

    @Volatile private var mask = 0

    fun install(value: Int = DEFAULT) {
        setPerfFlags(value.toUInt())
        mask = value
    }

    fun isEnabled(bit: Int): Boolean = mask and bit != 0
}
