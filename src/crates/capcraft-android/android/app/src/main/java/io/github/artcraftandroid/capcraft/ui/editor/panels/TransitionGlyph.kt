package io.github.artcraftandroid.capcraft.ui.editor.panels

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private val FROM = Color(0xFF2EC4D6)
private val TO = Color(0xFFE5487A)

/** How a transition package moves, judged from its id, for drawing its tile. */
private enum class Move { Fade, Black, White, Burn, Wipe, Clock, Iris, Push, Slide, Zoom, Spin, Cube, Glitch }

private fun motionOf(id: String): Move = when {
    "fade-black" in id || "tv-off" in id -> Move.Black
    "fade-white" in id || "flash" in id && "leak" !in id -> Move.White
    "light-leak" in id || "burn" in id -> Move.Burn
    "dissolve" in id -> Move.Fade
    "clock" in id -> Move.Clock
    "iris" in id || "shape" in id || "portal" in id || "hexagons" in id || "ink-spread" in id -> Move.Iris
    "wipe" in id || "sweep" in id || "stripes" in id || "tear" in id -> Move.Wipe
    "push" in id -> Move.Push
    "slide" in id || "whip" in id -> Move.Slide
    "zoom" in id || "rush" in id -> Move.Zoom
    "spin" in id || "swirl" in id -> Move.Spin
    "cube" in id || "page-turn" in id || "flip" in id -> Move.Cube
    "glitch" in id || "shatter" in id -> Move.Glitch
    else -> Move.Fade
}

/** The two sides of a cut: the frame it leaves and the frame it reaches, or null for plain colours. */
private class Sides(val from: ImageBitmap?, val to: ImageBitmap?)

/**
 * A transition card's picture: one side of the cut giving way to the other the way the package
 * does it, drawn with the project's own frames when there are any. [clock] is the shelf's, read
 * only while drawing, so a moving card is drawn again and never composed again.
 */
@Composable
internal fun TransitionGlyph(id: String, clock: State<Float>, from: ImageBitmap?, to: ImageBitmap?, modifier: Modifier = Modifier) {
    val move = remember(id) { motionOf(id) }
    val sides = remember(from, to) { Sides(from, to) }
    Canvas(modifier) {
        clipRect { draw(move, clock.value, sides) }
    }
}

/** One side filling the tile at [x], its picture cropped to the tile's shape. */
private fun DrawScope.side(picture: ImageBitmap?, color: Color, x: Float = 0f, alpha: Float = 1f) {
    val w = size.width
    val h = size.height
    if (picture == null) {
        drawRect(color, topLeft = Offset(x, 0f), size = size, alpha = alpha)
        return
    }
    val k = maxOf(w / picture.width, h / picture.height)
    val sw = (w / k).roundToInt().coerceIn(1, picture.width)
    val sh = (h / k).roundToInt().coerceIn(1, picture.height)
    drawImage(
        picture,
        srcOffset = IntOffset((picture.width - sw) / 2, (picture.height - sh) / 2),
        srcSize = IntSize(sw, sh),
        dstOffset = IntOffset(x.roundToInt(), 0),
        dstSize = IntSize(w.roundToInt(), h.roundToInt()),
        alpha = alpha,
    )
}

private fun DrawScope.from(s: Sides, x: Float = 0f, alpha: Float = 1f) = side(s.from, FROM, x, alpha)

private fun DrawScope.to(s: Sides, x: Float = 0f, alpha: Float = 1f) = side(s.to, TO, x, alpha)

/** Plain colours alone can't tell a push from a slide, so each side gets a mark in its middle. */
private fun DrawScope.mark(s: Sides, x: Float) {
    if (s.from != null || s.to != null) return
    drawCircle(Color.White.copy(alpha = 0.85f), radius = size.width * 0.12f, center = Offset(x + size.width / 2, size.height / 2))
}

/** One side, then the other, through [colour]: never all the way, so a card at rest still shows its picture. */
private fun DrawScope.through(s: Sides, t: Float, colour: Color) {
    if (t < 0.5f) from(s) else to(s)
    drawRect(colour, alpha = 0.72f * (1f - abs(t - 0.5f) * 2f))
}

private fun DrawScope.draw(motion: Move, t: Float, s: Sides) {
    val w = size.width
    val h = size.height
    when (motion) {
        Move.Fade -> {
            from(s)
            to(s, alpha = t)
        }
        Move.Black -> through(s, t, Color.Black)
        Move.White -> through(s, t, Color.White)
        Move.Burn -> through(s, t, Color(0xFFFFB25C))
        Move.Wipe -> {
            from(s)
            clipRect(right = w * t) { to(s) }
        }
        Move.Clock -> {
            from(s)
            val pie = Path().apply {
                moveTo(w / 2, h / 2)
                arcTo(Rect(-w * 0.25f, -h * 0.25f, w * 1.25f, h * 1.25f), -90f, 360f * t, false)
                close()
            }
            clipPath(pie) { to(s) }
        }
        Move.Iris -> {
            from(s)
            clipPath(Path().apply { addOval(Rect(Offset(w / 2, h / 2), w * 0.75f * t)) }) { to(s) }
        }
        Move.Push -> {
            from(s, x = -w * t)
            mark(s, -w * t)
            to(s, x = w * (1f - t))
            mark(s, w * (1f - t))
        }
        Move.Slide -> {
            from(s)
            mark(s, 0f)
            to(s, x = w * (1f - t))
            mark(s, w * (1f - t))
        }
        Move.Zoom -> {
            scale(1f + t) { from(s, alpha = 1f - t) }
            scale(0.4f + 0.6f * t) { to(s, alpha = t) }
        }
        Move.Spin -> {
            if (t < 0.5f) {
                rotate(t * 360f) { scale(1f - t) { from(s) } }
            } else {
                rotate((t - 1f) * 360f) { scale(t) { to(s) } }
            }
        }
        Move.Cube -> {
            clipRect(right = w * (1f - t)) { from(s) }
            clipRect(left = w * (1f - t)) { to(s) }
            drawLine(Color(0x66000000), Offset(w * (1f - t), 0f), Offset(w * (1f - t), h), 1.dp.toPx())
        }
        Move.Glitch -> {
            val jitter = sin(t * PI * 12).toFloat() * w * 0.08f
            val early = t < 0.5f
            if (early) from(s) else to(s)
            for (band in 0 until 4) {
                val y = h * band / 4f
                val shift = if (band % 2 == 0) jitter else -jitter
                clipPath(Path().apply { addRect(Rect(0f, y, w, y + h / 8f)) }) {
                    translate(left = shift) {
                        val a = 0.7f * (1f - abs(t - 0.5f) * 2f)
                        if (early) to(s, alpha = a) else from(s, alpha = a)
                    }
                }
            }
        }
    }
}
