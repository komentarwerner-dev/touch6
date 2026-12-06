package de.touch6.springboard.settings

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Farben im Stil der klassischen Einstellungen
val SettingsBlue = Color(0xFF385487)
private val GroupBorder = Color(0xFFABADB0)
private val DividerColor = Color(0xFFDADADA)
private val HeaderColor = Color(0xFF4C566C)

private val rowLabel = TextStyle(color = Color.Black, fontSize = 17.sp, fontWeight = FontWeight.Bold)
private val rowValue = TextStyle(color = SettingsBlue, fontSize = 17.sp)
private val headerStyle = TextStyle(
    color = HeaderColor, fontSize = 17.sp, fontWeight = FontWeight.Bold,
    shadow = Shadow(Color.White.copy(alpha = 0.9f), Offset(0f, 2f), 0f),
)
private val footerStyle = TextStyle(
    color = HeaderColor, fontSize = 15.sp, textAlign = TextAlign.Center,
    shadow = Shadow(Color.White.copy(alpha = 0.9f), Offset(0f, 2f), 0f),
)

/** Fein gestreifter blaugrauer Hintergrund. */
@Composable
fun rememberPinstripe(): Brush {
    val density = LocalDensity.current
    return remember(density) {
        val dark = (density.density * 3.5f).toInt().coerceAtLeast(2)
        val light = (density.density * 1.8f).toInt().coerceAtLeast(1)
        val w = dark + light
        val bmp = Bitmap.createBitmap(w, 1, Bitmap.Config.ARGB_8888)
        for (x in 0 until w) bmp.setPixel(x, 0, if (x < dark) 0xFFC5CCD4.toInt() else 0xFFCBD2D9.toInt())
        ShaderBrush(ImageShader(bmp.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
    }
}

/** Blaugraue Titelleiste mit optionalem Zurück-Pfeil. */
@Composable
fun NavBar(title: String, back: String?, onBack: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(Brush.verticalGradient(listOf(Color(0xFFB5C2D3), Color(0xFF8DA0B9), Color(0xFF6D83A1))))
            .drawBehind {
                drawLine(Color.White.copy(alpha = 0.55f), Offset(0f, 0.5f), Offset(size.width, 0.5f), 1f)
                drawLine(Color(0xFF2D3642), Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 2f)
            }
    ) {
        BasicText(
            title,
            Modifier.align(Alignment.Center).padding(horizontal = 90.dp),
            style = TextStyle(
                color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                shadow = Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, -2f), 0f),
            ),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (back != null) {
            BackButton(back, Modifier.align(Alignment.CenterStart).padding(start = 6.dp), onBack)
        }
    }
}

private val ArrowShape = GenericShape { size, _ ->
    val a = size.height * 0.42f
    val r = 5f
    moveTo(a, 0f)
    lineTo(size.width - r, 0f)
    quadraticBezierTo(size.width, 0f, size.width, r)
    lineTo(size.width, size.height - r)
    quadraticBezierTo(size.width, size.height, size.width - r, size.height)
    lineTo(a, size.height)
    lineTo(0f, size.height / 2)
    close()
}

@Composable
private fun BackButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(30.dp)
            .clip(ArrowShape)
            .background(Brush.verticalGradient(listOf(Color(0xFF93A6C0), Color(0xFF5F779A), Color(0xFF4D6589))))
            .border(1.dp, Color(0xFF34445C), ArrowShape)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            label,
            style = TextStyle(
                color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                shadow = Shadow(Color.Black.copy(alpha = 0.5f), Offset(0f, -2f), 0f),
            ),
            maxLines = 1,
        )
    }
}

/** Weiße, abgerundete Gruppe mit optionaler Überschrift und Fußzeile. */
@Composable
fun Group(header: String? = null, footer: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 9.dp)) {
        header?.let { BasicText(it, Modifier.padding(start = 10.dp, bottom = 7.dp), style = headerStyle) }
        val shape = RoundedCornerShape(10.dp)
        Column(
            Modifier.fillMaxWidth().clip(shape).background(Color.White).border(1.dp, GroupBorder, shape),
            content = content,
        )
        footer?.let {
            BasicText(it, Modifier.fillMaxWidth().padding(top = 7.dp, start = 12.dp, end = 12.dp), style = footerStyle)
        }
    }
}

@Composable
fun Divider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(DividerColor))
}

@Composable
fun SettingsRow(
    label: String,
    value: String? = null,
    chevron: Boolean = false,
    icon: ImageBitmap? = null,
    labelColor: Color = Color.Black,
    centered: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (RowScope.() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(46.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Image(icon, null, Modifier.size(30.dp))
            Spacer(Modifier.width(10.dp))
        }
        BasicText(
            label,
            Modifier.weight(1f),
            style = rowLabel.copy(color = labelColor, textAlign = if (centered) TextAlign.Center else TextAlign.Start),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (value != null) BasicText(value, style = rowValue, maxLines = 1)
        trailing?.invoke(this)
        if (chevron) {
            Spacer(Modifier.width(10.dp))
            Chevron()
        }
    }
}

@Composable
fun Chevron() {
    Canvas(Modifier.size(9.dp, 14.dp)) {
        val c = Color(0xFF7F7F7F)
        val w = 2.6.dp.toPx()
        drawLine(c, Offset(1f, 1f), Offset(size.width - 1f, size.height / 2), w, StrokeCap.Round)
        drawLine(c, Offset(size.width - 1f, size.height / 2), Offset(1f, size.height - 1f), w, StrokeCap.Round)
    }
}

@Composable
fun Checkmark() {
    Canvas(Modifier.size(16.dp, 14.dp)) {
        val w = 2.8.dp.toPx()
        drawLine(SettingsBlue, Offset(1f, size.height * 0.55f), Offset(size.width * 0.38f, size.height - 1f), w, StrokeCap.Round)
        drawLine(SettingsBlue, Offset(size.width * 0.38f, size.height - 1f), Offset(size.width - 1f, 1f), w, StrokeCap.Round)
    }
}

/** Kippschalter mit I/O-Beschriftung. */
@Composable
fun ClassicSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    val pill = RoundedCornerShape(50)
    Box(
        Modifier
            .size(79.dp, 27.dp)
            .clip(pill)
            .background(
                if (checked) Brush.verticalGradient(listOf(Color(0xFF1A63C9), Color(0xFF3D8DEA), Color(0xFF5AA4F5)))
                else Brush.verticalGradient(listOf(Color(0xFFDADADA), Color(0xFFF4F4F4), Color(0xFFFFFFFF)))
            )
            .border(1.dp, Color(0xFF8E8E8E), pill)
            .clickable { onChange(!checked) }
    ) {
        if (checked) {
            BasicText("I", Modifier.align(Alignment.Center).offset(x = (-13).dp),
                style = TextStyle(Color.White, 17.sp, FontWeight.Bold, shadow = Shadow(Color.Black.copy(0.4f), Offset(0f, -2f), 0f)))
        } else {
            BasicText("O", Modifier.align(Alignment.Center).offset(x = 13.dp),
                style = TextStyle(Color(0xFF808080), 16.sp, FontWeight.Bold))
        }
        Box(
            Modifier
                .align(if (checked) Alignment.CenterEnd else Alignment.CenterStart)
                .size(27.dp)
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(Color(0xFFD3D3D3), Color(0xFFFFFFFF), Color(0xFFEDEDED))))
                .border(1.dp, Color(0xFF9A9A9A), CircleShape)
        )
    }
}

/** Schieberegler: blau gefüllte Spur, heller Knopf. value von 0 bis 1. */
@Composable
fun ClassicSlider(value: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier) {
    val change by rememberUpdatedState(onChange)
    Canvas(
        modifier
            .height(30.dp)
            .pointerInput(Unit) {
                val knob = 13.dp.toPx()
                fun update(x: Float) = change(((x - knob) / (size.width - 2 * knob)).coerceIn(0f, 1f))
                awaitEachGesture {
                    val down = awaitFirstDown()
                    update(down.position.x)
                    drag(down.id) { update(it.position.x); it.consume() }
                }
            }
    ) {
        val knob = 13.dp.toPx()
        val trackH = 9.dp.toPx()
        val y = size.height / 2
        val x = knob + (size.width - 2 * knob) * value.coerceIn(0f, 1f)
        val r = CornerRadius(trackH / 2)
        drawRoundRect(
            Brush.verticalGradient(listOf(Color(0xFFBDBDBD), Color(0xFFFFFFFF)), y - trackH / 2, y + trackH / 2),
            Offset(knob - trackH / 2, y - trackH / 2), Size(size.width - 2 * knob + trackH, trackH), r,
        )
        drawRoundRect(
            Brush.verticalGradient(listOf(Color(0xFF1A5FC2), Color(0xFF5DA6F6)), y - trackH / 2, y + trackH / 2),
            Offset(knob - trackH / 2, y - trackH / 2), Size(x - knob + trackH / 2, trackH), r,
        )
        drawRoundRect(Color(0xFF7A7A7A), Offset(knob - trackH / 2, y - trackH / 2),
            Size(size.width - 2 * knob + trackH, trackH), r, style = Stroke(1.dp.toPx()))
        drawCircle(Color.Black.copy(alpha = 0.25f), knob, Offset(x, y + 1.5.dp.toPx()))
        drawCircle(Brush.verticalGradient(listOf(Color(0xFFD0D0D0), Color.White), y - knob, y + knob), knob, Offset(x, y))
        drawCircle(Color(0xFF9A9A9A), knob, Offset(x, y), style = Stroke(1.dp.toPx()))
    }
}
