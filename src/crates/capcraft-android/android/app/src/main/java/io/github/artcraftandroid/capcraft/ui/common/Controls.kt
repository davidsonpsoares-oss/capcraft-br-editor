package io.github.artcraftandroid.capcraft.ui.common

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.artcraftandroid.capcraft.ui.Corner
import io.github.artcraftandroid.capcraft.ui.Glyph
import io.github.artcraftandroid.capcraft.ui.Motion
import io.github.artcraftandroid.capcraft.ui.Palette
import io.github.artcraftandroid.capcraft.ui.Space
import io.github.artcraftandroid.capcraft.ui.Surface
import io.github.artcraftandroid.capcraft.ui.Type
import io.github.artcraftandroid.capcraft.ui.editor.panels.SheetHandle
import io.github.artcraftandroid.capcraft.ui.editor.panels.rememberSheetPull
import io.github.artcraftandroid.capcraft.ui.press
import io.github.artcraftandroid.capcraft.ui.tr
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.unit.Dp

/** A few choices side by side in one bar, the chosen one under a white mark that slides to it. */
@Composable
fun Segments(labels: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    BoxWithConstraints(modifier.fillMaxWidth().clip(Corner.Card).background(Surface.Card).padding(3.dp)) {
        val cell = maxWidth / labels.size
        val x by animateDpAsState(cell * selected.coerceIn(0, labels.size - 1), Motion.move(), label = "segment")
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            // the mark takes the row's height and no width of its own
            Box(Modifier.width(0.dp).fillMaxHeight()) {
                if (selected in labels.indices) {
                    Box(
                        Modifier.offset { IntOffset(x.roundToPx(), 0) }
                            .fillMaxHeight()
                            .drawBehind { drawRoundRect(Palette.Text, size = Size(cell.toPx(), size.height), cornerRadius = CornerRadius(9.dp.toPx())) },
                    )
                }
            }
            labels.forEachIndexed { i, label ->
                val on = i == selected
                val ink by animateColorAsState(if (on) Surface.Desk else Palette.Text, Motion.fade(), label = "ink")
                Box(
                    Modifier.weight(1f).heightIn(min = 44.dp).semantics { this.selected = on }.press(tick = true, role = Role.RadioButton) { onSelect(i) }
                        .padding(horizontal = 2.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        tr(label),
                        style = Type.Body.copy(color = ink, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, textAlign = TextAlign.Center),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** A sheet's or page's button: filled in the action's colour, or [quiet] beside or under one that is. */
@Composable
fun BigButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, quiet: Boolean = false, icon: ImageVector? = null, onClick: () -> Unit) {
    val fill = when {
        quiet -> Surface.Field
        enabled -> Palette.Accent
        else -> Surface.Card
    }
    val ink = when {
        !enabled -> Palette.TextSecondary
        quiet -> Palette.Text
        else -> Palette.OnAccent
    }
    Row(
        modifier.heightIn(min = 50.dp).press(enabled = enabled, onClick = onClick).clip(Corner.Card).background(fill)
            .padding(horizontal = Space.l, vertical = Space.s),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Glyph(icon, ink, size = 20.dp)
            Spacer(Modifier.width(Space.s))
        }
        Text(
            tr(label),
            style = Type.BodyStrong.copy(color = ink, fontSize = 15.sp, textAlign = TextAlign.Center),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** How much of a job is done, 0 to 1, as a bar that glides to each new report. */
@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier, color: Color = Palette.Accent) {
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), Motion.fade(260), label = "progress")
    Box(
        modifier.fillMaxWidth().height(6.dp).progressSemantics(fraction.coerceIn(0f, 1f)).drawBehind {
            val round = CornerRadius(size.height / 2)
            drawRoundRect(Surface.Field, cornerRadius = round)
            if (shown > 0f) drawRoundRect(color, size = Size((size.width * shown).coerceAtLeast(size.height), size.height), cornerRadius = round)
        },
    )
}

/**
 * The number of a chosen thing in the order chosen, in a ring that waits empty until it has one.
 * With [place] below zero it is not chosen; with [single] a tick stands for the number.
 */
@Composable
fun ChoiceMark(place: Int, modifier: Modifier = Modifier, single: Boolean = false) {
    Box(
        modifier.size(26.dp).clip(CircleShape)
            .background(if (place >= 0) Palette.Accent else Color(0x59000000))
            .then(if (place >= 0) Modifier else Modifier.border(1.5.dp, Color.White, CircleShape)),
        contentAlignment = Alignment.Center,
    ) {
        if (place >= 0) {
            if (single) Glyph(io.github.artcraftandroid.capcraft.ui.LucideIcons.Check, Palette.OnAccent, size = 16.dp)
            else Text("${place + 1}", style = Type.Small.copy(color = Palette.OnAccent, fontWeight = FontWeight.Bold), maxLines = 1)
        }
    }
}

/**
 * A sheet that rises over a dimmed page: closed by its handle, a tap outside or Back. It never
 * reaches the status bar; what is taller than that scrolls inside [content].
 */
@Composable
fun RisingSheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = onClose)
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, Motion.move()) }
    val pull = rememberSheetPull(onClose)
    Box(
        Modifier.fillMaxSize()
            .drawBehind { drawRect(Color.Black, alpha = 0.6f * shown.value.coerceIn(0f, 1f)) }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose)
            .statusBarsPadding().padding(top = Space.xl),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier.fillMaxWidth()
                .graphicsLayer { translationY = pull.offset.value + (1f - shown.value).coerceAtLeast(0f) * size.height }
                .clip(Corner.Sheet).background(Surface.Sheet)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .navigationBarsPadding().imePadding(),
        ) {
            SheetHandle(pull)
            content()
        }
    }
}

/** The app's switch, on in the action's colour. With no [onChange] the row it is in takes the touch. */
@Composable
fun AppSwitch(on: Boolean, enabled: Boolean = true, onChange: ((Boolean) -> Unit)? = null) {
    Switch(
        checked = on,
        onCheckedChange = onChange,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Palette.OnAccent,
            checkedTrackColor = Palette.Accent,
            uncheckedThumbColor = Palette.Text,
            uncheckedTrackColor = Surface.Field,
            uncheckedBorderColor = Color.Transparent,
        ),
    )
}

/** A small action in words beside a sheet's title or under its rulers: Reset, Invert. */
@Composable
fun SheetAction(icon: ImageVector, label: String, tint: Color = Palette.Text, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = 44.dp).press(enabled = enabled, onClick = onClick).padding(horizontal = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(icon, tint, size = 18.dp)
        Spacer(Modifier.width(6.dp))
        Text(tr(label), style = Type.Body.copy(color = tint, fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A choice in a row of a few: its drawing in a card, ringed in [accent] when chosen, its name under it. */
@Composable
fun OptionTile(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    size: Dp = 62.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val ring by animateColorAsState(if (selected) accent else Color.Transparent, Motion.fade(), label = "ring")
    Column(
        Modifier.width(size + 16.dp).semantics { this.selected = selected }.press(tick = true, onClick = onClick).padding(vertical = Space.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(size).border(2.dp, ring, RoundedCornerShape(14.dp)).padding(3.5.dp)) {
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).background(Surface.Card), contentAlignment = Alignment.Center, content = content)
        }
        Spacer(Modifier.height(5.dp))
        Text(
            tr(label),
            style = Type.Small.copy(
                color = if (selected) Palette.Text else Palette.TextSecondary,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                textAlign = TextAlign.Center,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A job under way: what it is doing, how far it has got, and [stop] to end it. */
@Composable
fun JobRow(words: String, fraction: Float, stop: String? = null, onStop: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tr(words), style = Type.Body, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (stop != null) {
                Text(
                    tr(stop),
                    style = Type.BodyStrong.copy(color = Palette.TextSecondary),
                    maxLines = 1,
                    modifier = Modifier.press(onClick = onStop).padding(start = Space.m, end = Space.xs, top = Space.m, bottom = Space.m),
                )
            }
        }
        ProgressBar(fraction)
    }
}

/** A button that fills with how far its job has got: [label] says what a tap does now. */
@Composable
fun JobButton(label: String, running: Float?, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val done by animateFloatAsState(running?.coerceIn(0f, 1f) ?: 0f, Motion.fade(260), label = "job")
    Box(
        modifier.heightIn(min = 50.dp).press(enabled = enabled, onClick = onClick).clip(Corner.Card)
            .background(if (running == null) Palette.Accent else Surface.Field)
            .drawBehind { if (running != null) drawRect(Palette.Accent.copy(alpha = 0.4f), size = Size(size.width * done, size.height)) }
            .padding(horizontal = Space.l, vertical = Space.s),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            tr(label),
            style = Type.BodyStrong.copy(color = if (running == null) Palette.OnAccent else Palette.Text, fontSize = 15.sp, textAlign = TextAlign.Center),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
