package io.github.artcraftandroid.capcraft.ui.editor

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** No tool may be lost among the tabs, nor sit in two of them. */
class ToolCatalogTest {
    private val dock = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }
        .let { File(it, "java/io/github/artcraftandroid/capcraft/ui/editor/Dock.kt").readText() }

    private fun ids(code: String) = Regex("Tool\\(\"(\\w+)\"").findAll(code).map { it.groupValues[1] }.toSet()

    private fun body(from: String, to: String): String {
        val start = dock.indexOf(from)
        val end = dock.indexOf(to, start + 1)
        assertTrue("$from .. $to", start in 0 until end)
        return dock.substring(start, end)
    }

    private val shared = ids(body("private fun clipTools(", "if (clip.kind == \"image\" && row == RowKind.TEXT)"))

    private fun check(set: ToolSet, code: String, common: Set<String>) {
        val placed = ToolCatalog.tabs.getValue(set).values.flatten()
        assertEquals("$set twice", placed.size, placed.toSet().size)
        assertEquals("$set", (ids(code) + common - ToolCatalog.leads).sorted(), placed.sorted())
    }

    @Test
    fun `every tool of a clip is in one tab`() {
        val cuts = setOf("split", "delete", "duplicate")
        check(ToolSet.STICKER, body("if (clip.kind == \"image\" && row == RowKind.TEXT)", "// a caption, in"), shared)
        check(ToolSet.CAPTION, body("// a caption, in", "\"video\", \"image\" -> buildList"), cuts + "layer")
        check(ToolSet.PICTURE, body("\"video\", \"image\" -> buildList", "\"audio\" -> listOf("), cuts + "graphs")
        check(ToolSet.SOUND, body("\"audio\" -> listOf(\n            Tool(\"record\"", "\"text\", \"shape\" -> listOf("), cuts)
        check(ToolSet.TEXT, body("\"text\", \"shape\" -> listOf(", "else -> if (row == RowKind.FILTER)"), cuts + "layer")
    }

    @Test
    fun `no tab holds more than fits a glance`() {
        // a clip is on the main track or over it, and its sound is in it or out of it: never both
        val either = listOf("tomain", "recover")
        ToolCatalog.tabs.forEach { (set, tabs) ->
            tabs.forEach { (tab, ids) -> assertTrue("$set $tab", (ids - either).size <= ToolCatalog.MOST) }
        }
    }

    @Test
    fun `a tab jumps to where its part begins, and the row lights the part on show`() {
        // three tools, a line, two tools, a line, one tool
        val starts = ToolCatalog.starts(listOf(3, 2, 1))
        assertEquals(listOf(0, 3, 6), starts)
        assertEquals(listOf(0, 0, 0, 1, 1, 1, 2), (0..6).map { ToolCatalog.partAt(starts, it, false) })
        assertEquals(2, ToolCatalog.partAt(starts, 1, true))
    }

    @Test
    fun `the root bar is short`() {
        assertEquals(
            listOf("collage", "edit", "audio", "text", "captions", "effects", "filters", "overlay", "stickers", "canvas"),
            Regex("Tool\\(\"(\\w+)\"").findAll(body("private fun rootTools", "private fun groupTools")).map { it.groupValues[1] }.toList(),
        )
    }

    @Test
    fun `the last tool used comes first, once`() {
        assertEquals(listOf("b", "a", "c"), RecentTools.after(listOf("a", "b", "c"), "b"))
        assertEquals(RecentTools.MOST, RecentTools.after((1..20).map { "$it" }, "x").size)
    }

    @Test
    fun `a search does not mind accents or capitals`() {
        assertEquals("transicao", plain("Transição"))
    }
}
