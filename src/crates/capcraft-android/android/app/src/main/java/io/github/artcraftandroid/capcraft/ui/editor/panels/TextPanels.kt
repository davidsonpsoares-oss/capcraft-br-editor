package io.github.artcraftandroid.capcraft.ui.editor.panels

import android.graphics.Typeface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.artcraftandroid.capcraft.R
import io.github.artcraftandroid.capcraft.engine.Threads
import io.github.artcraftandroid.capcraft.ui.Area
import io.github.artcraftandroid.capcraft.ui.Corner
import io.github.artcraftandroid.capcraft.ui.Glyph
import io.github.artcraftandroid.capcraft.ui.LucideIcons
import io.github.artcraftandroid.capcraft.ui.Palette
import io.github.artcraftandroid.capcraft.ui.Space
import io.github.artcraftandroid.capcraft.ui.Surface
import io.github.artcraftandroid.capcraft.ui.Type
import io.github.artcraftandroid.capcraft.ui.editor.EditorMetrics
import io.github.artcraftandroid.capcraft.ui.editor.EditorViewModel
import io.github.artcraftandroid.capcraft.ui.press
import io.github.artcraftandroid.capcraft.ui.tr
import io.github.artcraftandroid.capcraft.ui.translate
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** The fonts the engine draws titles in. */
val FONTS = listOf(
    "Inter", "Montserrat", "Hanken Grotesk", "Space Grotesk", "Anton", "Bebas Neue", "Archivo Black",
    "Abril Fatface", "DM Serif Display", "Lobster", "Pacifico", "Permanent Marker", "Caveat Brush",
    "Bangers", "Staatliches", "Secular One", "Hammersmith One", "Londrina Solid", "Black Ops One",
    "Pixelify Sans", "Rubik Scribble", "Shadows Into Light Two", "Emilys Candy", "Frijole", "Mystery Quest",
    "Atomic Age", "Germania One", "Bungee Hairline", "Zen Tokyo Zoo", "Kosugi Maru",
    "Poppins", "Lilita One", "Titan One",
)

/** The kinds the Fonts tab sorts the families into, the first showing them all. */
private val FONT_KINDS = listOf("All", "Clean", "Bold", "Script", "Serif", "Fun")

/** Which kind each bundled family is shown under, besides All. */
private val FONT_KIND = mapOf(
    "Inter" to "Clean", "Montserrat" to "Clean", "Hanken Grotesk" to "Clean", "Space Grotesk" to "Clean", "Kosugi Maru" to "Clean",
    "Anton" to "Bold", "Bebas Neue" to "Bold", "Archivo Black" to "Bold", "Staatliches" to "Bold", "Secular One" to "Bold",
    "Hammersmith One" to "Bold", "Londrina Solid" to "Bold", "Black Ops One" to "Bold", "Germania One" to "Bold", "Poppins" to "Bold",
    "Lilita One" to "Fun", "Titan One" to "Fun",
    "Lobster" to "Script", "Pacifico" to "Script", "Caveat Brush" to "Script", "Shadows Into Light Two" to "Script", "Permanent Marker" to "Script",
    "Abril Fatface" to "Serif", "DM Serif Display" to "Serif", "Atomic Age" to "Serif",
    "Bangers" to "Fun", "Pixelify Sans" to "Fun", "Rubik Scribble" to "Fun", "Emilys Candy" to "Fun", "Frijole" to "Fun",
    "Mystery Quest" to "Fun", "Bungee Hairline" to "Fun", "Zen Tokyo Zoo" to "Fun",
)

/** The engine's font families, each with a Compose font made from its file (null until loaded). */
@Composable
fun rememberFontFaces(): List<Pair<String, androidx.compose.ui.text.font.FontFamily?>> {
    val faces by androidx.compose.runtime.produceState(FontFaceCache.list) {
        if (FontFaceCache.list.isNotEmpty()) return@produceState
        value = withContext(Threads.thumbnails) {
            runCatching {
                io.github.artcraftandroid.capcraft.core.fontFaces().map { face ->
                    face.family to runCatching {
                        androidx.compose.ui.text.font.FontFamily(
                            androidx.compose.ui.text.font.Typeface(android.graphics.Typeface.createFromFile(face.path)),
                        )
                    }.getOrNull()
                }
            }.getOrDefault(FONTS.map { it to null })
        }.also { FontFaceCache.list = it }
    }
    return faces
}

/** What a font file can be offered as by the phone's file picker. */
private val FONT_TYPES = arrayOf(
    "font/ttf", "font/otf", "font/sfnt", "application/x-font-ttf", "application/x-font-otf",
    "application/font-sfnt", "application/vnd.ms-opentype", "application/octet-stream",
)

/** The fonts added to this project, each with its face for drawing its name; read again after an edit, off the main thread. */
@Composable
private fun rememberProjectFaces(vm: EditorViewModel): List<Pair<String, androidx.compose.ui.text.font.FontFamily?>> {
    var faces by remember { mutableStateOf<List<Pair<String, androidx.compose.ui.text.font.FontFamily?>>>(emptyList()) }
    LaunchedEffect(vm.timeline?.revision) {
        val known = faces.toMap()
        val now = withContext(Threads.thumbnails) {
            runCatching { vm.session?.projectFonts() }.getOrNull().orEmpty().map { face ->
                face.family to (known[face.family] ?: runCatching {
                    androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Typeface(android.graphics.Typeface.createFromFile(face.path)))
                }.getOrNull())
            }
        }
        now.distinctBy { it.first }.let { if (it != faces) faces = it }
    }
    return faces
}

/** Each family in its heaviest face, for the samples of the caption looks set in it. */
@Composable
internal fun rememberHeavyFaces(): Map<String, androidx.compose.ui.text.font.FontFamily> {
    val faces by androidx.compose.runtime.produceState(FontFaceCache.heavy) {
        if (FontFaceCache.heavy.isNotEmpty()) return@produceState
        value = withContext(Threads.thumbnails) {
            runCatching {
                io.github.artcraftandroid.capcraft.core.fontFaces().mapNotNull { face ->
                    runCatching {
                        face.family to androidx.compose.ui.text.font.FontFamily(
                            androidx.compose.ui.text.font.Typeface(android.graphics.Typeface.createFromFile(face.heavy)),
                        )
                    }.getOrNull()
                }.toMap()
            }.getOrDefault(emptyMap())
        }.also { FontFaceCache.heavy = it }
    }
    return faces
}

private object FontFaceCache {
    @Volatile var heavy: Map<String, androidx.compose.ui.text.font.FontFamily> = emptyMap()
    @Volatile var list: List<Pair<String, androidx.compose.ui.text.font.FontFamily?>> = emptyList()
}

/**
 * Colour swatches for text, strokes and backgrounds: the greys from white to black, then each hue
 * round the wheel in four shades from pale to deep, as a long palette to scroll.
 */
val SWATCHES: List<String> = buildList {
    addAll(listOf("#ffffff", "#d1d1d6", "#8e8e93", "#48484a", "#000000"))
    // hue in degrees and saturation, for each family
    val families = listOf(0f to 0.9f, 25f to 0.95f, 48f to 0.95f, 90f to 0.75f, 140f to 0.7f, 175f to 0.8f, 200f to 0.9f, 220f to 0.9f, 255f to 0.75f, 280f to 0.8f, 320f to 0.8f, 30f to 0.45f)
    for ((hue, saturation) in families) {
        for (lightness in listOf(0.85f, 0.68f, 0.52f, 0.36f)) add(hslHex(hue, saturation, lightness))
    }
}

/** `#rrggbb` for a hue in degrees and a saturation and lightness in 0..1. */
private fun hslHex(h: Float, s: Float, l: Float): String {
    val c = (1 - kotlin.math.abs(2 * l - 1)) * s
    val x = c * (1 - kotlin.math.abs((h / 60f) % 2 - 1))
    val m = l - c / 2
    val (r, g, b) = when {
        h < 60 -> Triple(c, x, 0f)
        h < 120 -> Triple(x, c, 0f)
        h < 180 -> Triple(0f, c, x)
        h < 240 -> Triple(0f, x, c)
        h < 300 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    fun byte(v: Float) = ((v + m).coerceIn(0f, 1f) * 255).toInt()
    return "#%02x%02x%02x".format(byte(r), byte(g), byte(b))
}

private fun color(hex: String): Color = runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color.White)

/** A title's style as the engine holds it, with defaults for a new one. */
private fun styleOf(vm: EditorViewModel, clipId: String?): JSONObject =
    clipId?.let { vm.clipJson(it)?.optJSONObject("text") }
        ?: JSONObject()
            .put("content", "")
            .put("fontFamily", "Inter")
            .put("fontSize", 0.06)
            .put("fontWeight", 700)
            .put("color", "#ffffff")
            .put("shadow", false)

/** The studio's tabs, the same and in the same order for titles and captions. */
internal enum class TextTab(val label: Int) {
    MODELS(R.string.legenda_tab_models),
    FONT(R.string.legenda_tab_font),
    COLOUR(R.string.legenda_tab_colour),
    EDGE(R.string.legenda_tab_edge),
    ANIMATION(R.string.legenda_tab_animation),
    BEHIND(R.string.legenda_tab_behind),
}

/** What the Models tab holds, the first two for captions alone. */
internal enum class ModelPart(val label: Int) {
    CAPTIONS(R.string.legenda_models_caption),
    CUSTOM(R.string.anim_tuning),
    READY(R.string.legenda_models_ready),
    EFFECTS(R.string.legenda_models_effects),
    BUBBLES(R.string.legenda_models_bubbles),
}

internal fun modelParts(caption: Boolean): List<ModelPart> = if (caption) ModelPart.entries else ModelPart.entries.drop(2)

/**
 * Where the number a `Panel.Text` carries opens the studio. The tools still name the tabs of before:
 * 1 Templates, 2 Fonts, 3 Styles, 4 Effects, 5 Animations, 6 Bubbles.
 */
internal fun textPlace(old: Int, caption: Boolean): Pair<TextTab, ModelPart> {
    val first = modelParts(caption).first()
    return when (old) {
        1 -> TextTab.MODELS to first
        2 -> TextTab.FONT to first
        4 -> TextTab.MODELS to ModelPart.EFFECTS
        5 -> TextTab.ANIMATION to first
        6 -> TextTab.MODELS to ModelPart.BUBBLES
        else -> TextTab.COLOUR to first
    }
}

/** The looks on their way to the captions, and the style packages on theirs. */
private val textEdits = LatestEdits()
private val styleEdits = LatestEdits()

/** Adding or editing a title or a caption; another one, or another tool's tab, starts the studio afresh. */
@Composable
fun TextPanel(vm: EditorViewModel, clipId: String?, startTab: Int = 3) =
    androidx.compose.runtime.key(clipId, startTab) { TextStudio(vm, clipId, startTab) }

/**
 * The text studio: the words at the top with the keyboard, and what they look like below. A new
 * title is placed at the playhead with the first letter typed.
 */
@Composable
private fun TextStudio(vm: EditorViewModel, clipId: String?, startTab: Int) {
    var id by remember { mutableStateOf(clipId) }
    var style by remember { mutableStateOf(styleOf(vm, clipId)) }
    var text by remember { mutableStateOf(style.optString("content")) }
    val caption = clipId != null && clipId in vm.captions
    val area = if (caption) Area.CAPTION.color else Area.TEXT.color
    // A new title starts on the models with the keyboard down; one being changed, on the tab the
    // tool that opened it names. No tab is typing: the keyboard has their room.
    val place = remember { textPlace(if (clipId == null) 1 else startTab, caption) }
    var tab by remember { mutableStateOf<TextTab?>(place.first) }
    var part by remember { mutableStateOf(place.second) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    // on a tab the sheet towers over the lower part of the preview
    val body = maxOf(300.dp, vm.areaHeight + EditorMetrics.DockHeight - 277.dp - 120.dp)
    val behind = remember { BehindState(vm) }

    // A new title is made once, with the first letter; what is typed while it is being made
    // goes on it as soon as its id comes back.
    var creating by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<JSONObject?>(null) }
    // a caption's look goes on every caption, as the reference's sheet does unless this is unticked
    var toAll by remember { mutableStateOf(true) }
    /** The clips a change of look is for. */
    fun targets(): List<String> = id?.let { if (caption && toAll) captionIds(vm) else listOf(it) }.orEmpty()

    fun push(next: JSONObject, gesture: String?) {
        style = next
        val target = id
        when {
            target != null && caption && toAll -> {
                // each keeps its own words; one step for them all, put together off the main
                // thread: a document read for every caption at each move of a slider is work
                val ids = captionIds(vm)
                textEdits.send(vm, gesture?.let { listOf(it, target, ids) }, next.toString()) { shared ->
                    val batch = JSONArray()
                    ids.forEach { other ->
                        val look = JSONObject(shared)
                        if (other != target) {
                            val theirs = vm.clipJson(other)?.optJSONObject("text") ?: return@forEach
                            look.put("content", theirs.optString("content"))
                            // and each its own words' times: another's would light them at the wrong moment
                            val timing = theirs.optJSONObject("caption")
                            if (timing == null) look.remove("caption") else look.put("caption", timing)
                        }
                        batch.put(JSONObject().put("op", "updateClip").put("clipId", other).put("patch", JSONObject().put("text", look)))
                    }
                    apply(JSONObject().put("op", "batch").put("commands", batch).toString(), gesture)
                }
            }
            target != null -> vm.patch(target, JSONObject().put("text", next), gesture)
            creating -> pending = next
            next.optString("content").isNotBlank() -> {
                creating = true
                vm.addText(next) { made ->
                    id = made
                    creating = false
                    pending?.let { vm.patch(made, JSONObject().put("text", it), gesture) }
                    pending = null
                }
            }
        }
    }

    fun change(gesture: String?, edit: JSONObject.() -> Unit) {
        val next = JSONObject(style.toString())
        next.edit()
        push(next, gesture)
    }

    /** A change to the words' animation as well as their look: here at once, and on the captions it is for. */
    fun restyle(ids: List<String>, timed: Boolean, edit: CaptionEdit) {
        val made = id ?: return
        val length = (vm.clip(made)?.durationUs ?: 1_000_000L) / 1e6
        style = restyled(JSONObject(style.toString()), length, JSONObject(), timed, edit)
        text = style.optString("content")
        update(vm, ids, timed, edit)
    }

    // favourites: a long press on a template or a font keeps it under the bookmark
    val context = androidx.compose.ui.platform.LocalContext.current
    fun kept(on: Boolean) {
        vm.message = if (on) "Added to favorites" else "Removed from favorites"
    }

    // the words open in a full-screen editor from the field's expand button
    var expanded by remember { mutableStateOf(false) }
    if (expanded) {
        FullTextEditor(text, onBack = { expanded = false }) { words ->
            expanded = false
            text = words
            change(null) { put("content", words) }
        }
    }

    // a font file from the phone, added to the project and set on the title
    val importFont = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importFont(uri) { family -> change(null) { put("fontFamily", family) } }
    }

    fun done() {
        vm.endGesture()
        keyboard?.hide()
        vm.panel = null
    }
    val pull = rememberSheetPull(::done)
    Column(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { translationY = pull.offset.value }
            .clip(Corner.Sheet)
            .background(Surface.Sheet)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .navigationBarsPadding()
            .imePadding(),
    ) {
        SheetHandle(pull)
        Row(Modifier.fillMaxWidth().padding(start = Space.m, end = Space.xs, top = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = text,
                onValueChange = {
                    text = it
                    change("text-typing") { put("content", it) }
                },
                textStyle = Type.Body.copy(fontSize = 16.sp),
                cursorBrush = SolidColor(Palette.Accent),
                maxLines = 4,
                modifier = Modifier
                    .weight(1f)
                    .clip(Corner.Card)
                    .background(Surface.Field)
                    .focusRequester(focus)
                    .onFocusChanged { if (it.isFocused) tab = null },
                decorationBox = { inner ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).padding(start = Space.m, top = 11.dp, bottom = 11.dp)) {
                            if (text.isEmpty()) Text(stringResource(R.string.ui_enter_text), style = Type.Body.copy(fontSize = 16.sp, color = Palette.TextSecondary))
                            inner()
                        }
                        Box(
                            Modifier.size(44.dp).press {
                                keyboard?.hide()
                                expanded = true
                            },
                            contentAlignment = Alignment.Center,
                        ) { Glyph(LucideIcons.Expand, Palette.DockText, size = 18.dp, description = "Expand") }
                    }
                },
            )
            Box(Modifier.size(48.dp).press(onClick = ::done), contentAlignment = Alignment.Center) {
                Box(Modifier.size(32.dp).clip(CircleShape).background(Surface.Field), contentAlignment = Alignment.Center) {
                    Glyph(LucideIcons.Check, Palette.Text, size = 19.dp, description = stringResource(R.string.ui_done))
                }
            }
        }
        Tabs(TextTab.entries.map { stringResource(it.label) }, tab?.ordinal ?: -1, area) {
            tab = TextTab.entries[it]
            keyboard?.hide()
            focusManager.clearFocus()
        }
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(Surface.Line))
        // the look on every caption, on the tabs that set it
        if (caption && tab != null && tab != TextTab.ANIMATION && tab != TextTab.BEHIND) {
            CheckRow(stringResource(R.string.ui_apply_to_all_captions), toAll, Modifier.padding(horizontal = Space.m)) { toAll = it }
        }
        val open = tab
        if (open != null) {
            // the shelves are lazy grids and scroll by themselves; the settings scroll as a column
            Column(Modifier.fillMaxWidth().height(body)) {
                when (open) {
                    TextTab.MODELS -> {
                        val parts = modelParts(caption)
                        Segments(parts.map { stringResource(it.label) }, parts.indexOf(part), area) { part = parts[it] }
                        when (part) {
                            ModelPart.CAPTIONS -> {
                                LongCaption(style)
                                CaptionLibrary(vm, style, Modifier.weight(1f)) { model -> restyle(targets(), model.timed) { data, timing, _ -> model.dress(data, timing) } }
                            }
                            ModelPart.CUSTOM -> CaptionCustom(vm, clipId!!, style, Modifier.weight(1f)) { only, edit -> restyle(if (only) listOf(clipId) else targets(), true, edit) }
                            ModelPart.READY -> TemplatesTab(style, area, onKept = ::kept) { t ->
                                val app = vm.getApplication<android.app.Application>()
                                change(null) {
                                    put("fontFamily", t.family)
                                    put("fontWeight", t.weight)
                                    put("italic", t.italic)
                                    put("color", t.color)
                                    if (t.stroke != null) {
                                        put("strokeWidth", 0.005)
                                        put("strokeColor", t.stroke)
                                    } else {
                                        put("strokeWidth", 0.0)
                                    }
                                    put("background", t.plate ?: "")
                                    put("shadow", t.shadow)
                                    // an empty title takes the template's words, to be typed over
                                    if (text.isBlank()) {
                                        val word = translate(app, t.word)
                                        text = word
                                        put("content", word)
                                    }
                                }
                            }
                            ModelPart.EFFECTS -> WordArtTab(vm, id, ::targets, style, area, ::change)
                            ModelPart.BUBBLES -> BubblesTab(style, area) { b ->
                                change(null) {
                                    if (b == null) {
                                        put("backgroundShape", "")
                                        put("backgroundOutline", "")
                                        put("background", "")
                                    } else {
                                        put("backgroundShape", b.shape)
                                        put("backgroundOutline", b.outline)
                                        put("background", b.plate)
                                        put("color", b.words)
                                        put("strokeWidth", 0.0)
                                        put("backgroundPaddingX", 0.025)
                                        put("backgroundPaddingY", 0.018)
                                    }
                                }
                            }
                        }
                    }
                    TextTab.FONT -> FontTab(vm, id, ::targets, style, area, ::change, ::kept, onImport = { importFont.launch(FONT_TYPES) }) { words -> text = words }
                    TextTab.COLOUR -> ColourTab(vm, style, area, ::change)
                    TextTab.EDGE -> EdgeTab(vm, id, ::targets, style, area, ::change)
                    TextTab.ANIMATION -> id?.let { AnimationChoices(vm, it) } ?: WordsFirst(R.string.ui_type_the_words_first_then_choose_how_they_come_and_go)
                    TextTab.BEHIND -> Column(Modifier.verticalScroll(rememberScrollState())) {
                        id?.let { BehindChoices(vm, it, behind) } ?: WordsFirst(R.string.legenda_behind_first)
                    }
                }
            }
        }
    }
}

/** What a tab says of a title with no words yet. */
@Composable
private fun WordsFirst(hint: Int) {
    Text(stringResource(hint), style = Type.Body.copy(color = Palette.TextSecondary), modifier = Modifier.padding(Space.l))
}

/** The Font tab: the faces, then the letters' size and style, then how they are spaced and bent. */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.FontTab(
    vm: EditorViewModel,
    clipId: String?,
    targets: () -> List<String>,
    style: JSONObject,
    area: Color,
    change: (String?, JSONObject.() -> Unit) -> Unit,
    onKept: (Boolean) -> Unit,
    onImport: () -> Unit,
    onWords: (String) -> Unit,
) {
    var part by remember { mutableIntStateOf(0) }
    Segments(listOf(R.string.legenda_font_faces, R.string.legenda_font_size, R.string.legenda_font_space).map { stringResource(it) }, part, area) { part = it }
    if (part == 0) {
        FontShelf(vm, style.optString("fontFamily").trim('"'), area, onKept, onImport) { f -> change(null) { put("fontFamily", f) } }
        return
    }
    androidx.compose.runtime.key(part) {
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Space.m).padding(bottom = Space.l)) {
            if (part == 1) LetterStylePart(vm, style, area, change, onWords) else SpacingPart(vm, clipId, targets, style, area, change)
        }
    }
}

/**
 * The faces two across, each name drawn in its own: the project's own first, then everyone's, with
 * the kinds, the kept ones and a search over them. It opens with the one the words wear in sight.
 */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.FontShelf(
    vm: EditorViewModel,
    chosen: String,
    area: Color,
    onKept: (Boolean) -> Unit,
    onImport: () -> Unit,
    onPick: (String) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val bundled = rememberFontFaces()
    val own = rememberProjectFaces(vm)
    var kind by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf<String?>(null) }
    var keptOnly by remember { mutableStateOf(false) }
    val kept = remember(Favorites.version.intValue) { Favorites.of(context, "font") }
    KindsRow(FONT_KINDS, kind, query, { kind = it; keptOnly = false }, { query = it }, "Search fonts", keptOnly) { keptOnly = true }
    val everyone = remember(bundled, own) { bundled.filter { b -> own.none { it.first == b.first } } }
    val words = query?.trim().orEmpty()
    val faces = when {
        words.isNotEmpty() -> (own + everyone).filter { it.first.contains(words, ignoreCase = true) }
        keptOnly -> (own + everyone).filter { it.first in kept }
        // a kind shows its own families alone
        kind == 0 -> own + everyone
        else -> everyone.filter { FONT_KIND[it.first] == FONT_KINDS[kind] }
    }
    // the Import card leads the whole shelf
    val lead = if (words.isEmpty() && !keptOnly && kind == 0) 1 else 0
    val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(faces) {
        val at = faces.indexOfFirst { it.first == chosen }
        // once, when the faces are in: a choice made here is already under the finger
        if (!opened && at >= 0) {
            opened = true
            grid.scrollToItem((at + lead - 2).coerceAtLeast(0))
        }
    }
    if (keptOnly && faces.isEmpty()) KeepHint()
    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
        columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(2),
        state = grid,
        modifier = Modifier.fillMaxWidth().weight(1f),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = Space.m, end = Space.m, top = Space.xs, bottom = Space.l),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
        horizontalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        if (lead == 1) {
            item(key = "import") {
                SampleCard(false, area, Modifier.fillMaxWidth().height(62.dp), onClick = onImport) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Glyph(LucideIcons.Plus, area, size = 18.dp)
                        Text(stringResource(R.string.ui_import), style = Type.BodyStrong, modifier = Modifier.padding(start = Space.s))
                    }
                }
            }
        }
        items(faces.size, key = { "f:" + faces[it].first }) { i ->
            val (f, face) = faces[i]
            SampleCard(chosen == f, area, Modifier.fillMaxWidth().height(62.dp), onLongClick = { onKept(Favorites.toggle(context, "font", f)) }, onClick = { onPick(f) }) {
                Text(
                    f,
                    style = Type.Body.copy(color = Palette.Text, fontSize = 18.sp),
                    fontFamily = face,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = Space.m),
                )
                if (f in kept) KeptMark()
            }
        }
    }
}

@Composable
private fun KeepHint() {
    Text(stringResource(R.string.ui_press_and_hold_one_to_keep_it_here), style = Type.Small, modifier = Modifier.padding(horizontal = Space.l, vertical = Space.xl))
}

/**
 * The words in a full-screen editor: back leaves them as they were, Done keeps them, and the arrows
 * step back and forth through what was typed here.
 */
@Composable
internal fun FullTextEditor(start: String, onBack: () -> Unit, onDone: (String) -> Unit) {
    var words by remember { mutableStateOf(start) }
    val back = remember { mutableStateListOf<String>() }
    val ahead = remember { mutableStateListOf<String>() }
    val focus = remember { FocusRequester() }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onBack,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Column(Modifier.fillMaxSize().background(Surface.Desk).statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).press(onClick = onBack), contentAlignment = Alignment.Center) {
                    Glyph(LucideIcons.ChevronLeft, Palette.Text, size = 26.dp, description = stringResource(R.string.ui_back))
                }
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.size(44.dp).press(enabled = back.isNotEmpty()) {
                        ahead.add(words)
                        words = back.removeAt(back.lastIndex)
                    },
                    contentAlignment = Alignment.Center,
                ) { Glyph(LucideIcons.Undo2, if (back.isNotEmpty()) Palette.Text else Palette.Disabled, size = 22.dp, description = "Undo") }
                Box(
                    Modifier.size(44.dp).press(enabled = ahead.isNotEmpty()) {
                        back.add(words)
                        words = ahead.removeAt(ahead.lastIndex)
                    },
                    contentAlignment = Alignment.Center,
                ) { Glyph(LucideIcons.Redo2, if (ahead.isNotEmpty()) Palette.Text else Palette.Disabled, size = 22.dp, description = "Redo") }
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.ui_done),
                    style = Type.BodyStrong.copy(fontSize = 14.sp, color = Palette.OnAccent),
                    modifier = Modifier.press { onDone(words) }.clip(Corner.Pill).background(Palette.Accent)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                )
            }
            BasicTextField(
                value = words,
                onValueChange = {
                    // a step for each change of word, not each letter
                    if (back.isEmpty() || it.trimEnd().count { c -> c == ' ' || c == '\n' } != words.trimEnd().count { c -> c == ' ' || c == '\n' }) back.add(words)
                    ahead.clear()
                    words = it
                },
                textStyle = Type.Body.copy(fontSize = 17.sp, color = Palette.Text),
                cursorBrush = SolidColor(Palette.Accent),
                modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 20.dp, vertical = 12.dp).focusRequester(focus),
            )
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

/** A bubble: the plate's shape, its fill and outline (empty for none), and the words' colour inside it. */
private class Bubble(val shape: String, val plate: String, val outline: String, val words: String)

/** Our bubbles: the engine's shapes in a few colourings each. */
private val BUBBLES = listOf(
    Bubble("speech", "#ffffff", "#111111", "#111111"),
    Bubble("oval", "#ffffff", "#111111", "#111111"),
    Bubble("thought", "#ffffff", "#111111", "#111111"),
    Bubble("cloud", "#ffffff", "#111111", "#111111"),
    Bubble("burst", "#ffd84a", "#111111", "#111111"),
    Bubble("banner", "#e8443a", "", "#ffffff"),
    Bubble("tag", "#111111", "", "#ffffff"),
    Bubble("speech", "#111111", "#ffffff", "#ffffff"),
    Bubble("oval", "#ff8fc8", "#ffffff", "#ffffff"),
    Bubble("cloud", "#3b3f5c", "#ffffff", "#ffffff"),
    Bubble("burst", "#ff4d6d", "#ffffff", "#ffffff"),
    Bubble("banner", "#f2b33d", "", "#3a2600"),
    Bubble("thought", "#bfe8ff", "#1a4b66", "#1a4b66"),
    Bubble("tag", "#f6f1e7", "#3a3a3a", "#3a3a3a"),
    Bubble("speech", "#6be3a8", "", "#0d3322"),
    Bubble("oval", "#ffffff", "", "#111111"),
)

/** The bubbles: None, then ours three across, the title's own ringed. */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.BubblesTab(style: JSONObject, area: Color, onPick: (Bubble?) -> Unit) {
    val shape = style.optString("backgroundShape")
    val plate = style.optString("background").lowercase()
    val outline = style.optString("backgroundOutline").lowercase()
    ChoiceGrid(BUBBLES.size + 1, Modifier.weight(1f), columns = 3) { i ->
        val b = if (i == 0) null else BUBBLES[i - 1]
        val selected = if (b == null) shape.isEmpty() else b.shape == shape && b.plate == plate && b.outline == outline
        SampleCard(
            selected, area, Modifier.fillMaxWidth().aspectRatio(1.15f),
            describe = if (b == null) stringResource(R.string.legenda_none) else stringResource(R.string.legenda_bubble_n, i),
            onClick = { onPick(b) },
        ) { if (b == null) Glyph(LucideIcons.Ban, Palette.TextSecondary, size = 26.dp) else BubbleSample(b) }
    }
}

/** A colour the document keeps as #rrggbb, for drawing. */
private fun hexColour(hex: String): Color? =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()

/** A bubble drawn as the engine draws it round a short word: its outline under its fill, then the word. */
@Composable
private fun BubbleSample(b: Bubble) {
    val fill = hexColour(b.plate) ?: Color.White
    val edge = hexColour(b.outline)
    val ink = hexColour(b.words) ?: Color.Black
    Box(Modifier.fillMaxSize().padding(10.dp), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            // the words' box: as the engine grows the block round it, a rounder shape gets a smaller box
            val round = b.shape in setOf("oval", "thought", "cloud", "burst")
            val w = size.width * if (round) 0.58f else if (b.shape == "banner" || b.shape == "tag") 0.62f else 0.8f
            val h = size.height * if (round) 0.24f else 0.34f
            val l = (size.width - w) / 2 + if (b.shape == "tag") w * 0.08f else 0f
            val t = (size.height - h) / 2 - if (b.shape == "speech" || b.shape == "thought" || b.shape == "oval") size.height * 0.08f else 0f
            val outlines = bubbleOutlines(b.shape, l, t, w, h)
            if (edge != null) outlines.forEach { drawPath(it, edge, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx(), join = androidx.compose.ui.graphics.StrokeJoin.Round)) }
            outlines.forEach { drawPath(it, fill) }
        }
        Text(stringResource(R.string.text_example_short), style = Type.BodyStrong.copy(fontSize = 13.sp, color = ink), modifier = Modifier.offset(y = if (b.shape == "speech" || b.shape == "thought" || b.shape == "oval") (-6).dp else 0.dp))
    }
}

/** The oval round a [w] by [h] box, as far past it at the sides as above and below: its semi-axes, as the engine finds them. */
private fun roundAxes(w: Float, h: Float): Pair<Float, Float> {
    val hw = w / 2
    val hh = h / 2
    var low = 0f
    var high = maxOf(hw, hh, 1f)
    repeat(24) {
        val mid = (low + high) / 2
        val reach = (hw / (hw + mid)).let { it * it } + (hh / (hh + mid)).let { it * it }
        if (reach > 1f) low = mid else high = mid
    }
    return (hw + high) to (hh + high)
}

/** The outlines whose union is the bubble round an [l], [t], [w] by [h] box: the engine's shapes, for a tile. */
private fun bubbleOutlines(shape: String, l: Float, t: Float, w: Float, h: Float): List<androidx.compose.ui.graphics.Path> {
    val r = l + w
    val b = t + h
    val cx = l + w / 2
    val cy = t + h / 2
    val (a, bb) = roundAxes(w, h)
    fun path(build: androidx.compose.ui.graphics.Path.() -> Unit) = androidx.compose.ui.graphics.Path().apply(build)
    fun oval(sx: Float = 1f, sy: Float = 1f) = path { addOval(androidx.compose.ui.geometry.Rect(cx - a * sx, cy - bb * sy, cx + a * sx, cy + bb * sy)) }
    fun polygon(vararg points: Pair<Float, Float>) = path {
        points.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x, y) else lineTo(x, y) }
        close()
    }
    fun circle(x: Float, y: Float, radius: Float) = path { addOval(androidx.compose.ui.geometry.Rect(x - radius, y - radius, x + radius, y + radius)) }
    return when (shape) {
        "speech" -> {
            val corner = minOf(h, w) * 0.3f
            val base = minOf(w * 0.2f, h * 0.6f)
            val x0 = l + w * 0.16f
            listOf(
                path { addRoundRect(androidx.compose.ui.geometry.RoundRect(l, t, r, b, androidx.compose.ui.geometry.CornerRadius(corner))) },
                polygon(x0 to b - h * 0.2f, x0 + base to b - h * 0.2f, l + w * 0.08f to b + h * 0.5f),
            )
        }
        "oval" -> {
            fun at(turn: Float) = (cx + a * 0.85f * kotlin.math.cos(turn)) to (cy + bb * 0.85f * kotlin.math.sin(turn))
            listOf(oval(), polygon(at(0.75f), at(1.25f), cx + a * 0.8f to cy + bb * 1.5f))
        }
        "thought" -> {
            val small = minOf(a, bb) * 0.2f
            listOf(oval(), circle(cx - a * 0.5f, cy + bb * 1.12f, small), circle(cx - a * 0.68f, cy + bb * 1.38f, small * 0.55f))
        }
        "cloud" -> {
            val perimeter = Math.PI.toFloat() * (3 * (a + bb) - kotlin.math.sqrt((3 * a + bb) * (a + 3 * bb)))
            val count = (perimeter / maxOf(minOf(a, bb) * 1.1f, 1f)).roundToInt().coerceIn(8, 24)
            val bump = perimeter / count * 0.6f
            listOf(oval()) + (0 until count).map { i ->
                val turn = i.toFloat() / count * 2 * Math.PI.toFloat()
                circle(cx + a * kotlin.math.cos(turn), cy + bb * kotlin.math.sin(turn), bump)
            }
        }
        "burst" -> {
            val spikes = 14
            val points = (0 until spikes * 2).map { i ->
                val turn = i.toFloat() / (spikes * 2) * 2 * Math.PI.toFloat()
                val (sx, sy) = if (i % 2 == 0) 1.3f to 1.38f else 1.06f to 1.06f
                (cx + a * sx * kotlin.math.cos(turn)) to (cy + bb * sy * kotlin.math.sin(turn))
            }
            listOf(polygon(*points.toTypedArray()))
        }
        "banner" -> {
            val end = h * 0.6f
            val notch = h * 0.3f
            listOf(polygon(l - end to t, r + end to t, r + end - notch to cy, r + end to b, l - end to b, l - end + notch to cy))
        }
        "tag" -> listOf(polygon(l - h * 0.5f to cy, l to t, r to t, r to b, l to b))
        else -> listOf(path { addRect(androidx.compose.ui.geometry.Rect(l, t, r, b)) })
    }
}

/**
 * A word-art look of our own for a title: its fill, its own outline, and any of a gradient over the
 * letters, a second outer line, a glow and a cast shadow (the engine's title packages).
 */
private class WordArt(
    val name: String,
    val kind: String,
    val fill: String = "#ffffff",
    val stroke: String? = null,
    val gradient: Pair<String, String>? = null,
    val outline: String? = null,
    val glow: String? = null,
    val shadow: String? = null,
) {
    /** What the panel compares to tell which look a title wears. */
    val signature: String get() = listOf(gradient?.first ?: fill, stroke, gradient?.second, outline, glow, shadow).joinToString("|") { it.orEmpty().lowercase() }
}

/** The kinds the Effects tab sorts its looks into; the first shows them all. */
private val WORD_ART_KINDS = listOf("Trending", "Glow", "Outline", "Gradient", "Comic")

private val WORD_ART = listOf(
    WordArt("Outline", "Outline", stroke = "#000000"),
    WordArt("Neon Blue", "Glow", glow = "#00b4ff"),
    WordArt("Neon Pink", "Glow", glow = "#ff2fb9"),
    WordArt("Neon Green", "Glow", glow = "#39ff14"),
    WordArt("Halo", "Glow", glow = "#ffffff", stroke = "#9e9e9e"),
    WordArt("Double", "Outline", stroke = "#000000", outline = "#ffd400"),
    WordArt("Fire", "Gradient", gradient = "#ffe259" to "#ff3d00", stroke = "#7a1f00", glow = "#ff6a00"),
    WordArt("Gold", "Gradient", gradient = "#fff3b0" to "#d4a017", stroke = "#6b4e00", shadow = "#000000"),
    WordArt("Ice", "Gradient", gradient = "#ffffff" to "#7fd8ff", stroke = "#0a4c8c", glow = "#9be7ff"),
    WordArt("Candy", "Outline", fill = "#ff8fcf", stroke = "#ffffff", outline = "#ff2f92"),
    WordArt("Sunset", "Gradient", gradient = "#ffb347" to "#ff4e8a", stroke = "#ffffff"),
    WordArt("Ocean", "Gradient", gradient = "#6ee7f9" to "#2563eb", outline = "#ffffff"),
    WordArt("Comic", "Comic", fill = "#ffe600", stroke = "#000000", outline = "#ffffff", shadow = "#000000"),
    WordArt("Retro", "Comic", fill = "#ffd166", stroke = "#ef476f", shadow = "#073b4c"),
    WordArt("Pop", "Comic", fill = "#ff1744", stroke = "#ffffff", outline = "#000000"),
    WordArt("Violet", "Glow", fill = "#e1bee7", stroke = "#7b1fa2", glow = "#b388ff"),
    WordArt("Mint", "Glow", stroke = "#00bfa5", glow = "#64ffda"),
    WordArt("Drop Shadow", "Outline", shadow = "#000000"),
    WordArt("Ink", "Outline", fill = "#000000", stroke = "#ffffff", outline = "#000000"),
    WordArt("Lime", "Gradient", gradient = "#eeff41" to "#00e676", stroke = "#1b5e20"),
    WordArt("Prism", "Gradient", gradient = "#ff5acd" to "#5ad8ff", stroke = "#ffffff"),
    WordArt("Chrome", "Gradient", gradient = "#ffffff" to "#8e9eab", stroke = "#263238", shadow = "#000000"),
    WordArt("Lava", "Glow", gradient = "#ffc107" to "#d50000", glow = "#ff3d00"),
    WordArt("Night", "Glow", outline = "#1a237e", glow = "#3d5afe"),
    WordArt("Bubblegum", "Comic", fill = "#ffffff", stroke = "#ff4081", outline = "#ffffff", shadow = "#c51162"),
    WordArt("Toxic", "Comic", fill = "#b2ff59", stroke = "#000000", glow = "#76ff03"),
)

/** The look [style] and the title's packages add up to, as a [WordArt.signature]. */
private fun wornSignature(vm: EditorViewModel, clipId: String, style: JSONObject): String {
    val stroke = if (style.optDouble("strokeWidth", 0.0) > 0.0) style.optString("strokeColor") else ""
    val outline = styleParams(vm, clipId, OUTLINE)?.let { hexColour(it.optDouble("color", 255.0)) }.orEmpty()
    val glow = styleParams(vm, clipId, GLOW)?.let { hexColour(it.optDouble("color", 255.0)) }.orEmpty()
    val shadow = styleParams(vm, clipId, SHADOW)?.let { hexColour(it.optDouble("color", 255.0)) }.orEmpty()
    return listOf(style.optString("color"), stroke, style.optString("gradient"), outline, glow, shadow).joinToString("|") { it.lowercase() }
}

/**
 * The letter effects: the kinds over a grid of word-art looks, each card the word drawn in it; a tap
 * puts it on the title (its fill and outline, and its gradient, outer line, glow and shadow) in one
 * step, None takes them all off. A long press keeps one under the bookmark.
 */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.WordArtTab(
    vm: EditorViewModel,
    clipId: String?,
    targets: () -> List<String>,
    style: JSONObject,
    area: Color,
    change: (String?, JSONObject.() -> Unit) -> Unit,
) {
    val made = clipId ?: return WordsFirst(R.string.ui_type_the_words_first_then_give_them_an_effect)
    val context = androidx.compose.ui.platform.LocalContext.current
    val face = rememberFontFaces().firstOrNull { it.first == "Archivo Black" }?.second
    var kind by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf<String?>(null) }
    var keptTab by remember { mutableStateOf(false) }
    val kept = remember(Favorites.version.intValue) { Favorites.of(context, "wordart") }
    val words = query?.trim().orEmpty()
    val shown = when {
        words.isNotEmpty() -> WORD_ART.filter { it.name.contains(words, ignoreCase = true) }
        keptTab -> WORD_ART.filter { it.name in kept }
        kind == 0 -> WORD_ART
        else -> WORD_ART.filter { it.kind == WORD_ART_KINDS[kind] }
    }
    val worn = remember(style, vm.timeline?.revision) { wornSignature(vm, made, style) }

    fun wear(look: WordArt?) {
        change("word-art") {
            // a gradient is the words' own: the fill at the top, the second colour at the bottom
            put("color", look?.gradient?.first ?: look?.fill ?: "#ffffff")
            put("gradient", look?.gradient?.second ?: "")
            if (look?.stroke != null) {
                put("strokeWidth", 0.006)
                put("strokeColor", look.stroke)
            } else {
                put("strokeWidth", 0.0)
            }
            put("shadow", false)
        }
        setStyles(
            vm,
            targets(),
            mapOf(
                OUTLINE to look?.outline?.let { JSONObject().put("color", packedColour(it)).put("width", 35) },
                GLOW to look?.glow?.let { JSONObject().put("color", packedColour(it)).put("strength", 75).put("range", 45) },
                SHADOW to look?.shadow?.let { JSONObject().put("color", packedColour(it)).put("opacity", 80).put("blur", 10).put("distance", 25).put("angle", 45) },
            ),
            "word-art",
        )
        vm.endGesture()
    }

    KindsRow(WORD_ART_KINDS, kind, query, { kind = it; keptTab = false }, { query = it }, "Search effects", keptTab) { keptTab = true }
    if (keptTab && shown.isEmpty()) KeepHint()
    val none = if (words.isEmpty() && !keptTab) 1 else 0
    ChoiceGrid(shown.size + none, Modifier.weight(1f), columns = 3) { i ->
        val look = shown.getOrNull(i - none)
        SampleCard(
            if (look == null) worn == WordArt("", "").signature else worn == look.signature,
            area,
            Modifier.fillMaxWidth().aspectRatio(1.15f),
            describe = if (look == null) stringResource(R.string.legenda_none) else stringResource(R.string.legenda_effect_n, WORD_ART.indexOf(look) + 1),
            onLongClick = look?.let {
                { vm.message = if (Favorites.toggle(context, "wordart", it.name)) "Added to favorites" else "Removed from favorites" }
            },
            onClick = { wear(look) },
        ) {
            if (look == null) {
                Glyph(LucideIcons.CircleSlash, Palette.TextSecondary, size = 26.dp)
            } else {
                WordArtSample(look, face)
                if (look.name in kept) KeptMark()
            }
        }
    }
}

/** A short word drawn in [look]: its glow and outer line under its outline, its fill or gradient on top. */
@Composable
private fun WordArtSample(look: WordArt, face: androidx.compose.ui.text.font.FontFamily?) {
    val base = Type.BodyStrong.copy(fontSize = 25.sp, fontFamily = face, letterSpacing = 0.5.sp)
    val word = stringResource(R.string.legenda_sample_art)
    Box(contentAlignment = Alignment.Center) {
        // the halo: a blurred shadow of the widest layer, in the glow's colour
        val under = look.glow?.let { androidx.compose.ui.graphics.Shadow(color(it), androidx.compose.ui.geometry.Offset.Zero, 30f) }
        val cast = look.shadow?.let { androidx.compose.ui.graphics.Shadow(color(it).copy(alpha = 0.85f), androidx.compose.ui.geometry.Offset(4f, 5f), 3f) }
        if (look.outline != null) {
            Text(word, style = base.copy(color = color(look.outline), drawStyle = Stroke(width = 20f, join = androidx.compose.ui.graphics.StrokeJoin.Round), shadow = under ?: cast))
        }
        if (look.stroke != null) {
            Text(word, style = base.copy(color = color(look.stroke), drawStyle = Stroke(width = 9f, join = androidx.compose.ui.graphics.StrokeJoin.Round), shadow = if (look.outline == null) under ?: cast else null))
        }
        val fill = look.gradient?.let { (a, b) -> base.copy(brush = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(color(a), color(b)))) } ?: base.copy(color = color(look.fill))
        Text(word, style = fill.copy(shadow = if (look.outline == null && look.stroke == null) under ?: cast else null))
    }
}

/** A ready-made title of our own: its sample words, a face and a look. */
private class TextTemplate(
    val word: String,
    val family: String,
    val color: String,
    val weight: Int = 400,
    val italic: Boolean = false,
    val stroke: String? = null,
    val plate: String? = null,
    val shadow: Boolean = false,
    /** Which of [TEMPLATE_KINDS] it is shown under, besides the first. */
    val kinds: Set<String> = emptySet(),
) {
    /** What it is kept under among the favourites. */
    val key: String get() = "$word|$family"
}

/** The kinds the Templates tab sorts its titles into; the first shows them all. */
private val TEMPLATE_KINDS = listOf("Trending", "Bold", "Script", "Labels", "Fun", "Classic")

/** The plain title every other template departs from. */
private val DEFAULT_TEMPLATE = TextTemplate("", "Inter", "#ffffff", weight = 700)

private val TEMPLATES = listOf(
    DEFAULT_TEMPLATE,
    TextTemplate("BIG NEWS", "Anton", "#ffffff", stroke = "#000000", kinds = setOf("Bold")),
    TextTemplate("Weekend", "Pacifico", "#ffd166", shadow = true, kinds = setOf("Script")),
    TextTemplate("SALE", "Bebas Neue", "#ffffff", plate = "#ff2d55", kinds = setOf("Labels", "Bold")),
    TextTemplate("Day One", "DM Serif Display", "#ffffff", italic = true, shadow = true, kinds = setOf("Classic")),
    TextTemplate("WOW!", "Bangers", "#ffcc00", stroke = "#000000", kinds = setOf("Fun", "Bold")),
    TextTemplate("Road trip", "Permanent Marker", "#ffffff", shadow = true, kinds = setOf("Fun")),
    TextTemplate("Cheers", "Lobster", "#ff8fab", stroke = "#ffffff", kinds = setOf("Script")),
    TextTemplate("LIVE", "Archivo Black", "#ffffff", plate = "#e53935", kinds = setOf("Labels")),
    TextTemplate("TOP 5", "Montserrat", "#00e5ff", weight = 900, stroke = "#000000", kinds = setOf("Bold")),
    TextTemplate("Sunday", "Caveat Brush", "#ffffff", shadow = true, kinds = setOf("Script")),
    TextTemplate("Oh no!", "Londrina Solid", "#ff5252", weight = 900, stroke = "#ffffff", kinds = setOf("Fun")),
    TextTemplate("Ready?", "Space Grotesk", "#000000", weight = 700, plate = "#ffd600", kinds = setOf("Labels")),
    TextTemplate("vibes", "Rubik Scribble", "#e1bee7", shadow = true, kinds = setOf("Fun", "Script")),
    TextTemplate("Chapter 1", "Abril Fatface", "#ffffff", plate = "#000000", kinds = setOf("Classic", "Labels")),
    TextTemplate("THE END", "Staatliches", "#ffffff", shadow = true, kinds = setOf("Classic", "Bold")),
    TextTemplate("Level up", "Pixelify Sans", "#69f0ae", stroke = "#000000", kinds = setOf("Fun")),
    TextTemplate("New post", "Montserrat", "#ffffff", weight = 900, plate = "#7c4dff", kinds = setOf("Labels")),
    TextTemplate("Thank you", "Pacifico", "#ffffff", stroke = "#ff4081", kinds = setOf("Script")),
    TextTemplate("SUMMER", "Anton", "#ffeb3b", shadow = true, kinds = setOf("Bold")),
    TextTemplate("Coming soon", "Space Grotesk", "#ffffff", weight = 700, plate = "#222222", kinds = setOf("Labels", "Classic")),
    TextTemplate("GAME OVER", "Pixelify Sans", "#ff5252", stroke = "#000000", kinds = setOf("Fun")),
    TextTemplate("hello", "Caveat Brush", "#80deea", shadow = true, kinds = setOf("Script")),
    TextTemplate("Episode 2", "DM Serif Display", "#ffffff", italic = true, plate = "#1a237e", kinds = setOf("Classic", "Labels")),
    TextTemplate("FOLLOW", "Archivo Black", "#ffffff", plate = "#ff1744", kinds = setOf("Labels", "Bold")),
    TextTemplate("BREAKING", "Black Ops One", "#ffffff", plate = "#d50000", kinds = setOf("Labels", "Bold")),
    TextTemplate("Pro tip", "Hanken Grotesk", "#111111", weight = 700, plate = "#b2ff59", kinds = setOf("Labels")),
    TextTemplate("Fun fact", "Kosugi Maru", "#ffffff", plate = "#2979ff", kinds = setOf("Labels", "Fun")),
    TextTemplate("STEP 1", "Secular One", "#ffffff", stroke = "#000000", kinds = setOf("Bold")),
    TextTemplate("Mission", "Hammersmith One", "#ffab00", shadow = true, kinds = setOf("Bold")),
    TextTemplate("Spooky", "Frijole", "#ff9100", stroke = "#000000", kinds = setOf("Fun")),
    TextTemplate("Sweet", "Emilys Candy", "#ff80ab", stroke = "#ffffff", kinds = setOf("Fun", "Script")),
    TextTemplate("Plot twist", "Mystery Quest", "#ffffff", shadow = true, kinds = setOf("Fun")),
    TextTemplate("NIGHT OUT", "Bungee Hairline", "#ffffff", shadow = true, kinds = setOf("Fun", "Classic")),
    TextTemplate("Kawaii", "Zen Tokyo Zoo", "#ffffff", plate = "#ff4081", kinds = setOf("Fun")),
    TextTemplate("Travel diary", "Shadows Into Light Two", "#ffffff", shadow = true, kinds = setOf("Script")),
    TextTemplate("RETRO", "Atomic Age", "#ffd740", stroke = "#d84315", kinds = setOf("Classic")),
    TextTemplate("WORKOUT", "Germania One", "#ffffff", plate = "#212121", kinds = setOf("Bold", "Labels")),
    TextTemplate("Happy birthday", "Lobster", "#ffeb3b", stroke = "#e91e63", kinds = setOf("Script", "Fun")),
    TextTemplate("Before", "Montserrat", "#ffffff", weight = 900, plate = "#424242", kinds = setOf("Labels")),
    TextTemplate("After", "Montserrat", "#111111", weight = 900, plate = "#ffffff", kinds = setOf("Labels")),
    TextTemplate("OMG", "Bangers", "#ffffff", stroke = "#d500f9", kinds = setOf("Fun", "Bold")),
    TextTemplate("Highlights", "Bebas Neue", "#00e676", shadow = true, kinds = setOf("Bold")),
    TextTemplate("Subscribe", "Archivo Black", "#ffffff", plate = "#e53935", kinds = setOf("Labels")),
    TextTemplate("Recipe", "DM Serif Display", "#ffe0b2", italic = true, shadow = true, kinds = setOf("Classic")),
    TextTemplate("Unboxing", "Space Grotesk", "#ffffff", weight = 700, stroke = "#304ffe", kinds = setOf("Bold")),
    TextTemplate("today", "Permanent Marker", "#ffee58", shadow = true, kinds = setOf("Script", "Fun")),
    TextTemplate("Q&A", "Abril Fatface", "#ffffff", plate = "#6200ea", kinds = setOf("Classic", "Labels")),
)

/** Our own ready-made titles, three across under their kinds, each drawn as it looks; Default first. */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.TemplatesTab(style: JSONObject, area: Color, onKept: (Boolean) -> Unit, onPick: (TextTemplate) -> Unit) {
    val list = rememberFontFaces()
    val faces = remember(list) { list.toMap() }
    var kind by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf<String?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    var keptTab by remember { mutableStateOf(false) }
    val kept = remember(Favorites.version.intValue) { Favorites.of(context, "template") }
    val words = query?.trim().orEmpty()
    val shown = if (words.isNotEmpty()) {
        TEMPLATES.filter { it !== DEFAULT_TEMPLATE && (it.word.contains(words, ignoreCase = true) || translate(context, it.word).contains(words, ignoreCase = true) || it.family.contains(words, ignoreCase = true)) }
    } else if (keptTab) {
        TEMPLATES.filter { it.key in kept }
    } else {
        TEMPLATES.filter { it === DEFAULT_TEMPLATE || kind == 0 || TEMPLATE_KINDS[kind] in it.kinds }
    }
    KindsRow(TEMPLATE_KINDS, kind, query, { kind = it; keptTab = false }, { query = it }, "Search templates", keptTab) { keptTab = true }
    if (keptTab && shown.isEmpty()) KeepHint()
    ChoiceGrid(shown.size, Modifier.weight(1f), columns = 3) { i ->
        val t = shown[i]
        val chosen = style.optString("fontFamily").trim('"') == t.family && style.optString("color").equals(t.color, true) &&
            (style.optString("background").isNotEmpty() == (t.plate != null))
        SampleCard(
            chosen, area, Modifier.fillMaxWidth().aspectRatio(1.25f),
            onLongClick = { if (t !== DEFAULT_TEMPLATE) onKept(Favorites.toggle(context, "template", t.key)) },
            onClick = { onPick(t) },
        ) {
            if (t === DEFAULT_TEMPLATE) {
                Text(stringResource(R.string.ui_default), style = Type.BodyStrong)
                return@SampleCard
            }
            Box(
                Modifier.clip(RoundedCornerShape(3.dp)).background(t.plate?.let(::color) ?: Color.Transparent)
                    .padding(horizontal = 5.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                // shrunk until no word is broken across lines
                var size by remember(t) { mutableStateOf(23f) }
                val base = Type.BodyStrong.copy(
                    fontSize = size.sp,
                    lineHeight = (size + 1f).sp,
                    fontWeight = FontWeight(t.weight),
                    fontStyle = if (t.italic) androidx.compose.ui.text.font.FontStyle.Italic else null,
                    fontFamily = faces[t.family],
                    shadow = if (t.shadow) androidx.compose.ui.graphics.Shadow(Color(0xAA000000), androidx.compose.ui.geometry.Offset(2f, 3f), 6f) else null,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                val word = tr(t.word)
                if (t.stroke != null) {
                    Text(word, style = base.copy(color = color(t.stroke), drawStyle = Stroke(width = 6f), shadow = null), maxLines = 2)
                }
                Text(
                    word,
                    style = base.copy(color = color(t.color)),
                    maxLines = 2,
                    onTextLayout = { layout ->
                        val words = word.split(' ').count { it.isNotEmpty() }
                        if ((layout.lineCount > minOf(words, 2) || layout.hasVisualOverflow) && size > 10f) size -= 1.5f
                    },
                )
            }
            if (t.key in kept) KeptMark()
        }
    }
}

/**
 * A row of kinds as the reference heads its shelves: a search at the start, then the kinds as words,
 * the chosen one white. With the search open ([query] not null) the row is a search field and a
 * Cancel.
 */
@Composable
private fun KindsRow(
    kinds: List<String>,
    chosen: Int,
    query: String?,
    onKind: (Int) -> Unit,
    onQuery: (String?) -> Unit,
    hint: String,
    keptOn: Boolean = false,
    onKept: () -> Unit = {},
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.xs).height(44.dp), verticalAlignment = Alignment.CenterVertically) {
        if (query != null) {
            Box(Modifier.weight(1f)) { SearchField(query, { onQuery(it) }, hint, autoFocus = true) }
            Text(
                stringResource(R.string.ui_cancel),
                style = Type.Body.copy(color = Palette.DockText, fontSize = 14.sp),
                modifier = Modifier.press { onQuery(null) }.padding(horizontal = 12.dp, vertical = 12.dp),
            )
            return@Row
        }
        Box(Modifier.size(44.dp).press { onQuery("") }, contentAlignment = Alignment.Center) {
            Glyph(LucideIcons.Search, Palette.DockText, size = 18.dp, description = tr(hint))
        }
        // the ones kept by a long press
        Box(Modifier.size(44.dp).press(onClick = onKept), contentAlignment = Alignment.Center) {
            Glyph(LucideIcons.Bookmark, if (keptOn) Palette.Text else Palette.TextSecondary, size = 17.dp, description = "Favorites")
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            kinds.forEachIndexed { i, name ->
                val on = i == chosen && !keptOn
                Text(
                    tr(name),
                    style = Type.Body.copy(fontSize = 14.sp, color = if (on) Palette.Text else Palette.TextSecondary, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal),
                    modifier = Modifier.press(tick = true) { onKind(i) }.padding(horizontal = 9.dp, vertical = 12.dp),
                )
            }
        }
    }
}

/** A ready-made look for a title: fill, outline, plate and shadow. */
private class TextLook(val color: String, val stroke: String? = null, val plate: String? = null, val shadow: Boolean = false) {
    /** Whether the title's [style] is this look: its colour, outline, plate and shadow. */
    fun worn(style: JSONObject): Boolean {
        fun rgb(s: String?) = s.orEmpty().lowercase().take(7)
        val outlined = style.optDouble("strokeWidth", 0.0) > 0.0
        return rgb(style.optString("color", "#ffffff")) == rgb(color) &&
            outlined == (stroke != null) && (!outlined || rgb(style.optString("strokeColor")) == rgb(stroke)) &&
            rgb(style.optString("background")) == rgb(plate) &&
            style.optBoolean("shadow", false) == shadow
    }
}

private val LOOKS = listOf(
    TextLook("#ffffff", shadow = true),
    TextLook("#ffffff", stroke = "#000000"),
    TextLook("#000000", stroke = "#ffffff"),
    TextLook("#ffcc00", stroke = "#000000"),
    TextLook("#ff3b30", stroke = "#ffffff"),
    TextLook("#30b0ff", stroke = "#000000"),
    TextLook("#ffffff", plate = "#000000"),
    TextLook("#000000", plate = "#ffffff"),
    TextLook("#ffffff", plate = "#ff2d55"),
    TextLook("#000000", plate = "#ffcc00"),
    TextLook("#ffffff", plate = "#5856d6"),
    TextLook("#ffe600", stroke = "#ff2d55"),
    TextLook("#00e5ff", stroke = "#002b5c"),
    TextLook("#ffffff", stroke = "#ff2d55"),
    TextLook("#ff9f0a", shadow = true),
    TextLook("#a6ff00", stroke = "#000000"),
    TextLook("#ff6ec7", stroke = "#ffffff"),
    TextLook("#ffffff", plate = "#34c759"),
    TextLook("#ffffff", plate = "#007aff"),
    TextLook("#ff2d55", plate = "#ffffff"),
    TextLook("#ffd60a", plate = "#000000"),
    TextLook("#5ac8fa", shadow = true),
)

/** The thickest outline the Stroke slider reaches, as a fraction of the frame's height. */
private const val MAX_STROKE = 0.012

/** The roundest plate corner the Background slider reaches. */
private const val MAX_RADIUS = 0.05

/** The most air the Background's Width and Height sliders put round the words, as fractions of the frame's height. */
private const val MAX_PAD_X = 0.1
private const val MAX_PAD_Y = 0.06

/**
 * The title's own packages, first to last on its chain: its words brought in (an In animation's),
 * then bent, lit and shadowed, so a word not yet in casts no glow and the curve bends what shows.
 */
private const val WORDS = "capcraft.word-reveal"
private const val CURVE = "capcraft.text-curve"
private const val GLOW = "capcraft.text-glow"
private const val SHADOW = "capcraft.text-shadow"
private const val OUTLINE = "capcraft.text-outline"

/** The letters bent first, then lined, lit and shadowed. */
private val STYLE_ORDER = listOf(WORDS, CURVE, OUTLINE, GLOW, SHADOW)

/** The params on the title's [pkg] link, or null when it has none. */
private fun styleParams(vm: EditorViewModel, clipId: String?, pkg: String): JSONObject? {
    val chain = clipId?.let { vm.clipJson(it) }?.optJSONArray("videoEffects") ?: return null
    for (i in 0 until chain.length()) {
        val link = chain.getJSONObject(i)
        if (link.optString("id") == pkg) return link.optJSONObject("params") ?: JSONObject()
    }
    return null
}

/**
 * Puts each package's params on the titles [ids], or takes it off (null), in one step. The style
 * packages lead the chain in [STYLE_ORDER], so the letters are bent before they glow and cast a
 * shadow; the title's other effects follow as they were. Put together off the main thread, for a
 * look can be going on every caption.
 */
private fun setStyles(vm: EditorViewModel, ids: List<String>, params: Map<String, JSONObject?>, gesture: String? = null) {
    if (ids.isEmpty()) return
    styleEdits.send(vm, gesture?.let { listOf(it, ids, params.keys) }, params) { links ->
        val batch = JSONArray()
        ids.forEach { id ->
            val clip = vm.clipJson(id) ?: return@forEach
            val old = clip.optJSONArray("videoEffects") ?: JSONArray()
            val styles = HashMap<String, Any>()
            val rest = JSONArray()
            for (i in 0 until old.length()) {
                val link = old.getJSONObject(i)
                if (link.optString("id") in STYLE_ORDER) styles[link.optString("id")] = link else rest.put(link)
            }
            links.forEach { (pkg, value) -> if (value == null) styles.remove(pkg) else styles[pkg] = JSONObject().put("id", pkg).put("params", value) }
            val next = JSONArray()
            STYLE_ORDER.forEach { link -> styles[link]?.let(next::put) }
            for (i in 0 until rest.length()) next.put(rest.get(i))
            batch.put(JSONObject().put("op", "updateClip").put("clipId", id).put("patch", JSONObject().put("videoEffects", next)))
        }
        if (batch.length() > 0) apply(JSONObject().put("op", "batch").put("commands", batch).toString(), gesture) else view()
    }
}

/** [setStyles] for one package. */
private fun setStyle(vm: EditorViewModel, ids: List<String>, pkg: String, params: JSONObject?, gesture: String? = null) = setStyles(vm, ids, mapOf(pkg to params), gesture)

/** A `#rrggbb` colour as a package's colour knob holds it: red, green, blue and alpha in one number. */
private fun packedColour(hex: String): Double =
    runCatching { ((android.graphics.Color.parseColor(hex).toLong() and 0xFFFFFF) shl 8 or 0xFF).toDouble() }.getOrDefault(255.0)

/** A package's colour knob back as `#rrggbb`. */
private fun hexColour(packed: Double): String = "#%06x".format((packed.toLong() shr 8) and 0xFFFFFF)

/** The words in capitals, in small letters, or each word capitalised: the Case tab's three. */
private val CASES = listOf<(String) -> String>(
    { it.uppercase() },
    { it.lowercase() },
    { s -> Regex("(^|\\s)(\\p{L})").replace(s.lowercase()) { it.groupValues[1] + it.groupValues[2].uppercase() } },
)

/** The Colour tab: ready combinations, the fill, a second colour to run it into, and how much shows through. */
@Composable
private fun ColourTab(vm: EditorViewModel, style: JSONObject, area: Color, change: (String?, JSONObject.() -> Unit) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.m).padding(bottom = Space.l)) {
        Heading(stringResource(R.string.legenda_looks))
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            item {
                SampleCard(false, area, Modifier.size(56.dp), describe = stringResource(R.string.legenda_none), onClick = {
                    change(null) { put("color", "#ffffff"); put("strokeWidth", 0.0); put("background", ""); put("shadow", false) }
                }) { Glyph(LucideIcons.CircleX, Palette.TextSecondary, size = 20.dp) }
            }
            items(LOOKS.size) { i ->
                val look = LOOKS[i]
                LookTile(look, look.worn(style), area, stringResource(R.string.legenda_look_n, i + 1)) {
                    change(null) {
                        put("color", look.color)
                        if (look.stroke != null) {
                            put("strokeWidth", 0.004)
                            put("strokeColor", look.stroke)
                        } else {
                            put("strokeWidth", 0.0)
                        }
                        put("background", look.plate ?: "")
                        put("shadow", look.shadow)
                    }
                }
            }
        }
        Heading(stringResource(R.string.legenda_fill))
        SwatchRow(style.optString("color", "#ffffff"), vm = vm) { c -> change(null) { put("color", c) } }
        // the fill runs from its own colour at the top of the words to this one at the bottom
        Heading(stringResource(R.string.legenda_gradient))
        SwatchRow(style.optString("gradient").takeIf { it.isNotEmpty() }, allowNone = true, vm = vm) { c -> change(null) { put("gradient", c ?: "") } }
        Spacer(Modifier.height(Space.s))
        ValueSlider(
            value = (style.optDouble("opacity", 1.0) * 100).toFloat(),
            range = 0f..100f,
            label = { "${it.toInt()}" },
            onChange = { v -> change("text-opacity") { put("opacity", v / 100.0) } },
            onDone = { vm.endGesture() },
            title = "Opacity",
        )
    }
}

/** The Outline and shadow tab, a part at a time: the outline, the shadow, the glow and the plate behind the words. */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.EdgeTab(
    vm: EditorViewModel,
    clipId: String?,
    targets: () -> List<String>,
    style: JSONObject,
    area: Color,
    change: (String?, JSONObject.() -> Unit) -> Unit,
) {
    var part by remember { mutableIntStateOf(0) }
    Segments(listOf(R.string.legenda_edge_outline, R.string.legenda_edge_shadow, R.string.legenda_edge_glow, R.string.legenda_edge_plate).map { stringResource(it) }, part, area) { part = it }
    // the shadow and the glow are packages on the title's own chain, so they need the title made first
    if (part in 1..2 && clipId == null) return WordsFirst(R.string.ui_type_the_words_first_then_give_them_this)
    androidx.compose.runtime.key(part) {
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Space.m, vertical = Space.s)) {
            when (part) {
                0 -> OutlinePart(vm, style, change)
                1 -> ShadowPart(vm, clipId!!, targets, style, change)
                2 -> GlowPart(vm, clipId!!, targets, area)
                else -> PlatePart(vm, style, change)
            }
        }
    }
}

@Composable
private fun OutlinePart(vm: EditorViewModel, style: JSONObject, change: (String?, JSONObject.() -> Unit) -> Unit) {
    val width = style.optDouble("strokeWidth", 0.0)
    SwatchRow(if (width > 0) style.optString("strokeColor", "#000000") else null, allowNone = true, vm = vm) { c ->
        change(null) {
            if (c == null) {
                put("strokeWidth", 0.0)
            } else {
                put("strokeColor", c)
                if (width <= 0) put("strokeWidth", 0.004)
            }
        }
    }
    ValueSlider(
        value = (width / MAX_STROKE * 100).toFloat().coerceIn(0f, 100f),
        range = 0f..100f,
        label = { "${it.toInt()}" },
        onChange = { v -> change("text-stroke") { put("strokeWidth", v / 100.0 * MAX_STROKE) } },
        onDone = { vm.endGesture() },
        title = "Thickness",
    )
}

@Composable
private fun PlatePart(vm: EditorViewModel, style: JSONObject, change: (String?, JSONObject.() -> Unit) -> Unit) {
    val plate = style.optString("background")
    val hex = plate.take(7).takeIf { it.length == 7 }
    val alpha = if (plate.length == 9) plate.substring(7).toIntOrNull(16) ?: 255 else 255
    SwatchRow(hex, allowNone = true, vm = vm) { c ->
        change(null) { put("background", if (c == null) "" else c + if (alpha < 255) "%02x".format(alpha) else "") }
    }
    if (hex != null) {
        ValueSlider(
            value = alpha / 255f * 100f,
            range = 0f..100f,
            label = { "${it.toInt()}" },
            onChange = { v ->
                change("text-plate-opacity") { put("background", hex + "%02x".format((v / 100f * 255).toInt().coerceIn(0, 255))) }
            },
            onDone = { vm.endGesture() },
            title = "Opacity",
        )
        ValueSlider(
            value = (style.optDouble("backgroundRadius", 0.0135) / MAX_RADIUS * 100).toFloat().coerceIn(0f, 100f),
            range = 0f..100f,
            label = { "${it.toInt()}" },
            onChange = { v -> change("text-plate-radius") { put("backgroundRadius", v / 100.0 * MAX_RADIUS) } },
            onDone = { vm.endGesture() },
            title = "Round",
        )
        // the air between the words and the plate's sides, and above and below them
        ValueSlider(
            value = (style.optDouble("backgroundPaddingX", 0.0315) / MAX_PAD_X * 100).toFloat().coerceIn(0f, 100f),
            range = 0f..100f,
            label = { "${it.toInt()}" },
            onChange = { v -> change("text-plate-width") { put("backgroundPaddingX", v / 100.0 * MAX_PAD_X) } },
            onDone = { vm.endGesture() },
            title = "Width",
        )
        ValueSlider(
            value = (style.optDouble("backgroundPaddingY", 0.018) / MAX_PAD_Y * 100).toFloat().coerceIn(0f, 100f),
            range = 0f..100f,
            label = { "${it.toInt()}" },
            onChange = { v -> change("text-plate-height") { put("backgroundPaddingY", v / 100.0 * MAX_PAD_Y) } },
            onDone = { vm.endGesture() },
            title = "Height",
        )
    }
}

/** The letters' size, weight, slant, underline and capitals. */
@Composable
private fun LetterStylePart(vm: EditorViewModel, style: JSONObject, area: Color, change: (String?, JSONObject.() -> Unit) -> Unit, onWords: (String) -> Unit) {
    Spacer(Modifier.height(Space.s))
    ValueSlider(
        value = (style.optDouble("fontSize", 0.06) * 1000).toFloat(),
        range = 20f..200f,
        label = { "${it.toInt()}" },
        onChange = { v -> change("text-size") { put("fontSize", v / 1000.0) } },
        onDone = { vm.endGesture() },
        title = "Size",
    )
    Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val bold = style.optDouble("fontWeight", 700.0) >= 600
        val italic = style.optBoolean("italic", false)
        StyleTile(bold, { change(null) { put("fontWeight", if (bold) 400 else 700) } }, Modifier.weight(1f), area, stringResource(R.string.legenda_bold)) {
            Text("B", style = Type.BodyStrong.copy(fontSize = 18.sp, color = Palette.Text, fontWeight = FontWeight.Bold))
        }
        StyleTile(italic, { change(null) { put("italic", !italic) } }, Modifier.weight(1f), area, stringResource(R.string.legenda_italic)) {
            Text("I", style = Type.Body.copy(fontSize = 18.sp, color = Palette.Text, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic))
        }
        val underline = style.optBoolean("underline", false)
        StyleTile(underline, { change(null) { put("underline", !underline) } }, Modifier.weight(1f), area, stringResource(R.string.legenda_underline)) {
            Text("U", style = Type.Body.copy(fontSize = 18.sp, color = Palette.Text, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline))
        }
    }
    Heading(stringResource(R.string.legenda_case))
    Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val words = style.optString("content")
        listOf("TT", "tt", "Tt").forEachIndexed { i, label ->
            // the first of the three the words already are, so "OK" reads as capitals, not as each word capitalised
            val now = words.isNotBlank() && CASES.indexOfFirst { it(words) == words } == i
            StyleTile(now, {
                val next = CASES[i](words)
                if (next != words) {
                    onWords(next)
                    change(null) { put("content", next) }
                }
            }, Modifier.weight(1f), area) {
                Text(tr(label), style = Type.BodyStrong.copy(fontSize = 17.sp, color = Palette.Text))
            }
        }
    }
}

/** The curve, then how the words line up and how far apart their letters and lines are. */
@Composable
private fun SpacingPart(vm: EditorViewModel, clipId: String?, targets: () -> List<String>, style: JSONObject, area: Color, change: (String?, JSONObject.() -> Unit) -> Unit) {
    Heading(stringResource(R.string.legenda_curve))
    if (clipId != null) CurvePart(vm, clipId, targets, area) else Text(stringResource(R.string.ui_type_the_words_first_then_give_them_this), style = Type.Small)
    Heading(stringResource(R.string.legenda_align))
    // across: left, centre and right; down, a column per line: the same three read top to bottom
    val vertical = style.optBoolean("vertical", false)
    val align = style.optString("align", "center")
    Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(false, true).forEachIndexed { d, down ->
            listOf("left" to LucideIcons.AlignLeft, "center" to LucideIcons.AlignCenter, "right" to LucideIcons.AlignRight).forEachIndexed { n, (a, icon) ->
                StyleTile(vertical == down && align == a, {
                    change(null) {
                        put("align", a)
                        put("vertical", down)
                    }
                }, Modifier.weight(1f), area, stringResource(R.string.legenda_align_n, d * 3 + n + 1)) {
                    Glyph(icon, Palette.Text, if (down) Modifier.rotate(90f) else Modifier, size = 20.dp)
                }
            }
        }
    }
    ValueSlider(
        value = (style.optDouble("tracking", 0.0) * 1000).toFloat().coerceIn(-10f, 50f),
        range = -10f..50f,
        label = { "${it.toInt()}" },
        onChange = { v -> change("text-tracking") { put("tracking", v / 1000.0) } },
        onDone = { vm.endGesture() },
        title = "Character",
    )
    ValueSlider(
        value = (style.optDouble("lineHeight", 1.2) * 10).toFloat().coerceIn(6f, 30f),
        range = 6f..30f,
        label = { "%.1f".format(it / 10f) },
        onChange = { v -> change("text-leading") { put("lineHeight", v / 10.0) } },
        onDone = { vm.endGesture() },
        title = "Line",
    )
}

/** The Glow part: none or a soft light, then its colour, how strong and how far it spreads. */
@Composable
private fun GlowPart(vm: EditorViewModel, clipId: String, targets: () -> List<String>, area: Color) {
    val glow = styleParams(vm, clipId, GLOW)
    fun glowWith(gesture: String?, edit: JSONObject.() -> Unit) {
        val next = JSONObject((glow ?: JSONObject().put("color", packedColour("#ffffff")).put("strength", 60).put("range", 50)).toString())
        next.edit()
        setStyle(vm, targets(), GLOW, next, gesture)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StyleTile(glow == null, { setStyle(vm, targets(), GLOW, null) }, area = area, describe = stringResource(R.string.legenda_none)) { Glyph(LucideIcons.CircleSlash, Palette.TextSecondary, size = 20.dp) }
        StyleTile(glow != null, { if (glow == null) glowWith(null) {} }, area = area) {
            Text(
                "Aa",
                style = Type.BodyStrong.copy(
                    fontSize = 20.sp,
                    color = Color.White,
                    shadow = androidx.compose.ui.graphics.Shadow(Color.White, androidx.compose.ui.geometry.Offset.Zero, 18f),
                ),
            )
        }
    }
    if (glow == null) return
    SwatchRow(hexColour(glow.optDouble("color", packedColour("#ffffff"))), vm = vm) { c -> glowWith(null) { put("color", packedColour(c ?: "#ffffff")) } }
    ValueSlider(
        value = glow.optDouble("strength", 60.0).toFloat(),
        range = 0f..100f,
        label = { "${it.toInt()}" },
        onChange = { v -> glowWith("text-glow-strength") { put("strength", v.toInt()) } },
        onDone = { vm.endGesture() },
        title = "Intensity",
    )
    ValueSlider(
        value = glow.optDouble("range", 50.0).toFloat(),
        range = 0f..100f,
        label = { "${it.toInt()}" },
        onChange = { v -> glowWith("text-glow-range") { put("range", v.toInt()) } },
        onDone = { vm.endGesture() },
        title = "Range",
    )
}

/**
 * The Shadow part: none or a colour, then how dark, soft, far and which way. The engine's own
 * plain shadow, which the ready-made looks wear, shows here as a black one and gives way to the
 * package's when anything is changed.
 */
@Composable
private fun ShadowPart(vm: EditorViewModel, clipId: String, targets: () -> List<String>, style: JSONObject, change: (String?, JSONObject.() -> Unit) -> Unit) {
    val shadow = styleParams(vm, clipId, SHADOW)
    val plain = style.optBoolean("shadow", false)
    fun shadowWith(gesture: String?, edit: JSONObject.() -> Unit) {
        val next = JSONObject(
            (shadow ?: JSONObject().put("color", packedColour("#000000")).put("opacity", 80).put("blur", 20).put("distance", 20).put("angle", 45)).toString(),
        )
        next.edit()
        // one shadow at a time, and the two changes one undo step
        val fold = gesture ?: "text-shadow"
        if (plain) change(fold) { put("shadow", false) }
        setStyle(vm, targets(), SHADOW, next, fold)
        if (gesture == null) vm.endGesture()
    }
    val chosen = shadow?.let { hexColour(it.optDouble("color", 255.0)) } ?: if (plain) "#000000" else null
    SwatchRow(chosen, allowNone = true, vm = vm) { c ->
        if (c == null) {
            if (plain) change("text-shadow") { put("shadow", false) }
            setStyle(vm, targets(), SHADOW, null, "text-shadow")
            vm.endGesture()
        } else {
            shadowWith(null) { put("color", packedColour(c)) }
        }
    }
    if (chosen == null) return
    val now = shadow ?: JSONObject()
    ValueSlider(
        value = now.optDouble("opacity", 80.0).toFloat(),
        range = 0f..100f,
        label = { "${it.toInt()}" },
        onChange = { v -> shadowWith("text-shadow-opacity") { put("opacity", v.toInt()) } },
        onDone = { vm.endGesture() },
        title = "Opacity",
    )
    ValueSlider(
        value = now.optDouble("blur", 20.0).toFloat(),
        range = 0f..100f,
        label = { "${it.toInt()}" },
        onChange = { v -> shadowWith("text-shadow-blur") { put("blur", v.toInt()) } },
        onDone = { vm.endGesture() },
        title = "Blur",
    )
    ValueSlider(
        value = now.optDouble("distance", 20.0).toFloat(),
        range = 0f..100f,
        label = { "${it.toInt()}" },
        onChange = { v -> shadowWith("text-shadow-distance") { put("distance", v.toInt()) } },
        onDone = { vm.endGesture() },
        title = "Distance",
    )
    ValueSlider(
        value = now.optDouble("angle", 45.0).toFloat(),
        range = -180f..180f,
        label = { "${it.toInt()}°" },
        onChange = { v -> shadowWith("text-shadow-angle") { put("angle", v.toInt()) } },
        onDone = { vm.endGesture() },
        title = "Angle",
    )
}

/** The Curve part: straight or on an arc, then how far it bends either way. */
@Composable
private fun CurvePart(vm: EditorViewModel, clipId: String, targets: () -> List<String>, area: Color) {
    val curve = styleParams(vm, clipId, CURVE)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StyleTile(curve == null, { setStyle(vm, targets(), CURVE, null) }, area = area, describe = stringResource(R.string.legenda_none)) { Glyph(LucideIcons.CircleSlash, Palette.TextSecondary, size = 20.dp) }
        StyleTile(curve != null, { if (curve == null) setStyle(vm, targets(), CURVE, JSONObject().put("bend", 50)) }, area = area) { ArcWord("ABCDE") }
    }
    if (curve == null) return
    ValueSlider(
        value = curve.optDouble("bend", 50.0).toFloat(),
        range = -100f..100f,
        label = { "${it.toInt()}" },
        onChange = { v -> setStyle(vm, targets(), CURVE, JSONObject().put("bend", v.toInt()), "text-curve") },
        onDone = { vm.endGesture() },
        title = "Intensity",
    )
}

/** One of a part's wide tiles, ringed when it is the one chosen. */
@Composable
private fun StyleTile(selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier.width(116.dp), area: Color, describe: String? = null, content: @Composable () -> Unit) {
    SampleCard(selected, area, modifier.height(52.dp), describe, onClick = onClick) { content() }
}

/** A short word set on an arc, each letter turned to the curve: the Curve part's sample. */
@Composable
private fun ArcWord(word: String) {
    Box(Modifier.size(80.dp, 34.dp)) {
        val middle = (word.length - 1) / 2f
        word.forEachIndexed { i, ch ->
            val turn = (i - middle) * 18f
            val rad = Math.toRadians(turn.toDouble())
            Text(
                ch.toString(),
                style = Type.Small.copy(fontSize = 11.sp, color = Palette.Text, fontWeight = FontWeight.SemiBold),
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(x = (40 * kotlin.math.sin(rad)).toFloat().dp, y = (40 * (1 - kotlin.math.cos(rad)) - 4).toFloat().dp)
                    .graphicsLayer { rotationZ = turn },
            )
        }
    }
}

/** A look's tile: "Aa" drawn the way the look would draw the title. */
@Composable
private fun LookTile(look: TextLook, selected: Boolean, area: Color, describe: String, onClick: () -> Unit) {
    SampleCard(selected, area, Modifier.size(56.dp), describe, ground = Color(0xFF3B3E46), onClick = onClick) {
        Box(
            Modifier.clip(RoundedCornerShape(3.dp)).background(look.plate?.let(::color) ?: Color.Transparent)
                .padding(horizontal = 4.dp, vertical = 1.dp),
            contentAlignment = Alignment.Center,
        ) {
            val base = Type.BodyStrong.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold)
            if (look.stroke != null) {
                Text("Aa", style = base.copy(color = color(look.stroke), drawStyle = Stroke(width = 5f)))
            }
            Text("Aa", style = base.copy(color = color(look.color)))
        }
    }
}

/** The spectrum's hues, round the wheel and back to red. */
private val HUES = listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)

/** An RGB colour as `#rrggbb`. */
internal fun hexOf(rgb: Int): String = "#" + Integer.toHexString(rgb and 0xFFFFFF).padStart(6, '0')

/**
 * A row of colours: none (when allowed), the eyedropper (the next tap on the preview gives its
 * colour), a colour of one's own from the spectrum, then the ready ones. The chosen one is ringed.
 */
@Composable
internal fun SwatchRow(selected: String?, allowNone: Boolean = false, vm: EditorViewModel? = null, onPick: (String?) -> Unit) {
    var mixing by remember { mutableStateOf(false) }
    val at = selected?.let { s -> SWATCHES.indexOfFirst { it.equals(s, ignoreCase = true) } } ?: -1
    val own = selected != null && at < 0
    // what comes before the ready colours, for the chosen one to be in sight when the row opens
    val lead = 1 + (if (allowNone) 1 else 0) + (if (vm != null) 1 else 0)
    val row = androidx.compose.foundation.lazy.rememberLazyListState(if (at > 3) at + lead - 2 else 0)
    androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth(), row, verticalAlignment = Alignment.CenterVertically) {
        if (allowNone) {
            item {
                Swatch(Surface.Card, selected == null, stringResource(R.string.legenda_none), { onPick(null) }) { Glyph(LucideIcons.Ban, Palette.TextSecondary, size = 18.dp) }
            }
        }
        if (vm != null) {
            item {
                val picking = vm.pickColor != null
                Swatch(if (picking) Palette.Text else Surface.Card, false, null, {
                    if (picking) {
                        vm.pickColor = null
                    } else {
                        vm.pickColor = { rgb -> onPick(hexOf(rgb)) }
                        vm.message = "Tap the picture to take a colour from it"
                    }
                }) { Glyph(LucideIcons.Pipette, if (picking) Palette.Black else Palette.Text, size = 17.dp, description = "Pick a colour") }
            }
        }
        item {
            Swatch(Color.Transparent, own || mixing, stringResource(R.string.legenda_own_colour), { mixing = !mixing }) {
                Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.sweepGradient(HUES)))
                // the mixed colour itself, inside its wheel
                if (own) Box(Modifier.size(18.dp).clip(CircleShape).background(color(selected!!)))
            }
        }
        items(SWATCHES.size) { i ->
            val hex = SWATCHES[i]
            Swatch(color(hex), i == at, stringResource(R.string.legenda_colour_n, hex), { onPick(hex) }) {
                if (i == at) Glyph(LucideIcons.Check, if (color(hex).luminance() > 0.4f) Color.Black else Color.White, size = 17.dp)
            }
        }
    }
    if (mixing) ColourMixer(selected ?: "#ffffff") { hex -> onPick(hex) }
}

/** One round colour: 34 dp of it in a 44 dp touch, ringed when it is the one in use. */
@Composable
private fun Swatch(fill: Color, on: Boolean, describe: String?, onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {}) {
    Box(
        Modifier.size(44.dp).semantics {
            selected = on
            if (describe != null) contentDescription = describe
        }.press(tick = true, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(40.dp).then(if (on) Modifier.border(2.dp, Palette.Text, CircleShape) else Modifier).padding(3.dp).clip(CircleShape)
                .background(fill).border(0.5.dp, Color(0x40FFFFFF), CircleShape),
            contentAlignment = Alignment.Center,
            content = content,
        )
    }
}

/**
 * A colour of one's own: saturation across and brightness down a square of the hue, the hue on a
 * bar below it. The colour is taken as the finger lifts, so one drag is one change.
 */
@Composable
private fun ColourMixer(start: String, onPick: (String) -> Unit) {
    val hsv = remember(start) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(runCatching { android.graphics.Color.parseColor(start) }.getOrDefault(-1), it) }
    }
    var hue by remember(start) { mutableFloatStateOf(hsv[0]) }
    var saturation by remember(start) { mutableFloatStateOf(hsv[1]) }
    var brightness by remember(start) { mutableFloatStateOf(hsv[2]) }
    val pick by androidx.compose.runtime.rememberUpdatedState(onPick)
    fun hex() = hexOf(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, brightness)))

    /** Follows one finger, handing each place to [at] as fractions of the area, and the colour on as it lifts. */
    fun Modifier.follow(at: (Float, Float) -> Unit) = pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            at((down.position.x / size.width).coerceIn(0f, 1f), (down.position.y / size.height).coerceIn(0f, 1f))
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                at((change.position.x / size.width).coerceIn(0f, 1f), (change.position.y / size.height).coerceIn(0f, 1f))
                change.consume()
            }
            pick(hex())
        }
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.Canvas(
            Modifier.weight(1f).height(110.dp).clip(RoundedCornerShape(6.dp)).follow { x, y ->
                saturation = x
                brightness = 1f - y
            },
        ) {
            drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue, 1f, 1f))))
            drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            val at = androidx.compose.ui.geometry.Offset(saturation * size.width, (1f - brightness) * size.height)
            drawCircle(Color.White, 7.dp.toPx(), at, style = Stroke(2.dp.toPx()))
        }
        Spacer(Modifier.width(12.dp))
        Box(Modifier.size(36.dp).clip(CircleShape).background(Color.hsv(hue, saturation, brightness)).border(1.dp, Color(0x55FFFFFF), CircleShape))
    }
    androidx.compose.foundation.Canvas(
        Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(11.dp)).follow { x, _ -> hue = (x * 360f).coerceIn(0f, 359.9f) },
    ) {
        drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(HUES))
        drawCircle(
            Color.White,
            size.height / 2 - 2.dp.toPx(),
            androidx.compose.ui.geometry.Offset(hue / 360f * size.width, size.height / 2),
            style = Stroke(2.dp.toPx()),
        )
    }
}
