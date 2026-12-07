package de.touch6.springboard.lock

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import de.touch6.springboard.LauncherState
import de.touch6.springboard.ui.StatusBar
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

object LockControl {
    fun canShow(ctx: Context) = Settings.canDrawOverlays(ctx)

    fun start(ctx: Context) {
        if (!canShow(ctx)) return
        runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, LockService::class.java)) }
    }

    fun stop(ctx: Context) {
        ctx.stopService(Intent(ctx, LockService::class.java))
    }
}

/**
 * Wacht im Hintergrund: Sobald das Display ausgeht, wird der Sperrbildschirm vorbereitet,
 * damit er beim Einschalten sofort da ist.
 */
class LockService : Service() {
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_SCREEN_OFF) {
                runCatching {
                    startActivity(
                        Intent(this@LockService, LockActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                    )
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("lock", "Sperrbildschirm", NotificationManager.IMPORTANCE_MIN))
        val n: Notification = NotificationCompat.Builder(this, "lock")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Sperrbildschirm aktiv")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(7, n)
        ContextCompat.registerReceiver(this, receiver, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onDestroy() {
        unregisterReceiver(receiver)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

class LockActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.statusBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        val state = LauncherState.get(this)
        setContent {
            BackHandler { } // Zurück-Taste tut nichts
            LockScreen(state, onUnlock = { unlock() }, onCamera = {
                runCatching { startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE)) }
                finish()
            })
        }
    }

    private fun unlock() {
        val km = getSystemService(KeyguardManager::class.java)
        if (km.isKeyguardLocked) {
            // Bei PIN/Muster fragt Android jetzt danach
            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = finish()
            })
            if (!km.isKeyguardSecure) finish()
        } else finish()
    }
}

@Composable
private fun LockScreen(state: LauncherState, onUnlock: () -> Unit, onCamera: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) { now = System.currentTimeMillis(); delay(60_000 - now % 60_000 + 50) }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val wp = state.theme.lockWallpaper ?: state.theme.wallpaper
        if (wp != null) Image(wp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)

        Column(Modifier.fillMaxSize()) {
            StatusBar(showPercent = state.batteryPercent, background = Brush.verticalGradient(listOf(Color.Black.copy(0.5f), Color.Black.copy(0.5f))))
            // Glasleiste oben mit Uhrzeit und Datum
            Column(
                Modifier.fillMaxWidth().height(110.dp)
                    .background(Brush.verticalGradient(listOf(Color(0x99505050), Color(0xAA1E1E1E), Color(0xCC0A0A0A))))
                    .drawBehind {
                        drawRect(Color.White.copy(alpha = 0.10f), size = size.copy(height = size.height / 2))
                        drawLine(Color.Black, Offset(0f, size.height), Offset(size.width, size.height), 2f)
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BasicText(SimpleDateFormat("H:mm", Locale.GERMANY).format(Date(now)),
                    Modifier.padding(top = 4.dp), style = TextStyle(Color.White, 68.sp, FontWeight.Light))
                BasicText(SimpleDateFormat("EEEE, d. MMMM", Locale.GERMANY).format(Date(now)),
                    style = TextStyle(Color(0xFFDDDDDD), 16.sp, FontWeight.Bold))
            }
            Spacer(Modifier.weight(1f))
            // Glasleiste unten mit Schieber
            Box(
                Modifier.fillMaxWidth().height(110.dp)
                    .background(Brush.verticalGradient(listOf(Color(0xCC0A0A0A), Color(0xAA1E1E1E), Color(0x99505050))))
                    .drawBehind { drawLine(Color.Black, Offset(0f, 0f), Offset(size.width, 0f), 2f) }
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                SlideToUnlock(Modifier.fillMaxWidth(0.78f).align(Alignment.CenterStart), onUnlock)
                // Kamera-Knopf rechts
                Box(
                    Modifier.align(Alignment.CenterEnd).size(46.dp, 56.dp).clip(RoundedCornerShape(8.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFF3A3A3A), Color(0xFF161616))))
                        .border(1.dp, Color(0xFF555555), RoundedCornerShape(8.dp))
                        .clickable(onClick = onCamera),
                    contentAlignment = Alignment.Center,
                ) { CameraGlyph() }
            }
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

@Composable
private fun SlideToUnlock(modifier: Modifier, onDone: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    BoxWithConstraints(
        modifier.height(60.dp).clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF050505), Color(0xFF262626))))
            .border(1.dp, Color(0xFF3C3C3C), shape)
            .padding(4.dp)
    ) {
        val knobW = 70.dp
        val maxPx = with(LocalDensity.current) { (maxWidth - knobW).toPx() }
        var x by remember { mutableFloatStateOf(0f) }
        // Schimmernder Text
        val shimmer by rememberInfiniteTransition(label = "shine").animateFloat(
            -0.3f, 1.3f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart), label = "x",
        )
        val widthPx = with(LocalDensity.current) { maxWidth.toPx() }
        BasicText(
            "entsperren",
            Modifier.align(Alignment.Center).padding(start = 56.dp),
            style = TextStyle(
                brush = Brush.horizontalGradient(
                    listOf(Color(0xFF6E6E6E), Color.White, Color(0xFF6E6E6E)),
                    startX = widthPx * shimmer - 120f, endX = widthPx * shimmer + 120f,
                ),
                fontSize = 22.sp,
                alpha = (1f - x / maxPx.coerceAtLeast(1f)).coerceIn(0f, 1f),
            ),
        )
        Box(
            Modifier
                .offset { IntOffset(x.roundToInt(), 0) }
                .size(knobW, 52.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(Brush.verticalGradient(listOf(Color.White, Color(0xFFD8D8D8), Color(0xFFB5B5B5))))
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragEnd = { if (x > maxPx * 0.88f) { onDone(); x = 0f } else x = 0f },
                        onDragCancel = { x = 0f },
                    ) { _, d -> x = (x + d).coerceIn(0f, maxPx) }
                },
            contentAlignment = Alignment.Center,
        ) {
            ArrowGlyph()
        }
    }
}

@Composable
private fun ArrowGlyph() {
    androidx.compose.foundation.Canvas(Modifier.size(30.dp, 22.dp)) {
        val w = size.width; val h = size.height
        val p = Path().apply {
            moveTo(0f, h * 0.32f); lineTo(w * 0.55f, h * 0.32f); lineTo(w * 0.55f, 0f)
            lineTo(w, h / 2); lineTo(w * 0.55f, h); lineTo(w * 0.55f, h * 0.68f); lineTo(0f, h * 0.68f); close()
        }
        drawPath(p, Brush.verticalGradient(listOf(Color(0xFF9A9A9A), Color(0xFF6A6A6A))))
    }
}

@Composable
private fun CameraGlyph() {
    androidx.compose.foundation.Canvas(Modifier.size(26.dp, 20.dp)) {
        val w = size.width; val h = size.height
        val c = Color(0xFFB0B0B0)
        drawRoundRect(c, Offset(0f, h * 0.22f), size.copy(height = h * 0.78f), androidx.compose.ui.geometry.CornerRadius(4f))
        drawRect(c, Offset(w * 0.32f, 0f), size.copy(width = w * 0.36f, height = h * 0.3f))
        drawCircle(Color(0xFF222222), h * 0.26f, Offset(w / 2, h * 0.6f))
        drawCircle(c, h * 0.16f, Offset(w / 2, h * 0.6f))
    }
}
