package io.github.artcraftandroid.capcraft.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The preview's deadline decisions, on the JVM, with a fixed 30 fps frame. */
class PreviewDeadlineTest {
    @org.junit.Test fun predictsSlowFrames() {
        for (cost in listOf(10L,30L,50L,100L,250L,600L)) {
            val d = PreviewDeadline()
            repeat(60) { d.observed(cost * 1000) }
            check(kotlin.math.abs(d.nextTargetUs(5000) - 5000 - cost * 1000) <= 1)
        }
    }


    @Test
    fun `the eight cases decide as the card's table says`() {
        val deadline = PreviewDeadline(33_333L)
        assertEquals(PreviewDeadline.Decision.Jump, deadline.decide(-500_001L))
        assertEquals(PreviewDeadline.Decision.Drop, deadline.decide(-30_001L))
        assertEquals(PreviewDeadline.Decision.Show, deadline.decide(-30_000L))
        assertEquals(PreviewDeadline.Decision.Show, deadline.decide(0L))
        assertEquals(PreviewDeadline.Decision.Wait, deadline.decide(50_000L))
        // Another session or a revision drops whatever the time says.
        assertEquals(PreviewDeadline.Decision.Drop, deadline.decide(0L, stale = true))
        assertEquals(PreviewDeadline.Decision.Drop, deadline.decide(50_000L, stale = true))
        // A failed frame recovers forward: the target is ahead of now, at the cost seen.
        deadline.observed(100_000L)
        assertTrue(deadline.nextTargetUs(1_000_000L) > 1_000_000L)
    }

    @Test
    fun `the cost average weighs the newest sample at two tenths`() {
        val deadline = PreviewDeadline(10_000L)
        deadline.observed(60_000L)
        assertEquals(20_000L, deadline.costMicros())
        deadline.observed(20_000L)
        assertEquals(20_000L, deadline.costMicros())
    }
}
