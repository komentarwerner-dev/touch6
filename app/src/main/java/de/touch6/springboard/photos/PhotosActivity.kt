package de.touch6.springboard.photos

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import de.touch6.springboard.LauncherState
import de.touch6.springboard.clock.DarkNavBar
import de.touch6.springboard.settings.Divider
import de.touch6.springboard.ui.StatusBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class PhotosActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(de.touch6.springboard.ui.barsToHide(window.context))
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        val state = LauncherState.get(this)
        setContent { de.touch6.springboard.ui.ClassicFrame(state) { PhotosApp(state) } }
    }
}

data class Photo(val id: Long, val bucket: String) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
}

data class PhotoAlbum(val name: String, val photos: List<Photo>)

private fun loadAlbums(ctx: Context): List<PhotoAlbum> {
    val all = mutableListOf<Photo>()
    ctx.contentResolver.query(
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.BUCKET_DISPLAY_NAME),
        null, null, "${MediaStore.Images.Media.DATE_TAKEN} DESC, ${MediaStore.Images.Media.DATE_ADDED} DESC",
    )?.use { c ->
        while (c.moveToNext()) all += Photo(c.getLong(0), c.getString(1) ?: "Sonstige")
    }
    if (all.isEmpty()) return emptyList()
    val camera = all.filter { it.bucket.equals("Camera", true) || it.bucket.equals("Kamera", true) }
    val others = all.groupBy { it.bucket }.filterKeys { !it.equals("Camera", true) && !it.equals("Kamera", true) }
        .map { (name, list) -> PhotoAlbum(name, list) }.sortedBy { it.name.lowercase() }
    return buildList {
        if (camera.isNotEmpty()) add(PhotoAlbum("Aufnahmen", camera))
        add(PhotoAlbum("Alle Fotos", all))
        addAll(others)
    }
}

private val thumbCache = object : LruCache<Long, ImageBitmap>(300) {}

@Composable
private fun Thumb(ctx: Context, photo: Photo, modifier: Modifier) {
    val img by produceState(thumbCache.get(photo.id), photo.id) {
        if (value == null) value = withContext(Dispatchers.IO) {
            runCatching { ctx.contentResolver.loadThumbnail(photo.uri, Size(256, 256), null).asImageBitmap() }
                .getOrNull()?.also { thumbCache.put(photo.id, it) }
        }
    }
    Box(modifier.background(Color(0xFFCCCCCC))) {
        img?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

private fun permission() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE

@Composable
private fun PhotosApp(state: LauncherState) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, permission()) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) ask.launch(permission()) }
    val albums by produceState(emptyList<PhotoAlbum>(), granted) {
        if (granted) value = withContext(Dispatchers.IO) { loadAlbums(ctx) }
    }
    var album by remember { mutableStateOf<PhotoAlbum?>(null) }
    var viewing by remember { mutableStateOf<Int?>(null) }

    val open = album
    val v = viewing
    if (open != null && v != null) {
        BackHandler { viewing = null }
        Viewer(ctx, open.photos, v, onClose = { viewing = null })
        return
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        StatusBar(showPercent = state.batteryPercent)
        if (open == null) {
            DarkNavBar("Alben")
            when {
                !granted -> Hint("Zum Anzeigen deiner Fotos braucht die App Zugriff auf deine Bilder.") { ask.launch(permission()) }
                albums.isEmpty() -> Hint("Keine Fotos vorhanden.") {}
                else -> LazyColumn(Modifier.weight(1f).fillMaxWidth().background(Color.White)) {
                    items(albums, key = { it.name }) { a ->
                        Row(Modifier.fillMaxWidth().height(78.dp).clickable { album = a }.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Thumb(ctx, a.photos.first(), Modifier.size(62.dp))
                            Spacer(Modifier.width(12.dp))
                            BasicText(a.name, Modifier.weight(1f), style = TextStyle(Color.Black, 18.sp, FontWeight.Bold),
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            BasicText("(${a.photos.size})", style = TextStyle(Color(0xFF8A8A8A), 17.sp))
                            Spacer(Modifier.width(10.dp))
                            BasicText("›", style = TextStyle(Color(0xFF9A9A9A), 24.sp))
                        }
                        Divider()
                    }
                }
            }
        } else {
            BackHandler { album = null }
            DarkNavBar(open.name, left = "Alben", onLeft = { album = null })
            LazyVerticalGrid(
                GridCells.Fixed(4),
                Modifier.weight(1f).fillMaxWidth().background(Color.White).padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                items(open.photos.size, key = { open.photos[it].id }) { i ->
                    Thumb(ctx, open.photos[i], Modifier.aspectRatio(1f).clickable { viewing = i })
                }
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(4) }) {
                    BasicText("${open.photos.size} Fotos", Modifier.fillMaxWidth().padding(14.dp),
                        style = TextStyle(Color(0xFF8A8A8A), 16.sp, FontWeight.Bold, textAlign = TextAlign.Center))
                }
            }
        }
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

@Composable
private fun Hint(text: String, onClick: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.White).clickable(onClick = onClick).padding(30.dp), contentAlignment = Alignment.Center) {
        BasicText(text, style = TextStyle(Color(0xFF6A6A6A), 16.sp, textAlign = TextAlign.Center))
    }
}

/** Vollbild: wischen zum Blättern, zwei Finger zum Zoomen, tippen blendet die Leisten aus. */
@Composable
private fun Viewer(ctx: Context, photos: List<Photo>, start: Int, onClose: () -> Unit) {
    val pager = rememberPagerState(start) { photos.size }
    var bars by remember { mutableStateOf(true) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { i ->
            ZoomImage(ctx, photos[i]) { bars = !bars }
        }
        if (bars) {
            Column(Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
                StatusBar()
                Box(Modifier.fillMaxWidth().graphicsLayer { alpha = 0.85f }) {
                    DarkNavBar("${pager.currentPage + 1} von ${photos.size}", left = "Zurück", onLeft = onClose)
                }
            }
            Column(Modifier.fillMaxWidth().align(Alignment.BottomCenter)) {
                Row(
                    Modifier.fillMaxWidth().height(46.dp)
                        .background(Brush.verticalGradient(listOf(Color(0xCC3A3A3A), Color(0xCC111111))))
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BasicText("Teilen", Modifier.clickable {
                        val uri = photos[pager.currentPage].uri
                        ctx.startActivity(Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType("image/*").putExtra(Intent.EXTRA_STREAM, uri)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Foto teilen"))
                    }.padding(8.dp), style = TextStyle(Color.White, 15.sp, FontWeight.Bold))
                    BasicText("Bearbeiten", Modifier.clickable {
                        runCatching {
                            ctx.startActivity(Intent(Intent.ACTION_EDIT).setDataAndType(photos[pager.currentPage].uri, "image/*")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
                        }
                    }.padding(8.dp), style = TextStyle(Color.White, 15.sp, FontWeight.Bold))
                }
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars).fillMaxWidth().background(Color(0xCC111111)))
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ZoomImage(ctx: Context, photo: Photo, onTap: () -> Unit) {
    val img by produceState<ImageBitmap?>(null, photo.id) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val max = ctx.resources.displayMetrics.heightPixels * 2
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, photo.uri)) { d, info, _ ->
                    val big = maxOf(info.size.width, info.size.height)
                    if (big > max) d.setTargetSize(info.size.width * max / big, info.size.height * max / big)
                }.asImageBitmap()
            }.getOrNull()
        }
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val transform = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 5f)
        offset = if (scale > 1f) offset + pan else Offset.Zero
    }
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { if (scale > 1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f },
                )
            }
            .transformable(transform, canPan = { scale > 1f }),
        contentAlignment = Alignment.Center,
    ) {
        img?.let {
            Image(it, null, Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
            }, contentScale = ContentScale.Fit)
        }
    }
}
