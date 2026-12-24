package io.github.artcraftandroid.capcraft.ui.editor.panels

import io.github.artcraftandroid.capcraft.R
import org.json.JSONArray
import org.json.JSONObject

/**
 * A whole caption look in one tap: the face, the colours, the outline and how each word moves as it
 * is said. [preset] is a style of the caption shader (capcraft.timed-caption); [palette] gives the
 * words a colour each, in turn, over [active]. Colours are packed RGBA, as the document keeps them.
 */
internal class ViralLook(
    val name: Int,
    val family: String,
    val weight: Int,
    val color: String,
    val stroke: String?,
    val strokeWidth: Double,
    val shadow: Boolean,
    val size: Double,
    val preset: Int,
    val active: Long,
    val palette: List<Long>,
    val duration: Double,
    val intensity: Double,
    val upper: Boolean,
) {
    /** The look written over a caption's own [text] and its word [timing]. */
    fun dress(text: JSONObject, timing: JSONObject) {
        text.put("fontFamily", family).put("fontWeight", weight).put("fontSize", size).put("color", color)
            .put("gradient", "").put("background", "").put("shadow", shadow).put("italic", false)
            .put("strokeWidth", if (stroke == null) 0.0 else strokeWidth).put("strokeColor", stroke ?: "#000000")
            .put("textCase", if (upper) "upper" else "original").put("maxWidth", 0.88).put("lineHeight", 1.15)
        timing.put("preset", preset).put("active", active).put("intensity", intensity).put("duration", duration)
        paint(timing, palette)
    }
}

/** The colours the words take in turn; none is the one word colour. */
internal fun paint(timing: JSONObject, palette: List<Long>) {
    if (palette.isEmpty()) timing.remove("palette") else timing.put("palette", JSONArray(palette))
}

internal fun paletteOf(timing: JSONObject): List<Long> =
    timing.optJSONArray("palette")?.let { a -> (0 until a.length()).map { a.getLong(it) } }.orEmpty()

/** The colour sets offered for the words of any style. */
internal val WORD_PALETTES = listOf(
    emptyList(),
    listOf(0xffe600ffL, 0x36ff5effL, 0xff3b30ffL),
    listOf(0xff4ecdffL, 0x00e5ffffL, 0xffe600ffL, 0x7cff4effL),
    listOf(0xff9ad5ffL, 0xffe08affL, 0xa8e6ffffL),
    listOf(0x00f0ffffL, 0xff2bd6ffL, 0x9dff00ffL),
    listOf(0xff7a00ffL, 0xffd000ffL),
    listOf(0x009c3bffL, 0xffdf00ffL, 0x2f6bffffL),
)

internal val VIRAL_LOOKS = listOf(
    ViralLook(R.string.viral_viral, "Montserrat", 900, "#ffffff", "#000000", 0.007, true, 0.046, 2, 0xffe600ffL, listOf(), 0.18, 1.0, true),
    ViralLook(R.string.viral_impact, "Anton", 400, "#ffffff", "#000000", 0.007, true, 0.058, 21, 0xffe600ffL, listOf(0xffe600ffL, 0x36ff5effL, 0xff3b30ffL), 0.16, 1.0, true),
    ViralLook(R.string.viral_party, "Londrina Solid", 900, "#ffffff", "#1b0038", 0.008, true, 0.058, 15, 0xff4ecdffL, listOf(0xff4ecdffL, 0x00e5ffffL, 0xffe600ffL, 0x7cff4effL), 0.22, 1.0, true),
    ViralLook(R.string.viral_comic, "Bangers", 400, "#ffffff", "#000000", 0.008, true, 0.06, 13, 0xffd60affL, listOf(0xffd60affL, 0xff5a36ffL, 0x4ed8ffffL), 0.18, 1.2, true),
    ViralLook(R.string.viral_rainbow, "Montserrat", 900, "#ffffff", "#000000", 0.007, false, 0.048, 18, 0xffffffffL, listOf(), 0.18, 1.0, true),
    ViralLook(R.string.viral_fire, "Black Ops One", 400, "#ffffff", "#2a0500", 0.006, false, 0.05, 17, 0xffd23cffL, listOf(), 0.18, 1.1, true),
    ViralLook(R.string.viral_neon, "Secular One", 400, "#ffffff", null, 0.0, false, 0.05, 3, 0x00f0ffffL, listOf(0x00f0ffffL, 0xff2bd6ffL, 0x9dff00ffL), 0.18, 1.6, false),
    ViralLook(R.string.viral_glitch, "Archivo Black", 400, "#ffffff", "#000000", 0.004, false, 0.046, 16, 0xffffffffL, listOf(), 0.24, 1.0, true),
    ViralLook(R.string.viral_marker, "Archivo Black", 400, "#ffffff", null, 0.0, true, 0.044, 20, 0xff2d95ffL, listOf(0xff2d95ffL, 0x7a3cffffL, 0x00a8ffffL), 0.16, 1.0, false),
    ViralLook(R.string.viral_box, "Montserrat", 900, "#ffffff", null, 0.0, true, 0.044, 4, 0x7a3cffffL, listOf(0x7a3cffffL, 0xff2d55ffL, 0x00a86bffL), 0.18, 1.0, true),
    ViralLook(R.string.viral_wave, "Lobster", 400, "#ffffff", "#8a1c5b", 0.006, true, 0.056, 14, 0xff9ad5ffL, listOf(0xff9ad5ffL, 0xffe08affL, 0xa8e6ffffL), 0.24, 1.0, false),
    ViralLook(R.string.viral_arcade, "Pixelify Sans", 700, "#ffffff", "#000000", 0.006, false, 0.052, 13, 0x69f0aeffL, listOf(0x69f0aeffL, 0xff5cf4ffL, 0xffe14dffL), 0.16, 1.0, true),
    ViralLook(R.string.viral_typed, "Google Sans Code", 700, "#e8ffe8", "#001a08", 0.004, false, 0.04, 19, 0x39ff6affL, listOf(), 0.18, 1.0, false),
    ViralLook(R.string.viral_scribble, "Permanent Marker", 400, "#ffffff", "#000000", 0.006, true, 0.05, 15, 0xffe600ffL, listOf(0xffe600ffL, 0xff6b6bffL), 0.24, 1.2, false),
    ViralLook(R.string.viral_giant, "Anton", 400, "#ffffff", "#000000", 0.008, true, 0.085, 8, 0xffffffffL, listOf(), 0.18, 1.0, true),
    ViralLook(R.string.viral_gradient, "Montserrat", 900, "#ffffff", "#000000", 0.005, false, 0.046, 10, 0xff3cacffL, listOf(), 0.18, 1.0, false),
    ViralLook(R.string.viral_podcast, "Inter", 700, "#ffffff", null, 0.0, true, 0.04, 5, 0xff5a1fffL, listOf(), 0.18, 1.0, false),
    ViralLook(R.string.viral_cinema, "DM Serif Display", 400, "#fff4dc", null, 0.0, true, 0.048, 9, 0xffffffffL, listOf(), 0.34, 1.0, false),
    ViralLook(R.string.viral_pulse, "Montserrat", 900, "#ffffff", "#000000", 0.008, true, 0.05, 22, 0xffe600ffL, listOf(), 0.2, 1.0, true),
    ViralLook(R.string.viral_jump, "Bangers", 400, "#ffffff", "#000000", 0.006, true, 0.06, 23, 0x36ff5effL, listOf(0x36ff5effL, 0xffe600ffL, 0x4ed8ffffL), 0.22, 1.0, true),
    ViralLook(R.string.viral_pop, "Anton", 400, "#ffffff", "#000000", 0.008, true, 0.056, 24, 0xff5a36ffL, listOf(0xff5a36ffL, 0xffd60affL), 0.18, 1.0, true),
)
