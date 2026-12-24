package io.github.artcraftandroid.capcraft.engine

import io.github.artcraftandroid.capcraft.brazilian
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrazilianTest {
    @Test
    fun `every CapCraft BR starts in Portuguese, and no other build`() {
        listOf("br.com.capcraft.editor", "io.github.artcraftandroid.capcraft.br", "io.github.artcraftandroid.capcraft.br.teste").forEach { assertTrue(it, brazilian(it)) }
        assertFalse(brazilian("io.github.artcraftandroid.capcraft"))
    }
}
