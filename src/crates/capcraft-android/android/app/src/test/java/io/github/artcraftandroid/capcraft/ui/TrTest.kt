package io.github.artcraftandroid.capcraft.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Nothing the app writes on the screen itself may stay in English on a Brazilian phone. */
class TrTest {
    private val main = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }
    private val sources = File(main, "java").walk().filter { it.extension == "kt" }.toList()
    private val labels = sources.filter { it.name in setOf("Tr.kt", "BuiltinLabels.kt", "CatalogLabels.kt") }
        .flatMap { Regex("\"((?:[^\"\\\\]|\\\\.)*)\" (?:->|to) R\\.").findAll(it.readText()).map { m -> m.groupValues[1] } }
        .toSet()

    private fun known(text: String) = text in labels || PATTERNS.any { it.first.matches(text) }

    @Test
    fun `every message and label written in the code has a translation`() {
        val shown = listOf(
            Regex("message = (?:if \\([^\"]*\\) )?\"([^\"$]+)\"(?: else \"([^\"$]+)\")?"),
            Regex("\\btr\\((?:if \\([^\"]*\\) )?\"([^\"$]+)\"(?: else \"([^\"$]+)\")?"),
            Regex("description = (?:if \\([^\"]*\\) )?\"([^\"$]+)\"(?: else \"([^\"$]+)\")?"),
            Regex("(?<!\\w)(?:Anim|backwards|Curve|Graph|Light|SoundFx|TextTemplate|MaskShape|ChoiceTile|RulerRow)\\(\"([^\"$]+)\""),
            // a tool of the bar is its key, then the name it shows
            Regex("\\bTool\\(\"\\w+\", (?:if \\(\\w+\\) )?\"([^\"$]+)\"(?: else \"([^\"$]+)\")?"),
            // a brush is its key, then the name it shows
            Regex("\\bBrush\\(\"\\w+\", \"([^\"$]+)\""),
        )
        val missing = sources.flatMap { file ->
            file.readLines().flatMap { line ->
                shown.flatMap { it.findAll(line) }.flatMap { it.groupValues.drop(1) }
                    .filter { it.length > 1 && it.any(Char::isLetter) && !known(it) }
                    .map { "${file.name}: $it" }
            }
        }.distinct()
        assertEquals("without a translation:\n" + missing.joinToString("\n"), emptyList<String>(), missing)
    }

    @Test
    fun `both languages hold the same names`() {
        fun names(folder: String) = Regex("name=\"(\\w+)\"").findAll(File(main, "res/$folder/screen_strings.xml").readText()).map { it.groupValues[1] }.toSet()
        assertEquals(names("values"), names("values-pt-rBR"))
    }

    @Test
    fun `an engine error is matched whole`() {
        assertTrue(known("could not read /x/project.json: denied"))
        assertTrue(known("That clip is gone."))
        assertTrue(!known("férias na praia"))
    }
}
