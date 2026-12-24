package io.github.artcraftandroid.capcraft.ui.editor.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.artcraftandroid.capcraft.R
import io.github.artcraftandroid.capcraft.ui.Area
import io.github.artcraftandroid.capcraft.ui.Glyph
import io.github.artcraftandroid.capcraft.ui.LucideIcons
import io.github.artcraftandroid.capcraft.ui.Motion
import io.github.artcraftandroid.capcraft.ui.Palette
import io.github.artcraftandroid.capcraft.ui.Space
import io.github.artcraftandroid.capcraft.ui.Type
import io.github.artcraftandroid.capcraft.ui.editor.EditorMetrics
import io.github.artcraftandroid.capcraft.ui.editor.EditorViewModel
import io.github.artcraftandroid.capcraft.ui.press
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import org.json.JSONObject

// ── The models ──

/** What the library's tabs sort by. A model is in one of them, and all are under "Todos". */
internal enum class CaptionFamily(val label: Int) {
    VIRAL(R.string.legenda_family_viral),
    JUMP(R.string.legenda_family_jump),
    KARAOKE(R.string.legenda_family_karaoke),
    NEON(R.string.legenda_family_neon),
    FUN(R.string.legenda_family_fun),
    CLASSIC(R.string.legenda_family_classic),
}

/** How much of a caption a model changes, said over each group of the grid. */
internal enum class ModelKind(val label: Int) {
    WHOLE(R.string.legenda_kind_whole),
    MOVE(R.string.legenda_kind_move),
    LOOK(R.string.legenda_kind_look),
}

/** A plain look for captions: fill, outline, plate and shadow, and a face. It leaves how the words move alone. */
internal class CaptionLook(
    val name: Int,
    val color: String = "#ffffff",
    val stroke: String? = null,
    val plate: String? = null,
    val shadow: Boolean = false,
    val family: String? = null,
    val weight: Int = 700,
) {
    fun dress(text: JSONObject) {
        text.put("color", color)
        if (stroke != null) {
            text.put("strokeWidth", 0.004)
            text.put("strokeColor", stroke)
        } else {
            text.put("strokeWidth", 0.0)
        }
        text.put("background", plate ?: "")
        text.put("shadow", shadow)
        family?.let { text.put("fontFamily", it) }
        text.put("fontWeight", weight)
    }

    /** Whether [text] wears it; a look that names no face goes with any. */
    fun worn(text: JSONObject): Boolean {
        val outlined = text.optDouble("strokeWidth", 0.0) > 0.0
        return text.optString("color").equals(color, true) && outlined == (stroke != null) &&
            (stroke == null || text.optString("strokeColor").equals(stroke, true)) &&
            text.optString("background").equals(plate.orEmpty(), true) && text.optBoolean("shadow") == shadow &&
            (family == null || text.optString("fontFamily") == family)
    }
}

internal val CAPTION_LOOKS = listOf(
    CaptionLook(R.string.caption_style_default),
    CaptionLook(R.string.caption_style_outline, stroke = "#000000"),
    CaptionLook(R.string.caption_style_yellow, color = "#ffd60a", stroke = "#000000", family = "Montserrat", weight = 900),
    CaptionLook(R.string.caption_style_boxed, plate = "#000000"),
    CaptionLook(R.string.caption_style_pink, plate = "#ff2d55"),
    CaptionLook(R.string.caption_style_bold, shadow = true, family = "Anton", weight = 400),
    CaptionLook(R.string.caption_style_clean, color = "#000000", plate = "#ffffff"),
    CaptionLook(R.string.caption_style_soft, shadow = true, family = "Montserrat", weight = 700),
)

/** One card of the library: exactly one of [viral], [preset] and [look], by its [kind]. */
internal class CaptionModel(
    val key: String,
    val name: Int,
    val family: CaptionFamily,
    val kind: ModelKind,
    val viral: ViralLook? = null,
    val preset: Int = 0,
    val look: CaptionLook? = null,
) {
    fun dress(text: JSONObject, timing: JSONObject) {
        when (kind) {
            ModelKind.WHOLE -> viral!!.dress(text, timing)
            ModelKind.MOVE -> timing.put("preset", preset)
            ModelKind.LOOK -> look!!.dress(text)
        }
    }

    /** Whether it writes the words' animation too, or only the letters' look. */
    val timed: Boolean get() = kind != ModelKind.LOOK
}

private val VIRAL_FAMILIES = mapOf(
    R.string.viral_viral to CaptionFamily.VIRAL,
    R.string.viral_impact to CaptionFamily.VIRAL,
    R.string.viral_party to CaptionFamily.FUN,
    R.string.viral_comic to CaptionFamily.FUN,
    R.string.viral_rainbow to CaptionFamily.NEON,
    R.string.viral_fire to CaptionFamily.NEON,
    R.string.viral_neon to CaptionFamily.NEON,
    R.string.viral_glitch to CaptionFamily.NEON,
    R.string.viral_marker to CaptionFamily.KARAOKE,
    R.string.viral_box to CaptionFamily.VIRAL,
    R.string.viral_wave to CaptionFamily.FUN,
    R.string.viral_arcade to CaptionFamily.FUN,
    R.string.viral_typed to CaptionFamily.KARAOKE,
    R.string.viral_scribble to CaptionFamily.FUN,
    R.string.viral_giant to CaptionFamily.VIRAL,
    R.string.viral_gradient to CaptionFamily.KARAOKE,
    R.string.viral_podcast to CaptionFamily.KARAOKE,
    R.string.viral_cinema to CaptionFamily.CLASSIC,
    R.string.viral_pulse to CaptionFamily.JUMP,
    R.string.viral_jump to CaptionFamily.JUMP,
    R.string.viral_pop to CaptionFamily.JUMP,
)

/** The family of each of the caption shader's styles, by its number: [CAPTION_MOVES] in the same order. */
private val MOVE_FAMILIES = listOf(
    CaptionFamily.CLASSIC, CaptionFamily.KARAOKE, CaptionFamily.VIRAL, CaptionFamily.NEON, CaptionFamily.VIRAL,
    CaptionFamily.KARAOKE, CaptionFamily.CLASSIC, CaptionFamily.VIRAL, CaptionFamily.VIRAL, CaptionFamily.CLASSIC,
    CaptionFamily.NEON, CaptionFamily.VIRAL, CaptionFamily.KARAOKE, CaptionFamily.FUN, CaptionFamily.FUN,
    CaptionFamily.FUN, CaptionFamily.NEON, CaptionFamily.NEON, CaptionFamily.NEON, CaptionFamily.KARAOKE,
    CaptionFamily.KARAOKE, CaptionFamily.VIRAL, CaptionFamily.JUMP, CaptionFamily.JUMP, CaptionFamily.JUMP,
)

/** Every look a caption can take: the viral ones, the word animations and the plain looks. */
internal val CAPTION_MODELS: List<CaptionModel> =
    VIRAL_LOOKS.mapIndexed { i, l -> CaptionModel("viral-$i", l.name, VIRAL_FAMILIES.getValue(l.name), ModelKind.WHOLE, viral = l, preset = l.preset) } +
        CAPTION_MOVES.mapIndexed { i, name -> CaptionModel("move-$i", name, MOVE_FAMILIES[i], ModelKind.MOVE, preset = i) } +
        CAPTION_LOOKS.mapIndexed { i, l -> CaptionModel("look-$i", l.name, CaptionFamily.CLASSIC, ModelKind.LOOK, look = l) }

/** The models under a tab: 0 is them all, then a [CaptionFamily] each. */
internal fun modelsUnder(tab: Int): List<CaptionModel> =
    CaptionFamily.entries.getOrNull(tab - 1)?.let { family -> CAPTION_MODELS.filter { it.family == family } } ?: CAPTION_MODELS

/** The one model a caption's [text] is wearing: a whole look first, then how its words move, then a plain look. */
internal fun wornModel(text: JSONObject): CaptionModel {
    val timing = text.optJSONObject("caption")
    val preset = timing?.optInt("preset") ?: 0
    if (timing != null) {
        CAPTION_MODELS.firstOrNull { m ->
            val look = m.viral ?: return@firstOrNull false
            look.preset == preset && look.family == text.optString("fontFamily") && look.active == timing.optLong("active") &&
                look.color.equals(text.optString("color"), true)
        }?.let { return it }
    }
    if (preset == 0) CAPTION_MODELS.firstOrNull { it.look?.worn(text) == true }?.let { return it }
    return CAPTION_MODELS.first { it.kind == ModelKind.MOVE && it.preset == (preset.takeIf { p -> p in CAPTION_MOVES.indices } ?: 0) }
}

/** [model] put on the captions [ids], in one step. */
internal fun wear(vm: EditorViewModel, model: CaptionModel, ids: List<String>) =
    update(vm, ids, model.timed) { text, timing, _ -> model.dress(text, timing) }

// ── The sample ──

/** What a card draws its sample words in. */
internal class DemoStyle(
    val family: String?,
    val weight: Int,
    val color: Color,
    val stroke: Color?,
    /** The outline's width against the letters' size, as the engine draws it. */
    val strokeEm: Float,
    val shadow: Boolean,
    val plate: Color?,
    val upper: Boolean,
    val preset: Int,
    val ink: Color,
    val palette: List<Long>,
    /** How far the words move, as the caption has it. */
    val motion: Float = 1f,
)

/** `#rrggbb` as the document writes it, with or without its opacity (which it writes last). */
private fun hexInk(hex: String?): Color? {
    val digits = hex?.removePrefix("#") ?: return null
    val rgb = digits.take(6).toLongOrNull(16)?.takeIf { digits.length >= 6 } ?: return null
    val alpha = if (digits.length >= 8) digits.substring(6, 8).toLongOrNull(16) ?: 0xFF else 0xFF
    return Color((alpha shl 24) or rgb)
}

/** How [model] will look on a caption whose text is [text] now, or on a new one (null). */
internal fun demoOf(model: CaptionModel, text: JSONObject?): DemoStyle {
    val motion = text?.optJSONObject("caption")?.optDouble("motion", 1.0)?.toFloat() ?: 1f
    model.viral?.let { l ->
        return DemoStyle(
            l.family, l.weight, hexInk(l.color) ?: Color.White, hexInk(l.stroke), (l.strokeWidth / l.size).toFloat(),
            l.shadow, null, l.upper, l.preset, colourOf(l.active), l.palette, motion,
        )
    }
    val family = text?.optString("fontFamily")?.trim('"')?.takeIf { it.isNotEmpty() }
    model.look?.let { l ->
        return DemoStyle(l.family ?: family, l.weight, hexInk(l.color) ?: Color.White, hexInk(l.stroke), 0.09f, l.shadow, hexInk(l.plate), false, 0, Color.White, emptyList())
    }
    // the words move in the letters the caption has
    val timing = text?.optJSONObject("caption")
    val width = text?.optDouble("strokeWidth", 0.0) ?: 0.0
    val size = (text?.optDouble("fontSize", 0.05) ?: 0.05).coerceAtLeast(0.01)
    return DemoStyle(
        family, text?.optInt("fontWeight", 700) ?: 700, hexInk(text?.optString("color")) ?: Color.White,
        if (width > 0) hexInk(text?.optString("strokeColor")) else null, (width / size).toFloat().coerceAtMost(0.2f),
        text?.optBoolean("shadow") == true, hexInk(text?.optString("background")), text?.optString("textCase") == "upper",
        model.preset, colourOf(timing?.optLong("active", DEFAULT_INK) ?: DEFAULT_INK), timing?.let(::paletteOf).orEmpty(), motion,
    )
}

private const val DEFAULT_INK = 0xffda38ffL

/** Seconds a sample takes over its three words. */
private const val DEMO_ROUND = 2.1f

/** Where a sample stands when nothing moves: the middle word lit, its entrance done. */
private const val DEMO_REST = 1.6f

/**
 * The one clock every sample on the screen reads, 0 to 3 over the three words. It is read only while
 * drawing, so a tick redraws the cards in sight and composes nothing. [still] puts it at rest (the
 * lightest phones, and while the video plays); [held] stops it where it is, while a finger scrolls.
 */
@Composable
internal fun rememberDemoClock(still: Boolean, held: Boolean): State<Float> {
    val phase = remember { mutableFloatStateOf(DEMO_REST) }
    LaunchedEffect(still, held) {
        // the system's "remove animations" is honoured here by hand: this is no Compose animation
        if (still || currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) {
            phase.floatValue = DEMO_REST
            return@LaunchedEffect
        }
        if (held) return@LaunchedEffect
        val from = phase.floatValue
        val start = withFrameNanos { it }
        while (true) {
            // thirty a second is enough for a sample, and half the drawing
            delay(24)
            withFrameNanos { now -> phase.floatValue = (from + (now - start) / 1e9f * 3f / DEMO_ROUND) % 3f }
        }
    }
    return phase
}

/** A word of the sample measured and in its place. */
private class DemoWord(val layout: TextLayoutResult, val at: Offset)

/**
 * The words of a sample as large as [box] allows, two lines of them, or each alone in the middle
 * when the style shows a word at a time. Measured, not guessed, so no face is cut however wide.
 */
private fun layDemo(measurer: TextMeasurer, words: List<String>, style: TextStyle, box: Size, alone: Boolean, density: androidx.compose.ui.unit.Density): List<DemoWord> {
    fun measure(word: String, px: Float) = measurer.measure(word, style.copy(fontSize = with(density) { px.toSp() }), softWrap = false, maxLines = 1)
    val trial = 48f
    val first = words.map { measure(it, trial) }
    val gap = trial * 0.24f
    val lines = if (alone || words.size < 2) words.indices.map { listOf(it) } else listOf((0 until words.lastIndex).toList(), listOf(words.lastIndex))
    fun wide(line: List<Int>) = line.sumOf { first[it].size.width.toDouble() }.toFloat() + gap * (line.size - 1)
    val tall = first.maxOf { it.size.height }.toFloat()
    val rows = if (alone) 1 else lines.size
    val scale = minOf(box.width * 0.86f / lines.maxOf(::wide), box.height * (if (alone) 0.62f else 0.8f) / (tall * rows))
    val px = (trial * scale).coerceAtLeast(1f)
    val set = words.map { measure(it, px) }
    val high = set.maxOf { it.size.height }.toFloat()
    val placed = arrayOfNulls<DemoWord>(words.size)
    lines.forEachIndexed { row, line ->
        val across = line.sumOf { set[it].size.width.toDouble() }.toFloat() + gap * scale * (line.size - 1)
        var x = (box.width - across) / 2
        val y = if (alone) (box.height - high) / 2 else (box.height - high * rows) / 2 + row * high
        line.forEach { i ->
            placed[i] = DemoWord(set[i], Offset(x, y))
            x += set[i].size.width + gap * scale
        }
    }
    return placed.map { it!! }
}

/** The sample line of a card, moving as the caption shader (capcraft.timed-caption) moves each style. */
@Composable
internal fun DemoWords(demo: DemoStyle, face: FontFamily?, phase: State<Float>, modifier: Modifier = Modifier) {
    val sample = stringResource(R.string.anim_demo)
    val words = remember(sample, demo.upper) { sample.split(" ").map { if (demo.upper) it.uppercase() else it } }
    val measurer = rememberTextMeasurer(cacheSize = 0)
    // black letters with no plate would be lost on the dark card
    val ground = if (demo.color.luminance() < 0.2f && demo.stroke == null && demo.plate == null) DEMO_LIGHT else DEMO_GROUND
    Spacer(
        // the card's name says it; the sample is a picture
        modifier.clearAndSetSemantics {}.drawWithCache {
            val style = TextStyle(fontFamily = face, fontWeight = if (face == null) FontWeight(demo.weight.coerceIn(100, 900)) else null)
            val placed = layDemo(measurer, words, style, size, alone = demo.preset == 8, density = this)
            onDrawBehind {
                drawRect(ground)
                demo.plate?.let { plate ->
                    // the plate goes round the block of words
                    val pad = 5.dp.toPx()
                    val left = placed.minOf { it.at.x }
                    val top = placed.minOf { it.at.y }
                    val right = placed.maxOf { it.at.x + it.layout.size.width }
                    val bottom = placed.maxOf { it.at.y + it.layout.size.height }
                    drawRoundRect(plate, Offset(left - pad, top - pad / 2), Size(right - left + pad * 2, bottom - top + pad), CornerRadius(5.dp.toPx()))
                }
                val now = phase.value
                placed.forEachIndexed { i, word -> drawDemoWord(demo, word, i, now) }
            }
        },
    )
}

/** A grey the black outlines and the bright colours both stand out from. */
private val DEMO_GROUND = Color(0xFF3B3E46)
private val DEMO_LIGHT = Color(0xFFD9DADF)

/** The styles that colour only the word being said. */
private val INKED_NOW = setOf(2, 3, 7, 11, 12, 13, 14, 15, 16, 17, 19, 21, 22, 23, 24)

/** One word at [phase], its colour, box, light and motion as its style has them. */
private fun DrawScope.drawDemoWord(demo: DemoStyle, word: DemoWord, i: Int, phase: Float) {
    val preset = demo.preset
    val now = phase.toInt()
    val current = preset != 0 && now == i
    val said = preset != 0 && i < now
    val future = preset != 0 && i > now
    val visible = when (preset) {
        8 -> current
        9, 13, 19, 21 -> !future
        else -> true
    }
    if (!visible) return
    val within = phase % 1f
    val pulse = sin(within * PI).toFloat()
    val settle = (within / 0.4f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    val ink = if (demo.palette.isEmpty()) demo.ink else colourOf(demo.palette[i % demo.palette.size])
    val color = when {
        preset == 1 && (said || current) -> ink
        preset == 10 && (said || current) -> lerp(ink, Color(ink.blue, ink.red, ink.green), 0.5f + 0.5f * sin((i * 0.5f - phase * 0.6f) * 6.283f))
        preset == 18 && (said || current) -> Color.hsv(((i * 0.33f + phase * 0.25f) * 360f).mod(360f), 0.75f, 1f)
        current && preset in INKED_NOW -> ink
        else -> demo.color
    }
    val alpha = when {
        preset == 6 && future -> 0.35f
        preset == 6 && current -> 0.35f + 0.65f * settle
        preset == 9 && current -> (0.2f + settle).coerceAtMost(1f)
        else -> 1f
    }
    val em = word.layout.layoutInput.style.fontSize.toPx()
    var scale = 1f
    var turn = 0f
    var dx = 0f
    var dy = 0f
    if (current) when (preset) {
        2 -> scale = 1f + 0.18f * pulse
        6 -> dy = em * 0.4f * (1f - settle)
        7 -> { scale = 1f + 0.18f * pulse; dy = -em * 0.3f * pulse }
        9 -> scale = 1f + 0.10f * (1f - settle)
        11 -> { scale = 1f + 0.32f * pulse; dx = em * 0.1f * pulse * sin(24f * within) }
        13 -> { val k = settle - 1f; scale = (1f + 2.7f * k * k * k + 1.7f * k * k).coerceAtLeast(0.05f) }
        14 -> dy = em * 0.25f * sin(within * 18f)
        15 -> { turn = 14f * (1f - settle) * cos(within * 20f); scale = 1f + 0.14f * settle }
        21 -> scale = 1f + 1.1f * (1f - settle)
        22 -> scale = 1f + 0.4f * sin((within / 0.6f).coerceAtMost(1f) * PI).toFloat()
        23 -> {
            val arc = sin((within / 0.6f).coerceAtMost(1f) * PI).toFloat()
            scale = 1f + 0.22f * arc
            dy = -em * 0.45f * arc
        }
        24 -> scale = 1f + 0.24f * settle + 0.26f * sin((within / 0.4f).coerceAtMost(1f) * PI).toFloat()
    }
    scale = (1f + (scale - 1f) * demo.motion).coerceAtLeast(0.05f)
    turn *= demo.motion
    dx *= demo.motion
    dy *= demo.motion
    val w = word.layout.size.width.toFloat()
    val h = word.layout.size.height.toFloat()
    val middle = Offset(word.at.x + w / 2, word.at.y + h / 2)
    withTransform({
        translate(dx, dy)
        if (turn != 0f) rotate(turn, middle)
        if (scale != 1f) scale(scale, scale, middle)
    }) {
        val pad = em * 0.12f
        when {
            current && preset == 4 || (said || current) && preset == 20 ->
                drawRect(ink, Offset(word.at.x - pad, word.at.y + h * 0.06f), Size(w + pad * 2, h * 0.88f))
            current && preset == 5 ->
                drawRoundRect(ink.copy(alpha = 0.9f * settle), Offset(word.at.x - pad * 1.6f, word.at.y), Size(w + pad * 3.2f, h), CornerRadius(h / 2))
        }
        val light = when {
            !current -> null
            preset == 3 -> Shadow(ink, Offset.Zero, em * 0.6f)
            preset == 17 -> Shadow(Color(0xffff5a00), Offset(0f, -em * (0.3f + 0.15f * pulse)), em * 0.5f)
            preset == 16 -> Shadow(Color(0xffff0073), Offset(em * if ((phase * 12).toInt() % 2 == 0) 0.12f else -0.12f, 0f), 0.1f)
            else -> null
        }
        val cast = if (demo.shadow) Shadow(Color(0xB3000000), Offset(em * 0.05f, em * 0.08f), em * 0.12f) else null
        val letters: DrawScope.() -> Unit = {
            // light under the outline, the outline under the fill, as the engine paints them. The layout keeps
            // the last way it was drawn, so the fill is asked for by name or it would be one more outline
            if (light != null && demo.stroke != null) drawText(word.layout, color, word.at, alpha, light, drawStyle = Fill)
            if (demo.stroke != null && demo.strokeEm > 0f) {
                drawText(word.layout, demo.stroke, word.at, alpha, cast, drawStyle = Stroke(em * demo.strokeEm * 2f, join = StrokeJoin.Round))
            }
            drawText(
                word.layout, color, word.at, alpha, if (demo.stroke == null) light ?: cast ?: Shadow.None else Shadow.None,
                if (current && preset == 12) TextDecoration.Underline else TextDecoration.None,
                Fill,
            )
        }
        if (current && preset == 19) {
            // typed letter by letter
            val length = word.layout.layoutInput.text.length
            val shown = ((length * within * 1.5f).toInt() + 1).coerceAtMost(length)
            clipRect(word.at.x - em, word.at.y - em, word.at.x + word.layout.getHorizontalPosition(shown, true), word.at.y + h + em) { letters() }
        } else {
            letters()
        }
    }
}

// ── The library ──

/** One model as a card: the sample over its name. */
@Composable
internal fun ModelCard(model: CaptionModel, text: JSONObject?, selected: Boolean, faces: CaptionFaces, phase: State<Float>, onClick: () -> Unit) {
    // only a style that moves the caption's own letters depends on them
    val demo = remember(model, if (model.viral == null) text else text?.optJSONObject("caption")?.optDouble("motion", 1.0)) { demoOf(model, text) }
    GridTile(stringResource(model.name), selected, onClick, accent = Area.CAPTION.color, ratio = 1.55f) {
        DemoWords(demo, faces.of(demo.family, demo.weight), phase, Modifier.fillMaxSize())
    }
}

/** The engine's faces for drawing samples: the heaviest of a family for bold words, the plain one for the rest. */
internal class CaptionFaces(private val plain: Map<String, FontFamily?>, private val heavy: Map<String, FontFamily>) {
    fun of(family: String?, weight: Int): FontFamily? = if (weight >= 600) heavy[family] ?: plain[family] else plain[family] ?: heavy[family]
}

@Composable
internal fun rememberCaptionFaces(): CaptionFaces {
    val plain = rememberFontFaces()
    val heavy = rememberHeavyFaces()
    return remember(plain, heavy) { CaptionFaces(plain.toMap(), heavy) }
}

/**
 * Every caption model in one grid, two across, under the families' tabs. [text] is the caption being
 * dressed; the card it wears is ringed, and in sight when the library opens.
 */
@Composable
internal fun CaptionLibrary(vm: EditorViewModel, text: JSONObject, modifier: Modifier = Modifier, onPick: (CaptionModel) -> Unit) {
    val faces = rememberCaptionFaces()
    var tab by remember { mutableIntStateOf(0) }
    val worn = remember(text) { wornModel(text).key }
    // the tap shows at once, before the edit comes back; an undo or another change then has its say
    var picked by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(worn) { if (picked != worn) picked = null }
    val chosen = picked ?: worn
    Column(modifier.fillMaxWidth()) {
        Tabs(listOf(stringResource(R.string.legenda_family_all)) + CaptionFamily.entries.map { stringResource(it.label) }, tab, Area.CAPTION.color) { tab = it }
        key(tab) {
            // the models by what they change, each group under its heading
            val groups = remember { modelsUnder(tab).groupBy { it.kind }.toList() }
            val start = remember {
                var at = 0
                var found = 0
                groups.forEach { (_, models) ->
                    at++
                    models.forEach { if (it.key == chosen) found = at; at++ }
                }
                // a row above it stays in sight, for where it is to be clear
                (found - 2).coerceAtLeast(0)
            }
            val grid = rememberLazyGridState(start)
            val phase = rememberDemoClock(still = Motion.calm || vm.playing, held = grid.isScrollInProgress)
            LazyVerticalGrid(
                columns = GridCells.Adaptive(140.dp),
                state = grid,
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = Space.m, end = Space.m, bottom = Space.l),
                verticalArrangement = Arrangement.spacedBy(Space.m),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                groups.forEach { (kind, models) ->
                    item(key = kind, span = { GridItemSpan(maxLineSpan) }, contentType = "heading") { Heading(stringResource(kind.label)) }
                    items(models, key = { it.key }, contentType = { "model" }) { model ->
                        ModelCard(model, text, model.key == chosen, faces, phase) {
                            picked = model.key
                            onPick(model)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Caption templates: the library and, in a tab of its own, what is adjusted after choosing. Both act
 * on every caption, or on the one named at the top.
 */
@Composable
fun CaptionTemplatesPanel(vm: EditorViewModel) {
    val ids = remember(vm.timeline?.revision) { captionIds(vm) }
    if (ids.isEmpty()) {
        PanelFrame(stringResource(R.string.caption_templates), vm) {
            Text(stringResource(R.string.caption_templates_empty), style = Type.Body.copy(color = Palette.TextSecondary), modifier = Modifier.padding(Space.xl))
        }
        return
    }
    var id by remember { mutableStateOf(vm.selected?.takeIf { it in ids } ?: ids.first()) }
    if (id !in ids) id = ids.first()
    val text = remember(id, vm.timeline?.revision) { vm.clipJson(id)?.optJSONObject("text") } ?: return
    var all by remember { mutableStateOf(true) }
    var tab by remember { mutableIntStateOf(0) }
    val height = maxOf(vm.timelineHeight + EditorMetrics.DockHeight, (vm.areaHeight + EditorMetrics.DockHeight) * 0.6f)
    PanelFrame(stringResource(R.string.caption_templates), vm, height = height, titleOnTop = true, header = {
        Tabs(listOf(stringResource(R.string.caption_templates), stringResource(R.string.anim_tuning)), tab, Area.CAPTION.color) { tab = it }
    }) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.s), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).press { id = ids[(ids.indexOf(id) + ids.size - 1) % ids.size] }, contentAlignment = Alignment.Center) {
                Glyph(LucideIcons.ChevronLeft, Palette.DockText, size = 20.dp, description = stringResource(R.string.legenda_previous))
            }
            Text(text.optString("content"), style = Type.Small.copy(color = Palette.Text), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Box(Modifier.size(44.dp).press { id = ids[(ids.indexOf(id) + 1) % ids.size] }, contentAlignment = Alignment.Center) {
                Glyph(LucideIcons.ChevronRight, Palette.DockText, size = 20.dp, description = stringResource(R.string.legenda_next))
            }
            CheckRow(stringResource(R.string.anim_all), all, Modifier.padding(start = Space.xs)) { all = it }
        }
        LongCaption(text)
        val targets = if (all) ids else listOf(id)
        if (tab == 0) {
            CaptionLibrary(vm, text, Modifier.weight(1f)) { wear(vm, it, targets) }
        } else {
            CaptionCustom(vm, id, text, Modifier.weight(1f)) { only, edit -> update(vm, if (only) listOf(id) else targets, change = edit) }
        }
    }
}

/** Says why a caption stands still: the shader lights six words at the most. */
@Composable
internal fun LongCaption(text: JSONObject) {
    if (captionWords(text).size <= 6) return
    Text(stringResource(R.string.anim_long), style = Type.Small.copy(color = Area.CAPTION.color), modifier = Modifier.padding(horizontal = Space.l, vertical = Space.xs))
}
