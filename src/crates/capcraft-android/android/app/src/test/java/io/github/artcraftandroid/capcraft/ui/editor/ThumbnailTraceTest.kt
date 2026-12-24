package io.github.artcraftandroid.capcraft.ui.editor

import org.junit.Assert.*
import org.junit.Test

/**
 * The thumbnail bookkeeping [Thumbs] runs on, driven step by step: every request ends in an outcome the
 * trace names, a black picture is a picture, and the two ways a tile is left empty with no redraw on its
 * way - asked during an export, or queued before one - are told apart from the rest.
 */
class ThumbnailTraceTest {
    private val path = "/storage/emulated/0/DCIM/private-holiday.mp4"
    private val key = "s|$path|0|4000000|16|40"
    private val shape = "span=0-4000000us tiles=16 h=40"

    private fun fixture(): Triple<ThumbLedger, ThumbTrace, MutableList<String>> {
        val lines = mutableListOf<String>()
        val trace = ThumbTrace(enabled = true) { lines += it }
        return Triple(ThumbLedger(trace), trace, lines)
    }

    @Test fun duplicateKeyWaitsForTheFirstRequest() {
        val (ledger, trace, _) = fixture()
        val ticket = ledger.admit(key, shape)!!
        assertNull(ledger.admit(key, shape))
        assertEquals(ThumbOutcome.DUPLICATE, trace.outcomeOf(key))
        val kept = mutableListOf<IntArray>()
        assertTrue(ledger.run(key, shape, ticket, { IntArray(4) { 1 } }) { kept += it })
        assertEquals(ThumbOutcome.DONE, trace.outcomeOf(key))
        assertEquals(1, kept.size)
        assertTrue(trace.silent().isEmpty())
    }

    @Test fun decodeFailureRedrawsAndIsAskedAgainAtOnce() {
        val (ledger, trace, lines) = fixture()
        val ticket = ledger.admit(key, shape)!!
        val redraw = ledger.run<IntArray>(key, shape, ticket, { throw IllegalStateException("could not open $path") }) {
            fail("nothing to keep")
        }
        assertTrue(redraw)
        assertEquals(ThumbOutcome.FAILED, trace.outcomeOf(key))
        assertTrue(lines.last().endsWith("FAILED IllegalStateException"))
        // the key is free again: the redraw asks for it, with no limit - the repeat T31 bounds
        assertNotNull(ledger.admit(key, shape))
        // an engine that answers nothing is a failure too
        val (other, otherTrace, _) = fixture()
        val again = other.admit(key, shape)!!
        assertTrue(other.run<IntArray>(key, shape, again, { null }) { fail("nothing to keep") })
        assertEquals(ThumbOutcome.FAILED, otherTrace.outcomeOf(key))
    }

    @Test fun aBlackPictureIsAPictureNotAMissingOne() {
        val (ledger, trace, _) = fixture()
        val ticket = ledger.admit(key, shape)!!
        val black = IntArray(16 * 40) { 0xFF000000.toInt() }
        var kept: IntArray? = null
        assertTrue(ledger.run(key, shape, ticket, { black }) { kept = it })
        assertSame(black, kept)
        assertEquals(ThumbOutcome.DONE, trace.outcomeOf(key))
        assertFalse(trace.outcomeOf(key)!!.missing)
    }

    @Test fun askedDuringAnExportStaysEmptyWithNoRedraw() {
        val (ledger, trace, _) = fixture()
        ledger.suspend()
        assertNull(ledger.admit(key, shape))
        assertEquals(ThumbOutcome.REFUSED_SUSPENDED, trace.outcomeOf(key))
        ledger.resume()
        // nothing was started and nothing bumps the version on resume: the tile waits for an unrelated redraw
        assertEquals(listOf(ThumbTrace.opaque(key)), trace.silent())
    }

    @Test fun queuedBeforeAnExportIsDroppedWithNoRedraw() {
        val (ledger, trace, _) = fixture()
        val ticket = ledger.admit(key, shape)!!
        ledger.suspend() // cancels: the generation moves on before the work starts
        ledger.resume()
        val redraw = ledger.run(key, shape, ticket, { fail("not decoded"); IntArray(0) }) { fail("not kept") }
        assertFalse(redraw)
        assertEquals(ThumbOutcome.ABORTED_STALE, trace.outcomeOf(key))
        assertEquals(listOf(ThumbTrace.opaque(key)), trace.silent())
        assertNotNull("the key is free", ledger.admit(key, shape))
    }

    @Test fun aResultOfAnOldGenerationIsNotKeptButRedraws() {
        val (ledger, trace, _) = fixture()
        val ticket = ledger.admit(key, shape)!!
        val redraw = ledger.run(key, shape, ticket, {
            ledger.suspend() // the export starts while the strip is being made
            IntArray(4)
        }) { fail("a stale strip is not kept") }
        assertTrue(redraw)
        assertEquals(ThumbOutcome.DISCARDED_STALE, trace.outcomeOf(key))
        assertTrue(trace.silent().isEmpty())
    }

    @Test fun theTraceNeverNamesTheFileAndIsSilentWhenOff() {
        val (ledger, _, lines) = fixture()
        val ticket = ledger.admit(key, shape)!!
        ledger.run(key, shape, ticket, { IntArray(1) }) {}
        assertTrue(lines.isNotEmpty())
        for (line in lines) {
            assertFalse(line, line.contains("private") || line.contains("DCIM"))
            assertTrue(line, line.contains("key=${ThumbTrace.opaque(key)}") && line.contains("gen=0"))
        }
        val quiet = mutableListOf<String>()
        val off = ThumbLedger(ThumbTrace(enabled = false) { quiet += it })
        off.hit(key, shape)
        off.run(key, shape, off.admit(key, shape)!!, { IntArray(1) }) {}
        assertTrue(quiet.isEmpty())
    }

    @Test fun everyRequestEndsInANamedOutcome() {
        // requests against terminal states: each admitted request ends DONE, FAILED, DISCARDED or ABORTED
        val (ledger, trace, lines) = fixture()
        val keys = (0 until 12).map { "s|$path|$it|${it + 1}|8|40" }
        val tickets = keys.associateWith { ledger.admit(it, shape) }
        keys.forEachIndexed { index, k ->
            val ticket = tickets[k]!!
            if (index == 6) { ledger.suspend(); ledger.resume() }
            ledger.run<IntArray>(k, shape, ticket, { if (index % 4 == 0) throw RuntimeException() else IntArray(1) }) {}
        }
        val queued = lines.count { it.endsWith(" QUEUED") }
        val ended = lines.count { line -> listOf("DONE", "FAILED", "DISCARDED_STALE", "ABORTED_STALE").any { line.contains(" $it") } }
        assertEquals(12, queued)
        assertEquals(queued, ended)
        assertEquals(6, keys.count { trace.outcomeOf(it) == ThumbOutcome.ABORTED_STALE })
    }
}
