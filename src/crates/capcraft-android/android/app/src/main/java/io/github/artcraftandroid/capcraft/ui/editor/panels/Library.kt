package io.github.artcraftandroid.capcraft.ui.editor.panels

import android.content.Context
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.artcraftandroid.capcraft.R
import io.github.artcraftandroid.capcraft.ui.Corner
import io.github.artcraftandroid.capcraft.ui.Glyph
import io.github.artcraftandroid.capcraft.ui.LucideIcons
import io.github.artcraftandroid.capcraft.ui.Palette
import io.github.artcraftandroid.capcraft.ui.Space
import io.github.artcraftandroid.capcraft.ui.Surface
import io.github.artcraftandroid.capcraft.ui.Type
import io.github.artcraftandroid.capcraft.ui.catalogCategory
import io.github.artcraftandroid.capcraft.ui.press
import java.text.Normalizer
import java.util.Locale

/*
 * What the libraries (effects, filters, transitions, animations, stickers) share: the header with
 * its search and shelves, the cards, and the foot with a strength or a length and Apply to all.
 */

// ── What is on a shelf ──

/** The shelves ahead of a library's own categories. */
internal const val KEPT = "@kept"
internal const val RECENT = "@recent"
internal const val FRESH = "@fresh"
internal const val ALL = "@all"

/** How many a library remembers as used lately. */
internal const val MOST_RECENT = 12

/** Cards across, in every library. */
internal const val LIBRARY_COLUMNS = 3

/** A card's width over its height: a little wide, so that a sheet shows more than one row. */
private const val LIBRARY_RATIO = 1.2f

private val MARKS = Regex("\\p{Mn}+")

/** [text] as a search compares it: no accents, no capitals. */
internal fun fold(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").lowercase(Locale.ROOT)

/** Whether every word of [query] is somewhere in [fields]. */
internal fun found(query: String, fields: List<String>): Boolean {
    val all = fields.joinToString("\n") { fold(it) }
    return fold(query).split(' ').filter { it.isNotEmpty() }.all { it in all }
}

/** [list] with [id] at its head, once, and no more than [most] of them. */
internal fun withRecent(list: List<String>, id: String, most: Int = MOST_RECENT): List<String> =
    (listOf(id) + list.filter { it != id }).take(most)

/** The packages that came with 0.1.5 (commit aa96304), by kind: the New shelf and the mark on a card. */
internal val NEW_LOOKS: Map<String, Set<String>> = mapOf(
    "effect" to setOf(
        "capcraft.aurora", "capcraft.bokeh", "capcraft.cherry-petals", "capcraft.code-rain", "capcraft.embers",
        "capcraft.fireworks", "capcraft.fog", "capcraft.gold-dust", "capcraft.hologram", "capcraft.lightning",
        "capcraft.miniature", "capcraft.night-vision", "capcraft.pencil-sketch", "capcraft.shockwave",
        "capcraft.speed-lines", "capcraft.sun-rays", "capcraft.thermal", "capcraft.wet-glass",
    ),
    "filter" to setOf(
        "capcraft.barbecue", "capcraft.big-sky", "capcraft.candlelight", "capcraft.clear-day", "capcraft.ebony-glow",
        "capcraft.faded-postcard", "capcraft.fresh-salad", "capcraft.harvest", "capcraft.mango", "capcraft.night-out",
        "capcraft.open-road", "capcraft.overcast", "capcraft.rainforest", "capcraft.sea-breeze", "capcraft.slide-film",
        "capcraft.soft-negative", "capcraft.stage-lights", "capcraft.street-mono", "capcraft.studio-portrait",
        "capcraft.sun-kissed", "capcraft.true-skin", "capcraft.tungsten-film", "capcraft.waterfall", "capcraft.white-sand",
    ),
    "transition" to setOf(
        "capcraft.burn-through", "capcraft.camera-rush", "capcraft.color-stripes", "capcraft.data-sweep",
        "capcraft.elastic-zoom", "capcraft.flip-panels", "capcraft.glass-shatter", "capcraft.hexagons",
        "capcraft.ink-spread", "capcraft.page-turn", "capcraft.paper-tear", "capcraft.portal", "capcraft.spin-blur",
        "capcraft.tv-off",
    ),
)

/** The engine's categories by how often an edit wants them; any others follow in the engine's order. */
private val CATEGORY_ORDER: Map<String, List<String>> = mapOf(
    "effect" to listOf(
        "Motion", "Shake", "Flash", "Light", "Blur", "Glitch", "Intro & Outro", "Nature", "Retro", "Film", "Screen",
        "Split & Mirror", "Split", "Camera", "Dreamy", "Sparkle", "Stylize", "Distort", "Neon", "Comics", "Celebrate",
        "Party", "Love", "Texture",
    ),
    "filter" to listOf(
        "Imported", "Portrait", "Everyday", "Cinematic", "Scenery", "Food", "Night", "Film", "Retro", "Black & White",
        "Movies", "Vibe", "Color", "Stylised",
    ),
    "transition" to TRANSITION_ORDER,
)

/** [categories], each once, the most useful first. */
internal fun ordered(kind: String, categories: List<String>): List<String> {
    val order = CATEGORY_ORDER[kind].orEmpty()
    return categories.distinct().sortedBy { c -> order.indexOf(c).let { if (it < 0) order.size else it } }
}

/**
 * What a library shows: what a search finds wherever it is, else the chosen [shelf]. [words] are
 * what an item is found by, its names and its category's.
 */
internal fun <T> shelved(
    all: List<T>,
    shelf: String,
    query: String,
    kept: Set<String>,
    recent: List<String>,
    fresh: Set<String>,
    key: (T) -> String,
    category: (T) -> String,
    words: (T) -> List<String>,
): List<T> = when {
    query.isNotBlank() -> all.filter { found(query, words(it)) }
    shelf == ALL -> all
    shelf == KEPT -> all.filter { key(it) in kept }
    shelf == RECENT -> recent.mapNotNull { id -> all.firstOrNull { key(it) == id } }
    shelf == FRESH -> all.filter { key(it) in fresh }
    else -> all.filter { category(it) == shelf }
}

/** What was used last in each library, newest first, on this phone. */
internal object Recents {
    private const val FILE = "capcraft-recents"

    /** Bumped on every change, so a shelf opened later reads it again. */
    val version = mutableIntStateOf(0)

    fun of(context: Context, kind: String): List<String> =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(kind, null)?.split('\n')?.filter { it.isNotEmpty() }.orEmpty()

    fun add(context: Context, kind: String, id: String) {
        val next = withRecent(of(context, kind), id)
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(kind, next.joinToString("\n")).apply()
        version.intValue++
    }
}

// ── The header ──

/** Where a library stands: the shelf shown, and the search over all of them. */
@Stable
internal class LibraryState {
    var shelf by mutableStateOf(ALL)
    var query by mutableStateOf("")
    var searching by mutableStateOf(false)

    /** Shows [to], leaving any search. */
    fun go(to: String) {
        shelf = to
        query = ""
        searching = false
    }
}

/** What was used last as it stood when the shelf was opened, so a tap on it does not move the cards. */
@Composable
internal fun rememberRecents(library: LibraryState, kind: String): List<String> {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember(library.shelf, kind) { Recents.of(context, kind) }
}

/** The shelves of [kind] with their names: lately used, new, all, then the engine's categories. */
@Composable
internal fun rememberShelves(kind: String, categories: List<String>, fresh: Boolean): List<Pair<String, String>> {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember(kind, categories, fresh, context) {
        buildList {
            add(RECENT to context.getString(R.string.lib_recent))
            if (fresh) add(FRESH to context.getString(R.string.lib_new_shelf))
            add(ALL to context.getString(R.string.ui_all))
            ordered(kind, categories).forEach { add(it to catalogCategory(context, it)) }
        }
    }
}

/**
 * A library's header: a search that opens in the row's place, the bookmark for the kept ones, then
 * [shelves] (each its key and name). [extra] is a tool of the library's own beside the search.
 */
@Composable
internal fun LibraryHeader(
    library: LibraryState,
    hint: String,
    accent: Color,
    shelves: List<Pair<String, String>>,
    selected: String = library.shelf,
    extra: (@Composable () -> Unit)? = null,
    onShelf: (String) -> Unit = { library.go(it) },
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (library.searching) {
            Box(Modifier.weight(1f)) { SearchField(library.query, { library.query = it }, hint, autoFocus = true) }
            Box(
                Modifier.heightIn(min = 44.dp).press {
                    library.query = ""
                    library.searching = false
                }.padding(horizontal = Space.m),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(R.string.ui_cancel), style = Type.Body.copy(color = Palette.DockText), maxLines = 1) }
        } else {
            Spacer(Modifier.width(Space.xs))
            HeaderTool(LucideIcons.Search, hint) { library.searching = true }
            extra?.invoke()
            HeaderTool(LucideIcons.Bookmark, stringResource(R.string.tr_favorites), on = selected == KEPT, accent = accent) { library.go(KEPT) }
            Box(Modifier.weight(1f)) {
                Tabs(shelves.map { it.second }, shelves.indexOfFirst { it.first == selected }, accent) { onShelf(shelves[it].first) }
            }
        }
    }
}

/** A round button of the header: its icon takes [accent] while [on]. */
@Composable
internal fun HeaderTool(icon: ImageVector, description: String, on: Boolean = false, accent: Color = Palette.Accent, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).semantics { selected = on }.press(onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(Surface.Card), contentAlignment = Alignment.Center) {
            Glyph(icon, if (on) accent else Palette.DockText, size = 17.dp, description = description)
        }
    }
}

// ── The cards ──

/** A library's card: [content] in the frame of [GridTile], marked when new or kept. */
@Composable
internal fun LibraryCard(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    kept: Boolean = false,
    fresh: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    GridTile(label, selected, onClick, onLongClick, accent, LIBRARY_RATIO) {
        content()
        if (fresh) {
            Text(
                stringResource(R.string.lib_new),
                style = Type.Tiny.copy(color = Palette.OnAccent, fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                modifier = Modifier.align(Alignment.TopStart).padding(5.dp).clip(Corner.Pill).background(accent).padding(horizontal = 6.dp, vertical = 1.5.dp),
            )
        }
        if (kept) KeptMark()
    }
}

/** The first card of every library: takes off what is on. */
@Composable
internal fun NoneCard(selected: Boolean, accent: Color, onClick: () -> Unit) {
    GridTile(stringResource(R.string.ui_none), selected, onClick, accent = accent, ratio = LIBRARY_RATIO) {
        Glyph(LucideIcons.CircleSlash, if (selected) Palette.Text else Palette.TextSecondary, size = 26.dp)
    }
}

/** A small bookmark at a kept card's top right. */
@Composable
internal fun BoxScope.KeptMark() {
    Box(
        Modifier.align(Alignment.TopEnd).padding(5.dp).size(18.dp).clip(CircleShape).background(Color(0x99000000)),
        contentAlignment = Alignment.Center,
    ) { Glyph(LucideIcons.Bookmark, Color.White, size = 11.dp) }
}

/** A shelf with nothing on it says how to fill it; a search that found nothing, what else to try. */
@Composable
internal fun LibraryEmpty(library: LibraryState, modifier: Modifier = Modifier) {
    val (icon, text) = when {
        library.query.isNotBlank() -> LucideIcons.Search to R.string.lib_nothing_found
        library.shelf == KEPT -> LucideIcons.Bookmark to R.string.lib_empty_kept
        library.shelf == RECENT -> LucideIcons.Timer to R.string.lib_empty_recent
        else -> LucideIcons.Search to R.string.lib_nothing_here
    }
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Glyph(icon, Palette.TextTertiary, size = 26.dp)
        Spacer(Modifier.height(Space.s))
        Text(stringResource(text), style = Type.Small.copy(fontSize = 13.sp, textAlign = TextAlign.Center))
    }
}

// ── The foot ──

/** What a library's foot slides: a strength or a length, under its [title]. */
internal class FootSlider(
    val title: String,
    val value: Float,
    val range: ClosedFloatingPointRange<Float>,
    val label: (Float) -> String,
    val onChange: (Float) -> Unit,
    val onDone: () -> Unit,
)

/** The foot of a library: the slider at the left, Apply to all at the right. Nothing to show, no foot. */
@Composable
internal fun LibraryFooter(slider: FootSlider?, onAll: (() -> Unit)? = null) {
    if (slider == null && onAll == null) return
    Box(Modifier.fillMaxWidth().height(0.5.dp).background(Surface.Line))
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = Space.l, end = Space.m, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            if (slider != null) {
                Row {
                    Text(slider.title, style = Type.Small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(slider.label(slider.value), style = Type.Small.copy(color = Palette.Text, fontWeight = FontWeight.SemiBold), maxLines = 1)
                }
                CapSlider(slider.value, slider.range, null, slider.onChange, slider.onDone)
            }
        }
        if (onAll != null) {
            Spacer(Modifier.width(Space.m))
            AllButton(onAll)
        }
    }
}

/** Apply to all, the same button at the right of every foot. */
@Composable
internal fun AllButton(onClick: () -> Unit) {
    Row(
        Modifier.height(44.dp).press(tick = true, onClick = onClick).clip(Corner.Pill).background(Surface.Field).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(LucideIcons.Layers, Palette.Text, size = 16.dp)
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.ui_apply_to_all), style = Type.Body.copy(fontSize = 13.sp), maxLines = 1)
    }
}

/** Stops what is being worked out, beside its progress. */
@Composable
internal fun StopPill(label: String, onClick: () -> Unit) {
    Row(
        Modifier.height(44.dp).press(onClick = onClick).clip(Corner.Pill).background(Surface.Field).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(LucideIcons.X, Palette.Text, size = 15.dp)
        Spacer(Modifier.width(6.dp))
        Text(label, style = Type.Body.copy(fontSize = 13.sp), maxLines = 1)
    }
}

/** A lesser action at the left of a foot: its icon over its name. */
@Composable
internal fun FootTool(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        Modifier.width(76.dp).heightIn(min = 44.dp).press(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Glyph(icon, Palette.DockText, size = 18.dp)
        Spacer(Modifier.height(3.dp))
        Text(label, style = Type.Small.copy(color = Palette.DockText, fontSize = 11.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ── The cards' clock ──

/**
 * One clock for a shelf's moving cards, 0 to 1 between [from] and [to] of every [total]
 * milliseconds. Read only while drawing, it moves the cards without composing them again; while not
 * [on] it stands at [rest].
 */
@Composable
internal fun rememberLoop(on: Boolean, from: Int, to: Int, total: Int, rest: Float): State<Float> {
    val still = remember(rest) { mutableFloatStateOf(rest) }
    if (!on) return still
    return rememberInfiniteTransition(label = "library").animateFloat(
        0f,
        1f,
        infiniteRepeatable(
            keyframes {
                durationMillis = total
                0f at 0
                0f at from
                1f at to
                1f at total
            },
            RepeatMode.Restart,
        ),
        label = "loop",
    )
}
