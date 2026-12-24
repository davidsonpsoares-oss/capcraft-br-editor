package io.github.artcraftandroid.capcraft.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The playing preview's size steps, on the JVM. */
class PreviewScaleTest {
    @org.junit.Test fun completeLossRecoversAfterFiveGoodWindows() {
        val scale = PreviewScale(1080)
        check(scale.window(60,60) == 1)
        repeat(4) { check(scale.window(0,60) == null) }
        check(scale.window(0,60) == 0)
    }


    @Test
    fun `a quarter is kept and more steps down`() {
        val scale = PreviewScale(1080)
        assertEquals(4, scale.levels)
        assertNull(scale.window(lost = 25, total = 100))
        assertEquals(1, scale.window(lost = 26, total = 100))
        assertEquals(2, scale.window(lost = 100, total = 100))
    }

    @Test
    fun `the floor is 360 and the ceiling is the source`() {
        val scale = PreviewScale(1080)
        repeat(10) { scale.window(lost = 100, total = 100) }
        assertEquals(360, scale.side(scale.level))
        repeat(50) { scale.window(lost = 0, total = 100) }
        assertEquals(1080, scale.side(scale.level))
    }

    @Test
    fun `a rise needs five steady windows, ten seconds`() {
        val scale = PreviewScale(1080)
        scale.window(lost = 100, total = 100)
        val level = scale.level
        repeat(4) { assertNull(scale.window(lost = 0, total = 100)) } // 8 s
        assertEquals(level, scale.level)
        assertEquals(level - 1, scale.window(lost = 0, total = 100)) // 10 s
    }

    @Test
    fun `a small source never upscales`() {
        val scale = PreviewScale(480)
        assertEquals(2, scale.levels)
        assertEquals(480, scale.side(0))
        scale.window(lost = 100, total = 100)
        assertEquals(360, scale.side(scale.level))
    }
}
