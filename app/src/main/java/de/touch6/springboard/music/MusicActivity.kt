package de.touch6.springboard.music

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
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
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import de.touch6.springboard.LauncherState
import de.touch6.springboard.clock.BarButton
import de.touch6.springboard.clock.DarkNavBar
import de.touch6.springboard.settings.ClassicSlider
import de.touch6.springboard.settings.Divider
import de.touch6.springboard.ui.StatusBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs

class MusicActivity : ComponentActivity() {
    private var controller by mutableStateOf<MediaController?>(null)
    private var openNowPlaying by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideBars()
        openNowPlaying = intent.getBooleanExtra("nowPlaying", false)
        val state = LauncherState.get(this)
        setContent {
            de.touch6.springboard.ui.ClassicFrame(state) {
                MusicApp(state, controller, openNowPlaying) { openNowPlaying = it }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("nowPlaying", false)) openNowPlaying = true
    }

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        future.addListener({ controller = runCatching { future.get() }.getOrNull() }, ContextCompat.getMainExecutor(this))
    }

    override fun onStop() {
        controller?.release()
        controller = null
        super.onStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    private fun hideBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(de.touch6.springboard.ui.barsToHide(window.context))
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}

/** Beobachtbarer Zustand des Players. */
private class PlayerState {
    var playing by mutableStateOf(false)
    var item by mutableStateOf<MediaItem?>(null)
    var duration by mutableLongStateOf(0L)
    var position by mutableLongStateOf(0L)
    var shuffle by mutableStateOf(false)
    var repeat by mutableIntStateOf(Player.REPEAT_MODE_OFF)
}

@Composable
private fun rememberPlayerState(controller: MediaController?): PlayerState {
    val s = remember { PlayerState() }
    DisposableEffect(controller) {
        if (controller == null) return@DisposableEffect onDispose { }
        fun sync() {
            s.playing = controller.isPlaying
            s.item = controller.currentMediaItem
            s.duration = controller.duration.coerceAtLeast(0)
            s.position = controller.currentPosition
            s.shuffle = controller.shuffleModeEnabled
            s.repeat = controller.repeatMode
        }
        sync()
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = sync()
        }
        controller.addListener(listener)
        onDispose { controller.removeListener(listener) }
    }
    LaunchedEffect(controller, s.playing) {
        while (controller != null && s.playing) {
            s.position = controller.currentPosition
            s.duration = controller.duration.coerceAtLeast(0)
            delay(400)
        }
    }
    return s
}

private enum class Tab(val title: String) { ARTISTS("Interpreten"), SONGS("Titel"), ALBUMS("Alben") }

private sealed interface Page {
    data object Root : Page
    data class ArtistAlbums(val artist: String, val albums: List<Album>) : Page
    data class AlbumSongs(val album: Album) : Page
}

private fun permission() =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

@Composable
private fun MusicApp(state: LauncherState, controller: MediaController?, nowPlayingRequested: Boolean, setNowPlaying: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, permission()) == PackageManager.PERMISSION_GRANTED)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) ask.launch(permission()) }

    val library by produceState(Library.EMPTY, granted) {
        if (granted) value = withContext(Dispatchers.IO) { MusicLibrary.load(ctx) }
    }
    val player = rememberPlayerState(controller)
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    fun play(songs: List<Song>, index: Int, shuffle: Boolean = false) {
        val c = controller ?: return
        c.shuffleModeEnabled = shuffle
        c.setMediaItems(songs.map { it.toMediaItem() }, index, 0)
        c.prepare()
        c.play()
        setNowPlaying(true)
    }

    if (landscape && library.albums.isNotEmpty()) {
        CoverFlow(library.albums, player) { album -> play(album.songs, 0) }
        return
    }

    if (nowPlayingRequested && player.item != null) {
        BackHandler { setNowPlaying(false) }
        NowPlaying(controller, player, onBack = { setNowPlaying(false) })
        return
    }

    var tab by remember { mutableStateOf(Tab.SONGS) }
    var page by remember { mutableStateOf<Page>(Page.Root) }
    BackHandler(enabled = page != Page.Root) {
        page = when (val p = page) {
            is Page.AlbumSongs -> library.artists.firstOrNull { it.first == p.album.artist }
                ?.takeIf { tab == Tab.ARTISTS }?.let { Page.ArtistAlbums(it.first, it.second) } ?: Page.Root
            else -> Page.Root
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        StatusBar(showPercent = state.batteryPercent)
        val title = when (val p = page) {
            Page.Root -> tab.title
            is Page.ArtistAlbums -> p.artist
            is Page.AlbumSongs -> p.album.title
        }
        DarkNavBar(
            title,
            left = if (page != Page.Root) "Zurück" else null,
            onLeft = { page = Page.Root },
            right = if (player.item != null) "Sie hören" else null,
            rightBlue = true,
            onRight = { setNowPlaying(true) },
        )
        Box(Modifier.weight(1f).fillMaxWidth().background(Color.White)) {
            when {
                !granted -> Message("Zum Abspielen braucht die App Zugriff auf deine Musik.", "Erlauben") { ask.launch(permission()) }
                library.songs.isEmpty() -> Message("Keine Musik gefunden. Kopiere Musikdateien in den Ordner „Music“ auf dem Gerät.", null) {}
                else -> when (val p = page) {
                    is Page.AlbumSongs -> AlbumSongList(p.album, player) { i -> play(p.album.songs, i) }
                    is Page.ArtistAlbums -> AlbumList(p.albums) { page = Page.AlbumSongs(it) }
                    Page.Root -> when (tab) {
                        Tab.SONGS -> SongList(library.songs, player, onShuffle = { play(library.songs.shuffled(), 0, shuffle = true) }) { i ->
                            play(library.songs, i)
                        }
                        Tab.ALBUMS -> AlbumList(library.albums) { page = Page.AlbumSongs(it) }
                        Tab.ARTISTS -> ArtistList(library.artists) { (name, albums) ->
                            page = if (albums.size == 1) Page.AlbumSongs(albums.first()) else Page.ArtistAlbums(name, albums)
                        }
                    }
                }
            }
        }
        MusicTabBar(tab) { tab = it; page = Page.Root }
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

@Composable
private fun Message(text: String, button: String?, onClick: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        BasicText(text, style = TextStyle(Color(0xFF6A6A6A), 17.sp, textAlign = TextAlign.Center))
        if (button != null) {
            Spacer(Modifier.height(20.dp))
            BarButton(button, true, Modifier, onClick)
        }
    }
}

private val titleStyle = TextStyle(Color.Black, 17.sp, FontWeight.Bold)
private val subStyle = TextStyle(Color(0xFF7A7A7A), 13.sp)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SongList(songs: List<Song>, player: PlayerState, onShuffle: () -> Unit, onPlay: (Int) -> Unit) {
    val groups = remember(songs) { songs.withIndex().groupBy { indexLetter(it.value.title) } }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().height(52.dp).clickable(onClick = onShuffle).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                BasicText("Alle zufällig wiedergeben", Modifier.weight(1f), style = titleStyle)
                ShuffleGlyph(Color(0xFF385487))
            }
            Divider()
        }
        groups.forEach { (letter, list) ->
            stickyHeader { SectionHeader(letter) }
            items(list, key = { it.value.id }) { (i, song) ->
                SongRow(song.title, "${song.artist} – ${song.album}", playing = player.item?.mediaId == song.id.toString()) { onPlay(i) }
            }
        }
    }
}

@Composable
private fun AlbumSongList(album: Album, player: PlayerState, onPlay: (Int) -> Unit) {
    val ctx = LocalContext.current
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(
                Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xFFE8E8E8), Color(0xFFCFCFCF)))).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AlbumArt(ctx, album.id, Modifier.size(110.dp))
                Spacer(Modifier.width(14.dp))
                Column {
                    BasicText(album.artist, style = titleStyle.copy(fontSize = 15.sp))
                    BasicText(album.title, style = titleStyle)
                    val min = album.songs.sumOf { it.duration } / 60_000
                    BasicText("${album.songs.size} Titel, $min Min.", style = subStyle)
                }
            }
            Divider()
        }
        items(album.songs.size) { i ->
            val s = album.songs[i]
            Row(
                Modifier.fillMaxWidth().height(46.dp)
                    .background(if (i % 2 == 0) Color.White else Color(0xFFF2F4F7))
                    .clickable { onPlay(i) }.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val playing = player.item?.mediaId == s.id.toString()
                Box(Modifier.width(28.dp)) {
                    if (playing) PlayGlyph(Color(0xFF385487), Modifier.size(12.dp))
                    else BasicText(if (s.track > 0) s.track.toString() else "${i + 1}", style = subStyle.copy(fontWeight = FontWeight.Bold))
                }
                BasicText(s.title, Modifier.weight(1f), style = titleStyle.copy(fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicText(formatTime(s.duration), style = subStyle)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumList(albums: List<Album>, onOpen: (Album) -> Unit) {
    val ctx = LocalContext.current
    LazyColumn(Modifier.fillMaxSize()) {
        items(albums, key = { it.id }) { a ->
            Row(Modifier.fillMaxWidth().height(64.dp).clickable { onOpen(a) }, verticalAlignment = Alignment.CenterVertically) {
                AlbumArt(ctx, a.id, Modifier.size(64.dp))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    BasicText(a.title, style = titleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicText(a.artist, style = subStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Divider()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ArtistList(artists: List<Pair<String, List<Album>>>, onOpen: (Pair<String, List<Album>>) -> Unit) {
    val groups = remember(artists) { artists.groupBy { indexLetter(it.first) } }
    LazyColumn(Modifier.fillMaxSize()) {
        groups.forEach { (letter, list) ->
            stickyHeader { SectionHeader(letter) }
            items(list, key = { it.first }) { a ->
                val count = a.second.sumOf { it.songs.size }
                SongRow(a.first, "${a.second.size} ${if (a.second.size == 1) "Album" else "Alben"}, $count Titel", false) { onOpen(a) }
            }
        }
    }
}

private fun indexLetter(s: String): String {
    val c = s.trim().firstOrNull()?.uppercaseChar() ?: '#'
    return when {
        c in 'A'..'Z' -> c.toString()
        c == 'Ä' -> "A"; c == 'Ö' -> "O"; c == 'Ü' -> "U"
        else -> "#"
    }
}

@Composable
private fun SectionHeader(letter: String) {
    Box(
        Modifier.fillMaxWidth().height(23.dp)
            .background(Brush.verticalGradient(listOf(Color(0xFFA5B1BA), Color(0xFFB9C3CA))))
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicText(letter, style = TextStyle(Color.White, 17.sp, FontWeight.Bold, shadow = Shadow(Color.Black.copy(0.4f), Offset(0f, 2f), 0f)))
    }
}

@Composable
private fun SongRow(title: String, subtitle: String, playing: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(54.dp).background(Color.White).clickable(onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (playing) { PlayGlyph(Color(0xFF385487), Modifier.size(12.dp)); Spacer(Modifier.width(8.dp)) }
        Column(Modifier.weight(1f)) {
            BasicText(title, style = titleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(subtitle, style = subStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    Divider()
}

@Composable
private fun rememberArt(ctx: Context, albumId: Long, px: Int): ImageBitmap? {
    val art by produceState<ImageBitmap?>(null, albumId, px) {
        value = withContext(Dispatchers.IO) { MusicLibrary.art(ctx, albumId, px)?.asImageBitmap() }
    }
    return art
}

@Composable
private fun AlbumArt(ctx: Context, albumId: Long, modifier: Modifier, px: Int = 256) {
    val art = rememberArt(ctx, albumId, px)
    Box(modifier.background(Brush.verticalGradient(listOf(Color(0xFF9A9A9A), Color(0xFF5A5A5A)))), contentAlignment = Alignment.Center) {
        if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else NoteGlyph(Color.White.copy(alpha = 0.7f), Modifier.fillMaxSize(0.45f))
    }
}

private fun formatTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}

// ---------------- Sie hören ----------------

@Composable
private fun NowPlaying(controller: MediaController?, player: PlayerState, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val meta = player.item?.mediaMetadata
    val albumId = meta?.extras?.getLong("albumId") ?: -1L
    var showScrubber by remember { mutableStateOf(true) }
    val audio = remember { ctx.getSystemService(AudioManager::class.java) }
    val maxVol = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }
    var volume by remember { mutableFloatStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC) / maxVol.toFloat()) }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        StatusBar()
        // Kopfzeile mit Interpret / Titel / Album
        Box(
            Modifier.fillMaxWidth().height(52.dp)
                .background(Brush.verticalGradient(listOf(Color(0xFF3A3A3A), Color(0xFF151515))))
        ) {
            BarButton("Musik", false, Modifier.align(Alignment.CenterStart).padding(start = 6.dp), onBack)
            Column(Modifier.align(Alignment.Center).padding(horizontal = 84.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val small = TextStyle(Color(0xFFB0B0B0), 12.sp, FontWeight.Bold, textAlign = TextAlign.Center)
                BasicText(meta?.artist?.toString() ?: "", style = small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicText(meta?.title?.toString() ?: "", style = small.copy(color = Color.White, fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicText(meta?.albumTitle?.toString() ?: "", style = small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        // Cover, Tippen blendet die Leiste mit Zeitachse ein/aus
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clickable { showScrubber = !showScrubber }) {
            AlbumArt(ctx, albumId, Modifier.fillMaxSize(), px = 900)
            if (showScrubber) {
                Column(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val t = TextStyle(Color.White, 12.sp, FontWeight.Bold)
                        BasicText(formatTime(player.position), style = t)
                        ClassicSlider(
                            if (player.duration > 0) player.position / player.duration.toFloat() else 0f,
                            onChange = { f -> controller?.seekTo((f * player.duration).toLong()); player.position = (f * player.duration).toLong() },
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                        )
                        BasicText("-" + formatTime(player.duration - player.position), style = t)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        val repeatLabel = when (player.repeat) {
                            Player.REPEAT_MODE_ONE -> "Wiederholen: 1"
                            Player.REPEAT_MODE_ALL -> "Wiederholen: Alle"
                            else -> "Wiederholen: Aus"
                        }
                        ToggleText(repeatLabel, player.repeat != Player.REPEAT_MODE_OFF) {
                            controller?.repeatMode = when (player.repeat) {
                                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                                else -> Player.REPEAT_MODE_OFF
                            }
                        }
                        ToggleText(if (player.shuffle) "Zufall: Ein" else "Zufall: Aus", player.shuffle) {
                            controller?.shuffleModeEnabled = !player.shuffle
                        }
                    }
                }
            }
        }
        // Bedienfeld
        Column(
            Modifier.weight(1f).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color(0xFF4A4C50), Color(0xFF26272A), Color(0xFF161618))))
                .drawBehind { drawLine(Color.White.copy(0.25f), Offset(0f, 1f), Offset(size.width, 1f), 2f) }
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.SpaceEvenly,
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                ControlButton(Modifier.size(64.dp), onClick = {
                    if ((controller?.currentPosition ?: 0) > 3000) controller?.seekTo(0) else controller?.seekToPreviousMediaItem()
                }) { SkipGlyph(forward = false, Modifier.size(38.dp, 26.dp)) }
                ControlButton(Modifier.size(76.dp), onClick = {
                    if (player.playing) controller?.pause() else controller?.play()
                }) { if (player.playing) PauseGlyph(Modifier.size(30.dp, 34.dp)) else PlayGlyph(Color.White, Modifier.size(32.dp, 36.dp)) }
                ControlButton(Modifier.size(64.dp), onClick = { controller?.seekToNextMediaItem() }) {
                    SkipGlyph(forward = true, Modifier.size(38.dp, 26.dp))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                SpeakerGlyph(small = true)
                ClassicSlider(volume, onChange = {
                    volume = it
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(it * maxVol), 0)
                }, modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
                SpeakerGlyph(small = false)
            }
        }
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars).fillMaxWidth().background(Color(0xFF161618)))
    }
}

@Composable
private fun ToggleText(text: String, on: Boolean, onClick: () -> Unit) {
    BasicText(
        text,
        Modifier.clip(RoundedCornerShape(4.dp)).clickable(onClick = onClick).padding(6.dp),
        style = TextStyle(if (on) Color(0xFF7FC4FF) else Color.White, 13.sp, FontWeight.Bold),
    )
}

@Composable
private fun ControlButton(modifier: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClick), contentAlignment = Alignment.Center) { content() }
}

// ---------------- Symbole ----------------

private val glyphBrush = Brush.verticalGradient(listOf(Color.White, Color(0xFFBDBDBD)))

@Composable
private fun PlayGlyph(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val p = Path().apply { moveTo(0f, 0f); lineTo(size.width, size.height / 2); lineTo(0f, size.height); close() }
        if (color == Color.White) drawPath(p, glyphBrush) else drawPath(p, color)
    }
}

@Composable
private fun PauseGlyph(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width * 0.36f
        drawRect(glyphBrush, Offset.Zero, androidx.compose.ui.geometry.Size(w, size.height))
        drawRect(glyphBrush, Offset(size.width - w, 0f), androidx.compose.ui.geometry.Size(w, size.height))
    }
}

@Composable
private fun SkipGlyph(forward: Boolean, modifier: Modifier) {
    Canvas(modifier.graphicsLayer { if (!forward) scaleX = -1f }) {
        val h = size.height
        val w = size.width * 0.42f
        for (i in 0..1) {
            val x = i * w
            drawPath(Path().apply { moveTo(x, 0f); lineTo(x + w, h / 2); lineTo(x, h); close() }, glyphBrush)
        }
        drawRect(glyphBrush, Offset(2 * w, 0f), androidx.compose.ui.geometry.Size(size.width * 0.12f, h))
    }
}

@Composable
private fun SpeakerGlyph(small: Boolean) {
    Canvas(Modifier.size(if (small) 14.dp else 22.dp, 16.dp)) {
        val h = size.height
        drawRect(Color(0xFFBBBBBB), Offset(0f, h * 0.32f), androidx.compose.ui.geometry.Size(h * 0.3f, h * 0.36f))
        drawPath(Path().apply { moveTo(h * 0.25f, h * 0.32f); lineTo(h * 0.65f, 0f); lineTo(h * 0.65f, h); lineTo(h * 0.25f, h * 0.68f); close() }, Color(0xFFBBBBBB))
        if (!small) {
            drawArc(Color(0xFFBBBBBB), -45f, 90f, false, Offset(h * 0.35f, h * 0.15f), androidx.compose.ui.geometry.Size(h * 0.7f, h * 0.7f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(h * 0.1f))
        }
    }
}

@Composable
private fun NoteGlyph(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        drawOval(color, Offset(w * 0.1f, h * 0.68f), androidx.compose.ui.geometry.Size(w * 0.34f, h * 0.24f))
        drawOval(color, Offset(w * 0.56f, h * 0.58f), androidx.compose.ui.geometry.Size(w * 0.34f, h * 0.24f))
        drawRect(color, Offset(w * 0.38f, h * 0.12f), androidx.compose.ui.geometry.Size(w * 0.06f, h * 0.68f))
        drawRect(color, Offset(w * 0.84f, h * 0.04f), androidx.compose.ui.geometry.Size(w * 0.06f, h * 0.66f))
        drawPath(Path().apply {
            moveTo(w * 0.38f, h * 0.12f); lineTo(w * 0.9f, h * 0.02f); lineTo(w * 0.9f, h * 0.16f); lineTo(w * 0.38f, h * 0.26f); close()
        }, color)
    }
}

@Composable
private fun ShuffleGlyph(color: Color) {
    Canvas(Modifier.size(22.dp, 16.dp)) {
        val s = androidx.compose.ui.graphics.drawscope.Stroke(2.2.dp.toPx())
        drawPath(Path().apply { moveTo(0f, size.height * 0.2f); cubicTo(size.width * 0.5f, size.height * 0.2f, size.width * 0.5f, size.height * 0.8f, size.width, size.height * 0.8f) }, color, style = s)
        drawPath(Path().apply { moveTo(0f, size.height * 0.8f); cubicTo(size.width * 0.5f, size.height * 0.8f, size.width * 0.5f, size.height * 0.2f, size.width, size.height * 0.2f) }, color, style = s)
    }
}

// ---------------- Tabs ----------------

@Composable
private fun MusicTabBar(selected: Tab, onSelect: (Tab) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(52.dp)
            .background(Brush.verticalGradient(listOf(Color(0xFF3A3A3A), Color(0xFF141414), Color(0xFF060606))))
            .padding(3.dp)
    ) {
        Tab.entries.forEach { t ->
            val sel = t == selected
            Column(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(4.dp))
                    .background(if (sel) Color.White.copy(alpha = 0.13f) else Color.Transparent)
                    .clickable { onSelect(t) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                val tint = if (sel) Color(0xFF5DB2FF) else Color(0xFF8A8A8A)
                Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) {
                    when (t) {
                        Tab.SONGS -> NoteGlyph(tint, Modifier.fillMaxSize())
                        Tab.ALBUMS -> Canvas(Modifier.fillMaxSize(0.85f)) {
                            drawRect(tint, style = androidx.compose.ui.graphics.drawscope.Stroke(2.5.dp.toPx()))
                            drawCircle(tint, size.minDimension * 0.28f)
                        }
                        Tab.ARTISTS -> Canvas(Modifier.fillMaxSize(0.85f)) {
                            drawCircle(tint, size.minDimension * 0.22f, Offset(size.width / 2, size.height * 0.3f))
                            drawOval(tint, Offset(size.width * 0.15f, size.height * 0.58f), androidx.compose.ui.geometry.Size(size.width * 0.7f, size.height * 0.5f))
                        }
                    }
                }
                BasicText(t.title, style = TextStyle(if (sel) Color.White else Color(0xFF9A9A9A), 10.sp, FontWeight.Bold))
            }
        }
    }
}

// ---------------- Coverflow (Querformat) ----------------

@Composable
private fun CoverFlow(albums: List<Album>, player: PlayerState, onPlay: (Album) -> Unit) {
    val ctx = LocalContext.current
    val currentAlbum = player.item?.mediaMetadata?.extras?.getLong("albumId")
    val start = albums.indexOfFirst { it.id == currentAlbum }.coerceAtLeast(0)
    val pager = rememberPagerState(start) { albums.size }
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF202020), Color.Black)))) {
        val cover = maxHeight * 0.55f
        HorizontalPager(
            state = pager,
            pageSize = PageSize.Fixed(cover * 0.55f),
            contentPadding = PaddingValues(horizontal = (maxWidth - cover * 0.55f) / 2),
            beyondViewportPageCount = 6,
            modifier = Modifier.fillMaxWidth().align(Alignment.Center).padding(bottom = 40.dp),
        ) { i ->
            val offset = (pager.currentPage - i) + pager.currentPageOffsetFraction
            val clamped = offset.coerceIn(-1f, 1f)
            Column(
                Modifier
                    .width(cover * 0.55f)
                    .graphicsLayer {
                        cameraDistance = 14f * density
                        rotationY = clamped * -62f
                        val center = 1f - abs(clamped)
                        scaleX = 0.82f + 0.18f * center
                        scaleY = 0.82f + 0.18f * center
                        translationX = clamped * size.width * 0.15f
                    }
                    .clickable { if (i == pager.currentPage) onPlay(albums[i]) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(cover)) { AlbumArt(ctx, albums[i].id, Modifier.fillMaxSize(), px = 512) }
                // Spiegelung
                Box(
                    Modifier.size(cover, cover * 0.35f)
                        .graphicsLayer { scaleY = -1f; alpha = 0.35f; compositingStrategy = CompositingStrategy.Offscreen }
                        .drawBehind { }
                ) {
                    Box(Modifier.size(cover).graphicsLayer { translationY = -size.height * 0.65f }) {
                        AlbumArt(ctx, albums[i].id, Modifier.fillMaxSize(), px = 512)
                    }
                    Box(Modifier.fillMaxSize().drawBehind {
                        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 0f, size.height), blendMode = BlendMode.DstIn)
                    })
                }
            }
        }
        val a = albums.getOrNull(pager.currentPage)
        if (a != null) {
            Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                BasicText(a.title, style = TextStyle(Color.White, 17.sp, FontWeight.Bold))
                BasicText(a.artist, style = TextStyle(Color(0xFFAAAAAA), 14.sp))
            }
        }
    }
}
