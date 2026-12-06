package de.touch6.springboard.clock

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Vollbild beim Klingeln: Uhrzeit, Schlummern-Knopf und Schieberegler zum Stoppen. */
class RingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        val id = intent.getIntExtra("id", 0)
        val label = intent.getStringExtra("label") ?: "Wecker"
        val isTimer = id == AlarmScheduler.TIMER_ID
        val canSnooze = Ringer.canSnooze(this, id)
        setContent {
            Column(
                Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1C2230), Color.Black))).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(60.dp))
                BasicText(SimpleDateFormat("H:mm", Locale.GERMANY).format(Date()),
                    style = TextStyle(Color.White, 84.sp, FontWeight.Light))
                BasicText(if (isTimer) "Timer abgelaufen" else label, style = TextStyle(Color(0xFFCCCCCC), 24.sp, FontWeight.Bold))
                Spacer(Modifier.weight(1f))
                if (canSnooze) {
                    BigButton("Schlummern", Gray, Modifier.fillMaxWidth()) { Ringer.snooze(this@RingActivity, id, label); finish() }
                    Spacer(Modifier.height(24.dp))
                }
                SlideToStop { Ringer.stop(this@RingActivity); finish() }
                Spacer(Modifier.height(40.dp))
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun SlideToStop(onDone: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(64.dp).clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF0E0E0E), Color(0xFF2A2A2A))))
            .border(1.dp, Color(0xFF444444), shape)
            .padding(5.dp)
    ) {
        val knobW = 76.dp
        val maxPx = with(LocalDensity.current) { (maxWidth - knobW).toPx() }
        var x by remember { mutableFloatStateOf(0f) }
        BasicText("zum Stoppen streichen", Modifier.align(Alignment.Center).padding(start = 60.dp),
            style = TextStyle(Color.White.copy(alpha = 0.75f), 18.sp))
        Box(
            Modifier
                .offset { IntOffset(x.roundToInt(), 0) }
                .size(knobW, 54.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFFF4F4F4), Color(0xFFBDBDBD))))
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragEnd = { if (x > maxPx * 0.85f) onDone() else x = 0f },
                    ) { _, d -> x = (x + d).coerceIn(0f, maxPx) }
                },
            contentAlignment = Alignment.Center,
        ) {
            BasicText("➜", style = TextStyle(Color(0xFF666666), 26.sp, FontWeight.Bold))
        }
    }
}
