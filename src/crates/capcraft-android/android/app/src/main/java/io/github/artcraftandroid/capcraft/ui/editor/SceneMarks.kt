package io.github.artcraftandroid.capcraft.ui.editor

import androidx.compose.ui.graphics.Color
import io.github.artcraftandroid.capcraft.core.ClipView
import io.github.artcraftandroid.capcraft.ui.Area
import org.json.JSONObject

/**
 * What a scene can wear, each kind with a colour of its own, so the timeline says what is on a
 * stretch without playing it. Text, sound and layers have rows of their own colours already.
 */
internal enum class MarkKind(val color: Color) {
    EFFECT(Area.EFFECT.color),
    FILTER(Area.FILTER.color),
    TRANSITION(Color(0xFF4CD08A)),
    ANIMATION(Area.MOTION.color),
    PERSON(Area.PERSON.color),
    SOUND(Area.SOUND.color),
    ADJUST(Color(0xFFB7C4D4)),
}

/** One strip under the main track: what is on, on which clip, and from when to when. */
internal data class SceneMark(val kind: MarkKind, val clipId: String, val startUs: Long, val endUs: Long, val name: String)

/** What the marks need of a clip's document, read once for each state of it. */
internal class Worn(val looks: List<String>, val sounds: List<String>, val cutout: Boolean)

internal fun wornOf(json: String): Worn = runCatching {
    val clip = JSONObject(json)
    fun ids(key: String) = clip.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.getJSONObject(it).optString("id") } }.orEmpty()
    Worn(ids("videoEffects"), ids("filters"), clip.has("cutout") && !clip.isNull("cutout"))
}.getOrDefault(Worn(emptyList(), emptyList(), false))

/** The names the marks show, in the phone's language. */
internal class MarkNames(
    val effects: Map<String, String>,
    val filters: Map<String, String>,
    /** The name of a package that is no effect or filter of the libraries (a retouch, a sound cleaner). */
    val tool: (String) -> String,
    val label: (String) -> String,
)

private val PERSON_TOOLS = setOf("capcraft.retouch")
private val ADJUST_TOOLS = setOf("concat.adjust", "capcraft.adjust-plus")
private val QUALITY_TOOLS = setOf("capcraft.clean-picture")

/**
 * The marks of the main track's [clips]: each whole scene for what it wears throughout, and the
 * stretch an animation or a transition really takes. [animations] and [bodies] are the timeline's
 * notes by clip id, [isolated] the clips left with the voice alone.
 */
internal fun sceneMarks(
    clips: List<ClipView>,
    worn: (ClipView) -> Worn,
    names: MarkNames,
    animations: JSONObject,
    bodies: JSONObject,
    isolated: JSONObject,
): List<SceneMark> = clips.flatMapIndexed { index, clip ->
    val out = mutableListOf<SceneMark>()
    val end = clip.startUs + clip.durationUs
    fun mark(kind: MarkKind, name: String, from: Long = clip.startUs, to: Long = end) {
        if (to > from) out += SceneMark(kind, clip.id, from, to, name)
    }
    val wears = worn(clip)
    // a body effect's own links on the picture are part of it, not effects chosen beside it
    val body = bodies.optJSONObject(clip.id)
    val added = body?.optJSONArray("added")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
    val looks = wears.looks.toMutableList().also { list -> added.forEach { list.remove(it) } }
    looks.mapNotNull { names.effects[it] }.takeIf { it.isNotEmpty() }?.let { mark(MarkKind.EFFECT, it.joinToString(" + ")) }
    looks.mapNotNull { names.filters[it] }.takeIf { it.isNotEmpty() }?.let { mark(MarkKind.FILTER, it.joinToString(" + ")) }
    if (looks.any { it in ADJUST_TOOLS }) mark(MarkKind.ADJUST, names.label("Adjust"))
    looks.firstOrNull { it in QUALITY_TOOLS }?.let { mark(MarkKind.ADJUST, names.tool(it)) }
    if (body != null) mark(MarkKind.PERSON, names.label("Body effects"))
    if (wears.cutout) mark(MarkKind.PERSON, names.label("Remove BG"))
    looks.firstOrNull { it in PERSON_TOOLS }?.let { mark(MarkKind.PERSON, names.tool(it)) }
    if (isolated.has(clip.id)) mark(MarkKind.SOUND, names.label("Isolate voice"))
    wears.sounds.takeIf { it.isNotEmpty() }?.let { ids -> mark(MarkKind.SOUND, ids.joinToString(" + ") { names.tool(it) }) }
    animations.optJSONObject(clip.id)?.let { note ->
        fun part(key: String): Pair<String, Long>? = note.optJSONObject(key)?.let { names.label(it.optString("name")) to (it.optDouble("seconds", 0.0) * 1_000_000).toLong() }
        part("in")?.let { (name, us) -> mark(MarkKind.ANIMATION, name, to = minOf(clip.startUs + us, end)) }
        part("out")?.let { (name, us) -> mark(MarkKind.ANIMATION, name, from = maxOf(end - us, clip.startUs)) }
        (part("combo") ?: part("loop"))?.let { (name, _) -> mark(MarkKind.ANIMATION, name) }
    }
    // half on each side of the cut, and only while the two clips still meet there
    if (index > 0 && clip.transitionId.isNotEmpty() && clips[index - 1].let { it.startUs + it.durationUs } >= clip.startUs - 20_000) {
        mark(MarkKind.TRANSITION, names.tool(clip.transitionId), clip.startUs - clip.transitionUs / 2, clip.startUs + clip.transitionUs / 2)
    }
    out
}

/** Each mark with the line it goes on: the first where it lies over no other, kinds in the order they are listed. */
internal fun markLines(marks: List<SceneMark>): List<Pair<Int, SceneMark>> {
    val ends = mutableListOf<MutableList<SceneMark>>()
    return marks.sortedWith(compareBy({ it.kind.ordinal }, { it.startUs })).map { mark ->
        var line = ends.indexOfFirst { taken -> taken.none { it.startUs < mark.endUs && mark.startUs < it.endUs } }
        if (line < 0) { ends += mutableListOf<SceneMark>(); line = ends.lastIndex }
        ends[line] += mark
        line to mark
    }
}
