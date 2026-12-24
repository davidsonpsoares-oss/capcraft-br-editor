package io.github.artcraftandroid.capcraft.ui.common

import io.github.artcraftandroid.capcraft.ui.tr
import androidx.compose.ui.res.stringResource
import io.github.artcraftandroid.capcraft.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.artcraftandroid.capcraft.ui.Palette
import io.github.artcraftandroid.capcraft.ui.Type
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import io.github.artcraftandroid.capcraft.ui.Corner
import io.github.artcraftandroid.capcraft.ui.Space
import io.github.artcraftandroid.capcraft.ui.Surface
import io.github.artcraftandroid.capcraft.ui.press

/** A list of actions sliding up from the bottom, with a Cancel row. */
@Composable
fun ActionSheet(
    title: String? = null,
    body: String? = null,
    actions: List<Pair<String, () -> Unit>>,
    destructive: Set<String> = emptySet(),
    onDismiss: () -> Unit,
) {
    RisingSheet(onDismiss) {
        if (title != null || body != null) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = Space.m)) {
                title?.let { Text(it, style = Type.Title, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                body?.let {
                    Spacer(Modifier.height(Space.xs))
                    Text(tr(it), style = Type.Small.copy(fontSize = 13.sp))
                }
            }
        } else {
            Spacer(Modifier.height(Space.s))
        }
        for ((label, action) in actions) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).press { onDismiss(); action() }.padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(tr(label), style = Type.Body.copy(fontSize = 16.sp, color = if (label in destructive) Palette.Danger else Palette.Text))
            }
        }
        BigButton(stringResource(R.string.ui_cancel), Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.m), quiet = true, onClick = onDismiss)
    }
}

@Composable
fun Divider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(0.5.dp).background(Surface.Line))
}

/** A centred dialog with a message, optional content, and Cancel / [confirm] buttons. */
@Composable
fun ConfirmDialog(
    text: String,
    confirm: String,
    destructive: Boolean = false,
    onDismiss: () -> Unit,
    content: (@Composable () -> Unit)? = null,
    onConfirm: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .widthIn(max = 320.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Surface.Sheet),
        ) {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 20.dp)) {
                Text(tr(text), style = Type.BodyStrong.copy(textAlign = TextAlign.Center), modifier = Modifier.fillMaxWidth())
                content?.let {
                    Spacer(Modifier.height(16.dp))
                    it()
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                BigButton(stringResource(R.string.ui_cancel), Modifier.weight(1f), quiet = true, onClick = onDismiss)
                if (destructive) {
                    Box(
                        Modifier.weight(1f).heightIn(min = 50.dp).press(onClick = onConfirm).clip(Corner.Card).background(Palette.Danger).padding(horizontal = Space.s),
                        contentAlignment = Alignment.Center,
                    ) { Text(tr(confirm), style = Type.BodyStrong.copy(color = Palette.Black, fontSize = 15.sp, textAlign = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                } else {
                    BigButton(confirm, Modifier.weight(1f), onClick = onConfirm)
                }
            }
        }
    }
}

/** A short message near the bottom of the screen that goes away by itself. */
@Composable
fun Toast(message: String?, bottom: androidx.compose.ui.unit.Dp = 120.dp, onGone: () -> Unit) {
    if (message == null) return
    LaunchedEffect(message) {
        delay(2200)
        onGone()
    }
    Box(Modifier.fillMaxSize().padding(bottom = bottom), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(visible = true, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier
                    .padding(horizontal = Space.xl)
                    .clip(Corner.Card)
                    .background(Surface.Field)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) { Text(tr(message), style = Type.Body) }
        }
    }
}
