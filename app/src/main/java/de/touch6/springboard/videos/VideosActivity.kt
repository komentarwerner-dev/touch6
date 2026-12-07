package de.touch6.springboard.videos

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Size
import android.view.SurfaceView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import de.touch6.springboard.LauncherState
import de.touch6.springboard.clock.BarButton
import de.touch6.springboard.clock.DarkNavBar
import de.touch6.springboard.settings.ClassicSlider
import de.touch6.springboard.settings.Divider
import de.touch6.springboard.ui.StatusBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class VideosActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(de.touch6.springboard.ui.barsToHide(window.context))
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        val state = LauncherState.get(this)
        setContent { de.touch6.springboard.ui.ClassicFrame(state) { VideosApp(state) } }
    }
}

data class Video(val id: Long, val title: String, val duration: Long) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
}

private fun loadVideos(ctx: Context): List<Video> {
    val out = mutableListOf<Video>()
    ctx.contentResolver.query(
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.TITLE, MediaStore.Video.Media.DURATION),
        null, null, "${MediaStore.Video.Media.DATE_ADDED} DESC",
    )?.use { c -> while (c.moveToNext()) out += Video(c.getLong(0), c.getString(1) ?: "Video", c.getLong(2)) }
    return out
}

private fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

private fun permission() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE

@Composable
private fun VideosApp(state: LauncherState) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, permission()) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) ask.launch(permission()) }
    val videos by produceState(emptyList<Video>(), granted) { if (granted) value = withContext(Dispatchers.IO) { loadVideos(ctx) } }
    var playing by remember { mutableStateOf<Video?>(null) }

    playing?.let { v ->
        BackHandler { playing = null }
        Player(v) { playing = null }
        return
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        StatusBar(showPercent = state.batteryPercent)
        DarkNavBar("Videos")
        when {
            !granted -> BasicText("Zum Anzeigen deiner Videos braucht die App Zugriff.",
                Modifier.weight(1f).fillMaxWidth().background(Color.White).clickable { ask.launch(permission()) }.padding(30.dp),
                style = TextStyle(Color(0xFF6A6A6A), 16.sp, textAlign = TextAlign.Center))
            videos.isEmpty() -> BasicText("Keine Videos vorhanden.", Modifier.weight(1f).fillMaxWidth().background(Color.White).padding(30.dp),
                style = TextStyle(Color(0xFF6A6A6A), 16.sp, textAlign = TextAlign.Center))
            else -> LazyColumn(Modifier.weight(1f).fillMaxWidth().background(Color.White)) {
                items(videos, key = { it.id }) { v ->
                    Row(Modifier.fillMaxWidth().height(76.dp).clickable { playing = v }, verticalAlignment = Alignment.CenterVertically) {
                        VideoThumb(ctx, v, Modifier.width(112.dp).height(76.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            BasicText(v.title, style = TextStyle(Color.Black, 17.sp, FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            BasicText(fmt(v.duration), style = TextStyle(Color(0xFF7A7A7A), 14.sp))
                        }
                    }
                    Divider()
                }
            }
        }
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

@Composable
private fun VideoThumb(ctx: Context, v: Video, modifier: Modifier) {
    val img by produceState<ImageBitmap?>(null, v.id) {
        value = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.loadThumbnail(v.uri, Size(320, 220), null).asImageBitmap() }.getOrNull() }
    }
    Box(modifier.background(Color(0xFF222222))) {
        img?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/** Vollbild-Player: Tippen blendet die Bedienelemente ein und aus, Doppeltipp wechselt Füllen/Einpassen. */
@Composable
private fun Player(video: Video, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val player = remember { ExoPlayer.Builder(ctx).build().apply { setMediaItem(MediaItem.fromUri(video.uri)); prepare(); play() } }
    var isPlaying by remember { mutableStateOf(true) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(video.duration) }
    var controls by remember { mutableStateOf(true) }
    var fill by remember { mutableStateOf(false) }
    var aspect by remember { mutableStateOf(16f / 9f) }
    DisposableEffect(Unit) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(p: Boolean) { isPlaying = p }
            override fun onVideoSizeChanged(s: VideoSize) { if (s.height > 0) aspect = s.width * s.pixelWidthHeightRatio / s.height }
            override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED) onDone() }
        }
        player.addListener(l)
        onDispose { player.removeListener(l); player.release() }
    }
    LaunchedEffect(Unit) {
        while (true) { pos = player.currentPosition; if (player.duration > 0) dur = player.duration; delay(300) }
    }
    LaunchedEffect(controls, isPlaying) { if (controls && isPlaying) { delay(4000); controls = false } }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .pointerInput(Unit) { detectTapGestures(onTap = { controls = !controls }, onDoubleTap = { fill = !fill }) },
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            factory = { c -> SurfaceView(c).also { player.setVideoSurfaceView(it) } },
            modifier = if (fill) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(aspect, matchHeightConstraintsFirst = landscape),
        )
        if (controls) {
            // Oben: Fertig + Zeitleiste
            Row(
                Modifier.align(Alignment.TopCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xDD3A3A3A), Color(0xDD111111))))
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BarButton("Fertig", true, Modifier, onDone)
                val t = TextStyle(Color.White, 12.sp, FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                BasicText(fmt(pos), style = t)
                ClassicSlider(if (dur > 0) pos / dur.toFloat() else 0f, onChange = { player.seekTo((it * dur).toLong()); pos = (it * dur).toLong() },
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                BasicText("-" + fmt(dur - pos), style = t)
            }
            // Unten: Glas-Bedienfeld
            Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 30.dp)) {
                Row(
                    Modifier.width(280.dp).clip(RoundedCornerShape(10.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xCC4A4A4A), Color(0xCC151515))))
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Ctrl("−15") { player.seekTo((player.currentPosition - 15_000).coerceAtLeast(0)) }
                    Box(Modifier.size(54.dp).clickable { if (isPlaying) player.pause() else player.play() }, contentAlignment = Alignment.Center) {
                        Canvas(Modifier.size(28.dp, 32.dp)) {
                            val b = Brush.verticalGradient(listOf(Color.White, Color(0xFFBDBDBD)))
                            if (isPlaying) {
                                drawRect(b, Offset.Zero, size.copy(width = size.width * 0.36f))
                                drawRect(b, Offset(size.width * 0.64f, 0f), size.copy(width = size.width * 0.36f))
                            } else drawPath(Path().apply { moveTo(0f, 0f); lineTo(size.width, size.height / 2); lineTo(0f, size.height); close() }, b)
                        }
                    }
                    Ctrl("+15") { player.seekTo(player.currentPosition + 15_000) }
                }
            }
        }
    }
}

@Composable
private fun Ctrl(label: String, onClick: () -> Unit) {
    BasicText(label, Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onClick).padding(10.dp),
        style = TextStyle(Color.White, 17.sp, FontWeight.Bold))
}
