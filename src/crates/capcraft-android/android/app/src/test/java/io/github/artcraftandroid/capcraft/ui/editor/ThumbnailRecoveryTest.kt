package io.github.artcraftandroid.capcraft.ui.editor

import io.github.artcraftandroid.capcraft.core.MobileException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Test

/**
 * Recovery of the failure T30 proved - a failing strip asked for again on every redraw without end - and
 * the export round trip: at most two attempts a key and generation,
 * the pending mark freed only by its owner, and nothing of an old generation kept over a new one.
 */
class ThumbnailRecoveryTest {
    private val trace = ThumbTrace(enabled = true) {}
    private fun key(n: Int) = "s|/clip-$n.mp4|0|4000000|16|40"
    private val shape = "span=0-4000000us tiles=16 h=40"

    private fun fail(ledger: ThumbLedger, key: String): Boolean {
        val ticket = ledger.admit(key, shape) ?: return false
        ledger.run<IntArray>(key, shape, ticket, { throw IllegalStateException() }) { fail("kept") }
        return true
    }

    @Test fun twoFailuresThenNoMoreUntilANewGeneration() {
        val ledger = ThumbLedger(trace)
        val k = key(0)
        assertTrue(fail(ledger, k))
        assertTrue(fail(ledger, k))
        // a third redraw asks nothing: the tile stays empty, with no loop
        assertNull(ledger.admit(k, shape))
        assertEquals(ThumbOutcome.GAVE_UP, trace.outcomeOf(k))
        repeat(50) { assertNull(ledger.admit(k, shape)) }
        // a new generation (an export, a project closed) gives two attempts again
        ledger.renew()
        val ticket = ledger.admit(k, shape)!!
        var kept = false
        assertTrue(ledger.run(k, shape, ticket, { IntArray(1) }) { kept = true })
        assertTrue(kept)
    }

    @Test fun transientFailuresLeaveAttemptsAvailableWhenEnabled() {
        for (enabled in listOf(false, true)) {
            var retries = 0
            val ledger = ThumbLedger(trace, retryEnabled = { enabled }, onTransient = { retries++ })
            val k = key(42)
            for (error in listOf(MobileException.Failed("Decoder BUSY"), CancellationException())) {
                val ticket = ledger.admit(k, shape)!!
                assertEquals(!enabled, ledger.run<Int>(k, shape, ticket, { throw error }) { fail("kept") })
            }
            assertEquals(if (enabled) 2 else 0, retries)
            if (enabled) {
                assertTrue(fail(ledger, k))
                assertTrue(fail(ledger, k))
            }
            assertNull(ledger.admit(k, shape))
            ledger.renew()
            assertNotNull(ledger.admit(k, shape))
        }
    }

    @Test fun aStripThatWorksIsNeverCountedOut() {
        val ledger = ThumbLedger(trace)
        val k = key(1)
        // evicted and asked again many times: each success clears the count
        repeat(10) {
            val ticket = ledger.admit(k, shape)!!
            ledger.run(k, shape, ticket, { IntArray(1) }) {}
        }
        assertTrue(fail(ledger, k))
        val ticket = ledger.admit(k, shape)!!
        assertTrue(ledger.run(k, shape, ticket, { IntArray(1) }) {})
        assertEquals(ThumbOutcome.DONE, trace.outcomeOf(k))
    }

    @Test fun anInterruptedExportLetsTheNextRedrawAskAgain() {
        val ledger = ThumbLedger(trace)
        val queued = key(2)
        val ticket = ledger.admit(queued, shape)!!
        ledger.suspend()
        assertNull(ledger.admit(key(3), shape)) // asked while exporting
        ledger.resume()
        // the export screen bumps the version after resuming: that redraw admits both again,
        // even while the stale job still holds its old mark
        assertNotNull(ledger.admit(queued, shape))
        assertNotNull(ledger.admit(key(3), shape))
        assertFalse(ledger.run(queued, shape, ticket, { IntArray(1) }) { fail("stale") })
        assertNull("the new request still owns the key", ledger.admit(queued, shape))
    }

    @Test fun onlyTheOwnerFreesThePendingMark() {
        val ledger = ThumbLedger(trace)
        val k = key(4)
        val old = ledger.admit(k, shape)!!
        ledger.renew() // the session changed while the old strip was being made
        val fresh = ledger.admit(k, shape)!!
        assertNotEquals(old, fresh)
        // the old job runs late: dropped, and it must not free the new owner's mark
        assertFalse(ledger.run(k, shape, old, { IntArray(1) }) { fail("old result kept") })
        assertNull("still owned by the new request", ledger.admit(k, shape))
        assertEquals(ThumbOutcome.DUPLICATE, trace.outcomeOf(k))
        var kept: IntArray? = null
        assertTrue(ledger.run(k, shape, fresh, { IntArray(2) }) { kept = it })
        assertEquals(2, kept!!.size)
    }

    @Test fun aLateAnswerNeverReplacesANewerOne() {
        val ledger = ThumbLedger(trace)
        val cache = HashMap<String, Int>()
        val k = key(5)
        val old = ledger.admit(k, shape)!!
        ledger.renew()
        val fresh = ledger.admit(k, shape)!!
        ledger.run(k, shape, fresh, { 2 }) { cache[k] = it }
        ledger.run(k, shape, old, { 1 }) { cache[k] = it }
        assertEquals(2, cache[k])
        // a zoom is another key: its answer lands under its own name
        val zoomed = "s|/clip-5.mp4|0|4000000|24|40"
        val z = ledger.admit(zoomed, shape)!!
        ledger.run(zoomed, shape, z, { 3 }) { cache[zoomed] = it }
        assertEquals(2, cache[k])
        assertEquals(3, cache[zoomed])
    }

    @Test fun twentyClipsRecoverWithAtMostTwoAttemptsEach() {
        val ledger = ThumbLedger(trace)
        val attempts = IntArray(20)
        val shown = BooleanArray(20)
        // clip n fails n % 2 times before it decodes; the last two never decode
        fun pass() {
            for (n in 0 until 20) {
                if (shown[n]) continue
                val k = key(100 + n)
                val ticket = ledger.admit(k, shape) ?: continue
                attempts[n]++
                val failures = if (n >= 18) Int.MAX_VALUE else n % 2
                ledger.run(k, shape, ticket, { if (attempts[n] <= failures) null else IntArray(1) }) { shown[n] = true }
            }
        }
        repeat(10) { pass() } // ten redraws
        for (n in 0 until 20) {
            assertTrue("clip $n tried ${attempts[n]} times", attempts[n] <= 2)
            assertEquals("clip $n", n < 18, shown[n])
        }
    }
}
