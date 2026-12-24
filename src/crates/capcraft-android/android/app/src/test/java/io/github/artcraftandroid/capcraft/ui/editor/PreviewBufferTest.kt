package io.github.artcraftandroid.capcraft.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A lane's buffer ownership, on the JVM, without Android's Bitmap. */
class PreviewBufferTest {
    @org.junit.Test fun repeatedFailureAndRecovery() {
        val slots = PreviewBuffers<Int>(2)
        val held = slots.take()!!
        slots.put(held, 1)
        slots.shown(held)
        repeat(1000) {
            val next = slots.take()!!
            check(next != held)
            if (it % 2 == 0) slots.put(next, it)
            slots.release(next)
            assertEquals(1, slots.busy())
            assertEquals(1, slots.item(held))
        }
        slots.release(held)
        assertEquals(0, slots.busy())
    }


    @Test
    fun `a shown slot is not handed out until it is replaced`() {
        val buffers = PreviewBuffers<String>(2)
        val first = buffers.take()!!
        buffers.put(first, "a")
        buffers.shown(first)
        val second = buffers.take()!!
        buffers.put(second, "b")
        buffers.shown(second)
        assertNull("both slots are on screen or ready", buffers.take())
        buffers.release(first)
        assertEquals(first, buffers.take())
    }

    @Test
    fun `closing during a copy gives the slot back`() {
        val buffers = PreviewBuffers<String>(1)
        val at = buffers.take()!!
        // The copy is abandoned: the cancelled write passes null in its finally.
        buffers.put(at, null)
        assertEquals(0, buffers.busy())
        assertEquals(at, buffers.take())
    }

    @Test
    fun `two lanes answer in either order without sharing a slot`() {
        val a = PreviewBuffers<String>(2)
        val b = PreviewBuffers<String>(2)
        val fromA = a.take()!!
        val fromB = b.take()!!
        // B answers first; A's slot is still its own.
        b.put(fromB, "b")
        a.put(fromA, "a")
        assertEquals("a", a.item(fromA))
        assertEquals("b", b.item(fromB))
    }
}
