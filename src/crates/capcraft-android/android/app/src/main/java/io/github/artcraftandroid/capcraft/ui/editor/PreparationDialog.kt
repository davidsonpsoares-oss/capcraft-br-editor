package io.github.artcraftandroid.capcraft.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.artcraftandroid.capcraft.R
import io.github.artcraftandroid.capcraft.core.Preparation
import io.github.artcraftandroid.capcraft.core.PreparationStage
import io.github.artcraftandroid.capcraft.engine.PerfFlags
import io.github.artcraftandroid.capcraft.ui.Palette
import io.github.artcraftandroid.capcraft.ui.Type
import io.github.artcraftandroid.capcraft.ui.Corner
import io.github.artcraftandroid.capcraft.ui.Space
import io.github.artcraftandroid.capcraft.ui.Surface
import io.github.artcraftandroid.capcraft.ui.common.BigButton

internal sealed interface PreparationUi {
    data object Hidden : PreparationUi
    data object Analyzing : PreparationUi
    data class Blocking(val percent: Int?, val index: Int, val total: Int) : PreparationUi
    data class Discreet(val percent: Int?, val navigation: Boolean, val failed: Boolean) : PreparationUi
    data object Error : PreparationUi
}

internal class PreparationGate(
    private var skipped: ULong? = null,
    private val timelineEnabled: () -> Boolean = { PerfFlags.isEnabled(PerfFlags.PREP_TIMELINE) },
) {
    private var last: Preparation? = null
    private val finished = mutableSetOf<ULong>()
    private var skipAnalysis = false

    fun update(item: Preparation): PreparationUi {
        last = item
        if (timelineEnabled()) return timelineUpdate(item)
        if (item.pending == 0u || item.total == 0u || item.percent == 100u) return PreparationUi.Hidden
        val pct = item.percent?.toInt()
        if (item.batch == skipped) return PreparationUi.Discreet(pct, item.proxyAdopted, item.recoverableFailure)
        if (item.recoverableFailure) return PreparationUi.Error
        return PreparationUi.Blocking(pct, item.index.toInt().coerceAtLeast(1), item.total.toInt())
    }

    private fun timelineUpdate(item: Preparation): PreparationUi {
        if (item.stage == PreparationStage.ANALYZING) {
            return if (item.batch == skipped || item.batch in finished) PreparationUi.Hidden
                else PreparationUi.Analyzing
        }
        if (skipAnalysis) {
            skipped = item.batch
            skipAnalysis = false
        }
        if (item.blockingPending == 0u) {
            finished.add(item.batch)
            return if (item.pending == 0u) PreparationUi.Hidden
                else PreparationUi.Discreet(null, true, item.recoverableFailure)
        }
        val pct = item.percent?.toInt()
        if (item.batch == skipped || item.batch in finished) {
            return PreparationUi.Discreet(pct, item.proxyAdopted, item.recoverableFailure)
        }
        if (item.stage == PreparationStage.FAILED && item.recoverableFailure) return PreparationUi.Error
        return PreparationUi.Blocking(pct, item.index.toInt().coerceAtLeast(1), item.total.toInt())
    }

    fun skip(): PreparationUi {
        val item = last ?: return PreparationUi.Hidden
        skipAnalysis = timelineEnabled() && item.stage == PreparationStage.ANALYZING
        skipped = item.batch
        return update(item)
    }

    fun retry(): PreparationUi {
        val item = last ?: return PreparationUi.Hidden
        return update(item.copy(recoverableFailure = false))
    }
}

@Composable
internal fun BoxScope.PreparationDialog(ui: PreparationUi, skip: () -> Unit, retry: () -> Unit) {
    if (ui == PreparationUi.Hidden) return
    if (ui is PreparationUi.Discreet) {
        val label = when {
            ui.failed -> R.string.prep_failed
            ui.navigation -> R.string.prep_navigation
            else -> R.string.prep_optimizing
        }
        Row(
            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 60.dp, start = Space.l, end = Space.l)
                .background(Surface.Field, Corner.Pill).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(label), style = Type.Small, color = Palette.Text, modifier = Modifier.weight(1f, false))
            if (ui.failed) {
                TextButton(onClick = retry, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.prep_retry), color = Palette.Accent)
                }
            } else ui.percent?.let {
                Text(stringResource(R.string.prep_percent, it), style = Type.BodyStrong, color = Palette.Accent,
                    modifier = Modifier.padding(start = 8.dp))
            }
        }
        return
    }
    Dialog(onDismissRequest = skip, properties = DialogProperties(dismissOnClickOutside = false)) {
        Column(
            Modifier.fillMaxWidth().background(Surface.Sheet, RoundedCornerShape(20.dp))
                .verticalScroll(rememberScrollState()).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(stringResource(R.string.prep_title), style = Type.Title, color = Palette.Text)
            if (ui == PreparationUi.Analyzing) {
                Text(stringResource(R.string.prep_analyzing), style = Type.Body, color = Palette.Text)
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(6.dp), color = Palette.Accent, trackColor = Surface.Field)
            } else if (ui is PreparationUi.Blocking) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.prep_position, ui.index, ui.total), style = Type.Body,
                        color = Palette.Text, modifier = Modifier.weight(1f))
                    ui.percent?.let {
                        Text(stringResource(R.string.prep_percent, it), style = Type.BodyStrong, color = Palette.Accent)
                    }
                }
                val bar = Modifier.fillMaxWidth().height(6.dp)
                if (ui.percent == null) LinearProgressIndicator(modifier = bar, color = Palette.Accent, trackColor = Surface.Field)
                else {
                    val value = ui.percent / 100f
                    LinearProgressIndicator(progress = { value }, modifier = bar.progressSemantics(value), color = Palette.Accent, trackColor = Surface.Field)
                }
                Text(stringResource(R.string.prep_advice), style = Type.Body, color = Palette.Text)
            } else {
                Text(stringResource(R.string.prep_failed), style = Type.Body, color = Palette.Text,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                BigButton(stringResource(R.string.prep_retry), Modifier.fillMaxWidth(), onClick = retry)
            }
            TextButton(onClick = skip, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.prep_skip), style = Type.BodyStrong, color = Palette.Accent)
            }
        }
    }
}
