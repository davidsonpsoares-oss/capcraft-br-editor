package io.github.artcraftandroid.capcraft.ui

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role

/**
 * How the interface moves, in one place. Position and size ride a spring; colour and opacity never
 * overshoot, so they take a short fade. The system's "remove animations" setting stops them all
 * (Compose honours it); [calm] also stops the decorative ones on the lightest phones.
 */
object Motion {
    /** A phone of the lightest profile: loops and decoration stay still, answers to a touch stay. */
    var calm by mutableStateOf(false)

    /** For what moves or grows: a sheet, a tab's mark. */
    fun <T> move(): FiniteAnimationSpec<T> = if (calm) snap() else spring(dampingRatio = 0.86f, stiffness = 520f)

    /** For what answers the finger: quicker, with a little life. */
    fun <T> touch(): FiniteAnimationSpec<T> = if (calm) snap() else spring(dampingRatio = 0.7f, stiffness = 900f)

    /** For colour and opacity: no overshoot. */
    fun <T> fade(millis: Int = 140): FiniteAnimationSpec<T> = tween(millis)
}

/**
 * A touch that gives a little under the finger, in place of the ripple. [tick] adds a short tap of
 * the vibrator, for choices rather than for every button; a long press always has one.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.press(
    enabled: Boolean = true,
    tick: Boolean = false,
    label: String? = null,
    role: Role? = Role.Button,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val touches = remember { MutableInteractionSource() }
    val down by touches.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val scale by animateFloatAsState(if (down && enabled) 0.94f else 1f, Motion.touch(), label = "press")
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }.combinedClickable(
        interactionSource = touches,
        indication = null,
        enabled = enabled,
        onClickLabel = label,
        role = role,
        onLongClick = onLongClick,
        onClick = {
            if (tick) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
    )
}
