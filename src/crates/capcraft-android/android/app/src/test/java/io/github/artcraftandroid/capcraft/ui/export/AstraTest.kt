package io.github.artcraftandroid.capcraft.ui.export

import org.junit.Assert.assertEquals
import org.junit.Test

class AstraTest {
    @Test fun constrainedDevicesDoNotQueueFrames() {
        val mask = Astra.PIPELINE or Astra.READBACK or Astra.TRIPLE
        assertEquals(0, Astra.select(4096, 3000, false, 8, 8, 2073600) and mask)
        assertEquals(0, Astra.select(8100, 900, false, 8, 8, 2073600) and mask)
        assertEquals(0, Astra.select(8100, 3100, true, 8, 8, 2073600) and mask)
        assertEquals(mask, Astra.select(8100, 3100, false, 8, 8, 2073600) and mask)
    }

    /** The eight bits are distinct single bits, matching the engine's, and fill one byte. */
    @Test fun theEightBitsAreOneByteOfDistinctFlags() {
        val bits = listOf(Astra.RELEASE, Astra.MEMORY, Astra.P010, Astra.READBACK,
            Astra.NV12, Astra.PIPELINE, Astra.ADAPTIVE, Astra.TRIPLE)
        assertEquals((0 until 8).map { 1 shl it }, bits)
        val union: Int = bits.fold(0) { all, bit -> all or bit }
        assertEquals(255, union)
        assertEquals(0, Astra.DEFAULT and Astra.TRIPLE)
    }

    /** Off is zero, for a video, a GIF and any device, so the classic route runs as before. */
    @Test fun offIsZeroWhateverTheDevice() {
        for (gif in listOf(false, true)) {
            assertEquals(0, Astra.maskFor(fast = false, gif = gif) { 255 })
            assertEquals(0, Astra.maskFor(fast = false, gif = gif) { error("not asked") })
        }
    }

    @Test fun weakAndStrongProfiles() {
        val weak = Astra.select(4096, 3000, false, 8, 8, 2073600)
        assertEquals(Astra.RELEASE or Astra.MEMORY or Astra.P010 or Astra.ADAPTIVE, weak)
        val strong = Astra.select(8100, 3100, false, 8, 8, 2073600)
        assertEquals(Astra.DEFAULT or Astra.TRIPLE, strong)
        assertEquals(strong, Astra.maskFor(fast = true, gif = false) { strong })
        // 4K is queued on a strong phone with room, never three deep, and nowhere else
        assertEquals(Astra.DEFAULT, Astra.select(8100, 3100, false, 8, 8, 3840L * 2160L))
        assertEquals(weak, Astra.select(8100, 2000, false, 8, 8, 3840L * 2160L))
        assertEquals(weak, Astra.select(6000, 3100, false, 8, 8, 3840L * 2160L))
        assertEquals(weak, Astra.select(8100, 3100, false, 8, 8, 7680L * 4320L))
    }

    @Test fun aGifOnlyReleasesTheEditor() {
        assertEquals(Astra.RELEASE, Astra.maskFor(fast = true, gif = true) { 255 })
    }

    /** A device that cannot be read falls back to the safest bits, never to everything. */
    @Test fun aRefusedOrUnknownDeviceGetsTheSafeBits() {
        val fallback = Astra.maskFor(fast = true, gif = false) { error("no capabilities") }
        assertEquals(Astra.RELEASE or Astra.MEMORY, fallback)
        val queued = Astra.PIPELINE or Astra.READBACK or Astra.TRIPLE
        assertEquals(0, fallback and queued)
        assertEquals(0, Astra.select(8100, 3100, false, 1, 8, 2073600) and queued)
    }
}
