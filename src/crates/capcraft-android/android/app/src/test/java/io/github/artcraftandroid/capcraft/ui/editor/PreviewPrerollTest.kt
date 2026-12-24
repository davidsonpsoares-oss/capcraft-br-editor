package io.github.artcraftandroid.capcraft.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The wait for the first picture before the sound starts, on a fake clock. */
class PreviewPrerollTest {
    @org.junit.Test fun cancellationDuringDispatchCannotRestart() {
        val gate = PreviewPreroll()
        repeat(20) {
            val gen = gate.begin(0L)
            check(!gate.released(gen, 399L))
            check(gate.released(gen, 400L))
            gate.cancel()
            check(!gate.released(gen, 401L))
        }
    }


    @Test
    fun `releases at the picture or at four hundred milliseconds`() {
        for ((pictureAt, expected) in listOf(0L to 0L, 149L to 149L, 399L to 399L, 400L to 400L, 401L to 400L)) {
            val preroll = PreviewPreroll()
            val gen = preroll.begin(1_000)
            preroll.pictured(gen, 1_000 + pictureAt)
            assertFalse("pictureAt=$pictureAt", preroll.released(gen, 1_000 + expected - 1))
            assertTrue("pictureAt=$pictureAt", preroll.released(gen, 1_000 + expected))
            assertEquals(0L, preroll.remainingMs(gen, 1_000 + expected))
        }
    }

    @Test
    fun `a second tap drops the first wait`() {
        val preroll = PreviewPreroll()
        val first = preroll.begin(0)
        val second = preroll.begin(10)
        assertFalse(preroll.released(first, 500))
        assertTrue(preroll.released(second, 410))
    }

    @Test
    fun `a seek at three hundred ninety-nine milliseconds drops the wait`() {
        val preroll = PreviewPreroll()
        val gen = preroll.begin(0)
        preroll.cancel()
        assertFalse(preroll.released(gen, 399))
        assertEquals(0L, preroll.remainingMs(gen, 399))
    }

    @Test
    fun `a failed start drops the wait`() {
        val preroll = PreviewPreroll()
        val gen = preroll.begin(0)
        assertTrue(preroll.released(gen, 400))
        preroll.cancel()
        assertFalse(preroll.released(gen, 401))
    }
}
