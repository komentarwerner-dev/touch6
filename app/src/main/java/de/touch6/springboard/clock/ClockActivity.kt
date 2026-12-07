package de.touch6.springboard.clock

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import de.touch6.springboard.LauncherState
import de.touch6.springboard.settings.Checkmark
import de.touch6.springboard.settings.Chevron
import de.touch6.springboard.settings.ClassicSwitch
import de.touch6.springboard.settings.Divider
import de.touch6.springboard.settings.Group
import de.touch6.springboard.settings.SettingsRow
import de.touch6.springboard.settings.rememberPinstripe
import de.touch6.springboard.ui.StatusBar
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.TimeZone

class ClockActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideBars()
        val state = LauncherState.get(this)
        val startTab = intent.getIntExtra("tab", 0)
        setContent { de.touch6.springboard.ui.ClassicFrame(state) { ClockApp(state, startTab) } }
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

@Composable
private fun ClockApp(state: LauncherState, startTab: Int) {
    var tab by remember { mutableIntStateOf(startTab) }
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        StatusBar(showPercent = state.batteryPercent)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                0 -> WorldClockTab()
                1 -> AlarmTab()
                2 -> StopwatchTab()
                else -> TimerTab()
            }
        }
        TabBar(tab) { tab = it }
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars).fillMaxWidth().background(Color.Black))
    }
}

/** Sekundengenauer Takt für Zeiger und Anzeigen. */
@Composable
private fun rememberNow(intervalMs: Long = 1000): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(intervalMs) {
        while (true) {
            now = System.currentTimeMillis()
            delay(intervalMs - now % intervalMs)
        }
    }
    return now
}

// ---------------- Weltuhr ----------------

private val CITIES = listOf(
    "Amsterdam" to "Europe/Amsterdam", "Anchorage" to "America/Anchorage", "Athen" to "Europe/Athens",
    "Auckland" to "Pacific/Auckland", "Bangkok" to "Asia/Bangkok", "Berlin" to "Europe/Berlin",
    "Buenos Aires" to "America/Argentina/Buenos_Aires", "Chicago" to "America/Chicago", "Denver" to "America/Denver",
    "Dubai" to "Asia/Dubai", "Helsinki" to "Europe/Helsinki", "Hongkong" to "Asia/Hong_Kong",
    "Honolulu" to "Pacific/Honolulu", "Istanbul" to "Europe/Istanbul", "Jerusalem" to "Asia/Jerusalem",
    "Johannesburg" to "Africa/Johannesburg", "Kairo" to "Africa/Cairo", "Lagos" to "Africa/Lagos",
    "Lissabon" to "Europe/Lisbon", "London" to "Europe/London", "Los Angeles" to "America/Los_Angeles",
    "Madrid" to "Europe/Madrid", "Mexiko-Stadt" to "America/Mexico_City", "Moskau" to "Europe/Moscow",
    "Neu-Delhi" to "Asia/Kolkata", "New York" to "America/New_York", "Paris" to "Europe/Paris",
    "Peking" to "Asia/Shanghai", "Prag" to "Europe/Prague", "Reykjavík" to "Atlantic/Reykjavik",
    "Rom" to "Europe/Rome", "São Paulo" to "America/Sao_Paulo", "Seoul" to "Asia/Seoul",
    "Singapur" to "Asia/Singapore", "Stockholm" to "Europe/Stockholm", "Sydney" to "Australia/Sydney",
    "Tokio" to "Asia/Tokyo", "Toronto" to "America/Toronto", "Warschau" to "Europe/Warsaw",
    "Wien" to "Europe/Vienna", "Zürich" to "Europe/Zurich",
)

@Composable
private fun WorldClockTab() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("clock", 0) }
    var cities by remember {
        mutableStateOf(prefs.getString("cities", null)?.split('|')?.filter { it.isNotBlank() } ?: listOf("Berlin", "New York", "Tokio", "Sydney"))
    }
    fun save(list: List<String>) { cities = list; prefs.edit().putString("cities", list.joinToString("|")).apply() }
    var editing by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    val now = rememberNow()

    if (adding) {
        BackHandler { adding = false }
        Column(Modifier.fillMaxSize()) {
            DarkNavBar("Stadt wählen", right = "Abbrechen", onRight = { adding = false })
            Column(Modifier.fillMaxSize().background(Color.White).verticalScroll(rememberScrollState())) {
                CITIES.filter { it.first !in cities }.forEach { (name, _) ->
                    BasicText(
                        name,
                        Modifier.fillMaxWidth().clickable { save(cities + name); adding = false }.padding(horizontal = 16.dp, vertical = 12.dp),
                        style = TextStyle(Color.Black, 18.sp, FontWeight.Bold),
                    )
                    Divider()
                }
            }
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        DarkNavBar(
            "Weltuhr",
            left = if (editing) "Fertig" else "Bearbeiten", onLeft = { editing = !editing },
            right = "+", onRight = { adding = true },
        )
        Column(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF1B1B1B), Color.Black)))
                .verticalScroll(rememberScrollState())
        ) {
            val localOffset = TimeZone.getDefault().getOffset(now)
            val localDay = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
            cities.forEach { name ->
                val tz = TimeZone.getTimeZone(CITIES.firstOrNull { it.first == name }?.second ?: "UTC")
                val cal = Calendar.getInstance(tz).apply { timeInMillis = now }
                val h = cal.get(Calendar.HOUR_OF_DAY)
                val diffH = (tz.getOffset(now) - localOffset) / 3_600_000.0
                val dayDiff = cal.get(Calendar.DAY_OF_YEAR) - localDay
                val dayText = when {
                    dayDiff == 0 -> "Heute"
                    dayDiff == 1 || dayDiff < -300 -> "Morgen"
                    else -> "Gestern"
                }
                val diffText = if (diffH == 0.0) "" else {
                    val v = if (diffH % 1.0 == 0.0) diffH.toInt().toString() else diffH.toString().replace('.', ',')
                    ", ${if (diffH > 0) "+" else ""}$v Std."
                }
                Row(
                    Modifier.fillMaxWidth().height(92.dp).padding(horizontal = 12.dp)
                        .drawBehind { drawLine(Color(0xFF333333), Offset(0f, size.height), Offset(size.width, size.height), 2f) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (editing) {
                        Box(
                            Modifier.size(26.dp).clip(CircleShape).background(Color(0xFFD32F2F))
                                .border(2.dp, Color.White, CircleShape).clickable { save(cities - name) },
                            contentAlignment = Alignment.Center,
                        ) { Box(Modifier.width(12.dp).height(3.dp).background(Color.White)) }
                        Spacer(Modifier.width(12.dp))
                    }
                    Canvas(Modifier.size(70.dp)) {
                        clockFace(h, cal.get(Calendar.MINUTE), cal.get(Calendar.SECOND), night = h < 6 || h >= 18)
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        BasicText(name, style = TextStyle(Color.White, 22.sp, FontWeight.Bold))
                        BasicText("$dayText$diffText", style = TextStyle(Color(0xFF9A9A9A), 14.sp))
                    }
                    BasicText("${two(h.toLong())}:${two(cal.get(Calendar.MINUTE).toLong())}",
                        style = TextStyle(Color.White, 26.sp))
                }
            }
        }
    }
}

// ---------------- Wecker ----------------

@Composable
private fun AlarmTab() {
    val ctx = LocalContext.current
    var alarms by remember { mutableStateOf(AlarmStore.load(ctx)) }
    var editing by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf<Alarm?>(null) }
    var isNew by remember { mutableStateOf(false) }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun commit(list: List<Alarm>) {
        AlarmStore.save(ctx, list)
        alarms = AlarmStore.load(ctx)
    }

    fun ensurePermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    editor?.let { alarm ->
        AlarmEditor(
            alarm, isNew,
            onCancel = { editor = null },
            onSave = { a ->
                commit(alarms.filter { it.id != a.id } + a)
                AlarmScheduler.apply(ctx, a)
                ensurePermission()
                editor = null
            },
            onDelete = {
                AlarmScheduler.cancel(ctx, alarm.id)
                commit(alarms.filter { it.id != alarm.id })
                editor = null
            },
        )
        return
    }

    val pinstripe = rememberPinstripe()
    Column(Modifier.fillMaxSize()) {
        DarkNavBar(
            "Wecker",
            left = if (alarms.isNotEmpty()) (if (editing) "Fertig" else "Bearbeiten") else null,
            onLeft = { editing = !editing },
            right = "+",
            onRight = {
                val c = Calendar.getInstance()
                isNew = true
                editor = Alarm((System.currentTimeMillis() % 400_000).toInt(), c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
            },
        )
        if (alarms.isEmpty()) {
            Box(Modifier.fillMaxSize().background(pinstripe), contentAlignment = Alignment.Center) {
                BasicText("Keine Wecker", style = TextStyle(Color(0xFF7A8290), 22.sp, FontWeight.Bold,
                    shadow = Shadow(Color.White, Offset(0f, 2f), 0f)))
            }
            return
        }
        Column(Modifier.fillMaxSize().background(Color.White).verticalScroll(rememberScrollState())) {
            alarms.forEach { a ->
                Row(
                    Modifier.fillMaxWidth().height(78.dp)
                        .clickable(enabled = editing) { isNew = false; editor = a }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        BasicText("${two(a.hour.toLong())}:${two(a.minute.toLong())}",
                            style = TextStyle(if (a.enabled) Color.Black else Color(0xFF9A9A9A), 36.sp))
                        val sub = if (a.days.isEmpty()) a.label else "${a.label}, ${a.repeatText()}"
                        BasicText(sub, style = TextStyle(Color(0xFF7A7A7A), 14.sp))
                    }
                    if (editing) Chevron()
                    else ClassicSwitch(a.enabled) { on ->
                        val updated = a.copy(enabled = on)
                        commit(alarms.map { if (it.id == a.id) updated else it })
                        AlarmScheduler.apply(ctx, updated)
                        if (on) ensurePermission()
                    }
                }
                Divider()
            }
        }
    }
}

@Composable
private fun AlarmEditor(
    initial: Alarm,
    isNew: Boolean,
    onCancel: () -> Unit,
    onSave: (Alarm) -> Unit,
    onDelete: () -> Unit,
) {
    var alarm by remember { mutableStateOf(initial) }
    var pickDays by remember { mutableStateOf(false) }
    val pinstripe = rememberPinstripe()
    BackHandler { if (pickDays) pickDays = false else onCancel() }

    if (pickDays) {
        Column(Modifier.fillMaxSize()) {
            DarkNavBar("Wiederholen", left = "Zurück", onLeft = { pickDays = false })
            Column(Modifier.fillMaxSize().background(pinstripe).verticalScroll(rememberScrollState())) {
                Group {
                    DAY_LONG.forEachIndexed { i, name ->
                        if (i > 0) Divider()
                        val d = i + 1
                        SettingsRow("Jeden $name", onClick = {
                            alarm = alarm.copy(days = if (d in alarm.days) alarm.days - d else alarm.days + d)
                        }, trailing = { if (d in alarm.days) Checkmark() })
                    }
                }
            }
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        DarkNavBar(
            if (isNew) "Wecker hinzufügen" else "Wecker bearbeiten",
            left = "Abbrechen", onLeft = onCancel,
            right = "Sichern", rightBlue = true, onRight = { onSave(alarm) },
        )
        Column(Modifier.weight(1f).fillMaxWidth().background(pinstripe).verticalScroll(rememberScrollState())) {
            Group {
                SettingsRow("Wiederholen", value = alarm.repeatText(), chevron = true, onClick = { pickDays = true })
                Divider()
                SettingsRow("Ton", value = "Standard")
                Divider()
                SettingsRow("Schlummern", trailing = { ClassicSwitch(alarm.snooze) { alarm = alarm.copy(snooze = it) } })
                Divider()
                Row(Modifier.fillMaxWidth().height(46.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText("Name", style = TextStyle(Color.Black, 17.sp, FontWeight.Bold))
                    Spacer(Modifier.width(16.dp))
                    BasicTextField(
                        value = alarm.label,
                        onValueChange = { alarm = alarm.copy(label = it) },
                        singleLine = true,
                        textStyle = TextStyle(Color(0xFF385487), 17.sp, textAlign = TextAlign.End),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (!isNew) {
                Box(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    BigButton("Wecker löschen", Red, Modifier.fillMaxWidth(), onDelete)
                }
            }
        }
        WheelHousing {
            Row(Modifier.fillMaxWidth()) {
                Wheel(24, initial.hour, { two(it.toLong()) }, { alarm = alarm.copy(hour = it) }, Modifier.weight(1f))
                Wheel(60, initial.minute, { two(it.toLong()) }, { alarm = alarm.copy(minute = it) }, Modifier.weight(1f))
            }
        }
    }
}

// ---------------- Stoppuhr ----------------

@Composable
private fun StopwatchTab() {
    val s = ClockSession
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(s.swRunning) {
        while (s.swRunning) { withFrameMillis { }; now = System.currentTimeMillis() }
    }
    val total = s.swElapsed(now)
    val lap = total - s.lapStart

    Column(Modifier.fillMaxSize()) {
        DarkNavBar("Stoppuhr")
        Box(
            Modifier.fillMaxWidth().height(130.dp)
                .background(Brush.verticalGradient(listOf(Color(0xFFB4BFC5), Color(0xFFDCE3E6), Color(0xFFE9EEF0))))
        ) {
            BasicText(formatStopwatch(lap), Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 18.dp),
                style = TextStyle(Color(0xFF4A5056), 18.sp, FontWeight.Bold))
            BasicText(formatStopwatch(total), Modifier.align(Alignment.Center).padding(top = 14.dp),
                style = TextStyle(Color(0xFF1E2225), 60.sp, FontWeight.Bold, shadow = Shadow(Color.White, Offset(0f, 2f), 0f)))
        }
        Row(
            Modifier.fillMaxWidth().background(Color(0xFF1E1E1E)).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (s.swRunning) {
                BigButton("Stopp", Red, Modifier.weight(1f)) {
                    s.swAccum = s.swElapsed(System.currentTimeMillis()); s.swRunning = false
                }
                BigButton("Runde", Gray, Modifier.weight(1f)) {
                    val t = s.swElapsed(System.currentTimeMillis())
                    s.laps.add(0, t - s.lapStart); s.lapStart = t
                }
            } else {
                BigButton("Start", Green, Modifier.weight(1f)) {
                    s.swStart = System.currentTimeMillis(); s.swRunning = true
                }
                BigButton("Zurücksetzen", Gray, Modifier.weight(1f)) {
                    s.swAccum = 0; s.lapStart = 0; s.laps.clear(); now = System.currentTimeMillis()
                }
            }
        }
        Column(Modifier.fillMaxSize().background(Color.White).verticalScroll(rememberScrollState())) {
            s.laps.forEachIndexed { i, t ->
                Row(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText("Runde ${s.laps.size - i}", Modifier.weight(1f), style = TextStyle(Color.Black, 17.sp, FontWeight.Bold))
                    BasicText(formatStopwatch(t), style = TextStyle(Color.Black, 17.sp))
                }
                Divider()
            }
        }
    }
}

// ---------------- Timer ----------------

@Composable
private fun TimerTab() {
    val ctx = LocalContext.current
    val s = ClockSession
    val now = rememberNow(250)
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val end = s.timerEnd
    val remaining = when {
        end != null -> (end - now).coerceAtLeast(0)
        s.timerPaused != null -> s.timerPaused!!
        else -> null
    }
    LaunchedEffect(remaining) { if (end != null && remaining == 0L) s.timerFinished() }

    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2A2C33), Color(0xFF101114))))) {
        DarkNavBar("Timer")
        if (remaining == null) {
            WheelHousing {
                Row(Modifier.fillMaxWidth()) {
                    Wheel(24, s.timerHours, { "$it Std." }, { s.timerHours = it }, Modifier.weight(1f))
                    Wheel(60, s.timerMinutes, { "$it Min." }, { s.timerMinutes = it }, Modifier.weight(1f))
                }
            }
        } else {
            val secs = (remaining + 999) / 1000
            Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                BasicText(
                    "${two(secs / 3600)}:${two((secs / 60) % 60)}:${two(secs % 60)}",
                    style = TextStyle(Color.White, 64.sp, FontWeight.Bold, shadow = Shadow(Color.Black, Offset(0f, 3f), 4f)),
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (remaining == null) {
                BigButton("Start", Green, Modifier.fillMaxWidth()) {
                    val dur = (s.timerHours * 3600L + s.timerMinutes * 60L) * 1000L
                    if (dur > 0) {
                        val t = System.currentTimeMillis() + dur
                        s.timerEnd = t
                        AlarmScheduler.scheduleAt(ctx, AlarmScheduler.TIMER_ID, "Timer", t)
                        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                            askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BigButton("Abbrechen", Red, Modifier.weight(1f)) {
                        AlarmScheduler.cancel(ctx, AlarmScheduler.TIMER_ID); s.timerFinished()
                    }
                    if (end != null) {
                        BigButton("Pause", Gray, Modifier.weight(1f)) {
                            AlarmScheduler.cancel(ctx, AlarmScheduler.TIMER_ID)
                            s.timerPaused = (end - System.currentTimeMillis()).coerceAtLeast(0); s.timerEnd = null
                        }
                    } else {
                        BigButton("Fortsetzen", Green, Modifier.weight(1f)) {
                            val t = System.currentTimeMillis() + (s.timerPaused ?: 0)
                            s.timerEnd = t; s.timerPaused = null
                            AlarmScheduler.scheduleAt(ctx, AlarmScheduler.TIMER_ID, "Timer", t)
                        }
                    }
                }
            }
        }
    }
}
