package de.touch6.springboard.memos

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin

class VoiceMemosActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(de.touch6.springboard.ui.barsToHide(window.context))
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        val state = LauncherState.get(this)
        setContent { de.touch6.springboard.ui.ClassicFrame(state) { MemosApp(state) } }
    }
}

private const val FOLDER = "Recordings/Sprachmemos/"

data class Memo(val id: Long, val name: String, val date: Long, val duration: Long) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
}

private fun loadMemos(ctx: Context): List<Memo> {
    val out = mutableListOf<Memo>()
    ctx.contentResolver.query(
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.Media.DURATION),
        "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?", arrayOf("$FOLDER%"),
        "${MediaStore.Audio.Media.DATE_ADDED} DESC",
    )?.use { c -> while (c.moveToNext()) out += Memo(c.getLong(0), c.getString(1) ?: "Memo", c.getLong(2) * 1000, c.getLong(3)) }
    return out
}

/** Aufnahme in eine temporäre Datei; danach in "Recordings/Sprachmemos" ablegen. */
private class MemoRecorder(private val ctx: Context) {
    private var rec: MediaRecorder? = null
    private var file: File? = null

    fun start() {
        val f = File(ctx.cacheDir, "memo.m4a")
        file = f
        rec = MediaRecorder(ctx).apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioEncodingBitRate(128_000)
            setAudioSamplingRate(44_100)
            setOutputFile(f)
            prepare(); start()
        }
    }

    fun level(): Float = (rec?.maxAmplitude ?: 0).let { a -> if (a <= 0) 0f else ((20 * log10(a / 32767.0) + 50) / 50).toFloat().coerceIn(0f, 1f) }

    fun stop(): Boolean {
        val r = rec ?: return false
        rec = null
        runCatching { r.stop() }.onFailure { r.release(); return false }
        r.release()
        val f = file ?: return false
        val name = "Memo " + SimpleDateFormat("dd.MM.yyyy HH.mm", Locale.GERMANY).format(Date()) + ".m4a"
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
            put(MediaStore.Audio.Media.RELATIVE_PATH, FOLDER)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = ctx.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        ctx.contentResolver.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
        ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        f.delete()
        return true
    }

    fun release() { runCatching { rec?.stop() }; rec?.release(); rec = null }
}

@Composable
private fun MemosApp(state: LauncherState) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.RECORD_AUDIO) }

    val recorder = remember { MemoRecorder(ctx) }
    DisposableEffect(Unit) { onDispose { recorder.release() } }
    var recording by remember { mutableStateOf(false) }
    var start by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(0L) }
    var level by remember { mutableFloatStateOf(0f) }
    var showList by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(recording) {
        while (recording) {
            // Nadel weich nachführen
            level += (recorder.level() - level) * 0.35f
            now = System.currentTimeMillis()
            delay(50)
        }
        level = 0f
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        StatusBar(showPercent = state.batteryPercent)
        if (showList) {
            BackHandler { showList = false }
            DarkNavBar("Sprachmemos", left = "Fertig", onLeft = { showList = false })
            MemoList(reload)
        } else {
            // Bühne mit Mikrofon
            Box(
                Modifier.weight(1f).fillMaxWidth()
                    .background(Brush.radialGradient(listOf(Color(0xFF4A4A4A), Color(0xFF151515), Color.Black))),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(200.dp, 330.dp)) { drawMicrophone() }
                if (recording) {
                    val s = (now - start) / 1000
                    BasicText("● ${"%02d:%02d".format(s / 60, s % 60)}", Modifier.align(Alignment.TopCenter).padding(top = 18.dp),
                        style = TextStyle(Color(0xFFFF4A3A), 20.sp, FontWeight.Bold))
                }
            }
            // Bedienleiste mit VU-Meter
            Row(
                Modifier.fillMaxWidth().height(120.dp)
                    .background(Brush.verticalGradient(listOf(Color(0xFF6A6C70), Color(0xFF3A3B3E), Color(0xFF232426))))
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                // Aufnahme-Knopf
                Box(
                    Modifier.size(56.dp).clip(CircleShape)
                        .background(Brush.verticalGradient(listOf(Color(0xFFE0E0E0), Color(0xFF9A9A9A))))
                        .border(1.dp, Color(0xFF333333), CircleShape)
                        .clickable {
                            if (!granted) { ask.launch(Manifest.permission.RECORD_AUDIO); return@clickable }
                            if (recording) {
                                recording = false
                                if (recorder.stop()) reload++
                            } else {
                                runCatching { recorder.start(); start = System.currentTimeMillis(); recording = true }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(if (recording) 20.dp else 26.dp)
                            .clip(if (recording) RoundedCornerShape(3.dp) else CircleShape)
                            .background(Brush.verticalGradient(listOf(Color(0xFFFF6B5B), Color(0xFFB8150A))))
                    )
                }
                Canvas(Modifier.size(150.dp, 92.dp)) { drawVuMeter(level) }
                // Listen-Knopf
                Box(
                    Modifier.size(56.dp).clip(CircleShape)
                        .background(Brush.verticalGradient(listOf(Color(0xFFE0E0E0), Color(0xFF9A9A9A))))
                        .border(1.dp, Color(0xFF333333), CircleShape)
                        .clickable(enabled = !recording) { showList = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(24.dp, 18.dp)) {
                        for (i in 0..2) {
                            val y = size.height * (0.15f + i * 0.35f)
                            drawCircle(Color(0xFF333333), 2.dp.toPx(), Offset(2.dp.toPx(), y))
                            drawLine(Color(0xFF333333), Offset(7.dp.toPx(), y), Offset(size.width, y), 2.5.dp.toPx(), StrokeCap.Round)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars).fillMaxWidth().background(Color(0xFF232426)))
    }
}

/** Chrom-Mikrofon mit Gitterkorb auf einem Ständer. */
private fun DrawScope.drawMicrophone() {
    val w = size.width; val h = size.height
    val chrome = Brush.horizontalGradient(listOf(Color(0xFF6A6A6A), Color(0xFFF2F2F2), Color(0xFFB5B5B5), Color(0xFF5A5A5A)))
    // Korb
    val headW = w * 0.62f; val headH = h * 0.5f
    val left = (w - headW) / 2
    drawRoundRect(chrome, Offset(left, 0f), Size(headW, headH), CornerRadius(headW / 2))
    // Gitter
    val grid = Color.Black.copy(alpha = 0.35f)
    var y = headW * 0.25f
    while (y < headH - headW * 0.2f) { drawLine(grid, Offset(left + 6f, y), Offset(left + headW - 6f, y), 2f); y += 9f }
    var x = left + 10f
    while (x < left + headW - 6f) { drawLine(grid, Offset(x, headW * 0.15f), Offset(x, headH - headW * 0.12f), 2f); x += 9f }
    // Mittelring
    drawRect(Brush.verticalGradient(listOf(Color(0xFF999999), Color(0xFFEEEEEE), Color(0xFF777777))),
        Offset(left - 4f, headH * 0.48f), Size(headW + 8f, headH * 0.06f))
    // Hals und Ständer
    drawRect(chrome, Offset(w * 0.44f, headH), Size(w * 0.12f, h * 0.32f))
    drawRoundRect(chrome, Offset(w * 0.18f, h * 0.84f), Size(w * 0.64f, h * 0.1f), CornerRadius(12f))
    // Glanzpunkt
    drawCircle(Color.White.copy(alpha = 0.5f), headW * 0.08f, Offset(left + headW * 0.3f, headW * 0.25f))
}

/** Analoges VU-Meter: cremefarbene Skala, roter Bereich, schwarze Nadel. */
private fun DrawScope.drawVuMeter(level: Float) {
    val r = CornerRadius(8f)
    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFFFF5D6), Color(0xFFE8D9A8))), cornerRadius = r)
    drawRoundRect(Color(0xFF2A2A2A), cornerRadius = r, style = Stroke(3f))
    val pivot = Offset(size.width / 2, size.height * 1.05f)
    val radius = size.height * 0.82f
    val startA = -140.0; val sweep = 100.0
    for (i in 0..10) {
        val a = Math.toRadians(startA + sweep * i / 10)
        val red = i >= 8
        val r1 = radius * (if (i % 2 == 0) 0.82f else 0.88f)
        drawLine(if (red) Color(0xFFC62828) else Color(0xFF333333),
            Offset(pivot.x + r1 * cos(a).toFloat(), pivot.y + r1 * sin(a).toFloat()),
            Offset(pivot.x + radius * cos(a).toFloat(), pivot.y + radius * sin(a).toFloat()), 3f)
    }
    drawArc(Color(0xFFC62828), (startA + sweep * 0.8).toFloat(), (sweep * 0.2).toFloat(), false,
        Offset(pivot.x - radius, pivot.y - radius), Size(radius * 2, radius * 2), style = Stroke(5f))
    val needle = (startA + sweep * level).toFloat() + 90f
    rotate(needle, pivot) { drawLine(Color(0xFF111111), pivot, Offset(pivot.x, pivot.y - radius * 0.98f), 3f, StrokeCap.Round) }
    drawCircle(Color(0xFF333333), 8f, Offset(pivot.x, size.height - 4f))
}

@Composable
private fun MemoList(reload: Int) {
    val ctx = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    val memos by produceState(emptyList<Memo>(), reload, refresh) { value = withContext(Dispatchers.IO) { loadMemos(ctx) } }
    var playingId by remember { mutableStateOf<Long?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    val player = remember { MediaPlayer() }
    DisposableEffect(Unit) { onDispose { player.release() } }
    LaunchedEffect(playingId) {
        while (playingId != null) {
            progress = runCatching { player.currentPosition / player.duration.toFloat().coerceAtLeast(1f) }.getOrDefault(0f)
            if (!player.isPlaying && progress > 0.98f) playingId = null
            delay(200)
        }
        progress = 0f
    }
    fun play(m: Memo) {
        runCatching {
            player.reset(); player.setDataSource(ctx, m.uri); player.prepare(); player.start()
            playingId = m.id
        }
    }

    Column(Modifier.fillMaxSize().background(Color.White).verticalScroll(rememberScrollState())) {
        if (memos.isEmpty()) {
            BasicText("Noch keine Aufnahmen", Modifier.fillMaxWidth().padding(30.dp),
                style = TextStyle(Color(0xFF9A9A9A), 17.sp, FontWeight.Bold, textAlign = TextAlign.Center))
        }
        val df = SimpleDateFormat("dd.MM.yy, HH:mm", Locale.GERMANY)
        memos.forEach { m ->
            val active = playingId == m.id
            Column(Modifier.fillMaxWidth().background(if (active) Color(0xFFE8EEF8) else Color.White)
                .clickable { if (active) { player.stop(); playingId = null } else play(m) }
                .padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(if (active) "■" else "▶", Modifier.width(26.dp), style = TextStyle(Color(0xFF385487), 16.sp))
                    Column(Modifier.weight(1f)) {
                        BasicText(df.format(Date(m.date)), style = TextStyle(Color.Black, 17.sp, FontWeight.Bold))
                        val s = m.duration / 1000
                        BasicText("%d:%02d".format(s / 60, s % 60), style = TextStyle(Color(0xFF7A7A7A), 14.sp))
                    }
                    BasicText("Teilen", Modifier.clickable {
                        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("audio/mp4")
                            .putExtra(Intent.EXTRA_STREAM, m.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Memo teilen"))
                    }.padding(8.dp), style = TextStyle(Color(0xFF385487), 15.sp, FontWeight.Bold))
                    BasicText("Löschen", Modifier.clickable {
                        if (active) { player.stop(); playingId = null }
                        runCatching { ctx.contentResolver.delete(m.uri, null, null) }
                        refresh++
                    }.padding(8.dp), style = TextStyle(Color(0xFFC62828), 15.sp, FontWeight.Bold))
                }
                if (active) {
                    Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFFCCCCCC))) {
                        Box(Modifier.fillMaxWidth(progress).height(6.dp).background(Color(0xFF3D7BD9)))
                    }
                }
            }
            Divider()
        }
    }
}
