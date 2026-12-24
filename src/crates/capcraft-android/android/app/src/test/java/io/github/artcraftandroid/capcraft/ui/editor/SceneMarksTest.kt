package io.github.artcraftandroid.capcraft.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Test

class SceneMarksTest {
    private fun mark(kind: MarkKind, from: Long, to: Long) = SceneMark(kind, "c", from, to, "")

    @Test
    fun `no two kinds share a colour`() {
        assertEquals(MarkKind.entries.size, MarkKind.entries.map { it.color }.toSet().size)
    }

    @Test
    fun `marks that lie over each other go on lines of their own, the others share one`() {
        val lines = markLines(
            listOf(mark(MarkKind.ANIMATION, 0, 5), mark(MarkKind.EFFECT, 0, 10), mark(MarkKind.EFFECT, 10, 20), mark(MarkKind.FILTER, 0, 10), mark(MarkKind.TRANSITION, 12, 14)),
        ).associate { (line, m) -> (m.kind to m.startUs) to line }
        assertEquals(0, lines[MarkKind.EFFECT to 0L])
        assertEquals("meeting is not overlapping", 0, lines[MarkKind.EFFECT to 10L])
        assertEquals(1, lines[MarkKind.FILTER to 0L])
        assertEquals("free once the filter is over", 1, lines[MarkKind.TRANSITION to 12L])
        assertEquals(2, lines[MarkKind.ANIMATION to 0L])
    }

    @Test
    fun `a crop or a mask is no look`() {
        assertEquals(emptyList<Look>(), wornLooks(listOf("concat.crop", "concat.adjust"), mapOf("a" to "A"), mapOf("b" to "B")))
    }
}
