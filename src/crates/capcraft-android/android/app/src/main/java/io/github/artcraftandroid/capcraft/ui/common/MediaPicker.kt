package io.github.artcraftandroid.capcraft.ui.common

import io.github.artcraftandroid.capcraft.ui.tr
import androidx.compose.ui.res.stringResource
import io.github.artcraftandroid.capcraft.R
import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import io.github.artcraftandroid.capcraft.ui.Glyph
import io.github.artcraftandroid.capcraft.ui.LucideIcons
import io.github.artcraftandroid.capcraft.ui.Palette
import io.github.artcraftandroid.capcraft.ui.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import io.github.artcraftandroid.capcraft.ui.Corner
import io.github.artcraftandroid.capcraft.ui.Motion
import io.github.artcraftandroid.capcraft.ui.Space
import io.github.artcraftandroid.capcraft.ui.Surface
import io.github.artcraftandroid.capcraft.ui.press

/** What a pick may hold. */
enum class MediaKinds { VIDEO, IMAGE, BOTH }

/**
 * An open request for media: what it may hold, one or many, and where the choice goes. With
 * [onCollage], a Collage tab sits beside the first, picking two to nine photos or videos for it.
 */
class MediaRequest(
    val kinds: MediaKinds,
    val multiple: Boolean,
    val onCancel: () -> Unit,
    val onPicked: (List<Uri>) -> Unit,
    val onCollage: ((List<Uri>) -> Unit)? = null,
)

/**
 * The app's own media picker, drawn over everything while a request is open: the phone's videos
 * and photos in a grid, newest first, by album. Without leave to read them it hands over to the
 * system's picker instead.
 */
object MediaPick {
    var request by mutableStateOf<MediaRequest?>(null)

    /** The project open in the editor, whose media the picker marks as already brought in. */
    var project: String? = null

    fun open(
        kinds: MediaKinds,
        multiple: Boolean,
        onCancel: () -> Unit = {},
        onCollage: ((List<Uri>) -> Unit)? = null,
        onPicked: (List<Uri>) -> Unit,
    ) {
        request = MediaRequest(kinds, multiple, onCancel, onPicked, onCollage)
    }
}

/** A video or picture on the phone. */
private class Item(val uri: Uri, val video: Boolean, val durationMs: Long, val bucketId: Long, val bucket: String)

/** An album: its id (null for all of them), name, how many it holds, and its newest item. */
private class Album(val id: Long?, val name: String, val count: Int, val cover: Item)

private val thumbs = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}

/** The leave the picker needs: all media, or (Android 14 on) the user's own choice of it. */
private fun permissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun canRead(context: Context): Boolean = permissions().any {
    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
}

/**
 * Whether the user let the app see only the photos and videos they chose (Android 14 on): the grid
 * then holds those alone, the ones picked for earlier projects, until they choose more.
 */
private fun limited(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < 34) return false
    fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    return granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) &&
        !granted(Manifest.permission.READ_MEDIA_VIDEO) && !granted(Manifest.permission.READ_MEDIA_IMAGES)
}

/** The phone's videos and pictures, newest first. */
private fun loadMedia(context: Context): List<Item> {
    val out = ArrayList<Item>()
    val projection = arrayOf(
        MediaStore.Files.FileColumns._ID,
        MediaStore.Files.FileColumns.MEDIA_TYPE,
        MediaStore.MediaColumns.DURATION,
        MediaStore.MediaColumns.BUCKET_ID,
        MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
    )
    val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE}=? OR ${MediaStore.Files.FileColumns.MEDIA_TYPE}=?"
    val args = arrayOf(
        MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
        MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
    )
    context.contentResolver.query(
        MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL),
        projection,
        selection,
        args,
        "${MediaStore.MediaColumns.DATE_ADDED} DESC",
    )?.use { c ->
        val id = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
        val type = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
        val duration = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
        val bucketId = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
        val bucket = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
        while (c.moveToNext()) {
            val video = c.getInt(type) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
            val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            out.add(
                Item(
                    ContentUris.withAppendedId(base, c.getLong(id)),
                    video,
                    if (c.isNull(duration)) 0L else c.getLong(duration),
                    c.getLong(bucketId),
                    c.getString(bucket) ?: "",
                ),
            )
        }
    }
    return out
}

/** A length as the reference shows it on a tile: minutes and seconds, a part second counted whole. */
private fun clock(ms: Long): String {
    val s = (ms + 999) / 1000
    return "%02d:%02d".format(s / 60, s % 60)
}

/** Hosts the picker over the app; put once at the root. */
@Composable
fun MediaPickerHost() {
    val req = MediaPick.request ?: return
    val context = LocalContext.current
    var allowed by remember(req) { mutableStateOf(canRead(context)) }
    fun finish(uris: List<Uri>) {
        MediaPick.request = null
        if (uris.isEmpty()) req.onCancel() else req.onPicked(uris)
    }
    val many = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { finish(it) }
    val one = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { finish(listOfNotNull(it)) }
    val systemPicker: () -> Unit = {
        val type = when (req.kinds) {
            MediaKinds.VIDEO -> ActivityResultContracts.PickVisualMedia.VideoOnly
            MediaKinds.IMAGE -> ActivityResultContracts.PickVisualMedia.ImageOnly
            MediaKinds.BOTH -> ActivityResultContracts.PickVisualMedia.ImageAndVideo
        }
        if (req.multiple) many.launch(PickVisualMediaRequest(type)) else one.launch(PickVisualMediaRequest(type))
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        allowed = canRead(context)
        if (!allowed) systemPicker()
    }
    LaunchedEffect(req) { if (!allowed) ask.launch(permissions()) }
    if (allowed) {
        MediaPickerPage(req, onClose = { finish(emptyList()) }, onDone = ::finish) { uris ->
            MediaPick.request = null
            req.onCollage?.invoke(uris)
        }
    }
}

/**
 * The picker's page: an album menu and Videos and Photos tabs over a grid of the phone's media,
 * newest first. A tap on a tile's ring chooses it (numbered in the order chosen), and anywhere
 * else on it opens it large; the chosen line up in a tray over Add. A pick of one closes on the
 * first choice.
 */
@Composable
private fun MediaPickerPage(req: MediaRequest, onClose: () -> Unit, onDone: (List<Uri>) -> Unit, onCollage: (List<Uri>) -> Unit) {
    val context = LocalContext.current
    val tabs = when (req.kinds) {
        MediaKinds.VIDEO -> listOf("Videos")
        MediaKinds.IMAGE -> listOf("Photos")
        MediaKinds.BOTH -> listOf("Videos", "Photos")
    } + listOfNotNull("Collage".takeIf { req.onCollage != null })
    var tab by remember { mutableIntStateOf(0) }
    var album by remember { mutableStateOf<Long?>(null) }
    var albums by remember { mutableStateOf(false) }
    // read again once the user has chosen more of their media, or let the app see all of it
    var reads by remember { mutableIntStateOf(0) }
    var partial by remember { mutableStateOf(limited(context)) }
    val more = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        partial = limited(context)
        reads++
    }
    val all by produceState<List<Item>?>(null, reads) { value = withContext(Dispatchers.IO) { runCatching { loadMedia(context) }.getOrDefault(emptyList()) } }
    val chosen = remember { mutableStateListOf<Item>() }
    // what the open project holds already, marked on its tiles
    val imported = remember { MediaPick.project?.let { io.github.artcraftandroid.capcraft.engine.Media.imported(it) }.orEmpty() }
    // a tile opened large, before it is chosen
    var previewing by remember { mutableStateOf<Item?>(null) }
    BackHandler { if (albums) albums = false else onClose() }
    val videos = tabs[tab] == "Videos"
    // the Collage tab shows photos and videos together, and picks several
    val collage = tabs[tab] == "Collage"
    val multiple = req.multiple || collage
    val shown = all.orEmpty().filter { (collage || it.video == videos) && (album == null || it.bucketId == album) }

    Column(
        Modifier
            .fillMaxSize()
            .background(Surface.Desk)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).press(onClick = onClose), contentAlignment = Alignment.Center) {
                Glyph(LucideIcons.X, Palette.Text, size = 24.dp, description = stringResource(R.string.close))
            }
            // the album open, in the middle of the bar: a tap lists the others
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Row(
                    Modifier.heightIn(min = 44.dp).press { albums = !albums }.padding(horizontal = Space.m),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val name = album?.let { id -> all?.firstOrNull { it.bucketId == id }?.bucket } ?: stringResource(R.string.media_albums)
                    Text(name, style = Type.Title.copy(fontSize = 16.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(6.dp))
                    val turn by animateFloatAsState(if (albums) 180f else 0f, Motion.move(), label = "albums")
                    Glyph(LucideIcons.ChevronDown, Palette.TextSecondary, Modifier.graphicsLayer { rotationZ = turn }, size = 18.dp)
                }
            }
            Spacer(Modifier.width(48.dp))
        }
        if (tabs.size > 1) {
            Box(Modifier.padding(start = Space.l, end = Space.l, bottom = Space.s)) {
                Segments(
                    tabs.map { stringResource(if (it == "Videos") R.string.media_videos else if (it == "Photos") R.string.media_photos else R.string.ui_collage) },
                    tab,
                ) { i ->
                    if (tab != i) chosen.clear()
                    tab = i
                }
            }
        }
        if (partial) {
            Row(
                Modifier.padding(start = Space.l, end = Space.l, bottom = Space.s).fillMaxWidth().clip(Corner.Card).background(Surface.Card).padding(start = Space.m, end = Space.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.media_limited_access),
                    style = Type.Small.copy(color = Palette.TextSecondary),
                    modifier = Modifier.weight(1f).padding(vertical = Space.s),
                )
                Text(
                    stringResource(R.string.media_manage_access),
                    style = Type.Small.copy(color = Palette.Accent, fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.press { more.launch(permissions()) }.padding(horizontal = 10.dp, vertical = 14.dp),
                )
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                all == null -> CircularProgressIndicator(color = Palette.Accent, modifier = Modifier.align(Alignment.Center).size(28.dp), strokeWidth = 2.dp)
                shown.isEmpty() -> Column(Modifier.align(Alignment.Center).padding(Space.xl), horizontalAlignment = Alignment.CenterHorizontally) {
                    Glyph(if (videos) LucideIcons.Film else LucideIcons.Image, Palette.TextTertiary, size = 40.dp)
                    Spacer(Modifier.height(Space.m))
                    Text(tr(if (videos) "No videos" else "No photos"), style = Type.Body.copy(color = Palette.TextSecondary))
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(96.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 3.dp, end = 3.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    items(shown, key = { it.uri.toString() }) { item ->
                        val place = chosen.indexOf(item)
                        Tile(item, place, multiple, imported = item.uri.toString() in imported, onOpen = { previewing = item }, onPick = {
                            when {
                                !multiple -> onDone(listOf(item.uri))
                                place >= 0 -> chosen.remove(item)
                                chosen.size < (if (collage) 9 else 50) -> chosen.add(item)
                            }
                        })
                    }
                }
            }
            if (albums) {
                AlbumList(all.orEmpty().filter { collage || it.video == videos }, album) { id ->
                    album = id
                    albums = false
                }
            }
        }
        if (multiple) {
            Column(Modifier.fillMaxWidth().background(Surface.Bar)) {
                AnimatedVisibility(chosen.isNotEmpty(), enter = expandVertically(Motion.move()), exit = shrinkVertically(Motion.move())) {
                    val tray = rememberLazyListState()
                    // the one just chosen comes into sight
                    LaunchedEffect(chosen.size) { if (chosen.isNotEmpty()) tray.animateScrollToItem(chosen.size - 1) }
                    LazyRow(
                        Modifier.fillMaxWidth().height(80.dp),
                        state = tray,
                        contentPadding = PaddingValues(start = Space.l, end = Space.l, top = Space.m),
                        horizontalArrangement = Arrangement.spacedBy(Space.s),
                    ) {
                        items(chosen.toList(), key = { it.uri.toString() }) { item ->
                            Box(Modifier.size(64.dp)) {
                                Thumb(item, Modifier.align(Alignment.BottomStart).size(60.dp).clip(Corner.Chip))
                                if (item.video) {
                                    Text(clock(item.durationMs), style = shadowed(11), modifier = Modifier.align(Alignment.BottomStart).padding(start = 5.dp, bottom = 3.dp))
                                }
                                // the cross is small, its room for a finger is not
                                Box(Modifier.align(Alignment.TopEnd).size(40.dp).press { chosen.remove(item) }, contentAlignment = Alignment.TopEnd) {
                                    Box(Modifier.size(20.dp).clip(CircleShape).background(Palette.Text), contentAlignment = Alignment.Center) {
                                        Glyph(LucideIcons.X, Surface.Desk, size = 13.dp, description = "Remove")
                                    }
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s), verticalAlignment = Alignment.CenterVertically) {
                    val ready = if (collage) chosen.size >= 2 else chosen.isNotEmpty()
                    if (collage) {
                        Text(stringResource(R.string.ui_choose_2_to_9), style = Type.Small.copy(fontSize = 13.sp), modifier = Modifier.weight(1f).padding(end = Space.m))
                    }
                    BigButton(if (ready) "Add (${chosen.size})" else "Add", if (collage) Modifier else Modifier.weight(1f), enabled = ready) {
                        if (collage) onCollage(chosen.map { it.uri }) else onDone(chosen.map { it.uri })
                    }
                }
            }
        }
    }
    previewing?.let { item ->
        val place = chosen.indexOf(item)
        MediaPreview(
            item, place, multiple,
            onClose = { previewing = null },
            onPick = { if (place >= 0) chosen.remove(item) else if (chosen.size < (if (collage) 9 else 50)) chosen.add(item) },
            onAdd = {
                previewing = null
                if (!multiple) {
                    onDone(listOf(item.uri))
                } else {
                    if (place < 0 && chosen.size < (if (collage) 9 else 50)) chosen.add(item)
                    if (!collage) onDone(chosen.map { it.uri }) else if (chosen.size >= 2) onCollage(chosen.map { it.uri })
                }
            },
        )
    }
}

private fun shadowed(size: Int) = Type.Small.copy(
    color = Color.White,
    fontSize = size.sp,
    shadow = Shadow(Color(0x99000000), blurRadius = 3f),
)

/**
 * One tile: the picture, its length for a video, and a ring that fills with its number when chosen.
 * The ring chooses it; anywhere else opens it large first, as the reference's picker does.
 */
@Composable
private fun Tile(item: Item, place: Int, multiple: Boolean, imported: Boolean, onOpen: () -> Unit, onPick: () -> Unit) {
    val picked = place >= 0
    // a chosen picture draws in a little inside a ring, so it stands out over any colours
    val inset by animateDpAsState(if (picked) 5.dp else 0.dp, Motion.touch(), label = "inset")
    Box(
        Modifier.fillMaxWidth().aspectRatio(1f).semantics { selected = picked }.press(onClick = onOpen)
            .then(if (picked) Modifier.clip(RoundedCornerShape(10.dp)).background(Palette.Accent.copy(alpha = 0.3f)).border(2.dp, Palette.Accent, RoundedCornerShape(10.dp)) else Modifier),
    ) {
        Thumb(item, Modifier.fillMaxSize().padding(inset.coerceAtLeast(0.dp)).clip(RoundedCornerShape(6.dp)))
        // already in the project
        if (imported) {
            Text(
                tr("Imported"),
                style = Type.Small.copy(color = Color.White, fontSize = 10.sp),
                maxLines = 1,
                modifier = Modifier.align(Alignment.TopStart).padding(7.dp).clip(RoundedCornerShape(5.dp))
                    .background(Color(0xB3000000)).padding(horizontal = 5.dp, vertical = 2.dp),
            )
        }
        if (item.video) {
            Text(clock(item.durationMs), style = shadowed(12), modifier = Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 6.dp))
        }
        // the ring, with room round it for a thumb
        Box(
            Modifier.align(Alignment.TopEnd).size(44.dp).press(tick = true, label = stringResource(R.string.inicio_choose), role = if (multiple) Role.Checkbox else Role.Button, onClick = onPick),
            contentAlignment = Alignment.Center,
        ) { ChoiceMark(place) }
    }
}

/**
 * A picture or video of the phone's, large over the picker: a photo shown whole, a video playing
 * (the media volume is the phone's). The ring at the top chooses it, Add takes what is chosen.
 */
@Composable
private fun MediaPreview(item: Item, place: Int, multiple: Boolean, onClose: () -> Unit, onPick: () -> Unit, onAdd: () -> Unit) {
    val context = LocalContext.current
    androidx.activity.compose.BackHandler(onBack = onClose)
    val picture by produceState<android.graphics.Bitmap?>(null, item.uri) {
        value = withContext(Dispatchers.IO) { runCatching { context.contentResolver.loadThumbnail(item.uri, Size(1080, 1920), null) }.getOrNull() }
    }
    Box(Modifier.fillMaxSize().background(Color.Black).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}) {
        if (item.video) {
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { ctx ->
                    android.widget.VideoView(ctx).apply {
                        setVideoURI(item.uri)
                        setOnPreparedListener { player -> player.isLooping = true; start() }
                    }
                },
                onRelease = { it.stopPlayback() },
                modifier = Modifier.align(Alignment.Center).fillMaxWidth(),
            )
        } else {
            picture?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
        }
        Row(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).press(onClick = onClose), contentAlignment = Alignment.Center) {
                Glyph(LucideIcons.ChevronLeft, Color.White, size = 26.dp, description = stringResource(R.string.ui_back))
            }
            Spacer(Modifier.weight(1f))
            if (multiple) {
                Box(Modifier.size(48.dp).press(tick = true, label = stringResource(R.string.inicio_choose), role = Role.Checkbox, onClick = onPick), contentAlignment = Alignment.Center) {
                    ChoiceMark(place)
                }
            }
        }
        BigButton(
            stringResource(R.string.ui_add),
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(Space.l).fillMaxWidth(),
            onClick = onAdd,
        )
    }
}

/** A thumbnail from the phone's media store, kept in memory once made. */
@Composable
private fun Thumb(item: Item, modifier: Modifier) {
    val context = LocalContext.current
    val key = item.uri.toString()
    val picture by produceState(thumbs.get(key), key) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.loadThumbnail(item.uri, Size(240, 240), null) }.getOrNull()?.also { thumbs.put(key, it) }
            }
        }
    }
    Box(modifier.background(Surface.Card)) {
        picture?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}

/** The albums of [items], all of them first, as a list over the grid. */
@Composable
private fun AlbumList(items: List<Item>, current: Long?, onChoose: (Long?) -> Unit) {
    val list = remember(items) {
        val groups = items.groupBy { it.bucketId }
        buildList {
            items.firstOrNull()?.let { add(Album(null, "Recents", items.size, it)) }
            groups.forEach { (id, group) -> add(Album(id, group.first().bucket.ifEmpty { "Other" }, group.size, group.first())) }
        }
    }
    LazyColumn(Modifier.fillMaxSize().background(Surface.Desk)) {
        items(list, key = { it.id ?: -1L }) { a ->
            Row(
                Modifier.fillMaxWidth().press { onChoose(a.id) }.padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Thumb(a.cover, Modifier.size(60.dp).clip(Corner.Chip))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr(a.name), style = Type.BodyStrong.copy(fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${a.count}", style = Type.Small.copy(color = Palette.TextSecondary, fontSize = 12.sp))
                }
                if (a.id == current) Glyph(LucideIcons.Check, Palette.Accent, size = 20.dp)
            }
        }
    }
}
