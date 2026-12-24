package io.github.artcraftandroid.capcraft.ui.editor.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.artcraftandroid.capcraft.R
import io.github.artcraftandroid.capcraft.ui.Area
import io.github.artcraftandroid.capcraft.ui.Corner
import io.github.artcraftandroid.capcraft.ui.LucideIcons
import io.github.artcraftandroid.capcraft.ui.Palette
import io.github.artcraftandroid.capcraft.ui.Surface
import io.github.artcraftandroid.capcraft.ui.Type
import io.github.artcraftandroid.capcraft.ui.catalogCategory
import io.github.artcraftandroid.capcraft.ui.catalogName
import io.github.artcraftandroid.capcraft.ui.editor.EditorViewModel
import io.github.artcraftandroid.capcraft.ui.press
import io.github.artcraftandroid.capcraft.ui.tr
import org.json.JSONArray
import org.json.JSONObject

/** The cleaning packages, which are switches in Volume rather than effects here. */
private val CLEANING = setOf("concat.denoise", "concat.enhance-voice", "concat.loudness")

/**
 * Audio effects as the reference lays them out: its two tabs in the bar (voice filters, which colour
 * the sound, and voice characters, which change who seems to speak), a search, and a grid of small
 * named cards, Original first. A tap puts the effect on the clip's sound in place of
 * the one it had; Original takes it off.
 */
@Composable
fun AudioEffectsPanel(vm: EditorViewModel) {
    val context = LocalContext.current
    val clip = vm.selectedClip ?: run { vm.panel = null; return }
    var tab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    val all = rememberPackages("audio").filter { it.id !in CLEANING }
    val ids = remember(all) { all.map { it.id }.toSet() }
    val shown = all.filter { p ->
        if (query.isNotBlank()) found(query, listOf(p.name, catalogName(context, p.id, p.name), catalogCategory(context, p.category)))
        else if (tab == 0) p.category != "Voice" else p.category == "Voice"
    }
    val chain = remember(clip.json) { vm.clipJson(clip.id)?.optJSONArray("filters") ?: JSONArray() }
    val current = (0 until chain.length()).map { chain.getJSONObject(it).optString("id") }.firstOrNull { it in ids }

    fun apply(id: String?) {
        val old = vm.clipJson(clip.id)?.optJSONArray("filters") ?: JSONArray()
        val next = JSONArray()
        for (i in 0 until old.length()) {
            val link = old.getJSONObject(i)
            if (link.optString("id") !in ids) next.put(link)
        }
        if (id != null) next.put(JSONObject().put("id", id).put("params", JSONObject()))
        vm.patch(clip.id, JSONObject().put("filters", next))
    }

    val hint = stringResource(R.string.ui_search_audio_effects)
    PanelFrame(stringResource(R.string.ui_audio_effects), vm, tall = true, titleOnTop = true, header = {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (searching) {
                Box(Modifier.weight(1f)) { SearchField(query, { query = it }, hint, autoFocus = true) }
                HeaderTool(LucideIcons.X, stringResource(R.string.ui_cancel)) { query = ""; searching = false }
            } else {
                HeaderTool(LucideIcons.Search, hint) { searching = true }
                Box(Modifier.weight(1f)) { Tabs(VOICE_TABS, tab, Area.SOUND.color) { tab = it } }
            }
        }
    }) {
        ChoiceGrid(shown.size + 1, Modifier.weight(1f)) { i ->
            if (i == 0) {
                SoundTile("Original", current == null, bold = true) { apply(null) }
            } else {
                val p = shown[i - 1]
                SoundTile(catalogName(context, p.id, p.name), current == p.id) { apply(p.id) }
            }
        }
    }
}

private val VOICE_TABS = listOf("Voice filters", "Voice characters")

/** A small card with the effect's name on it, ringed when chosen. */
@Composable
private fun SoundTile(name: String, selected: Boolean, bold: Boolean = false, onClick: () -> Unit) {
    val accent = Area.SOUND.color
    Box(
        Modifier.fillMaxWidth().height(54.dp).semantics { this.selected = selected }.press(tick = true, onClick = onClick).clip(Corner.Card)
            .background(if (selected) accent.copy(alpha = 0.18f) else Surface.Card)
            .then(if (selected) Modifier.border(1.5.dp, accent, Corner.Card) else Modifier)
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            tr(name),
            style = Type.Small.copy(
                color = Palette.Text,
                fontSize = 11.sp,
                lineHeight = 13.sp,
                fontWeight = if (bold || selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
