package io.github.artcraftandroid.capcraft.ui.editor

import io.github.artcraftandroid.capcraft.ui.tr
import io.github.artcraftandroid.capcraft.ui.Corner
import io.github.artcraftandroid.capcraft.ui.DuoGlyph
import io.github.artcraftandroid.capcraft.ui.Motion
import io.github.artcraftandroid.capcraft.ui.Surface
import io.github.artcraftandroid.capcraft.ui.press
import io.github.artcraftandroid.capcraft.ui.toolIcon
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import io.github.artcraftandroid.capcraft.R
import io.github.artcraftandroid.capcraft.ui.builtinLabel
import io.github.artcraftandroid.capcraft.ui.catalogName
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import io.github.artcraftandroid.capcraft.core.ClipView
import io.github.artcraftandroid.capcraft.core.RowKind
import io.github.artcraftandroid.capcraft.ui.Glyph
import io.github.artcraftandroid.capcraft.ui.LucideIcons
import io.github.artcraftandroid.capcraft.ui.MaterialIcons
import io.github.artcraftandroid.capcraft.ui.Palette
import io.github.artcraftandroid.capcraft.ui.Type
import io.github.artcraftandroid.capcraft.ui.common.MediaKinds
import io.github.artcraftandroid.capcraft.ui.common.MediaPick
import io.github.artcraftandroid.capcraft.ui.editor.panels.collage

/** One tool of the bottom bar. */
data class Tool(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val enabled: Boolean = true,
    /** A thin line between groups of tools rather than a tool. */
    val divider: Boolean = false,
    val action: () -> Unit,
)

/**
 * The bar while several clips are chosen together: a new title set apart, then what can be done to
 * all of them at once, and Deselect all to stop choosing.
 */
private fun multiTools(vm: EditorViewModel): List<Tool> {
    val chosen = vm.chosen.orEmpty()
    return listOf(
        Tool("addtext", "Add text", LucideIcons.Type) {
            vm.chosen = null
            vm.select(null)
            vm.panel = Panel.Text(null)
        },
        divider("d-multi"),
        Tool("delete", "Delete", LucideIcons.Trash2, enabled = chosen.isNotEmpty()) {
            vm.edit { delete(chosen.toList()) }
            vm.chosen = null
        },
        Tool("deselect", if (chosen.isEmpty()) "Deselect all" else "Deselect all (${chosen.size})", LucideIcons.SquareCheckBig) { vm.chosen = null },
    )
}

/** The line between two groups of tools. */
private fun divider(id: String) = Tool(id, "", LucideIcons.X, divider = true) {}

/** The pickers the bottom bar starts. */
class Pickers(
    val visual: (onPicked: (List<Uri>) -> Unit) -> Unit,
    val single: (onPicked: (Uri) -> Unit) -> Unit,
    val audio: (onPicked: (Uri) -> Unit) -> Unit,
    val video: (onPicked: (Uri) -> Unit) -> Unit,
    /** A caption file, through the system's document picker. */
    val captions: (onPicked: (Uri) -> Unit) -> Unit,
    /** Where a SubRip file of the captions goes, through the system's save dialog, starting from a name. */
    val saveCaptions: (name: String, onPicked: (Uri) -> Unit) -> Unit,
)

@Composable
fun rememberPickers(): Pickers {
    val audio = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { PickerCallbacks.audio?.invoke(it) }
    }
    val captions = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { PickerCallbacks.captions?.invoke(it) }
    }
    val saveCaptions = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-subrip")) { uri ->
        uri?.let { PickerCallbacks.saveCaptions?.invoke(it) }
    }
    return Pickers(
        // pictures and videos come through the app's own picker
        visual = { cb -> MediaPick.open(MediaKinds.BOTH, multiple = true) { cb(it) } },
        single = { cb -> MediaPick.open(MediaKinds.BOTH, multiple = false) { cb(it.first()) } },
        audio = { cb -> PickerCallbacks.audio = cb; audio.launch(arrayOf("audio/*")) },
        video = { cb -> MediaPick.open(MediaKinds.VIDEO, multiple = false) { cb(it.first()) } },
        // caption files have no settled type: SubRip comes as text, as its own type or as bytes
        captions = { cb ->
            PickerCallbacks.captions = cb
            captions.launch(arrayOf("application/x-subrip", "text/vtt", "text/plain", "application/octet-stream"))
        },
        saveCaptions = { name, cb -> PickerCallbacks.saveCaptions = cb; saveCaptions.launch(name) },
    )
}

/** Where a picker's result goes (the launchers outlive the lambdas that start them). */
private object PickerCallbacks {
    var audio: ((Uri) -> Unit)? = null
    var captions: ((Uri) -> Unit)? = null
    var saveCaptions: ((Uri) -> Unit)? = null
}

/** The kind of bar a clip has, or null for a look's few tools, which need no tabs. */
private fun toolSetOf(vm: EditorViewModel, clip: ClipView, row: RowKind): ToolSet? = when {
    clip.kind == "image" && row == RowKind.TEXT -> ToolSet.STICKER
    clip.kind == "text" && clip.id in vm.captions -> ToolSet.CAPTION
    clip.kind == "video" || clip.kind == "image" -> ToolSet.PICTURE
    clip.kind == "audio" -> ToolSet.SOUND
    clip.kind == "text" || clip.kind == "shape" -> ToolSet.TEXT
    else -> null
}

/** The tabs of the chosen clip's tools, over the foot of the timeline; none while a tool's own level is open. */
@Composable
fun ToolTabs(vm: EditorViewModel, modifier: Modifier = Modifier) {
    val clip = vm.selectedClip
    val row = vm.selectedRow
    val set = if (clip != null && row != null && vm.chosen == null && vm.clipLevel == null) toolSetOf(vm, clip, row) else null
    val pickers = rememberPickers()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.compose.animation.AnimatedVisibility(
        visible = set != null,
        modifier = modifier,
        enter = androidx.compose.animation.slideInVertically(Motion.move()) { it } + fadeIn(Motion.fade()),
        exit = androidx.compose.animation.slideOutVertically(tween(140)) { it } + fadeOut(tween(140)),
    ) {
        if (set == null || clip == null || row == null) return@AnimatedVisibility
        val parts = ToolCatalog.sort(set, clipTools(vm, clip, row, pickers)) { it.id }
        val tabs = parts.keys.toList()
        val starts = ToolCatalog.starts(parts.values.map { it.size })
        val bar = vm.clipBar(set)
        // a tab tapped stays lit until the row is swiped by hand: the last ones never reach the left edge
        androidx.compose.runtime.LaunchedEffect(bar) {
            bar.interactionSource.interactions.collect {
                if (it is androidx.compose.foundation.interaction.DragInteraction.Start) vm.clipTabs.remove(set)
            }
        }
        val open by remember(set, starts, tabs) {
            androidx.compose.runtime.derivedStateOf {
                vm.clipTabs[set]?.takeIf { it in tabs } ?: tabs[ToolCatalog.partAt(starts, bar.firstVisibleItemIndex, bar.canScrollBackward && !bar.canScrollForward)]
            }
        }
        Column(Modifier.fillMaxWidth().background(Palette.DockSelected)) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Surface.Line))
            Box(Modifier.fillMaxWidth().height(EditorMetrics.TabsHeight - 1.dp), contentAlignment = Alignment.CenterStart) {
                io.github.artcraftandroid.capcraft.ui.editor.panels.Tabs(
                    tabs.map { stringResource(it.title) },
                    tabs.indexOf(open),
                    accent = open.area.color,
                ) {
                    vm.clipTabs[set] = tabs[it]
                    scope.launch { if (Motion.calm) bar.scrollToItem(starts[it]) else bar.animateScrollToItem(starts[it]) }
                }
            }
        }
    }
}

/** A clip's tools in one row, a thin line between its parts. */
private fun rowOf(parts: Map<ToolTab, List<Tool>>): List<Tool> = buildList {
    parts.forEach { (tab, tools) ->
        if (isNotEmpty()) add(divider("d-${tab.name}"))
        addAll(tools)
    }
}

/** What the bar shows: which bar it is, how deep, its tools, and where its row is kept scrolled to. */
private class Face(val key: String, val depth: Int, val tools: List<Tool>, val lead: Tool? = null, val scroll: androidx.compose.foundation.lazy.LazyListState? = null)

@Composable
fun Dock(vm: EditorViewModel) {
    val pickers = rememberPickers()
    val selected = vm.selectedClip
    val row = vm.selectedRow
    val level = vm.dock.last()
    val choosing = vm.chosen != null
    val sub = vm.clipLevel
    val face = when {
        choosing -> Face("multi", 1, multiTools(vm))
        selected != null && row != null && sub != null -> Face("sub:$sub", 2, clipSubTools(vm, selected, sub))
        selected != null && row != null -> {
            val all = clipTools(vm, selected, row, pickers)
            val set = toolSetOf(vm, selected, row)
            if (set == null) Face("clip:$row:${selected.kind}", 1, all) else {
                Face("clip:$set", 1, rowOf(ToolCatalog.sort(set, all) { it.id }), all.firstOrNull { it.id in ToolCatalog.leads }, vm.clipBar(set))
            }
        }
        level is DockLevel.Group -> Face("group:${level.id}", 1, groupTools(vm, level.id, pickers))
        else -> Face("root", 0, rootTools(vm))
    }
    val raised = face.depth > 0
    Column(Modifier.fillMaxWidth().background(if (raised) Palette.DockSelected else Palette.Timeline)) {
        if (!raised) Box(Modifier.fillMaxWidth().height(1.dp).background(Surface.Line))
        Row(
            Modifier.fillMaxWidth().height(EditorMetrics.DockHeight - if (raised) 0.dp else 1.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (raised) {
                Box(
                    Modifier
                        .padding(start = 8.dp, end = 2.dp)
                        .size(36.dp, 54.dp)
                        .press {
                            when {
                                choosing -> vm.chosen = null
                                selected != null && sub != null -> vm.clipLevel = null
                                selected != null -> vm.select(null)
                                else -> vm.dock = vm.dock.dropLast(1)
                            }
                        }
                        .clip(Corner.Chip)
                        .background(Palette.DockBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Glyph(LucideIcons.ChevronLeft, Palette.Text, size = 22.dp, description = stringResource(R.string.ui_back))
                }
            }
            AnimatedContent(
                targetState = face,
                contentKey = { it.key },
                // deeper comes in from the right; back, from the left
                transitionSpec = {
                    val on = targetState.depth >= initialState.depth
                    val way = if (on) 1 else -1
                    (fadeIn(tween(160, delayMillis = 40)) + slideInHorizontally(Motion.move()) { way * it / 8 }) togetherWith
                        (fadeOut(tween(90)) + slideOutHorizontally(tween(120)) { -way * it / 12 }) using null
                },
                label = "dock",
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) { shown ->
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    shown.lead?.let { LeadItem(it) }
                    val tools = shown.tools
                    if (tools.size <= 4) {
                        // a few tools spread across the bar, their names on one line
                        Row(Modifier.weight(1f).fillMaxHeight(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                            tools.forEach { tool -> ToolItem(tool, Modifier.weight(1f, fill = false).width(92.dp)) }
                        }
                    } else {
                        LazyRow(
                            Modifier.weight(1f).fillMaxHeight(),
                            state = shown.scroll ?: remember(shown.key, tools.firstOrNull()?.id) { androidx.compose.foundation.lazy.LazyListState() },
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            items(tools, key = { it.id }) { tool -> ToolItem(tool, Modifier.width(68.dp)) }
                        }
                    }
                }
            }
        }
    }
}

/** The tool that starts something new beside the chosen clip: a filled key, so it is not taken for one of the clip's. */
@Composable
private fun LeadItem(tool: Tool) {
    val accent = ToolCatalog.areaOf(tool.id).color
    val context = LocalContext.current
    Box(
        Modifier.padding(start = 6.dp).size(44.dp, 54.dp).press(onClick = tool.action)
            .clip(Corner.Chip).background(accent.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center,
    ) {
        Glyph(if (tool.id == "record") LucideIcons.Mic else LucideIcons.Plus, accent, size = 22.dp, description = builtinLabel(context, tool.label))
    }
}

/** A tool's name short enough for its place in the bar, where the full one would break inside a word. */
private fun dockLabel(context: android.content.Context, tool: Tool): String = when (tool.id) {
    "overlay", "tooverlay" -> context.getString(R.string.dock_overlay)
    "autoreframe" -> context.getString(R.string.dock_reframe)
    "tracking" -> context.getString(R.string.dock_track)
    "cameratracking" -> context.getString(R.string.dock_track_camera)
    else -> tr(context, tool)
}

/** Tools that only open another bar, or are always at hand: the search sheet need not remember them. */
private val PASSING = setOf(
    "edit", "audio", "text", "captions", "effects", "filters", "overlay", "canvas", "speed", "transform", "removebg",
    "deselect", "split", "delete", "duplicate",
)

@Composable
private fun ToolItem(tool: Tool, modifier: Modifier = Modifier, label: String? = null) {
    val context = LocalContext.current
    // the largest system letters would break every name: the bar's stop a little short of them
    val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    val letters = Type.DockLabel.fontSize * (minOf(scale, 1.15f) / scale)
    if (tool.divider) {
        Box(Modifier.padding(horizontal = 6.dp).size(1.dp, 22.dp).background(Palette.DockBack))
        return
    }
    val accent = ToolCatalog.areaOf(tool.id).color
    Column(
        modifier
            .fillMaxHeight()
            .press(enabled = tool.enabled) {
                if (tool.id !in PASSING) RecentTools.used(context, tool.id)
                tool.action()
            }
            .padding(top = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DuoGlyph(
            remember(tool.id, tool.label, tool.icon) {
                toolIcon(if (tool.id == "unlink" && tool.label == "Link") "link" else tool.id, tool.icon)
            },
            tint = if (tool.enabled) Palette.Text else Palette.Disabled,
            accent = if (tool.enabled) accent else Palette.Disabled.copy(alpha = 0.5f),
            size = 26.dp,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            label ?: dockLabel(context, tool),
            style = Type.DockLabel.copy(fontSize = letters, color = if (tool.enabled) Palette.DockText else Palette.Disabled, textAlign = TextAlign.Center),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

private fun rootTools(vm: EditorViewModel): List<Tool> = listOfNotNull(
    // a collage's layouts first, as its own editor starts with them
    if (vm.timeline != null && vm.session?.collage() != null) {
        Tool("collage", "Layout", LucideIcons.LayoutTemplate) { vm.panel = Panel.Collage }
    } else {
        null
    },
    Tool("edit", "Edit", LucideIcons.Scissors) {
        vm.mainClipAtPlayhead()?.let { vm.select(it.id) } ?: run { vm.message = "Add a clip first" }
    },
    Tool("audio", "Audio", LucideIcons.Music2) { vm.dock = vm.dock + DockLevel.Group("audio") },
    Tool("text", "Text", LucideIcons.Type) { vm.dock = vm.dock + DockLevel.Group("text") },
    // the auto captions sheet opens straight over the group, as the reference does
    Tool("captions", "Captions", LucideIcons.Captions) {
        vm.dock = vm.dock + DockLevel.Group("captions")
        if (io.github.artcraftandroid.capcraft.ui.editor.panels.captionIds(vm).isEmpty()) vm.panel = Panel.Captions
    },
    Tool("effects", "Effects", LucideIcons.Star) { vm.dock = vm.dock + DockLevel.Group("effects") },
    // Adjust is a tab of the same sheet
    Tool("filters", "Filters", LucideIcons.Blend) {
        vm.dock = vm.dock + DockLevel.Group("filters")
        vm.panel = Panel.Packages("filter", Panel.Target.Layer)
    },
    Tool("overlay", "Overlay", LucideIcons.Image) { vm.dock = vm.dock + DockLevel.Group("overlay") },
    Tool("stickers", "Stickers", LucideIcons.Sticker) { vm.panel = Panel.Stickers },
    // the frame's shape and what fills it round the picture
    Tool("canvas", "Canvas", LucideIcons.Square) { vm.dock = vm.dock + DockLevel.Group("canvas") },
)

private fun groupTools(vm: EditorViewModel, id: String, pickers: Pickers): List<Tool> = when (id) {
    "audio" -> listOf(
        Tool("extracted", "Extract", LucideIcons.AudioLines) { pickers.video { vm.addFile(it, asAudio = true) } },
        Tool("sounds", "Sounds", LucideIcons.Music2) { vm.panel = Panel.Sounds },
        Tool("soundfx", "Sound FX", LucideIcons.Sparkles) { vm.panel = Panel.SoundFx },
        Tool("voiceover", "Record", LucideIcons.Mic) { vm.panel = Panel.Voiceover },
        Tool("texttoaudio", "Text to audio", LucideIcons.AudioLines) { vm.panel = Panel.Speech(null) },
    )
    "text" -> listOf(
        Tool("addtext", "Add text", LucideIcons.Type) { vm.panel = Panel.Text(null) },
        Tool("draw", "Draw", LucideIcons.Paintbrush) { vm.panel = Panel.Draw },
    )
    "overlay" -> listOf(
        Tool("addoverlay", "Add overlay", LucideIcons.SquarePlus) { pickers.single { vm.addFile(it, asAudio = false) } },
    )
    "filters" -> listOf(
        Tool("filterlayer", "Filters", LucideIcons.Blend) { vm.panel = Panel.Packages("filter", Panel.Target.Layer) },
        Tool("adjustlayer", "Adjust", LucideIcons.Settings2) { vm.panel = Panel.Adjust },
    )
    "effects" -> listOf(
        Tool("videoeffects", "Video effects", LucideIcons.Star) { vm.panel = Panel.Packages("effect", Panel.Target.Layer) },
        Tool("bodyeffects", "Body effects", LucideIcons.UserRound) { vm.panel = Panel.BodyEffects },
    )
    "canvas" -> listOf(
        Tool("ratio", "Aspect ratio", LucideIcons.Ratio) { vm.panel = Panel.Ratio },
        Tool("bgcolor", "Background", LucideIcons.Palette) { vm.panel = Panel.Background(0) },
        Tool("bgimage", "Image", LucideIcons.Image) { vm.panel = Panel.Background(1) },
        Tool("bgblur", "Blur", LucideIcons.Droplet) { vm.panel = Panel.Background(2) },
    )
    "captions" -> listOf(
        Tool("autocaptions", "Auto Captions", LucideIcons.Captions) { vm.panel = Panel.Captions },
        Tool("captiontemplates", "Caption templates", LucideIcons.LayoutTemplate) { vm.panel = Panel.CaptionTemplates },
        Tool("entercaptions", "Enter captions", LucideIcons.TextCursorInput) { vm.panel = Panel.EnterCaptions },
        Tool("autolyrics", "Auto lyrics", LucideIcons.Music) { vm.panel = Panel.Lyrics },
        Tool("transcript", "Transcript", LucideIcons.FileText) { vm.panel = Panel.Transcript },
        Tool("importcaptions", "Import captions", LucideIcons.FolderOpen) { pickers.captions { vm.importCaptions(it) } },
        Tool("exportcaptions", "Export captions", LucideIcons.Download) { vm.exportCaptions { name -> pickers.saveCaptions(name) { vm.saveCaptions(it) } } },
    )
    else -> emptyList()
}

/** The second level a clip tool opens: Speed's two kinds, Transform's three tools (Advanced the rulers), Remove BG's four. */
private fun clipSubTools(vm: EditorViewModel, clip: ClipView, level: String): List<Tool> = when (level) {
    "speed" -> listOf(
        Tool("normal", "Normal", LucideIcons.TrendingUp) { vm.panel = Panel.Speed(curve = false) },
        Tool("curve", "Curve", LucideIcons.ChartSpline) { vm.panel = Panel.Speed(curve = true) },
    )
    "transform" -> listOf(
        Tool("rotate", "Rotate", LucideIcons.RotateCw) { vm.rotate(clip) },
        Tool("mirror", "Mirror", LucideIcons.FlipVertical2) { vm.mirror(clip) },
        Tool("advanced", "Advanced", LucideIcons.SlidersHorizontal) { vm.panel = Panel.Basic },
    )
    // the model takes the background off, or a colour is keyed out; a new background then shows behind
    "removebg" -> listOf(
        Tool("autoremove", "Auto removal", LucideIcons.UserRoundX) { vm.panel = Panel.RemoveBg },
        Tool("customremove", "Custom removal", LucideIcons.Paintbrush) { vm.panel = Panel.CustomCutout },
        Tool("chroma", "Chroma key", LucideIcons.Pipette) { vm.panel = Panel.Chroma },
        Tool("changebg", "Change BG", LucideIcons.ImagePlus, enabled = io.github.artcraftandroid.capcraft.ui.editor.panels.cutoutOn(vm, clip)) {
            vm.panel = Panel.Background(0)
        },
    )
    else -> emptyList()
}

private fun clipTools(vm: EditorViewModel, clip: ClipView, row: RowKind, pickers: Pickers): List<Tool> {
    val inside = vm.playhead > clip.startUs + 30_000 && vm.playhead < clip.startUs + clip.durationUs - 30_000
    // always offered, as the reference does; at a clip's very edge there is nothing to cut
    val split = Tool("split", "Split", LucideIcons.SquareSplitHorizontal) {
        if (inside) vm.edit { split(listOf(clip.id), vm.playhead) } else vm.message = "Move the playhead inside the clip to split it"
    }
    val delete = Tool("delete", "Delete", LucideIcons.Trash) {
        vm.edit { delete(listOf(clip.id)) }
        vm.select(null)
    }
    val duplicate = Tool("duplicate", "Duplicate", LucideIcons.Copy) { vm.edit(select = { it.createdId.ifEmpty { null } }) { duplicate(clip.id) } }
    // the curve between keyframes needs two of them
    val graphs = Tool("graphs", "Graphs", LucideIcons.Spline, enabled = clip.keysUs.distinct().size >= 2) { vm.panel = Panel.Graphs }
    val layer = Tool("layer", "Layers", LucideIcons.Layers) { vm.panel = Panel.Layer }
    if (clip.kind == "image" && row == RowKind.TEXT) {
        // a sticker, in the reference's order: another sticker set apart, the clip's edits, then the rest
        return listOfNotNull(
            Tool("stickers", "Stickers", LucideIcons.Sticker) {
                vm.select(null)
                vm.panel = Panel.Stickers
            },
            split,
            Tool("animation", "Animations", LucideIcons.SquarePlay) { vm.panel = Panel.Animation },
            duplicate,
            delete,
            Tool("mirror", "Mirror", LucideIcons.FlipVertical2) { vm.mirror(clip) },
            // several titles and stickers at once, starting with this one
            Tool("multiselect", "Multi-select", LucideIcons.SquareCheckBig) {
                vm.select(null)
                vm.chosen = setOf(clip.id)
            },
            Tool("basic", "Position and size", LucideIcons.SlidersHorizontal) { vm.panel = Panel.Basic },
            layer,
            Tool("tracking", "Tracking", LucideIcons.Crosshair) { vm.panel = Panel.Tracking },
            // the curve between keyframes, once there are two
            graphs.takeIf { it.enabled },
        )
    }
    // a caption, in the reference's order for one, its cloud tools left out
    if (clip.kind == "text" && clip.id in vm.captions) {
        return listOf(
            split,
            Tool("style", "Style", LucideIcons.ALargeSmall) { vm.panel = Panel.Text(clip.id) },
            // the viral looks and how each word moves as it is said
            Tool("captiontemplates", "Caption templates", LucideIcons.LayoutTemplate) { vm.panel = Panel.CaptionTemplates },
            // the person covers the words
            Tool("behind", "Behind the person", LucideIcons.UserRound) { vm.panel = Panel.Behind },
            // every caption's words in one list
            Tool("editcaptions", "Edit captions", LucideIcons.TextCursorInput) { vm.panel = Panel.BatchEdit },
            duplicate,
            delete,
            Tool("tts", "Text to speech", LucideIcons.AudioLines) { vm.panel = Panel.Speech(clip.id) },
            Tool("basic", "Position and size", LucideIcons.SlidersHorizontal) { vm.panel = Panel.Basic },
            layer,
        )
    }
    return when (clip.kind) {
        "video", "image" -> buildList {
            val video = clip.kind == "video"
            val main = row == RowKind.MAIN
            // over the video, the bar starts with another overlay, set apart, as the reference's does
            if (!main) {
                add(Tool("addoverlay", "Add overlay", LucideIcons.SquarePlus) {
                    vm.select(null)
                    pickers.single { vm.addFile(it, asAudio = false) }
                })
            }
            add(split)
            // a picture with no sound of its own (none recorded, or taken out to a track) has no
            // Volume, and its Delete comes after Speed, as the reference lays such a clip's bar out
            val ownSound = video && (clip.audible || clip.muted) && !vm.extracted(clip)
            if (ownSound) add(Tool("volume", "Volume", LucideIcons.Volume2) { vm.panel = Panel.Volume })
            // how an overlay mixes with what is under it, under the reference's name for it
            if (!main) add(Tool("blend", "Splice", LucideIcons.Layers2) { vm.panel = Panel.Blend })
            if (main) {
                add(Tool("animation", "Animations", LucideIcons.SquarePlay) { vm.panel = Panel.Animation })
                if (ownSound || !video) add(delete)
            } else {
                add(delete)
                add(Tool("animation", "Animations", LucideIcons.SquarePlay) { vm.panel = Panel.Animation })
            }
            if (video) add(Tool("speed", "Speed", LucideIcons.Gauge) { vm.clipLevel = "speed" })
            if (main && video && !ownSound) add(delete)
            if (video) add(Tool("beats", "Beats", LucideIcons.Flag, enabled = clip.audible) { vm.panel = Panel.Beats })
            add(Tool("crop", "Crop", LucideIcons.Crop) { vm.panel = Panel.Crop })
            add(duplicate)
            add(Tool("replace", "Replace", LucideIcons.Repeat) { pickers.single { vm.replace(clip, it) } })
            if (main) add(Tool("tooverlay", "Overlay", LucideIcons.Shuffle) { vm.switchToOverlay(clip) })
            else add(Tool("tomain", "Maintrack", LucideIcons.Shuffle) { vm.switchToMain(clip) })
            add(Tool("adjust", "Adjust", LucideIcons.Settings2) { vm.panel = Panel.Adjust })
            add(Tool("filters", "Filters", LucideIcons.Blend) { vm.panel = Panel.Packages("filter", Panel.Target.Clip) })
            add(Tool("videoeffects", "Video effects", LucideIcons.Star) { vm.panel = Panel.Packages("effect", Panel.Target.Clip) })
            add(Tool("bodyeffects", "Body effects", LucideIcons.UserRound) { vm.panel = Panel.BodyEffects })
            add(Tool("retouch", "Retouch", LucideIcons.Smile) { vm.panel = Panel.Retouch })
            // a clearer copy, for photos and footage alike
            add(Tool("enhancequality", "Video quality", MaterialIcons.Hd) { vm.panel = Panel.Quality })
            add(Tool("removebg", "Remove BG", LucideIcons.UserRoundX) { vm.clipLevel = "removebg" })
            // the picture lit again, on the main track as the reference offers it
            if (main) add(Tool("relight", "Relight", LucideIcons.Lightbulb) { vm.panel = Panel.Relight })
            add(Tool("opacity", "Opacity", LucideIcons.Droplet) { vm.panel = Panel.Opacity })
            if (video) add(Tool("motionblur", "Motion blur", LucideIcons.Wind) { vm.panel = Panel.MotionBlur })
            add(Tool("transform", "Transform", LucideIcons.Crop) { vm.clipLevel = "transform" })
            if (!main) add(Tool("layer", "Layer", LucideIcons.Layers) { vm.panel = Panel.Layer })
            add(Tool("autoreframe", "Auto reframe", LucideIcons.Ratio) { vm.panel = Panel.AutoReframe })
            if (video) {
                add(Tool("stabilize", "Stabilize", LucideIcons.Vibrate) { vm.panel = Panel.Stabilize })
                add(Tool("cameratracking", "Camera tracking", LucideIcons.Crosshair) { vm.panel = Panel.CameraTracking })
            }
            // a picture over the video can follow what is under it
            if (!main) add(Tool("tracking", "Tracking", LucideIcons.Crosshair) { vm.panel = Panel.Tracking })
            if (video) {
                // once its sound is out on a track of its own, the clip offers only to take it back
                if (vm.extracted(clip)) {
                    add(Tool("recover", "Recover audio", LucideIcons.Undo2) { vm.recoverAudio(clip) })
                } else {
                    add(Tool("extract", "Extract audio", LucideIcons.AudioLines, enabled = clip.audible) { vm.extractAudio(clip) })
                    add(Tool("isolate", "Isolate voice", LucideIcons.Speech, enabled = clip.audible) { vm.panel = Panel.IsolateVoice })
                    add(Tool("noise", "Reduce noise", LucideIcons.AudioWaveform, enabled = clip.audible) { vm.toggleCleaner(clip, "concat.denoise", "Noise reduction") })
                    add(Tool("voice", "Audio effects", LucideIcons.Headphones, enabled = clip.audible) { vm.panel = Panel.Packages("audio", Panel.Target.Clip) })
                    add(Tool("enhance", "Enhance voice", LucideIcons.MicVocal, enabled = clip.audible) { vm.toggleCleaner(clip, "concat.enhance-voice", "Voice enhancement") })
                }
            }
            if (video) {
                add(Tool("freeze", "Freeze", LucideIcons.GalleryHorizontal, enabled = inside) { vm.freeze(clip) })
                add(Tool("reverse", "Reverse", LucideIcons.RotateCcw) { vm.reverse(clip) })
            }
            add(Tool("mask", "Mask", LucideIcons.CircleDashed) { vm.panel = Panel.Mask })
            if (main) {
                val free = vm.unlinked(clip)
                add(Tool("unlink", if (free) "Link" else "Unlink", if (free) LucideIcons.Link2 else LucideIcons.Unlink2) { vm.toggleUnlinked(clip) })
            }
            if (video) add(Tool("transcript", "Transcript", LucideIcons.FileText) { vm.panel = Panel.Transcript })
            add(graphs)
        }
        // in the reference's order: a new recording set apart, the clip's edits, then its sound
        "audio" -> listOf(
            Tool("record", "Record", LucideIcons.Mic) {
                vm.select(null)
                vm.panel = Panel.Voiceover
            },
            split,
            Tool("volume", "Volume", LucideIcons.Volume2) { vm.panel = Panel.Volume },
            duplicate,
            delete,
            // another sound in its place, keeping where it sits and how long it plays
            Tool("replace", "Replace", LucideIcons.Repeat) {
                vm.replacingSound = clip.id
                vm.panel = Panel.Sounds
            },
            Tool("beats", "Beats", LucideIcons.Flag) { vm.panel = Panel.Beats },
            // a sound's speed is one ruler, no curve, as the reference has it
            Tool("speed", "Speed", LucideIcons.Gauge) { vm.panel = Panel.Speed(curve = false) },
            Tool("fade", "Fade", LucideIcons.ChartSpline) { vm.panel = Panel.Fade },
            Tool("isolate", "Isolate voice", LucideIcons.Speech) { vm.panel = Panel.IsolateVoice },
            Tool("voice", "Audio effects", LucideIcons.Headphones) { vm.panel = Panel.Packages("audio", Panel.Target.Clip) },
            Tool("enhance", "Enhance voice", LucideIcons.MicVocal) { vm.toggleCleaner(clip, "concat.enhance-voice", "Voice enhancement") },
            Tool("noise", "Reduce noise", LucideIcons.AudioWaveform) { vm.toggleCleaner(clip, "concat.denoise", "Noise reduction") },
            Tool("transcript", "Transcript", LucideIcons.FileText) { vm.panel = Panel.Transcript },
        )
        "text", "shape" -> listOf(
            // a new title from here too, set apart, as the reference starts this bar
            Tool("addtext", "Add text", LucideIcons.Type) {
                vm.select(null)
                vm.panel = Panel.Text(null)
            },
            split,
            Tool("style", "Style", LucideIcons.ALargeSmall) { vm.panel = if (clip.kind == "shape") Panel.ShapeStyle else Panel.Text(clip.id) },
            Tool("animation", "Animations", LucideIcons.SquarePlay) { vm.panel = Panel.Animation },
            delete,
            duplicate,
            Tool("tts", "Text to speech", LucideIcons.AudioLines, enabled = clip.kind == "text") { vm.panel = Panel.Speech(clip.id) },
            // the person covers the words
            Tool("behind", "Behind the person", LucideIcons.UserRound) { vm.panel = Panel.Behind },
            // on screen from the first frame to the last
            Tool("lasting", "Lasting text", LucideIcons.MoveHorizontal) {
                vm.edit(select = { clip.id }) { lastingText(clip.id) }
                vm.message = "The text now shows for the whole video"
            },
            Tool("texteffects", "Effects", LucideIcons.WandSparkles, enabled = clip.kind == "text") { vm.panel = Panel.Text(clip.id, tab = 4) },
            Tool("tracking", "Tracking", LucideIcons.Crosshair) { vm.panel = Panel.Tracking },
            // one clip per line or sentence, each for its share of the time
            Tool("autosplit", "Auto split", LucideIcons.SquareSplitHorizontal, enabled = clip.kind == "text") {
                vm.edit(select = { clip.id }) { autoSplitText(clip.id) }
            },
            layer,
            Tool("basic", "Position and size", LucideIcons.SlidersHorizontal) { vm.panel = Panel.Basic },
            // several titles and stickers at once, starting with this one
            Tool("multiselect", "Multi-select", LucideIcons.SquareCheckBig) {
                vm.select(null)
                vm.chosen = setOf(clip.id)
            },
        )
        // a look on its row: its strength or its settings, then the clip tools
        else -> if (row == RowKind.FILTER) listOf(
            Tool("adjust", "Adjust", LucideIcons.SlidersHorizontal) {
                vm.panel = if (clip.effectId == "concat.adjust") Panel.Adjust else Panel.Packages("filter", Panel.Target.Layer)
            },
            duplicate,
            split,
            Tool("layer", "Layer", LucideIcons.Layers) { vm.panel = Panel.Layer },
            delete,
        ) else listOf(
            // an effect: its settings, another in its place, and what it treats
            Tool("adjust", "Adjust", LucideIcons.SlidersHorizontal) { vm.panel = Panel.LayerAdjust },
            Tool("replace", "Replace", LucideIcons.Replace) { vm.panel = Panel.Packages("effect", Panel.Target.Layer) },
            duplicate,
            Tool("object", "Object", LucideIcons.Database) { vm.panel = Panel.EffectObject },
            delete,
            Tool("layer", "Layer", LucideIcons.Layers) { vm.panel = Panel.Layer },
        )
    }
}

/** The effects the search sheet shows as trending: our newest. */
private val TRENDING_EFFECTS = listOf("capcraft.disco-lights", "capcraft.confetti", "capcraft.twinkle", "capcraft.light-leak")

/** A shelf of the search sheet: a heading and the tools under it. */
private class Shelf(val title: String, val tools: List<Tool>)

/** [text] as it is searched: small letters, no accents. */
internal fun plain(text: String): String =
    java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()

/**
 * Every tool in one sheet, by what it works on: the clip's first (the chosen one, else the one under
 * the playhead, which is then chosen), then what adds to the video. The last used sit on top. Typed
 * into, it finds the tools and the effects whose names match. Choosing anything closes it and does it.
 */
@Composable
fun ToolSearch(vm: EditorViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    val pickers = rememberPickers()
    var query by remember { mutableStateOf("") }
    val clip = vm.selectedClip ?: vm.mainClipAtPlayhead()
    val row = if (vm.selectedClip != null) vm.selectedRow else RowKind.MAIN
    val shelves = buildList {
        if (clip != null && row != null) {
            // the tools behind a tool that opens a bar of its own stand in its place
            fun act(tool: Tool) = tool.copy(action = { if (vm.selected != clip.id) vm.select(clip.id); tool.action() })
            val all = clipTools(vm, clip, row, pickers)
            val set = toolSetOf(vm, clip, row)
            val sorted = if (set == null) emptyMap() else ToolCatalog.sort(set, all) { it.id }
            if (set == null) add(Shelf(context.getString(R.string.dock_this_clip), all.map(::act)))
            sorted.forEach { (tab, tools) ->
                add(Shelf(context.getString(tab.title), tools.flatMap { t -> clipSubTools(vm, clip, t.id).ifEmpty { listOf(t) } }.map(::act)))
            }
        }
        for ((group, title) in listOf(
            "audio" to R.string.ui_audio, "text" to R.string.ui_text, "captions" to R.string.ui_captions, "effects" to R.string.ui_effects,
            "filters" to R.string.ui_filters, "overlay" to R.string.ui_overlay, "canvas" to R.string.dock_canvas,
        )) add(Shelf(context.getString(title), groupTools(vm, group, pickers)))
        add(Shelf(context.getString(R.string.ui_stickers), rootTools(vm).filter { it.id == "stickers" || it.id == "collage" }))
    }
    val every = shelves.flatMap { it.tools }.filter { it.enabled }
    val recent = RecentTools.version.intValue.let { RecentTools.all(context) }.mapNotNull { id -> every.firstOrNull { it.id == id } }
    val effects = io.github.artcraftandroid.capcraft.ui.editor.panels.rememberPackages("effect")
        .filter { it.category !in setOf("Cutout", "Color", "Basic", "Text") }
    val words = plain(query.trim())
    val tools = if (words.isEmpty()) emptyList() else every.filter { words in plain(tr(context, it)) || words in plain(searchLabel(context, it)) }.distinctBy { it.id }
    val found = if (words.isEmpty()) emptyList() else effects.filter { words in plain(catalogName(context, it.id, it.name)) }.take(9)

    @Composable
    fun Line(line: List<Tool>) = Row(Modifier.fillMaxWidth()) {
        line.forEach { tool -> ToolItem(tool.copy(action = { onClose(); tool.action() }), Modifier.weight(1f).height(74.dp), searchLabel(context, tool)) }
        repeat(4 - line.size) { Spacer(Modifier.weight(1f)) }
    }

    androidx.activity.compose.BackHandler(onBack = onClose)
    Box(
        Modifier.fillMaxSize().background(Color(0x99000000))
            .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = onClose),
    ) {
        val pull = io.github.artcraftandroid.capcraft.ui.editor.panels.rememberSheetPull(onClose)
        Column(
            Modifier.fillMaxSize().statusBarsPadding().padding(top = 60.dp)
                .graphicsLayer { translationY = pull.offset.value }
                .clip(Corner.Sheet)
                .background(Surface.Sheet)
                .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {}
                .navigationBarsPadding().imePadding(),
        ) {
            io.github.artcraftandroid.capcraft.ui.editor.panels.SheetHandle(pull)
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    io.github.artcraftandroid.capcraft.ui.editor.panels.SearchField(query, { query = it }, stringResource(R.string.ui_describe_what_you_want_to_do))
                }
                Text(
                    stringResource(R.string.ui_cancel),
                    style = Type.BodyStrong,
                    modifier = Modifier.press(onClick = onClose).padding(horizontal = 12.dp, vertical = 12.dp),
                )
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
                if (words.isEmpty()) {
                    if (recent.isNotEmpty()) {
                        item { SearchHeading(stringResource(R.string.dock_recent)) }
                        items(recent.chunked(4)) { Line(it) }
                    }
                    item {
                        SearchHeading(stringResource(R.string.dock_trending))
                        EffectRow(vm, effects.filter { it.id in TRENDING_EFFECTS }.sortedBy { TRENDING_EFFECTS.indexOf(it.id) }) { e ->
                            onClose()
                            vm.addLayer(e.id, e.name)
                        }
                    }
                    shelves.forEach { shelf ->
                        if (shelf.tools.isEmpty()) return@forEach
                        item { SearchHeading(shelf.title) }
                        items(shelf.tools.chunked(4)) { Line(it) }
                    }
                } else {
                    if (tools.isEmpty() && found.isEmpty()) {
                        item { Text(stringResource(R.string.dock_nothing), style = Type.Small, modifier = Modifier.padding(vertical = 24.dp)) }
                    }
                    items(tools.chunked(4)) { Line(it) }
                    if (found.isNotEmpty()) {
                        item { SearchHeading(stringResource(R.string.ui_effects)) }
                        items(found.chunked(4)) { line ->
                            EffectRow(vm, line) { e ->
                                onClose()
                                vm.addLayer(e.id, e.name)
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                    }
                }
            }
        }
    }
}

/** A tool's name out of its bar: the two speeds say what they are. */
private fun searchLabel(context: android.content.Context, tool: Tool): String = when (tool.id) {
    "normal" -> context.getString(R.string.dock_speed_normal)
    "curve" -> context.getString(R.string.dock_speed_curve)
    else -> dockLabel(context, tool)
}

/** A tool's full name. */
private fun tr(context: android.content.Context, tool: Tool): String =
    builtinLabel(context, tool.label).takeIf { it != tool.label } ?: io.github.artcraftandroid.capcraft.ui.translate(context, tool.label)

/** A shelf's title in the search sheet. */
@Composable
private fun SearchHeading(title: String) {
    Text(title, style = Type.BodyStrong.copy(fontSize = 15.sp), modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 6.dp))
}

/** Up to four effects across: the frame at the playhead through each, its name under it. */
@Composable
private fun EffectRow(
    vm: EditorViewModel,
    line: List<io.github.artcraftandroid.capcraft.core.PackageInfo>,
    onPick: (io.github.artcraftandroid.capcraft.core.PackageInfo) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        line.forEach { e ->
            Column(Modifier.weight(1f).clickable { onPick(e) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(6.dp))) {
                    io.github.artcraftandroid.capcraft.ui.editor.panels.PreviewTile(vm, e.id)
                }
                Spacer(Modifier.height(4.dp))
                Text(catalogName(LocalContext.current, e.id, e.name), style = Type.Small.copy(color = Palette.TextSecondary, fontSize = 11.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        repeat(4 - line.size) { Spacer(Modifier.weight(1f)) }
    }
}
