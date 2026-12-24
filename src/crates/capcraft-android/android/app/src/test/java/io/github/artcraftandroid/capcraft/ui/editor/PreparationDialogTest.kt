package io.github.artcraftandroid.capcraft.ui.editor

import io.github.artcraftandroid.capcraft.core.Preparation
import io.github.artcraftandroid.capcraft.core.PreparationStage
import org.junit.Assert.assertEquals
import org.junit.Test

class PreparationDialogTest {
    private val start = Preparation(1uL, PreparationStage.PROXY, 1u, 2u, 0u, 3u, 3u, false, false, 0u)

    @Test fun progressAndAdoption() {
        val gate = PreparationGate()
        assertEquals(PreparationUi.Hidden, gate.update(start.copy(pending = 0u, percent = 100u)))
        assertEquals(PreparationUi.Blocking(0, 1, 2), gate.update(start))
        assertEquals(PreparationUi.Blocking(null, 1, 2), gate.update(start.copy(percent = null)))
        assertEquals(PreparationUi.Blocking(99, 1, 2), gate.update(start.copy(percent = 99u)))
        assertEquals(PreparationUi.Hidden, gate.update(start.copy(total = 0u)))
    }

    @Test fun skipAndBackSurviveRotationUntilNextBatch() {
        val gate = PreparationGate()
        gate.update(start)
        assertEquals(PreparationUi.Discreet(0, false, false), gate.skip())
        val rotated = PreparationGate(start.batch)
        assertEquals(PreparationUi.Discreet(0, true, false), rotated.update(start.copy(proxyAdopted = true)))
        assertEquals(PreparationUi.Blocking(0, 1, 2), rotated.update(start.copy(batch = 2uL)))
    }

    @Test fun timelineShowsAnalysisWithoutAnIndexAndHonorsSkip() {
        val gate = PreparationGate(timelineEnabled = { true })
        val analysis = start.copy(
            batch = 0uL, stage = PreparationStage.ANALYZING, index = 0u, total = 0u,
            blockingPending = 0u, percent = null,
        )
        assertEquals(PreparationUi.Analyzing, gate.update(analysis))
        assertEquals(PreparationUi.Hidden, gate.skip())
        assertEquals(PreparationUi.Discreet(0, false, false), gate.update(start))
        assertEquals(PreparationUi.Blocking(0, 1, 2), gate.update(start.copy(batch = 2uL)))
    }

    @Test fun timelineScrubStaysDiscreetAndCompletedBatchesStayClosed() {
        val gate = PreparationGate(timelineEnabled = { true })
        val ready = start.copy(blockingPending = 0u, proxyAdopted = true)
        assertEquals(PreparationUi.Blocking(0, 1, 2), gate.update(start))
        assertEquals(PreparationUi.Discreet(null, true, false), gate.update(ready))
        assertEquals(PreparationUi.Discreet(0, false, false), gate.update(start))
        assertEquals(PreparationUi.Discreet(null, true, false), gate.update(ready.copy(batch = 2uL)))
        assertEquals(PreparationUi.Hidden, gate.update(ready.copy(batch = 2uL, pending = 0u)))
    }

    @Test fun recoverableErrorAndRetry() {
        val gate = PreparationGate()
        assertEquals(PreparationUi.Error, gate.update(start.copy(recoverableFailure = true)))
        assertEquals(PreparationUi.Blocking(0, 1, 2), gate.retry())
        gate.skip()
        assertEquals(PreparationUi.Discreet(0, false, true), gate.update(start.copy(recoverableFailure = true)))
    }
}
