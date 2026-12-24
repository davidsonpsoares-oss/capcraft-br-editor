package io.github.artcraftandroid.capcraft.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every tool has a drawing of its own; only tools that do the same thing may share one. */
class CapIconsTest {
    private val app = listOf(File("."), File("app")).first { File(it, "src/main").isDirectory }.canonicalFile
    private val icons = File(app.parentFile.parentFile, "assets/icons-capcraft").listFiles { f -> f.extension == "svg" }.orEmpty().toList()
    private val tools = File(app, "src/main/java").walk().filter { it.name == "Dock.kt" || it.name == "ToolCatalog.kt" }
        .flatMap { file -> Regex("\\bTool\\(\\s*\"([^\"]+)\"").findAll(file.readText()).map { it.groupValues[1] } }.toSet()

    @Test
    fun `every tool has its icon, which can be built`() {
        assertTrue("no tool found in the code", tools.size > 50)
        val drawn = icons.map { it.nameWithoutExtension }.toSet()
        assertEquals("without an icon", emptySet<String>(), tools + OTHERS - drawn)
        for (id in drawn) {
            val icon = CapIcons.of(id)
            assertNotNull(id, icon)
            assertNotNull("$id has no second layer", icon!!.tone)
        }
    }

    @Test
    fun `no two icons are the same unless listed`() {
        val same = icons.groupBy({ it.readText().replace("\r\n", "\n") }, { it.nameWithoutExtension }).values
            .filter { it.size > 1 }.map { it.toSet() }.toSet()
        assertEquals(SAME, same)
    }

    private companion object {
        /** The ones asked for by other screens, not by a tool of the dock. */
        val OTHERS = setOf(
            "canvas", "link", "textfont", "textcolor", "textoutline", "home_newvideo", "home_photo", "home_autocut", "home_retouch",
            "home_record", "home_enhance", "home_cover", "home_projects", "home_edit", "home_me",
        )

        /** The same function reached from two places. */
        val SAME = setOf(
            setOf("adjust", "adjustlayer"),
            setOf("advanced", "basic"),
            setOf("extract", "extracted"),
            setOf("filterlayer", "filters"),
            setOf("record", "voiceover"),
            setOf("texttoaudio", "tts"),
        )
    }
}
