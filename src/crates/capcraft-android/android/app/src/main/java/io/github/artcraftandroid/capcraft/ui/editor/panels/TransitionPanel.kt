package io.github.artcraftandroid.capcraft.ui.editor.panels

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.artcraftandroid.capcraft.R
import io.github.artcraftandroid.capcraft.core.ClipView
import io.github.artcraftandroid.capcraft.core.RowKind
import io.github.artcraftandroid.capcraft.ui.Area
import io.github.artcraftandroid.capcraft.ui.Motion
import io.github.artcraftandroid.capcraft.ui.catalogCategory
import io.github.artcraftandroid.capcraft.ui.catalogName
import io.github.artcraftandroid.capcraft.ui.editor.EditorViewModel
import io.github.artcraftandroid.capcraft.ui.editor.Thumbs
import org.json.JSONArray
import org.json.JSONObject

/** The tab order for the engine's transition categories; any others follow. */
internal val TRANSITION_ORDER = listOf(
    "Basic", "Dissolve", "Slide", "Zoom", "Wipe", "Spin", "Camera", "Light", "3D", "Glitch", "Tech", "Mask", "Distort",
    "Paper", "Glass", "Liquid",
)

/** A frame of a clip for a transition tile: its last when [end], else its first. */
internal fun cutFrame(c: ClipView, end: Boolean): android.graphics.Bitmap? = when (c.kind) {
    "video" -> {
        val at = if (end) c.sourceStartUs + (c.durationUs * c.speed).toLong() - 50_000 else c.sourceStartUs
        Thumbs.still(c.path, at.coerceIn(c.sourceStartUs, maxOf(c.sourceStartUs, c.mediaDurationUs - 50_000)), 240)
    }
    "image" -> Thumbs.still(c.path, 0, 240)
    else -> null
}

/** The transitions into the clip [clipId], each card turning the cut's own two frames its way. */
@Composable
internal fun TransitionPanel(vm: EditorViewModel, clipId: String) {
    val clip = vm.clip(clipId) ?: run { vm.panel = null; return }
    val context = LocalContext.current
    val accent = Area.MOTION.color
    val packages = rememberPackages("transition")
    val json = remember(clip.json) { vm.clipJson(clip.id)?.optJSONObject("transitionIn") }
    val main = vm.timeline?.rows?.firstOrNull { it.kind == RowKind.MAIN }
    val at = main?.clips?.indexOfFirst { it.id == clipId } ?: -1
    val before = main?.clips?.getOrNull(at - 1)
    val after = main?.clips?.getOrNull(at)
    // as long as half the shorter side, to a tenth of a second
    val shorter = listOfNotNull(before?.durationUs, after?.durationUs).minOrNull() ?: 6_000_000L
    val longest = ((shorter / 2 / 100_000L) / 10f).coerceIn(0.2f, 3f)
    var duration by remember(clipId) { mutableFloatStateOf((json?.optDouble("duration", 0.5) ?: 0.5).toFloat().coerceIn(0.1f, longest)) }
    var chosen by remember(clipId) { mutableStateOf(json?.optString("id")?.takeIf { it.isNotEmpty() }) }
    // the sheet stands tall for browsing and sinks once one is chosen, to show it on the picture
    var browsing by remember(clipId) { mutableStateOf(chosen == null) }

    val library = remember { LibraryState() }
    val fresh = NEW_LOOKS["transition"].orEmpty()
    val kept = remember(Favorites.version.intValue) { Favorites.of(context, "transition") }
    val recent = rememberRecents(library, "transition")
    val shelves = rememberShelves("transition", remember(packages) { packages.map { it.category }.distinct() }, packages.any { it.id in fresh })
    val shown = remember(packages, library.shelf, library.query, kept, recent) {
        shelved(
            packages, library.shelf, library.query, kept, recent, fresh, key = { it.id }, category = { it.category },
            words = { listOf(it.name, catalogName(context, it.id, it.name), it.category, catalogCategory(context, it.category)) },
        )
    }

    // the frames either side of the cut, once they are made
    @Suppress("UNUSED_VARIABLE") val thumbs = Thumbs.version.intValue
    val fromBitmap = before?.let { cutFrame(it, end = true) }
    val toBitmap = after?.let { cutFrame(it, end = false) }
    val from = remember(fromBitmap) { fromBitmap?.asImageBitmap() }
    val to = remember(toBitmap) { toBitmap?.asImageBitmap() }
    val clock = rememberLoop(on = !Motion.calm && !vm.playing, from = 350, to = 1450, total = 1800, rest = 0.4f)

    fun applyTo(id: String?, d: Float, all: Boolean) {
        val value: Any = if (id == null) JSONObject.NULL else JSONObject().put("id", id).put("duration", d.toDouble())
        val targets = if (all) main?.clips?.drop(1)?.map { it.id } ?: return else listOf(clipId)
        val batch = JSONArray()
        targets.forEach { batch.put(JSONObject().put("op", "updateClip").put("clipId", it).put("patch", JSONObject().put("transitionIn", value))) }
        vm.edit { applyBatch(batch.toString()) }
    }

    PanelFrame(stringResource(R.string.ui_transitions), vm, tall = !browsing, towering = browsing, titleOnTop = true, header = {
        LibraryHeader(library, stringResource(R.string.ui_search_transitions), accent, shelves)
    }) {
        if (shown.isEmpty() && packages.isNotEmpty()) {
            LibraryEmpty(library, Modifier.weight(1f))
        } else {
            // a shelf opens at its top
            key(library.shelf, library.query) {
                ChoiceGrid(shown.size + 1, Modifier.weight(1f), LIBRARY_COLUMNS) { i ->
                    if (i == 0) {
                        NoneCard(chosen == null, accent) { chosen = null; applyTo(null, duration, false) }
                    } else {
                        val p = shown[i - 1]
                        LibraryCard(
                            catalogName(context, p.id, p.name),
                            chosen == p.id,
                            accent,
                            onClick = {
                                chosen = p.id
                                browsing = false
                                Recents.add(context, "transition", p.id)
                                applyTo(p.id, duration, false)
                            },
                            kept = p.id in kept,
                            fresh = p.id in fresh,
                            onLongClick = { vm.message = if (Favorites.toggle(context, "transition", p.id)) "Added to favorites" else "Removed from favorites" },
                        ) { TransitionGlyph(p.id, clock, from, to, Modifier.fillMaxSize()) }
                    }
                }
            }
        }
        if (chosen != null) {
            LibraryFooter(
                FootSlider(stringResource(R.string.lib_length), duration, 0.1f..longest, { "%.1fs".format(it) }, { duration = it }) {
                    applyTo(chosen, duration, false)
                },
                onAll = {
                    applyTo(chosen, duration, true)
                    vm.message = "Applied to all"
                },
            )
        }
    }
}
