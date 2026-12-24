package io.github.artcraftandroid.capcraft.ui.home

import io.github.artcraftandroid.capcraft.ui.tr
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import io.github.artcraftandroid.capcraft.R
import io.github.artcraftandroid.capcraft.ui.builtinLabel
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.artcraftandroid.capcraft.core.ProjectSummary
import io.github.artcraftandroid.capcraft.core.createProject
import io.github.artcraftandroid.capcraft.core.deleteProject
import io.github.artcraftandroid.capcraft.core.listTrash
import io.github.artcraftandroid.capcraft.core.restoreProject
import io.github.artcraftandroid.capcraft.core.trashProject
import io.github.artcraftandroid.capcraft.core.duplicateProject
import io.github.artcraftandroid.capcraft.core.listProjects
import io.github.artcraftandroid.capcraft.core.renameProject
import io.github.artcraftandroid.capcraft.engine.Threads
import io.github.artcraftandroid.capcraft.engine.clock
import io.github.artcraftandroid.capcraft.engine.userMessage
import io.github.artcraftandroid.capcraft.ui.Glyph
import io.github.artcraftandroid.capcraft.ui.LucideIcons
import io.github.artcraftandroid.capcraft.ui.Palette
import io.github.artcraftandroid.capcraft.ui.common.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import io.github.artcraftandroid.capcraft.ui.Area
import io.github.artcraftandroid.capcraft.ui.Corner
import io.github.artcraftandroid.capcraft.ui.DuoGlyph
import io.github.artcraftandroid.capcraft.ui.DuoIcon
import io.github.artcraftandroid.capcraft.ui.Figtree
import io.github.artcraftandroid.capcraft.ui.Motion
import io.github.artcraftandroid.capcraft.ui.Space
import io.github.artcraftandroid.capcraft.ui.Surface
import io.github.artcraftandroid.capcraft.ui.editor.panels.SheetHandle
import io.github.artcraftandroid.capcraft.ui.editor.panels.rememberSheetPull
import io.github.artcraftandroid.capcraft.ui.press
import io.github.artcraftandroid.capcraft.ui.toolIcon

/**
 * The home screens' colours: light, as the reference's are, or dark while the phone is in dark mode.
 * The editor is dark either way.
 */
private class HomeColors(
    val dark: Boolean,
    val Background: Color,
    val Ink: Color,
    /** A glyph on an [Ink] square. */
    val OnInk: Color,
    val Muted: Color,
    val Hairline: Color,
    val Tile: Color,
    /** Sheets and dialogs over the tabs. */
    val Sheet: Color,
    /** Text fields and Cancel buttons. */
    val Field: Color,
    /** Rings, small rules and an icon's second layer at rest. */
    val Ring: Color,
    /** The bottom bar, and the mark under its open tab. */
    val Bar: Color,
    val Mark: Color,
)

private val LightHome = HomeColors(
    dark = false,
    Background = Color.White,
    Ink = Color(0xFF161823),
    OnInk = Color.White,
    Muted = Color(0xFF6C6E76),
    Hairline = Color(0xFFE6E7EA),
    Tile = Color(0xFFF1F2F4),
    Sheet = Color.White,
    Field = Color(0xFFE7E8EC),
    Ring = Color(0xFFC4C4C8),
    Bar = Color.White,
    Mark = Color(0xFFD3F3F7),
)

/** The same pages on the editor's desk. */
private val DarkHome = HomeColors(
    dark = true,
    Background = Surface.Desk,
    Ink = Palette.Text,
    OnInk = Surface.Desk,
    Muted = Palette.TextSecondary,
    Hairline = Surface.Line,
    Tile = Surface.Card,
    Sheet = Surface.Sheet,
    Field = Surface.Field,
    Ring = Color(0xFF5C5C60),
    Bar = Surface.Bar,
    Mark = Color(0xFF17414A),
)

private val Home: HomeColors
    @Composable @ReadOnlyComposable get() = if (isSystemInDarkTheme()) DarkHome else LightHome

@Composable
@ReadOnlyComposable
private fun ink(size: Float, weight: FontWeight = FontWeight.Normal, color: Color = Home.Ink) =
    TextStyle(color = color, fontFamily = Figtree, fontSize = size.sp, fontWeight = weight)

/** A new project's title: the date and a count for the day, as phone editors name new drafts ("1016-02"). */
private fun newProjectName(existing: List<ProjectSummary>): String {
    val day = SimpleDateFormat("MMdd", Locale.US).format(Date())
    val used = existing.mapNotNull { Regex("^$day-(\\d+)$").find(it.name)?.groupValues?.get(1)?.toIntOrNull() }
    return "%s-%02d".format(Locale.US, day, (used.maxOrNull() ?: 0) + 1)
}

/** A home shortcut: the tool that opens on the media picked for it, in the colour of its [area]. */
private class Shortcut(val id: String, val label: String, val icon: DuoIcon, val area: Area, val videoOnly: Boolean = true)

/**
 * The home tools. Shoot and record hands over to the phone's camera; Audio tools and Photo tools
 * open a list of their own.
 */
private val SHORTCUTS = listOf(
    Shortcut("autocut", "AutoCut", toolIcon("home_autocut", LucideIcons.Clapperboard), Area.EDIT, videoOnly = false),
    Shortcut("retouch", "Retouch", toolIcon("home_retouch", LucideIcons.Smile), Area.PERSON, videoOnly = false),
    Shortcut("phototools", "Photo tools", toolIcon("home_photo", LucideIcons.Image), Area.FILTER, videoOnly = false),
    Shortcut("camera", "Shoot and record", toolIcon("home_record", LucideIcons.Camera), Area.PERSON),
    Shortcut("enhance", "Auto enhance", toolIcon("home_enhance", LucideIcons.WandSparkles), Area.EFFECT, videoOnly = false),
    Shortcut("cover", "Cover maker", toolIcon("home_cover", LucideIcons.ImagePlay), Area.STICKER),
    Shortcut("captions", "Auto captions", toolIcon("autocaptions", LucideIcons.Captions), Area.CAPTION),
    Shortcut("removebg", "Remove background", toolIcon("autoremove", LucideIcons.UserRoundX), Area.PERSON, videoOnly = false),
    Shortcut("speed", "Adjust speed", toolIcon("speed", LucideIcons.Gauge), Area.MOTION),
    Shortcut("audiotools", "Audio tools", toolIcon("audio", LucideIcons.AudioLines), Area.SOUND),
)

/** Photo tools' list: each a tool, with what it does in a line. */
private val PHOTO_TOOLS = listOf(
    Triple("collage", "Collage", "Lay two to nine photos or videos out together."),
    Triple("lighting", "Smart lighting", "Brighten a dark photo in one tap."),
    Triple("framecapture", "Frame capture", "Keep a still from a video as a photo."),
)

/** Audio tools' list: each a tool the picked video opens on, with what it does in a line. */
private val AUDIO_TOOLS = listOf(
    Triple("record", "Record", "Speak over a video as it plays."),
    Triple("noise", "Reduce noise", "Quiet the hiss and hum behind a voice."),
    Triple("enhancevoice", "Enhance voice", "Make a voice clearer and closer."),
    Triple("extract", "Extract audio", "Take a video's sound out as a clip of its own."),
)

@Composable
fun HomeScreen(
    shared: List<Uri>,
    consumeShared: () -> Unit,
    open: (path: String, incoming: List<Uri>, then: String?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var projects by remember { mutableStateOf<List<ProjectSummary>?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var menuFor by remember { mutableStateOf<ProjectSummary?>(null) }
    var renaming by remember { mutableStateOf<ProjectSummary?>(null) }
    var deleting by remember { mutableStateOf<ProjectSummary?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var licences by remember { mutableStateOf(false) }
    var about by remember { mutableStateOf(false) }
    /** 0 Edit, 1 Projects, 2 Me. */
    var tab by remember { mutableIntStateOf(0) }
    var searching by remember { mutableStateOf(false) }
    /** Projects ticked in Select; null when not selecting. */
    var managing by remember { mutableStateOf<Set<String>?>(null) }
    var deletingMany by remember { mutableStateOf(false) }
    /** The trash: projects deleted in the last thirty days. */
    var trash by remember { mutableStateOf<List<ProjectSummary>?>(null) }
    var showingTrash by remember { mutableStateOf(false) }
    var trashMenu by remember { mutableStateOf<ProjectSummary?>(null) }
    var purging by remember { mutableStateOf<ProjectSummary?>(null) }

    // the Projects tab, however it is reached, takes the mark of the project just edited off
    LaunchedEffect(tab) { if (tab == 1) JustEdited.path = null }

    // a project opened here is the one the Projects tab shows on coming back
    fun edit(path: String, incoming: List<Uri>, then: String?) {
        JustEdited.path = path
        open(path, incoming, then)
    }

    LaunchedEffect(refresh) {
        projects = withContext(Threads.commands) { runCatching { listProjects() }.getOrDefault(emptyList()) }
        trash = withContext(Threads.commands) { runCatching { listTrash() }.getOrDefault(emptyList()) }
    }

    // Bars to match the pages, light or dark; dark again for the editor.
    val activity = LocalContext.current as? ComponentActivity
    val dark = Home.dark
    val under = Home.Bar.toArgb()
    DisposableEffect(activity, dark) {
        activity?.enableEdgeToEdge(
            statusBarStyle = if (dark) {
                SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            } else {
                SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
            },
            navigationBarStyle = if (dark) {
                SystemBarStyle.dark(under)
            } else {
                SystemBarStyle.light(under, under)
            },
        )
        onDispose {
            activity?.enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK),
                navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK),
            )
        }
    }

    /** The tool the next picked media is for (a shortcut), or null for a plain new project. */
    var tool by remember { mutableStateOf<String?>(null) }

    fun startProject(uris: List<Uri>, then: String?) {
        if (uris.isEmpty()) return
        scope.launch {
            runCatching {
                withContext(Threads.commands) {
                    val existing = projects ?: runCatching { listProjects() }.getOrDefault(emptyList())
                    createProject(newProjectName(existing), 1080u, 1920u, 30u)
                }
            }.onSuccess { edit(it.path, uris, then) }
                .onFailure { message = it.userMessage }
        }
    }

    // Files shared to the app become a project of their own.
    LaunchedEffect(shared) {
        if (shared.isNotEmpty()) {
            val uris = shared
            consumeShared()
            // shared files open plainly, whatever shortcut was last begun
            startProject(uris, null)
        }
    }

    /** The media picker for a new project; the shortcut belongs to this pick only, a cancelled pick forgets it. */
    fun pick(kinds: io.github.artcraftandroid.capcraft.ui.common.MediaKinds) =
        io.github.artcraftandroid.capcraft.ui.common.MediaPick.open(kinds, multiple = true, onCancel = { tool = null }) { uris ->
            val then = tool
            tool = null
            startProject(uris, then)
        }
    fun newVideo() = pick(io.github.artcraftandroid.capcraft.ui.common.MediaKinds.BOTH)
    fun shortcut(id: String, videoOnly: Boolean) {
        tool = id
        pick(if (videoOnly) io.github.artcraftandroid.capcraft.ui.common.MediaKinds.VIDEO else io.github.artcraftandroid.capcraft.ui.common.MediaKinds.BOTH)
    }

    var audioTools by remember { mutableStateOf(false) }
    var photoTools by remember { mutableStateOf(false) }
    // Shoot and record: the phone's camera records into our cache, and what it records starts a project
    val homeContext = LocalContext.current
    var capture by remember { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo()) { recorded ->
        val uri = capture
        capture = null
        if (recorded && uri != null) startProject(listOf(uri), null)
    }
    fun shoot() {
        val folder = java.io.File(homeContext.cacheDir, "captures").apply { mkdirs() }
        val file = java.io.File(folder, "capture-${System.currentTimeMillis()}.mp4")
        val uri = androidx.core.content.FileProvider.getUriForFile(homeContext, homeContext.packageName + ".files", file)
        capture = uri
        runCatching { camera.launch(uri) }.onFailure {
            capture = null
            message = "There is no camera app to record with"
        }
    }

    androidx.activity.compose.BackHandler(enabled = tab != 0 || managing != null || searching) {
        when {
            managing != null -> managing = null
            searching -> searching = false
            else -> tab = 0
        }
    }

    Box(Modifier.fillMaxSize().background(Home.Background)) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    0 -> EditTab(
                        projects = projects.orEmpty(),
                        onNewVideo = ::newVideo,
                        onCaptions = {
                            // Edit photo: a photo of the phone's, opened as the editor's picture
                            tool = "photo"
                            io.github.artcraftandroid.capcraft.ui.common.MediaPick.open(
                                io.github.artcraftandroid.capcraft.ui.common.MediaKinds.IMAGE,
                                multiple = false,
                                onCancel = { tool = null },
                                // the picker's second tab, as the reference's photo editor has it
                                onCollage = { uris ->
                                    tool = null
                                    startProject(uris, "collage")
                                },
                            ) { uris ->
                                tool = null
                                startProject(uris, "photo")
                            }
                        },
                        onShortcut = {
                            when (it.id) {
                                "camera" -> shoot()
                                "audiotools" -> audioTools = true
                                "phototools" -> photoTools = true
                                else -> shortcut(it.id, it.videoOnly)
                            }
                        },
                        onOpen = { edit(it.path, emptyList(), null) },
                        onAllProjects = { tab = 1 },
                        onSearch = { tab = 1; searching = true },
                    )
                    1 -> ProjectsTab(
                        projects = projects,
                        searching = searching,
                        onSearching = { searching = it },
                        managing = managing,
                        onManaging = { managing = it },
                        onOpen = { edit(it.path, emptyList(), null) },
                        onMenu = { menuFor = it },
                        onCreate = ::newVideo,
                        trash = trash,
                        showingTrash = showingTrash,
                        onShowTrash = { showingTrash = it; managing = null },
                        onTrashMenu = { trashMenu = it },
                    )
                    else -> MeTab(onLicences = { licences = true }, onAbout = { about = true }, onCleared = { message = it })
                }
            }
            val picked = managing
            if (picked != null && tab == 1) {
                SelectBar(
                    all = picked.size == projects.orEmpty().size,
                    count = picked.size,
                    onAll = { managing = if (picked.size == projects.orEmpty().size) emptySet() else projects.orEmpty().map { it.path }.toSet() },
                    onDelete = { deletingMany = true },
                )
            } else {
                BottomBar(tab, latest = projects?.firstOrNull { it.path == JustEdited.path }) {
                    tab = it
                    searching = false
                }
            }
        }

        if (audioTools) {
            ToolsSheet(stringResource(R.string.ui_audio_tools), AUDIO_TOOLS, onClose = { audioTools = false }) { id ->
                audioTools = false
                shortcut(id, videoOnly = true)
            }
        }
        if (photoTools) {
            ToolsSheet(stringResource(R.string.ui_photo_tools), PHOTO_TOOLS, onClose = { photoTools = false }) { id ->
                photoTools = false
                val kinds = when (id) {
                    "collage" -> io.github.artcraftandroid.capcraft.ui.common.MediaKinds.BOTH
                    "lighting" -> io.github.artcraftandroid.capcraft.ui.common.MediaKinds.IMAGE
                    else -> io.github.artcraftandroid.capcraft.ui.common.MediaKinds.VIDEO
                }
                io.github.artcraftandroid.capcraft.ui.common.MediaPick.open(kinds, multiple = id == "collage", onCancel = {}) { uris ->
                    startProject(uris.take(9), id)
                }
            }
        }

        if (deletingMany) {
            val picked = managing.orEmpty()
            HomeConfirm(
                text = "Move ${picked.size} project${if (picked.size == 1) "" else "s"} to the Trash? They're kept there for 30 days.",
                confirm = "Move",
                onDismiss = { deletingMany = false },
            ) {
                deletingMany = false
                managing = null
                scope.launch {
                    withContext(Threads.commands) { picked.forEach { runCatching { trashProject(it) } } }
                    message = "Moved to the Trash"
                    refresh++
                }
            }
        }
        menuFor?.let { p ->
            ProjectSheet(
                p,
                onDismiss = { menuFor = null },
                onRename = { menuFor = null; renaming = p },
                onDuplicate = {
                    menuFor = null
                    scope.launch {
                        runCatching { withContext(Threads.commands) { duplicateProject(p.path, p.name) } }
                            .onFailure { message = it.userMessage }
                        refresh++
                    }
                },
                onDelete = { menuFor = null; deleting = p },
            )
        }
        renaming?.let { p ->
            RenameSheet(p.name, onDismiss = { renaming = null }) { name ->
                renaming = null
                scope.launch {
                    runCatching { withContext(Threads.commands) { renameProject(p.path, name) } }
                        .onFailure { message = it.userMessage }
                    refresh++
                }
            }
        }
        deleting?.let { p ->
            HomeConfirm(
                text = "Move this project to the Trash? It's kept there for 30 days.",
                confirm = "Move",
                onDismiss = { deleting = null },
            ) {
                deleting = null
                scope.launch {
                    runCatching { withContext(Threads.commands) { trashProject(p.path) } }
                        .onSuccess { message = "Moved to the Trash" }
                        .onFailure { message = it.userMessage }
                    refresh++
                }
            }
        }
        trashMenu?.let { p ->
            TrashSheet(
                p,
                onDismiss = { trashMenu = null },
                onRestore = {
                    trashMenu = null
                    scope.launch {
                        runCatching { withContext(Threads.commands) { restoreProject(p.path) } }
                            .onSuccess { message = "Restored" }
                            .onFailure { message = it.userMessage }
                        refresh++
                    }
                },
                onDelete = { trashMenu = null; purging = p },
            )
        }
        purging?.let { p ->
            HomeConfirm(
                text = "Delete this project for good? This can't be undone.",
                confirm = "Delete",
                onDismiss = { purging = null },
            ) {
                purging = null
                scope.launch {
                    runCatching { withContext(Threads.commands) { deleteProject(p.path) } }
                        .onFailure { message = it.userMessage }
                    refresh++
                }
            }
        }
        if (about) AboutScreen(onBack = { about = false })
        if (licences) LicencesScreen(onBack = { licences = false })
        Toast(message) { message = null }
    }
}

// ── Edit ──

/** A group of tools on the home page: its name, its [tools]. */
/** The page's tools in the order they are laid out: making a video first, then photos, then sound. */
private val TOOLS = shortcuts(
    "autocut", "captions", "camera", "speed", "removebg", "retouch", "enhance", "cover", "phototools", "audiotools",
)

private fun shortcuts(vararg ids: String) = ids.map { id -> SHORTCUTS.first { it.id == id } }

/** Whether the home page has made its entrance this run: it makes one, not one a visit. */
private object Entrance {
    var done = Motion.calm
}

/** The page's [step]th block coming up into place as [progress] runs from 0 to 1. */
private fun Modifier.arrive(progress: () -> Float, step: Int): Modifier = graphicsLayer {
    val t = ((progress() - step * 0.12f) / 0.55f).coerceIn(0f, 1f)
    alpha = t
    translationY = (1f - t) * 14.dp.toPx()
}

@Composable
private fun EditTab(
    projects: List<ProjectSummary>,
    onNewVideo: () -> Unit,
    onCaptions: () -> Unit,
    onShortcut: (Shortcut) -> Unit,
    onOpen: (ProjectSummary) -> Unit,
    onAllProjects: () -> Unit,
    onSearch: () -> Unit,
) {
    val entrance = remember { Animatable(if (Entrance.done || Motion.calm) 1f else 0f) }
    LaunchedEffect(Unit) {
        Entrance.done = true
        entrance.animateTo(1f, tween(480, easing = LinearOutSlowInEasing))
    }
    val at = { entrance.value }
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = Space.l, end = Space.xs).arrive(at, 0),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.inicio_welcome),
                style = ink(22f, FontWeight.Bold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(Modifier.size(48.dp).press(onClick = onSearch), contentAlignment = Alignment.Center) {
                Glyph(LucideIcons.Search, Home.Ink, size = 24.dp, description = stringResource(R.string.ui_search_projects))
            }
        }
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = Space.l).arrive(at, 1),
            horizontalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            CreateCard(
                stringResource(R.string.ui_new_video), DuoIcons.newVideo, Palette.Accent, Palette.OnAccent, Palette.OnAccent.copy(alpha = 0.28f),
                Modifier.weight(1.15f), onNewVideo,
            )
            CreateCard(
                stringResource(R.string.ui_edit_photo), DuoIcons.photo, Home.Tile, Home.Ink, Area.FILTER.color,
                Modifier.weight(1f), onCaptions,
            )
        }
        Column(Modifier.arrive(at, 2)) {
            Spacer(Modifier.height(Space.s))
            // five a row, so the whole page shows at once; four when the letters are set large
            val columns = if (LocalDensity.current.fontScale > 1.15f) 4 else 5
            TOOLS.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(horizontal = Space.s)) {
                    row.forEach { s -> ToolButton(s, Modifier.weight(1f)) { onShortcut(s) } }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        val latest = projects.firstOrNull()
        if (latest != null) {
            Spacer(Modifier.height(Space.s))
            ContinueCard(latest, Modifier.arrive(at, 3)) { onOpen(latest) }
        }
        if (projects.size > 1) {
            Spacer(Modifier.height(Space.s))
            Column(Modifier.arrive(at, 3)) {
                SectionTitle(stringResource(R.string.inicio_recent), action = stringResource(R.string.inicio_see_all), onAction = onAllProjects)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = Space.l),
                    horizontalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    items(projects.subList(1, minOf(projects.size, 13)), key = { it.path }) { p -> RecentTile(p) { onOpen(p) } }
                }
            }
        }
        Spacer(Modifier.height(Space.l))
    }
}

/** The home page's own icons, each with the Lucide one that stands in for it. */
private object DuoIcons {
    val newVideo = toolIcon("home_newvideo", LucideIcons.Plus)
    val photo = toolIcon("home_photo", LucideIcons.Image)
    val projects = toolIcon("home_projects", LucideIcons.Folder)
    val edit = toolIcon("home_edit", LucideIcons.Scissors)
    val me = toolIcon("home_me", LucideIcons.UserRound)
}

/** A block's name on the home page, with what opens the rest of it at the right. */
@Composable
private fun SectionTitle(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 36.dp).padding(start = Space.l, end = Space.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = ink(16f, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (action != null) {
            Row(
                Modifier.heightIn(min = 44.dp).press(onClick = onAction).padding(horizontal = Space.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(action, style = ink(13f, FontWeight.Medium, Home.Muted), maxLines = 1)
                Glyph(LucideIcons.ChevronRight, Home.Muted, size = 16.dp)
            }
        }
    }
}

/** One of the two ways to begin: its icon beside its name, on [fill]. */
@Composable
private fun CreateCard(label: String, icon: DuoIcon, fill: Color, tint: Color, accent: Color, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.fillMaxHeight().heightIn(min = 72.dp).press(onClick = onClick).clip(RoundedCornerShape(16.dp)).background(fill).padding(horizontal = 14.dp, vertical = Space.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DuoGlyph(icon, tint, accent, size = 28.dp)
        Spacer(Modifier.width(10.dp))
        Text(label, style = ink(16f, FontWeight.SemiBold, tint).copy(lineHeight = 19.sp), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}

/** The shape of [p]'s frame, kept between [least] and [most] so a list stays a list. */
private fun shapeOf(p: ProjectSummary, least: Float, most: Float): Float =
    if (p.width == 0u || p.height == 0u) least else (p.width.toFloat() / p.height.toFloat()).coerceIn(least, most)

/** A project's cover filling its box, or a strip of film while it has none. */
@Composable
private fun Cover(p: ProjectSummary, modifier: Modifier, over: @Composable BoxScope.() -> Unit = {}) {
    val cover = rememberCover(p)
    Box(modifier.background(Home.Field), contentAlignment = Alignment.Center) {
        if (cover != null) Image(cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Glyph(LucideIcons.Film, Home.Muted, size = 24.dp)
        over()
    }
}

/** How long a project runs, in the corner of its cover; a photo has its mark instead. */
@Composable
private fun LengthMark(p: ProjectSummary, modifier: Modifier) {
    Box(modifier.padding(6.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xB3000000)).padding(horizontal = 6.dp, vertical = 2.dp)) {
        if (rememberIsPhoto(p)) Glyph(LucideIcons.Image, Color.White, size = 13.dp)
        else Text(clock(p.durationUs), style = ink(11f, FontWeight.Medium, Color.White), maxLines = 1)
    }
}

@Composable
private fun projectName(p: ProjectSummary) = p.name.ifBlank { stringResource(R.string.ui_untitled) }

@Composable
private fun edited(p: ProjectSummary) = stringResource(R.string.inicio_edited, tr(ago(p.modifiedMs)))

/** The project last worked on, wide and low, so going on with it is one tap. */
@Composable
private fun ContinueCard(p: ProjectSummary, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.padding(horizontal = Space.l).fillMaxWidth().press(onClick = onClick).clip(RoundedCornerShape(16.dp)).background(Home.Tile)
            .heightIn(min = 72.dp).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(p, Modifier.size(60.dp).clip(Corner.Chip))
        Column(Modifier.weight(1f).padding(horizontal = Space.m)) {
            Text(stringResource(R.string.inicio_continue), style = ink(16f, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            val facts = listOfNotNull(projectName(p), if (rememberIsPhoto(p)) null else clock(p.durationUs), tr(ago(p.modifiedMs)))
            Text(facts.joinToString("  ·  "), style = ink(13f, color = Home.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Glyph(LucideIcons.ChevronRight, Home.Muted, Modifier.padding(end = 6.dp), size = 20.dp)
    }
}

/** A recent project: a small square of its cover, every one the same size, with its name under it. */
@Composable
private fun RecentTile(p: ProjectSummary, onClick: () -> Unit) {
    Column(Modifier.width(84.dp).press(onClick = onClick)) {
        Cover(p, Modifier.size(84.dp).clip(Corner.Card)) { LengthMark(p, Modifier.align(Alignment.BottomEnd)) }
        Spacer(Modifier.height(Space.xs))
        Text(projectName(p), style = ink(12f, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A tool on the home page: its icon on a tile tinted with its area's colour, its name under it. */
@Composable
private fun ToolButton(s: Shortcut, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.press(onClick = onClick).padding(horizontal = 2.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(Home.Tile).background(s.area.color.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) { DuoGlyph(s.icon, Home.Ink, s.area.color, size = 26.dp) }
        Spacer(Modifier.height(6.dp))
        Text(
            builtinLabel(LocalContext.current, s.label),
            style = ink(12f, FontWeight.Medium).copy(lineHeight = 14.sp, textAlign = TextAlign.Center),
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A short list of tools under one name (Audio tools, Photo tools), in a sheet: each with what it does. */
@Composable
private fun ToolsSheet(title: String, tools: List<Triple<String, String, String>>, onClose: () -> Unit, onTool: (String) -> Unit) {
    HomeSheet(onClose) {
        Text(tr(title), style = ink(18f, FontWeight.Bold), modifier = Modifier.padding(horizontal = 20.dp, vertical = Space.s))
        tools.forEach { (id, name, line) ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).press { onTool(id) }.padding(horizontal = 20.dp, vertical = Space.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val (icon, area) = when (id) {
                    "record" -> LucideIcons.Mic to Area.SOUND
                    "noise" -> LucideIcons.AudioWaveform to Area.SOUND
                    "enhancevoice" -> LucideIcons.MicVocal to Area.SOUND
                    "collage" -> LucideIcons.LayoutTemplate to Area.CANVAS
                    "lighting" -> LucideIcons.Lightbulb to Area.STICKER
                    "framecapture" -> LucideIcons.ImagePlay to Area.EDIT
                    else -> LucideIcons.AudioLines to Area.SOUND
                }
                Box(Modifier.size(46.dp).clip(Corner.Card).background(area.color.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                    Glyph(icon, if (Home.dark) area.color else Home.Ink, size = 22.dp)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(builtinLabel(LocalContext.current, name), style = ink(15f, FontWeight.SemiBold))
                    Text(builtinLabel(LocalContext.current, line), style = ink(13f, color = Home.Muted))
                }
            }
        }
    }
}

/** The covers on show, kept while there is room: scrolling back over a list does not read them again. */
private val covers = object : android.util.LruCache<String, ImageBitmap>(12 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 2
}

@Composable
private fun rememberCover(p: ProjectSummary): ImageBitmap? {
    val key = "${p.cover}|${p.modifiedMs}"
    val cover by produceState(covers.get(key), key) {
        value = covers.get(key) ?: p.cover?.let { path ->
            withContext(Threads.thumbnails) {
                runCatching {
                    // a cover is 240 to 720 across: none needs more than half of the largest
                    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(path, size)
                    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply {
                        inSampleSize = if (size.outWidth > 600) 2 else 1
                        inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                    })?.asImageBitmap()?.also { covers.put(key, it) }
                }.getOrNull()
            }
        }
    }
    return cover
}

// ── Projects ──

@Composable
private fun ProjectsTab(
    projects: List<ProjectSummary>?,
    searching: Boolean,
    onSearching: (Boolean) -> Unit,
    managing: Set<String>?,
    onManaging: (Set<String>?) -> Unit,
    onOpen: (ProjectSummary) -> Unit,
    onMenu: (ProjectSummary) -> Unit,
    onCreate: () -> Unit,
    trash: List<ProjectSummary>?,
    showingTrash: Boolean,
    onShowTrash: (Boolean) -> Unit,
    onTrashMenu: (ProjectSummary) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    // All, Video and Photo, as the reference's chips sort its projects
    var kind by remember { mutableIntStateOf(0) }
    val shown = projects?.let { list ->
        val sorted = when (kind) {
            1 -> list.filter { !isPhoto(it) }
            2 -> list.filter { isPhoto(it) }
            else -> list
        }
        if (searching && query.isNotBlank()) sorted.filter { it.name.contains(query.trim(), ignoreCase = true) } else sorted
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (searching) {
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                    Row(
                        Modifier.weight(1f).heightIn(min = 42.dp).clip(Corner.Pill).background(Home.Tile).padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Glyph(LucideIcons.Search, Home.Muted, size = 18.dp)
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) Text(stringResource(R.string.ui_search_projects), style = ink(15f, color = Home.Muted))
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = ink(15f),
                                cursorBrush = SolidColor(Palette.Accent),
                                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                            )
                        }
                    }
                    Text(
                        stringResource(R.string.ui_cancel),
                        style = ink(15f),
                        modifier = Modifier.press { query = ""; onSearching(false) }.padding(horizontal = 12.dp, vertical = 12.dp),
                    )
                } else {
                    Text(stringResource(R.string.ui_projects), style = ink(22f, FontWeight.Bold), modifier = Modifier.weight(1f))
                    Box(Modifier.size(48.dp).press { onSearching(true) }, contentAlignment = Alignment.Center) {
                        Glyph(LucideIcons.Search, Home.Ink, size = 24.dp, description = stringResource(R.string.ui_search_projects))
                    }
                }
            }
            // the shelves along the top: what is on the phone, and the Trash
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.s)) {
                listOf("Local" to false, "Trash" to true).forEach { (label, isTrash) ->
                    val on = showingTrash == isTrash
                    val tint by animateColorAsState(if (on) Home.Ink else Home.Muted, Motion.fade(), label = "shelf")
                    val mark by animateDpAsState(if (on) 20.dp else 0.dp, Motion.move(), label = "mark")
                    Column(
                        Modifier.heightIn(min = 44.dp).semantics { selected = on }.press(role = Role.Tab) { onShowTrash(isTrash) }.padding(horizontal = 10.dp, vertical = Space.s),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(builtinLabel(LocalContext.current, label), style = ink(15f, if (on) FontWeight.SemiBold else FontWeight.Medium, tint), maxLines = 1)
                        Spacer(Modifier.height(5.dp))
                        Box(Modifier.size(mark.coerceAtLeast(0.dp), 3.dp).clip(Corner.Pill).background(Palette.Accent))
                    }
                }
            }
            if (showingTrash) {
                Text(
                    tr("Projects here are deleted for good after 30 days."),
                    style = ink(13f, color = Home.Muted),
                    modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 4.dp),
                )
                val bin = trash
                when {
                    bin == null -> Unit
                    bin.isEmpty() -> Box(Modifier.fillMaxWidth().padding(top = 96.dp), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.ui_the_trash_is_empty), style = ink(14f, color = Home.Muted))
                    }
                    else -> ProjectGrid(bin, bottom = Space.xl, managing = null, onOpen = onTrashMenu, onMenu = onTrashMenu)
                }
                return@Column
            }
            if (!projects.isNullOrEmpty()) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("All", "Video", "Photo").forEachIndexed { i, name ->
                        val on = i == kind
                        Box(
                            Modifier.heightIn(min = 44.dp).semantics { selected = on }.press(tick = true) { kind = i },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                builtinLabel(LocalContext.current, name),
                                style = ink(14f, FontWeight.Medium, if (on) Home.OnInk else Home.Ink),
                                maxLines = 1,
                                modifier = Modifier.clip(Corner.Pill).background(if (on) Home.Ink else Home.Tile).padding(horizontal = 16.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
                val count = shown?.size ?: projects.size
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(pluralStringResource(R.plurals.project_count, count, count), style = ink(14f, color = Home.Muted), modifier = Modifier.weight(1f))
                    Text(
                        tr(if (managing == null) "Select" else "Done"),
                        style = ink(14f, FontWeight.SemiBold),
                        modifier = Modifier.press { onManaging(if (managing == null) emptySet() else null) }.padding(horizontal = 8.dp, vertical = 13.dp),
                    )
                }
            }
            when {
                shown == null -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Palette.Accent, modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
                }
                shown.isEmpty() && projects.isNullOrEmpty() -> NoProjects(onCreate)
                shown.isEmpty() -> Box(Modifier.fillMaxWidth().padding(top = 96.dp), contentAlignment = Alignment.Center) {
                    Text(tr("No projects found"), style = ink(14f, color = Home.Muted))
                }
                else -> ProjectGrid(
                    shown,
                    bottom = 88.dp,
                    managing = managing,
                    onOpen = { p ->
                        val m = managing
                        if (m != null) onManaging(if (p.path in m) m - p.path else m + p.path) else onOpen(p)
                    },
                    onMenu = onMenu,
                )
            }
        }
        if (managing == null && !showingTrash && !projects.isNullOrEmpty()) {
            Row(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = Space.l, bottom = Space.l)
                    .height(52.dp)
                    .press(onClick = onCreate)
                    .clip(Corner.Pill)
                    .background(Palette.Accent)
                    .padding(start = Space.l, end = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(LucideIcons.Plus, Palette.OnAccent, size = 22.dp)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.ui_create), style = ink(16f, FontWeight.SemiBold, Palette.OnAccent))
            }
        }
    }
}

/** Nothing here yet: what goes here, and the button that starts it. */
@Composable
private fun NoProjects(onCreate: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(96.dp).clip(RoundedCornerShape(28.dp)).background(Home.Tile), contentAlignment = Alignment.Center) {
            DuoGlyph(DuoIcons.projects, Home.Ink, Palette.Accent, size = 44.dp)
        }
        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.inicio_empty_title), style = ink(18f, FontWeight.Bold).copy(textAlign = TextAlign.Center))
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.inicio_empty_text), style = ink(14f, color = Home.Muted).copy(textAlign = TextAlign.Center))
        Spacer(Modifier.height(20.dp))
        Box(
            Modifier.heightIn(min = 48.dp).press(onClick = onCreate).clip(Corner.Pill).background(Palette.Accent).padding(horizontal = 28.dp, vertical = Space.m),
            contentAlignment = Alignment.Center,
        ) { Text(stringResource(R.string.ui_new_video), style = ink(15f, FontWeight.SemiBold, Palette.OnAccent)) }
    }
}

/** Whether [p] was made as a photo (Edit photo, Smart lighting, a collage of photos). */
private fun isPhoto(p: ProjectSummary) = java.io.File(p.path, io.github.artcraftandroid.capcraft.ui.editor.PHOTO_MARK).exists()

@Composable
private fun rememberIsPhoto(p: ProjectSummary) = remember(p.path, p.modifiedMs) { isPhoto(p) }

/** A shelf of projects by their covers, each in its own shape, two across on a phone. */
@Composable
private fun ProjectGrid(
    list: List<ProjectSummary>,
    bottom: Dp,
    managing: Set<String>?,
    onOpen: (ProjectSummary) -> Unit,
    onMenu: (ProjectSummary) -> Unit,
) {
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Adaptive(148.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = Space.l, end = Space.l, top = Space.s, bottom = bottom),
        horizontalArrangement = Arrangement.spacedBy(Space.m),
        verticalItemSpacing = Space.m,
    ) {
        items(list, key = { it.path }) { p ->
            ProjectCard(p, ticked = managing?.contains(p.path), onOpen = { onOpen(p) }, onMenu = { onMenu(p) })
        }
    }
}

/** A project in the grid: its cover, then its name, when it was edited and its size, and its menu. */
@Composable
private fun ProjectCard(p: ProjectSummary, ticked: Boolean?, onOpen: () -> Unit, onMenu: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().then(if (ticked != null) Modifier.semantics { selected = ticked } else Modifier)
            .press(onLongClick = if (ticked == null) onMenu else null, onClick = onOpen),
    ) {
        Cover(
            p,
            Modifier.fillMaxWidth().aspectRatio(shapeOf(p, 0.68f, 1.6f)).clip(Corner.Card)
                .then(if (ticked == true) Modifier.border(2.5.dp, Palette.Accent, Corner.Card) else Modifier),
        ) {
            LengthMark(p, Modifier.align(Alignment.BottomEnd))
            if (ticked != null) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(Space.s).size(26.dp).clip(CircleShape)
                        .background(if (ticked) Palette.Accent else Color(0x66000000))
                        .then(if (ticked) Modifier else Modifier.border(1.5.dp, Color.White, CircleShape)),
                    contentAlignment = Alignment.Center,
                ) { if (ticked) Glyph(LucideIcons.Check, Palette.OnAccent, size = 17.dp) }
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(projectName(p), style = ink(14f, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${tr(ago(p.modifiedMs))} · ${size(p.sizeBytes)}", style = ink(12f, color = Home.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (ticked == null) {
                Box(Modifier.size(44.dp).press(onClick = onMenu), contentAlignment = Alignment.CenterEnd) {
                    Glyph(LucideIcons.EllipsisVertical, Home.Muted, size = 20.dp, description = stringResource(R.string.ui_more))
                }
            }
        }
    }
}

/** When a project was last changed, in the phone's own order of day, month and year. */
private fun stamp(ms: Long): String {
    val pattern = android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), "MMddyyyyHHmm").replace(", ", " ")
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(ms))
}

private fun size(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.0fGB".format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "%.0fMB".format(bytes / (1L shl 20).toDouble())
    else -> "%.0fKB".format(bytes / 1024.0)
}

/** In Select, in place of the tab bar: all or none, and delete the ticked. */
@Composable
private fun SelectBar(all: Boolean, count: Int, onAll: () -> Unit, onDelete: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Home.Bar).navigationBarsPadding()) {
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(Home.Hairline))
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tr(if (all) "Deselect all" else "Select all"), style = ink(15f), modifier = Modifier.press(onClick = onAll).padding(horizontal = 8.dp, vertical = 13.dp))
            Spacer(Modifier.weight(1f))
            Text(
                tr("Delete ($count)"),
                style = ink(15f, FontWeight.SemiBold, if (count == 0) Home.Muted else Palette.Danger),
                modifier = Modifier.press(enabled = count > 0, onClick = onDelete).padding(horizontal = 8.dp, vertical = 13.dp),
            )
        }
    }
}

/** The project last opened in the editor this run, until the Projects tab is opened. */
private object JustEdited {
    var path by mutableStateOf<String?>(null)
}

/**
 * The tabs along the bottom, over a mark that slides to the one open. Projects shows the cover of
 * the project just edited until it is opened.
 */
@Composable
private fun BottomBar(tab: Int, latest: ProjectSummary?, onTab: (Int) -> Unit) {
    val cover = latest?.let { rememberCover(it) }
    Column(Modifier.fillMaxWidth().background(Home.Bar).navigationBarsPadding()) {
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(Home.Hairline))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cell = maxWidth / 3
            val at by animateDpAsState(cell * tab + (cell - 60.dp) / 2, Motion.move(), label = "tab")
            Box(Modifier.offset { IntOffset(at.roundToPx(), 7.dp.roundToPx()) }.size(60.dp, 32.dp).clip(Corner.Pill).background(Home.Mark))
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = 64.dp)) {
                listOf(
                    Triple("Edit", DuoIcons.edit, 0),
                    Triple("Projects", DuoIcons.projects, 1),
                    Triple("Me", DuoIcons.me, 2),
                ).forEach { (label, icon, i) ->
                    val on = tab == i
                    val tint by animateColorAsState(if (on) Home.Ink else Home.Muted, Motion.fade(), label = "ink")
                    Column(
                        Modifier.weight(1f).fillMaxHeight().semantics { selected = on }.press(role = Role.Tab) { onTab(i) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.padding(top = 7.dp).height(32.dp), contentAlignment = Alignment.Center) {
                            if (i == 1 && !on && cover != null) {
                                Image(cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(24.dp).clip(RoundedCornerShape(7.dp)))
                            } else {
                                DuoGlyph(icon, tint, if (on) Palette.Accent else Home.Ring, size = 24.dp)
                            }
                        }
                        Text(
                            builtinLabel(LocalContext.current, label),
                            style = ink(11f, if (on) FontWeight.SemiBold else FontWeight.Medium, tint),
                            maxLines = 1,
                            modifier = Modifier.padding(top = 3.dp, bottom = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

// ── Me ──

/** The app's settings: one tall row a setting, its value or a chevron at the right. */
@Composable
private fun MeTab(onLicences: () -> Unit, onAbout: () -> Unit, onCleared: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val version = remember { appVersion(context) }
    var cache by remember { mutableStateOf<Long?>(null) }
    var clearing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { cache = withContext(Threads.commands) { cacheSize(context) } }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.ui_settings), style = ink(22f, FontWeight.Bold))
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            SettingRow(stringResource(R.string.settings_clear_cache), cache?.let(::size) ?: "") { clearing = true }
            SettingRow(stringResource(R.string.settings_licences), null, onLicences)
            SettingRow(stringResource(R.string.settings_about), null, onAbout)
            SettingRow(stringResource(R.string.settings_version), version, null)
        }
    }
    if (clearing) {
        HomeConfirm(
            text = stringResource(R.string.settings_clear_confirm),
            confirm = stringResource(R.string.settings_clear),
            onDismiss = { clearing = false },
        ) {
            clearing = false
            scope.launch {
                val freed = withContext(Threads.commands) { clearCaches(context) }
                cache = withContext(Threads.commands) { cacheSize(context) }
                onCleared(context.getString(R.string.settings_cache_cleared, size(freed)))
            }
        }
    }
}

private fun appVersion(context: android.content.Context): String =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: ""

/** One settings row: the label, then a value or (when it opens something) a chevron. */
@Composable
private fun SettingRow(label: String, value: String?, onClick: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.xs).heightIn(min = 60.dp)
            .then(if (onClick != null) Modifier.press(onClick = onClick) else Modifier)
            .clip(Corner.Card).background(Home.Tile).padding(horizontal = Space.l, vertical = Space.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(builtinLabel(LocalContext.current, label), style = ink(15f, FontWeight.Medium), modifier = Modifier.weight(1f))
        if (!value.isNullOrEmpty()) Text(value, style = ink(14f, color = Home.Muted), modifier = Modifier.padding(start = Space.m))
        if (onClick != null && value == null) Glyph(LucideIcons.ChevronRight, Home.Muted, size = 20.dp)
    }
}

/** A page over the tabs, with a back chevron and a title. */
@Composable
private fun Page(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().background(Home.Background).statusBarsPadding().navigationBarsPadding()) {
        Box(Modifier.fillMaxWidth().height(50.dp), contentAlignment = Alignment.Center) {
            Text(tr(title), style = ink(17f, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 56.dp))
            Box(Modifier.align(Alignment.CenterStart).padding(start = 4.dp).size(48.dp).press(onClick = onBack), contentAlignment = Alignment.Center) {
                Glyph(LucideIcons.ChevronLeft, Home.Ink, size = 24.dp, description = stringResource(R.string.ui_back))
            }
        }
        content()
    }
}

/** Where the app's source lives. */
private const val SOURCE_URL = "https://github.com/davidsonpsoares-oss/capcraft-br-editor"

/** What CapCraft is, who made the engine under it, and that it is nobody else's app. */
@Composable
private fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val version = remember { appVersion(context) }
    Page(stringResource(R.string.settings_about), onBack) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(24.dp))
            Text(stringResource(R.string.app_name), style = ink(26f, FontWeight.Bold))
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.settings_version_value, version), style = ink(13f, color = Home.Muted))
            Spacer(Modifier.height(28.dp))
            Text(
                stringResource(R.string.settings_about_description),
                style = ink(13f, color = Home.Muted).copy(textAlign = TextAlign.Center),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.settings_about_affiliation),
                style = ink(13f, color = Home.Muted).copy(textAlign = TextAlign.Center),
            )
            Spacer(Modifier.height(28.dp))
            // the source, as the licence asks of every copy handed on
            Text(stringResource(R.string.ui_source_code), style = ink(13f, color = Home.Muted))
            Spacer(Modifier.height(4.dp))
            Text(
                SOURCE_URL.removePrefix("https://"),
                style = ink(14f, FontWeight.SemiBold).copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline),
                modifier = Modifier.press {
                    runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(SOURCE_URL))) }
                }.padding(vertical = 13.dp),
            )
        }
    }
}

/** How much the engine could make again if it were deleted (see [clearCaches]). */
private fun cacheSize(context: android.content.Context): Long {
    fun sizeOf(f: java.io.File): Long = if (f.isDirectory) f.listFiles().orEmpty().sumOf { sizeOf(it) } else f.length()
    val app = context.cacheDir.listFiles().orEmpty().filter { it.name != "exports" }.sumOf { sizeOf(it) }
    val projects = java.io.File(context.filesDir, "projects").listFiles().orEmpty().sumOf { p ->
        java.io.File(p, "cache").listFiles().orEmpty().filterNot(::kept).sumOf(::sizeOf)
    }
    return app + projects
}

/** A file in a project's cache that a clip shows instead of its media (a reversed, enhanced or steadied copy): never cleared. */
private fun kept(f: java.io.File): Boolean = listOf("reverse-", "enhance-", "stabilize-").any { f.name.startsWith(it) } && !f.name.contains(".part.")

/** Deletes what the engine can make again: the app's cache and each project's cache folder. */
private fun clearCaches(context: android.content.Context): Long {
    fun sizeOf(f: java.io.File): Long = if (f.isDirectory) f.listFiles().orEmpty().sumOf { sizeOf(it) } else f.length()
    var freed = 0L
    context.cacheDir.listFiles().orEmpty().filter { it.name != "exports" }.forEach { freed += sizeOf(it); it.deleteRecursively() }
    java.io.File(context.filesDir, "projects").listFiles().orEmpty().forEach { p ->
        java.io.File(p, "cache").listFiles().orEmpty().filterNot(::kept).forEach { freed += sizeOf(it); it.deleteRecursively() }
    }
    return freed
}

/** The licences the app ships with, one after another. */
@Composable
private fun LicencesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val files = listOf(
        "NOTICE.md" to "CapCraft",
        "LICENSE.txt" to "GNU Affero General Public License",
        "THIRD_PARTY_NOTICES.md" to stringResource(R.string.settings_licence_notices),
        "LICENSE-lucide.txt" to stringResource(R.string.settings_licence_lucide),
        "LICENSE-material-symbols.txt" to "Material Symbols",
        "LICENSE-figtree.txt" to "Figtree",
    )
    var open by remember { mutableStateOf<String?>(null) }
    Page(files.firstOrNull { it.first == open }?.second ?: stringResource(R.string.settings_licences), onBack = { if (open != null) open = null else onBack() }) {
        val file = open
        if (file == null) {
            files.forEach { (name, title) ->
                SettingRow(title, null) { open = name }
            }
        } else {
            val text = remember(file) {
                runCatching { context.assets.open("licences/$file").bufferedReader().readText() }.getOrDefault("")
            }
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(
                    text,
                    style = ink(12f).copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                )
            }
        }
    }
}

// ── Sheets and dialogs ──

/** The dimmed page behind a sheet or a question, coming in as [shown] runs from 0 to 1; a tap on it closes them. */
@Composable
private fun Scrim(onDismiss: () -> Unit, alignment: Alignment, content: @Composable (shown: () -> Float) -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onDismiss)
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, Motion.move()) }
    Box(
        Modifier.fillMaxSize()
            .drawBehind { drawRect(Color.Black, alpha = 0.55f * shown.value.coerceIn(0f, 1f)) }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = alignment,
    ) { content { shown.value } }
}

/** A sheet from the foot of the page, closed by its handle, a tap outside or Back. */
@Composable
private fun HomeSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Scrim(onDismiss, Alignment.BottomCenter) { shown ->
        val pull = rememberSheetPull(onDismiss)
        Column(
            Modifier.fillMaxWidth()
                .graphicsLayer { translationY = pull.offset.value + (1f - shown()).coerceAtLeast(0f) * size.height }
                .clip(Corner.Sheet).background(Home.Sheet)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .navigationBarsPadding().imePadding().padding(bottom = Space.m),
        ) {
            SheetHandle(pull)
            Spacer(Modifier.height(Space.s))
            content()
        }
    }
}

/** How long ago a project was changed, briefly. */
private fun ago(ms: Long): String {
    val minutes = (System.currentTimeMillis() - ms) / 60_000
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "${minutes}m ago"
        minutes < 60 * 24 -> "${minutes / 60}h ago"
        minutes < 60 * 24 * 30 -> "${minutes / (60 * 24)}d ago"
        else -> stamp(ms).substringBefore(' ')
    }
}

/** The project a menu is for: its cover, its name and a line about it. */
@Composable
private fun SheetSubject(p: ProjectSummary, line: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = Space.s), verticalAlignment = Alignment.CenterVertically) {
        Cover(p, Modifier.size(56.dp).clip(Corner.Chip))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(projectName(p), style = ink(16f, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(line, style = ink(13f, color = Home.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    Box(Modifier.fillMaxWidth().padding(vertical = Space.xs).height(1.dp).background(Home.Hairline))
}

/** A trashed project's menu: put it back, or delete it for good. */
@Composable
private fun TrashSheet(p: ProjectSummary, onDismiss: () -> Unit, onRestore: () -> Unit, onDelete: () -> Unit) {
    HomeSheet(onDismiss) {
        SheetSubject(p, size(p.sizeBytes))
        SheetRow(LucideIcons.RotateCcw, "Restore", onClick = onRestore)
        SheetRow(LucideIcons.Trash2, "Delete for good", danger = true, onClick = onDelete)
    }
}

/** A project's menu: its cover and name at the top, then one row an action. */
@Composable
private fun ProjectSheet(p: ProjectSummary, onDismiss: () -> Unit, onRename: () -> Unit, onDuplicate: () -> Unit, onDelete: () -> Unit) {
    HomeSheet(onDismiss) {
        SheetSubject(p, "${edited(p)} · ${size(p.sizeBytes)}")
        SheetRow(LucideIcons.Pencil, "Rename", onClick = onRename)
        SheetRow(LucideIcons.Copy, "Duplicate", onClick = onDuplicate)
        SheetRow(LucideIcons.Trash2, "Delete", danger = true, onClick = onDelete)
    }
}

@Composable
private fun SheetRow(icon: ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) {
    val tint = if (danger) Palette.Danger else Home.Ink
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).press(onClick = onClick).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(icon, tint, size = 22.dp)
        Spacer(Modifier.width(Space.l))
        Text(tr(label), style = ink(16f, color = tint))
    }
}

/** Renaming, in a sheet over the keyboard: the name to change and a Confirm button. */
@Composable
private fun RenameSheet(current: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var text by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(current, androidx.compose.ui.text.TextRange(current.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    HomeSheet(onDismiss) {
        Text(stringResource(R.string.ui_rename), style = ink(18f, FontWeight.Bold), modifier = Modifier.padding(horizontal = 20.dp, vertical = Space.xs))
        Spacer(Modifier.height(Space.s))
        Row(
            Modifier.padding(horizontal = 20.dp).fillMaxWidth().heightIn(min = 50.dp).clip(Corner.Card).background(Home.Field).padding(start = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = text,
                onValueChange = { text = it.copy(text = it.text.take(50)) },
                singleLine = true,
                textStyle = ink(16f),
                cursorBrush = SolidColor(Palette.Accent),
                modifier = Modifier.weight(1f).focusRequester(focus),
            )
            if (text.text.isNotEmpty()) {
                Box(Modifier.size(44.dp).press { text = androidx.compose.ui.text.input.TextFieldValue("") }, contentAlignment = Alignment.Center) {
                    Glyph(LucideIcons.CircleX, Home.Muted, size = 20.dp, description = stringResource(R.string.settings_clear))
                }
            }
        }
        Spacer(Modifier.height(Space.l))
        val ok = text.text.isNotBlank()
        Box(
            Modifier.padding(horizontal = 20.dp).fillMaxWidth().heightIn(min = 50.dp).press(enabled = ok) { onDone(text.text.trim()) }
                .clip(Corner.Card).background(if (ok) Palette.Accent else Home.Field),
            contentAlignment = Alignment.Center,
        ) { Text(stringResource(R.string.ui_confirm), style = ink(16f, FontWeight.SemiBold, if (ok) Palette.OnAccent else Home.Muted)) }
        Spacer(Modifier.height(Space.xs))
    }
}

/** A question in a card: Cancel, or the action. */
@Composable
private fun HomeConfirm(text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    Scrim(onDismiss, Alignment.Center) { shown ->
        Column(
            Modifier.padding(horizontal = 32.dp).widthIn(max = 360.dp).fillMaxWidth()
                .graphicsLayer {
                    alpha = shown().coerceIn(0f, 1f)
                    scaleX = 0.94f + 0.06f * shown()
                    scaleY = scaleX
                }
                .clip(RoundedCornerShape(20.dp)).background(Home.Sheet)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(tr(text), style = ink(16f, FontWeight.Medium).copy(textAlign = TextAlign.Center))
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.weight(1f).heightIn(min = 46.dp).press(onClick = onDismiss).clip(Corner.Card).background(Home.Field),
                    contentAlignment = Alignment.Center,
                ) { Text(stringResource(R.string.ui_cancel), style = ink(15f, FontWeight.Medium), maxLines = 1) }
                Box(
                    Modifier.weight(1f).heightIn(min = 46.dp).press(onClick = onConfirm).clip(Corner.Card).background(Palette.Accent),
                    contentAlignment = Alignment.Center,
                ) { Text(tr(confirm), style = ink(15f, FontWeight.SemiBold, Palette.OnAccent), maxLines = 1) }
            }
        }
    }
}
