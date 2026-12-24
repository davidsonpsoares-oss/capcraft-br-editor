package io.github.artcraftandroid.capcraft.ui.export

import org.junit.Assert.*
import org.junit.Test

/**
 * The export's preflight: N distinct originals checked one by one and three final checks, a share that a
 * failure never moves on, a result that holds only for its revision, and nothing to start after Back.
 */
class ExportPreflightTest {
    private fun runAll(check: ExportPreflight, verdict: (PreflightStep) -> PreflightFailure?): List<PreflightStep> {
        val seen = mutableListOf<PreflightStep>()
        while (true) {
            val step = check.next ?: break
            seen += step
            val why = verdict(step)
            if (why == null) check.pass() else check.fail(why)
        }
        return seen
    }

    @Test fun nothingToReadStillChecksCodecSpaceAndResources() {
        val check = ExportPreflight(1uL, emptyList())
        assertEquals(3, check.total)
        assertEquals(0, check.originalShown)
        assertEquals(0f, check.fraction)
        val seen = runAll(check) { null }
        assertEquals(listOf(PreflightStep.Codec, PreflightStep.Space, PreflightStep.Resources), seen)
        assertEquals(1f, check.fraction)
        assertTrue(check.ready(1uL))
    }

    @Test fun twentySourcesWithDuplicatesAreCheckedOnceEachInOrder() {
        val paths = (0 until 20).map { "/v${it % 7}.mp4" } + listOf("", " ")
        val check = ExportPreflight(4uL, paths)
        assertEquals(7, check.originals.size)
        assertEquals(10, check.total)
        val read = mutableListOf<String>()
        val fractions = mutableListOf<Float>()
        runAll(check) { step ->
            fractions += check.fraction
            if (step is PreflightStep.Original) {
                assertEquals(check.originalShown, step.index)
                read += step.path
            }
            null
        }
        assertEquals((0 until 7).map { "/v$it.mp4" }, read)
        assertTrue(fractions.zipWithNext().all { (a, b) -> b > a })
        assertTrue(check.ready(4uL))
    }

    @Test fun aMissingOriginalStopsBeforeTheExportAndNamesTheFile() {
        // a proxy may exist for /gone.mp4: the export reads originals only, so the original decides
        val check = ExportPreflight(2uL, listOf("/a.mp4", "/gone.mp4", "/b.mp4"))
        val seen = runAll(check) { step ->
            if (step is PreflightStep.Original && step.path == "/gone.mp4") PreflightFailure.MISSING_ORIGINAL else null
        }
        assertEquals(2, seen.size)
        assertEquals(PreflightFailure.MISSING_ORIGINAL, check.failure)
        assertEquals("/gone.mp4", check.failedOriginal)
        assertEquals(1f / 6f, check.fraction, 1e-6f)
        assertFalse(check.ready(2uL))
        assertNull(check.next)
    }

    @Test fun refusedCodecAndShortSpaceFailWithoutReaching100() {
        val codec = ExportPreflight(1uL, listOf("/a.mp4"))
        runAll(codec) { if (it == PreflightStep.Codec) PreflightFailure.CODEC else null }
        assertEquals(PreflightFailure.CODEC, codec.failure)
        assertTrue(codec.fraction < 1f)

        val needed = exportBytesNeeded(12_000, 60.0)!!
        // 12 Mbps + 192 kbps for a minute, three times over, plus 20%
        assertEquals(Math.ceil((12_192 * 1000.0 / 8 * 60) * 3 * 1.2).toLong(), needed)
        assertEquals(false, enoughSpace(needed - 1, needed))
        assertEquals(true, enoughSpace(needed, needed))
        val space = ExportPreflight(1uL, listOf("/a.mp4"))
        runAll(space) { if (it == PreflightStep.Space && enoughSpace(1_000L, needed) == false) PreflightFailure.SPACE else null }
        assertEquals(PreflightFailure.SPACE, space.failure)
        assertEquals(2f / 4f, space.fraction, 1e-6f)
    }

    @Test fun spaceThatCannotBeWorkedOutIsSaidSo() {
        assertNull(exportBytesNeeded(12_000, 0.0))
        assertNull(exportBytesNeeded(12_000, Double.NaN))
        assertNull(exportBytesNeeded(0, 10.0))
        assertNull(enoughSpace(null, 10L))
        assertNull(enoughSpace(10L, null))
    }

    @Test fun heatAndMemoryHoldTheExportBack() {
        assertTrue(resourcesAllow(lowMemory = false, thermalStatus = -1))
        assertTrue(resourcesAllow(lowMemory = false, thermalStatus = 2))
        assertFalse(resourcesAllow(lowMemory = false, thermalStatus = THERMAL_SEVERE))
        assertFalse(resourcesAllow(lowMemory = true, thermalStatus = 0))
    }

    @Test fun anEditInvalidatesTheChecks() {
        val check = ExportPreflight(5uL, listOf("/a.mp4"))
        runAll(check) { null }
        assertTrue(check.ready(5uL))
        assertFalse(check.ready(6uL))
    }

    @Test fun backStopsTheChecksAndNothingMayStart() {
        val check = ExportPreflight(1uL, listOf("/a.mp4", "/b.mp4"))
        check.pass()
        check.cancel()
        assertNull(check.next)
        assertFalse(check.ready(1uL))
        // going back again, or a late step, changes nothing
        check.fail(PreflightFailure.SPACE)
        assertNull(check.failure)
        assertEquals(1, check.done)
    }
}
