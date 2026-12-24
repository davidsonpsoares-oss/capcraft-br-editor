package io.github.artcraftandroid.capcraft.ui.editor.panels

import io.github.artcraftandroid.capcraft.ui.tr
import androidx.compose.ui.res.stringResource
import io.github.artcraftandroid.capcraft.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import io.github.artcraftandroid.capcraft.core.ClipView
import io.github.artcraftandroid.capcraft.core.detectBeats
import io.github.artcraftandroid.capcraft.engine.Threads
import io.github.artcraftandroid.capcraft.ui.LucideIcons
import io.github.artcraftandroid.capcraft.ui.Palette
import io.github.artcraftandroid.capcraft.ui.Type
import io.github.artcraftandroid.capcraft.ui.editor.EditorViewModel
import io.github.artcraftandroid.capcraft.ui.editor.Thumbs
import kotlin.math.abs
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.artcraftandroid.capcraft.ui.Area
import io.github.artcraftandroid.capcraft.ui.Space
import io.github.artcraftandroid.capcraft.ui.Surface
import io.github.artcraftandroid.capcraft.ui.common.AppSwitch
import io.github.artcraftandroid.capcraft.ui.common.BigButton
import io.github.artcraftandroid.capcraft.ui.common.Segments
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role

/** The timeline's scale, which the strip of sound keeps so a beat sits where it does below. */
private const val DP_PER_SECOND = 50f

/**
 * Beats: the clip's sound in a strip under the playhead with its beats marked; a button that adds
 * a beat at the playhead (or deletes the one it is on); and Auto-generate, which listens to the
 * sound for them, Light finding the strong ones, Intense more.
 */
@Composable
fun BeatsPanel(vm: EditorViewModel) {
    val clip = vm.selectedClip ?: run { vm.panel = null; return }
    val scope = rememberCoroutineScope()
    var finding by remember { mutableStateOf(false) }
    val marks = vm.beats[clip.mediaId].orEmpty()
    var auto by remember(clip.id) { mutableStateOf(marks.isNotEmpty()) }
    var intense by remember(clip.id) { mutableStateOf(false) }
    val speed = clip.speed.takeIf { it > 0 } ?: 1.0
    // the playhead as a time in the file
    val here = (clip.sourceStartUs + (vm.playhead - clip.startUs) * speed) / 1e6
    val inside = vm.playhead in clip.startUs..(clip.startUs + clip.durationUs)
    val near = marks.indexOfFirst { abs(it - here) < 0.1 }

    fun find(dense: Boolean) {
        if (vm.session == null) return
        finding = true
        scope.launch {
            val end = if (clip.mediaDurationUs > 0) clip.mediaDurationUs else clip.sourceStartUs + (clip.durationUs * speed).toLong()
            val found = withContext(Threads.commands) {
                runCatching { detectBeats(clip.path, vm.path, 0, end, dense) }.getOrNull()
            }
            finding = false
            when {
                found == null -> vm.message = "Could not read the sound"
                found.isEmpty() -> vm.message = "No beats found"
                else -> vm.setBeats(clip.mediaId, found.map { it / 1e6 })
            }
        }
    }

    PanelFrame(stringResource(R.string.ui_beats), vm, tall = true, titleOnTop = true) {
        Spacer(Modifier.height(Space.s))
        BeatStrip(vm, clip)
        Spacer(Modifier.height(Space.m))
        val deleting = near >= 0
        BigButton(
            if (deleting) "Delete beat" else "Add beat",
            Modifier.fillMaxWidth().padding(horizontal = Space.l),
            enabled = inside,
            quiet = deleting,
            icon = if (deleting) LucideIcons.Minus else LucideIcons.Plus,
        ) {
            if (deleting) vm.setBeats(clip.mediaId, marks.filterIndexed { i, _ -> i != near })
            else vm.setBeats(clip.mediaId, marks + here)
        }
        Spacer(Modifier.height(Space.s))
        fun toggle() {
            auto = !auto
            if (auto) find(intense) else vm.setBeats(clip.mediaId, null)
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(auto, role = Role.Switch) { toggle() }.padding(horizontal = Space.l),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(tr(if (finding) "Listening…" else "Auto-generate"), style = Type.BodyStrong, modifier = Modifier.weight(1f))
            AppSwitch(auto)
        }
        // how many it marks, once it is on
        if (auto) {
            Segments(listOf(stringResource(R.string.ui_light), stringResource(R.string.ui_intense)), if (intense) 1 else 0, Modifier.padding(horizontal = Space.l)) {
                if ((it == 1) != intense) {
                    intense = it == 1
                    find(intense)
                }
            }
        }
    }
}

/**
 * The clip's sound at the timeline's scale with the playhead fixed in the middle and the beats
 * as yellow dots; dragging it moves the playhead as the timeline does.
 */
@Composable
private fun BeatStrip(vm: EditorViewModel, clip: ClipView) {
    val version = Thumbs.version.intValue
    val playhead by rememberUpdatedState(vm.playhead)
    val speed = clip.speed.takeIf { it > 0 } ?: 1.0
    val fromUs = clip.sourceStartUs
    val toUs = clip.sourceStartUs + (clip.durationUs * speed).toLong()
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(62.dp)
            .pointerInput(clip.id) {
                val pxPerUs = DP_PER_SECOND * density / 1_000_000f
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val start = playhead
                    while (true) {
                        val e = awaitPointerEvent()
                        val c = e.changes.firstOrNull { it.id == down.id } ?: break
                        if (!c.pressed) break
                        vm.scrub(start - ((c.position.x - down.position.x) / pxPerUs).toLong())
                        c.consume()
                    }
                }
            },
    ) {
        val pxPerUs = DP_PER_SECOND * density / 1_000_000f
        val mid = size.width / 2
        val top = 4.dp.toPx()
        val h = size.height - 8.dp.toPx()
        drawRect(Surface.Card, Offset(0f, top), Size(size.width, h))
        val x0 = mid + (clip.startUs - vm.playhead) * pxPerUs
        val x1 = x0 + clip.durationUs * pxPerUs
        if (x1 > 0f && x0 < size.width) {
            val buckets = ((x1 - x0) / (3.dp.toPx())).toInt().coerceIn(8, 600)
            val peaks = if (version >= 0) Thumbs.wave(clip.path, vm.path, fromUs, toUs, buckets) else null
            val base = top + h - 6.dp.toPx()
            val reach = h - 14.dp.toPx()
            val line = Path()
            if (peaks != null && peaks.isNotEmpty()) {
                peaks.forEachIndexed { i, p ->
                    val x = x0 + (x1 - x0) * i / (peaks.size - 1).coerceAtLeast(1)
                    val y = base - p.coerceIn(0f, 1f) * reach
                    if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
                }
            } else {
                line.moveTo(x0, base)
                line.lineTo(x1, base)
            }
            drawPath(line, Area.SOUND.color, style = Stroke(2.dp.toPx()))
            vm.beatTimes(clip).forEach { t ->
                drawCircle(Palette.Beat, 3.dp.toPx(), Offset(mid + (t - vm.playhead) * pxPerUs, top + h - 10.dp.toPx()))
            }
        }
        drawLine(Color.White, Offset(mid, 0f), Offset(mid, size.height), 2.dp.toPx())
    }
}
