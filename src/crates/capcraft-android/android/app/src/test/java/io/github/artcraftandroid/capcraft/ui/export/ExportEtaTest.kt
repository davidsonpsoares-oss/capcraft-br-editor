package io.github.artcraftandroid.capcraft.ui.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The export's time-left estimate, on the JVM, away from the screen. */
class ExportEtaTest {

    @Test
    fun `steady progress predicts the remainder`() {
        val eta = ExportEta()
        var t = 0L
        for (i in 0..10) {
            eta.report(i / 20f, t)
            t += 2_000
        }
        val left = eta.secondsLeft(t - 2_000)
        assertTrue("left=$left", left != null && left in 17L..27L)
    }

    @Test
    fun `a slower stretch raises the estimate`() {
        val eta = ExportEta()
        var t = 0L
        for (i in 0..10) {
            eta.report(i / 20f, t)
            t += 2_000
        }
        val before = eta.secondsLeft(t - 2_000)!!
        for (i in 1..5) {
            eta.report(0.5f + i * 0.002f, t)
            t += 2_000
        }
        val after = eta.secondsLeft(t - 2_000)!!
        assertTrue("before=$before after=$after", after > before)
    }

    @Test
    fun `a fraction that goes backwards starts over`() {
        val eta = ExportEta()
        eta.report(0.4f, 0)
        eta.report(0.5f, 10_000)
        eta.report(0f, 11_000)
        assertNull(eta.secondsLeft(11_000))
    }

    @Test
    fun `the last frames say zero`() {
        val eta = ExportEta()
        eta.report(0.9995f, 0)
        assertEquals(0L, eta.secondsLeft(0) ?: -1L)
    }

    @Test
    fun `reports that stopped stop the estimate`() {
        val eta = ExportEta()
        var t = 0L
        for (i in 0..10) {
            eta.report(i / 20f, t)
            t += 2_000
        }
        assertNull(eta.secondsLeft(t - 2_000 + 30_000))
    }
}
