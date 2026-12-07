package de.touch6.springboard.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import de.touch6.springboard.LauncherState
import de.touch6.springboard.clock.Wheel
import de.touch6.springboard.clock.WheelHousing
import de.touch6.springboard.settings.ClassicSwitch
import de.touch6.springboard.ui.StatusBar
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class Todo(val id: Long, val text: String, val done: Boolean = false, val due: Long? = null)
data class TodoList(val id: Long, val name: String, val items: List<Todo>)

private object Store {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    fun load(ctx: Context): List<TodoList> = runCatching {
        val a = JSONArray(prefs(ctx).getString("lists", null) ?: return listOf(TodoList(1, "Erinnerungen", emptyList())))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val items = o.getJSONArray("items")
            TodoList(o.getLong("id"), o.getString("name"), (0 until items.length()).map { j ->
                items.getJSONObject(j).let { t -> Todo(t.getLong("id"), t.getString("t"), t.optBoolean("d"), if (t.has("due")) t.getLong("due") else null) }
            })
        }
    }.getOrDefault(listOf(TodoList(1, "Erinnerungen", emptyList())))

    fun save(ctx: Context, lists: List<TodoList>) {
        val a = JSONArray()
        lists.forEach { l ->
            val items = JSONArray()
            l.items.forEach { t -> items.put(JSONObject().put("id", t.id).put("t", t.text).put("d", t.done).apply { t.due?.let { put("due", it) } }) }
            a.put(JSONObject().put("id", l.id).put("name", l.name).put("items", items))
        }
        prefs(ctx).edit().putString("lists", a.toString()).apply()
    }
}

/** Erinnerung zur gewählten Zeit als Benachrichtigung. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("reminders", "Erinnerungen", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, RemindersActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(
            intent.getLongExtra("id", 0).toInt(),
            NotificationCompat.Builder(ctx, "reminders")
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle("Erinnerung")
                .setContentText(intent.getStringExtra("text") ?: "")
                .setContentIntent(open).setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH).build(),
        )
    }
}

private fun schedule(ctx: Context, t: Todo) {
    val pi = PendingIntent.getBroadcast(
        ctx, t.id.toInt(),
        Intent(ctx, ReminderReceiver::class.java).putExtra("id", t.id).putExtra("text", t.text),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val am = ctx.getSystemService(AlarmManager::class.java)
    am.cancel(pi)
    val due = t.due ?: return
    if (t.done || due < System.currentTimeMillis()) return
    runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, pi) }
        .onFailure { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, pi) }
}

class RemindersActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(de.touch6.springboard.ui.barsToHide(window.context))
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        val state = LauncherState.get(this)
        setContent { de.touch6.springboard.ui.ClassicFrame(state) { RemindersApp(state) } }
    }
}

private val PaperLine = Color(0xFFD9DEE6)
private val Ink = Color(0xFF222222)

@Composable
private fun RemindersApp(state: LauncherState) {
    val ctx = LocalContext.current
    var lists by remember { mutableStateOf(Store.load(ctx)) }
    var showLists by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Pair<Long, Todo>?>(null) }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun commit(new: List<TodoList>) { lists = new; Store.save(ctx, new) }
    fun updateItem(listId: Long, todo: Todo) {
        commit(lists.map { l -> if (l.id != listId) l else l.copy(items = l.items.map { if (it.id == todo.id) todo else it }) })
        schedule(ctx, todo)
    }

    val pager = rememberPagerState { lists.size }

    Column(Modifier.fillMaxSize().background(Color(0xFF3B3A36))) {
        StatusBar(showPercent = state.batteryPercent)
        val current = lists.getOrNull(pager.currentPage)
        LeatherBar(
            title = if (showLists) "Listen" else current?.name ?: "",
            left = if (showLists) "Fertig" else "Listen",
            onLeft = { showLists = !showLists },
            right = if (showLists) "+" else "+",
            onRight = {
                if (showLists) commit(lists + TodoList(System.currentTimeMillis(), "Neue Liste", emptyList()))
                else current?.let { l -> commit(lists.map { if (it.id == l.id) it.copy(items = it.items + Todo(System.currentTimeMillis(), "")) else it }) }
            },
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (showLists) {
                BackHandler { showLists = false }
                ListOverview(lists, onRename = { id, name -> commit(lists.map { if (it.id == id) it.copy(name = name) else it }) },
                    onDelete = { id -> if (lists.size > 1) commit(lists.filter { it.id != id }) })
            } else {
                HorizontalPager(pager, Modifier.fillMaxSize()) { i ->
                    val l = lists[i]
                    ListPage(l,
                        onChange = { updateItem(l.id, it) },
                        onRemoveEmpty = { t -> commit(lists.map { x -> if (x.id == l.id) x.copy(items = x.items - t) else x }) },
                        onDetails = { editing = l.id to it },
                        onClearDone = { commit(lists.map { x -> if (x.id == l.id) x.copy(items = x.items.filter { !it.done }) else x }) })
                }
            }
        }
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars.union(WindowInsets.ime)))
    }

    editing?.let { (listId, todo) ->
        BackHandler { editing = null }
        DetailSheet(todo, onClose = { editing = null }) { updated ->
            updateItem(listId, updated)
            editing = null
            if (updated.due != null && Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

@Composable
private fun LeatherBar(title: String, left: String, onLeft: () -> Unit, right: String, onRight: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(46.dp)
            .background(Brush.verticalGradient(listOf(Color(0xFF6B6963), Color(0xFF4A4843), Color(0xFF34332F))))
            .drawBehind {
                val y = size.height - 5.dp.toPx(); var x = 4f
                while (x < size.width) { drawLine(Color(0xFFCFCAB8).copy(0.6f), Offset(x, y), Offset(x + 10f, y), 2f); x += 18f }
            }
    ) {
        BasicText(title, Modifier.align(Alignment.Center).padding(horizontal = 90.dp),
            style = TextStyle(Color(0xFFF2EEE2), 20.sp, FontWeight.Bold, shadow = Shadow(Color.Black.copy(0.6f), Offset(0f, -2f), 0f)),
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        listOf(left to Alignment.CenterStart, right to Alignment.CenterEnd).forEach { (label, align) ->
            Box(
                Modifier.align(align).padding(horizontal = 6.dp).height(30.dp).clip(RoundedCornerShape(5.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF7D7B74), Color(0xFF45433E))))
                    .border(1.dp, Color(0xFF1E1D1A), RoundedCornerShape(5.dp))
                    .clickable(onClick = if (align == Alignment.CenterStart) onLeft else onRight).padding(horizontal = 11.dp),
                contentAlignment = Alignment.Center,
            ) { BasicText(label, style = TextStyle(Color(0xFFF2EEE2), if (label == "+") 22.sp else 13.sp, FontWeight.Bold)) }
        }
    }
}

private fun dueText(t: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = t }
    val today = Calendar.getInstance()
    val sameDay = c.get(Calendar.YEAR) == today.get(Calendar.YEAR) && c.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR)
    return (if (sameDay) "Heute, " else SimpleDateFormat("EE, d. MMM, ", Locale.GERMANY).format(Date(t))) +
        SimpleDateFormat("HH:mm", Locale.GERMANY).format(Date(t))
}

@Composable
private fun ListPage(
    list: TodoList,
    onChange: (Todo) -> Unit,
    onRemoveEmpty: (Todo) -> Unit,
    onDetails: (Todo) -> Unit,
    onClearDone: () -> Unit,
) {
    val open = list.items.filter { !it.done }
    val done = list.items.filter { it.done }
    Column(
        Modifier.fillMaxSize().background(Color.White)
            .drawBehind { drawLine(Color(0xFFE8A4A4), Offset(46.dp.toPx(), 0f), Offset(46.dp.toPx(), size.height), 2f) }
            .verticalScroll(rememberScrollState())
    ) {
        (open + done).forEach { t -> TodoRow(t, onChange, onRemoveEmpty, onDetails) }
        if (done.isNotEmpty()) {
            BasicText("Erledigte entfernen (${done.size})", Modifier.fillMaxWidth().clickable(onClick = onClearDone).padding(16.dp),
                style = TextStyle(Color(0xFF8A8A8A), 15.sp, FontWeight.Bold))
        }
        repeat(12) { Box(Modifier.fillMaxWidth().height(48.dp).drawBehind { drawLine(PaperLine, Offset(0f, size.height), Offset(size.width, size.height), 2f) }) }
    }
}

@Composable
private fun TodoRow(t: Todo, onChange: (Todo) -> Unit, onRemoveEmpty: (Todo) -> Unit, onDetails: (Todo) -> Unit) {
    var text by remember(t.id) { mutableStateOf(t.text) }
    Row(
        Modifier.fillMaxWidth().height(if (t.due != null) 58.dp else 48.dp)
            .drawBehind { drawLine(PaperLine, Offset(0f, size.height), Offset(size.width, size.height), 2f) }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Abhak-Kreis
        Box(
            Modifier.size(24.dp).clip(CircleShape)
                .background(if (t.done) Brush.verticalGradient(listOf(Color(0xFF8A8A8A), Color(0xFF5A5A5A))) else Brush.verticalGradient(listOf(Color.White, Color(0xFFE8E8E8))))
                .border(1.5.dp, Color(0xFF8A8A8A), CircleShape)
                .clickable { onChange(t.copy(done = !t.done)) },
            contentAlignment = Alignment.Center,
        ) { if (t.done) BasicText("✓", style = TextStyle(Color.White, 14.sp, FontWeight.Bold)) }
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            BasicTextField(
                value = text,
                onValueChange = { text = it; onChange(t.copy(text = it)) },
                singleLine = true,
                textStyle = TextStyle(if (t.done) Color(0xFF9A9A9A) else Ink, 18.sp,
                    textDecoration = if (t.done) TextDecoration.LineThrough else null),
                modifier = Modifier.fillMaxWidth().onFocusLost { if (text.isBlank()) onRemoveEmpty(t) },
                decorationBox = { inner ->
                    if (text.isEmpty()) BasicText("Neue Erinnerung", style = TextStyle(Color(0xFFBBBBBB), 18.sp))
                    inner()
                },
            )
            t.due?.let { BasicText(dueText(it), style = TextStyle(if (it < System.currentTimeMillis() && !t.done) Color(0xFFC62828) else Color(0xFF7A7A7A), 13.sp)) }
        }
        BasicText("›", Modifier.clickable { onDetails(t.copy(text = text)) }.padding(8.dp), style = TextStyle(Color(0xFF9A9A9A), 24.sp))
    }
}

/** Feld verlassen → z. B. leere Erinnerung entfernen. */
private fun Modifier.onFocusLost(block: () -> Unit): Modifier = composed {
    var had by remember { mutableStateOf(false) }
    onFocusChanged { if (had && !it.isFocused) block(); had = it.isFocused }
}

@Composable
private fun ListOverview(lists: List<TodoList>, onRename: (Long, String) -> Unit, onDelete: (Long) -> Unit) {
    Column(Modifier.fillMaxSize().background(Color(0xFFEDEAE2)).verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        lists.forEach { l ->
            var name by remember(l.id) { mutableStateOf(l.name) }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color.White)
                    .border(1.dp, Color(0xFFBBB6A8), RoundedCornerShape(8.dp)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(name, { name = it; onRename(l.id, it) }, Modifier.weight(1f), singleLine = true,
                    textStyle = TextStyle(Ink, 18.sp, FontWeight.Bold))
                BasicText("${l.items.count { !it.done }}", style = TextStyle(Color(0xFF8A8A8A), 16.sp))
                if (lists.size > 1) {
                    Spacer(Modifier.width(12.dp))
                    BasicText("Löschen", Modifier.clickable { onDelete(l.id) }, style = TextStyle(Color(0xFFC62828), 14.sp, FontWeight.Bold))
                }
            }
        }
        BasicText("Zwischen Listen wechselst du durch seitliches Wischen.", style = TextStyle(Color(0xFF8A8A8A), 13.sp))
    }
}

/** Detail: Text, Erinnerung an einem Tag mit Uhrzeit. */
@Composable
private fun DetailSheet(todo: Todo, onClose: () -> Unit, onSave: (Todo) -> Unit) {
    val base = Calendar.getInstance()
    val initial = Calendar.getInstance().apply { timeInMillis = todo.due ?: (System.currentTimeMillis() + 3_600_000) }
    val initialOffset = ((initial.timeInMillis - base.apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis) / 86_400_000L).toInt().coerceIn(0, 59)
    var remind by remember { mutableStateOf(todo.due != null) }
    var day by remember { mutableStateOf(initialOffset) }
    var hour by remember { mutableStateOf(initial.get(Calendar.HOUR_OF_DAY)) }
    var minute by remember { mutableStateOf(initial.get(Calendar.MINUTE) / 5) }
    val dayFmt = SimpleDateFormat("EE, d. MMM", Locale.GERMANY)

    Box(Modifier.fillMaxSize().background(Color.Black.copy(0.5f)).clickable(onClick = onClose)) {
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xFFEDEAE2)).clickable(enabled = false) {}) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(todo.text.ifBlank { "Erinnerung" }, Modifier.weight(1f), style = TextStyle(Ink, 18.sp, FontWeight.Bold),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicText("Fertig", Modifier.clip(RoundedCornerShape(5.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF6E9BE5), Color(0xFF2D63CE))))
                    .clickable {
                        val c = Calendar.getInstance().apply {
                            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                            add(Calendar.DAY_OF_YEAR, day); set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute * 5)
                        }
                        onSave(todo.copy(due = if (remind) c.timeInMillis else null))
                    }.padding(horizontal = 14.dp, vertical = 7.dp),
                    style = TextStyle(Color.White, 14.sp, FontWeight.Bold))
            }
            Row(Modifier.fillMaxWidth().background(Color.White).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText("An einem Tag erinnern", Modifier.weight(1f), style = TextStyle(Ink, 17.sp, FontWeight.Bold))
                ClassicSwitch(remind) { remind = it }
            }
            if (remind) {
                WheelHousing {
                    Row(Modifier.fillMaxWidth()) {
                        Wheel(60, day, { i ->
                            when (i) { 0 -> "Heute"; 1 -> "Morgen"; else -> dayFmt.format(Date(System.currentTimeMillis() + i * 86_400_000L)) }
                        }, { day = it }, Modifier.weight(2f))
                        Wheel(24, hour, { it.toString().padStart(2, '0') }, { hour = it }, Modifier.weight(1f))
                        Wheel(12, minute, { (it * 5).toString().padStart(2, '0') }, { minute = it }, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
