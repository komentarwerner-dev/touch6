package de.touch6.springboard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

data class AlertButton(val label: String, val action: () -> Unit)

private val alertShadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, -2f), 0f)

/** Blauer Glas-Dialog im Stil klassischer Hinweisfenster. */
@Composable
fun ClassicAlert(
    title: String,
    message: String? = null,
    buttons: List<AlertButton>,
    onDismiss: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(284.dp)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(Color(0xF04A5F8C), Color(0xF01B2A4E))))
                .border(2.dp, Color.White.copy(alpha = 0.85f), shape)
                .padding(horizontal = 12.dp, vertical = 14.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText(
                title,
                style = TextStyle(Color.White, 17.sp, FontWeight.Bold, textAlign = TextAlign.Center, shadow = alertShadow),
            )
            if (message != null) {
                Spacer(Modifier.height(8.dp))
                BasicText(
                    message,
                    style = TextStyle(Color.White, 15.sp, textAlign = TextAlign.Center, shadow = alertShadow),
                )
            }
            Spacer(Modifier.height(14.dp))
            buttons.forEach { button ->
                AlertButtonView(button)
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun AlertButtonView(button: AlertButton) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0x55FFFFFF), Color(0x18FFFFFF), Color(0x08FFFFFF))))
            .border(1.dp, Color.Black.copy(alpha = 0.45f), shape)
            .clickable { button.action() },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(button.label, style = TextStyle(Color.White, 17.sp, FontWeight.Bold, shadow = alertShadow))
    }
}
