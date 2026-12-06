package de.touch6.springboard.clock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

/** Laufende Stoppuhr und Timer überleben das Schließen der App (solange der Prozess lebt). */
object ClockSession {
    // Stoppuhr
    var swRunning by mutableStateOf(false)
    var swStart by mutableLongStateOf(0L)        // Startzeitpunkt des laufenden Abschnitts
    var swAccum by mutableLongStateOf(0L)        // bisher gesammelte Zeit
    var lapStart by mutableLongStateOf(0L)       // Gesamtzeit beim Beginn der aktuellen Runde
    val laps = mutableStateListOf<Long>()

    fun swElapsed(now: Long) = swAccum + if (swRunning) now - swStart else 0L

    // Timer
    var timerEnd by mutableStateOf<Long?>(null)
    var timerPaused by mutableStateOf<Long?>(null) // verbleibende Zeit, wenn pausiert
    var timerHours by mutableStateOf(0)
    var timerMinutes by mutableStateOf(15)

    fun timerFinished() { timerEnd = null; timerPaused = null }
}

fun two(n: Long) = n.toString().padStart(2, '0')

fun formatStopwatch(ms: Long): String {
    val tenths = (ms / 100) % 10
    val s = (ms / 1000) % 60
    val m = ms / 60_000
    return "${two(m)}:${two(s)},$tenths"
}

/** Analoges Zifferblatt: tagsüber weiß, nachts schwarz. */
fun DrawScope.clockFace(hour: Int, minute: Int, second: Int, night: Boolean) {
    val r = size.minDimension / 2
    val c = center
    val face = if (night) Color(0xFF111111) else Color.White
    val ink = if (night) Color.White else Color(0xFF111111)
    drawCircle(Color.Black.copy(alpha = 0.5f), r, c.copy(y = c.y + 2f))
    drawCircle(
        Brush.verticalGradient(
            if (night) listOf(Color(0xFF2A2A2A), Color(0xFF050505)) else listOf(Color.White, Color(0xFFE2E2E2)),
            c.y - r, c.y + r,
        ),
        r, c,
    )
    drawCircle(if (night) Color(0xFF555555) else Color(0xFF9A9A9A), r, c, style = Stroke(r * 0.04f))
    // Striche
    for (i in 0 until 60) {
        val major = i % 5 == 0
        val a = Math.toRadians(i * 6.0 - 90)
        val r1 = r * (if (major) 0.78f else 0.86f)
        val r2 = r * 0.92f
        drawLine(
            ink.copy(alpha = if (major) 1f else 0.45f),
            Offset(c.x + r1 * cos(a).toFloat(), c.y + r1 * sin(a).toFloat()),
            Offset(c.x + r2 * cos(a).toFloat(), c.y + r2 * sin(a).toFloat()),
            if (major) r * 0.05f else r * 0.02f,
        )
    }
    val hAngle = (hour % 12) * 30f + minute * 0.5f
    val mAngle = minute * 6f + second * 0.1f
    rotate(hAngle, c) { drawLine(ink, c, Offset(c.x, c.y - r * 0.5f), r * 0.09f, StrokeCap.Round) }
    rotate(mAngle, c) { drawLine(ink, c, Offset(c.x, c.y - r * 0.78f), r * 0.06f, StrokeCap.Round) }
    rotate(second * 6f, c) {
        drawLine(Color(0xFFD0281C), Offset(c.x, c.y + r * 0.15f), Offset(c.x, c.y - r * 0.84f), r * 0.025f)
    }
    drawCircle(Color(0xFFD0281C), r * 0.06f, c)
}

/** Dunkle Titelleiste der Uhr-App. */
@Composable
fun DarkNavBar(
    title: String,
    left: String? = null,
    onLeft: () -> Unit = {},
    right: String? = null,
    rightBlue: Boolean = false,
    onRight: () -> Unit = {},
) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(Brush.verticalGradient(listOf(Color(0xFF545454), Color(0xFF2C2C2C), Color(0xFF1A1A1A))))
            .drawBehind { drawLine(Color.Black, Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), 2f) }
    ) {
        BasicText(
            title, Modifier.align(Alignment.Center),
            style = TextStyle(Color.White, 20.sp, FontWeight.Bold, shadow = Shadow(Color.Black, Offset(0f, -2f), 0f)),
        )
        if (left != null) BarButton(left, false, Modifier.align(Alignment.CenterStart).padding(start = 6.dp), onLeft)
        if (right != null) BarButton(right, rightBlue, Modifier.align(Alignment.CenterEnd).padding(end = 6.dp), onRight)
    }
}

@Composable
fun BarButton(label: String, blue: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(5.dp)
    Box(
        modifier
            .height(30.dp)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    if (blue) listOf(Color(0xFF6E9BE5), Color(0xFF2D63CE), Color(0xFF1F55C2))
                    else listOf(Color(0xFF6A6A6A), Color(0xFF3A3A3A), Color(0xFF2A2A2A))
                )
            )
            .border(1.dp, Color.Black.copy(alpha = 0.85f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            label,
            style = TextStyle(Color.White, if (label == "+") 22.sp else 13.sp, FontWeight.Bold,
                shadow = Shadow(Color.Black.copy(0.6f), Offset(0f, -2f), 0f)),
        )
    }
}

/** Großer Knopf (grün = Start, rot = Stopp, grau = Runde). */
@Composable
fun BigButton(label: String, colors: List<Color>, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier
            .height(52.dp)
            .clip(shape)
            .background(Brush.verticalGradient(colors))
            .border(1.dp, Color.Black.copy(alpha = 0.7f), shape)
            .drawBehind { drawLine(Color.White.copy(0.4f), Offset(6f, 2f), Offset(size.width - 6f, 2f), 2f) }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(label, style = TextStyle(Color.White, 20.sp, FontWeight.Bold, shadow = Shadow(Color.Black.copy(0.5f), Offset(0f, -2f), 0f)))
    }
}

val Green = listOf(Color(0xFF7BD67B), Color(0xFF3DAA3D), Color(0xFF2B922B))
val Red = listOf(Color(0xFFF07070), Color(0xFFD12D2D), Color(0xFFB71C1C))
val Gray = listOf(Color(0xFFB8B8B8), Color(0xFF8A8A8A), Color(0xFF707070))

/** Drehrad zur Auswahl (Stunden, Minuten). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Wheel(
    count: Int,
    initial: Int,
    label: (Int) -> String,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    itemHeight: Dp = 40.dp,
) {
    val repeats = 200
    val state = rememberLazyListState((repeats / 2) * count + initial - 2)
    val fling = rememberSnapFlingBehavior(state)
    val itemPx = with(LocalDensity.current) { itemHeight.toPx() }
    val selected by remember {
        derivedStateOf {
            (state.firstVisibleItemIndex + (if (state.firstVisibleItemScrollOffset > itemPx / 2) 1 else 0) + 2) % count
        }
    }
    val update by rememberUpdatedState(onSelected)
    LaunchedEffect(selected) { update(selected) }
    LazyColumn(state = state, flingBehavior = fling, modifier = modifier.height(itemHeight * 5)) {
        items(count * repeats) { i ->
            Box(Modifier.height(itemHeight).fillMaxWidth().padding(horizontal = 14.dp), contentAlignment = Alignment.CenterEnd) {
                BasicText(label(i % count), style = TextStyle(Color(0xFF151515), 24.sp, FontWeight.Bold))
            }
        }
    }
}

/** Gehäuse um die Drehräder: dunkler Rahmen, weißer Zylinder, gläserner Auswahlbalken. */
@Composable
fun WheelHousing(itemHeight: Dp = 40.dp, content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0xFF3B3E47), Color(0xFF1C1D22))))
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(itemHeight * 5)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.White)
        ) {
            content()
            // Zylinder-Schattierung
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(0.55f), 0.32f to Color.Transparent,
                        0.68f to Color.Transparent, 1f to Color.Black.copy(0.55f),
                    )
                )
            )
            // Auswahlbalken
            Box(
                Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .height(itemHeight + 4.dp)
                    .background(Brush.verticalGradient(listOf(Color(0x66E2E8F5), Color(0x558593BE), Color(0x666B7BA8))))
                    .border(1.dp, Color(0x99485573))
            )
        }
    }
}

/** Kleine Symbole für die Reiter. */
enum class TabGlyph { GLOBE, ALARM, STOPWATCH, TIMER }

@Composable
fun TabIcon(glyph: TabGlyph, selected: Boolean, modifier: Modifier) {
    Canvas(modifier) {
        val brush = if (selected) Brush.verticalGradient(listOf(Color(0xFF9FD6FF), Color(0xFF2C8BEA)))
                    else Brush.verticalGradient(listOf(Color(0xFF9A9A9A), Color(0xFF6A6A6A)))
        val r = size.minDimension * 0.36f
        val c = center.copy(y = center.y + size.height * 0.04f)
        val sw = size.minDimension * 0.08f
        when (glyph) {
            TabGlyph.GLOBE -> {
                drawCircle(brush, r, c)
                val line = Color.Black.copy(alpha = 0.55f)
                drawLine(line, Offset(c.x - r, c.y), Offset(c.x + r, c.y), sw * 0.6f)
                drawOval(line, Offset(c.x - r * 0.45f, c.y - r), androidx.compose.ui.geometry.Size(r * 0.9f, r * 2), style = Stroke(sw * 0.6f))
                drawLine(line, Offset(c.x, c.y - r), Offset(c.x, c.y + r), sw * 0.6f)
            }
            TabGlyph.ALARM -> {
                drawCircle(brush, r * 0.42f, Offset(c.x - r * 0.75f, c.y - r * 0.75f))
                drawCircle(brush, r * 0.42f, Offset(c.x + r * 0.75f, c.y - r * 0.75f))
                drawCircle(brush, r, c)
                drawLine(Color.Black.copy(0.6f), c, Offset(c.x, c.y - r * 0.6f), sw, StrokeCap.Round)
                drawLine(Color.Black.copy(0.6f), c, Offset(c.x + r * 0.45f, c.y), sw, StrokeCap.Round)
            }
            TabGlyph.STOPWATCH -> {
                drawRect(brush, Offset(c.x - r * 0.18f, c.y - r * 1.35f), androidx.compose.ui.geometry.Size(r * 0.36f, r * 0.35f))
                drawCircle(brush, r, c)
                drawLine(Color.Black.copy(0.6f), c, Offset(c.x + r * 0.4f, c.y - r * 0.55f), sw, StrokeCap.Round)
            }
            TabGlyph.TIMER -> {
                drawCircle(brush, r, c)
                drawArc(Color.Black.copy(0.45f), -90f, 120f, true, Offset(c.x - r * 0.75f, c.y - r * 0.75f),
                    androidx.compose.ui.geometry.Size(r * 1.5f, r * 1.5f))
            }
        }
    }
}

@Composable
fun TabBar(selected: Int, onSelect: (Int) -> Unit) {
    val tabs = listOf(TabGlyph.GLOBE to "Weltuhr", TabGlyph.ALARM to "Wecker", TabGlyph.STOPWATCH to "Stoppuhr", TabGlyph.TIMER to "Timer")
    Row(
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(Brush.verticalGradient(listOf(Color(0xFF3A3A3A), Color(0xFF141414), Color(0xFF060606))))
            .drawBehind { drawLine(Color.Black, Offset(0f, 0f), Offset(size.width, 0f), 2f) }
            .padding(3.dp)
    ) {
        tabs.forEachIndexed { i, (glyph, label) ->
            val sel = i == selected
            Box(
                Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (sel) Color.White.copy(alpha = 0.13f) else Color.Transparent)
                    .clickable { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                TabIcon(glyph, sel, Modifier.align(Alignment.TopCenter).padding(top = 3.dp).height(28.dp).fillMaxWidth())
                BasicText(
                    label, Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp),
                    style = TextStyle(if (sel) Color.White else Color(0xFF9A9A9A), 10.sp, FontWeight.Bold),
                )
            }
        }
    }
}
