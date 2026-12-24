package io.github.artcraftandroid.capcraft.ui.export

import io.github.artcraftandroid.capcraft.ui.tr
import androidx.compose.ui.res.stringResource
import io.github.artcraftandroid.capcraft.R
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import io.github.artcraftandroid.capcraft.ui.editor.Thumbs
import android.net.Uri
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.artcraftandroid.capcraft.core.ExportListener
import io.github.artcraftandroid.capcraft.core.ExportSettings
import io.github.artcraftandroid.capcraft.core.GifSettings
import io.github.artcraftandroid.capcraft.core.Motion
import io.github.artcraftandroid.capcraft.core.cancelExport
import io.github.artcraftandroid.capcraft.core.checkExportSource
import io.github.artcraftandroid.capcraft.core.exportPath
import io.github.artcraftandroid.capcraft.core.exportSize
import io.github.artcraftandroid.capcraft.core.startExport
import io.github.artcraftandroid.capcraft.core.startGifExport
import io.github.artcraftandroid.capcraft.engine.EncoderCaps
import io.github.artcraftandroid.capcraft.engine.ExportService
import io.github.artcraftandroid.capcraft.engine.Threads
import io.github.artcraftandroid.capcraft.engine.intoBitmap
import io.github.artcraftandroid.capcraft.engine.userMessage
import io.github.artcraftandroid.capcraft.ui.Glyph
import io.github.artcraftandroid.capcraft.ui.LucideIcons
import io.github.artcraftandroid.capcraft.ui.Palette
import io.github.artcraftandroid.capcraft.ui.Type
import io.github.artcraftandroid.capcraft.ui.editor.EditorViewModel
import io.github.artcraftandroid.capcraft.ui.editor.exportKbps
import io.github.artcraftandroid.capcraft.ui.editor.exportResolutionOf
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.font.FontWeight
import io.github.artcraftandroid.capcraft.ui.Area
import io.github.artcraftandroid.capcraft.ui.Space
import io.github.artcraftandroid.capcraft.ui.Surface
import io.github.artcraftandroid.capcraft.ui.press
import io.github.artcraftandroid.capcraft.ui.common.BigButton
import io.github.artcraftandroid.capcraft.ui.common.ProgressBar

private sealed interface Stage {
    /** The preflight: [fraction] of its steps passed, original [original] of [originals] being read. */
    data class Checking(val fraction: Float, val original: Int, val originals: Int) : Stage
    data class Running(val fraction: Float) : Stage
    data class Done(val uri: Uri?) : Stage
    data class Failed(val message: String) : Stage
}

/**
 * Exporting: the cover with the progress around it while the engine writes the file, then the
 * finished video saved to the phone's Movies folder, with sharing.
 */
@Composable
fun ExportScreen(vm: EditorViewModel, onClose: () -> Unit, onHome: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var stage by remember { mutableStateOf<Stage>(Stage.Running(0f)) }
    var cover by remember { mutableStateOf<Bitmap?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    // a new try after a failure starts the export again
    var attempt by remember { mutableIntStateOf(0) }
    // how long it still needs, from the reports it sends
    val eta = remember { ExportEta() }
    var etaSeconds by remember { mutableStateOf<Long?>(null) }

    var stopping by remember { mutableStateOf(false) }
    // the checks before the export; going back while they run starts nothing
    var preflight by remember { mutableStateOf<ExportPreflight?>(null) }
    fun leaveExport() {
        if (stage is Stage.Checking) {
            preflight?.cancel()
            onClose()
        } else if (stage is Stage.Running && !vm.exportPhoto) {
            stopping = true
            runCatching { cancelExport() }
        } else onClose()
    }
    BackHandler { leaveExport() }

    // the reports come every half percent; this keeps the estimate honest in between
    LaunchedEffect(stage is Stage.Running) {
        while (stage is Stage.Running) {
            delay(1_000)
            etaSeconds = eta.secondsLeft(SystemClock.elapsedRealtime())
        }
    }

    LaunchedEffect(attempt) {
        // The notification permission is asked in the export sheet, before this screen: asked
        // here, Android's question covered the export as it began.
        stopping = false
        val s = vm.session ?: return@LaunchedEffect
        val t = vm.timeline ?: return@LaunchedEffect
        if (vm.exportPhoto) {
            // a photo: the frame under the playhead at the chosen size, saved straight to Pictures
            val size = exportSize(t.width, t.height, exportResolutionOf(vm).toUInt())
            val at = vm.playhead.coerceIn(0, (t.durationUs - 1).coerceAtLeast(0))
            val picture = withContext(Threads.preview) {
                runCatching { s.frame(at, size[0], size[1], Motion.STILL).intoBitmap(null) }.getOrNull()
            }
            cover = picture
            val saved = picture?.let { withContext(Dispatchers.IO) { publishPhoto(context, it) } }
            stage = if (saved is Published.Saved) Stage.Done(saved.uri) else Stage.Failed(context.getString(R.string.export_photo_failed))
            return@LaunchedEffect
        }
        cover = withContext(Threads.preview) {
            runCatching {
                val w = 360
                val h = (w * t.height.toFloat() / t.width.toFloat()).roundToInt() / 2 * 2
                io.github.artcraftandroid.capcraft.engine.Media.opening(t.durationUs) { s.frame(it, w.toUInt(), h.coerceAtLeast(2).toUInt(), Motion.STILL).intoBitmap(null) }
            }.getOrNull()
        }
        val short = min(t.width.toInt(), t.height.toInt())
        val res = exportResolutionOf(vm)
        val size = exportSize(t.width, t.height, res.toUInt())
        val kbps = exportKbps(vm, size[0].toInt(), size[1].toInt())
        val gif = vm.exportGif
        val flags = withContext(Dispatchers.IO) { Astra.profile(context, true, gif, size[0].toLong() * size[1].toLong()) }
        val name = "CapCraft_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + if (gif) ".gif" else ".mp4"
        val out = withContext(Threads.commands) { exportPath(name) }
        val appContext = context.applicationContext
        var monitor: ExportMonitor? = null
        fun restore() {
            monitor?.finish()
            if (flags and Astra.RELEASE != 0) {
                Thumbs.resumeAfterExport()
                Thumbs.version.intValue++
                vm.stop()
                scope.launch(Threads.commands) { runCatching { io.github.artcraftandroid.capcraft.core.seek(vm.playhead) } }
            }
        }
        val listener = object : ExportListener {
            override fun onProgress(fraction: Float) {
                monitor?.fraction = fraction
                ExportService.progress(appContext, fraction)
                scope.launch(Dispatchers.Main) {
                    progress = fraction
                    // the estimator is touched on one thread only: this one
                    eta.report(fraction, SystemClock.elapsedRealtime())
                    etaSeconds = eta.secondsLeft(SystemClock.elapsedRealtime())
                }
            }

            override fun onDone(path: String) {
                scope.launch {
                    restore()
                    val published = withContext(Dispatchers.IO) { if (gif) publishGif(appContext, File(path)) else publish(appContext, File(path)) }
                    when (published) {
                        is Published.Saved -> {
                            ExportService.finish(appContext, appContext.getString(if (gif) R.string.export_saved_pictures else R.string.export_saved_device))
                            stage = Stage.Done(published.uri)
                        }
                        // never "saved" unless it is: the rendered file stays in the cache, the gallery
                        // keeps no half entry and the user's files are untouched
                        is Published.Failed -> {
                            ExportService.finish(appContext, appContext.getString(R.string.ui_export_failed))
                            stage = Stage.Failed(appContext.getString(R.string.ui_export_failed) + "\n\n" +
                                appContext.getString(R.string.export_failed_detail, "publish: " + published.reason))
                        }
                    }
                }
            }

            override fun onFailed(message: String, cancelled: Boolean) {
                ExportService.finish(appContext, if (cancelled) null else appContext.getString(R.string.ui_export_failed))
                scope.launch(Dispatchers.Main) {
                    restore()
                    if (cancelled) {
                        onClose()
                    } else {
                        android.util.Log.w("CapCraft", message)
                        // The engine's words are English and technical: say what happened, and keep
                        // its message as the detail for a report.
                        val summary = when {
                            message.startsWith("the hardware encoder stopped taking frames") ->
                                appContext.getString(R.string.export_encoder_timeout)
                            message.startsWith("open encoder failed") || message.contains("external library") ->
                                appContext.getString(R.string.export_encoder_refused)
                            else -> null
                        }
                        stage = Stage.Failed(
                            if (summary == null) message
                            else summary + "\n\n" + appContext.getString(R.string.export_failed_detail, message),
                        )
                    }
                }
            }
        }
        val encoder = if (gif) null else withContext(Dispatchers.IO) { EncoderCaps.avc() }
        val (outW, outH) = size[0].toInt() to size[1].toInt()
        val settings = ExportSettings(res.toUInt(), vm.exportFps.toUInt(), kbps.toUInt(), false, out,
            (encoder?.maxKbps ?: 0).coerceAtLeast(0).toUInt())
        // Before anything starts: each original the project uses, one at a time and never a proxy,
        // then the output codec, the free space and the phone's state. Back stops the checks and no
        // export starts from them.
        val sources = withContext(Threads.commands) { runCatching { s.exportSources(settings) } }
            .getOrElse { stage = Stage.Failed(it.userMessage); return@LaunchedEffect }
        val check = ExportPreflight(sources.revision, sources.paths)
        preflight = check
        var free: Long? = null
        val needed = exportBytesNeeded(kbps, sources.seconds)
        while (true) {
            val step = check.next ?: break
            stage = Stage.Checking(check.fraction, check.originalShown, check.originals.size)
            when (step) {
                is PreflightStep.Original -> {
                    val bad = withContext(Dispatchers.IO) { runCatching { checkExportSource(step.path) }.getOrElse { "error" } }
                    if (bad == null) check.pass() else check.fail(PreflightFailure.MISSING_ORIGINAL)
                }
                // A size or rate the phone's encoder cannot take is said now, in words, rather than
                // found out as an encoder error part way through.
                PreflightStep.Codec ->
                    if (encoder != null && !encoder.supports(outW, outH, vm.exportFps)) check.fail(PreflightFailure.CODEC)
                    else check.pass()
                PreflightStep.Space -> {
                    free = withContext(Dispatchers.IO) {
                        runCatching { android.os.StatFs(File(out).parentFile?.path ?: out).availableBytes }.getOrNull()
                    }
                    when (enoughSpace(free, needed)) {
                        true -> check.pass()
                        false -> check.fail(PreflightFailure.SPACE)
                        null -> check.fail(PreflightFailure.SPACE_UNKNOWN)
                    }
                }
                PreflightStep.Resources -> {
                    val (low, thermal) = withContext(Dispatchers.IO) {
                        val memory = android.app.ActivityManager.MemoryInfo()
                        runCatching { appContext.getSystemService(android.app.ActivityManager::class.java)?.getMemoryInfo(memory) }
                        val status = if (android.os.Build.VERSION.SDK_INT >= 29) {
                            runCatching { appContext.getSystemService(android.os.PowerManager::class.java)?.currentThermalStatus }.getOrNull() ?: -1
                        } else -1
                        memory.lowMemory to status
                    }
                    if (resourcesAllow(low, thermal)) check.pass() else check.fail(PreflightFailure.RESOURCES)
                }
            }
        }
        if (check.cancelled) return@LaunchedEffect
        val bytesText = { bytes: Long? -> android.text.format.Formatter.formatShortFileSize(appContext, bytes ?: 0L) }
        when (check.failure) {
            null -> Unit
            PreflightFailure.MISSING_ORIGINAL -> {
                stage = Stage.Failed(appContext.getString(R.string.preflight_missing, File(check.failedOriginal ?: "").name))
                return@LaunchedEffect
            }
            PreflightFailure.CODEC -> {
                val rate = encoder?.bestRate(outW, outH, listOf(24, 25, 30, 50, 60))
                val advice = if (rate != null) appContext.getString(R.string.export_unsupported_rate, rate)
                    else appContext.getString(R.string.export_unsupported_size)
                stage = Stage.Failed(appContext.getString(R.string.export_unsupported, encoder?.name ?: "", outW, outH, vm.exportFps, advice))
                return@LaunchedEffect
            }
            PreflightFailure.SPACE -> {
                stage = Stage.Failed(appContext.getString(R.string.preflight_space, bytesText(needed), bytesText(free)))
                return@LaunchedEffect
            }
            PreflightFailure.SPACE_UNKNOWN -> {
                stage = Stage.Failed(appContext.getString(R.string.preflight_space_unknown))
                return@LaunchedEffect
            }
            PreflightFailure.RESOURCES -> {
                stage = Stage.Failed(appContext.getString(R.string.preflight_resources))
                return@LaunchedEffect
            }
        }
        // the checks hold for the project as it was: an edit since means checking again
        val current = withContext(Threads.commands) { runCatching { s.exportRevision() }.getOrNull() }
        if (current == null || !check.ready(current)) {
            attempt++
            return@LaunchedEffect
        }
        stage = Stage.Running(0f)
        // the app may go to the background now: the service keeps it going
        if (stopping) { onClose(); return@LaunchedEffect }
        if (flags and Astra.RELEASE != 0) { vm.lastFrame = null; Thumbs.suspendForExport() }
        monitor = ExportMonitor(appContext, flags)
        ExportService.start(appContext)
        val started = withContext(Threads.commands) {
            runCatching {
                if (gif) {
                    startGifExport(s, GifSettings(out, vm.gifSize.toUInt(), vm.gifFps.toUInt()), flags.toUInt(), listener)
                } else {
                    startExport(s, settings, flags.toUInt(), listener)
                }
            }
        }
        if (stopping && started.isSuccess) runCatching { cancelExport() }
        started.onFailure {
            restore()
            ExportService.finish(appContext, null)
            stage = Stage.Failed(it.userMessage)
        }
    }

    // keep the screen on while exporting
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(stage is Stage.Running) {
        view.keepScreenOn = stage is Stage.Running
        onDispose { view.keepScreenOn = false }
    }

    Column(
        Modifier.fillMaxSize().background(Surface.Desk)
            .statusBarsPadding().navigationBarsPadding()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).press { leaveExport() }, contentAlignment = Alignment.Center) {
                val done = stage is Stage.Done
                Glyph(if (done) LucideIcons.ChevronLeft else LucideIcons.X, Palette.Text, size = 24.dp, description = stringResource(if (done) R.string.ui_back else R.string.close))
            }
        }
        val b = cover
        val t = vm.timeline
        val aspect = if (t != null && t.height > 0u) t.width.toFloat() / t.height.toFloat() else 9f / 16f
        // the video as large as the page allows, in its own shape
        Box(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 40.dp, vertical = Space.s), contentAlignment = Alignment.Center) {
            Box(
                Modifier.aspectRatio(aspect.coerceIn(0.4f, 2.4f)).clip(RoundedCornerShape(16.dp)).background(Surface.Bar),
                contentAlignment = Alignment.Center,
            ) {
                val st = stage
                if (st is Stage.Done && st.uri != null && !vm.exportGif && !vm.exportPhoto) {
                    // the finished video, playing quietly in place of the cover
                    androidx.compose.ui.viewinterop.AndroidView(
                        factory = { ctx ->
                            android.widget.VideoView(ctx).apply {
                                setOnPreparedListener { mp ->
                                    mp.isLooping = true
                                    mp.setVolume(0f, 0f)
                                    start()
                                }
                                setVideoURI(st.uri)
                            }
                        },
                        onRelease = { it.stopPlayback() },
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (b != null) {
                    Image(b.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
        }
        // one height for every stage, so the video stays put as they pass
        Column(
            Modifier.fillMaxWidth().heightIn(min = 232.dp, max = 340.dp).verticalScroll(rememberScrollState())
                .padding(start = Space.xl, end = Space.xl, top = Space.m, bottom = Space.l),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (val st = stage) {
                is Stage.Checking -> {
                    Text(stringResource(R.string.preflight_title), style = Type.Title.copy(textAlign = TextAlign.Center))
                    Spacer(Modifier.height(Space.xs))
                    Text(
                        if (st.originals > 0) stringResource(R.string.preflight_originals, st.original, st.originals)
                        else stringResource(R.string.prep_percent, (st.fraction * 100).roundToInt()),
                        style = Type.Body.copy(color = Palette.TextSecondary, textAlign = TextAlign.Center),
                    )
                    Spacer(Modifier.height(Space.l))
                    ProgressBar(st.fraction)
                    Spacer(Modifier.height(Space.xl))
                    BigButton(stringResource(R.string.preflight_back), Modifier.fillMaxWidth(), quiet = true) { leaveExport() }
                }
                is Stage.Running -> {
                    Text(
                        "${(progress * 100).roundToInt()}%",
                        style = Type.Title.copy(fontSize = 44.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                    )
                    // a quiet guess at the time left, from the pace so far
                    val left = etaSeconds
                    Text(
                        when {
                            progress >= 0.98f -> stringResource(R.string.export_eta_almost)
                            left == null -> stringResource(R.string.inicio_exporting)
                            left < 60L -> stringResource(R.string.export_eta_less_min)
                            else -> stringResource(R.string.export_eta_minutes, ((left + 59L) / 60L).toInt())
                        },
                        style = Type.Body.copy(color = Palette.TextSecondary),
                    )
                    Spacer(Modifier.height(Space.m))
                    ProgressBar(progress)
                    Spacer(Modifier.height(Space.m))
                    Text(stringResource(R.string.export_wait_hint), style = Type.Small.copy(textAlign = TextAlign.Center))
                    if (!vm.exportPhoto) {
                        Spacer(Modifier.height(Space.m))
                        BigButton(stringResource(R.string.inicio_cancel_export), Modifier.fillMaxWidth(), enabled = !stopping, quiet = true) { leaveExport() }
                    }
                }
                is Stage.Done -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Glyph(LucideIcons.CircleCheck, Palette.Accent, size = 24.dp)
                        Spacer(Modifier.width(Space.s))
                        Text(stringResource(R.string.inicio_ready), style = Type.Title.copy(fontSize = 20.sp))
                    }
                    Spacer(Modifier.height(Space.xs))
                    Text(
                        stringResource(if (vm.exportGif || vm.exportPhoto) R.string.export_saved_pictures else R.string.export_saved_device),
                        style = Type.Body.copy(color = Palette.TextSecondary, textAlign = TextAlign.Center),
                    )
                    Spacer(Modifier.height(20.dp))
                    BigButton(stringResource(R.string.inicio_share), Modifier.fillMaxWidth(), icon = LucideIcons.Share2) { st.uri?.let { share(context, it) } }
                    Spacer(Modifier.height(Space.s))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        BigButton(stringResource(R.string.inicio_watch), Modifier.weight(1f), quiet = true, icon = LucideIcons.Play) {
                            st.uri?.let { open(context, it, vm.exportGif, vm.exportPhoto) }
                        }
                        BigButton(stringResource(R.string.inicio_home), Modifier.weight(1f), quiet = true, icon = LucideIcons.House, onClick = onHome)
                    }
                }
                is Stage.Failed -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Glyph(LucideIcons.TriangleAlert, Area.CAPTION.color, size = 22.dp)
                        Spacer(Modifier.width(Space.s))
                        Text(stringResource(R.string.ui_export_failed), style = Type.Title)
                    }
                    Spacer(Modifier.height(Space.s))
                    Text(tr(st.message), style = Type.Body.copy(color = Palette.TextSecondary, textAlign = TextAlign.Center))
                    Spacer(Modifier.height(20.dp))
                    BigButton(stringResource(R.string.ui_try_again), Modifier.fillMaxWidth()) {
                        eta.reset()
                        etaSeconds = null
                        progress = 0f
                        stage = Stage.Running(0f)
                        attempt++
                    }
                }
            }
        }
    }
}

/** Opens the saved file in whatever app the phone shows videos or pictures with. */
private fun open(context: Context, uri: Uri, gif: Boolean, photo: Boolean = false) {
    runCatching {
        context.startActivity(
            android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri, if (photo) "image/jpeg" else if (gif) "image/gif" else "video/mp4")
                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/** Where a finished export is published: the steps of a MediaStore entry, apart from Android. */
internal interface Gallery<U> {
    /** A new pending entry, or null when none could be made. */
    fun insert(): U?
    fun open(uri: U): java.io.OutputStream?
    /** Clears the pending flag; the rows updated. */
    fun finish(uri: U): Int
    /** The entry's size as read back, or null when it cannot be read. */
    fun sizeOf(uri: U): Long?
    /** Removes an entry this job inserted - never anything else. */
    fun delete(uri: U)
}

internal sealed interface Published<out U> {
    data class Saved<U>(val uri: U) : Published<U>
    /** Not saved: [reason] names the step that failed, in English, for the details line. */
    data class Failed(val reason: String) : Published<Nothing>
}

/**
 * Publishes through [gallery]: saved only with an entry, an open stream, every byte [write] reports
 * copied matching [length] (any number above zero when the length is known only after, as a photo's),
 * the pending flag cleared on at least one row, and the entry read back at that size. A failure at any
 * step removes the pending entry this call inserted and nothing else; the export's own file is the
 * caller's to keep.
 */
internal fun <U> publishTo(gallery: Gallery<U>, length: Long?, write: (java.io.OutputStream) -> Long): Published<U> {
    val uri = gallery.insert() ?: return Published.Failed("insert")
    fun failed(reason: String): Published<U> {
        runCatching { gallery.delete(uri) }
        return Published.Failed(reason)
    }
    val copied = try {
        val out = gallery.open(uri) ?: return failed("stream")
        out.use(write)
    } catch (_: Exception) {
        return failed("copy")
    }
    if (copied <= 0 || (length != null && copied != length)) return failed("partial")
    if (runCatching { gallery.finish(uri) }.getOrDefault(0) < 1) return failed("update")
    if (runCatching { gallery.sizeOf(uri) }.getOrNull() != copied) return failed("readback")
    return Published.Saved(uri)
}

/** A MediaStore collection as a [Gallery]: entries made pending in [relative] under [collection]. */
private class MediaStoreGallery(
    private val context: Context,
    private val collection: Uri,
    private val name: String,
    private val mime: String,
    private val relative: String,
) : Gallery<Uri> {
    private val resolver get() = context.contentResolver
    override fun insert(): Uri? = resolver.insert(collection, ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, mime)
        put(MediaStore.MediaColumns.RELATIVE_PATH, relative)
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    })
    override fun open(uri: Uri) = resolver.openOutputStream(uri)
    override fun finish(uri: Uri) =
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    override fun sizeOf(uri: Uri): Long? = resolver.openFileDescriptor(uri, "r")?.use { it.statSize }
    override fun delete(uri: Uri) { resolver.delete(uri, null, null) }
}

/** Copies [file] whole, counting the bytes. */
private fun copyOf(file: File): (java.io.OutputStream) -> Long = { out -> file.inputStream().use { it.copyTo(out, 1 shl 16) } }

/** Saves a still as a JPEG in Pictures/CapCraft. */
private fun publishPhoto(context: Context, picture: Bitmap): Published<Uri> {
    val name = "CapCraft_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".jpg"
    val gallery = MediaStoreGallery(context, MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
        name, "image/jpeg", Environment.DIRECTORY_PICTURES + "/CapCraft")
    return publishTo(gallery, null) { out ->
        val counted = CountingStream(out)
        if (!picture.compress(Bitmap.CompressFormat.JPEG, 95, counted)) 0L else { counted.flush(); counted.count }
    }
}

/** Copies a finished GIF into Pictures/CapCraft; the cache copy goes only once it is saved. */
private fun publishGif(context: Context, file: File): Published<Uri> {
    val gallery = MediaStoreGallery(context, MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
        file.name, "image/gif", Environment.DIRECTORY_PICTURES + "/CapCraft")
    return publishTo(gallery, file.length(), copyOf(file)).also { if (it is Published.Saved) file.delete() }
}

/** Copies the finished file into Movies/CapCraft; the cache copy goes only once it is saved. */
private fun publish(context: Context, file: File): Published<Uri> {
    val gallery = MediaStoreGallery(context, MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
        file.name, "video/mp4", Environment.DIRECTORY_MOVIES + "/CapCraft")
    return publishTo(gallery, file.length(), copyOf(file)).also { if (it is Published.Saved) file.delete() }
}

/** Counts what passes through to [out]. */
private class CountingStream(private val out: java.io.OutputStream) : java.io.FilterOutputStream(out) {
    var count = 0L
        private set
    override fun write(b: Int) { out.write(b); count++ }
    override fun write(b: ByteArray, off: Int, len: Int) { out.write(b, off, len); count += len }
}

private fun share(context: Context, uri: Uri) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = context.contentResolver.getType(uri) ?: "video/mp4"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, null))
}
