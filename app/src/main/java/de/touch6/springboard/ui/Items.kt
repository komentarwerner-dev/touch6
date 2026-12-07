package de.touch6.springboard.ui

import android.app.ActivityOptions
import android.content.Context
import android.content.pm.LauncherApps
import android.view.View
import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.touch6.springboard.AppEntry
import de.touch6.springboard.AppItem
import de.touch6.springboard.FolderItem
import de.touch6.springboard.Item
import de.touch6.springboard.LauncherState
import de.touch6.springboard.Placeholder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random

val labelStyle = TextStyle(
    color = Color.White,
    fontSize = 13.sp,
    fontWeight = FontWeight.Bold,
    textAlign = TextAlign.Center,
    shadow = Shadow(Color.Black.copy(alpha = 0.85f), Offset(0f, 2f), 3f),
)

/** Gemeinsame Infos, die jedes Icon braucht. */
class IconEnv(
    val state: LauncherState,
    val appsByKey: Map<String, AppEntry>,
    val iconSize: Dp,
    val editing: Boolean,
    val labelSize: androidx.compose.ui.unit.TextUnit,
    val onOpenFolder: (FolderItem, Rect) -> Unit,
)

/** Ein Platz im Raster, im Dock oder im Ordner. */
@Composable
fun ItemView(
    item: Item,
    env: IconEnv,
    reflection: Boolean = false,
    showLabel: Boolean = true,
    highlight: Boolean = false,
) {
    when (item) {
        Placeholder -> Spacer(Modifier.size(env.iconSize))
        is AppItem -> env.appsByKey[item.key]?.let { AppIcon(it, env, reflection, showLabel) }
        is FolderItem -> FolderIcon(item, env, showLabel, highlight)
    }
}

@Composable
fun AppIcon(entry: AppEntry, env: IconEnv, reflection: Boolean = false, showLabel: Boolean = true) {
    val context = LocalContext.current
    val view = LocalView.current
    val state = env.state
    val bitmap = rememberIcon(entry, state)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val label = state.labelOf(entry)
    val iconSize = env.iconSize

    Column(
        Modifier
            .width(iconSize + 22.dp)
            .clickable(interactionSource = interaction, indication = null, enabled = !env.editing) {
                launchApp(context, view, entry, bounds)
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(iconSize)
                .wiggle(env.editing, entry.key.hashCode())
                .onGloballyPositioned { bounds = it.boundsInWindow() }
        ) {
            if (bitmap != null) {
                Image(
                    bitmap, label, Modifier.fillMaxSize(),
                    colorFilter = if (pressed) ColorFilter.tint(Color.Black.copy(alpha = 0.4f), BlendMode.SrcAtop) else null,
                )
            } else {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(iconSize * 0.175f)).background(Color.White.copy(alpha = 0.2f)))
            }
            if (env.editing && entry.isDeletable()) DeleteBadge()
            if (entry.packageName != context.packageName) CountBadge(de.touch6.springboard.system.Badges.counts[entry.packageName] ?: 0)
        }
        if (!showLabel) return@Column
        if (reflection) {
            Box(Modifier.width(iconSize).height(iconSize * 0.32f)) {
                bitmap?.let { Reflection(it, Modifier.fillMaxSize()) }
                BasicText(label, Modifier.fillMaxWidth().padding(top = 3.dp), style = labelStyle.copy(fontSize = env.labelSize),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            BasicText(label, Modifier.fillMaxWidth().padding(top = 4.dp), style = labelStyle.copy(fontSize = env.labelSize),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun rememberIcon(entry: AppEntry, state: LauncherState): ImageBitmap? {
    val bitmap by produceState(state.icons.peek(entry.key), entry.key, state.iconVersion) {
        value = withContext(Dispatchers.IO) { state.icons.load(entry) }
    }
    return bitmap
}

fun AppEntry.isDeletable(): Boolean =
    (info.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0

/** Ordner-Icon: dunkle, eingelassene Mulde mit bis zu neun Mini-Icons. */
@Composable
fun FolderIcon(folder: FolderItem, env: IconEnv, showLabel: Boolean = true, highlight: Boolean = false) {
    val iconSize = env.iconSize
    val shape = RoundedCornerShape(iconSize * 0.175f)
    var bounds by remember { mutableStateOf(Rect.Zero) }
    Column(
        Modifier
            .width(iconSize + 30.dp)
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }, enabled = !env.editing) {
                env.onOpenFolder(folder, bounds)
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(iconSize)
                .onGloballyPositioned { bounds = it.boundsInRoot() }
                .wiggle(env.editing, folder.id.hashCode())
                .graphicsLayer { if (highlight) { scaleX = 1.2f; scaleY = 1.2f } }
        ) {
          val folderCount = folder.apps.mapNotNull { env.appsByKey[it]?.packageName }.distinct()
              .sumOf { de.touch6.springboard.system.Badges.counts[it] ?: 0 }
          Box(Modifier.fillMaxSize().clip(shape).background(Color.Black.copy(alpha = 0.42f))) {
            // Innenschatten oben, Lichtkante unten → wirkt eingelassen
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.55f),
                        0.22f to Color.Transparent,
                        0.9f to Color.Transparent,
                        1f to Color.White.copy(alpha = 0.18f),
                    )
                )
            )
            Box(Modifier.fillMaxSize().border(1.dp, Brush.verticalGradient(listOf(Color.Black.copy(0.6f), Color.White.copy(0.45f))), shape))
            val pad = iconSize * 0.13f
            val gap = iconSize * 0.05f
            val mini = (iconSize - pad * 2 - gap * 2) / 3
            Column(Modifier.padding(pad)) {
                folder.apps.take(9).chunked(3).forEachIndexed { r, row ->
                    if (r > 0) Spacer(Modifier.height(gap))
                    Row {
                        row.forEachIndexed { c, key ->
                            if (c > 0) Spacer(Modifier.width(gap))
                            val app = env.appsByKey[key]
                            Box(Modifier.size(mini)) {
                                if (app != null) rememberIcon(app, env.state)?.let {
                                    Image(it, null, Modifier.fillMaxSize())
                                }
                            }
                        }
                    }
                }
            }
          }
          CountBadge(folderCount)
        }
        if (showLabel) {
            Box(Modifier.size(0.dp)) {}
            BasicText(folder.name, Modifier.fillMaxWidth().padding(top = 4.dp), style = labelStyle.copy(fontSize = env.labelSize),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Rotes Zahlen-Kennzeichen oben rechts am Icon. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.CountBadge(count: Int) {
    if (count <= 0) return
    val text = if (count > 99) "99+" else count.toString()
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .offset(9.dp, (-9).dp)
            .height(24.dp)
            .width(if (text.length == 1) 24.dp else (14 + text.length * 9).dp)
            .clip(RoundedCornerShape(50))
            .background(Color.White)
            .padding(2.dp)
            .clip(RoundedCornerShape(50))
            .background(Brush.verticalGradient(listOf(Color(0xFFF7685E), Color(0xFFD61A10), Color(0xFFC01208)))),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.fillMaxWidth().height(9.dp).align(Alignment.TopCenter).background(Color.White.copy(alpha = 0.22f)))
        BasicText(text, style = TextStyle(Color.White, 13.sp, FontWeight.Bold))
    }
}

/** Schwarzes Kreuz-Abzeichen zum Löschen. */
@Composable
private fun DeleteBadge() {
    Canvas(Modifier.offset((-8).dp, (-8).dp).size(24.dp)) {
        val r = size.minDimension / 2
        drawCircle(Color.Black.copy(alpha = 0.85f), r)
        drawCircle(Color.White, r - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
        val d = r * 0.38f
        val c = center
        drawLine(Color.White, Offset(c.x - d, c.y - d), Offset(c.x + d, c.y + d), 2.4.dp.toPx())
        drawLine(Color.White, Offset(c.x + d, c.y - d), Offset(c.x - d, c.y + d), 2.4.dp.toPx())
    }
}

/** Wackeln im Bearbeiten-Modus, jedes Icon leicht versetzt. */
@Composable
fun Modifier.wiggle(enabled: Boolean, seed: Int): Modifier {
    if (!enabled) return this
    val transition = rememberInfiniteTransition(label = "wiggle")
    val duration = 115 + (seed and 0x1F)
    val angle by transition.animateFloat(
        initialValue = -1.7f, targetValue = 1.7f,
        animationSpec = infiniteRepeatable(tween(duration, easing = LinearEasing), RepeatMode.Reverse),
        label = "angle",
    )
    return this.graphicsLayer { rotationZ = if (seed % 2 == 0) angle else -angle }
}

/** Gespiegeltes, nach unten ausblendendes Icon. */
@Composable
fun Reflection(image: ImageBitmap, modifier: Modifier) {
    Canvas(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        val w = size.width.toInt()
        scale(1f, -1f, pivot = Offset(size.width / 2f, 0f)) {
            drawImage(image, dstOffset = IntOffset(0, -w), dstSize = IntSize(w, w), alpha = 0.35f)
        }
        drawRect(
            Brush.verticalGradient(listOf(Color.Black, Color.Transparent), 0f, size.height),
            blendMode = BlendMode.DstIn,
        )
    }
}

/** Stoff-Struktur für Ordner – selbst erzeugt, oder linen.png aus dem Theme. */
@Composable
fun rememberLinenBrush(custom: ImageBitmap?): Brush = remember(custom) {
    val img = custom ?: run {
        val s = 128
        val bmp = android.graphics.Bitmap.createBitmap(s, s, android.graphics.Bitmap.Config.ARGB_8888)
        val rnd = Random(42)
        val rows = IntArray(s) { rnd.nextInt(-10, 10) }
        val cols = IntArray(s) { rnd.nextInt(-10, 10) }
        for (y in 0 until s) for (x in 0 until s) {
            val v = (62 + rows[y] + cols[x] + rnd.nextInt(-6, 6)).coerceIn(0, 255)
            bmp.setPixel(x, y, android.graphics.Color.rgb(v, v + 2, v + 6))
        }
        bmp.asImageBitmap()
    }
    ShaderBrush(ImageShader(img, TileMode.Repeated, TileMode.Repeated))
}

fun launchApp(context: Context, view: View, entry: AppEntry, bounds: Rect) {
    val la = context.getSystemService(LauncherApps::class.java)
    val r = android.graphics.Rect(bounds.left.toInt(), bounds.top.toInt(), bounds.right.toInt(), bounds.bottom.toInt())
    // Zoom-Animation aus dem Icon heraus
    val options = ActivityOptions.makeScaleUpAnimation(view, r.left, r.top, r.width(), r.height()).toBundle()
    try {
        la.startMainActivity(entry.component, entry.user, r, options)
    } catch (e: Exception) {
        Toast.makeText(context, "${entry.label} lässt sich nicht öffnen", Toast.LENGTH_SHORT).show()
    }
}
