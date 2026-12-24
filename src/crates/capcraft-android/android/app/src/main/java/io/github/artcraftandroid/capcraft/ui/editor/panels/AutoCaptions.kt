package io.github.artcraftandroid.capcraft.ui.editor.panels

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.artcraftandroid.capcraft.R
import io.github.artcraftandroid.capcraft.core.SpeechListener
import io.github.artcraftandroid.capcraft.core.SpeechModel
import io.github.artcraftandroid.capcraft.core.TimelineView
import io.github.artcraftandroid.capcraft.core.cancelSpeech
import io.github.artcraftandroid.capcraft.core.captionModels
import io.github.artcraftandroid.capcraft.core.downloadSpeechModel
import io.github.artcraftandroid.capcraft.engine.Threads
import io.github.artcraftandroid.capcraft.engine.userMessage
import io.github.artcraftandroid.capcraft.ui.Corner
import io.github.artcraftandroid.capcraft.ui.Glyph
import io.github.artcraftandroid.capcraft.ui.LucideIcons
import io.github.artcraftandroid.capcraft.ui.Motion
import io.github.artcraftandroid.capcraft.ui.Palette
import io.github.artcraftandroid.capcraft.ui.Surface
import io.github.artcraftandroid.capcraft.ui.Type
import io.github.artcraftandroid.capcraft.ui.editor.EditorViewModel
import io.github.artcraftandroid.capcraft.ui.press
import io.github.artcraftandroid.capcraft.ui.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The timeline's captions, as Auto captions and the caption files keep their ids. */
internal fun captionIds(vm: EditorViewModel): List<String> {
    // read once for the ids and once for the clips: a document parsed for each held the screen
    val live = vm.timeline?.rows.orEmpty().flatMapTo(HashSet()) { row -> row.clips.map { it.id } }
    return vm.captions.filter { it in live }
}

/** The library as the sheet offers it before there are captions: the plain one first, then the rest. */
private val NEW_CAPTION_MODELS: List<CaptionModel> by lazy {
    CAPTION_MODELS.filter { it.look === CAPTION_LOOKS[0] } + CAPTION_MODELS.filter { it.look !== CAPTION_LOOKS[0] }
}

/** A recognition option reuses the download identified by [modelId]. */
private enum class CaptionChoice(val modelId: String, val label: Int, val portuguese: Boolean = false) {
    AutoFast("tiny", R.string.caption_auto_fast),
    AutoStandard("base", R.string.caption_auto_standard),
    PortugueseFast("tiny", R.string.caption_portuguese_fast, portuguese = true),
    PortugueseStandard("base", R.string.caption_portuguese_standard, portuguese = true),
    PortugueseQuality("small", R.string.caption_portuguese_quality, portuguese = true),
    English("base.en", R.string.caption_english),
}

/**
 * Auto captions, laid out as the reference's sheet over a dimmed preview: what is heard, the
 * spoken language, a look for the captions, and one Generate button. Everything runs on the
 * phone; a model is downloaded the first time it is chosen. With [lyrics] it is Auto lyrics: the
 * voice is cleaned out of the music first, so what is sung is heard.
 */
@Composable
fun AutoCaptionsSheet(vm: EditorViewModel, lyrics: Boolean = false) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var models by remember { mutableStateOf<Map<String, SpeechModel>>(emptyMap()) }
    var choice by remember(lyrics) { mutableStateOf(if (!lyrics && context.resources.configuration.locales[0].language == "pt") CaptionChoice.PortugueseStandard else CaptionChoice.AutoFast) }
    val choices = if (lyrics) listOf(CaptionChoice.AutoFast, CaptionChoice.English, CaptionChoice.AutoStandard) else CaptionChoice.entries
    var choosing by remember { mutableStateOf(false) }
    // on a phone in Portuguese only its own choices are listed until the rest are asked for
    val own = if (context.resources.configuration.locales[0].language == "pt") choices.filter { it.portuguese } else emptyList()
    var otherLanguages by remember { mutableStateOf(false) }
    // the look the captions will wear; none leaves them as the engine makes them
    var look by remember { mutableStateOf<CaptionModel?>(null) }
    var job by remember { mutableStateOf<Pair<Int, Float>?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    // set by a finished download, so generating follows on its own
    var then by remember { mutableStateOf(false) }
    val existing = remember(vm.timeline?.revision) { runCatching { vm.session?.captionCount()?.toInt() }.getOrNull() ?: 0 }
    var replace by remember { mutableStateOf(true) }

    LaunchedEffect(refresh) {
        models = withContext(Threads.thumbnails) {
            runCatching { captionModels().associateBy { it.id } }.getOrDefault(emptyMap())
        }
    }
    DisposableEffect(Unit) { onDispose { if (job != null) runCatching { cancelSpeech() } } }

    /** The chosen look put on every caption the timeline lists. */
    fun dress() {
        look?.let { wear(vm, it, captionIds(vm)) }
    }
    val faces = rememberCaptionFaces()

    val listener = remember {
        object : SpeechListener {
            override fun onProgress(fraction: Float, stage: String) {
                scope.launch(Dispatchers.Main) {
                    val label = when (stage) {
                        "download" -> R.string.caption_downloading
                        "unpack" -> R.string.caption_unpacking
                        "read" -> R.string.caption_reading_audio
                        "load" -> R.string.caption_loading
                        // lyrics: the voice parted from the music before it is heard
                        "work" -> if (lyrics && fraction < 0.5f) R.string.caption_separating_voice else R.string.caption_recognizing
                        else -> R.string.caption_recognizing
                    }
                    job = label to fraction
                }
            }

            override fun onDone(result: TimelineView?) {
                scope.launch(Dispatchers.Main) {
                    job = null
                    if (result != null) {
                        vm.applyView(result)
                        dress()
                        vm.panel = if (lyrics) null else io.github.artcraftandroid.capcraft.ui.editor.Panel.CaptionTemplates
                        // Lines the recogniser could not time word by word carry guessed times:
                        // say so here, not only inside the word editor.
                        val guessed = captionIds(vm).any { id ->
                            vm.clipJson(id)?.optJSONObject("text")?.optJSONObject("caption")?.optBoolean("estimated") == true
                        }
                        vm.message = context.getString(if (guessed) R.string.captions_added_estimated else R.string.captions_added)
                    } else {
                        then = true
                        refresh++
                    }
                }
            }

            override fun onFailed(message: String) {
                scope.launch(Dispatchers.Main) {
                    job = null
                    vm.message = captionMessage(context, message)
                }
            }
        }
    }

    fun generate() {
        val selected = choice
        val m = models[selected.modelId] ?: return
        if (!m.downloaded) {
            job = R.string.caption_downloading to 0f
            runCatching { downloadSpeechModel(m.id, m.family, listener) }.onFailure {
                job = null
                vm.message = captionMessage(context, it.userMessage)
            }
            return
        }
        val s = vm.session ?: return
        job = R.string.caption_reading_audio to 0f
        scope.launch(Threads.commands) {
            runCatching {
                val replaceExisting = replace && existing > 0
                when {
                    lyrics -> s.autoLyrics(m.id, replaceExisting, listener)
                    selected.portuguese -> s.autoCaptionsPortuguese(m.id, replaceExisting, listener)
                    else -> s.autoCaptions(m.id, replaceExisting, listener)
                }
            }.onFailure { e ->
                launch(Dispatchers.Main) {
                    job = null
                    vm.message = captionMessage(context, e.userMessage)
                }
            }
        }
    }
    LaunchedEffect(models) {
        if (then && models[choice.modelId]?.downloaded == true) {
            then = false
            generate()
        }
    }

    fun leave() {
        if (job != null) runCatching { cancelSpeech() }
        vm.panel = null
    }
    val pull = rememberSheetPull { leave() }
    Box(Modifier.fillMaxSize()) {
        // the dimmed picture behind; a tap there closes the sheet
        Box(
            Modifier.fillMaxSize().background(Color(0x99000000))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { if (job == null) vm.panel = null },
        )
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .graphicsLayer { translationY = pull.offset.value }
                .clip(Corner.Sheet).background(Surface.Sheet)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .navigationBarsPadding().padding(bottom = 14.dp),
        ) {
            SheetHandle(pull)
            Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp).height(50.dp), contentAlignment = Alignment.CenterStart) {
                Text(stringResource(if (lyrics) R.string.auto_lyrics else R.string.auto_captions), style = Type.Title)
                Box(Modifier.align(Alignment.CenterEnd).size(48.dp).press { leave() }, contentAlignment = Alignment.Center) {
                    Glyph(LucideIcons.X, Palette.DockText, size = 22.dp, description = stringResource(R.string.close))
                }
            }
            // the settings scroll on a short screen; the action under them never leaves it
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                Card {
                    SheetRow(LucideIcons.ScanText, stringResource(R.string.caption_generate_from), stringResource(R.string.caption_all_sound), chevron = false) {}
                }
                Spacer(Modifier.height(12.dp))
                Card {
                    SheetRow(LucideIcons.Languages, stringResource(R.string.caption_spoken_language), stringResource(choice.label), chevron = true, open = choosing) {
                        if (job == null && !then) choosing = !choosing
                    }
                    if (choosing) {
                        Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                            (if (own.isEmpty()) choices else if (otherLanguages) own + (choices - own.toSet()) else own).forEach { option ->
                                val model = models[option.modelId] ?: return@forEach
                                Row(
                                    Modifier.fillMaxWidth().heightIn(min = 44.dp).press { choice = option; choosing = false }.padding(start = 48.dp, end = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(stringResource(option.label), style = Type.Body.copy(color = if (option == choice) Palette.Accent else Palette.Text), modifier = Modifier.weight(1f))
                                    val modelSize = Formatter.formatFileSize(context, model.sizeBytes.toLong())
                                    Text(
                                        if (model.downloaded) modelSize else stringResource(R.string.caption_size_download, modelSize),
                                        style = Type.Small.copy(color = Palette.TextSecondary),
                                    )
                                }
                            }
                            if (own.isNotEmpty() && !otherLanguages) {
                                Box(
                                    Modifier.fillMaxWidth().heightIn(min = 44.dp).press { otherLanguages = true }.padding(start = 48.dp, end = 14.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) { Text(stringResource(R.string.other_languages), style = Type.Body.copy(color = Palette.TextSecondary)) }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Column {
                    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Glyph(LucideIcons.Captions, Palette.Text, size = 20.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.caption_style), style = Type.Body.copy(fontSize = 16.sp, color = Palette.Text))
                    }
                    // one clock for them all, still while the sheet works
                    val row = rememberLazyListState()
                    val phase = rememberDemoClock(still = Motion.calm || vm.playing || job != null, held = row.isScrollInProgress)
                    LazyRow(
                        state = row,
                        contentPadding = PaddingValues(bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(NEW_CAPTION_MODELS, key = { it.key }) { model ->
                            val plain = model.look === CAPTION_LOOKS[0]
                            Box(Modifier.width(136.dp)) {
                                ModelCard(model, null, if (plain) look == null else look === model, faces, phase) { look = if (plain) null else model }
                            }
                        }
                    }
                }
                if (existing > 0) {
                    Spacer(Modifier.height(12.dp))
                    Card {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 52.dp).press(tick = true) { replace = !replace }.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Glyph(LucideIcons.Replace, Palette.Text, size = 20.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(stringResource(R.string.caption_replace_existing), style = Type.Body.copy(fontSize = 16.sp, color = Palette.Text), modifier = Modifier.weight(1f))
                            Switch(replace)
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            val running = job
            val m = models[choice.modelId]
            MainButton(
                when {
                    running != null -> stringResource(R.string.caption_progress, stringResource(running.first), (running.second * 100).toInt())
                    m != null && !m.downloaded -> stringResource(R.string.caption_download_generate, Formatter.formatFileSize(context, m.sizeBytes.toLong()))
                    else -> stringResource(R.string.caption_generate)
                },
                Modifier.padding(horizontal = 16.dp),
                enabled = !then && m != null,
                progress = running?.second,
            ) {
                choosing = false
                generate()
            }
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(if (running != null) R.string.caption_stop_hint else R.string.caption_offline_hint),
                style = Type.Small,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(horizontal = 16.dp),
            )
        }
    }
}

/** A rounded card on the sheet. */
@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(Corner.Card).background(Surface.Card)) { content() }
}

/** One setting on the sheet: an icon, its name, and what it is set to, with a chevron when it opens. */
@Composable
private fun SheetRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, chevron: Boolean, open: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 54.dp).then(if (chevron) Modifier.press(onClick = onClick) else Modifier).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(icon, Palette.Text, size = 20.dp)
        Spacer(Modifier.width(12.dp))
        Text(tr(label), style = Type.Body.copy(fontSize = 16.sp, color = Palette.Text), modifier = Modifier.weight(1f))
        Text(tr(value), style = Type.Body.copy(color = Palette.TextSecondary), modifier = Modifier.fillMaxWidth(0.55f))
        if (chevron) {
            Spacer(Modifier.width(4.dp))
            Glyph(if (open) LucideIcons.ChevronDown else LucideIcons.ChevronRight, Palette.TextSecondary, size = 18.dp)
        }
    }
}

/** A small on/off switch drawn as the editor's others are. */
@Composable
private fun Switch(on: Boolean) {
    Box(
        Modifier.size(40.dp, 24.dp).clip(Corner.Pill).background(if (on) Palette.Accent else Surface.Line).padding(3.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) { Box(Modifier.size(18.dp).clip(CircleShape).background(Color.White)) }
}

private fun captionMessage(context: Context, message: String): String = when (message) {
    "There is no sound on the timeline to caption." -> context.getString(R.string.caption_no_audio)
    "No speech was found." -> context.getString(R.string.caption_no_speech)
    "Portuguese captions require a multilingual model." -> context.getString(R.string.caption_portuguese_requires_model)
    else -> message
}
