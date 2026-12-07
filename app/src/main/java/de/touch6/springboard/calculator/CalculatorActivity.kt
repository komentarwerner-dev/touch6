package de.touch6.springboard.calculator

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import de.touch6.springboard.LauncherState
import de.touch6.springboard.ui.StatusBar
import kotlin.math.E
import kotlin.math.PI

class CalculatorActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideBars()
        val state = LauncherState.get(this)
        setContent { de.touch6.springboard.ui.ClassicFrame(state) { Calculator(state) } }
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

private enum class KeyKind { NUMBER, FUNCTION, OPERATOR, EQUALS, SCIENCE }

private data class Key(
    val label: String,
    val kind: KeyKind,
    val span: Int = 1,
    val active: Boolean = false,
    val action: () -> Unit,
)

@Composable
private fun Calculator(state: LauncherState) {
    val engine = remember { CalcEngine() }
    var version by remember { mutableIntStateOf(0) }
    var radians by remember { mutableStateOf(false) }
    var second by remember { mutableStateOf(false) }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val maxDigits = if (landscape) 16 else 9

    fun act(block: CalcEngine.() -> Unit) { engine.block(); version++ }
    fun unary(f: (Double) -> Double) = act { setValue(f(current)) }
    fun toRad(x: Double) = if (radians) x else Math.toRadians(x)
    fun fromRad(x: Double) = if (radians) x else Math.toDegrees(x)

    @Suppress("UNUSED_EXPRESSION") version // Neuzeichnen nach jeder Taste
    val display = engine.display(maxDigits)
    val op = engine.activeOp

    fun num(c: Char) = Key(if (c == ',') "," else c.toString(), KeyKind.NUMBER) { act { digit(c, maxDigits) } }
    fun opKey(o: Op, label: String = o.symbol) = Key(label, KeyKind.OPERATOR, active = op == o) { act { operator(o) } }

    val clearLabel = if (engine.isTyping) "C" else "AC"
    val basic: List<List<Key>> = listOf(
        listOf(
            Key("mc", KeyKind.FUNCTION) { act { memoryClear() } },
            Key("m+", KeyKind.FUNCTION) { act { memoryAdd() } },
            Key("m−", KeyKind.FUNCTION) { act { memorySub() } },
            Key("mr", KeyKind.FUNCTION, active = engine.memory != 0.0) { act { memoryRecall() } },
        ),
        listOf(
            Key(clearLabel, KeyKind.FUNCTION) { act { clear() } },
            Key("±", KeyKind.FUNCTION) { act { negate() } },
            opKey(Op.DIV), opKey(Op.MUL),
        ),
        listOf(num('7'), num('8'), num('9'), opKey(Op.SUB)),
        listOf(num('4'), num('5'), num('6'), opKey(Op.ADD)),
    )

    val science: List<List<Key>> = listOf(
        listOf(
            Key("(", KeyKind.SCIENCE) { act { openParen() } },
            Key(")", KeyKind.SCIENCE) { act { closeParen() } },
            Key("%", KeyKind.SCIENCE) { act { percent() } },
            Key("2nd", KeyKind.SCIENCE, active = second) { second = !second },
        ),
        listOf(
            Key(if (second) "x³" else "x²", KeyKind.SCIENCE) { unary { if (second) it * it * it else it * it } },
            Key(if (second) "∛x" else "√x", KeyKind.SCIENCE) { unary { if (second) Math.cbrt(it) else Math.sqrt(it) } },
            Key("xʸ", KeyKind.SCIENCE, active = op == Op.POW) { act { operator(Op.POW) } },
            Key("ʸ√x", KeyKind.SCIENCE, active = op == Op.ROOT) { act { operator(Op.ROOT) } },
        ),
        listOf(
            Key(if (second) "sin⁻¹" else "sin", KeyKind.SCIENCE) { unary { if (second) fromRad(Math.asin(it)) else Math.sin(toRad(it)) } },
            Key(if (second) "cos⁻¹" else "cos", KeyKind.SCIENCE) { unary { if (second) fromRad(Math.acos(it)) else Math.cos(toRad(it)) } },
            Key(if (second) "tan⁻¹" else "tan", KeyKind.SCIENCE) { unary { if (second) fromRad(Math.atan(it)) else Math.tan(toRad(it)) } },
            Key(if (radians) "Deg" else "Rad", KeyKind.SCIENCE) { radians = !radians },
        ),
        listOf(
            Key(if (second) "eˣ" else "ln", KeyKind.SCIENCE) { unary { if (second) Math.exp(it) else Math.log(it) } },
            Key(if (second) "10ˣ" else "log", KeyKind.SCIENCE) { unary { if (second) Math.pow(10.0, it) else Math.log10(it) } },
            Key("x!", KeyKind.SCIENCE) { unary { factorial(it) } },
            Key("1/x", KeyKind.SCIENCE) { unary { 1.0 / it } },
        ),
        listOf(
            Key("π", KeyKind.SCIENCE) { act { setValue(PI) } },
            Key("e", KeyKind.SCIENCE) { act { setValue(E) } },
            Key("EE", KeyKind.SCIENCE, active = op == Op.EE) { act { operator(Op.EE) } },
            Key("Rand", KeyKind.SCIENCE) { act { setValue(Math.random()) } },
        ),
    )

    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF2B2B2B), Color(0xFF121212))))
    ) {
        if (!landscape) StatusBar(showPercent = state.batteryPercent)
        Display(display, engine.memory != 0.0, if (radians && landscape) "Rad" else null, landscape)
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(horizontal = 6.dp, vertical = 6.dp)
        ) {
            val gap = 6.dp
            val rows = 6
            val keyH = (maxHeight - gap * (rows - 1)) / rows
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                if (landscape) {
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(gap)) {
                        // erste Reihe der Wissenschaftstasten auf Höhe der Speichertasten
                        science.forEach { row -> KeyRow(row, keyH, gap) }
                        Spacer(Modifier.height(keyH))
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(gap)) {
                    basic.forEach { row -> KeyRow(row, keyH, gap) }
                    // Unterer Block: 1 2 3 / 0 , – mit hohem "="
                    Row(Modifier.fillMaxWidth().height(keyH * 2 + gap), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        Column(Modifier.weight(3f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(gap)) {
                            KeyRow(listOf(num('1'), num('2'), num('3')), keyH, gap)
                            KeyRow(listOf(num('0').copy(span = 2), num(',')), keyH, gap)
                        }
                        CalcKey(Key("=", KeyKind.EQUALS) { act { equals() } }, Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

private fun factorial(x: Double): Double {
    if (x < 0 || x != Math.floor(x)) return Double.NaN
    if (x > 170) return Double.POSITIVE_INFINITY
    var r = 1.0
    for (i in 2..x.toInt()) r *= i
    return r
}

@Composable
private fun KeyRow(keys: List<Key>, height: Dp, gap: Dp) {
    Row(Modifier.fillMaxWidth().height(height), horizontalArrangement = Arrangement.spacedBy(gap)) {
        keys.forEach { CalcKey(it, Modifier.weight(it.span.toFloat()).fillMaxHeight()) }
    }
}

/** Taste mit Verlauf, Glanzkante oben und dunklem Rand. */
@Composable
private fun CalcKey(key: Key, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val colors = when (key.kind) {
        KeyKind.NUMBER -> listOf(Color(0xFF5A5A5A), Color(0xFF3A3A3A), Color(0xFF2C2C2C))
        KeyKind.FUNCTION, KeyKind.OPERATOR, KeyKind.SCIENCE -> listOf(Color(0xFF8A8F96), Color(0xFF656A71), Color(0xFF53585E))
        KeyKind.EQUALS -> listOf(Color(0xFFF7A23A), Color(0xFFEA7A12), Color(0xFFD9650A))
    }
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier
            .clip(shape)
            .background(Brush.verticalGradient(if (pressed) colors.reversed() else colors))
            .drawBehind {
                // Glanzkante oben
                drawLine(Color.White.copy(alpha = 0.35f), Offset(4f, 1.5f), Offset(size.width - 4f, 1.5f), 2f)
            }
            .border(
                if (key.active) 2.dp else 1.dp,
                if (key.active) Color.White.copy(alpha = 0.9f) else Color.Black.copy(alpha = 0.8f),
                shape,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = key.action),
        contentAlignment = Alignment.Center,
    ) {
        val size = when {
            key.kind == KeyKind.SCIENCE -> 17.sp
            key.label.length > 2 -> 18.sp
            key.kind == KeyKind.FUNCTION && key.label.first().isLetter() -> 20.sp
            else -> 28.sp
        }
        BasicText(
            key.label,
            style = TextStyle(
                color = Color.White, fontSize = size, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                shadow = Shadow(Color.Black.copy(alpha = 0.7f), Offset(0f, -2f), 0f),
            ),
        )
    }
}

/** Helle, leicht bläuliche Anzeige mit großen, dunklen Ziffern. */
@Composable
private fun Display(text: String, memory: Boolean, mode: String?, landscape: Boolean) {
    val height = if (landscape) 72.dp else 104.dp
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .windowInsetsPadding(WindowInsets.displayCutout)
            .background(Brush.verticalGradient(listOf(Color(0xFFB4BFC5), Color(0xFFDCE3E6), Color(0xFFE9EEF0))))
            .drawBehind {
                drawLine(Color.Black.copy(alpha = 0.5f), Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), 2f)
                // sanfter Schatten oben
                drawRect(Brush.verticalGradient(listOf(Color.Black.copy(0.25f), Color.Transparent), 0f, 18f))
            }
            .padding(horizontal = 16.dp)
    ) {
        Row(Modifier.align(Alignment.TopStart).padding(top = 8.dp)) {
            if (memory) BasicText("M", style = TextStyle(Color(0xFF3A3F44), 14.sp, FontWeight.Bold))
            if (mode != null) BasicText("  $mode", style = TextStyle(Color(0xFF3A3F44), 14.sp, FontWeight.Bold))
        }
        val len = text.length
        val fontSize = when {
            landscape -> if (len > 18) 34.sp else 44.sp
            len <= 9 -> 64.sp
            len <= 11 -> 52.sp
            len <= 13 -> 44.sp
            else -> 36.sp
        }
        BasicText(
            text,
            Modifier.align(Alignment.BottomEnd).padding(bottom = 4.dp),
            style = TextStyle(
                color = Color(0xFF1E2225), fontSize = fontSize, fontWeight = FontWeight.Bold, textAlign = TextAlign.End,
                shadow = Shadow(Color.White.copy(alpha = 0.8f), Offset(0f, 2f), 0f),
            ),
            maxLines = 1,
        )
    }
}
