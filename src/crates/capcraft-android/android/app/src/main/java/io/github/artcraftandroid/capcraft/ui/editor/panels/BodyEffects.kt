package io.github.artcraftandroid.capcraft.ui.editor.panels

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.artcraftandroid.capcraft.R
import io.github.artcraftandroid.capcraft.core.SpeechListener
import io.github.artcraftandroid.capcraft.core.TimelineView
import io.github.artcraftandroid.capcraft.engine.Threads
import io.github.artcraftandroid.capcraft.engine.userMessage
import io.github.artcraftandroid.capcraft.ui.Area
import io.github.artcraftandroid.capcraft.ui.Corner
import io.github.artcraftandroid.capcraft.ui.Motion
import io.github.artcraftandroid.capcraft.ui.Space
import io.github.artcraftandroid.capcraft.ui.Surface
import io.github.artcraftandroid.capcraft.ui.Type
import io.github.artcraftandroid.capcraft.ui.editor.EditorViewModel
import io.github.artcraftandroid.capcraft.ui.tr
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Where the timeline keeps each clip's body effect (the bridge's `BODY`). */
private const val BODY = "capcraftBody"

/** A body effect: the bridge's name for it, and ours. */
private class BodyLook(val kind: String, val label: String)

private val LOOKS = listOf(
    BodyLook("", "None"),
    BodyLook("blur", "Blur background"),
    BodyLook("pop", "Colour pop"),
    BodyLook("spot", "Spotlight"),
    BodyLook("neon", "Neon outline"),
    BodyLook("aura", "Aura"),
    BodyLook("lines", "Glow lines"),
    BodyLook("dream", "Dream"),
    BodyLook("trippy", "Trippy"),
    BodyLook("glitch", "Glitch"),
    BodyLook("comic", "Comic"),
)

/**
 * Body effects: looks that treat the person in the clip apart from what is behind them. The
 * person is found on the phone (the model is fetched the first time), so a new look shows on the
 * background at once and on the person when the masks are in.
 */
@Composable
fun BodyEffectsPanel(vm: EditorViewModel) {
    val clip = vm.selectedClip?.takeIf { it.kind == "video" || it.kind == "image" } ?: vm.mainClipAtPlayhead()
    if (clip == null) {
        vm.message = "Add a video first"
        vm.panel = null
        return
    }
    val accent = Area.PERSON.color
    val scope = rememberCoroutineScope()
    val current = remember(vm.timeline?.revision, clip.id) {
        runCatching { vm.session?.extra(BODY)?.takeIf { it.isNotBlank() }?.let(::JSONObject)?.optJSONObject(clip.id)?.optString("kind") }
            .getOrNull().orEmpty()
    }
    var progress by remember { mutableStateOf<Pair<String, Float>?>(null) }
    var missing by remember(clip.id) { mutableStateOf(false) }
    val listener = remember(clip.id) {
        object : SpeechListener {
            override fun onProgress(fraction: Float, stage: String) {
                scope.launch(Dispatchers.Main) {
                    progress = (if (stage == "download") "Downloading the model" else "Finding the person") to fraction
                }
            }

            override fun onDone(result: TimelineView?) {
                scope.launch(Dispatchers.Main) {
                    progress = null
                    result?.let { vm.applyView(it) }
                }
            }

            override fun onFailed(message: String) {
                scope.launch(Dispatchers.Main) {
                    progress = null
                    missing = true
                    vm.message = message
                }
            }
        }
    }
    fun choose(kind: String) {
        val s = vm.session ?: return
        if (kind == current) return
        missing = false
        if (kind.isNotEmpty()) progress = "Finding the person" to 0f
        scope.launch(Threads.commands) {
            // the edit is in at once; the masks come after, through the listener
            runCatching { s.bodyEffect(clip.id, kind, listener); s.view() }
                .onSuccess { view -> launch(Dispatchers.Main) { vm.applyView(view) } }
                .onFailure { e -> launch(Dispatchers.Main) { progress = null; vm.message = e.userMessage } }
        }
    }
    fun stop() {
        vm.session?.cancelBackground()
        progress = null
        // stopped before the person was found: the frame does not show the look whole
        missing = true
    }
    // the look on the clip as the edit draws it, the person cut out by the masks that were found
    val real = rememberEdited(vm, clip, on = current.isNotEmpty() && progress == null && !missing)
    PanelFrame(stringResource(R.string.ui_body_effects), vm, tall = true, titleOnTop = true) {
        progress?.let { p -> BodyProgress(p.first, p.second, ::stop) }
        ChoiceGrid(LOOKS.size, Modifier.weight(1f), LIBRARY_COLUMNS) { i ->
            val look = LOOKS[i]
            val on = look.kind == current
            if (look.kind.isEmpty()) {
                NoneCard(on, accent) { choose("") }
            } else {
                LibraryCard(look.label, on, accent, onClick = { choose(look.kind) }) {
                    if (on && real != null) {
                        Image(real, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        BodySample(look.kind)
                    }
                }
            }
        }
    }
}

/** How far finding the person is: what it is doing, a bar, and Stop. */
@Composable
private fun BodyProgress(stage: String, fraction: Float, onStop: () -> Unit) {
    val done by animateFloatAsState(fraction.coerceIn(0f, 1f), Motion.fade(200), label = "body")
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.m, vertical = Space.xs).clip(Corner.Card).background(Surface.Card)
            .padding(start = Space.m, end = Space.s, top = Space.s, bottom = Space.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(tr("$stage… ${(fraction * 100).roundToInt()}%"), style = Type.BodyStrong.copy(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.lib_body_background_first), style = Type.Small.copy(fontSize = 11.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth().height(4.dp).clip(Corner.Pill).background(Surface.Line)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(done).clip(Corner.Pill).background(Area.PERSON.color))
            }
        }
        Spacer(Modifier.width(Space.m))
        StopPill(stringResource(R.string.lib_body_stop), onStop)
    }
}

/**
 * A look's card before it is used: a figure of our own in front of a small landscape, each treated
 * the way the bridge's look treats them (body.rs), with its colours.
 */
@Composable
private fun BodySample(kind: String) {
    Canvas(Modifier.fillMaxSize()) {
        when (kind) {
            "blur" -> {
                softScene()
                figure()
            }
            "pop" -> {
                scene(::grey)
                figure()
            }
            "spot" -> {
                scene { dim(blend(it, grey(it), 0.4f), 0.33f) }
                figure()
            }
            "neon" -> {
                scene { dim(it, 0.54f) }
                outline(Color.hsv(190f, 0.35f, 1f), Color.hsv(190f, 0.95f, 1f), core = 0.035f, glow = 0.13f)
                figure()
            }
            "aura" -> {
                scene { dim(it, 0.7f) }
                outline(null, Color.hsv(45f, 0.75f, 1f), core = 0f, glow = 0.34f)
                figure()
            }
            "lines" -> {
                scene { dim(it, 0.62f) }
                outline(Color.hsv(300f, 0.6f, 1f), Color.hsv(300f, 0.6f, 1f), core = 0.018f, glow = 0.03f)
                figure()
            }
            "dream" -> {
                softScene()
                drawRect(Brush.radialGradient(listOf(Color(0xB3FFF3E6), Color(0x40FFD9EC)), Offset(size.width * 0.5f, size.height * 0.35f), size.width * 0.8f))
                figure()
            }
            "trippy" -> {
                scene()
                val bands = (0..6).map { Color.hsv(it * 60f % 360f, 0.85f, 1f).copy(alpha = 0.7f) }
                drawRect(Brush.linearGradient(bands, Offset.Zero, Offset(size.width, size.height)))
                figure()
            }
            "glitch" -> {
                scene()
                // strips of the picture out of place, the red and the blue of them apart
                listOf(0.08f to 0.16f, 0.3f to -0.2f, 0.52f to 0.12f, 0.74f to -0.14f).forEach { (top, shift) ->
                    clipRect(top = size.height * top, bottom = size.height * (top + 0.13f)) {
                        translate(left = size.width * shift) { scene() }
                        drawRect(if (shift > 0) Color(0x66FF2A4D) else Color(0x6619D3FF))
                    }
                }
                figure()
            }
            "comic" -> {
                val ink = Color(0xFF17130F)
                drawRect(Color(0xFFF1E4C6))
                val gap = size.width / 11f
                for (row in 0..11) for (col in 0..11) {
                    val x = col * gap + if (row % 2 == 0) 0f else gap / 2
                    drawCircle(Color(0xFFD2603F), gap * (0.12f + 0.026f * row), Offset(x, row * gap))
                }
                outline(ink, null, core = 0.045f, glow = 0f)
                // flat inks in place of the shades
                figure(skin = Color(0xFFFFC083), hair = ink, shirt = Color(0xFF1F6FE0), shade = Color(0x00000000))
            }
        }
    }
}

private fun grey(c: Color): Color = (0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue).let { Color(it, it, it, c.alpha) }

private fun dim(c: Color, by: Float) = Color(c.red * by, c.green * by, c.blue * by, c.alpha)

private fun blend(a: Color, b: Color, t: Float) =
    Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, a.alpha)

private val SKY_HIGH = Color(0xFF6FB7CF)
private val SKY_LOW = Color(0xFFF6D3A2)
private val HILL_FAR = Color(0xFF6E9C6B)
private val HILL_NEAR = Color(0xFF3E7350)
private val SUN = Color(0xFFFFF1C4)

/** The landscape behind the figure, every colour through [tone]. */
private fun DrawScope.scene(tone: (Color) -> Color = { it }) {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(listOf(tone(SKY_HIGH), tone(SKY_LOW)), endY = h * 0.7f))
    drawCircle(tone(SUN), w * 0.09f, Offset(w * 0.82f, h * 0.2f))
    drawPath(
        Path().apply { moveTo(0f, h * 0.55f); lineTo(w * 0.24f, h * 0.36f); lineTo(w * 0.5f, h * 0.6f); lineTo(w * 0.8f, h * 0.4f); lineTo(w, h * 0.54f); lineTo(w, h); lineTo(0f, h); close() },
        tone(HILL_FAR),
    )
    drawPath(
        Path().apply { moveTo(0f, h * 0.74f); quadraticTo(w * 0.3f, h * 0.6f, w * 0.62f, h * 0.76f); quadraticTo(w * 0.82f, h * 0.84f, w, h * 0.7f); lineTo(w, h); lineTo(0f, h); close() },
        tone(HILL_NEAR),
    )
}

/** The same landscape out of focus: its colours in wide soft patches, no edge left. */
private fun DrawScope.softScene() {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(0f to SKY_HIGH, 0.36f to SKY_LOW, 0.62f to HILL_FAR, 1f to HILL_NEAR))
    fun patch(c: Color, x: Float, y: Float, r: Float) {
        val at = Offset(w * x, h * y)
        drawCircle(Brush.radialGradient(listOf(c, c.copy(alpha = 0f)), at, w * r), w * r, at)
    }
    patch(SUN, 0.82f, 0.2f, 0.26f)
    patch(HILL_FAR, 0.2f, 0.55f, 0.3f)
    patch(HILL_FAR, 0.85f, 0.56f, 0.3f)
}

/** The shapes a figure is made of: its hair, its face, its neck and its shoulders. */
private fun DrawScope.shoulders() = Path().apply {
    val w = size.width
    val h = size.height
    moveTo(w * 0.14f, h * 1.02f)
    cubicTo(w * 0.15f, h * 0.76f, w * 0.3f, h * 0.71f, w * 0.42f, h * 0.67f)
    lineTo(w * 0.58f, h * 0.67f)
    cubicTo(w * 0.7f, h * 0.71f, w * 0.85f, h * 0.76f, w * 0.86f, h * 1.02f)
    close()
}

private fun DrawScope.hair() = Path().apply {
    addOval(Rect(size.width * 0.33f, size.height * 0.15f, size.width * 0.67f, size.height * 0.52f))
}

private fun DrawScope.face() = Path().apply {
    addOval(Rect(size.width * 0.365f, size.height * 0.22f, size.width * 0.635f, size.height * 0.6f))
}

private fun DrawScope.neck() = Path().apply {
    addRect(Rect(size.width * 0.43f, size.height * 0.5f, size.width * 0.57f, size.height * 0.72f))
}

/** Head and shoulders, whole and in their own colours: what every look leaves alone. */
private fun DrawScope.figure(
    skin: Color = Color(0xFFC98A62),
    hair: Color = Color(0xFF2B1C17),
    shirt: Color = Color(0xFFE4573D),
    shade: Color = Color(0x33000000),
) {
    drawPath(shoulders(), shirt)
    drawPath(neck(), skin)
    drawPath(neck(), shade)
    drawPath(hair(), hair)
    drawPath(face(), skin)
    // the fringe over the brow
    clipPath(face()) { drawOval(hair, Offset(size.width * 0.3f, size.height * 0.1f), Size(size.width * 0.32f, size.height * 0.2f)) }
}

/**
 * The line round the figure, drawn before it so that only its outer half shows: a [line] as wide as
 * [core], and round it a [light] fading out to [glow], both parts of the card's width.
 */
private fun DrawScope.outline(line: Color?, light: Color?, core: Float, glow: Float) {
    val parts = listOf(shoulders(), hair(), face(), neck())
    fun trace(c: Color, wide: Float) = parts.forEach { drawPath(it, c, style = Stroke(wide * size.width * 2, join = StrokeJoin.Round)) }
    if (light != null) {
        val steps = 6
        for (i in 0 until steps) trace(light.copy(alpha = 0.16f), core + (glow - core) * (steps - i) / steps)
    }
    if (line != null) trace(line, core)
}
