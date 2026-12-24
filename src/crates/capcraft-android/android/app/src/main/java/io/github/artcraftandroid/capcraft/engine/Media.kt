package io.github.artcraftandroid.capcraft.engine

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import io.github.artcraftandroid.capcraft.core.mediaFolder
import java.io.File
import java.io.FileOutputStream

/** Picked files copied into a project, so the project keeps working whatever happens to the originals. */
object Media {
    /** Copies [uri] into the project's media folder and returns the copy. */
    fun importUri(context: Context, projectPath: String, uri: Uri): File {
        val resolver = context.contentResolver
        val dir = File(mediaFolder(projectPath))
        val name = safeName(displayName(resolver, uri))
        val out = uniqueFile(dir, name)
        resolver.openInputStream(uri)?.use { input -> FileOutputStream(out).use { input.copyTo(it, 1 shl 16) } }
            ?: throw IllegalStateException("Could not read the file.")
        // kept so the picker can mark what is in this project already
        runCatching { File(projectPath, IMPORTED).appendText(uri.toString() + "\n") }
        return out
    }

    /** The file in a project's folder listing the phone's media brought into it, a URI a line. */
    const val IMPORTED = "imported.txt"

    /** The media brought into the project at [projectPath], by URI. */
    fun imported(projectPath: String): Set<String> =
        runCatching { File(projectPath, IMPORTED).readLines().filter { it.isNotBlank() }.toSet() }.getOrDefault(emptySet())

    /** Covers chosen by a person in this session, by project path. */
    private val chosenCovers = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /** Notes that the cover of [projectPath] was chosen by a person and must be kept as it is. */
    fun noteCoverChosen(projectPath: String) {
        chosenCovers.add(projectPath)
    }

    /** Whether the cover of [projectPath] was chosen by a person; only an unchosen one is remade. */
    fun coverChosen(projectPath: String): Boolean =
        chosenCovers.contains(projectPath) || File(projectPath, "cover-time.txt").exists()

    /** Saves a project's cover picture (a JPEG beside its document) and says whether it was written. */
    /** The picture [draw] gives for the start of a video, or a moment on where an entrance has it still black. */
    inline fun opening(durationUs: Long, draw: (Long) -> Bitmap?): Bitmap? {
        val first = draw(0L)
        if (first == null || !dark(first)) return first
        return draw(minOf(1_000_000L, durationUs / 2)) ?: first
    }

    /** Whether nothing of [picture] can be made out. */
    fun dark(picture: Bitmap): Boolean {
        val side = 12
        for (y in 0 until side) for (x in 0 until side) {
            val p = picture.getPixel((2 * x + 1) * picture.width / (2 * side), (2 * y + 1) * picture.height / (2 * side))
            if (maxOf(p shr 16 and 255, p shr 8 and 255, p and 255) > 12) return false
        }
        return true
    }

    fun saveCover(projectPath: String, bitmap: Bitmap): Boolean = runCatching {
        val file = File(projectPath, "cover.jpg")
        val tmp = File(projectPath, "cover.jpg.tmp")
        val written = FileOutputStream(tmp).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        if (!written || tmp.length() <= 0L) {
            tmp.delete()
            return@runCatching false
        }
        // a file that does not read back as a picture is not a cover
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(tmp.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            tmp.delete()
            return@runCatching false
        }
        // the old cover stays until the new one is complete: same folder, one atomic rename
        if (!tmp.renameTo(file)) {
            tmp.delete()
            return@runCatching false
        }
        true
    }.getOrDefault(false)

    fun displayName(resolver: ContentResolver, uri: Uri): String {
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) return c.getString(0) ?: "media"
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "media"
    }

    fun safeName(name: String): String =
        name.replace(Regex("[^A-Za-z0-9._ -]"), "_").trim().ifBlank { "media" }.take(80)

    fun uniqueFile(dir: File, name: String): File {
        dir.mkdirs()
        var f = File(dir, name)
        var i = 1
        val stem = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.', "")
        while (f.exists()) {
            f = File(dir, if (ext.isEmpty()) "$stem ($i)" else "$stem ($i).$ext")
            i++
        }
        return f
    }
}
