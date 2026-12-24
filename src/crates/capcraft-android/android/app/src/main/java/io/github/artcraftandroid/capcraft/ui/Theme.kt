package io.github.artcraftandroid.capcraft.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.artcraftandroid.capcraft.R

/** CapCraft's palette: a neutral grading desk, so no grey tints the picture, with one cyan accent. */
object Palette {
    val Black = Color(0xFF000000)
    /** The editor's chrome: top bar, timeline and dock. */
    val Chrome = Color(0xFF0D0D0D)
    /** Panels and sheets over the editor. */
    val Panel = Color(0xFF1A1A1C)
    /** Cards and raised rows. */
    val Card = Color(0xFF2B2B2F)
    val CardPressed = Color(0xFF2E2E2E)
    val Divider = Color(0xFF2A2A2A)
    val Accent = Color(0xFF00CAE0)
    /** Words on the accent: the Export button's dark ink. */
    val OnAccent = Color(0xFF1E2129)
    /** The editor's top part: top bar, preview surround and play bar. */
    val EditorTop = Color(0xFF111112)
    /** The timeline and the bottom bar under it. */
    val Timeline = Color(0xFF1A1A1C)
    /** The bottom bar while a clip is selected, and the panels. */
    val DockSelected = Color(0xFF202023)
    /** The back button of a bottom bar level. */
    val DockBack = Color(0xFF35353A)
    /** Labels and icons in the bottom bar. */
    val DockText = Color(0xFFD4D4D4)
    /** The resolution chip in the top bar. */
    val Chip = Color(0xFF292A2C)
    /** The "add audio" / "add text" rows and their tiles. */
    val HintRow = Color(0xFF262626)
    val HintIcon = Color(0xFF6B6B70)
    val Text = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFA9A9B0)
    val TextTertiary = Color(0xFF6B6B6B)
    val Disabled = Color(0xFF4D4D4D)
    /** Timeline clip colours by row. */
    val TextClip = Color(0xFFE67300)
    /** Captions, a lighter amber than titles. */
    val CaptionClip = Color(0xFFDA9208)
    val EffectClip = Color(0xFF7E61EE)
    val FilterClip = Color(0xFFE36BBF)
    val StickerClip = Color(0xFFDCB108)
    val AudioClip = Color(0xFF2A5256)
    /** Beat marks on sound clips. */
    val Beat = Color(0xFFFFD60A)
    val AudioWave = Color(0xFF00B2C2)
    val OverlayClip = Color(0xFF2B2B2B)
    val Danger = Color(0xFFFF4D4F)
}

/**
 * What a tool works on, each with the colour its clips already have on the timeline. The colour is
 * the second layer of an icon, a tab's mark and a chosen card's ring; words stay white or grey.
 */
enum class Area(val color: Color) {
    EDIT(Color(0xFF00CAE0)),
    SOUND(Color(0xFF19B8C6)),
    TEXT(Color(0xFFFF8A1F)),
    CAPTION(Color(0xFFF0AD1F)),
    EFFECT(Color(0xFF9A82FF)),
    FILTER(Color(0xFFF07CCB)),
    STICKER(Color(0xFFEBC52A)),
    MOTION(Color(0xFF5B9DFF)),
    PERSON(Color(0xFFFF7A6B)),
    CANVAS(Color(0xFF8FA3B8)),
}

/** Surfaces from the desk up: each sheet or card is one step lighter than what it lies on. */
object Surface {
    val Desk = Color(0xFF111112)
    val Bar = Color(0xFF1A1A1C)
    val Sheet = Color(0xFF202023)
    val Card = Color(0xFF2B2B2F)
    val Field = Color(0xFF333338)
    val Line = Color(0xFF35353A)
}

/** The spaces between things. */
object Space {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
}

/** Corners, by the size of what they round. */
object Corner {
    val Chip = RoundedCornerShape(8.dp)
    val Card = RoundedCornerShape(12.dp)
    val Sheet = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    val Pill = RoundedCornerShape(percent = 50)
}

/** The interface's own face: Figtree (OFL; assets/fonts-ui/LICENSE-figtree.txt), one variable file. */
@OptIn(ExperimentalTextApi::class)
val Figtree: FontFamily = FontFamily(
    listOf(400, 500, 600, 700).map { w ->
        Font(R.font.figtree, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    },
)

object Type {
    val Title = TextStyle(color = Palette.Text, fontFamily = Figtree, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    val Body = TextStyle(color = Palette.Text, fontFamily = Figtree, fontSize = 14.sp)
    val BodyStrong = TextStyle(color = Palette.Text, fontFamily = Figtree, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    val Small = TextStyle(color = Palette.TextSecondary, fontFamily = Figtree, fontSize = 12.sp)
    val Tiny = TextStyle(color = Palette.TextSecondary, fontFamily = Figtree, fontSize = 10.sp)
    val DockLabel = TextStyle(color = Palette.Text, fontFamily = Figtree, fontSize = 11.sp, lineHeight = 12.sp, fontWeight = FontWeight.Medium)
}

@Composable
fun CapCraftTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.Accent,
            onPrimary = Palette.OnAccent,
            background = Palette.Black,
            surface = Palette.Panel,
            onSurface = Palette.Text,
            onBackground = Palette.Text,
        ),
    ) {
        CompositionLocalProvider(LocalTextStyle provides LocalTextStyle.current.copy(fontFamily = Figtree), content = content)
    }
}
