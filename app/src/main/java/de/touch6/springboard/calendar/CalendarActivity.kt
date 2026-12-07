package de.touch6.springboard.calendar

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.CalendarContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import de.touch6.springboard.settings.NavBar
import de.touch6.springboard.ui.StatusBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class CalendarActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(de.touch6.springboard.ui.barsToHide(window.context))
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        val state = LauncherState.get(this)
        setContent { de.touch6.springboard.ui.ClassicFrame(state) { CalendarApp(state) } }
    }
}

data class Event(val id: Long, val title: String, val begin: Long, val end: Long, val allDay: Boolean, val color: Int)

private fun loadEvents(ctx: Context, from: Long, to: Long): List<Event> = runCatching {
    val out = mutableListOf<Event>()
    CalendarContract.Instances.query(
        ctx.contentResolver,
        arrayOf(
            CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.DISPLAY_COLOR,
        ),
        from, to,
    )?.use { c ->
        while (c.moveToNext()) {
            out += Event(c.getLong(0), c.getString(1) ?: "(Ohne Titel)", c.getLong(2), c.getLong(3), c.getInt(4) == 1, c.getInt(5))
        }
    }
    out.sortedWith(compareBy({ !it.allDay }, { it.begin }))
}.getOrDefault(emptyList())

private fun dayKey(c: Calendar) = c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)

@Composable
private fun CalendarApp(state: LauncherState) {
    val ctx = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.READ_CALENDAR) }

    val today = remember { Calendar.getInstance() }
    var monthOffset by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf(Calendar.getInstance()) }
    var refresh by remember { mutableIntStateOf(0) }

    val month = (today.clone() as Calendar).apply {
        set(Calendar.DAY_OF_MONTH, 1); add(Calendar.MONTH, monthOffset)
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    // Raster beginnt am Montag
    val gridStart = (month.clone() as Calendar).apply {
        val dow = ((get(Calendar.DAY_OF_WEEK) + 5) % 7)
        add(Calendar.DAY_OF_YEAR, -dow)
    }
    val weeks = run {
        val end = (month.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
        var n = 0
        val c = gridStart.clone() as Calendar
        while (c.before(end)) { c.add(Calendar.DAY_OF_YEAR, 7); n++ }
        n
    }
    val events by produceState(emptyList<Event>(), granted, monthOffset, refresh) {
        if (!granted) return@produceState
        val from = gridStart.timeInMillis
        val to = from + weeks * 7L * 86_400_000L
        value = withContext(Dispatchers.IO) { loadEvents(ctx, from, to) }
    }
    val byDay = remember(events) {
        val m = HashMap<Int, MutableList<Event>>()
        events.forEach { e ->
            val c = Calendar.getInstance().apply { timeInMillis = e.begin }
            val endC = Calendar.getInstance().apply { timeInMillis = (e.end - 1).coerceAtLeast(e.begin) }
            if (e.allDay) {
                c.timeZone = java.util.TimeZone.getTimeZone("UTC"); endC.timeZone = java.util.TimeZone.getTimeZone("UTC")
            }
            var guard = 0
            while (guard++ < 62) {
                val local = Calendar.getInstance().apply { set(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)) }
                m.getOrPut(dayKey(local)) { mutableListOf() } += e
                if (c.get(Calendar.YEAR) == endC.get(Calendar.YEAR) && c.get(Calendar.DAY_OF_YEAR) >= endC.get(Calendar.DAY_OF_YEAR) ||
                    c.get(Calendar.YEAR) > endC.get(Calendar.YEAR)) break
                c.add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        m
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        StatusBar(showPercent = state.batteryPercent)
        NavBar("Kalender", back = null, onBack = {})
        // Monatskopf mit Pfeilen
        Column(
            Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xFFF4F4F6), Color(0xFFD2D4D9))))
                .drawBehind { drawLine(Color(0xFF8E9096), Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), 2f) }
        ) {
            Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText("◀", Modifier.clickable { monthOffset-- }.padding(horizontal = 18.dp, vertical = 8.dp),
                    style = TextStyle(Color(0xFF4A5468), 20.sp))
                BasicText(SimpleDateFormat("MMMM yyyy", Locale.GERMANY).format(month.time), Modifier.weight(1f),
                    style = TextStyle(Color(0xFF3B414D), 22.sp, FontWeight.Bold, textAlign = TextAlign.Center,
                        shadow = Shadow(Color.White, Offset(0f, 2f), 0f)))
                BasicText("▶", Modifier.clickable { monthOffset++ }.padding(horizontal = 18.dp, vertical = 8.dp),
                    style = TextStyle(Color(0xFF4A5468), 20.sp))
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 3.dp)) {
                listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So").forEach {
                    BasicText(it, Modifier.weight(1f), style = TextStyle(Color(0xFF4A5468), 11.sp, FontWeight.Bold, textAlign = TextAlign.Center))
                }
            }
        }
        // Monatsraster
        Column(Modifier.fillMaxWidth().background(Color(0xFFDADCE0))) {
            val c = gridStart.clone() as Calendar
            repeat(weeks) {
                Row(Modifier.fillMaxWidth().height(46.dp)) {
                    repeat(7) {
                        val cell = c.clone() as Calendar
                        val inMonth = cell.get(Calendar.MONTH) == month.get(Calendar.MONTH)
                        val isToday = dayKey(cell) == dayKey(today)
                        val isSel = dayKey(cell) == dayKey(selected)
                        val hasEvents = byDay[dayKey(cell)]?.isNotEmpty() == true
                        val bg = when {
                            isSel && isToday -> Brush.verticalGradient(listOf(Color(0xFF5F8FD8), Color(0xFF2B5DB8)))
                            isSel -> Brush.verticalGradient(listOf(Color(0xFF7D8796), Color(0xFF59626F)))
                            isToday -> Brush.verticalGradient(listOf(Color(0xFF7FA8E6), Color(0xFF4B79C7)))
                            inMonth -> Brush.verticalGradient(listOf(Color(0xFFF0F1F3), Color(0xFFDDDFE3)))
                            else -> Brush.verticalGradient(listOf(Color(0xFFD5D7DB), Color(0xFFC6C9CE)))
                        }
                        val light = isSel || isToday
                        Box(
                            Modifier.weight(1f).height(46.dp).background(bg)
                                .drawBehind {
                                    drawLine(Color.White.copy(0.7f), Offset(0f, 0f), Offset(size.width, 0f), 1.5f)
                                    drawLine(Color(0xFFA9ACB3), Offset(size.width, 0f), Offset(size.width, size.height), 1.5f)
                                    drawLine(Color(0xFFA9ACB3), Offset(0f, size.height), Offset(size.width, size.height), 1.5f)
                                }
                                .clickable { selected = cell; if (!inMonth) monthOffset += if (cell.before(month)) -1 else 1 },
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(
                                cell.get(Calendar.DAY_OF_MONTH).toString(),
                                style = TextStyle(
                                    color = when { light -> Color.White; inMonth -> Color(0xFF2A2E36); else -> Color(0xFF8C9099) },
                                    fontSize = 20.sp, fontWeight = FontWeight.Bold,
                                    shadow = if (light) Shadow(Color.Black.copy(0.4f), Offset(0f, -2f), 0f) else Shadow(Color.White, Offset(0f, 2f), 0f),
                                ),
                            )
                            if (hasEvents) Box(
                                Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp).size(5.dp).clip(CircleShape)
                                    .background(if (light) Color.White else Color(0xFF4A5468))
                            )
                        }
                        c.add(Calendar.DAY_OF_YEAR, 1)
                    }
                }
            }
        }
        // Termine des gewählten Tages
        Column(Modifier.weight(1f).fillMaxWidth().background(Color.White).verticalScroll(rememberScrollState())) {
            val list = byDay[dayKey(selected)].orEmpty()
            if (!granted) {
                BasicText("Zum Anzeigen deiner Termine braucht die App Zugriff auf den Kalender.",
                    Modifier.fillMaxWidth().clickable { ask.launch(Manifest.permission.READ_CALENDAR) }.padding(20.dp),
                    style = TextStyle(Color(0xFF6A6A6A), 15.sp, textAlign = TextAlign.Center))
            } else if (list.isEmpty()) {
                BasicText("Keine Ereignisse", Modifier.fillMaxWidth().padding(24.dp),
                    style = TextStyle(Color(0xFF9A9A9A), 17.sp, FontWeight.Bold, textAlign = TextAlign.Center))
            }
            val tf = SimpleDateFormat("HH:mm", Locale.GERMANY)
            list.forEach { e ->
                Row(
                    Modifier.fillMaxWidth().height(46.dp)
                        .clickable {
                            runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id)))
                            }
                        }
                        .drawBehind { drawLine(Color(0xFFE0E0E0), Offset(0f, size.height), Offset(size.width, size.height), 1.5f) }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(if (e.allDay) "ganztägig" else tf.format(Date(e.begin)), Modifier.width(76.dp),
                        style = TextStyle(Color(0xFF6A6A6A), 14.sp, FontWeight.Bold))
                    Box(Modifier.size(9.dp).clip(CircleShape).background(Color(e.color or 0xFF000000.toInt())))
                    Spacer(Modifier.width(10.dp))
                    BasicText(e.title, style = TextStyle(Color.Black, 17.sp, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        // Werkzeugleiste unten
        Row(
            Modifier.fillMaxWidth().height(44.dp)
                .background(Brush.verticalGradient(listOf(Color(0xFFB5C2D3), Color(0xFF6D83A1))))
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ToolButton("Heute") { monthOffset = 0; selected = Calendar.getInstance() }
            ToolButton("+") {
                val start = (selected.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0) }
                runCatching {
                    ctx.startActivity(
                        Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start.timeInMillis)
                            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start.timeInMillis + 3_600_000)
                    )
                }
                refresh++
            }
        }
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

@Composable
private fun ToolButton(label: String, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(5.dp)
    Box(
        Modifier.height(30.dp).clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF93A6C0), Color(0xFF4D6589))))
            .border(1.dp, Color(0xFF34445C), shape)
            .clickable(onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(label, style = TextStyle(Color.White, if (label == "+") 20.sp else 13.sp, FontWeight.Bold,
            shadow = Shadow(Color.Black.copy(0.5f), Offset(0f, -2f), 0f)))
    }
}
