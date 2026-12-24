package io.github.artcraftandroid.capcraft.ui.editor.panels

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The libraries' search, shelves and recents, with nothing of the phone in them. */
class LibraryTest {
    private class Item(val id: String, val category: String, val name: String)

    private val items = listOf(
        Item("a", "Nature", "Pétalas de cerejeira"),
        Item("b", "Nature", "Névoa"),
        Item("c", "Light", "Raios de sol"),
    )

    private fun show(shelf: String = ALL, query: String = "") = shelved(
        items, shelf, query, kept = setOf("c"), recent = listOf("c", "gone", "a"), fresh = setOf("b"),
        key = { it.id }, category = { it.category },
        words = { listOf(it.name, it.category, if (it.category == "Nature") "Natureza" else "Iluminação") },
    ).map { it.id }

    @Test
    fun `a search minds neither accents nor capitals`() {
        assertEquals("nevoa e acao", fold("NÉVOA e Ação"))
        assertEquals(listOf("b"), show(query = "nevoa"))
        assertEquals(listOf("a"), show(query = " PETALAS "))
        assertEquals(listOf("a"), show(query = "cerejeira petalas"))
        assertEquals(emptyList<String>(), show(query = "petalas nevoa"))
    }

    @Test
    fun `a search finds by category, whatever the shelf`() {
        assertEquals(listOf("a", "b"), show(query = "natureza", shelf = "Light"))
        assertEquals(listOf("c"), show(query = "iluminacao", shelf = KEPT))
    }

    @Test
    fun `each shelf holds its own`() {
        assertEquals(listOf("a", "b", "c"), show())
        assertEquals(listOf("c"), show(KEPT))
        assertEquals(listOf("c", "a"), show(RECENT))
        assertEquals(listOf("b"), show(FRESH))
        assertEquals(listOf("a", "b"), show("Nature"))
    }

    @Test
    fun `recents run newest first, once each, no more than twelve`() {
        var list = emptyList<String>()
        (1..15).forEach { list = withRecent(list, "x$it") }
        assertEquals((15 downTo 4).map { "x$it" }, list)
        list = withRecent(list, "x9")
        assertEquals("x9", list.first())
        assertEquals(MOST_RECENT, list.size)
        assertEquals(list.distinct(), list)
        assertEquals(list, withRecent(list, "x9"))
    }

    @Test
    fun `categories come once, the useful first and the unknown last`() {
        assertEquals(listOf("Portrait", "Food", "Whatever"), ordered("filter", listOf("Whatever", "Food", "Portrait", "Food")))
        assertEquals("Basic", ordered("transition", listOf("Zoom", "Basic")).first())
    }

    @Test
    fun `every new look is a package of its kind`() {
        val packages = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "concat-effects/packages") }.first { it.isDirectory }
        assertEquals(setOf("effect", "filter", "transition"), NEW_LOOKS.keys)
        for ((kind, ids) in NEW_LOOKS) {
            assertFalse(ids.isEmpty())
            for (id in ids) {
                val file = File(packages, "$id/effect.toml")
                assertTrue("no package $id", file.isFile)
                val text = file.readText()
                assertTrue("$id is not a $kind", Regex("(?m)^kind = \"$kind\"").containsMatchIn(text))
                assertTrue("$id has another id", Regex("(?m)^id = \"${Regex.escape(id)}\"").containsMatchIn(text))
            }
        }
    }
}
