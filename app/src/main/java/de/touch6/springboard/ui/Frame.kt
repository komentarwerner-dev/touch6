package de.touch6.springboard.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.provider.Settings
import android.view.Surface
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import de.touch6.springboard.LauncherState
import de.touch6.springboard.MainActivity
import de.touch6.springboard.system.Recents
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Welche Systemleisten ausgeblendet werden: mit Rahmen beide, sonst nur die Statusleiste. */
fun barsToHide(ctx: Context): Int =
    if (LauncherState.get(ctx).frameEnabled) WindowInsetsCompat.Type.systemBars() else WindowInsetsCompat.Type.statusBars()

/**
 * Schwarzer Gerät-Rahmen wie beim iPod: oben ein Rand (verdeckt die Selfie-Kamera),
 * unten die runde Home-Taste. Einmal drücken = Home, lange oder doppelt = Multitasking-Leiste.
 */
@Composable
fun ClassicFrame(state: LauncherState, isLauncher: Boolean = false, content: @Composable () -> Unit) {
    if (!state.frameEnabled) { content(); return }
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    var tray by remember { mutableStateOf(false) }

    // Eigene Apps für die Multitasking-Leiste merken
    if (!isLauncher && activity != null) {
        val lifecycle = LocalLifecycleOwner.current
        DisposableEffect(lifecycle) {
            val obs = LifecycleEventObserver { _, e ->
                if (e == Lifecycle.Event.ON_RESUME) Recents.record(ctx, activity.componentName.flattenToString())
                if (e == Lifecycle.Event.ON_PAUSE) tray = false
            }
            lifecycle.lifecycle.addObserver(obs)
            onDispose { lifecycle.lifecycle.removeObserver(obs) }
        }
    }

    fun home() {
        if (tray) { tray = false; return }
        if (isLauncher) state.homePresses++
        else ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
    }
    BackHandler(enabled = tray) { tray = false }

    val cutout = WindowInsets.displayCutout.asPaddingValues()
    // Symmetrisch wie beim iPod: oben so breit wie unten (mindestens so hoch wie die Kamera-Aussparung)
    val bottomBezel = 66.dp
    val topBezel = maxOf(cutout.calculateTopPadding(), bottomBezel)
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    @Suppress("DEPRECATION")
    val rotation = (ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation

    val screen: @Composable (Modifier) -> Unit = { m -> TrayArea(state, tray, { tray = false }, m, content) }
    val homeBar: @Composable (Modifier) -> Unit = { m ->
        Box(m.background(Color.Black), contentAlignment = Alignment.Center) {
            HomeButton(onPress = { home() }, onLong = { tray = !tray })
        }
    }

    if (!landscape) {
        Column(Modifier.fillMaxSize().background(Color.Black)) {
            Spacer(Modifier.height(topBezel))
            screen(Modifier.weight(1f).fillMaxWidth())
            homeBar(Modifier.fillMaxWidth().height(topBezel))
        }
    } else {
        // Quer: Home-Taste auf der Seite, auf die der untere Rand gedreht wurde
        val side = maxOf(cutout.calculateLeftPadding(androidx.compose.ui.unit.LayoutDirection.Ltr),
            cutout.calculateRightPadding(androidx.compose.ui.unit.LayoutDirection.Ltr), bottomBezel)
        val homeRight = rotation != Surface.ROTATION_270
        Row(Modifier.fillMaxSize().background(Color.Black)) {
            if (homeRight) Spacer(Modifier.width(side)) else homeBar(Modifier.width(side).fillMaxHeight())
            screen(Modifier.weight(1f).fillMaxHeight())
            if (homeRight) homeBar(Modifier.width(side).fillMaxHeight()) else Spacer(Modifier.width(side))
        }
    }
}

/** Runde Home-Taste mit dem kleinen abgerundeten Quadrat. */
@Composable
private fun HomeButton(onPress: () -> Unit, onLong: () -> Unit) {
    val view = LocalView.current
    var pressed by remember { mutableStateOf(false) }
    Canvas(
        Modifier.size(50.dp).pointerInput(Unit) {
            detectTapGestures(
                onPress = { pressed = true; tryAwaitRelease(); pressed = false },
                onTap = { view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); onPress() },
                onDoubleTap = { onLong() },
                onLongPress = { view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); onLong() },
            )
        }
    ) {
        val r = size.minDimension / 2
        drawCircle(Brush.verticalGradient(listOf(Color(0xFF2E2E2E), Color(0xFF050505))), r, center)
        drawCircle(Brush.verticalGradient(listOf(Color(0xFF4A4A4A), Color(0xFF151515))), r, center, style = Stroke(2.dp.toPx()))
        if (pressed) drawCircle(Color.White.copy(alpha = 0.08f), r, center)
        val s = r * 0.62f
        drawRoundRect(
            Color.White.copy(alpha = 0.55f), Offset(center.x - s / 2, center.y - s / 2), Size(s, s),
            CornerRadius(s * 0.25f), style = Stroke(1.4.dp.toPx()),
        )
    }
}

/** Bildschirm, der sich für die Multitasking-Leiste nach oben schiebt. */
@Composable
private fun TrayArea(state: LauncherState, open: Boolean, onClose: () -> Unit, modifier: Modifier, content: @Composable () -> Unit) {
    val trayHeight = 108.dp
    val density = LocalDensity.current
    val shift by animateFloatAsState(if (open) with(density) { trayHeight.toPx() } else 0f, label = "tray")
    Box(modifier) {
        if (shift > 0f) Tray(state, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(trayHeight), onClose)
        Box(Modifier.fillMaxSize().graphicsLayer { translationY = -shift }) {
            content()
            if (open) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f))
                .pointerInput(Unit) { detectTapGestures { onClose() } })
        }
    }
}

@Composable
private fun Tray(state: LauncherState, modifier: Modifier, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val linen = rememberLinenBrush(state.theme.linen)
    var reload by remember { mutableStateOf(0) }
    var editing by remember { mutableStateOf(false) }
    val recents by produceState(emptyList<de.touch6.springboard.AppEntry>(), state.apps, reload) {
        value = withContext(Dispatchers.IO) { Recents.list(ctx, state.apps) }
    }
    Box(modifier.background(linen).pointerInput(Unit) { detectTapGestures { editing = false } }) {
        Box(Modifier.fillMaxWidth().height(6.dp).background(Brush.verticalGradient(listOf(Color.Black.copy(0.7f), Color.Transparent))))
        if (recents.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                BasicText(
                    if (Recents.hasAccess(ctx)) "Keine zuletzt benutzten Apps" else "Für fremde Apps braucht die Leiste Zugriff auf die Nutzungsdaten.",
                    style = TextStyle(Color(0xFFCCCCCC), 14.sp, textAlign = TextAlign.Center),
                )
                if (!Recents.hasAccess(ctx)) {
                    BasicText("Erlauben", Modifier.padding(top = 6.dp).clip(RoundedCornerShape(5.dp))
                        .background(Color(0xFF3D6FC4)).clickable {
                            runCatching { ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }.padding(horizontal = 12.dp, vertical = 5.dp), style = TextStyle(Color.White, 14.sp, FontWeight.Bold))
                }
            }
        } else {
            Row(
                Modifier.fillMaxSize().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                recents.forEach { app ->
                    fun close() { Recents.dismiss(ctx, app); reload++ }
                    Column(
                        Modifier.width(84.dp).pointerInput(app.key, editing) {
                            detectTapGestures(
                                // Lange drücken: wackeln + rotes Minus, wie beim Original
                                onLongPress = { editing = true },
                                onTap = { if (editing) close() else { onClose(); launchApp(ctx, view, app, Rect.Zero) } },
                            )
                        },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.size(58.dp).wiggle(editing, app.key.hashCode())) {
                            rememberIcon(app, state)?.let { Image(it, null, Modifier.fillMaxSize()) }
                            if (editing) MinusBadge(Modifier.align(Alignment.TopStart).offset((-8).dp, (-8).dp))
                        }
                        BasicText(state.labelOf(app), Modifier.padding(top = 4.dp), style = labelStyle.copy(fontSize = 12.sp),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Rotes Minus zum Beenden. */
@Composable
private fun MinusBadge(modifier: Modifier) {
    Canvas(modifier.size(24.dp)) {
        val r = size.minDimension / 2
        drawCircle(Brush.verticalGradient(listOf(Color(0xFFF7685E), Color(0xFFC01208))), r, center)
        drawCircle(Color.White, r - 1.dp.toPx(), center, style = Stroke(2.dp.toPx()))
        drawLine(Color.White, Offset(center.x - r * 0.42f, center.y), Offset(center.x + r * 0.42f, center.y), 3.dp.toPx())
    }
}
