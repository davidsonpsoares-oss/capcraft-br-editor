package io.github.artcraftandroid.capcraft.ui.editor

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.mutableIntStateOf
import io.github.artcraftandroid.capcraft.R
import io.github.artcraftandroid.capcraft.ui.Area

/** The parts of a selected clip's bar. The bar itself is one row to swipe along, as editors know it; a tab jumps to its part. */
enum class ToolTab(@param:StringRes val title: Int, val area: Area) {
    EDIT(R.string.dock_tab_edit, Area.EDIT),
    STYLE(R.string.dock_tab_style, Area.TEXT),
    LOOK(R.string.dock_tab_look, Area.FILTER),
    MOTION(R.string.dock_tab_motion, Area.MOTION),
    PERSON(R.string.dock_tab_person, Area.PERSON),
    SOUND(R.string.dock_tab_sound, Area.SOUND),
    VOICE(R.string.dock_tab_voice, Area.SOUND),
}

/** What kind of clip a bar is for: each has its own tabs. */
enum class ToolSet { PICTURE, SOUND, TEXT, CAPTION, STICKER }

/** Which tab each tool of a clip's bar sits in, and which colour each tool wears. */
object ToolCatalog {
    /** The most a tab may hold. */
    const val MOST = 10

    val tabs: Map<ToolSet, Map<ToolTab, List<String>>> = mapOf(
        ToolSet.PICTURE to linkedMapOf(
            ToolTab.EDIT to listOf("split", "speed", "volume", "animation", "delete", "crop", "duplicate", "replace", "freeze", "tooverlay", "tomain"),
            ToolTab.LOOK to listOf("filters", "adjust", "videoeffects", "mask", "enhancequality", "relight", "opacity", "blend", "layer"),
            ToolTab.MOTION to listOf("transform", "reverse", "autoreframe", "stabilize", "tracking", "cameratracking", "motionblur", "graphs"),
            ToolTab.PERSON to listOf("bodyeffects", "removebg", "retouch"),
            ToolTab.SOUND to listOf("extract", "recover", "unlink", "beats", "isolate", "noise", "enhance", "voice", "transcript"),
        ),
        ToolSet.SOUND to linkedMapOf(
            ToolTab.EDIT to listOf("split", "volume", "delete", "speed", "fade", "beats", "duplicate", "replace"),
            ToolTab.VOICE to listOf("isolate", "enhance", "noise", "voice", "transcript"),
        ),
        ToolSet.TEXT to linkedMapOf(
            ToolTab.EDIT to listOf("split", "delete", "duplicate", "lasting", "autosplit", "tts", "layer", "multiselect"),
            ToolTab.STYLE to listOf("style", "texteffects", "behind"),
            ToolTab.MOTION to listOf("animation", "tracking", "basic"),
        ),
        ToolSet.CAPTION to linkedMapOf(
            ToolTab.STYLE to listOf("captiontemplates", "style", "behind", "basic"),
            ToolTab.EDIT to listOf("editcaptions", "split", "delete", "duplicate", "tts", "layer"),
        ),
        ToolSet.STICKER to linkedMapOf(
            ToolTab.EDIT to listOf("split", "delete", "duplicate", "mirror", "layer", "multiselect"),
            ToolTab.MOTION to listOf("animation", "tracking", "basic", "graphs"),
        ),
    )

    /** The tools that start something new beside the chosen clip: one, set apart ahead of the tabs' own. */
    val leads = setOf("addoverlay", "addtext", "stickers", "record")

    fun tabOf(set: ToolSet, id: String): ToolTab? = tabs.getValue(set).entries.firstOrNull { id in it.value }?.key

    /** [tools] by tab, in the catalogue's order, without the tabs this clip has nothing for. */
    fun <T> sort(set: ToolSet, tools: List<T>, id: (T) -> String): Map<ToolTab, List<T>> {
        val byId = tools.associateBy(id)
        return tabs.getValue(set).mapValues { (_, ids) -> ids.mapNotNull(byId::get) }.filterValues { it.isNotEmpty() }
    }

    /** Where each part of the row begins, [sizes] being how many tools each has: all but the first open with a line. */
    fun starts(sizes: List<Int>): List<Int> {
        var at = 0
        return sizes.mapIndexed { i, size -> at.also { at += size + if (i == 0) 0 else 1 } }
    }

    /** The part on show with the row's item [first] at its left edge; at the row's [end], the last. */
    fun partAt(starts: List<Int>, first: Int, end: Boolean): Int = if (end) starts.lastIndex else starts.indexOfLast { it <= first }.coerceAtLeast(0)

    private val areas: Map<Area, Set<String>> = mapOf(
        Area.SOUND to setOf("audio", "extracted", "sounds", "soundfx", "voiceover", "texttoaudio", "record", "tts", "fade", "volume") +
            tabs.getValue(ToolSet.PICTURE).getValue(ToolTab.SOUND) + tabs.getValue(ToolSet.SOUND).getValue(ToolTab.VOICE),
        Area.TEXT to setOf("text", "addtext", "draw", "style", "texteffects", "behind", "lasting", "autosplit"),
        Area.CAPTION to setOf("captions", "entercaptions", "autocaptions", "captiontemplates", "autolyrics", "importcaptions", "exportcaptions", "editcaptions"),
        Area.EFFECT to setOf("effects", "videoeffects", "object"),
        Area.FILTER to setOf("filters", "filterlayer", "adjustlayer") + tabs.getValue(ToolSet.PICTURE).getValue(ToolTab.LOOK),
        Area.STICKER to setOf("stickers"),
        Area.MOTION to setOf("rotate", "mirror", "advanced", "basic", "animation") + tabs.getValue(ToolSet.PICTURE).getValue(ToolTab.MOTION),
        Area.PERSON to setOf("autoremove", "customremove", "chroma", "changebg") + tabs.getValue(ToolSet.PICTURE).getValue(ToolTab.PERSON),
        Area.CANVAS to setOf("canvas", "ratio", "bgcolor", "bgimage", "bgblur", "collage"),
    )

    /** The colour a tool wears: the first area that names it; the plain edits take the accent. */
    fun areaOf(id: String): Area = areas.entries.firstOrNull { id in it.value }?.key ?: Area.EDIT
}

/** The tools last used, newest first, kept on the phone for the search sheet. */
object RecentTools {
    private const val FILE = "capcraft-tools"
    private const val KEY = "recent"
    const val MOST = 8
    val version = mutableIntStateOf(0)

    /** [before] with [id] at its head, once, and no longer than [MOST]. */
    fun after(before: List<String>, id: String): List<String> = (listOf(id) + before.filter { it != id }).take(MOST)

    fun all(context: Context): List<String> =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, "").orEmpty().split(',').filter { it.isNotEmpty() }

    fun used(context: Context, id: String) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, after(all(context), id).joinToString(",")).apply()
        version.intValue++
    }
}
