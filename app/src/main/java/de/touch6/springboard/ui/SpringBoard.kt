package de.touch6.springboard.ui

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.net.Uri
import android.view.View
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import de.touch6.springboard.AppEntry
import de.touch6.springboard.IconPack
import de.touch6.springboard.LauncherState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val COLUMNS = 4
private const val ROWS = 5

private val labelStyle = TextStyle(
    color = Color.White,
    fontSize = 11.sp,
    fontWeight = FontWeight.Bold,
    textAlign = TextAlign.Center,
    shadow = Shadow(Color.Black.copy(alpha = 0.85f), Offset(0f, 2f), 3f),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SpringBoard(state: LauncherState, onPickFolder: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val apps = state.apps
    val dockKeys = state.dock
    val theme = state.theme

    val dockApps = remember(apps, dockKeys) { dockKeys.mapNotNull { k -> apps.firstOrNull { it.key == k } } }
    val matches = state.matches
    val pages = remember(apps, dockKeys, matches) {
        apps.filter { it.key !in dockKeys }
            // Apps mit iOS-Gegenstück zuerst, in der gewohnten Reihenfolge – danach alphabetisch
            .sortedWith(compareBy({ matches[it.key]?.order ?: Int.MAX_VALUE }, { state.labelOf(it).lowercase() }))
            .chunked(COLUMNS * ROWS).ifEmpty { listOf(emptyList()) }
    }
    val pagerState = rememberPagerState { pages.size }

    LaunchedEffect(state.homePresses) {
        if (state.homePresses > 0) pagerState.animateScrollToPage(0)
    }
    BackHandler { scope.launch { pagerState.animateScrollToPage(0) } }

    var menuFor by remember { mutableStateOf<AppEntry?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showPacks by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Wallpaper(theme.wallpaper)

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val iconSize = min(maxWidth * (57f / 320f), 76.dp)
            Column(Modifier.fillMaxSize()) {
                StatusBar()
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    beyondViewportPageCount = 1,
                ) { p ->
                    AppPage(
                        apps = pages[p],
                        iconSize = iconSize,
                        state = state,
                        onLongPressApp = { menuFor = it },
                        onLongPressEmpty = { showSettings = true },
                    )
                }
                PageDots(count = pages.size, current = pagerState.currentPage)
                Dock(dockApps, iconSize, theme.dock, state, onLongPressApp = { menuFor = it })
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }
        }
    }

    // --- Dialoge ---
    menuFor?.let { app ->
        val inDock = state.isInDock(app)
        val la = context.getSystemService(LauncherApps::class.java)
        ClassicAlert(
            title = state.labelOf(app),
            buttons = buildList {
                if (inDock) add(AlertButton("Aus dem Dock nehmen") { state.toggleDock(app); menuFor = null })
                else if (!state.dockFull()) add(AlertButton("Ins Dock legen") { state.toggleDock(app); menuFor = null })
                add(AlertButton("App-Info") {
                    la.startAppDetailsActivity(app.component, app.user, null, null); menuFor = null
                })
                add(AlertButton("Löschen") {
                    context.startActivity(
                        Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    menuFor = null
                })
                add(AlertButton("Abbrechen") { menuFor = null })
            },
            onDismiss = { menuFor = null },
        )
    }

    if (showSettings) {
        ClassicAlert(
            title = "SpringBoard",
            message = "Theme-Ordner: ${theme.folderName ?: "keiner"}\nIcon-Pack: ${theme.iconPackLabel ?: "keins"}",
            buttons = listOf(
                AlertButton("Theme-Ordner wählen") { showSettings = false; onPickFolder() },
                AlertButton("Icon-Pack wählen") { showSettings = false; showPacks = true },
                AlertButton("Theme entfernen") { showSettings = false; scope.launch { state.clearTheme() } },
                AlertButton("Fertig") { showSettings = false },
            ),
            onDismiss = { showSettings = false },
        )
    }

    if (showPacks) {
        val packs = remember { IconPack.installed(context) }
        ClassicAlert(
            title = "Icon-Pack",
            message = if (packs.isEmpty()) "Kein Icon-Pack installiert. Icon-Packs im ADW/Nova-Format werden erkannt." else null,
            buttons = packs.map { (pkg, label) ->
                AlertButton(label) { showPacks = false; scope.launch { state.setIconPack(pkg) } }
            } + listOf(
                AlertButton("Ohne Icon-Pack") { showPacks = false; scope.launch { state.setIconPack(null) } },
                AlertButton("Abbrechen") { showPacks = false },
            ),
            onDismiss = { showPacks = false },
        )
    }
}

@Composable
private fun Wallpaper(image: ImageBitmap?) {
    if (image != null) {
        Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    } else {
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color(0xFF1E2A3A), Color(0xFF0A0F18)))
            )
        )
    }
}

@Composable
private fun AppPage(
    apps: List<AppEntry>,
    iconSize: Dp,
    state: LauncherState,
    onLongPressApp: (AppEntry) -> Unit,
    onLongPressEmpty: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onLongPress = { onLongPressEmpty() }) }
            .padding(top = 14.dp, start = 6.dp, end = 6.dp)
    ) {
        repeat(ROWS) { r ->
            Row(Modifier.fillMaxWidth().weight(1f)) {
                repeat(COLUMNS) { c ->
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                        apps.getOrNull(r * COLUMNS + c)?.let {
                            AppIcon(it, iconSize, state, onLongPress = onLongPressApp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PageDots(count: Int, current: Int) {
    Row(
        Modifier.fillMaxWidth().height(20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (count > 1) repeat(count) { i ->
            Box(
                Modifier
                    .padding(horizontal = 4.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (i == current) Color.White else Color.White.copy(alpha = 0.35f))
            )
        }
    }
}

@Composable
private fun Dock(
    apps: List<AppEntry>,
    iconSize: Dp,
    dockImage: ImageBitmap?,
    state: LauncherState,
    onLongPressApp: (AppEntry) -> Unit,
) {
    Box(Modifier.fillMaxWidth().height(iconSize * 1.62f)) {
        if (dockImage != null) {
            Image(dockImage, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        } else {
            GlassShelf(Modifier.fillMaxSize())
        }
        Row(Modifier.fillMaxSize().padding(horizontal = 6.dp)) {
            apps.forEach { app ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                    AppIcon(app, iconSize, state, reflection = true, onLongPress = onLongPressApp)
                }
            }
        }
    }
}

/** Gläsernes Regal, auf dem die Dock-Icons stehen. */
@Composable
private fun GlassShelf(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val top = h * 0.32f
        val front = h * 0.80f
        val inset = w * 0.04f
        val surface = Path().apply {
            moveTo(inset, top); lineTo(w - inset, top); lineTo(w, front); lineTo(0f, front); close()
        }
        drawPath(surface, Brush.verticalGradient(listOf(Color.White.copy(0.16f), Color.White.copy(0.36f)), top, front))
        drawLine(Color.White.copy(0.55f), Offset(inset, top), Offset(w - inset, top), 1.dp.toPx())
        drawRect(
            Brush.verticalGradient(
                listOf(Color.White.copy(0.5f), Color.White.copy(0.22f), Color.Black.copy(0.3f)), front, h
            ),
            topLeft = Offset(0f, front), size = Size(w, h - front),
        )
        drawLine(Color.White.copy(0.9f), Offset(0f, front), Offset(w, front), 1.dp.toPx())
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppIcon(
    entry: AppEntry,
    iconSize: Dp,
    state: LauncherState,
    reflection: Boolean = false,
    onLongPress: (AppEntry) -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val bitmap by produceState(state.icons.peek(entry.key), entry.key, state.iconVersion) {
        value = withContext(Dispatchers.IO) { state.icons.load(entry) }
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val label = state.labelOf(entry)

    Column(
        Modifier
            .width(iconSize + 22.dp)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = { launchApp(context, view, entry, bounds) },
                onLongClick = { onLongPress(entry) },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(iconSize).onGloballyPositioned { bounds = it.boundsInWindow() }) {
            val bmp = bitmap
            if (bmp != null) {
                Image(
                    bmp, label, Modifier.fillMaxSize(),
                    colorFilter = if (pressed) ColorFilter.tint(Color.Black.copy(alpha = 0.4f), BlendMode.SrcAtop) else null,
                )
            } else {
                Box(
                    Modifier.fillMaxSize().clip(RoundedCornerShape(iconSize * 0.175f))
                        .background(Color.White.copy(alpha = 0.2f))
                )
            }
        }
        if (reflection) {
            Box(Modifier.width(iconSize).height(iconSize * 0.32f)) {
                bitmap?.let { Reflection(it, Modifier.fillMaxSize()) }
                BasicText(
                    label, Modifier.fillMaxWidth().padding(top = 3.dp),
                    style = labelStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            BasicText(
                label, Modifier.fillMaxWidth().padding(top = 4.dp),
                style = labelStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Gespiegeltes, nach unten ausblendendes Icon. */
@Composable
private fun Reflection(image: ImageBitmap, modifier: Modifier) {
    Canvas(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        val w = size.width.toInt()
        scale(1f, -1f, pivot = Offset(size.width / 2f, 0f)) {
            drawImage(
                image,
                dstOffset = IntOffset(0, -w),
                dstSize = IntSize(w, w),
                alpha = 0.35f,
            )
        }
        drawRect(
            Brush.verticalGradient(listOf(Color.Black, Color.Transparent), 0f, size.height),
            blendMode = BlendMode.DstIn,
        )
    }
}

private fun launchApp(context: Context, view: View, entry: AppEntry, bounds: Rect) {
    val la = context.getSystemService(LauncherApps::class.java)
    val r = android.graphics.Rect(
        bounds.left.toInt(), bounds.top.toInt(), bounds.right.toInt(), bounds.bottom.toInt()
    )
    // Zoom-Animation aus dem Icon heraus
    val options = ActivityOptions.makeScaleUpAnimation(view, r.left, r.top, r.width(), r.height()).toBundle()
    try {
        la.startMainActivity(entry.component, entry.user, r, options)
    } catch (e: Exception) {
        Toast.makeText(context, "${entry.label} lässt sich nicht öffnen", Toast.LENGTH_SHORT).show()
    }
}
