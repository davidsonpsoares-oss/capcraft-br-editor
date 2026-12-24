package io.github.artcraftandroid.capcraft.ui.editor.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.artcraftandroid.capcraft.R
import io.github.artcraftandroid.capcraft.core.MobileSession
import io.github.artcraftandroid.capcraft.core.TimelineView
import io.github.artcraftandroid.capcraft.ui.Area
import io.github.artcraftandroid.capcraft.ui.Corner
import io.github.artcraftandroid.capcraft.ui.Palette
import io.github.artcraftandroid.capcraft.ui.Space
import io.github.artcraftandroid.capcraft.ui.Surface
import io.github.artcraftandroid.capcraft.ui.Type
import io.github.artcraftandroid.capcraft.ui.editor.EditorViewModel
import org.json.JSONArray
import org.json.JSONObject

/** The names of the caption shader's styles, by their number; 0 stands still. */
internal val CAPTION_MOVES = listOf(R.string.anim_plain,
    R.string.anim_style_1, R.string.anim_style_2, R.string.anim_style_3, R.string.anim_style_4,
    R.string.anim_style_5, R.string.anim_style_6, R.string.anim_style_7, R.string.anim_style_8,
    R.string.anim_style_9, R.string.anim_style_10, R.string.anim_style_11, R.string.anim_style_12,
    R.string.anim_style_13, R.string.anim_style_14, R.string.anim_style_15, R.string.anim_style_16, R.string.anim_style_17,
    R.string.anim_style_18, R.string.anim_style_19, R.string.anim_style_20, R.string.anim_style_21,
    R.string.anim_style_22, R.string.anim_style_23, R.string.anim_style_24)

/** The ready sizes of the words' movement: still, then four steps up to larger than the style is drawn. */
internal val MOTION_LEVELS = listOf(
    R.string.motion_still to 0.0, R.string.motion_low to 0.35, R.string.motion_medium to 0.7,
    R.string.motion_high to 1.0, R.string.motion_highest to 1.6,
)

internal fun captionWords(text: JSONObject) = text.optString("content").trim().split(Regex("\\s+")).filter(String::isNotEmpty)

/** A change to a caption: its text, its words' animation, and the rest of the clip's patch. Run once for each caption, off the main thread. */
internal typealias CaptionEdit = (JSONObject, JSONObject, JSONObject) -> Unit

internal fun animation(text: JSONObject, length: Double): JSONObject {
    val count = captionWords(text).size
    val prior = text.optJSONObject("caption")
    if (prior?.optJSONArray("times")?.length() == count) return prior
    // Words added or removed by hand: keep the recogniser's times for the
    // words that are still there, in order, and guess only for the rest.
    val known = prior?.optJSONArray("times")
    if (known != null && known.length() > 0 && count > 0) {
        val times = JSONArray()
        val lastEnd = known.getJSONArray(known.length() - 1).getDouble(1).coerceAtMost(length)
        val rest = (length - lastEnd).coerceAtLeast(0.0)
        val extra = (count - known.length()).coerceAtLeast(1)
        for (i in 0 until count) {
            if (i < known.length()) times.put(known.getJSONArray(i))
            else {
                val k = i - known.length()
                times.put(JSONArray().put(lastEnd + rest*k/extra).put(lastEnd + rest*(k+1)/extra))
            }
        }
        return JSONObject(prior.toString()).put("times", times).put("estimated", true)
    }
    val times = JSONArray()
    repeat(count) { i -> times.put(JSONArray().put(length*i/count).put(length*(i+1)/count)) }
    return JSONObject().put("times", times).put("preset", 0).put("active", 0xffda38ffL)
        .put("intensity", 1.0).put("duration", 0.18).put("estimated", true)
}

/** [change] made to one caption's [text], which it returns; [timed] when the words' animation is part of it. */
internal fun restyled(text: JSONObject, length: Double, patch: JSONObject, timed: Boolean = true, change: CaptionEdit): JSONObject {
    val timing = animation(text, length)
    change(text, timing, patch)
    if (timed) {
        // the shader lights six words at the most: a longer caption keeps the look, standing still
        if (captionWords(text).size > 6) timing.put("preset", 0)
        text.put("caption", timing)
    }
    return text
}

/**
 * Edits that come faster than they are made, as a slider's do: one still waiting its turn is replaced
 * by the next of the same drag, so a drag over many captions leaves no queue behind the finger.
 */
internal class LatestEdits {
    private class Waiting(val key: Any, var value: Any)

    private var waiting: Waiting? = null

    /** [make] run with [value], or with a later one sent under the same [key] first; a null key waits for nobody. */
    fun <T : Any> send(vm: EditorViewModel, key: Any?, value: T, make: MobileSession.(T) -> TimelineView) {
        val mine = synchronized(this) {
            waiting?.let {
                if (key != null && it.key == key) {
                    it.value = value
                    return
                }
            }
            Waiting(key ?: Any(), value).also { waiting = it }
        }
        vm.edit {
            val last = synchronized(this@LatestEdits) {
                if (waiting === mine) waiting = null
                mine.value
            }
            @Suppress("UNCHECKED_CAST")
            make(last as T)
        }
    }
}

/**
 * [change] made to the captions [ids] in one step. Reading and writing every caption's document
 * takes a while with many of them, so it is all done on the commands' thread.
 */
internal fun update(vm: EditorViewModel, ids: List<String>, timed: Boolean = true, change: CaptionEdit) {
    if (ids.isEmpty()) return
    vm.edit {
        val edits = JSONArray()
        for (id in ids) {
            val clip = vm.clipJson(id) ?: continue
            val text = clip.optJSONObject("text") ?: continue
            val patch = JSONObject()
            patch.put("text", restyled(text, clip.optDouble("duration", 1.0), patch, timed, change))
            edits.put(JSONObject().put("op", "updateClip").put("clipId", id).put("patch", patch))
        }
        if (edits.length() > 0) applyBatch(edits.toString()) else view()
    }
}

internal fun colourOf(rgba: Long): Color =
    Color(((rgba shr 24) and 0xff).toInt(), ((rgba shr 16) and 0xff).toInt(), ((rgba shr 8) and 0xff).toInt())

/** The parts of the Customize tab. */
private val CUSTOM_PARTS = listOf(R.string.legenda_part_colours, R.string.legenda_part_motion, R.string.legenda_part_letters, R.string.legenda_part_words)

/**
 * What is adjusted once a model is chosen, a part at a time: the words' colours, how they move, the
 * letters, and the words with their times. Each control writes only what it names, as it is let go;
 * [apply] is told whether the change is for this caption alone.
 */
@Composable
internal fun CaptionCustom(vm: EditorViewModel, clipId: String, text: JSONObject, modifier: Modifier = Modifier, apply: (only: Boolean, CaptionEdit) -> Unit) {
    var part by remember { mutableIntStateOf(0) }
    val clip = remember(clipId, vm.timeline?.revision) { vm.clipJson(clipId) } ?: return
    val length = clip.optDouble("duration", 1.0)
    val timing = remember(text, length) { animation(text, length) }
    Column(modifier.fillMaxWidth()) {
        Segments(CUSTOM_PARTS.map { stringResource(it) }, part, Area.CAPTION.color) { part = it }
        key(part) {
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Space.m).padding(bottom = Space.l)) {
                when (part) {
                    0 -> ColoursPart(vm, text, timing) { apply(false, it) }
                    1 -> MotionPart(timing) { apply(false, it) }
                    2 -> LettersPart(clip, text) { apply(false, it) }
                    else -> key(clipId, vm.timeline?.revision) { WordsPart(text, timing, length) { apply(true, it) } }
                }
            }
        }
    }
}

@Composable
private fun ColoursPart(vm: EditorViewModel, text: JSONObject, timing: JSONObject, apply: (CaptionEdit) -> Unit) {
    val palette = paletteOf(timing)
    Heading(stringResource(R.string.viral_palette))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
        WORD_PALETTES.forEachIndexed { i, set ->
            SampleCard(palette == set, Area.CAPTION.color, Modifier.height(54.dp), describe = if (set.isEmpty()) null else stringResource(R.string.legenda_palette_n, i), onClick = {
                apply { _, anim, _ -> paint(anim, set) }
            }) {
                Row(Modifier.padding(horizontal = Space.m), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (set.isEmpty()) Text(stringResource(R.string.viral_one_colour), style = Type.Small.copy(fontSize = 13.sp, color = Palette.Text))
                    set.forEach { Box(Modifier.size(20.dp).clip(Corner.Pill).background(colourOf(it))) }
                }
            }
        }
    }
    Heading(stringResource(R.string.anim_active))
    // the one colour takes the set's place: under a set it would not be seen
    SwatchRow(if (palette.isEmpty()) hexOf((timing.optLong("active", 0xffda38ffL) ushr 8).toInt()) else null, vm = vm) { hex ->
        val rgb = hex?.removePrefix("#")?.take(6)?.toLongOrNull(16) ?: return@SwatchRow
        apply { _, anim, _ ->
            anim.put("active", (rgb shl 8) or 255L)
            paint(anim, emptyList())
        }
    }
    Heading(stringResource(R.string.anim_ink))
    SwatchRow(text.optString("color", "#ffffff").take(7), vm = vm) { hex -> if (hex != null) apply { data, _, _ -> data.put("color", hex) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MotionPart(timing: JSONObject, apply: (CaptionEdit) -> Unit) {
    if (timing.optInt("preset") == 0) Text(stringResource(R.string.legenda_still_hint), style = Type.Small, modifier = Modifier.padding(top = Space.m))
    val motion = timing.optDouble("motion", 1.0)
    Heading(stringResource(R.string.motion_level))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        MOTION_LEVELS.forEach { (name, size) ->
            Pill(stringResource(name), kotlin.math.abs(motion - size) < 0.01, accent = Area.CAPTION.color) { apply { _, anim, _ -> anim.put("motion", size) } }
        }
    }
    Spacer(Modifier.height(Space.s))
    Setting(R.string.motion_size, motion, 0f..2f, { "${(it * 100).toInt()}%" }) { v -> apply { _, anim, _ -> anim.put("motion", v) } }
    Setting(R.string.anim_strength, timing.optDouble("intensity", 1.0), 0.1f..2f, { "%.1f".format(it) }) { v -> apply { _, anim, _ -> anim.put("intensity", v) } }
    Setting(R.string.anim_duration, timing.optDouble("duration", 0.18), 0.04f..1f, { "%.2f".format(it) }) { v -> apply { _, anim, _ -> anim.put("duration", v) } }
    Text(stringResource(R.string.legenda_speed_hint), style = Type.Small, modifier = Modifier.padding(horizontal = Space.l))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LettersPart(clip: JSONObject, text: JSONObject, apply: (CaptionEdit) -> Unit) {
    val faces = rememberFontFaces()
    val font = text.optString("fontFamily").trim('"')
    val offered = remember(faces) { faces.filter { it.first == "Roboto" }.ifEmpty { listOf("Roboto" to null) } + faces.filter { it.first != "Roboto" } }
    val row = rememberLazyListState()
    LaunchedEffect(offered) { offered.indexOfFirst { it.first == font }.takeIf { it > 0 }?.let { row.scrollToItem(it - 1) } }
    Heading(stringResource(R.string.anim_font))
    LazyRow(state = row, horizontalArrangement = Arrangement.spacedBy(Space.xs), contentPadding = PaddingValues(vertical = 2.dp)) {
        items(offered, key = { it.first }) { (family, face) ->
            SampleCard(family == font, Area.CAPTION.color, Modifier.height(54.dp), onClick = { apply { data, _, _ -> data.put("fontFamily", family) } }) {
                Text(family, style = Type.Body.copy(fontSize = 16.sp), fontFamily = face, maxLines = 1, modifier = Modifier.padding(horizontal = Space.m))
            }
        }
    }
    val case = text.optString("textCase").ifEmpty { "original" }
    val shadow = text.optBoolean("shadow")
    val outline = text.optDouble("strokeWidth", 0.0) > 0
    val plate = text.optString("background").isNotBlank()
    Heading(stringResource(R.string.anim_case))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        listOf("original" to "Aa", "upper" to "ABC", "lower" to "abc").forEach { (key, name) ->
            Pill(name, case == key, accent = Area.CAPTION.color) { apply { data, _, _ -> data.put("textCase", key) } }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.l)) {
        CheckRow(stringResource(R.string.anim_shadow), shadow) { on -> apply { data, _, _ -> data.put("shadow", on) } }
        CheckRow(stringResource(R.string.anim_outline), outline) { on -> apply { data, _, _ -> data.put("strokeWidth", if (on) 0.004 else 0.0) } }
        CheckRow(stringResource(R.string.anim_bg), plate) { on -> apply { data, _, _ -> data.put("background", if (on) "#000000c0" else "") } }
    }
    Setting(R.string.anim_size, text.optDouble("fontSize", 0.034), 0.012f..0.1f, { "${(it * 1000).toInt()}" }) { v -> apply { data, _, _ -> data.put("fontSize", v) } }
    Setting(R.string.anim_spacing, text.optDouble("tracking", 0.0), -0.05f..0.3f, { "${(it * 1000).toInt()}" }) { v -> apply { data, _, _ -> data.put("tracking", v) } }
    Setting(R.string.anim_x, clip.optDouble("offsetX", 0.0), -0.4f..0.4f, { "${(it * 100).toInt()}" }) { v -> apply { _, _, patch -> patch.put("offsetX", v) } }
    Setting(R.string.anim_y, clip.optDouble("offsetY", 0.32), -0.45f..0.45f, { "${(it * 100).toInt()}" }) { v -> apply { _, _, patch -> patch.put("offsetY", v) } }
    Heading(stringResource(R.string.anim_line))
    // how many words the caption's first line has now
    val across = captionWords(JSONObject().put("content", text.optString("content").substringBefore('\n'))).size
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        (1..6).forEach { n ->
            Pill(n.toString(), n == across, accent = Area.CAPTION.color) {
                apply { data, _, _ -> data.put("content", captionWords(data).chunked(n).joinToString("\n") { it.joinToString(" ") }) }
            }
        }
    }
}

/** A setting on a slider, written when the finger lifts: each write paints every caption again. */
@Composable
private fun Setting(label: Int, value: Double, range: ClosedFloatingPointRange<Float>, show: (Float) -> String, onSet: (Double) -> Unit) {
    var now by remember(value) { mutableFloatStateOf(value.toFloat().coerceIn(range)) }
    ValueSlider(now, range, show, { now = it }, { onSet(now.toDouble()) }, title = stringResource(label))
}

@Composable
private fun Field(value: String, modifier: Modifier, onChange: (String) -> Unit) {
    BasicTextField(
        value, onChange, modifier.heightIn(min = 44.dp).clip(Corner.Chip).background(Surface.Field).padding(horizontal = 10.dp, vertical = 12.dp),
        singleLine = true, textStyle = Type.Body, cursorBrush = SolidColor(Palette.Accent),
    )
}

@Composable
private fun WordsPart(text: JSONObject, timing: JSONObject, length: Double, apply: (CaptionEdit) -> Unit) {
    val original = captionWords(text)
    val times = timing.getJSONArray("times")
    val labels = remember { original.toMutableStateList() }
    fun seconds(i: Int, j: Int) = ((times.getJSONArray(i).getDouble(j).coerceIn(0.0, length) * 1000).toLong() / 1000.0).toString()
    val starts = remember { original.indices.map { seconds(it, 0) }.toMutableStateList() }
    val ends = remember { original.indices.map { seconds(it, 1) }.toMutableStateList() }
    var invalid by remember { mutableStateOf(false) }
    if (timing.optBoolean("estimated")) Text(stringResource(R.string.anim_guess), style = Type.Small.copy(color = Area.CAPTION.color), modifier = Modifier.padding(top = Space.s))
    Heading(stringResource(R.string.anim_time))
    original.indices.forEach { i ->
        Row(Modifier.padding(bottom = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            Field(labels[i], Modifier.weight(1.5f)) { labels[i] = it }
            Field(starts[i], Modifier.weight(1f)) { starts[i] = it }
            Field(ends[i], Modifier.weight(1f)) { ends[i] = it }
        }
    }
    if (invalid) Text(stringResource(R.string.anim_invalid), style = Type.Small.copy(color = Palette.Danger), modifier = Modifier.padding(bottom = Space.s))
    MainButton(stringResource(R.string.anim_save)) {
        val intervals = JSONArray()
        var last = 0.0
        invalid = labels.indices.any { i ->
            val start = starts[i].replace(',', '.').toDoubleOrNull()
            val end = ends[i].replace(',', '.').toDoubleOrNull()
            // A word said before the title's start (cut off by a trim or a
            // split) shows as 0 - 0 and keeps its own times.
            val before = start == 0.0 && end == 0.0 && times.getJSONArray(i).getDouble(1) <= 0.0
            if (start == null || end == null || !start.isFinite() || !end.isFinite() ||
                start < last || (end <= start && !before) || end > length + 0.00001 ||
                labels[i].isBlank() || labels[i].any(Char::isWhitespace)) true
            else {
                intervals.put(if (before) times.getJSONArray(i) else JSONArray().put(start).put(end))
                last = end
                false
            }
        }
        val said = labels.toList()
        if (!invalid) apply { data, anim, _ ->
            var i = 0
            data.put("content", Regex("\\S+").replace(data.getString("content")) { said.getOrElse(i++) { _ -> it.value } })
            anim.put("times", intervals).put("estimated", false)
        }
    }
}
