package de.touch6.springboard.notes

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import de.touch6.springboard.LauncherState
import de.touch6.springboard.ui.StatusBar
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class Note(val id: Long, val text: String, val modified: Long) {
    val title: String get() = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: "Neue Notiz"
}

private object NoteStore {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("notes", Context.MODE_PRIVATE)
    fun load(ctx: Context): List<Note> = runCatching {
        val a = JSONArray(prefs(ctx).getString("notes", "[]"))
        (0 until a.length()).map { a.getJSONObject(it).let { o -> Note(o.getLong("id"), o.getString("t"), o.getLong("m")) } }
    }.getOrDefault(emptyList()).sortedByDescending { it.modified }

    fun save(ctx: Context, notes: List<Note>) {
        val a = JSONArray()
        notes.forEach { a.put(JSONObject().put("id", it.id).put("t", it.text).put("m", it.modified)) }
        prefs(ctx).edit().putString("notes", a.toString()).apply()
    }
}

class NotesActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideBars()
        val state = LauncherState.get(this)
        setContent { de.touch6.springboard.ui.ClassicFrame(state) { NotesApp(this, state) } }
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

// Papier und Leder
private val Paper = Color(0xFFFCF4A8)
private val PaperLine = Color(0xFFC9B97C)
private val Ink = Color(0xFF3B2A14)
private val handwriting = TextStyle(color = Ink, fontSize = 20.sp, fontFamily = FontFamily.Cursive, lineHeight = 32.sp)

@Composable
private fun LeatherBar(title: String, left: String?, onLeft: () -> Unit, right: String?, onRight: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(46.dp)
            .background(Brush.verticalGradient(listOf(Color(0xFF8A5A33), Color(0xFF6B4223), Color(0xFF4E2E16))))
            .drawBehind {
                // Naht
                val y = size.height - 5.dp.toPx()
                var x = 4f
                while (x < size.width) {
                    drawLine(Color(0xFFD9B98C).copy(alpha = 0.7f), Offset(x, y), Offset(x + 10f, y), 2f); x += 18f
                }
                drawLine(Color.Black.copy(0.6f), Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), 2f)
            }
    ) {
        BasicText(title, Modifier.align(Alignment.Center),
            style = TextStyle(Color(0xFFF3E3C8), 20.sp, FontWeight.Bold, shadow = Shadow(Color.Black.copy(0.6f), Offset(0f, -2f), 0f)))
        if (left != null) LeatherButton(left, Modifier.align(Alignment.CenterStart).padding(start = 6.dp), onLeft)
        if (right != null) LeatherButton(right, Modifier.align(Alignment.CenterEnd).padding(end = 6.dp), onRight)
    }
}

@Composable
private fun LeatherButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(5.dp)
    Box(
        modifier.height(30.dp).clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF9C6A41), Color(0xFF6A4020))))
            .border(1.dp, Color(0xFF2E1A0B), shape)
            .clickable(onClick = onClick).padding(horizontal = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(label, style = TextStyle(Color(0xFFF7EAD5), if (label == "+") 22.sp else 13.sp, FontWeight.Bold,
            shadow = Shadow(Color.Black.copy(0.6f), Offset(0f, -2f), 0f)))
    }
}

private fun shortDate(t: Long): String {
    val now = Calendar.getInstance()
    val c = Calendar.getInstance().apply { timeInMillis = t }
    return if (now.get(Calendar.YEAR) == c.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == c.get(Calendar.DAY_OF_YEAR))
        SimpleDateFormat("HH:mm", Locale.GERMANY).format(Date(t))
    else SimpleDateFormat("d. MMM", Locale.GERMANY).format(Date(t))
}

@Composable
private fun NotesApp(ctx: Context, state: LauncherState) {
    var notes by remember { mutableStateOf(NoteStore.load(ctx)) }
    var openId by remember { mutableStateOf<Long?>(null) }

    fun persist(list: List<Note>) {
        val cleaned = list.filter { it.text.isNotBlank() }
        NoteStore.save(ctx, cleaned)
        notes = cleaned.sortedByDescending { it.modified }
    }

    Column(Modifier.fillMaxSize().background(Color(0xFF3B2410))) {
        StatusBar(showPercent = state.batteryPercent)
        val open = notes.firstOrNull { it.id == openId } ?: openId?.let { Note(it, "", System.currentTimeMillis()) }
        if (open == null) {
            LeatherBar("Notizen (${notes.size})", null, {}, "+", {
                openId = System.currentTimeMillis()
            })
            Column(Modifier.weight(1f).fillMaxWidth().background(Paper).verticalScroll(rememberScrollState())) {
                notes.forEach { n ->
                    Row(
                        Modifier.fillMaxWidth().height(44.dp).clickable { openId = n.id }
                            .drawBehind { drawLine(PaperLine, Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), 2f) }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(n.title, Modifier.weight(1f), style = handwriting, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        BasicText(shortDate(n.modified), style = TextStyle(color = Color(0xFF9C7A3C), fontSize = 15.sp, fontFamily = FontFamily.Cursive))
                        Spacer(Modifier.width(8.dp))
                        BasicText("›", style = TextStyle(Color(0xFF9C7A3C), 22.sp))
                    }
                }
                // leere Linien bis zum Ende
                repeat(14) {
                    Box(Modifier.fillMaxWidth().height(44.dp)
                        .drawBehind { drawLine(PaperLine, Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), 2f) })
                }
            }
        } else {
            NoteEditor(
                note = open,
                index = notes.indexOfFirst { it.id == open.id },
                count = notes.size,
                onChange = { text -> persist(notes.filter { it.id != open.id } + open.copy(text = text, modified = System.currentTimeMillis())) },
                onBack = { openId = null },
                onDelete = { persist(notes.filter { it.id != open.id }); openId = null },
                onShare = {
                    ctx.startActivity(Intent.createChooser(
                        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, open.text), "Notiz teilen"))
                },
                onMove = { delta -> notes.getOrNull(notes.indexOfFirst { it.id == open.id } + delta)?.let { openId = it.id } },
            )
        }
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars.union(WindowInsets.ime)))
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.NoteEditor(
    note: Note,
    index: Int,
    count: Int,
    onChange: (String) -> Unit,
    onBack: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onMove: (Int) -> Unit,
) {
    var text by remember(note.id) { mutableStateOf(note.text) }
    BackHandler { onBack() }
    LeatherBar(note.title.take(18), "Notizen", onBack, null, {})
    Column(
        Modifier.weight(1f).fillMaxWidth().background(Paper)
            .drawBehind {
                // roter Doppelrand links
                drawLine(Color(0xFFE8A4A4), Offset(30.dp.toPx(), 0f), Offset(30.dp.toPx(), size.height), 2f)
                drawLine(Color(0xFFE8A4A4), Offset(34.dp.toPx(), 0f), Offset(34.dp.toPx(), size.height), 2f)
            }
            .verticalScroll(rememberScrollState())
    ) {
        BasicText(
            SimpleDateFormat("EEEE, d. MMMM yyyy, HH:mm", Locale.GERMANY).format(Date(note.modified)),
            Modifier.fillMaxWidth().padding(top = 8.dp, end = 12.dp),
            style = TextStyle(color = Color(0xFF9C7A3C), fontSize = 14.sp, fontFamily = FontFamily.Cursive, textAlign = androidx.compose.ui.text.style.TextAlign.End),
        )
        BasicTextField(
            value = text,
            onValueChange = { text = it; onChange(it) },
            textStyle = handwriting,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 600.dp)
                .drawBehind {
                    val lh = 32.sp.toPx()
                    var y = lh + 4.dp.toPx()
                    while (y < size.height) {
                        drawLine(PaperLine, Offset(0f, y), Offset(size.width, y), 2f); y += lh
                    }
                }
                .padding(start = 42.dp, end = 12.dp, top = 0.dp),
        )
    }
    // Werkzeugleiste unten
    Row(
        Modifier.fillMaxWidth().height(44.dp)
            .background(Brush.verticalGradient(listOf(Color(0xFF8A5A33), Color(0xFF4E2E16)))),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val enabledPrev = index > 0
        val enabledNext = index in 0 until count - 1
        val t = TextStyle(Color(0xFFF3E3C8), 22.sp, FontWeight.Bold)
        BasicText("◀", Modifier.clickable(enabled = enabledPrev) { onMove(-1) }.padding(8.dp), style = t.copy(color = t.color.copy(alpha = if (enabledPrev) 1f else 0.35f)))
        BasicText("Teilen", Modifier.clickable { onShare() }.padding(8.dp), style = t.copy(fontSize = 15.sp))
        BasicText("Löschen", Modifier.clickable { onDelete() }.padding(8.dp), style = t.copy(fontSize = 15.sp))
        BasicText("▶", Modifier.clickable(enabled = enabledNext) { onMove(1) }.padding(8.dp), style = t.copy(color = t.color.copy(alpha = if (enabledNext) 1f else 0.35f)))
    }
}
