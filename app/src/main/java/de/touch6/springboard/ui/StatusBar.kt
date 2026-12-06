package de.touch6.springboard.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicText
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val barText = TextStyle(color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)

@Composable
fun StatusBar(carrier: String = "iPod") {
    val time by rememberClock()
    val battery by rememberBattery()
    val wifi by rememberWifiLevel()

    Box(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.8f), Color.Black.copy(alpha = 0.6f))))
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top))
            .height(20.dp)
            .padding(horizontal = 6.dp)
    ) {
        Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
            Label(carrier)
            Spacer(Modifier.width(5.dp))
            WifiIcon(wifi)
        }
        Label(time, Modifier.align(Alignment.Center))
        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
            if (battery.charging) {
                ChargingBolt()
                Spacer(Modifier.width(3.dp))
            }
            Label("${(battery.level * 100).toInt()} %")
            Spacer(Modifier.width(4.dp))
            BatteryIcon(battery.level)
        }
    }
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) = BasicText(text, modifier, style = barText)

@Composable
private fun WifiIcon(level: Int) {
    if (level < 0) return
    Canvas(Modifier.size(width = 15.dp, height = 11.dp)) {
        val cx = size.width / 2
        val cy = size.height
        val stroke = size.height / 4.2f
        for (i in 1..3) {
            val active = i <= level
            val color = if (active) Color.White else Color.White.copy(alpha = 0.3f)
            val r = size.height * i / 3f - stroke / 2
            if (i == 1) {
                drawArc(color, 225f, 90f, useCenter = true,
                    topLeft = Offset(cx - r - stroke / 2, cy - r - stroke / 2),
                    size = Size((r + stroke / 2) * 2, (r + stroke / 2) * 2))
            } else {
                drawArc(color, 225f, 90f, useCenter = false,
                    topLeft = Offset(cx - r, cy - r), size = Size(r * 2, r * 2),
                    style = Stroke(width = stroke))
            }
        }
    }
}

@Composable
private fun BatteryIcon(level: Float) {
    Canvas(Modifier.size(width = 24.dp, height = 11.dp)) {
        val nub = 2.dp.toPx()
        val sw = 1.dp.toPx()
        val bodyW = size.width - nub
        drawRoundRect(Color.White, topLeft = Offset(sw / 2, sw / 2),
            size = Size(bodyW - sw, size.height - sw), cornerRadius = CornerRadius(2.dp.toPx()),
            style = Stroke(sw))
        drawRect(Color.White, topLeft = Offset(bodyW, size.height * 0.3f), size = Size(nub, size.height * 0.4f))
        val pad = 2.dp.toPx()
        drawRect(Color.White, topLeft = Offset(pad, pad),
            size = Size((bodyW - pad * 2) * level.coerceIn(0f, 1f), size.height - pad * 2))
    }
}

@Composable
private fun ChargingBolt() {
    Canvas(Modifier.size(width = 7.dp, height = 11.dp)) {
        val w = size.width; val h = size.height
        val p = Path().apply {
            moveTo(w * 0.65f, 0f); lineTo(0f, h * 0.58f); lineTo(w * 0.45f, h * 0.58f)
            lineTo(w * 0.35f, h); lineTo(w, h * 0.42f); lineTo(w * 0.55f, h * 0.42f); close()
        }
        drawPath(p, Color.White)
    }
}

@Composable
private fun rememberClock(): State<String> {
    val ctx = LocalContext.current
    return produceState(formatTime(ctx)) {
        while (true) {
            value = formatTime(ctx)
            val now = System.currentTimeMillis()
            delay(60_000 - now % 60_000 + 50)
        }
    }
}

private fun formatTime(ctx: Context): String {
    val pattern = if (DateFormat.is24HourFormat(ctx)) "H:mm" else "h:mm a"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date())
}

data class Battery(val level: Float, val charging: Boolean)

private fun Intent.toBattery(): Battery {
    val level = getIntExtra(BatteryManager.EXTRA_LEVEL, 100)
    val scale = getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
    val status = getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    return Battery(level / scale.toFloat(), charging)
}

@Composable
private fun rememberBattery(): State<Battery> {
    val ctx = LocalContext.current
    val state = remember { mutableStateOf(Battery(1f, false)) }
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { state.value = i.toBattery() }
        }
        ContextCompat.registerReceiver(
            ctx, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED
        )?.let { state.value = it.toBattery() }
        onDispose { ctx.unregisterReceiver(receiver) }
    }
    return state
}

/** -1 = kein WLAN, sonst 1..3 Balken */
@Composable
private fun rememberWifiLevel(): State<Int> {
    val ctx = LocalContext.current
    val state = remember { mutableStateOf(-1) }
    DisposableEffect(Unit) {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                val rssi = caps.signalStrength
                state.value = when {
                    rssi == NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED -> 3
                    rssi >= -60 -> 3
                    rssi >= -72 -> 2
                    else -> 1
                }
            }
            override fun onLost(network: Network) { state.value = -1 }
        }
        cm.registerNetworkCallback(request, callback)
        onDispose { cm.unregisterNetworkCallback(callback) }
    }
    return state
}
