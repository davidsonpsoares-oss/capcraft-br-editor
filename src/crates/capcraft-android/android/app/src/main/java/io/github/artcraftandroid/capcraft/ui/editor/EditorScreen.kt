package io.github.artcraftandroid.capcraft.ui.editor

import io.github.artcraftandroid.capcraft.ui.tr
import androidx.compose.ui.res.stringResource
import io.github.artcraftandroid.capcraft.R
import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.drawText
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.LocalContext
import io.github.artcraftandroid.capcraft.ui.builtinLabel
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.artcraftandroid.capcraft.core.Motion
import io.github.artcraftandroid.capcraft.core.playbackTimingEnabled
import io.github.artcraftandroid.capcraft.core.positionUs
import io.github.artcraftandroid.capcraft.engine.Media
import io.github.artcraftandroid.capcraft.engine.Threads
import io.github.artcraftandroid.capcraft.engine.clock
import io.github.artcraftandroid.capcraft.engine.intoBitmap
import io.github.artcraftandroid.capcraft.engine.Perf
import io.github.artcraftandroid.capcraft.ui.Corner
import io.github.artcraftandroid.capcraft.ui.Glyph
import io.github.artcraftandroid.capcraft.ui.LucideIcons
import io.github.artcraftandroid.capcraft.ui.MaterialIcons
import io.github.artcraftandroid.capcraft.ui.Palette
import io.github.artcraftandroid.capcraft.ui.Surface
import io.github.artcraftandroid.capcraft.ui.Type
import io.github.artcraftandroid.capcraft.ui.press
import io.github.artcraftandroid.capcraft.ui.common.Toast
import io.github.artcraftandroid.capcraft.ui.editor.panels.PanelHost
import io.github.artcraftandroid.capcraft.ui.export.ExportScreen
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun EditorScreen(path: String, incoming: List<Uri>, then: String? = null, close: () -> Unit) {
    val app = LocalContext.current.applicationContext as Application
    val vm: EditorViewModel = viewModel(key = path, factory = EditorViewModel.Factory(app, path))
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.open(incoming, then) }
    // the picker marks what this project holds already
    androidx.compose.runtime.DisposableEffect(path) {
        io.github.artcraftandroid.capcraft.ui.common.MediaPick.project = path
        onDispose { io.github.artcraftandroid.capcraft.ui.common.MediaPick.project = null }
    }
    // a project gets its cover as soon as it has a picture, in case the app is not left cleanly
    val hasMedia = (vm.timeline?.durationUs ?: 0L) > 0L
    LaunchedEffect(hasMedia) {
        if (hasMedia && !java.io.File(vm.path, "cover.jpg").exists()) saveCover(vm)
    }

    // Saved, cover and all, whenever the app goes to the background: it may not come back.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                vm.stop()
                scope.launch {
                    saveCover(vm)
                    vm.saveNow()
                }
            }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }

    fun leave() {
        scope.launch {
            vm.stop()
            saveCover(vm)
            vm.close()
            close()
        }
    }

    fun export() {
        vm.stop()
        if ((vm.timeline?.durationUs ?: 0L) <= 0L) vm.message = "Add media first" else exporting = true
    }

    BackHandler {
        when {
            exporting -> exporting = false
            vm.editingCover -> vm.editingCover = false
            vm.fullscreen -> vm.fullscreen = false
            vm.panel != null -> vm.panel = null
            vm.selected != null -> vm.select(null)
            vm.dock.size > 1 -> vm.dock = vm.dock.dropLast(1)
            else -> leave()
        }
    }

    // The player's clock, once a frame, while playing.
    LaunchedEffect(vm.playing) {
        if (!vm.playing) return@LaunchedEffect
        withContext(AndroidUiDispatcher.Main) {
            while (isActive && vm.playing) {
                androidx.compose.runtime.withFrameNanos { }
                vm.tick()
            }
        }
    }

    // how far above the screen's foot the preview ends: a notice shows just above it, as the reference's do
    var belowPreview by remember { mutableStateOf(0f) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    Box(Modifier.fillMaxSize().background(Palette.EditorTop)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            TopBar(vm = vm, onClose = ::leave, onExport = ::export)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                // the preview and the timeline share what the bars leave, about 60:40
                val free = maxHeight - EditorMetrics.PlayBarHeight
                val timelineHeight = maxOf(EditorMetrics.TimelineHeight, free * 0.4f)
                vm.timelineHeight = timelineHeight
                vm.areaHeight = maxHeight
                Column(Modifier.fillMaxSize()) {
                    Box(
                        Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { at ->
                            val root = at.findRootCoordinates().size.height
                            belowPreview = root - at.boundsInRoot().bottom
                        },
                    ) {
                        // under the full-screen player it is hidden, and would make every frame a second time
                        if (!vm.fullscreen) Preview(vm, Modifier.fillMaxSize())
                    }
                    PlayBar(vm)
                    Box(Modifier.fillMaxWidth().height(timelineHeight)) {
                        Timeline(vm, Modifier.fillMaxSize())
                        // over the timeline's foot rather than under it: choosing a clip moves nothing else
                        ToolTabs(vm, Modifier.align(Alignment.BottomCenter))
                    }
                }
            }
            Box(Modifier.fillMaxWidth().background(Palette.Timeline).navigationBarsPadding()) { Dock(vm) }
        }
        PanelHost(vm)
        if (vm.recording && vm.prompter.isNotBlank()) Teleprompter(vm.prompter)
        if (vm.toolSearch) ToolSearch(vm) { vm.toolSearch = false }
        if (vm.fullscreen) FullscreenPreview(vm)
        if (vm.exportSheet) ExportSheet(vm, onExport = ::export)
        if (vm.editingCover) CoverEditor(vm, onClose = { vm.editingCover = false })
        if (vm.busy == null && !exporting && !vm.exportSheet) {
            PreparationDialog(vm.copyPreparation, vm::skipPreparation, vm::retryPreparation)
        }
        vm.busy?.let { Busy(tr(it)) }
        if (exporting) {
            ExportScreen(vm, onClose = { exporting = false }, onHome = { exporting = false; leave() })
        }
        Toast(vm.message, bottom = with(density) { belowPreview.toDp() } + 28.dp) {
            vm.message = null
        }
    }
}

/** Sizes shared by the editor's parts. */
object EditorMetrics {
    val TopBarHeight = 50.dp
    val PlayBarHeight = 40.dp
    val TimelineHeight = 236.dp
    val DockHeight = 70.dp
    /** The tabs of a chosen clip's tools, over the foot of the timeline. */
    val TabsHeight = 44.dp
}

@Composable
private fun TopBar(vm: EditorViewModel, onClose: () -> Unit, onExport: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(EditorMetrics.TopBarHeight).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.padding(start = 6.dp).size(44.dp, 50.dp).press(onClick = onClose), contentAlignment = Alignment.Center) {
            Glyph(LucideIcons.X, Palette.DockText, size = 26.dp, description = stringResource(R.string.close))
        }
        // finding a tool by its name, beside the close button as the reference has it
        Box(Modifier.size(44.dp, 50.dp).press { vm.stop(); vm.toolSearch = true }, contentAlignment = Alignment.Center) {
            Glyph(LucideIcons.Search, Palette.DockText, size = 24.dp, description = "Find a tool")
        }
        Spacer(Modifier.weight(1f))
        val t = vm.timeline
        val short = t?.let { min(it.width.toInt(), it.height.toInt()) } ?: 1080
        Row(
            Modifier
                .height(34.dp)
                .press { vm.panel = null; vm.exportSheet = true }
                .clip(Corner.Pill)
                .background(Surface.Card)
                .padding(start = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (vm.exportGif) "GIF" else resolutionLabel(vm.exportResolution ?: short),
                style = Type.BodyStrong.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
            )
            Glyph(MaterialIcons.ArrowDropDown, Palette.Text, size = 20.dp)
        }
        Spacer(Modifier.width(9.dp))
        Box(
            Modifier
                .height(34.dp)
                .widthIn(min = 72.dp)
                .press(onClick = onExport)
                .clip(Corner.Pill)
                .background(Palette.Accent),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.ui_export), maxLines = 1, modifier = Modifier.padding(horizontal = 16.dp), style = Type.BodyStrong.copy(color = Palette.OnAccent, fontSize = 15.sp))
        }
        Spacer(Modifier.width(16.dp))
    }
}

/** "1080P" for a 1080-pixel short side, "2K"/"4K" above. */
fun resolutionLabel(short: Int): String = when {
    short >= 2160 -> "4K"
    short >= 1440 -> "2K"
    else -> "${short}P"
}

/**
 * The composited frame at the playhead. While paused, every playhead or edit change asks for a new
 * frame (the newest wins); while playing, each frame of the timeline is drawn once, when the display reaches it.
 */
@Composable
fun Preview(vm: EditorViewModel, modifier: Modifier) {
    BoxWithConstraints(modifier.background(Palette.EditorTop), contentAlignment = Alignment.Center) {
        val t = vm.timeline
        if (t == null) {
            CircularProgressIndicator(color = Palette.Accent, modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
            return@BoxWithConstraints
        }
        val density = LocalDensity.current
        val boxW = with(density) { maxWidth.toPx() }
        val boxH = with(density) { maxHeight.toPx() }
        val aspect = t.width.toFloat() / t.height.toFloat().coerceAtLeast(1f)
        val (shownW, shownH) = if (boxW / boxH > aspect) (boxH * aspect) to boxH else boxW to (boxW / aspect)
        // the frame the engine draws: the shown size, at most 1080 on its short side
        val cap = min(1f, 1080f / min(shownW, shownH).coerceAtLeast(1f))
        // while playing, a phone that cannot keep up draws smaller: after two slow windows in a row the frame's long
        // side steps down to 720, then 540; paused, and at the start of every play, it is the full size again
        var playStep by remember { mutableIntStateOf(0) }
        val naturalLong = (max(shownW, shownH) * cap).roundToInt().coerceAtLeast(1)
        val scale = remember(naturalLong) { PreviewScale(naturalLong) }
        LaunchedEffect(vm.playing) { if (!vm.playing) { playStep = 0; scale.reset() } }
        val playCap = if (vm.playing) {
            min(1f, scale.side(playStep) / naturalLong.toFloat())
        } else {
            1f
        }
        val frameW = ((shownW * cap * playCap).roundToInt() / 2 * 2).coerceAtLeast(2)
        val frameH = ((shownH * cap * playCap).roundToInt() / 2 * 2).coerceAtLeast(2)
        val image = rememberFrames(vm, frameW, frameH, playStep, scale) { playStep = it }
        Box(
            Modifier
                .size(with(density) { shownW.toDp() }, with(density) { shownH.toDp() })
                .background(Color.Black),
        ) {
            image?.let { Image(it, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize()) }
            // while drawing, the finger draws on the frame instead of moving what is on it
            // the eyedropper's tap goes to the picture, not into a stroke
            if (vm.panel == Panel.Draw && vm.pickColor == null) {
                io.github.artcraftandroid.capcraft.ui.editor.panels.DrawSurface(Modifier.fillMaxSize())
            } else if (vm.panel == Panel.Tracking || vm.panel == Panel.CameraTracking) {
                io.github.artcraftandroid.capcraft.ui.editor.panels.TrackSurface(Modifier.fillMaxSize())
            } else if (vm.panel == Panel.Chroma && io.github.artcraftandroid.capcraft.ui.editor.panels.ChromaPick.at != null) {
                io.github.artcraftandroid.capcraft.ui.editor.panels.ChromaSurface(vm, Modifier.fillMaxSize())
            } else if (vm.panel == Panel.Mask) {
                io.github.artcraftandroid.capcraft.ui.editor.panels.MaskSurface(vm, Modifier.fillMaxSize())
            } else if (vm.panel == Panel.CustomCutout) {
                io.github.artcraftandroid.capcraft.ui.editor.panels.CutoutSurface(vm, Modifier.fillMaxSize())
            } else if (!vm.fullscreen) {
                PreviewOverlay(vm, Modifier.fillMaxSize())
            }
        }
        if (t.rows.all { it.clips.isEmpty() }) {
            Text(stringResource(R.string.ui_add_media_to_start_editing), style = Type.Small)
        }
    }
}

/** How long the playhead rests after a scrub before the monitor shows the exact frame, milliseconds. */
private const val SCRUB_REST_MS = 150L

/**
 * The playing preview's resolution steps, decided by each two-second window's losses: more than a
 * quarter of the requested frames lost steps down one level, and five windows at a tenth or less
 * step back up. The source size is the ceiling (never upscaled) and 360 on the long side the floor.
 */
class PreviewScale(private val source: Int) {
    private val sides: List<Int> = buildList {
        add(source)
        for (side in listOf(720, 540, 360)) if (side < source) add(side)
    }
    private var step = 0
    private var steady = 0

    /** The levels from the source size down to the floor: at most four. */
    val levels: Int get() = sides.size

    /** The current level, 0 at the source. */
    val level: Int get() = step

    /** The long side at [at], clamped to the levels this source has. */
    fun side(at: Int): Int = sides[at.coerceIn(0, sides.lastIndex)]

    /** A play starts again at the source size. */
    fun reset() {
        step = 0
        steady = 0
    }

    /**
     * One two-second window: [lost] of [total] requested frames, where a window with no
     * presentation but overdue requests is all lost. Returns the new level when it changed.
     */
    fun window(lost: Long, total: Long): Int? {
        if (total <= 0) return null
        val before = step
        when {
            lost * 4 > total -> { // more than a quarter
                if (step < sides.lastIndex) step++
                steady = 0
            }
            lost * 10 <= total -> { // a tenth or less
                steady++
                if (steady >= 5) {
                    steady = 0
                    if (step > 0) step--
                }
            }
            else -> steady = 0
        }
        return if (step != before) step else null
    }
}

/**
 * What to do with a frame that was just made, by how early it is: [earlyUs] is the gap between the
 * frame's nominal start on the timeline and the clock now, in µs - negative is late. It also keeps
 * the render cost's moving average, the newest sample weighed at 0.2, for aiming the next request.
 */
class PreviewDeadline(initialFrameUs: Long = 33_333L) {
    /** What the loop does with the made frame. */
    enum class Decision { Show, Drop, Jump, Wait }

    private val frameUs = initialFrameUs
    private var costUs = initialFrameUs.toDouble()

    /**
     * [earlyUs] decides: far late jumps to now, late drops, more than a frame early waits for its
     * vsync, and the frame's own window shows. A [stale] frame - another session, a revision or a
     * stop - drops whatever the time says: an old revision is never published.
     */
    fun decide(earlyUs: Long, stale: Boolean = false): Decision = when {
        stale -> Decision.Drop
        earlyUs < -500_000 -> Decision.Jump
        earlyUs < -30_000 -> Decision.Drop
        earlyUs > frameUs -> Decision.Wait
        else -> Decision.Show
    }

    /** One made frame's cost, in µs: the newest sample weighs 0.2. */
    fun observed(costMicros: Long) {
        costUs = 0.2 * costMicros + 0.8 * costUs
    }

    /** Where to ask next after a discard or a failure: now plus the cost seen, never behind it. */
    fun nextTargetUs(nowUs: Long): Long = nowUs + costUs.toLong()

    /** The average render cost, in µs. */
    fun costMicros(): Long = costUs.toLong()
}

/** Counts the frames a drag of the playhead gets and how long each took, logged when it rests, as playback logs its rate. */
private class ScrubMeter {
    private var frames = 0
    private var busy = 0L
    private var first = 0L
    private var last = 0L
    fun add(started: Long) {
        val now = System.nanoTime()
        if (frames == 0) first = started
        frames++
        busy += now - started
        last = now
    }
    fun rest(width: Int, height: Int) {
        if (frames == 0) return
        val span = (last - first).coerceAtLeast(1L)
        android.util.Log.d("CapCraft", "scrub %d frames, %.1f fps, %.1f ms a frame at %dx%d".format(frames, frames * 1e9 / span, busy / 1e6 / frames, width, height))
        frames = 0
        busy = 0L
    }
}

/**
 * The bitmaps the engine draws into in turn: three by default - the one on screen, the one made ahead of it while
 * playing, and one more, so the one on screen is never written mid-frame. A playback lane takes four: a frame it made
 * for an instant the playhead jumped past can still be finishing beside the one made ahead.
 */
private class FrameBuffers(count: Int = 3) {
    private val bitmaps = arrayOfNulls<Bitmap>(count)
    private var next = 0
    fun take(): Bitmap? = bitmaps[next]
    fun put(b: Bitmap) {
        bitmaps[next] = b
        next = (next + 1) % bitmaps.size
    }
}

/**
 * A lane's buffers by ownership: a slot is free, being written, ready or on screen. A slot on
 * screen or still being written is never handed out again, so the bitmap being drawn is never the
 * one a lane writes. Generic so the JVM test drives it without Android's Bitmap.
 */
class PreviewBuffers<T>(count: Int) {
    private val items = MutableList<T?>(count) { null }
    private val state = IntArray(count)
    private var next = 0

    /** A free slot, marked writing, or null when every slot is busy. */
    @Synchronized
    fun take(): Int? {
        for (step in state.indices) {
            val at = (next + step) % state.size
            if (state[at] == FREE) {
                state[at] = WRITING
                next = (at + 1) % state.size
                return at
            }
        }
        return null
    }

    /** The bitmap at [at], to write over, or null for a fresh one. */
    @Synchronized
    fun item(at: Int): T? = items[at]

    /** The write at [at] finished with [item]; a cancelled write passes null and frees the slot. */
    @Synchronized
    fun put(at: Int, item: T?) {
        items[at] = item
        state[at] = if (item == null) FREE else READY
    }

    /** [at] went on screen: kept out of the ring until replaced. */
    @Synchronized
    fun shown(at: Int) {
        state[at] = SHOWN
    }

    /** The screen replaced [at]: free again for a lane. */
    @Synchronized
    fun release(at: Int) {
        items[at] = null
        state[at] = FREE
    }

    /** Slots a lane or the screen still owns. */
    @Synchronized
    fun busy(): Int = state.count { it != FREE }

    private companion object {
        const val FREE = 0
        const val WRITING = 1
        const val READY = 2
        const val SHOWN = 3
    }
}

/** One of playback's two frame makers: a thread of its own and the bitmaps only that thread writes. */
private class Lane(val thread: CoroutineDispatcher, val buffers: PreviewBuffers<Bitmap>)

/** A made frame: which lane and slot own it, and the bitmap itself. */
private class Made(val lane: Int, val at: Int, val bitmap: Bitmap)

/** Frees the slot of a cancelled frame that had already finished its copy. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private fun Deferred<Made?>.releaseIfDone(lanes: Array<Lane>) {
    if (isCompleted) {
        runCatching { getCompleted() }.getOrNull()?.let { lanes[it.lane].buffers.release(it.at) }
    }
}

@Composable
private fun rememberFrames(vm: EditorViewModel, width: Int, height: Int, step: Int, scale: PreviewScale, onStep: (Int) -> Unit): ImageBitmap? {
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    val buffers = remember { FrameBuffers() }
    // Two lanes for playback, each one thread with bitmaps of its own: the frame after the one on screen and the one
    // after that are made at the same time, one in each, so one's wait on the GPU is the other's read back and copy.
    // Kept across plays: a frame a lane still finishes from the last play is written on that lane's own thread.
    val lanes = remember { Array(2) { Lane(Dispatchers.Default.limitedParallelism(1), PreviewBuffers(4)) } }
    val meter = remember { ScrubMeter() }
    val session = vm.session
    val revision = vm.timeline?.revision
    LaunchedEffect(session, revision, width, height, vm.playing) {
        val s = session ?: return@LaunchedEffect
        if (vm.playing) {
            // which frame of the timeline an instant falls in, and the instant a frame is made for: a quarter of the way
            // in, as the engine takes the frame nearest the time it is asked for, and the middle was a tie that
            // rounding settled both ways, so one frame in three came back as the one before it
            val num = (vm.timeline?.fpsNum ?: 30L).coerceAtLeast(1L)
            val den = (vm.timeline?.fpsDen ?: 1L).coerceAtLeast(1L)
            fun frameAt(us: Long) = us * num / (den * 1_000_000L)
            fun timeOf(frame: Long) = (4 * frame + 1) * den * 1_000_000L / (4 * num)
            // The start of the frame's own slot: the nominal PTS the picture is presented for.
            fun nominalPts(frame: Long) = (frame * den * 1_000_000.0 / num).toLong()
            // The probe is opt-in through the Rust flag T03 reads; off, nothing below records or logs.
            val timing = if (playbackTimingEnabled()) PlaybackTiming() else null
            timing?.start(revision?.toLong() ?: 0L, step, "indisponivel", System.nanoTime() / 1_000)
            fun make(frame: Long): Deferred<Made?> {
                // The frame and the pixel copy into the bitmap are both made off
                // the main thread: the copy is up to ~8 MB a frame, and the main
                // thread has only to show the finished bitmap. A lane's buffers
                // are only touched on its own single thread, so the take and the
                // put keep their order, and four buffers keep the bitmap on
                // screen from ever being the one written.
                val laneAt = (frame % 2).toInt()
                val lane = lanes[laneAt]
                val owned = java.util.concurrent.atomic.AtomicInteger(-1)
                val task = async(lane.thread) {
                    val began = System.nanoTime()
                    val at = lane.buffers.take() ?: return@async null
                    owned.set(at)
                    var ready = false
                    try {
                        val pic = runCatching { s.frame(timeOf(frame), width.toUInt(), height.toUInt(), Motion.PLAYING) }.getOrNull()
                            ?: return@async null
                        val b = pic.intoBitmap(lane.buffers.item(at)) ?: return@async null
                        if (!coroutineContext.isActive) return@async null
                        lane.buffers.put(at, b)
                        // Off the main thread: the request's identity and how long making it took.
                        timing?.made(frame, System.nanoTime() - began)
                        ready = true
                        Made(laneAt, at, b)
                    } finally {
                        // A cancelled write gives its slot back; a finished one keeps it until shown and replaced.
                        if (!ready) owned.getAndSet(-1).takeIf { it >= 0 }?.let { lane.buffers.release(it) }
                    }
                }
                task.invokeOnCompletion { cause ->
                    if (cause != null) owned.getAndSet(-1).takeIf { it >= 0 }?.let { lane.buffers.release(it) }
                }
                return task
            }
            var shown = -1L
            val ahead = HashMap<Long, Deferred<Made?>>()
            val deadline = PreviewDeadline(den * 1_000_000L / num)
            // The buffer on screen: never handed back to a lane until a new frame replaces it.
            var heldLane = -1
            var heldAt = -1
            var frames = 0
            var asked = 0L
            var skipped = 0L
            var since = System.nanoTime()
            withContext(AndroidUiDispatcher.Main) {
                val observer = launch {
                    while (isActive && vm.playing) {
                        kotlinx.coroutines.delay(2_000L)
                        val now = System.nanoTime()
                        val attempts = maxOf(asked, frames.toLong(), 1L)
                        val lost = (attempts - frames).coerceAtLeast(0L)
                        scale.window(lost, attempts)?.let(onStep)
                        timing?.window(now / 1_000)?.let { android.util.Log.d("CapCraft", it.line()) }
                        android.util.Log.d("CapCraft", "preview frames=$frames lost=$lost skipped=$skipped intervalNs=${now - since}")
                        frames = 0
                        asked = 0L
                        skipped = 0L
                        since = now
                    }
                }
                try {
                    while (isActive && vm.playing) {
                        // each frame of the timeline is made once, while the one before it is on screen, and shown on the
                        // display frame the playhead reaches it; one the engine was too slow for is skipped, not caught up
                        // on, so the picture keeps time with the sound
                        androidx.compose.runtime.withFrameNanos { }
                        val nowUs = positionUs()
                        val last = ((vm.timeline?.durationUs ?: 0L) - 1).coerceAtLeast(0L)
                        val target = deadline.nextTargetUs(nowUs).coerceIn(0L, minOf(last, nowUs + 650_000L))
                        val frame = ahead.keys.filter { it >= frameAt(nowUs) && it > shown }.minOrNull()
                            ?: frameAt(target).coerceAtLeast(frameAt(nowUs))
                        if (frame < shown) continue
                        if (frame == shown) continue
                        val skippedNow = if (shown >= 0 && frame > shown + 1) frame - shown - 1 else 0L
                        if (shown >= 0 && frame > shown + 1) skipped += frame - shown - 1
                        if (timing != null && shown >= 0 && frame < shown) timing.seek()
                        val beganMake = System.nanoTime()
                        val pending = ahead.remove(frame)
                        if (pending == null) asked++
                        val job = pending ?: make(frame)
                        val awaitStarted = System.nanoTime()
                        val made = try {
                            job.await()
                        } catch (failure: Throwable) {
                            job.cancel()
                            job.releaseIfDone(lanes)
                            throw failure
                        }
                        Perf.sample("kotlin-await", System.nanoTime() - awaitStarted) { "frame=$frame" }
                        deadline.observed((System.nanoTime() - beganMake) / 1_000)
                        // The world may have moved while the frame was made: another session, a revision or a stop
                        // makes the answer stale whatever its instant says.
                        val stale = session != vm.session || revision != vm.timeline?.revision || !vm.playing
                        // The frame's nominal start, not the quarter-offset instant its pixels were asked for.
                        var earlyUs = frame * den * 1_000_000L / num - positionUs()
                        if (made == null) {
                            // One failed frame is not the end of playback: aim forward and ask again on the next vsync.
                            if (timing != null) {
                                android.util.Log.d("CapCraft", "preview frame $frame failed; next at ${deadline.nextTargetUs(positionUs())} us")
                            }
                            continue
                        }
                        try {
                            while (deadline.decide(earlyUs, stale) == PreviewDeadline.Decision.Wait &&
                                vm.playing && session == vm.session && revision == vm.timeline?.revision) {
                                androidx.compose.runtime.withFrameNanos { }
                                earlyUs = nominalPts(frame) - positionUs()
                            }
                        } catch (failure: Throwable) {
                            lanes[made.lane].buffers.release(made.at)
                            throw failure
                        }
                        when (deadline.decide(earlyUs, stale || !vm.playing || session != vm.session || revision != vm.timeline?.revision)) {
                            PreviewDeadline.Decision.Jump -> {
                                lanes[made.lane].buffers.release(made.at)
                                ahead.values.forEach {
                                    it.cancel()
                                    it.releaseIfDone(lanes)
                                }
                                ahead.clear()
                                continue
                            }
                            // Dropped or too early: the next vsync revalidates and asks again.
                            PreviewDeadline.Decision.Drop, PreviewDeadline.Decision.Wait -> {
                                lanes[made.lane].buffers.release(made.at)
                                continue
                            }
                            PreviewDeadline.Decision.Show -> {}
                        }
                        val clockAfter = if (timing != null) positionUs() else 0L
                        // frames the playhead passed while this one was made are not shown, and those not started yet
                        // are not made: a lane then has at most one frame running and one waiting, and its four
                        // buffers keep the bitmap on screen out of reach
                        var droppedNow = 0L
                        ahead.entries.removeAll { (at, pending) ->
                            (at < frame).also {
                                if (it) {
                                    pending.cancel()
                                    pending.releaseIfDone(lanes)
                                    droppedNow++
                                }
                            }
                        }
                        image = made.bitmap.asImageBitmap()
                        // The new frame takes the screen; the one it replaced goes back to its lane.
                        lanes[made.lane].buffers.shown(made.at)
                        if (heldAt >= 0) lanes[heldLane].buffers.release(heldAt)
                        heldLane = made.lane
                        heldAt = made.at
                        shown = frame
                        frames++
                        if (timing != null) {
                            // the post-await decision, on the main thread, with the clock at the vsync it went on screen
                            timing.request(timeOf(frame), nominalPts(frame), ahead.size)
                            timing.shown(System.nanoTime() / 1_000, clockAfter, positionUs(), skippedNow, droppedNow)
                        }
                        for (next in frame + 1..minOf(frame + 2, frameAt(last))) {
                            if (next !in ahead && ahead.size < 2) {
                                asked++
                                ahead[next] = make(next)
                            }
                        }
                        timing?.queue(ahead.size)
                    }
                } finally {
                    observer.cancel()
                    // Nothing stays owned after the loop closes: pending frames are cancelled and
                    // the screen's buffer is released.
                    for (pending in ahead.values) {
                        pending.cancel()
                        pending.releaseIfDone(lanes)
                    }
                    ahead.clear()
                    if (heldAt >= 0) lanes[heldLane].buffers.release(heldAt)
                    timing?.let { probe ->
                        if (isActive) {
                            probe.finish()
                            probe.window(System.nanoTime() / 1_000, force = true)?.let { window -> android.util.Log.d("CapCraft", window.line()) }
                        }
                        probe.cancel()
                    }
                }
            }
        } else {
            suspend fun show(at: Long, motion: Motion) {
                val started = System.nanoTime()
                // The pixel copy runs beside the decode, off the main thread;
                // the main thread only takes the finished bitmap. The buffers
                // keep one owner - this coroutine: a cancelled predecessor
                // stops at the withContext suspension, before touching them.
                val b = withContext(Threads.preview) {
                    val pic = runCatching { s.frame(at, width.toUInt(), height.toUInt(), motion) }.getOrNull()
                        ?: return@withContext null
                    val into = pic.intoBitmap(buffers.take()) ?: return@withContext null
                    buffers.put(into)
                    into
                } ?: return
                if (motion == Motion.SCRUBBING) meter.add(started)
                vm.lastFrame = b
                image = b.asImageBitmap()
                // The first picture is on screen: the preroll may start the sound.
                if (vm.preparing) vm.pictureShown()
            }
            var rest: Job? = null
            // every frame made is shown, and the next is made for wherever the playhead is by then:
            // a drag moves it faster than frames are made, and waiting for it to hold still showed few
            // preparing is read too: a play start asks for the frame even before the sound does
            snapshotFlow { vm.playhead to vm.preparing }.conflate().collect { (playhead, _) ->
                rest?.cancel()
                // the last frame, not the black just past it, at the very end
                val end = vm.timeline?.durationUs ?: 0L
                val at = if (end > 0 && playhead >= end) (end - 34_000).coerceAtLeast(0) else playhead
                if (SystemClock.uptimeMillis() - vm.scrubbedAt < SCRUB_REST_MS) {
                    // under a finger, the light scrub copy; once the playhead rests, the exact frame
                    show(at, Motion.SCRUBBING)
                    rest = launch {
                        delay(SCRUB_REST_MS)
                        meter.rest(width, height)
                        show(at, Motion.STILL)
                    }
                } else {
                    show(at, Motion.STILL)
                }
            }
        }
    }
    return image
}

@Composable
private fun PlayBar(vm: EditorViewModel) {
    val t = vm.timeline
    Row(
        Modifier.fillMaxWidth().height(EditorMetrics.PlayBarHeight).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).press { vm.fullscreen = true }, contentAlignment = Alignment.Center) {
                Glyph(LucideIcons.Expand, Palette.DockText, size = 24.dp, description = "Full screen")
            }
        }
        Box(Modifier.size(44.dp).press { vm.togglePlay() }, contentAlignment = Alignment.Center) {
            Glyph(if (vm.playing) LucideIcons.Pause else LucideIcons.Play, Palette.Text, size = 28.dp, description = if (vm.playing) "Pause" else "Play")
        }
        Row(Modifier.weight(1f), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            val canUndo = t?.canUndo == true
            val canRedo = t?.canRedo == true
            val sel = vm.selectedClip
            if (sel == null) {
                // the linkage switch: what sits over a main clip follows it, or stays put
                Box(Modifier.size(36.dp).press { vm.toggleLinkage() }, contentAlignment = Alignment.Center) {
                    LinkageGlyph(vm.linkageOn)
                }
            }
            if (sel != null && sel.kind != "layer") {
                val onKey = sel.keysUs.any { kotlin.math.abs(sel.startUs + it - vm.playhead) <= 34_000 }
                val inside = vm.playhead >= sel.startUs && vm.playhead <= sel.startUs + sel.durationUs
                Box(
                    Modifier.size(36.dp).press(enabled = inside) { vm.stop(); vm.edit { toggleKeyframe(sel.id, vm.playhead) } },
                    contentAlignment = Alignment.Center,
                ) {
                    Glyph(
                        if (onKey) LucideIcons.DiamondMinus else LucideIcons.DiamondPlus,
                        if (!inside) Palette.Disabled else if (onKey) Palette.Accent else Palette.DockText,
                        size = 24.dp,
                        description = if (onKey) "Remove keyframe" else "Add keyframe",
                    )
                }
            }
            Box(Modifier.size(36.dp).press(enabled = canUndo) { vm.stop(); vm.step(back = true) }, contentAlignment = Alignment.Center) {
                Glyph(LucideIcons.Undo2, if (canUndo) Palette.DockText else Palette.Disabled, size = 23.dp, description = "Undo")
            }
            Box(Modifier.size(36.dp).press(enabled = canRedo) { vm.stop(); vm.step(back = false) }, contentAlignment = Alignment.Center) {
                Glyph(LucideIcons.Redo2, if (canRedo) Palette.DockText else Palette.Disabled, size = 23.dp, description = "Redo")
            }
        }
    }
}

/**
 * The linkage switch's mark: a frame with a second, open one over its corner - what sits over a
 * clip, held to it - and ON or OFF in that corner.
 */
@Composable
private fun LinkageGlyph(on: Boolean) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val label = if (on) "ON" else "OFF"
    androidx.compose.foundation.Canvas(Modifier.size(26.dp)) {
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx())
        val tint = Palette.DockText
        val r = androidx.compose.ui.geometry.CornerRadius(2.5.dp.toPx())
        drawRoundRect(tint, Offset(1.dp.toPx(), 1.dp.toPx()), androidx.compose.ui.geometry.Size(12.dp.toPx(), 13.dp.toPx()), r, style = stroke)
        // the second frame: its left edge a bracket, open where the first one shows through
        val x0 = 9.dp.toPx()
        val y0 = 7.dp.toPx()
        val x1 = 23.dp.toPx()
        val y1 = 22.dp.toPx()
        val w = 1.6.dp.toPx()
        // the front frame hides the back one where they overlap
        drawRect(Palette.EditorTop, Offset(x0 - w / 2, y0 - w / 2), androidx.compose.ui.geometry.Size(x1 - x0 + w, y1 - y0 + w))
        drawLine(tint, Offset(x0 + 3.dp.toPx(), y0), Offset(x1, y0), w)
        drawLine(tint, Offset(x1, y0), Offset(x1, y1 - 7.dp.toPx()), w)
        drawLine(tint, Offset(x0, y0 + 3.dp.toPx()), Offset(x0, y1), w)
        drawLine(tint, Offset(x0, y1), Offset(x0 + 3.dp.toPx(), y1), w)
        val text = measurer.measure(
            label,
            androidx.compose.ui.text.TextStyle(color = tint, fontSize = 7.5.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
        )
        drawText(text, topLeft = Offset(x1 - text.size.width + 1.dp.toPx(), y1 - text.size.height + 2.dp.toPx()))
    }
}

@Composable
private fun FullscreenPreview(vm: EditorViewModel) {
    Column(Modifier.fillMaxSize().background(Palette.Black).statusBarsPadding().navigationBarsPadding()) {
        Box(Modifier.weight(1f).fillMaxWidth()) { Preview(vm, Modifier.fillMaxSize()) }
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clickable { vm.togglePlay() }, contentAlignment = Alignment.Center) {
                Glyph(if (vm.playing) LucideIcons.Pause else LucideIcons.Play, Palette.Text, size = 26.dp)
            }
            Text(clock(vm.playhead), style = Type.Small.copy(color = Palette.Text))
            Box(Modifier.weight(1f).padding(horizontal = 12.dp)) { Scrubber(vm) }
            Text(clock(vm.timeline?.durationUs ?: 0), style = Type.Small)
            Box(Modifier.size(40.dp).clickable { vm.fullscreen = false }, contentAlignment = Alignment.Center) {
                Glyph(LucideIcons.Minimize, Palette.Text, size = 20.dp, description = "Exit full screen")
            }
        }
    }
}

/** The full-screen player's scrubber: a thin line, white as far as the playhead, and a ring there. */
@Composable
private fun Scrubber(vm: EditorViewModel) {
    val end = (vm.timeline?.durationUs ?: 0L).coerceAtLeast(1L)
    val fraction = (vm.playhead.toFloat() / end).coerceIn(0f, 1f)
    androidx.compose.foundation.Canvas(
        Modifier.fillMaxWidth().height(32.dp).pointerInput(end) {
            val r = 8.dp.toPx()
            fun at(x: Float) = ((x - r) / (size.width - 2 * r)).coerceIn(0f, 1f)
            awaitEachGesture {
                val down = awaitFirstDown()
                vm.scrub((at(down.position.x) * end).toLong())
                while (true) {
                    val e = awaitPointerEvent()
                    val c = e.changes.firstOrNull { it.id == down.id } ?: break
                    if (!c.pressed) break
                    vm.scrub((at(c.position.x) * end).toLong())
                    c.consume()
                }
            }
        },
    ) {
        val r = 8.dp.toPx()
        val cy = size.height / 2
        val x = r + (size.width - 2 * r) * fraction
        drawLine(Color(0xFF5A5A5A), Offset(r, cy), Offset(size.width - r, cy), 1.5.dp.toPx())
        drawLine(Color.White, Offset(r, cy), Offset(x, cy), 1.5.dp.toPx())
        drawCircle(Palette.Black, r - 1.dp.toPx(), Offset(x, cy))
        drawCircle(Color.White, r - 1.dp.toPx(), Offset(x, cy), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
    }
}

@Composable
private fun Busy(label: String) {
    Box(
        Modifier.fillMaxSize().background(Color(0x88000000)).clickable(enabled = true, onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.clip(RoundedCornerShape(12.dp)).background(Palette.Panel).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(color = Palette.Accent, modifier = Modifier.size(32.dp), strokeWidth = 2.5.dp)
            Spacer(Modifier.height(12.dp))
            Text(tr(label), style = Type.Body)
        }
    }
}

private val traceCoverColor by lazy {
    runCatching {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
            .invoke(null, "debug.capcraft.color_trace") == "1"
    }.getOrDefault(false)
}

private fun traceCover(vm: EditorViewModel, source: String) {
    if (traceCoverColor) {
        android.util.Log.i("CapCraftColor", "project=${vm.path.hashCode().toUInt().toString(16)} cover=$source")
    }
}
/** The project's cover: its first frame, small, saved beside the document for the home screen. */
private suspend fun saveCover(vm: EditorViewModel) {
    // a cover a person chose - a frame or a picture from the album - is kept as it
    // is; only the automatic one, the first frame, is remade as the project changes
    if (Media.coverChosen(vm.path)) {
        traceCover(vm, if (vm.coverAt < 0) "album-cached" else "chosen-frame-cached")
        return
    }
    val s = vm.session ?: return
    val t = vm.timeline ?: return
    if (t.durationUs <= 0) return
    withContext(Threads.preview) {
        runCatching {
            // the home screen shows covers up to half the screen wide
            val w = 480
            val h = (w * t.height.toFloat() / t.width.toFloat()).roundToInt() / 2 * 2
            val at = vm.coverAt.coerceIn(0, (t.durationUs - 1).coerceAtLeast(0))
            fun draw(time: Long) = s.frame(time, w.toUInt(), h.coerceAtLeast(2).toUInt(), Motion.STILL).intoBitmap(null)
            (if (at == 0L) Media.opening(t.durationUs, ::draw) else draw(at))?.let {
                val saved = Media.saveCover(vm.path, it)
                traceCover(vm, if (saved) "Motion.STILL-regenerated" else "Motion.STILL-write-failed")
            }
        }
    }
}

@Suppress("unused")
private fun Modifier.fullHeight() = this.fillMaxHeight()

/** The teleprompter: the script in a dark band over the top of the picture, rolling up slowly. */
@Composable
private fun Teleprompter(script: String) {
    val scroll = androidx.compose.foundation.rememberScrollState()
    LaunchedEffect(script) {
        // about four words a second, as people read aloud
        val words = script.split(Regex("\\s+")).size
        kotlinx.coroutines.delay(800)
        scroll.animateScrollTo(scroll.maxValue, androidx.compose.animation.core.tween(durationMillis = words * 250, easing = androidx.compose.animation.core.LinearEasing))
    }
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(top = EditorMetrics.TopBarHeight + 8.dp, start = 16.dp, end = 16.dp)) {
        Box(
            Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xCC000000))
                .verticalScroll(scroll, enabled = false).padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(script, style = Type.Title.copy(fontSize = 22.sp, lineHeight = 30.sp, color = Color.White))
        }
    }
}
