package io.github.artcraftandroid.capcraft.ui.editor.panels

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.artcraftandroid.capcraft.ui.Corner
import io.github.artcraftandroid.capcraft.ui.Glyph
import io.github.artcraftandroid.capcraft.ui.LucideIcons
import io.github.artcraftandroid.capcraft.ui.Motion
import io.github.artcraftandroid.capcraft.ui.Palette
import io.github.artcraftandroid.capcraft.ui.Space
import io.github.artcraftandroid.capcraft.ui.Surface
import io.github.artcraftandroid.capcraft.ui.Type
import io.github.artcraftandroid.capcraft.ui.press

// The parts the text, caption and speech sheets share, built on the base's surfaces and corners.

/** A sheet's one main action, filled in the action colour; [progress] (0..1) fills it while it works. */
@Composable
internal fun MainButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, progress: Float? = null, onClick: () -> Unit) {
    val lit = enabled && progress == null
    Box(
        modifier.fillMaxWidth().press(enabled = lit, onClick = onClick).heightIn(min = 48.dp).clip(Corner.Card)
            .background(if (lit) Palette.Accent else Surface.Field),
        contentAlignment = Alignment.Center,
    ) {
        if (progress != null) {
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterStart) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f)).background(Palette.Accent.copy(alpha = 0.45f)))
            }
        }
        Text(
            label,
            style = Type.BodyStrong.copy(fontSize = 16.sp, color = if (lit) Palette.OnAccent else if (progress != null) Palette.Text else Palette.TextSecondary),
            maxLines = 2,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(horizontal = Space.l, vertical = Space.s),
        )
    }
}

/** A second-rank action or a choice, as a pill; the chosen one is ringed in [accent]. */
@Composable
internal fun Pill(label: String, selected: Boolean = false, modifier: Modifier = Modifier, accent: Color = Palette.Accent, onClick: () -> Unit) {
    val ring by animateColorAsState(if (selected) accent else Color.Transparent, Motion.fade(), label = "ring")
    Box(
        modifier.semantics { this.selected = selected }.press(tick = true, onClick = onClick).heightIn(min = 44.dp).padding(vertical = 4.dp)
            .clip(Corner.Pill).background(if (selected) Surface.Field else Surface.Card).border(1.5.dp, ring, Corner.Pill)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = Type.Small.copy(fontSize = 13.sp, color = if (selected) Palette.Text else Palette.DockText, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 220.dp),
        )
    }
}

/** The parts of a tab, side by side as pills: a level under [Tabs], so it does not read as a second row of them. */
@Composable
internal fun Segments(labels: List<String>, selected: Int, accent: Color, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.m, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(Space.s),
        verticalAlignment = Alignment.CenterVertically,
    ) { labels.forEachIndexed { i, label -> Pill(label, i == selected, accent = accent) { onSelect(i) } } }
}

/** A choice that is on or off, with its words: the whole row answers the touch. */
@Composable
internal fun CheckRow(label: String, on: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        modifier.semantics { toggleableState = ToggleableState(on) }
            .press(enabled = enabled, tick = true, role = Role.Checkbox) { onChange(!on) }.heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(if (on) LucideIcons.SquareCheckBig else LucideIcons.Square, if (on) Palette.Accent else Palette.TextSecondary, size = 20.dp)
        Text(label, style = Type.Body.copy(fontSize = 13.sp), maxLines = 2, modifier = Modifier.padding(start = Space.s, end = Space.s))
    }
}

/** What the controls under it change. */
@Composable
internal fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(text, style = Type.Small.copy(color = Palette.TextSecondary, fontWeight = FontWeight.SemiBold), modifier = modifier.padding(top = Space.m, bottom = Space.xs))
}

/** A sample with no name under it, ringed as the base's cards are; [describe] is read aloud in the name's place. */
@Composable
internal fun SampleCard(
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    describe: String? = null,
    ground: Color = Surface.Card,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val ring by animateColorAsState(if (selected) accent else Color.Transparent, Motion.fade(), label = "ring")
    Box(
        modifier
            .semantics {
                this.selected = selected
                if (describe != null) contentDescription = describe
            }
            .press(tick = true, onLongClick = onLongClick, onClick = onClick)
            .border(2.dp, ring, RoundedCornerShape(14.dp)).padding(3.5.dp)
            .clip(RoundedCornerShape(10.dp)).background(ground),
        contentAlignment = Alignment.Center,
        content = content,
    )
}
