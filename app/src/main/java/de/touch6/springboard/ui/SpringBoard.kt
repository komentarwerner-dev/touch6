package de.touch6.springboard.ui

import android.content.Intent
import android.content.pm.LauncherApps
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import de.touch6.springboard.AppEntry
import de.touch6.springboard.AppItem
import de.touch6.springboard.FolderItem
import de.touch6.springboard.IconPack
import de.touch6.springboard.Item
import de.touch6.springboard.LauncherState
import de.touch6.springboard.Placeholder
import de.touch6.springboard.cleaned
import de.touch6.springboard.normalizePages
import de.touch6.springboard.folderNameFor
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val COLUMNS = 4
private const val ROWS = 5
private const val PAGE = COLUMNS * ROWS

/** Woher ein gezogenes Icon stammt. */
private sealed interface Source {
    data class Grid(val page: Int, val index: Int) : Source
    data class Dock(val index: Int) : Source
    data class Folder(val folderId: String, val index: Int) : Source
}

/** Wohin es beim Loslassen käme. */
private sealed interface Target {
    data class Grid(val page: Int, val index: Int) : Target
    data class Dock(val index: Int) : Target
}

private class Hit(val source: Source, val item: Item, val iconRect: Rect)

private class DragState {
    var item by mutableStateOf<Item?>(null)
    var source by mutableStateOf<Source?>(null)
    var pos by mutableStateOf(Offset.Zero)
    var target by mutableStateOf<Target?>(null)
    var mergeTarget by mutableStateOf<String?>(null)
    var mergeCandidate: String? = null
    var mergeSince = 0L
    var reorderCandidate = -1L
    var reorderSince = 0L
    var edgeDir = 0
    var edgeJob: Job? = null

    fun reset() {
        edgeJob?.cancel(); edgeJob = null; edgeDir = 0
        item = null; source = null; target = null; mergeTarget = null; mergeCandidate = null; reorderCandidate = -1L
    }
}

/** Wo was auf dem Bildschirm liegt (Root-Koordinaten). */
private class Geometry {
    val pageGrid = HashMap<Int, Rect>()
    var dock = Rect.Zero
    var folderPanel: Rect? = null
    var folderGrid: Rect? = null
    var iconPx = 0f
    var width = 0f
}

@Composable
fun SpringBoard(state: LauncherState, onPickFolder: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val apps = state.apps
    val appsByKey = remember(apps) { apps.associateBy { it.key } }
    val theme = state.theme

    var editing by remember { mutableStateOf(false) }
    var openFolderId by remember { mutableStateOf<String?>(null) }
    var folderAnchor by remember { mutableStateOf(Rect.Zero) }
    var menuFor by remember { mutableStateOf<AppEntry?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showPacks by remember { mutableStateOf(false) }
    val drag = remember { DragState() }
    val geo = remember { Geometry() }

    // --- Vorschau: gezogenes Icon herausnehmen, Lücke am Ziel einfügen ---
    val dragged = drag.item
    val src = drag.source
    val gridBase: List<List<Item>> = state.pages.mapIndexed { pi, page ->
        page.mapIndexedNotNull { ii, item ->
            when {
                dragged == null -> item
                src is Source.Grid && src.page == pi && src.index == ii -> null
                src is Source.Folder && item is FolderItem && item.id == src.folderId && dragged is AppItem ->
                    item.copy(apps = item.apps - dragged.key)
                else -> item
            }
        }
    }
    val dockBase: List<String> =
        if (dragged is AppItem && src is Source.Dock) state.dock - dragged.key else state.dock
    val target = drag.target
    val gridDisplay: List<List<Item>> = if (target is Target.Grid) {
        val m = gridBase.map { it.toMutableList() }.toMutableList()
        while (m.size <= target.page) m.add(mutableListOf())
        m[target.page].add(target.index.coerceIn(0, m[target.page].size), Placeholder)
        normalizePages(m, dropEmpty = false)
    } else gridBase
    val dockDisplay: List<Item> = dockBase.map<String, Item> { AppItem(it) }.let { list ->
        if (target is Target.Dock) list.toMutableList().apply { add(target.index.coerceIn(0, size), Placeholder) } else list
    }
    val pages: List<List<Item>> = gridDisplay.toMutableList().apply {
        if (isEmpty()) add(emptyList())
        if (dragged != null && last().isNotEmpty()) add(emptyList()) // leere Seite zum Ablegen am Ende
    }
    // Seite 0 ist die Suche, danach folgen die App-Seiten
    val pagerState = rememberPagerState(initialPage = 1) { pages.size + 1 }
    val openFolder = state.allItems.firstOrNull { it.id == openFolderId } as? FolderItem

    fun exitEditing() {
        editing = false
        openFolderId = null
    }

    LaunchedEffect(state.homePresses) {
        if (state.homePresses == 0) return@LaunchedEffect
        when {
            openFolderId != null -> openFolderId = null
            editing -> exitEditing()
            // Wie beim Original: Home auf Seite 1 öffnet die Suche
            pagerState.currentPage == 1 -> pagerState.animateScrollToPage(0)
            else -> pagerState.animateScrollToPage(1)
        }
    }
    BackHandler {
        when {
            openFolderId != null -> openFolderId = null
            editing -> exitEditing()
            else -> scope.launch { pagerState.animateScrollToPage(1) }
        }
    }

    // --- Treffer-Test: welches Icon liegt unter dem Finger? ---
    fun cellRect(g: Rect, rows: Int, col: Int, row: Int): Rect {
        val cw = g.width / COLUMNS
        val ch = g.height / rows
        val left = g.left + col * cw + (cw - geo.iconPx) / 2
        val top = g.top + row * ch
        return Rect(left, top, left + geo.iconPx, top + geo.iconPx)
    }

    fun hitTest(pos: Offset): Hit? {
        val slop = with(density) { 10.dp.toPx() }
        if (openFolder != null) {
            val g = geo.folderGrid ?: return null
            if (!g.contains(pos) || geo.folderPanel?.contains(pos) != true) return null
            val rows = ((openFolder.apps.size + COLUMNS - 1) / COLUMNS).coerceAtLeast(1)
            val col = ((pos.x - g.left) / (g.width / COLUMNS)).toInt().coerceIn(0, COLUMNS - 1)
            val row = ((pos.y - g.top) / (g.height / rows)).toInt().coerceIn(0, rows - 1)
            val idx = row * COLUMNS + col
            val key = openFolder.apps.getOrNull(idx) ?: return null
            val r = cellRect(g, rows, col, row)
            if (!r.inflate(slop).contains(pos)) return null
            return Hit(Source.Folder(openFolder.id, idx), AppItem(key), r)
        }
        val d = geo.dock
        if (d.contains(pos) && state.dock.isNotEmpty()) {
            val n = state.dock.size
            val slotW = d.width / n
            val idx = ((pos.x - d.left) / slotW).toInt().coerceIn(0, n - 1)
            val left = d.left + idx * slotW + (slotW - geo.iconPx) / 2
            val r = Rect(left, d.top, left + geo.iconPx, d.top + geo.iconPx)
            if (!r.inflate(slop).contains(pos)) return null
            return Hit(Source.Dock(idx), AppItem(state.dock[idx]), r)
        }
        val page = pagerState.currentPage - 1
        if (page < 0) return null
        val g = geo.pageGrid[page] ?: return null
        if (!g.contains(pos)) return null
        val col = ((pos.x - g.left) / (g.width / COLUMNS)).toInt().coerceIn(0, COLUMNS - 1)
        val row = ((pos.y - g.top) / (g.height / ROWS)).toInt().coerceIn(0, ROWS - 1)
        val idx = row * COLUMNS + col
        val item = state.pages.getOrNull(page)?.getOrNull(idx) ?: return null
        val r = cellRect(g, ROWS, col, row)
        if (!r.inflate(slop).contains(pos)) return null
        return Hit(Source.Grid(page, idx), item, r)
    }

    // --- Ziehen ---
    fun onDragStart(hit: Hit, pos: Offset) {
        drag.item = hit.item
        drag.source = hit.source
        drag.pos = pos
        drag.target = when (val s = hit.source) {
            is Source.Grid -> Target.Grid(s.page, s.index)
            is Source.Dock -> Target.Dock(s.index)
            is Source.Folder -> null
        }
    }

    fun handleEdge(pos: Offset) {
        val edge = with(density) { 26.dp.toPx() }
        val dir = when {
            pos.x < edge -> -1
            pos.x > geo.width - edge -> 1
            else -> 0
        }
        if (dir == 0) {
            drag.edgeJob?.cancel(); drag.edgeJob = null; drag.edgeDir = 0
        } else if (dir != drag.edgeDir) {
            drag.edgeDir = dir
            drag.edgeJob?.cancel()
            drag.edgeJob = scope.launch {
                while (true) {
                    delay(650)
                    val t = pagerState.currentPage + dir
                    if (t in 1 until pagerState.pageCount) pagerState.animateScrollToPage(t)
                }
            }
        }
    }

    fun onDragMove(pos: Offset) {
        drag.pos = pos
        val item = drag.item ?: return
        if (openFolderId != null) {
            val panel = geo.folderPanel
            if (panel != null && panel.contains(pos)) return
            openFolderId = null // aus dem Ordner herausgezogen
        }
        if (geo.dock.contains(pos)) {
            drag.mergeCandidate = null; drag.mergeTarget = null
            drag.edgeJob?.cancel(); drag.edgeJob = null; drag.edgeDir = 0
            if (item is AppItem && dockBase.size < 4) {
                val n = dockBase.size
                val idx = ((pos.x - geo.dock.left) / (geo.dock.width / (n + 1))).toInt().coerceIn(0, n)
                drag.target = Target.Dock(idx)
            }
            return
        }
        handleEdge(pos)
        val page = pagerState.currentPage - 1
        if (page < 0) return
        val g = geo.pageGrid[page] ?: return
        if (!g.contains(pos)) return
        val cw = g.width / COLUMNS
        val ch = g.height / ROWS
        val col = ((pos.x - g.left) / cw).toInt().coerceIn(0, COLUMNS - 1)
        val row = ((pos.y - g.top) / ch).toInt().coerceIn(0, ROWS - 1)
        val cell = row * COLUMNS + col

        val now = System.currentTimeMillis()
        val under = pages.getOrNull(page)?.getOrNull(cell)
        val occupied = under != null && under != Placeholder

        // Über der Mitte eines anderen Icons verweilen → Ordner bilden
        val center = Offset(g.left + col * cw + cw / 2, g.top + row * ch + geo.iconPx / 2)
        if (item is AppItem && occupied && (pos - center).getDistance() < geo.iconPx * 0.42f) {
            drag.reorderCandidate = -1L
            if (drag.mergeCandidate != under!!.id) {
                drag.mergeCandidate = under.id; drag.mergeSince = now; drag.mergeTarget = null
            } else if (now - drag.mergeSince > 350) {
                drag.mergeTarget = under.id
            }
            return
        }
        drag.mergeCandidate = null; drag.mergeTarget = null

        // Freie Stelle → sofort; belegte Stelle → erst nach kurzem Verweilen ausweichen
        val newTarget = Target.Grid(page, cell.coerceAtMost(gridBase.getOrNull(page)?.size ?: 0))
        if (newTarget == drag.target) { drag.reorderCandidate = -1L; return }
        if (!occupied) {
            drag.target = newTarget; drag.reorderCandidate = -1L
            return
        }
        val key = page * 1000L + cell
        if (drag.reorderCandidate != key) {
            drag.reorderCandidate = key; drag.reorderSince = now
        } else if (now - drag.reorderSince > 300) {
            drag.target = newTarget; drag.reorderCandidate = -1L
        }
    }

    fun onDrop() {
        val item = drag.item ?: return drag.reset()
        val source = drag.source
        var grid = gridBase.map { it.toMutableList() }.toMutableList()
        val dockList = dockBase.toMutableList()
        val t = drag.target
        val m = drag.mergeTarget

        fun insert(page: Int, index: Int, it: Item) {
            while (grid.size <= page) grid.add(mutableListOf())
            grid[page].add(index.coerceIn(0, grid[page].size), it)
        }
        val mergeAt = m?.let { id ->
            grid.withIndex().firstNotNullOfOrNull { (pi, p) -> p.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.let { pi to it } }
        }

        when {
            item is AppItem && mergeAt != null -> {
                val (pi, ii) = mergeAt
                grid[pi][ii] = when (val under = grid[pi][ii]) {
                    is AppItem -> FolderItem(
                        "f" + System.currentTimeMillis(),
                        folderNameFor(appsByKey[under.key]),
                        listOf(under.key, item.key),
                    )
                    is FolderItem -> under.copy(apps = under.apps + item.key)
                    else -> under
                }
            }
            t is Target.Dock && item is AppItem -> dockList.add(t.index.coerceIn(0, dockList.size), item.key)
            t is Target.Grid -> insert(t.page, t.index, item)
            else -> when (source) { // kein Ziel → zurück an den Ursprung
                is Source.Grid -> insert(source.page, source.index, item)
                is Source.Dock -> if (item is AppItem) dockList.add(source.index.coerceIn(0, dockList.size), item.key)
                is Source.Folder, null -> {
                    grid = state.pages.map { it.toMutableList() }.toMutableList()
                    dockList.clear(); dockList.addAll(state.dock)
                }
            }
        }
        state.commitLayout(grid, dockList)
        drag.reset()
    }

    fun onTapEditing(hit: Hit, pos: Offset) {
        when (val item = hit.item) {
            is FolderItem -> { folderAnchor = hit.iconRect; openFolderId = item.id }
            is AppItem -> {
                val app = appsByKey[item.key] ?: return
                val badge = with(density) { 20.dp.toPx() }
                if (app.isDeletable() && (pos - hit.iconRect.topLeft).getDistance() < badge) {
                    context.startActivity(
                        Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } else menuFor = app
            }
            Placeholder -> Unit
        }
    }

    // Immer die aktuellen Funktionen für die einmal gestartete Gestenerkennung
    val currentHit by rememberUpdatedState<(Offset) -> Hit?>({ hitTest(it) })
    val currentEditing by rememberUpdatedState(editing)
    val currentStart by rememberUpdatedState<(Hit, Offset) -> Unit>({ h, p -> onDragStart(h, p) })
    val currentMove by rememberUpdatedState<(Offset) -> Unit>({ onDragMove(it) })
    val currentDrop by rememberUpdatedState<() -> Unit>({ onDrop() })
    val currentTap by rememberUpdatedState<(Hit, Offset) -> Unit>({ h, p -> onTapEditing(h, p) })
    val enterEditing by rememberUpdatedState<() -> Unit>({ editing = true })

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onGloballyPositioned { geo.width = it.size.width.toFloat() }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val hit = currentHit(down.position) ?: return@awaitEachGesture
                    if (!currentEditing) {
                        // Lange drücken → Bearbeiten-Modus und direkt ziehen
                        val cancelled: Boolean? = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            var result = false
                            while (!result) {
                                val ev = awaitPointerEvent(PointerEventPass.Initial)
                                val c = ev.changes.firstOrNull { it.id == down.id }
                                result = c == null || !c.pressed ||
                                    (c.position - down.position).getDistance() > viewConfiguration.touchSlop
                            }
                            true
                        }
                        if (cancelled != null) return@awaitEachGesture
                        enterEditing()
                        currentStart(hit, down.position)
                    } else {
                        var moved = false
                        while (!moved) {
                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                            val c = ev.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                            c.consume()
                            if (!c.pressed) {
                                currentTap(hit, c.position)
                                return@awaitEachGesture
                            }
                            if ((c.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                        }
                        currentStart(hit, down.position)
                    }
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val c = ev.changes.firstOrNull { it.id == down.id }
                        if (c == null || !c.pressed) {
                            currentDrop()
                            break
                        }
                        c.consume()
                        currentMove(c.position)
                    }
                }
            }
    ) {
        Wallpaper(theme.wallpaper)

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val iconSize = min(maxWidth * (57f / 320f), 76.dp)
            geo.iconPx = with(density) { iconSize.toPx() }
            val env = IconEnv(state, appsByKey, iconSize, editing, state.labelSize.sp) { f, r -> folderAnchor = r; openFolderId = f.id }

            Column(Modifier.fillMaxSize()) {
                StatusBar(showPercent = state.batteryPercent)
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    beyondViewportPageCount = 1,
                ) { p ->
                    if (p == 0) {
                        SpotlightPage(state, appsByKey)
                        return@HorizontalPager
                    }
                    AppPage(
                        page = p - 1,
                        items = pages.getOrElse(p - 1) { emptyList() },
                        env = env,
                        geo = geo,
                        mergeTarget = drag.mergeTarget,
                        onTapEmpty = { if (editing) exitEditing() },
                        onLongPressEmpty = { if (!editing) showSettings = true },
                    )
                }
                PageDots(count = pages.size + 1, current = pagerState.currentPage)
                Dock(dockDisplay, env, theme.dock, geo)
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }

            if (openFolder != null) {
                FolderOverlay(openFolder, env, theme.linen, geo, folderAnchor, onClose = { openFolderId = null })
            }

            // Das Icon unter dem Finger
            dragged?.let { item ->
                val half = geo.iconPx / 2
                val labelPad = with(density) { 15.dp.toPx() }
                Box(
                    Modifier
                        .offset { IntOffset((drag.pos.x - half - labelPad).roundToInt(), (drag.pos.y - half).roundToInt()) }
                        .graphicsLayer { scaleX = 1.15f; scaleY = 1.15f; alpha = 0.9f }
                ) {
                    ItemView(item, IconEnv(state, appsByKey, iconSize, false, state.labelSize.sp) { _, _ -> }, showLabel = false)
                }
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
                AlertButton("Anordnung zurücksetzen") { showSettings = false; state.resetLayout() },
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
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1E2A3A), Color(0xFF0A0F18)))))
    }
}

@Composable
private fun AppPage(
    page: Int,
    items: List<Item>,
    env: IconEnv,
    geo: Geometry,
    mergeTarget: String?,
    onTapEmpty: () -> Unit,
    onLongPressEmpty: () -> Unit,
) {
    val tap by rememberUpdatedState(onTapEmpty)
    val longPress by rememberUpdatedState(onLongPressEmpty)
    DisposableEffect(page) { onDispose { geo.pageGrid.remove(page) } }
    Column(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onTap = { tap() }, onLongPress = { longPress() }) }
            .padding(top = 14.dp, start = 6.dp, end = 6.dp)
            .onGloballyPositioned { geo.pageGrid[page] = it.boundsInRoot() }
    ) {
        repeat(ROWS) { r ->
            Row(Modifier.fillMaxWidth().weight(1f)) {
                repeat(COLUMNS) { c ->
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                        items.getOrNull(r * COLUMNS + c)?.let { item ->
                            ItemView(item, env, highlight = item.id == mergeTarget)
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
        repeat(count) { i ->
            val color = if (i == current) Color.White else Color.White.copy(alpha = 0.35f)
            if (i == 0) {
                // Lupe für die Suche
                Canvas(Modifier.padding(horizontal = 4.dp).size(8.dp)) {
                    val r = size.width * 0.32f
                    drawCircle(color, r, Offset(r + 1f, r + 1f), style = Stroke(1.6.dp.toPx()))
                    drawLine(color, Offset(r * 1.7f, r * 1.7f), Offset(size.width, size.height), 1.8.dp.toPx())
                }
            } else Box(
                Modifier
                    .padding(horizontal = 4.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}

@Composable
private fun Dock(items: List<Item>, env: IconEnv, dockImage: ImageBitmap?, geo: Geometry) {
    Box(Modifier.fillMaxWidth().height(env.iconSize * 1.36f)) {
        if (dockImage != null) {
            Image(dockImage, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        } else {
            GlassShelf(Modifier.fillMaxSize())
        }
        Row(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp)
                .onGloballyPositioned { geo.dock = it.boundsInRoot() }
        ) {
            items.forEach { item ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                    ItemView(item, env, reflection = true)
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
        val top = h * 0.38f
        val front = h * 0.95f
        val inset = w * 0.04f
        val surface = Path().apply {
            moveTo(inset, top); lineTo(w - inset, top); lineTo(w, front); lineTo(0f, front); close()
        }
        drawPath(surface, Brush.verticalGradient(listOf(Color.White.copy(0.16f), Color.White.copy(0.36f)), top, front))
        drawLine(Color.White.copy(0.55f), Offset(inset, top), Offset(w - inset, top), 1.dp.toPx())
        drawRect(
            Brush.verticalGradient(listOf(Color.White.copy(0.5f), Color.White.copy(0.22f), Color.Black.copy(0.3f)), front, h),
            topLeft = Offset(0f, front), size = Size(w, h - front),
        )
        drawLine(Color.White.copy(0.9f), Offset(0f, front), Offset(w, front), 1.dp.toPx())
    }
}

/** Geöffneter Ordner: Stoff-Panel direkt unter (oder über) dem Ordner, mit Pfeilspitze. */
@Composable
private fun FolderOverlay(
    folder: FolderItem,
    env: IconEnv,
    linen: ImageBitmap?,
    geo: Geometry,
    anchor: Rect,
    onClose: () -> Unit,
) {
    val density = LocalDensity.current
    val linenBrush = rememberLinenBrush(linen)
    DisposableEffect(Unit) { onDispose { geo.folderPanel = null; geo.folderGrid = null } }
    val nameStyle = TextStyle(
        color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
        shadow = Shadow(Color.Black.copy(0.8f), Offset(0f, 2f), 2f),
    )
    val panelColor = Color(0xFF3E4146)

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .pointerInput(Unit) { detectTapGestures { onClose() } }
    ) {
        val screenH = constraints.maxHeight.toFloat()
        val rows = ((folder.apps.size + COLUMNS - 1) / COLUMNS).coerceAtLeast(1)
        val cellH = env.iconSize + 34.dp
        val headerH = if (env.editing) 60.dp else 50.dp
        val contentH = headerH + cellH * rows + 24.dp
        val maxH = with(density) { (screenH * 0.62f).toDp() }
        val panelH = if (contentH < maxH) contentH else maxH
        val notchW = 26.dp
        val notchH = 11.dp

        val panelPx = with(density) { panelH.toPx() }
        val notchPx = with(density) { notchH.toPx() }
        val labelPx = with(density) { 24.dp.toPx() }
        val below = anchor.bottom + labelPx + notchPx + panelPx <= screenH - with(density) { 16.dp.toPx() }
        val topPx = if (below) anchor.bottom + labelPx + notchPx
                    else (anchor.top - notchPx - panelPx).coerceAtLeast(0f)
        val notchX = anchor.center.x - with(density) { notchW.toPx() } / 2
        val notchY = if (below) topPx - notchPx else topPx + panelPx

        Column(
            Modifier
                .offset { IntOffset(0, topPx.roundToInt()) }
                .fillMaxWidth()
                .height(panelH)
                .onGloballyPositioned { geo.folderPanel = it.boundsInRoot() }
                .background(linenBrush)
                .pointerInput(Unit) { detectTapGestures { } } // Tipp aufs Panel schließt nicht
        ) {
            Box(Modifier.fillMaxWidth().height(7.dp).background(Brush.verticalGradient(listOf(Color.Black.copy(0.65f), Color.Transparent))))
            Box(Modifier.fillMaxWidth().height(headerH - 7.dp), contentAlignment = Alignment.CenterStart) {
                if (env.editing) {
                    BasicTextField(
                        value = folder.name,
                        onValueChange = { env.state.renameFolder(folder.id, it) },
                        textStyle = TextStyle(color = Color(0xFF222222), fontSize = 20.sp, fontWeight = FontWeight.Bold),
                        singleLine = true,
                        cursorBrush = SolidColor(Color(0xFF3A6BD8)),
                        modifier = Modifier
                            .padding(horizontal = 18.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.White.copy(alpha = 0.92f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                } else {
                    BasicText(folder.name, Modifier.padding(horizontal = 22.dp), style = nameStyle)
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp)
                            .onGloballyPositioned {
                                // ungeschnittene Lage, auch wenn gescrollt
                                geo.folderGrid = Rect(it.positionInRoot(), it.size.toSize())
                            }
                    ) {
                        repeat(rows) { r ->
                            Row(Modifier.fillMaxWidth().height(cellH)) {
                                repeat(COLUMNS) { c ->
                                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                                        folder.apps.getOrNull(r * COLUMNS + c)?.let { ItemView(AppItem(it), env) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(7.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(0.65f)))))
        }

        // Pfeilspitze zum Ordner-Icon
        Canvas(
            Modifier
                .offset { IntOffset(notchX.roundToInt(), notchY.roundToInt()) }
                .size(notchW, notchH)
        ) {
            val p = Path().apply {
                if (below) { moveTo(0f, size.height); lineTo(size.width / 2, 0f); lineTo(size.width, size.height) }
                else { moveTo(0f, 0f); lineTo(size.width / 2, size.height); lineTo(size.width, 0f) }
                close()
            }
            drawPath(p, panelColor)
        }
    }
}
