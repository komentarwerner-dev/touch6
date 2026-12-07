package de.touch6.springboard.compass

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import de.touch6.springboard.LauncherState
import de.touch6.springboard.ui.StatusBar
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

class CompassActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(de.touch6.springboard.ui.barsToHide(window.context))
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        val state = LauncherState.get(this)
        setContent { de.touch6.springboard.ui.ClassicFrame(state) { CompassApp(state) } }
    }
}

private fun direction(deg: Int) = listOf("N", "NO", "O", "SO", "S", "SW", "W", "NW")[((deg + 22) % 360) / 45]

@Composable
private fun CompassApp(state: LauncherState) {
    val ctx = LocalContext.current
    var heading by remember { mutableFloatStateOf(0f) }  // geglättet, fortlaufend (ohne Sprung bei 0/360)
    var accuracy by remember { mutableIntStateOf(3) }
    DisposableEffect(Unit) {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val rot = FloatArray(9); val ori = FloatArray(3)
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rot, e.values)
                SensorManager.getOrientation(rot, ori)
                val target = ((Math.toDegrees(ori[0].toDouble()) + 360) % 360).toFloat()
                var diff = target - (heading % 360 + 360) % 360
                if (diff > 180) diff -= 360
                if (diff < -180) diff += 360
                heading += diff * 0.15f
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) { accuracy = a }
        }
        sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose { sm.unregisterListener(l) }
    }
    val deg = (((heading % 360) + 360) % 360).roundToInt() % 360

    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2A2A2A), Color.Black))),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        StatusBar(showPercent = state.batteryPercent)
        Spacer(Modifier.height(30.dp))
        Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp).aspectRatio(1f)) {
            Canvas(Modifier.fillMaxSize()) {
                val c = center
                val r = size.minDimension / 2
                // Gehäuse
                drawCircle(Brush.verticalGradient(listOf(Color(0xFF8A8A8A), Color(0xFF2A2A2A)), c.y - r, c.y + r), r, c)
                drawCircle(Brush.radialGradient(listOf(Color(0xFF1E1E1E), Color(0xFF050505)), c, r), r * 0.95f, c)
                // Drehende Skala
                rotate(-heading, c) {
                    for (i in 0 until 360 step 2) {
                        val a = Math.toRadians(i - 90.0)
                        val long = i % 30 == 0; val mid = i % 10 == 0
                        val r1 = r * (if (long) 0.76f else if (mid) 0.8f else 0.84f)
                        drawLine(Color.White.copy(if (mid) 1f else 0.5f),
                            Offset(c.x + r1 * cos(a).toFloat(), c.y + r1 * sin(a).toFloat()),
                            Offset(c.x + r * 0.88f * cos(a).toFloat(), c.y + r * 0.88f * sin(a).toFloat()),
                            if (long) 4f else 2f)
                    }
                    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        textAlign = android.graphics.Paint.Align.CENTER
                    }
                    for (i in 0 until 360 step 30) {
                        val a = Math.toRadians(i - 90.0)
                        val letter = mapOf(0 to "N", 90 to "O", 180 to "S", 270 to "W")[i]
                        val rr = r * (if (letter != null) 0.58f else 0.66f)
                        paint.textSize = if (letter != null) r * 0.16f else r * 0.075f
                        paint.color = if (letter == "N") android.graphics.Color.rgb(230, 60, 50) else android.graphics.Color.WHITE
                        paint.isFakeBoldText = letter != null
                        val x = c.x + rr * cos(a).toFloat(); val y = c.y + rr * sin(a).toFloat() + paint.textSize * 0.35f
                        drawContext.canvas.nativeCanvas.apply {
                            save(); rotate(i.toFloat(), x, y - paint.textSize * 0.35f)
                            drawText(letter ?: i.toString(), x, y, paint)
                            restore()
                        }
                    }
                }
                // Fadenkreuz in der Mitte
                drawLine(Color.White.copy(0.35f), Offset(c.x - r * 0.25f, c.y), Offset(c.x + r * 0.25f, c.y), 2f)
                drawLine(Color.White.copy(0.35f), Offset(c.x, c.y - r * 0.25f), Offset(c.x, c.y + r * 0.25f), 2f)
                // Feste Markierung oben
                drawPath(Path().apply {
                    moveTo(c.x, c.y - r * 0.98f); lineTo(c.x - r * 0.04f, c.y - r * 0.86f); lineTo(c.x + r * 0.04f, c.y - r * 0.86f); close()
                }, Color(0xFFE6392F))
                drawLine(Color.White, Offset(c.x, c.y - r * 0.9f), Offset(c.x, c.y - r * 0.7f), 4f)
                drawCircle(Color.White.copy(0.15f), r * 0.95f, c, style = Stroke(2f))
            }
        }
        Spacer(Modifier.height(24.dp))
        BasicText("$deg° ${direction(deg)}", style = TextStyle(Color.White, 44.sp, FontWeight.Light))
        if (accuracy < SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM) {
            BasicText("Ungenau – bewege das Gerät in einer Acht.", Modifier.padding(16.dp),
                style = TextStyle(Color(0xFFFFB74D), 15.sp))
        }
        Spacer(Modifier.weight(1f))
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}
