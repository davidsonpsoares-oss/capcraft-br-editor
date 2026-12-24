package io.github.artcraftandroid.capcraft.ui.editor.panels

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptionLibraryTest {
    @Test
    fun `every model is in the library once and under one family`() {
        assertEquals(VIRAL_LOOKS.size + CAPTION_MOVES.size + CAPTION_LOOKS.size, CAPTION_MODELS.size)
        assertEquals(21, CAPTION_MODELS.count { it.kind == ModelKind.WHOLE })
        assertEquals(25, CAPTION_MODELS.count { it.kind == ModelKind.MOVE })
        assertEquals(8, CAPTION_MODELS.count { it.kind == ModelKind.LOOK })
        assertEquals(CAPTION_MODELS.size, CAPTION_MODELS.map { it.key }.toSet().size)
        // the first tab holds them all, and the families part them with none left out or shown twice
        assertEquals(CAPTION_MODELS, modelsUnder(0))
        val parted = CaptionFamily.entries.indices.flatMap { modelsUnder(it + 1) }
        assertEquals(CAPTION_MODELS.map { it.key }.sorted(), parted.map { it.key }.sorted())
        CaptionFamily.entries.indices.forEach { assertTrue(modelsUnder(it + 1).size >= 4) }
    }

    @Test
    fun `each word animation keeps the number the documents save`() {
        val moves = CAPTION_MODELS.filter { it.kind == ModelKind.MOVE }
        assertEquals(CAPTION_MOVES.indices.toList(), moves.map { it.preset })
        assertEquals(CAPTION_MOVES, moves.map { it.name })
    }

    @Test
    fun `the movement has a still step and four rising ones, and the style as drawn is one of them`() {
        val sizes = MOTION_LEVELS.map { it.second }
        assertEquals(5, sizes.size)
        assertEquals(0.0, sizes.first(), 0.0)
        assertEquals(sizes.sorted().distinct(), sizes)
        assertTrue(1.0 in sizes && sizes.last() <= 2.0)
    }

    @Test
    fun `the numbers tools open the text sheet with land on the right tab`() {
        assertEquals(TextTab.MODELS to ModelPart.READY, textPlace(1, caption = false))
        assertEquals(TextTab.MODELS to ModelPart.CAPTIONS, textPlace(1, caption = true))
        for (caption in listOf(false, true)) {
            assertEquals(TextTab.FONT, textPlace(2, caption).first)
            assertEquals(TextTab.COLOUR, textPlace(3, caption).first)
            assertEquals(TextTab.MODELS to ModelPart.EFFECTS, textPlace(4, caption))
            assertEquals(TextTab.ANIMATION, textPlace(5, caption).first)
            assertEquals(TextTab.MODELS to ModelPart.BUBBLES, textPlace(6, caption))
            // the part a place names is always one the tab shows
            (0..7).forEach { assertTrue(textPlace(it, caption).second in modelParts(caption)) }
        }
    }

    @Test
    fun `titles and captions share the studio's tabs in one order`() {
        assertEquals(listOf("MODELS", "FONT", "COLOUR", "EDGE", "ANIMATION", "BEHIND"), TextTab.entries.map { it.name })
        assertEquals(modelParts(caption = false), modelParts(caption = true).drop(2))
    }
}
