package io.github.artcraftandroid.capcraft.ui.export

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import org.junit.Assert.*
import org.junit.Test

/**
 * Publication to the gallery: saved only with a URI, an open stream, every byte copied, the pending flag
 * cleared on at least one row and the entry read back at the same size. Any failure removes only the
 * pending entry this job inserted and leaves the user's files and the export's own file alone.
 */
class ExportPublishTest {
    /** A gallery in memory, each step of which can be made to fail. */
    private class FakeGallery(
        val insertFails: Boolean = false,
        val streamNull: Boolean = false,
        val rowsUpdated: Int = 1,
        val readBackShort: Boolean = false,
        val unreadable: Boolean = false,
    ) : Gallery<String> {
        val entries = linkedMapOf("user-video" to ByteArrayOutputStream().apply { write(ByteArray(10)) })
        val pending = mutableSetOf<String>()
        var deleted = mutableListOf<String>()
        override fun insert(): String? {
            if (insertFails) return null
            val uri = "job-${entries.size}"
            entries[uri] = ByteArrayOutputStream()
            pending += uri
            return uri
        }
        override fun open(uri: String): OutputStream? = if (streamNull) null else entries[uri]
        override fun finish(uri: String): Int {
            if (rowsUpdated > 0) pending -= uri
            return rowsUpdated
        }
        override fun sizeOf(uri: String): Long? = when {
            unreadable -> null
            readBackShort -> entries[uri]!!.size().toLong() - 1
            else -> entries[uri]?.size()?.toLong()
        }
        override fun delete(uri: String) {
            deleted += uri
            entries.remove(uri)
            pending -= uri
        }
    }

    private val bytes = ByteArray(1000) { it.toByte() }
    private fun copyAll(out: OutputStream): Long { out.write(bytes); return bytes.size.toLong() }

    private fun assertFailedCleanly(gallery: FakeGallery, result: Published<String>, why: String) {
        assertTrue("$why: $result", result is Published.Failed)
        assertEquals(why, (result as Published.Failed).reason)
        assertTrue("the user's file stays", gallery.entries.containsKey("user-video"))
        assertFalse("no job entry left behind", gallery.entries.keys.any { it.startsWith("job-") })
        assertTrue(gallery.pending.isEmpty())
        assertFalse(gallery.deleted.contains("user-video"))
    }

    @Test fun aValidCopyIsSaved() {
        val gallery = FakeGallery()
        val result = publishTo(gallery, bytes.size.toLong(), ::copyAll)
        assertTrue(result is Published.Saved)
        val uri = (result as Published.Saved).uri
        assertEquals(1000, gallery.entries[uri]!!.size())
        assertTrue(gallery.pending.isEmpty())
        assertTrue(gallery.deleted.isEmpty())
    }

    @Test fun noInsertIsNoSuccess() {
        val gallery = FakeGallery(insertFails = true)
        assertFailedCleanly(gallery, publishTo(gallery, 1000, ::copyAll), "insert")
    }

    @Test fun aNullStreamIsNoSuccess() {
        // before: the entry was marked done and its URI returned with nothing written
        val gallery = FakeGallery(streamNull = true)
        assertFailedCleanly(gallery, publishTo(gallery, 1000, ::copyAll), "stream")
    }

    @Test fun anExceptionWhileCopyingRemovesOnlyThePendingEntry() {
        val gallery = FakeGallery()
        val result = publishTo(gallery, 1000) { out -> out.write(bytes, 0, 400); throw IOException("disk") }
        assertFailedCleanly(gallery, result, "copy")
    }

    @Test fun aPartialOrEmptyCopyIsNoSuccess() {
        val partial = FakeGallery()
        assertFailedCleanly(partial, publishTo(partial, 1000) { out -> out.write(bytes, 0, 999); 999 }, "partial")
        val empty = FakeGallery()
        assertFailedCleanly(empty, publishTo(empty, 0) { 0 }, "partial")
    }

    @Test fun anUpdateOfNoRowsIsNoSuccess() {
        val gallery = FakeGallery(rowsUpdated = 0)
        assertFailedCleanly(gallery, publishTo(gallery, 1000, ::copyAll), "update")
    }

    @Test fun anEntryThatDoesNotReadBackIsNoSuccess() {
        val short = FakeGallery(readBackShort = true)
        assertFailedCleanly(short, publishTo(short, 1000, ::copyAll), "readback")
        val unreadable = FakeGallery(unreadable = true)
        assertFailedCleanly(unreadable, publishTo(unreadable, 1000, ::copyAll), "readback")
    }

    @Test fun aCancelledCopyIsNoSuccess() {
        val gallery = FakeGallery()
        val result = publishTo(gallery, 1000) { throw kotlinx.coroutines.CancellationException("left") }
        assertFailedCleanly(gallery, result, "copy")
    }

    @Test fun aGifAndAPhotoOfUnknownLengthArePublishedTheSameWay() {
        // a GIF has its file's length; a photo is compressed into the stream, its length known after
        val gif = FakeGallery()
        assertTrue(publishTo(gif, 1000, ::copyAll) is Published.Saved)
        val photo = FakeGallery()
        assertTrue(publishTo(photo, null, ::copyAll) is Published.Saved)
        val nothing = FakeGallery()
        assertFailedCleanly(nothing, publishTo(nothing, null) { 0 }, "partial")
    }
}
