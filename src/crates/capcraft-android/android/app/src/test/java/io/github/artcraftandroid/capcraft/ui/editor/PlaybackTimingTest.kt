package io.github.artcraftandroid.capcraft.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The playback timing window, on the JVM, on a fake clock. */
class PlaybackTimingTest {

    @Test
    fun `p95 takes the ceiling post of the absolute errors`() {
        val timing = PlaybackTiming()
        timing.start(generation = 7, playStep = 1, proxy = "indisponivel", nowUs = 0)
        // 20 known A/V errors with opposite signs: the even ones negative, the odd ones positive.
        for (i in 1..20) {
            val signed = if (i % 2 == 0) i * 1_000L else -i * 1_000L
            timing.request(requestedUs = 250_000L * i, nominalPtsUs = 0L, queue = i)
            timing.shown(nowUs = i * 33_000L, clockAfterUs = 0L, clockVsyncUs = signed, skipped = 0L, dropped = 0L)
        }
        timing.made(frame = 10, nanos = 3_000_000)
        timing.made(frame = 11, nanos = 1_000_000)

        val window = timing.window(nowUs = 2_000_000)!!
        assertEquals(7L, window.generation)
        assertEquals(20L, window.shown)
        assertEquals(20, window.maxQueue)
        // |±i| sorted is 1.000..20.000 µs: p50 is the 10th and p95 the 19th, ceil(0.95 × 20).
        assertEquals(10.0, window.avAbsP50Ms, 1e-9)
        assertEquals(19.0, window.avAbsP95Ms, 1e-9)
        assertEquals(1.0, window.makeMsP50, 1e-9)
        assertEquals(33.0, window.prerollMs, 1e-9)
        assertTrue("fps=${window.fps}", window.fps > 0.0)
    }

    @Test
    fun `a window with no shown frame has no line`() {
        val timing = PlaybackTiming()
        timing.start(generation = 1, playStep = 0, proxy = "indisponivel", nowUs = 0)
        timing.request(requestedUs = 1_000, nominalPtsUs = 0, queue = 1)
        assertNull(timing.window(nowUs = 3_000_000))
    }

    @Test
    fun `a revision change drops the window`() {
        val timing = PlaybackTiming()
        timing.start(generation = 1, playStep = 0, proxy = "indisponivel", nowUs = 0)
        timing.request(requestedUs = 1_000, nominalPtsUs = 0, queue = 1)
        timing.shown(nowUs = 10_000, clockAfterUs = 0, clockVsyncUs = 5_000, skipped = 0, dropped = 0)
        timing.cancel()
        assertNull(timing.window(nowUs = 3_000_000, force = true))

        timing.start(generation = 2, playStep = 0, proxy = "indisponivel", nowUs = 0)
        timing.request(requestedUs = 2_000, nominalPtsUs = 0, queue = 1)
        timing.shown(nowUs = 10_000, clockAfterUs = 0, clockVsyncUs = 5_000, skipped = 0, dropped = 0)
        assertEquals(2L, timing.window(nowUs = 3_000_000)!!.generation)
    }
}
