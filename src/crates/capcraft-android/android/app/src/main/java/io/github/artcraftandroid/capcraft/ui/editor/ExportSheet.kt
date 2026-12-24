package io.github.artcraftandroid.capcraft.ui.editor

import androidx.compose.ui.res.stringResource
import io.github.artcraftandroid.capcraft.R
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import io.github.artcraftandroid.capcraft.engine.EncoderCaps
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.artcraftandroid.capcraft.core.exportSize
import io.github.artcraftandroid.capcraft.core.suggestedBitrateKbps
import io.github.artcraftandroid.capcraft.ui.Palette
import io.github.artcraftandroid.capcraft.ui.Type
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.artcraftandroid.capcraft.core.TimelineView
import io.github.artcraftandroid.capcraft.ui.Area
import io.github.artcraftandroid.capcraft.ui.Space
import io.github.artcraftandroid.capcraft.ui.Surface
import io.github.artcraftandroid.capcraft.ui.press
import io.github.artcraftandroid.capcraft.ui.common.BigButton
import io.github.artcraftandroid.capcraft.ui.common.RisingSheet
import io.github.artcraftandroid.capcraft.ui.common.Segments

private val RESOLUTIONS = listOf(480, 720, 1080, 1440, 2160)
private val RESOLUTION_LABELS = listOf("480p", "720p", "1080p", "2k", "4k")
private val FRAME_RATES = listOf(24, 25, 30, 50, 60)
/** The bitrate stops, megabits a second. */
private val MBPS = listOf(5, 10, 20, 50, 100)
private val GIF_SIZES = listOf(240, 320, 480)
private val GIF_RATES = listOf(8, 10, 15)

/** The resolution an export uses: the one chosen, or the canvas's own up to 4K. */
fun exportResolutionOf(vm: EditorViewModel): Int {
    val t = vm.timeline
    val short = t?.let { min(it.width.toInt(), it.height.toInt()) } ?: 1080
    return vm.exportResolution ?: RESOLUTIONS.lastOrNull { it <= max(short, 480) } ?: 1080
}

/** The bitrate an export uses, kilobits a second: the one chosen, or the one suggested for its size. */
fun exportKbps(vm: EditorViewModel, width: Int, height: Int): Int =
    vm.exportMbps?.let { it * 1000 } ?: suggestedBitrateKbps(width.toUInt(), height.toUInt(), vm.exportFps.toUInt()).toInt()

/** How the quality is chosen: a share of the suggested bitrate, or the slider. */
private enum class Quality(val label: Int, val share: Double?) {
    LIGHT(R.string.inicio_quality_low, 0.5),
    SUGGESTED(R.string.inicio_quality_suggested, 1.0),
    HIGH(R.string.inicio_quality_high, 1.75),
    CUSTOM(R.string.inicio_quality_custom, null),
}

/** The bitrate suggested for [t] at [res] and [fps], in whole megabits a second. */
private fun suggestedMbps(t: TimelineView, res: Int, fps: Int): Int {
    val dims = exportSize(t.width, t.height, res.toUInt())
    return (suggestedBitrateKbps(dims[0], dims[1], fps.toUInt()).toInt() / 1000.0).roundToInt().coerceAtLeast(1)
}

/** The megabits [quality] comes to, or null for the suggestion itself, which follows the size and rate. */
private fun mbpsOf(quality: Quality, suggested: Int): Int? =
    if (quality == Quality.SUGGESTED || quality.share == null) null else (suggested * quality.share).roundToInt().coerceIn(1, MBPS.last())

/**
 * The export settings, in a sheet over the dimmed editor: the format, then the resolution, frame
 * rate and quality side by side, the size the file will come to, and one button that starts it.
 */
@Composable
fun ExportSheet(vm: EditorViewModel, onExport: () -> Unit) {
    val t = vm.timeline ?: return
    // The export's progress shows in a notification. Asked here, with the settings, so Android's
    // question does not cover the export screen once it has begun; the export runs either way.
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }
    val res = exportResolutionOf(vm)
    val suggested = suggestedMbps(t, res, vm.exportFps)
    var quality by remember {
        val chosen = vm.exportMbps
        mutableStateOf(
            if (chosen == null) Quality.SUGGESTED
            else listOf(Quality.LIGHT, Quality.HIGH).firstOrNull { mbpsOf(it, suggested) == chosen } ?: Quality.CUSTOM,
        )
    }
    // a lighter or higher quality is a share of what the new size and rate suggest
    fun follow() {
        if (quality != Quality.CUSTOM) vm.exportMbps = mbpsOf(quality, suggestedMbps(t, exportResolutionOf(vm), vm.exportFps))
    }
    RisingSheet(onClose = { vm.exportSheet = false }) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = Space.l, end = Space.l, top = Space.m, bottom = Space.xs),
            verticalArrangement = Arrangement.spacedBy(Space.l),
        ) {
            val video = stringResource(R.string.export_tab_video)
            val photo = stringResource(R.string.export_tab_photo)
            Text(stringResource(R.string.ui_export), style = Type.Title)
            Segments(if (vm.photoTab) listOf(video, "GIF", photo) else listOf(video, "GIF"), if (vm.exportPhoto) 2 else if (vm.exportGif) 1 else 0) {
                vm.exportGif = it == 1
                vm.exportPhoto = it == 2
            }
            if (vm.exportGif) {
                Setting(stringResource(R.string.export_resolution), stringResource(R.string.export_gif_small)) {
                    Segments(GIF_SIZES.map { "${it}p" }, GIF_SIZES.indexOf(vm.gifSize).coerceAtLeast(0)) { vm.gifSize = GIF_SIZES[it] }
                }
                Setting(stringResource(R.string.export_framerate), stringResource(R.string.export_gif_smooth)) {
                    Segments(GIF_RATES.map { "$it" }, GIF_RATES.indexOf(vm.gifFps).coerceAtLeast(0)) { vm.gifFps = GIF_RATES[it] }
                }
            } else {
                val r = RESOLUTIONS.indexOf(res).coerceAtLeast(0)
                Setting(stringResource(R.string.export_resolution), stringResource(RESOLUTION_HINTS[r])) {
                    Segments(RESOLUTION_LABELS, r) {
                        vm.exportResolution = RESOLUTIONS[it]
                        follow()
                    }
                }
            }
            if (!vm.exportGif && !vm.exportPhoto) {
                val dims = exportSize(t.width, t.height, res.toUInt())
                // What the phone's encoder can do at this size, said before the export rather than
                // found out as an error.
                val encoder = remember { EncoderCaps.avc() }
                val fits = encoder?.supports(dims[0].toInt(), dims[1].toInt(), vm.exportFps) ?: true
                val rateHint = if (fits) {
                    stringResource(if (vm.exportFps >= 50) R.string.export_smooth else R.string.export_steady)
                } else {
                    encoder?.bestRate(dims[0].toInt(), dims[1].toInt(), FRAME_RATES)
                        ?.let { stringResource(R.string.export_encoder_limit, it) }
                        ?: stringResource(R.string.export_unsupported_size)
                }
                val f = FRAME_RATES.indexOf(vm.exportFps).takeIf { it >= 0 } ?: 2
                Setting(stringResource(R.string.inicio_frames), rateHint, warning = !fits) {
                    Segments(FRAME_RATES.map { "$it" }, f) {
                        vm.exportFps = FRAME_RATES[it]
                        follow()
                    }
                }
                val mbps = vm.exportMbps ?: suggested
                Setting(stringResource(R.string.inicio_quality), stringResource(R.string.inicio_mbps, mbps)) {
                    Segments(Quality.entries.map { stringResource(it.label) }, quality.ordinal) {
                        quality = Quality.entries[it]
                        follow()
                    }
                    if (quality == Quality.CUSTOM) {
                        Spacer(Modifier.height(Space.m))
                        BitrateSlider(mbpsToPosition(mbps), stringResource(R.string.export_bitrate)) {
                            val chosen = positionToMbps(it)
                            // the suggestion is sticky, so it can be found again
                            vm.exportMbps = if (abs(chosen - suggested) <= max(1, suggested / 10)) null else chosen
                        }
                        Text(stringResource(R.string.export_suggested, suggested), style = Type.Small, modifier = Modifier.padding(top = Space.xs))
                    }
                }
            }
        }
        // the size and the button stay in sight while the choices scroll
        Column(Modifier.fillMaxWidth().padding(start = Space.l, end = Space.l, top = Space.s, bottom = Space.l), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                when {
                    vm.exportGif -> stringResource(R.string.export_gif_loop)
                    vm.exportPhoto -> stringResource(R.string.export_photo_hint)
                    else -> {
                        val dims = exportSize(t.width, t.height, res.toUInt())
                        val kbps = exportKbps(vm, dims[0].toInt(), dims[1].toInt())
                        val mb = (kbps + 128) / 8.0 / 1000.0 * (t.durationUs / 1e6)
                        stringResource(R.string.export_estimated, if (mb < 10) "%.1f".format(mb) else "${mb.roundToInt()}")
                    }
                },
                style = Type.Small.copy(fontSize = 13.sp, textAlign = TextAlign.Center),
            )
            Spacer(Modifier.height(Space.m))
            BigButton(
                stringResource(if (vm.exportPhoto) R.string.inicio_export_photo else if (vm.exportGif) R.string.inicio_export_gif else R.string.inicio_export_now),
                Modifier.fillMaxWidth(),
            ) {
                vm.exportSheet = false
                onExport()
            }
        }
    }
}

private val RESOLUTION_HINTS = listOf(
    R.string.export_480_hint,
    R.string.export_720_hint,
    R.string.export_1080_hint,
    R.string.export_2k_hint,
    R.string.export_4k_hint,
)

/** One setting: its name, its choices, and under them what the one chosen means. */
@Composable
private fun Setting(title: String, hint: String, warning: Boolean = false, choices: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(title, style = Type.BodyStrong)
        Spacer(Modifier.height(Space.s))
        choices()
        Spacer(Modifier.height(6.dp))
        Text(hint, style = Type.Small.copy(color = if (warning) Area.CAPTION.color else Palette.TextSecondary))
    }
}

/** Where [mbps] sits on the bitrate slider: between its stops, on a log scale. */
private fun mbpsToPosition(mbps: Int): Float {
    val v = mbps.coerceIn(MBPS.first(), MBPS.last()).toDouble()
    val i = MBPS.indexOfLast { it <= v }.coerceIn(0, MBPS.size - 2)
    val a = MBPS[i].toDouble()
    val b = MBPS[i + 1].toDouble()
    return (i + (ln(v) - ln(a)) / (ln(b) - ln(a))).toFloat()
}

private fun positionToMbps(position: Float): Int {
    val p = position.coerceIn(0f, (MBPS.size - 1).toFloat())
    val i = p.toInt().coerceIn(0, MBPS.size - 2)
    val f = p - i
    return exp(ln(MBPS[i].toDouble()) + f * (ln(MBPS[i + 1].toDouble()) - ln(MBPS[i].toDouble()))).roundToInt()
}

/** The bitrate by hand: a track with a tick at each stop, and the stops' names under it, which choose them too. */
@Composable
private fun BitrateSlider(position: Float, name: String, onChange: (Float) -> Unit) {
    val last = (MBPS.size - 1).toFloat()
    BoxWithConstraints(Modifier.fillMaxWidth().height(44.dp).semantics { contentDescription = name }) {
        val inset = with(LocalDensity.current) { 11.dp.toPx() }
        val widthPx = constraints.maxWidth - inset * 2
        fun at(x: Float): Float = ((x - inset) / widthPx * last).coerceIn(0f, last)
        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { onChange(at(it.x)) } }
                .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> onChange(at(change.position.x)) } },
        ) {
            val y = size.height / 2
            val x = inset + widthPx * (position / last)
            drawLine(Surface.Field, Offset(inset, y), Offset(size.width - inset, y), 4.dp.toPx(), StrokeCap.Round)
            drawLine(Palette.Accent, Offset(inset, y), Offset(x, y), 4.dp.toPx(), StrokeCap.Round)
            for (i in MBPS.indices) drawCircle(if (i <= position) Palette.OnAccent else Palette.TextSecondary, 1.5.dp.toPx(), Offset(inset + widthPx * i / last, y))
            drawCircle(Color.White, inset, Offset(x, y))
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        MBPS.forEachIndexed { i, stop ->
            Text(
                "$stop",
                style = Type.Small.copy(textAlign = TextAlign.Center),
                modifier = Modifier.widthIn(min = 32.dp).press { onChange(i.toFloat()) }.padding(vertical = 6.dp),
            )
        }
    }
}
