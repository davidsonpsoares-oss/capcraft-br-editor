package io.github.artcraftandroid.capcraft.ui.editor

import org.junit.Assert.*
import org.junit.Test

class EditPositionTest {
    @Test fun boundsAndLongerSound() {
        assertEquals(0L, clampPlayhead(-1, 10))
        assertEquals(0L, clampPlayhead(45, 0))
        assertEquals(9L, clampPlayhead(10, 10))
        assertEquals(9L, clampPlayhead(22, 10))
        assertEquals(11_000_000L, editFramePosition(11_000_000, 15_000_000, 30, 1))
    }

    @Test fun lastVisibleFrameAfterTrimUndoRedo() {
        for (fps in listOf(24L, 30L, 60L)) {
            val trim = editFramePosition(12_000_000, 8_000_000, fps, 1)
            assertEquals(8 * fps - 1, Math.round(trim * fps / 1_000_000.0))
            assertEquals(trim, editFramePosition(trim, 12_000_000, fps, 1))
            assertEquals(trim, editFramePosition(8_000_000, 8_000_000, fps, 1))
        }
    }

    @Test fun hundredCutsAndLateSeeks() {
        for (n in 1..100) {
            val revision = n.toULong() + 2uL
            val end = 12_000_000L - n * 40_000L
            assertTrue(editFramePosition(12_000_000, end, 30, 1) in 0L until end)
            assertTrue(acceptEditRevision(revision, revision))
            assertFalse(acceptEditRevision(revision, revision - 1uL))
            assertFalse(acceptEditRevision(revision, revision - 2uL))
        }
    }
}