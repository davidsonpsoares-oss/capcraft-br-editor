package io.github.artcraftandroid.capcraft.ui.editor.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewModelScope
import io.github.artcraftandroid.capcraft.R
import io.github.artcraftandroid.capcraft.core.SpeechListener
import io.github.artcraftandroid.capcraft.core.TimelineView
import io.github.artcraftandroid.capcraft.engine.Threads
import io.github.artcraftandroid.capcraft.engine.userMessage
import io.github.artcraftandroid.capcraft.ui.Area
import io.github.artcraftandroid.capcraft.ui.Glyph
import io.github.artcraftandroid.capcraft.ui.LucideIcons
import io.github.artcraftandroid.capcraft.ui.Palette
import io.github.artcraftandroid.capcraft.ui.Space
import io.github.artcraftandroid.capcraft.ui.Type
import io.github.artcraftandroid.capcraft.ui.editor.EditorViewModel
import io.github.artcraftandroid.capcraft.ui.tr
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The words in front of everything or behind the person, as a sheet of its own. */
@Composable
fun BehindPanel(vm: EditorViewModel) {
    val clip = vm.selectedClip?.takeIf { it.kind == "text" || it.kind == "shape" } ?: run { vm.panel = null; return }
    val state = remember { BehindState(vm) }
    PanelFrame(stringResource(R.string.behind_title), vm, height = 320.dp, titleOnTop = true) {
        Column(Modifier.verticalScroll(rememberScrollState())) { BehindChoices(vm, clip.id, state) }
    }
}

/**
 * Putting words behind the person: the person is found on the phone, only for as long as the words
 * show; until then the words stay in front. Its answers come on the editor's own scope, so leaving
 * the tab or the sheet while it works loses nothing.
 */
internal class BehindState(private val vm: EditorViewModel) {
    private val scope = vm.viewModelScope
    var all by mutableStateOf(true)
    var behind by mutableStateOf<Boolean?>(null)
        private set
    var progress by mutableStateOf<Pair<String, Float>?>(null)
        private set
    private var working: List<String> = emptyList()

    /** Reads where [clipId] is now. */
    suspend fun read(clipId: String) {
        val now = withContext(Threads.commands) { runCatching { vm.session?.isBehind(clipId) }.getOrNull() }
        if (progress == null) behind = now
    }

    /** Without the masks the copy would hide the words: they go back in front. */
    private fun back() {
        val session = vm.session
        val targets = working
        progress = null
        if (session != null && targets.isNotEmpty()) {
            working = emptyList()
            scope.launch(Threads.commands) {
                runCatching { session.textBehind(targets, false, Quiet); session.view() }
                    .onSuccess { view -> launch(Dispatchers.Main) { behind = false; vm.applyView(view) } }
            }
        }
    }

    private val listener = object : SpeechListener {
        override fun onProgress(fraction: Float, stage: String) {
            scope.launch(Dispatchers.Main) {
                progress = (if (stage == "download") "Downloading the model" else "Finding the person") to fraction
            }
        }

        override fun onDone(result: TimelineView?) {
            scope.launch(Dispatchers.Main) {
                progress = null
                working = emptyList()
                result?.let { vm.applyView(it) }
            }
        }

        override fun onFailed(message: String) {
            scope.launch(Dispatchers.Main) {
                back()
                if (!message.contains("cancelled")) vm.message = message
            }
        }
    }

    fun choose(clipId: String, on: Boolean) {
        val s = vm.session ?: return
        if (progress != null || behind == on) return
        behind = on
        if (on) progress = "Finding the person" to 0f
        val targets = if (all && clipId in vm.captions) captionIds(vm) else listOf(clipId)
        if (on) working = targets
        scope.launch(Threads.commands) {
            // the edit is in at once; the masks come after, through the listener
            runCatching { s.textBehind(targets, on, listener); s.view() }
                .onSuccess { view -> launch(Dispatchers.Main) { vm.applyView(view) } }
                .onFailure { e -> launch(Dispatchers.Main) { progress = null; behind = !on; vm.message = e.userMessage } }
        }
    }
}

/** The two places the words of [clipId] can be, for the sheet and for the text studio's tab. */
@Composable
internal fun BehindChoices(vm: EditorViewModel, clipId: String, state: BehindState) {
    LaunchedEffect(clipId, vm.timeline?.revision) { state.read(clipId) }
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        val p = state.progress
        if (p != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("${p.first}… ${(p.second * 100).roundToInt()}%"), style = Type.Small.copy(color = Palette.Text), modifier = Modifier.weight(1f))
                Pill(tr("Stop")) { vm.session?.cancelBackground() }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
            Choice(stringResource(R.string.behind_front), state.behind == false, false, Modifier.weight(1f)) { state.choose(clipId, false) }
            Choice(stringResource(R.string.behind_back), state.behind == true, true, Modifier.weight(1f)) { state.choose(clipId, true) }
        }
        if (clipId in vm.captions) {
            CheckRow(stringResource(R.string.ui_apply_to_all_captions), state.all, enabled = p == null) { state.all = it }
        }
        Text(stringResource(R.string.behind_hint), style = Type.Small)
    }
}

/** Hears nothing: putting the words back in front is done by the time the call returns. */
private object Quiet : SpeechListener {
    override fun onProgress(fraction: Float, stage: String) = Unit
    override fun onDone(result: TimelineView?) = Unit
    override fun onFailed(message: String) = Unit
}

/** One of the two places the words can be, drawn as a person and a word. */
@Composable
private fun Choice(label: String, selected: Boolean, behind: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier) {
        GridTile(label, selected, onClick, accent = Area.PERSON.color, ratio = 1.7f) {
            val word = @Composable { Text("TEXTO", style = Type.BodyStrong.copy(color = Color(0xFFFFE600), fontSize = 30.sp, fontWeight = FontWeight.Black)) }
            if (behind) word()
            Glyph(LucideIcons.UserRound, if (behind) Color.White else Palette.TextSecondary, size = 58.dp)
            if (!behind) word()
        }
    }
}
