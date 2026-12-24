package io.github.artcraftandroid.capcraft.ui.editor.panels

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.artcraftandroid.capcraft.R
import io.github.artcraftandroid.capcraft.core.ClipView
import io.github.artcraftandroid.capcraft.core.PackageInfo
import io.github.artcraftandroid.capcraft.core.RowKind
import io.github.artcraftandroid.capcraft.core.packages
import io.github.artcraftandroid.capcraft.core.still
import io.github.artcraftandroid.capcraft.engine.Threads
import io.github.artcraftandroid.capcraft.engine.toBitmap
import io.github.artcraftandroid.capcraft.ui.Area
import io.github.artcraftandroid.capcraft.ui.Corner
import io.github.artcraftandroid.capcraft.ui.Glyph
import io.github.artcraftandroid.capcraft.ui.LucideIcons
import io.github.artcraftandroid.capcraft.ui.Motion
import io.github.artcraftandroid.capcraft.ui.Palette
import io.github.artcraftandroid.capcraft.ui.Surface
import io.github.artcraftandroid.capcraft.ui.Type
import io.github.artcraftandroid.capcraft.ui.catalogCategory
import io.github.artcraftandroid.capcraft.ui.catalogName
import io.github.artcraftandroid.capcraft.ui.common.ConfirmDialog
import io.github.artcraftandroid.capcraft.ui.editor.EditorViewModel
import io.github.artcraftandroid.capcraft.ui.editor.Panel
import io.github.artcraftandroid.capcraft.ui.press
import io.github.artcraftandroid.capcraft.ui.tr
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** The engine's packages of [kind], loaded once. */
@Composable
fun rememberPackages(kind: String): List<PackageInfo> {
    val list by produceState(PackageCache.get(kind) ?: emptyList(), kind, PackageCache.version.intValue) {
        value = PackageCache.get(kind) ?: withContext(Threads.thumbnails) { packages(kind) }.also { PackageCache.put(kind, it) }
    }
    return list
}

private object PackageCache {
    private val map = HashMap<String, List<PackageInfo>>()
    /** Bumped when a kind's packages change (a look imported or removed), so its lists read them again. */
    val version = mutableIntStateOf(0)
    @Synchronized fun get(kind: String) = map[kind]
    @Synchronized fun put(kind: String, list: List<PackageInfo>) { map[kind] = list }
    fun changed(kind: String) {
        synchronized(this) { map.remove(kind) }
        version.intValue++
    }
}

/** A tile colour for a package, its own for each id. */
private fun tileBrush(id: String): Brush {
    val h = (id.hashCode() and 0xffffff)
    val hue = (h % 360).toFloat()
    return Brush.linearGradient(listOf(Color.hsv(hue, 0.45f, 0.55f), Color.hsv((hue + 40) % 360, 0.55f, 0.3f)))
}

/**
 * Filters, effects and voice effects. [target] says whether the choice goes on the selected clip's
 * own chain or on a layer over the timeline (a selected layer is re-pointed; otherwise one is added
 * at the playhead).
 */
@Composable
fun PackagesPanel(vm: EditorViewModel, kind: String, target: Panel.Target) {
    // filters and adjustments share one panel, as two tabs
    if (kind == "filter") {
        LookPanel(vm, startTab = 0, target = target)
        return
    }
    if (kind == "audio") {
        AudioEffectsPanel(vm)
        return
    }
    // the header stands in the bar, so the cards get the height
    val library = remember { LibraryState() }
    PanelFrame(stringResource(R.string.ui_effects), vm, tall = true, titleOnTop = true, header = { PackagesHeader(kind, library) }) {
        PackagesContent(vm, kind, target, library)
    }
}

/**
 * Presets, Filters, Adjust and Video quality, one panel with its tabs in the bar as the reference
 * has them. [startTab] is 0 for Filters, 1 for Adjust, 2 for Video quality.
 */
@Composable
fun LookPanel(vm: EditorViewModel, startTab: Int, target: Panel.Target) {
    var tab by remember { mutableIntStateOf(startTab + 1) }
    val library = remember { LibraryState() }
    PanelFrame(
        LOOK_TABS[tab],
        vm,
        tall = true,
        titleOnTop = true,
        header = { Tabs(LOOK_TABS, tab, Area.FILTER.color) { tab = it } },
    ) {
        when (tab) {
            0 -> PresetsContent(vm)
            1 -> PackagesContent(vm, "filter", target, library)
            2 -> AdjustContent(vm)
            else -> QualityContent(vm)
        }
    }
}

private val LOOK_TABS = listOf("Presets", "Filters", "Adjust", "Video quality")

/** Whether package [p] is for the shelf of [kind], and not for a tool of its own. */
internal fun shelvedHere(kind: String, p: PackageInfo) = when (kind) {
    // the colour-correction packages belong to Adjust, not to the filter shelf
    "filter" -> p.id != ADJUST && p.category != "Adjust"
    // keying and masking have tools of their own (Remove BG, Mask), and the colour and
    // detail corrections are Adjust's
    "effect" -> p.category !in setOf("Cutout", "Color", "Basic", "Text")
    else -> true
}

/** The packages on the shelf of [kind]. */
@Composable
internal fun rememberShelved(kind: String): List<PackageInfo> {
    val loaded = rememberPackages(kind)
    return remember(loaded, kind) { loaded.filter { shelvedHere(kind, it) } }
}

private fun areaOf(kind: String) = if (kind == "filter") Area.FILTER else Area.EFFECT

/** The header of the effects' or the filters' library, in the bar or over the cards. */
@Composable
private fun PackagesHeader(kind: String, library: LibraryState, extra: (@Composable () -> Unit)? = null) {
    val all = rememberShelved(kind)
    val fresh = NEW_LOOKS[kind].orEmpty()
    LibraryHeader(
        library,
        stringResource(if (kind == "filter") R.string.ui_search_filters else R.string.ui_search_effects),
        areaOf(kind).color,
        rememberShelves(kind, remember(all) { all.map { it.category }.distinct() }, all.any { it.id in fresh }),
        extra = extra,
    )
}

/** The library of the engine's filters or effects: every card the frame at the playhead through it. */
@Composable
private fun ColumnScope.PackagesContent(vm: EditorViewModel, kind: String, target: Panel.Target, library: LibraryState) {
    val context = LocalContext.current
    val filters = kind == "filter"
    val accent = areaOf(kind).color
    val all = rememberShelved(kind)
    val ids = remember(all) { all.map { it.id }.toSet() }
    val fresh = NEW_LOOKS[kind].orEmpty()
    val kept = remember(Favorites.version.intValue, kind) { Favorites.of(context, kind) }
    val recent = rememberRecents(library, kind)
    val shown = remember(all, library.shelf, library.query, kept, recent) {
        shelved(
            all, library.shelf, library.query, kept, recent, fresh, key = { it.id }, category = { it.category },
            words = { listOf(it.name, catalogName(context, it.id, it.name), it.category, catalogCategory(context, it.category)) },
        )
    }
    fun keep(p: PackageInfo) {
        vm.message = if (Favorites.toggle(context, kind, p.id)) "Added to favorites" else "Removed from favorites"
    }
    val clip = vm.selectedClip
    val layerSelected = clip?.kind == "layer"
    val onClip = target == Panel.Target.Clip && clip != null && !layerSelected
    // the look that is on now, as the chain holds it
    val link: JSONObject? = remember(clip?.json, ids) {
        val chain = clip?.let { vm.clipJson(it.id) }?.optJSONArray("videoEffects")
        (0 until (chain?.length() ?: 0)).map { chain!!.getJSONObject(it) }.firstOrNull { it.optString("id") in ids }
    }
    val current: String? = if (layerSelected) clip.effectId else link?.optString("id")
    val chosen = all.firstOrNull { it.id == current }
    // the pictures as the panel found the clip: drawn again after a choice, every card would show
    // the chosen look under its own
    val revision = remember { vm.timeline?.revision?.toLong() ?: 0L }
    // a look of the user's own: a .cube table from the phone, then shown under Imported and put on
    var importedLook by remember { mutableStateOf<String?>(null) }
    val importLook = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importLook(uri) { id -> PackageCache.changed(kind); importedLook = id }
    }
    var removing by remember { mutableStateOf<PackageInfo?>(null) }
    // the chosen effect's own settings, opened by tapping its card again
    var adjusting by remember(clip?.id) { mutableStateOf(false) }
    // another shelf or a search, from the bar, leaves them
    LaunchedEffect(library.shelf, library.searching) { adjusting = false }

    fun apply(p: PackageInfo?) {
        if (p != null) Recents.add(context, kind, p.id)
        if (onClip) {
            val chain = vm.clipJson(clip.id)?.optJSONArray("videoEffects") ?: JSONArray()
            val next = JSONArray()
            for (i in 0 until chain.length()) {
                val l = chain.getJSONObject(i)
                if (l.optString("id") !in ids) next.put(l)
            }
            if (p != null) next.put(JSONObject().put("id", p.id).put("params", JSONObject()))
            vm.patch(clip.id, JSONObject().put("videoEffects", next))
        } else if (layerSelected) {
            if (p == null) {
                vm.edit { delete(listOf(clip.id)) }
                vm.select(null)
            } else {
                vm.patch(clip.id, JSONObject().put("name", p.name).put("videoEffects", JSONArray().put(JSONObject().put("id", p.id).put("params", JSONObject()))))
            }
        } else if (p != null) {
            vm.addLayer(p.id, p.name)
        }
    }

    LaunchedEffect(all, importedLook) {
        val look = all.firstOrNull { it.id == importedLook } ?: return@LaunchedEffect
        importedLook = null
        library.go(look.category)
        apply(look)
    }
    removing?.let { look ->
        ConfirmDialog(
            "Remove “${look.name}”?",
            "Remove",
            destructive = true,
            onDismiss = { removing = null },
            content = {
                Text(
                    tr("Clips that use it go back to their own colours."),
                    style = Type.Small.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
        ) {
            removing = null
            if (current == look.id) apply(null)
            vm.removeLook(look.id) { PackageCache.changed(kind) }
        }
    }

    run {
        if (adjusting && onClip && chosen != null && !filters) {
            EffectAdjust(vm, clip.id, chosen) { adjusting = false }
            return@run
        }
        if (filters) {
            // a .cube table from the phone, made a filter of the user's own
            PackagesHeader(kind, library) { HeaderTool(LucideIcons.Upload, "Import a .cube look") { importLook.launch(arrayOf("*/*")) } }
        }
        if (shown.isEmpty() && all.isNotEmpty()) {
            LibraryEmpty(library, Modifier.weight(1f))
        } else {
            // a shelf opens at its top
            androidx.compose.runtime.key(library.shelf, library.query) {
                ChoiceGrid(shown.size + 1, Modifier.weight(1f), LIBRARY_COLUMNS) { i ->
                    if (i == 0) {
                        NoneCard(current == null, accent) { apply(null) }
                    } else {
                        val p = shown[i - 1]
                        // a chosen effect with settings of its own offers Adjust on its card
                        val adjustable = !filters && onClip && current == p.id && adjustable(p).isNotEmpty()
                        LibraryCard(
                            catalogName(context, p.id, p.name),
                            current == p.id,
                            accent,
                            onClick = { if (adjustable) adjusting = true else apply(p) },
                            kept = p.id in kept,
                            fresh = p.id in fresh,
                            onLongClick = if (p.id.startsWith("user.")) ({ removing = p }) else ({ keep(p) }),
                        ) {
                            val still = rememberPreview(vm, p.id, revision)
                            if (!filters && current == p.id) MovingPreview(vm, p.id, clip, still) else PreviewPicture(still, p.id)
                            if (adjustable) {
                                Row(
                                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xB3000000)).padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Glyph(LucideIcons.SlidersHorizontal, Color.White, size = 13.dp)
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.ui_adjust), style = Type.Small.copy(color = Color.White, fontSize = 11.sp), maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
        // strength: a layer's opacity, or the package's intensity on a clip
        val knob = chosen?.params?.firstOrNull { it.key == chosen.intensity && it.max > it.min }
        val strength: Float? = remember(clip?.json, chosen) {
            when {
                clip == null || chosen == null -> null
                layerSelected -> (vm.clipJson(clip.id)?.optDouble("opacity", 1.0) ?: 1.0).toFloat() * 100f
                knob == null -> null
                else -> (((link?.optJSONObject("params")?.optDouble(knob.key, knob.default) ?: knob.default) - knob.min) / (knob.max - knob.min) * 100).toFloat()
            }?.coerceIn(0f, 100f)
        }
        // where the finger left it, so the knob does not wait on the engine
        var held by remember(clip?.id, current) { mutableStateOf<Float?>(null) }
        fun setStrength(v: Float) {
            held = v
            val c = clip ?: return
            if (layerSelected) {
                vm.patch(c.id, JSONObject().put("opacity", v / 100.0), gesture = "strength")
            } else if (knob != null) {
                setKnob(vm, c.id, chosen.id, knob.key, knob.min + (knob.max - knob.min) * v / 100.0, "strength")
            }
        }
        LibraryFooter(
            strength?.let { s ->
                FootSlider(stringResource(R.string.lib_strength), held ?: s, 0f..100f, { "${it.roundToInt()}" }, ::setStrength) {
                    held = null
                    vm.endGesture()
                }
            },
            // the clip's look, or no filter, on every picture of the main track
            onAll = if (onClip && (filters || current != null)) ({ lookToAll(vm, clip.id, ids) }) else null,
        )
    }
}

/** The settings of [p] a slider can set: numbers with a range, not colours. */
internal fun adjustable(p: PackageInfo) = p.params.filter { it.max > it.min && it.max < 1e6 }.take(4)

/** Sets knob [key] of the [pkg] link on [clipId]'s chain to [value]. */
internal fun setKnob(vm: EditorViewModel, clipId: String, pkg: String, key: String, value: Double, gesture: String) {
    val chain = vm.clipJson(clipId)?.optJSONArray("videoEffects") ?: return
    for (i in 0 until chain.length()) {
        val link = chain.getJSONObject(i)
        if (link.optString("id") == pkg) link.put("params", (link.optJSONObject("params") ?: JSONObject()).put(key, value))
    }
    vm.patch(clipId, JSONObject().put("videoEffects", chain), gesture)
}

/** A chosen effect's own settings on a clip, each on its slider, as the reference's Adjust shows them. */
@Composable
private fun ColumnScope.EffectAdjust(vm: EditorViewModel, clipId: String, p: PackageInfo, onBack: () -> Unit) {
    val chain = vm.clipJson(clipId)?.optJSONArray("videoEffects")
    val params = (0 until (chain?.length() ?: 0)).map { chain!!.getJSONObject(it) }
        .firstOrNull { it.optString("id") == p.id }?.optJSONObject("params") ?: JSONObject()
    Row(Modifier.fillMaxWidth().height(46.dp).press(onClick = onBack).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(LucideIcons.ChevronLeft, Palette.DockText, size = 20.dp, description = stringResource(R.string.ui_back))
        Spacer(Modifier.width(6.dp))
        Text(catalogName(androidx.compose.ui.platform.LocalContext.current, p.id, p.name), style = Type.BodyStrong)
    }
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        adjustable(p).forEach { knob ->
            androidx.compose.runtime.key(knob.key) {
                // held while the finger is down, so the knob does not wait on the engine
                var held by remember { mutableStateOf<Float?>(null) }
                val step = knob.step.takeIf { it > 0 } ?: 0.0
                ValueSlider(
                    value = held ?: params.optDouble(knob.key, knob.default).toFloat(),
                    range = knob.min.toFloat()..knob.max.toFloat(),
                    label = { v -> if (step >= 1.0) "${v.roundToInt()}" else "%.1f".format(v) },
                    onChange = { v ->
                        val snapped = if (step > 0) (kotlin.math.round(v / step) * step) else v.toDouble()
                        held = snapped.toFloat()
                        setKnob(vm, clipId, p.id, knob.key, snapped, "effect-${knob.key}")
                    },
                    onDone = {
                        held = null
                        vm.endGesture()
                    },
                    title = knob.label,
                )
            }
        }
    }
}

/** The filter or effect on [clipId] (one of [ids], or none) put on every other picture of the main track, in one step. */
private fun lookToAll(vm: EditorViewModel, clipId: String, ids: Set<String>) {
    val chain = vm.clipJson(clipId)?.optJSONArray("videoEffects") ?: JSONArray()
    val link = (0 until chain.length()).map { chain.getJSONObject(it) }.firstOrNull { it.optString("id") in ids }
    val main = vm.timeline?.rows?.firstOrNull { it.kind == RowKind.MAIN } ?: return
    val batch = JSONArray()
    main.clips.filter { it.id != clipId && (it.kind == "video" || it.kind == "image") }.forEach { other ->
        val theirs = vm.clipJson(other.id)?.optJSONArray("videoEffects") ?: JSONArray()
        val next = JSONArray()
        for (i in 0 until theirs.length()) theirs.getJSONObject(i).let { if (it.optString("id") !in ids) next.put(it) }
        if (link != null) next.put(JSONObject(link.toString()))
        batch.put(JSONObject().put("op", "updateClip").put("clipId", other.id).put("patch", JSONObject().put("videoEffects", next)))
    }
    if (batch.length() > 0) {
        vm.edit { applyBatch(batch.toString()) }
        vm.message = "Applied to all"
    }
}

// ── Adjust ──

/**
 * One knob of the Adjust tab: the key it sets, on the engine's Adjust or on [PLUS], its range and
 * where it rests. HSL and Graphs are sheets of their own rather than one slider.
 */
private data class Knob(val key: String, val label: String, val min: Float, val max: Float, val default: Float, val pkg: String = ADJUST)

private const val ADJUST = "concat.adjust"

/** Brilliance, clarity, grain and the bands of HSL: CapCraft's package beside the engine's Adjust. */
private const val PLUS = "capcraft.adjust-plus"

/** The knobs that open a sheet rather than a slider. */
private const val HSL = "hsl"
private const val GRAPHS = "graphs"
private const val WHEELS = "wheels"

/** The knobs in the reference's order. Its Hue is the green-to-magenta tint the engine calls tint. */
private val KNOBS = listOf(
    Knob("brightness", "Brightness", -100f, 100f, 0f),
    Knob("contrast", "Contrast", -100f, 100f, 0f),
    Knob("saturation", "Saturation", -100f, 100f, 0f),
    Knob("brilliance", "Brilliance", -100f, 100f, 0f, PLUS),
    Knob("sharpen", "Sharpen", 0f, 100f, 0f),
    Knob("clarity", "Clarity", -100f, 100f, 0f, PLUS),
    Knob(HSL, "HSL", 0f, 0f, 0f, PLUS),
    Knob(GRAPHS, "Graphs", 0f, 0f, 0f),
    Knob(WHEELS, "Color wheel", 0f, 0f, 0f),
    Knob("highlights", "Highlights", -100f, 100f, 0f),
    Knob("shadows", "Shadows", -100f, 100f, 0f),
    Knob("whites", "Whites", -100f, 100f, 0f),
    Knob("blacks", "Blacks", -100f, 100f, 0f),
    Knob("temperature", "Temp", 2000f, 11000f, 6500f),
    Knob("tint", "Hue", -100f, 100f, 0f),
    Knob("fade", "Fade", 0f, 100f, 0f),
    Knob("vignette", "Vignette", 0f, 100f, 0f),
    Knob("grain", "Grain", 0f, 100f, 0f, PLUS),
)

/** A smart tool before the knobs: worked out from the picture under the playhead, then set on them. */
private class SmartTool(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val colourOnly: Boolean)

private val SMART = listOf(
    SmartTool("Auto adjust", LucideIcons.WandSparkles, colourOnly = false),
    SmartTool("Color correction", LucideIcons.Leaf, colourOnly = true),
)

private val ADJUST_PARTS = listOf("Smart", "Customize")

/** What Color correction keeps of the worked-out adjustments: the colour, not the light. */
private val COLOUR_KEYS = setOf("temperature", "tint", "saturation")

/** Where a preset keeps the [PLUS] knobs, beside the engine's Adjust ones. */
private const val PRESET_PLUS = "_plus"

/** Picture adjustments: on the selected picture's own chain, or as an adjustment layer. */
@Composable
fun AdjustPanel(vm: EditorViewModel) = LookPanel(vm, startTab = 1, target = Panel.Target.Clip)

/**
 * The effects and filters kept by a long press, for the bookmark tab at the head of their shelf,
 * on this phone. The reference keeps them in an account; there are no accounts here.
 */
object Favorites {
    private const val FILE = "capcraft-favorites"

    /** Bumped on every change, so the shelves showing them redraw. */
    val version = androidx.compose.runtime.mutableIntStateOf(0)

    fun of(context: android.content.Context, kind: String): Set<String> =
        context.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE).getStringSet(kind, emptySet()).orEmpty()

    /** Keeps [id] among [kind]'s favourites, or lets it go; true when it is kept. */
    fun toggle(context: android.content.Context, kind: String, id: String): Boolean {
        val now = of(context, kind).toMutableSet()
        val kept = now.add(id) || run { now.remove(id); false }
        context.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE).edit().putStringSet(kind, now).apply()
        version.intValue++
        return kept
    }
}

/** Adjustments the user kept, by name, on this phone. */
object AdjustPresets {
    private const val FILE = "capcraft-presets"
    private const val KEY = "adjust"

    fun all(context: android.content.Context): List<Pair<String, JSONObject>> {
        val raw = context.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        val list = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until list.length()).mapNotNull { i ->
            val o = list.optJSONObject(i) ?: return@mapNotNull null
            o.optString("name") to (o.optJSONObject("params") ?: JSONObject())
        }
    }

    private fun write(context: android.content.Context, items: List<Pair<String, JSONObject>>) {
        val list = JSONArray()
        items.forEach { (name, params) -> list.put(JSONObject().put("name", name).put("params", params)) }
        context.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE).edit().putString(KEY, list.toString()).apply()
    }

    /** Keeps [params] as a new preset and returns the name it was given. */
    fun save(context: android.content.Context, params: JSONObject): String {
        val items = all(context)
        val used = items.map { it.first }.toSet()
        val name = (1..999).map { "Preset $it" }.first { it !in used }
        write(context, listOf(name to params) + items)
        return name
    }

    fun remove(context: android.content.Context, name: String) = write(context, all(context).filter { it.first != name })
}

/** The params of the [pkg] link on [clipId]'s chain, or empty. */
private fun linkParams(vm: EditorViewModel, clipId: String?, pkg: String): JSONObject =
    clipId?.let { vm.clipJson(it) }?.optJSONArray("videoEffects")?.let { chain ->
        (0 until chain.length()).map { chain.getJSONObject(it) }.firstOrNull { it.optString("id") == pkg }?.optJSONObject("params")
    } ?: JSONObject()

/**
 * [chain] with the Adjust links set to [adjust] and [plus] (none where empty), the engine's first
 * and CapCraft's straight after, the chain's other links as they were. With [layer] the engine's
 * link stays even with nothing set: an adjustment layer is known by it, and one left with only
 * CapCraft's was no longer taken for one, so the next move started another layer.
 */
private fun withAdjust(chain: JSONArray, adjust: JSONObject, plus: JSONObject, layer: Boolean = false): JSONArray {
    val next = JSONArray()
    var placed = false
    fun place() {
        if (adjust.length() > 0 || layer) next.put(JSONObject().put("id", ADJUST).put("params", adjust))
        if (plus.length() > 0) next.put(JSONObject().put("id", PLUS).put("params", plus))
        placed = true
    }
    for (i in 0 until chain.length()) {
        val link = chain.getJSONObject(i)
        when (link.optString("id")) {
            ADJUST, PLUS -> if (!placed) place()
            else -> next.put(link)
        }
    }
    if (!placed) place()
    return next
}

/**
 * Whether Adjust works on [clip]: a video, a picture, or an adjustment layer - one made with the
 * engine's Adjust, or one an earlier build left with only CapCraft's.
 */
private fun takesAdjust(clip: ClipView?): Boolean =
    clip != null && (clip.kind == "video" || clip.kind == "image" || (clip.kind == "layer" && (clip.effectId == ADJUST || clip.effectId == PLUS)))

/** The Presets tab: the adjustments kept with Save preset, put on the selected clip by a tap. */
@Composable
private fun ColumnScope.PresetsContent(vm: EditorViewModel) {
    val context = vm.getApplication<android.app.Application>()
    var items by remember { mutableStateOf(AdjustPresets.all(context)) }
    val clip = vm.selectedClip
    val visual = takesAdjust(clip)
    fun apply(params: JSONObject) {
        val c = clip?.takeIf { visual }
        if (c == null) {
            vm.message = "Choose a clip to put the preset on"
            return
        }
        val adjust = JSONObject(params.toString()).apply { remove(PRESET_PLUS) }
        val plus = params.optJSONObject(PRESET_PLUS)?.let { JSONObject(it.toString()) } ?: JSONObject()
        val chain = vm.clipJson(c.id)?.optJSONArray("videoEffects") ?: JSONArray()
        vm.patch(c.id, JSONObject().put("videoEffects", withAdjust(chain, adjust, plus, layer = c.kind == "layer")))
    }
    if (items.isEmpty()) {
        Text(
            tr("Adjust a clip, then tap Save preset in Adjust to keep the look here."),
            style = Type.Small.copy(color = Palette.TextSecondary),
            modifier = Modifier.padding(20.dp),
        )
        return
    }
    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
        items(items.size) { i ->
            val (name, params) = items[i]
            val keys = params.keys().asSequence().filter { it != PRESET_PLUS } +
                (params.optJSONObject(PRESET_PLUS)?.keys()?.asSequence() ?: emptySequence())
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).press(tick = true) { apply(params) }.padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(36.dp).clip(Corner.Chip).background(Surface.Field), contentAlignment = Alignment.Center) {
                    Glyph(LucideIcons.SlidersHorizontal, Palette.DockText, size = 18.dp)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, style = Type.Body.copy(color = Palette.Text))
                    Text(
                        tr(keys.map { key -> KNOBS.firstOrNull { it.key == key }?.label ?: if (key in HSL_KEYS) "HSL" else if ("." in key) "Graphs" else key }
                            .distinct().joinToString(" · ")),
                        style = Type.Small.copy(fontSize = 11.sp, color = Palette.TextSecondary),
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
                Box(
                    Modifier.size(44.dp).press { AdjustPresets.remove(context, name); items = AdjustPresets.all(context) },
                    contentAlignment = Alignment.Center,
                ) { Glyph(LucideIcons.Trash2, Palette.TextSecondary, size = 18.dp, description = "Delete $name") }
            }
        }
    }
}

/**
 * The Adjust tab: Smart and Customize over one row of round buttons - the smart tools, then a knob
 * each in the reference's order - the chosen one's slider under them (HSL, Graphs and Color wheel
 * open sheets instead), and Reset, Apply to all and Save preset below.
 */
@Composable
private fun ColumnScope.AdjustContent(vm: EditorViewModel) {
    // a knob by its place in KNOBS; a smart tool as -1 - its place in SMART
    var which by remember { mutableIntStateOf(0) }
    var sheet by remember { mutableStateOf<String?>(null) }
    val clip = vm.selectedClip
    val visual = takesAdjust(clip)
    val target = if (visual) clip else null
    val adjust = remember(target?.json) { linkParams(vm, target?.id, ADJUST) }
    val plus = remember(target?.json) { linkParams(vm, target?.id, PLUS) }
    val knob = KNOBS[which.coerceAtLeast(0)]
    val smart = SMART.getOrNull(-1 - which)
    val scope = rememberCoroutineScope()
    val row = androidx.compose.foundation.lazy.rememberLazyListState()
    // which of Smart and Customize is lit: the one last tapped, or the chosen tool's
    var section by remember { mutableIntStateOf(1) }
    // what a smart tool worked out from the picture, at full strength, under the clip and tool it was
    // for (the clip's view is new after every edit), and how much of it is on
    var found by remember { mutableStateOf<Pair<String, JSONObject>?>(null) }
    var strength by remember { mutableFloatStateOf(100f) }
    var reading by remember { mutableStateOf(false) }
    fun paramsOf(k: Knob) = if (k.pkg == PLUS) plus else adjust
    var value by remember(target?.id, which) { mutableFloatStateOf(paramsOf(knob).optDouble(knob.key, knob.default.toDouble()).toFloat()) }
    // an adjustment layer asked for and not yet selected: a drag's next moves come before it is there
    var layerAsked by remember(target?.id) { mutableStateOf(false) }

    /** Sets knobs of [pkg] (null clears one) on the selected picture, or starts an adjustment layer when there is none. */
    fun setKeys(pkg: String, values: Map<String, Double?>, gesture: String?) {
        val c = target
        if (c == null) {
            // nothing to adjust: one adjustment layer at the playhead, which the next move edits
            if (!layerAsked) {
                layerAsked = true
                vm.addLayer(ADJUST, "Adjust")
            }
            return
        }
        val chain = vm.clipJson(c.id)?.optJSONArray("videoEffects") ?: JSONArray()
        val a = linkParams(vm, c.id, ADJUST)
        val b = linkParams(vm, c.id, PLUS)
        val into = if (pkg == PLUS) b else a
        values.forEach { (key, v) -> if (v == null) into.remove(key) else into.put(key, v) }
        vm.patch(c.id, JSONObject().put("videoEffects", withAdjust(chain, a, b, layer = c.kind == "layer")), gesture)
    }

    fun reset() {
        val c = target ?: return
        val chain = vm.clipJson(c.id)?.optJSONArray("videoEffects") ?: return
        vm.patch(c.id, JSONObject().put("videoEffects", withAdjust(chain, JSONObject(), JSONObject(), layer = c.kind == "layer")))
        value = knob.default
    }

    /** [base] put on the knobs at [percent], each step from neutral scaled, the temperature from 6500. */
    fun putFound(base: JSONObject, percent: Float, gesture: String?) {
        val values = base.keys().asSequence().associateWith { key ->
            val v = base.optDouble(key)
            if (key == "temperature") 6500 + (v - 6500) * percent / 100 else v * percent / 100
        }
        setKeys(ADJUST, values, gesture)
    }

    /** Reads the picture under the playhead and puts what [tool] makes of it on the knobs. */
    fun runSmart(tool: SmartTool) {
        val c = target?.takeIf { it.kind == "video" || it.kind == "image" } ?: run {
            vm.message = "Choose a video or photo first"
            return
        }
        val key = "${c.id}:${-1 - SMART.indexOf(tool)}"
        reading = true
        scope.launch {
            val speed = c.speed.takeIf { it > 0 } ?: 1.0
            val at = if (c.kind == "video") {
                (c.sourceStartUs + ((vm.playhead - c.startUs).coerceIn(0, c.durationUs) * speed).toLong())
                    .coerceIn(c.sourceStartUs, maxOf(c.sourceStartUs, c.mediaDurationUs - 50_000))
            } else {
                0L
            }
            val all = withContext(Threads.thumbnails) {
                runCatching { still(c.path, at, 160u).toBitmap()?.let(::autoAdjustments) }.getOrNull()
            }
            reading = false
            if (all == null) {
                vm.message = "Could not read the picture"
                return@launch
            }
            val base = JSONObject()
            all.keys().forEach { key -> if (!tool.colourOnly || key in COLOUR_KEYS) base.put(key, all.get(key)) }
            if (base.length() == 0) {
                vm.message = "The picture already looks balanced"
                return@launch
            }
            found = key to base
            strength = 100f
            putFound(base, 100f, null)
        }
    }

    /** The selected clip's adjustments kept as a preset, to put on other clips later. */
    fun savePreset() {
        if (target == null || adjust.length() + plus.length() == 0) {
            vm.message = "Adjust something first"
            return
        }
        val kept = JSONObject(adjust.toString())
        if (plus.length() > 0) kept.put(PRESET_PLUS, JSONObject(plus.toString()))
        val saved = AdjustPresets.save(vm.getApplication(), kept)
        vm.message = "Saved as $saved"
    }

    /** The selected clip's adjustments, on every picture of the main track too. */
    fun applyToAll() {
        val c = target ?: return
        val a = linkParams(vm, c.id, ADJUST)
        val b = linkParams(vm, c.id, PLUS)
        val main = vm.timeline?.rows?.firstOrNull { it.kind == RowKind.MAIN } ?: return
        val batch = JSONArray()
        main.clips.filter { it.id != c.id && (it.kind == "video" || it.kind == "image") }.forEach { other ->
            val chain = vm.clipJson(other.id)?.optJSONArray("videoEffects") ?: JSONArray()
            val next = withAdjust(chain, JSONObject(a.toString()), JSONObject(b.toString()))
            batch.put(JSONObject().put("op", "updateClip").put("clipId", other.id).put("patch", JSONObject().put("videoEffects", next)))
        }
        if (batch.length() > 0) {
            vm.edit { applyBatch(batch.toString()) }
            vm.message = "Applied to all"
        }
    }

    run {
        // an open sheet takes the place of the tools, so a phone with less height still shows all of it;
        // its fold-away button brings them back
        if (sheet == null) {
            // Smart and Customize: where each part of the row starts, the lit one where the row was sent
            Tabs(ADJUST_PARTS, section, Area.FILTER.color) { i ->
                section = i
                scope.launch { row.animateScrollToItem(if (i == 0) 0 else SMART.size + 1) }
            }
            LazyRow(Modifier.fillMaxWidth(), state = row, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp), verticalAlignment = Alignment.Top) {
                items(SMART.size) { i ->
                    val tool = SMART[i]
                    AdjustTool(tool.label, which == -1 - i, changed = false, onClick = {
                        which = -1 - i
                        section = 0
                        sheet = null
                        runSmart(tool)
                    }) { tint -> Glyph(tool.icon, tint, size = 22.dp) }
                }
                item {
                    Box(Modifier.padding(top = 18.dp, start = 4.dp, end = 4.dp).size(1.dp, 26.dp).background(Surface.Line))
                }
                items(KNOBS.size) { i ->
                    val k = KNOBS[i]
                    val changed = when (k.key) {
                        HSL -> HSL_KEYS.any { plus.optDouble(it, 0.0) != 0.0 }
                        GRAPHS -> CURVE_KEYS.any { adjust.has(it) }
                        WHEELS -> WHEEL_KEYS.any { adjust.optDouble(it, 0.0) != 0.0 }
                        else -> paramsOf(k).has(k.key) && paramsOf(k).optDouble(k.key) != k.default.toDouble()
                    }
                    AdjustTool(k.label, i == which, changed, onClick = {
                        which = i
                        section = 1
                        sheet = k.key.takeIf { it == HSL || it == GRAPHS || it == WHEELS }
                    }) { tint ->
                        if (k.key == HSL) {
                            Text("HSL", style = Type.Small.copy(fontSize = 13.sp, color = tint))
                        } else {
                            Glyph(knobIcon(k.key), tint, size = 22.dp)
                        }
                    }
                }
            }
        }
        when (sheet) {
            HSL -> {
                HslSheet(plus, { values, gesture -> setKeys(PLUS, values, gesture) }, { vm.endGesture() }) { sheet = null }
                return@run
            }
            GRAPHS -> {
                GraphsSheet(adjust, { values, gesture -> setKeys(ADJUST, values, gesture) }, { vm.endGesture() }) { sheet = null }
                return@run
            }
            WHEELS -> {
                WheelsSheet(adjust, { values, gesture -> setKeys(ADJUST, values, gesture) }, { vm.endGesture() }) { sheet = null }
                return@run
            }
        }
        Spacer(Modifier.height(18.dp))
        val narrow = Modifier.padding(horizontal = 56.dp)
        if (smart != null) {
            // how much of what the smart tool worked out is on
            val base = found?.takeIf { it.first == "${target?.id}:$which" }?.second
            when {
                reading -> Text(stringResource(R.string.ui_reading_the_picture), style = Type.Small, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp))
                base != null -> ValueSlider(
                    value = strength,
                    range = 0f..100f,
                    label = { v -> "${v.roundToInt()}" },
                    onChange = { v ->
                        strength = v
                        putFound(base, v, "adjust-smart")
                    },
                    onDone = { vm.endGesture() },
                    modifier = narrow,
                    filled = true,
                )
            }
        } else if (knob.key != HSL && knob.key != GRAPHS && knob.key != WHEELS) {
            ValueSlider(
                value = value,
                range = knob.min..knob.max,
                label = { v -> "${v.roundToInt()}" },
                onChange = { v ->
                    value = if (abs(v - knob.default) < (knob.max - knob.min) * 0.02f) knob.default else v
                    setKeys(knob.pkg, mapOf(knob.key to value.toDouble()), "adjust-${knob.key}")
                },
                onDone = { vm.endGesture() },
                modifier = narrow,
                filled = true,
            )
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            FootTool(LucideIcons.RotateCcw, stringResource(R.string.ui_reset), ::reset)
            FootTool(LucideIcons.Bookmark, stringResource(R.string.ui_save_preset), ::savePreset)
            Spacer(Modifier.weight(1f))
            AllButton(::applyToAll)
        }
    }
}

/**
 * One of Adjust's round buttons: a circle and its name under it, both cyan when chosen,
 * and a dot on the circle when what it sets has been moved.
 */
@Composable
private fun AdjustTool(label: String, selected: Boolean, changed: Boolean, onClick: () -> Unit, icon: @Composable (Color) -> Unit) {
    val tint = if (selected) Palette.Accent else Palette.DockText
    Column(
        Modifier.width(68.dp).press(onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(48.dp)) {
            Box(
                Modifier.fillMaxSize().clip(CircleShape).background(Surface.Card).then(if (selected) Modifier.border(1.5.dp, Palette.Accent, CircleShape) else Modifier),
                contentAlignment = Alignment.Center,
            ) { icon(tint) }
            if (changed) {
                Box(Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 2.dp).size(7.dp).clip(CircleShape).background(Palette.Accent))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            tr(label),
            style = Type.Small.copy(fontSize = 11.sp, color = tint, fontWeight = FontWeight.Medium),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 2,
        )
    }
}

private fun knobIcon(key: String) = when (key) {
    "brightness" -> LucideIcons.Sun
    "contrast" -> LucideIcons.Contrast
    "saturation" -> LucideIcons.Droplet
    "brilliance" -> LucideIcons.SunMedium
    "sharpen" -> LucideIcons.Diamond
    "clarity" -> LucideIcons.Triangle
    GRAPHS -> LucideIcons.Spline
    WHEELS -> LucideIcons.Aperture
    "highlights" -> LucideIcons.Circle
    "shadows" -> LucideIcons.CircleDashed
    "whites" -> LucideIcons.Square
    "blacks" -> LucideIcons.SquareDashed
    "temperature" -> LucideIcons.Thermometer
    "tint" -> LucideIcons.Palette
    "fade" -> LucideIcons.Blend
    "vignette" -> LucideIcons.Aperture
    "grain" -> LucideIcons.Sparkles
    else -> LucideIcons.Circle
}



/** The frame at the playhead with package [id] over it, drawn by the engine, as a picker tile. */
@Composable
internal fun PreviewTile(vm: EditorViewModel, id: String) = PreviewPicture(rememberPreview(vm, id, vm.timeline?.revision?.toLong() ?: 0L), id)

/** Where the cards' frames are taken: the playhead to half a second, or -1 while it plays. */
@Composable
private fun rememberPlace(vm: EditorViewModel): Long {
    val place by remember(vm) { derivedStateOf { if (vm.playing) -1L else vm.playhead / STEP_US * STEP_US } }
    return place
}

private const val STEP_US = 500_000L

/** A card's frame with its short side [side] pixels, in the project's shape. */
private fun frameSize(vm: EditorViewModel, side: Int): Pair<UInt, UInt> {
    val t = vm.timeline
    val (w, h) = if (t != null && t.width > t.height) (side * t.width.toInt() / t.height.toInt()) to side else
        side to (side * (t?.height?.toInt() ?: 16) / (t?.width?.toInt() ?: 9))
    return w.coerceAtLeast(2).toUInt() to h.coerceAtLeast(2).toUInt()
}

/**
 * The current frame through package [id], made off the main thread and kept under the timeline's
 * [revision]. While it plays, the picture there stays: the engine's decoders are the preview's.
 */
@Composable
private fun rememberPreview(vm: EditorViewModel, id: String, revision: Long): android.graphics.Bitmap? {
    val s = vm.session
    val place = rememberPlace(vm)
    fun key(at: Long) = "${vm.path}|$id|$revision|$at"
    // held per package: a grid slot handed to another package starts from that one's picture, never
    // the last one's; an edit or a move of the playhead keeps the old picture until the new is drawn
    val picture = remember(id) { mutableStateOf(if (place < 0) null else TileCache.get(key(place))) }
    LaunchedEffect(vm.path, id, revision, place) {
        if (place < 0 && picture.value != null) return@LaunchedEffect
        val at = if (place < 0) vm.playhead / STEP_US * STEP_US else place
        val key = key(at)
        TileCache.get(key)?.let { picture.value = it; return@LaunchedEffect }
        if (s == null) return@LaunchedEffect
        // the short side about as many pixels as a card is wide, so the cropped picture stays sharp
        val (w, h) = frameSize(vm, if (Motion.calm) 216 else 288)
        withContext(Threads.thumbnails) { runCatching { s.frameWith(at, id, w, h) }.getOrNull()?.toBitmap() }?.let {
            TileCache.put(key, it)
            picture.value = it
        }
    }
    return picture.value
}

/** How many frames the chosen effect's card runs through, and how far apart they are. */
private const val MOVES = 8
private const val MOVE_US = 120_000L

/** No package: the engine passes an id it does not know, so this is the frame as edited. */
private const val PLAIN = "capcraft.none"

/**
 * The chosen effect's card, moving: a few small frames from the playhead on, made one after another
 * once the choice has settled, and none while it plays or on the lightest phones. Until they are all
 * in, and wherever they cannot be had, it is the [still].
 */
@Composable
private fun MovingPreview(vm: EditorViewModel, id: String, clip: ClipView?, still: android.graphics.Bitmap?) {
    val s = vm.session
    val place = rememberPlace(vm)
    val revision = vm.timeline?.revision?.toLong() ?: 0L
    val calm = Motion.calm
    val frames = remember(id) { mutableStateOf<List<android.graphics.Bitmap>>(emptyList()) }
    LaunchedEffect(vm.path, id, revision, place, calm) {
        if (s == null || calm || place < 0 || motionless(coroutineContext)) return@LaunchedEffect
        // a tap on the next card, or a slider still moving, starts nothing
        delay(500)
        val span = (MOVES - 1) * MOVE_US
        val at = place.coerceAtMost((vm.timeline?.durationUs ?: 0L) - span - MOVE_US).coerceAtLeast(0L)
        // where the clip that has the effect is in sight the edit shows it already
        val applied = clip != null && at >= clip.startUs && at + span < clip.startUs + clip.durationUs
        val key = "${vm.path}|$id|$revision|$at|$applied"
        MoveCache.get(key)?.let { frames.value = it; return@LaunchedEffect }
        val (w, h) = frameSize(vm, 176)
        val made = ArrayList<android.graphics.Bitmap>(MOVES)
        for (i in 0 until MOVES) {
            made += withContext(Threads.thumbnails) {
                runCatching { s.frameWith(at + i * MOVE_US, if (applied) PLAIN else id, w, h) }.getOrNull()?.toBitmap()
            } ?: return@LaunchedEffect
        }
        MoveCache.put(key, made)
        frames.value = made
    }
    val moving = frames.value.size == MOVES && !calm && place >= 0
    var step by remember(id) { mutableIntStateOf(0) }
    LaunchedEffect(id, moving) {
        while (moving) {
            delay(MOVE_US / 1000)
            step = (step + 1) % MOVES
        }
    }
    PreviewPicture(if (moving) frames.value[step] else still, id)
}

/** The frame at the playhead as [clip]'s edit shows it, a card's size, while [on] and the playhead is over the clip. */
@Composable
internal fun rememberEdited(vm: EditorViewModel, clip: ClipView, on: Boolean): androidx.compose.ui.graphics.ImageBitmap? {
    val s = vm.session
    val place = rememberPlace(vm)
    val revision = vm.timeline?.revision?.toLong() ?: 0L
    val picture = remember(clip.id, on) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(vm.path, clip.id, revision, place, on) {
        if (s == null || !on || place < 0) return@LaunchedEffect
        // the playhead's half second may begin just before the clip does
        val at = maxOf(place, clip.startUs)
        if (at >= clip.startUs + clip.durationUs) { picture.value = null; return@LaunchedEffect }
        val (w, h) = frameSize(vm, if (Motion.calm) 216 else 288)
        withContext(Threads.thumbnails) { runCatching { s.frameWith(at, PLAIN, w, h) }.getOrNull()?.toBitmap() }?.let { picture.value = it.asImageBitmap() }
    }
    return picture.value
}

/** Whether the system's "remove animations" is on: nothing loops then. */
private fun motionless(context: kotlin.coroutines.CoroutineContext) = context[androidx.compose.ui.MotionDurationScale]?.scaleFactor == 0f

@Composable
private fun PreviewPicture(b: android.graphics.Bitmap?, id: String) {
    if (b == null) {
        Box(Modifier.fillMaxSize().background(tileBrush(id)))
    } else {
        androidx.compose.foundation.Image(
            b.asImageBitmap(), contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            // a tall picture keeps its upper part, where a face is
            alignment = androidx.compose.ui.BiasAlignment(0f, -0.35f),
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** The chosen cards' moving frames, the last few of them: up to 6 MB. */
private object MoveCache {
    private val cache = object : android.util.LruCache<String, List<android.graphics.Bitmap>>(6 shl 20) {
        override fun sizeOf(key: String, value: List<android.graphics.Bitmap>) = value.sumOf { it.allocationByteCount }
    }
    fun get(key: String): List<android.graphics.Bitmap>? = cache.get(key)
    fun put(key: String, frames: List<android.graphics.Bitmap>) { cache.put(key, frames) }
}

/** Picker tiles, kept while the panel is reopened: up to 32 MB of them. */
private object TileCache {
    private val cache = object : android.util.LruCache<String, android.graphics.Bitmap>(32 shl 20) {
        override fun sizeOf(key: String, value: android.graphics.Bitmap) = value.allocationByteCount
    }
    fun get(key: String): android.graphics.Bitmap? = cache.get(key)
    fun put(key: String, b: android.graphics.Bitmap) { cache.put(key, b) }
}
