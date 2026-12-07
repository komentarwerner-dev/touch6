package de.touch6.springboard.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import de.touch6.springboard.IconPack
import de.touch6.springboard.LauncherState
import de.touch6.springboard.WallpaperFile
import de.touch6.springboard.ui.ClassicAlert
import de.touch6.springboard.ui.AlertButton
import de.touch6.springboard.ui.StatusBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsActivity : ComponentActivity() {
    private lateinit var state: LauncherState

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) lifecycleScope.launch { state.setThemeFolder(uri) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemStatusBar()
        state = LauncherState.get(this)
        lifecycleScope.launch { state.ensureLoaded() }
        setContent { de.touch6.springboard.ui.ClassicFrame(state) { SettingsApp(state, onPickFolder = { pickFolder.launch(null) }, onClose = { finish() }) } }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemStatusBar()
    }

    private fun hideSystemStatusBar() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(de.touch6.springboard.ui.barsToHide(window.context))
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}

private enum class Screen(val title: String) {
    Root("Einstellungen"),
    Display("Helligkeit & Hintergrund"),
    Wallpapers("Hintergrundbild"),
    General("Allgemein"),
    About("Info"),
    Theme("Theme"),
    IconPacks("Icon-Pack"),
}

private fun Context.open(vararg actions: String, data: Uri? = null) {
    for (action in actions) {
        try {
            startActivity(Intent(action).apply { if (data != null) this.data = data })
            return
        } catch (_: ActivityNotFoundException) {
        } catch (_: SecurityException) {
        }
    }
}

@Composable
private fun SettingsApp(state: LauncherState, onPickFolder: () -> Unit, onClose: () -> Unit) {
    val stack = remember { mutableStateListOf(Screen.Root) }
    var forward by remember { mutableStateOf(true) }
    val push: (Screen) -> Unit = { forward = true; stack.add(it) }
    val pop: () -> Unit = { if (stack.size > 1) { forward = false; stack.removeAt(stack.lastIndex) } else onClose() }
    BackHandler { pop() }
    val pinstripe = rememberPinstripe()
    val current = stack.last()

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        StatusBar(
            showPercent = state.batteryPercent,
            background = Brush.verticalGradient(listOf(Color(0xFF5E6C82), Color(0xFF4A5A72))),
        )
        NavBar(current.title, back = stack.getOrNull(stack.size - 2)?.title, onBack = pop)
        AnimatedContent(
            targetState = current,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = {
                if (forward) slideInHorizontally { it } togetherWith slideOutHorizontally { -it }
                else slideInHorizontally { -it } togetherWith slideOutHorizontally { it }
            },
            label = "screens",
        ) { screen ->
            Column(
                Modifier
                    .fillMaxSize()
                    .background(pinstripe)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 6.dp)
            ) {
                when (screen) {
                    Screen.Root -> RootScreen(state, push)
                    Screen.Display -> DisplayScreen(state, push)
                    Screen.Wallpapers -> WallpaperScreen(state)
                    Screen.General -> GeneralScreen(state, push)
                    Screen.About -> AboutScreen(state)
                    Screen.Theme -> ThemeScreen(state, push, onPickFolder)
                    Screen.IconPacks -> IconPackScreen(state)
                }
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }
        }
    }
}

@Composable
private fun RootScreen(state: LauncherState, push: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val wifiOn = remember { ctx.applicationContext.getSystemService(WifiManager::class.java)?.isWifiEnabled == true }
    Group {
        SettingsRow("Flugmodus", chevron = true, onClick = { ctx.open(Settings.ACTION_AIRPLANE_MODE_SETTINGS) })
        Divider()
        SettingsRow("WLAN", value = if (wifiOn) "Ein" else "Aus", chevron = true,
            onClick = { ctx.open(Settings.Panel.ACTION_WIFI, Settings.ACTION_WIFI_SETTINGS) })
        Divider()
        SettingsRow("Bluetooth", chevron = true, onClick = { ctx.open(Settings.ACTION_BLUETOOTH_SETTINGS) })
    }
    Group {
        SettingsRow("Mitteilungen", chevron = true,
            onClick = { ctx.open("android.settings.NOTIFICATION_SETTINGS", Settings.ACTION_SETTINGS) })
        Divider()
        SettingsRow("Töne", chevron = true, onClick = { ctx.open(Settings.ACTION_SOUND_SETTINGS) })
        Divider()
        SettingsRow("Helligkeit & Hintergrund", chevron = true, onClick = { push(Screen.Display) })
        Divider()
        SettingsRow("Datenschutz", chevron = true, onClick = { ctx.open(Settings.ACTION_PRIVACY_SETTINGS, Settings.ACTION_SETTINGS) })
    }
    Group {
        SettingsRow("Allgemein", chevron = true, onClick = { push(Screen.General) })
        Divider()
        SettingsRow("Theme", value = state.theme.folderName ?: "", chevron = true, onClick = { push(Screen.Theme) })
    }
    Group {
        SettingsRow("Apps", chevron = true, onClick = { ctx.open(Settings.ACTION_APPLICATION_SETTINGS) })
        Divider()
        SettingsRow("Akku", chevron = true, onClick = { ctx.open(Intent.ACTION_POWER_USAGE_SUMMARY, Settings.ACTION_SETTINGS) })
    }
}

@Composable
private fun DisplayScreen(state: LauncherState, push: (Screen) -> Unit) {
    val ctx = LocalContext.current
    var canWrite by remember { mutableStateOf(Settings.System.canWrite(ctx)) }
    // Nach Rückkehr aus der Berechtigungs-Seite neu prüfen
    LaunchedEffect(Unit) {
        while (true) { kotlinx.coroutines.delay(1000); canWrite = Settings.System.canWrite(ctx) }
    }
    if (canWrite) {
        val cr = ctx.contentResolver
        var level by remember {
            mutableFloatStateOf(Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f)
        }
        var auto by remember {
            mutableStateOf(
                Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) ==
                    Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
            )
        }
        Group(header = "Helligkeit") {
            Row(Modifier.fillMaxWidth().height(50.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText("☼", style = TextStyle(Color.Gray, 14.sp))
                ClassicSlider(level, onChange = {
                    level = it
                    Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, (it * 255).toInt().coerceIn(1, 255))
                }, modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
                BasicText("☀", style = TextStyle(Color.Gray, 22.sp))
            }
            Divider()
            SettingsRow("Auto-Helligkeit", trailing = {
                ClassicSwitch(auto) {
                    auto = it
                    Settings.System.putInt(
                        cr, Settings.System.SCREEN_BRIGHTNESS_MODE,
                        if (it) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
                    )
                }
            })
        }
    } else {
        Group(header = "Helligkeit", footer = "Damit die Helligkeit hier geändert werden kann, braucht die App einmalig deine Erlaubnis.") {
            SettingsRow("Erlauben", chevron = true, onClick = {
                ctx.open(Settings.ACTION_MANAGE_WRITE_SETTINGS, data = Uri.parse("package:${ctx.packageName}"))
            })
        }
    }

    Group(header = "Hintergrundbild") {
        Box(
            Modifier.fillMaxWidth().clickable { push(Screen.Wallpapers) }.padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val wp = state.theme.wallpaper
                Box(
                    Modifier.width(90.dp).aspectRatio(9f / 16f).clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF1E2A3A)).border(1.dp, Color(0xFF9A9A9A), RoundedCornerShape(4.dp))
                ) {
                    if (wp != null) Image(wp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                Spacer(Modifier.weight(1f))
                Chevron()
            }
        }
    }
}

@Composable
private fun WallpaperScreen(state: LauncherState) {
    val scope = rememberCoroutineScope()
    val walls = state.theme.wallpapers
    if (walls.isEmpty()) {
        Group(footer = "Lege Bilder (JPG oder PNG) direkt in deinen Theme-Ordner. Sie erscheinen dann hier zur Auswahl.") {
            SettingsRow("Keine Hintergründe gefunden")
        }
        return
    }
    Column(Modifier.fillMaxWidth().padding(8.dp)) {
        walls.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { file ->
                    WallpaperThumb(state, file, selected = file.name == state.theme.wallpaperName,
                        modifier = Modifier.weight(1f)) {
                        scope.launch { state.setWallpaper(file.name) }
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun WallpaperThumb(state: LauncherState, file: WallpaperFile, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val thumb by produceState<ImageBitmap?>(null, file.uri) {
        value = withContext(Dispatchers.IO) { state.themeManager.decode(file.uri, 400, software = false)?.asImageBitmap() }
    }
    val shape = RoundedCornerShape(3.dp)
    Box(
        modifier
            .aspectRatio(9f / 16f)
            .clip(shape)
            .background(Color(0xFF8A94A2))
            .border(if (selected) 3.dp else 1.dp, if (selected) SettingsBlue else Color.White, shape)
            .clickable(onClick = onClick)
    ) {
        thumb?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (selected) {
            Box(
                Modifier.align(Alignment.BottomEnd).padding(5.dp).clip(RoundedCornerShape(50)).background(Color.White)
                    .padding(5.dp)
            ) { Checkmark() }
        }
    }
}

@Composable
private fun GeneralScreen(state: LauncherState, push: (Screen) -> Unit) {
    val ctx = LocalContext.current
    Group {
        SettingsRow("Info", chevron = true, onClick = { push(Screen.About) })
    }
    Group(header = "App-Namen", footer = "Schriftgröße: ${state.labelSize.toInt()} pt") {
        Row(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText("A", style = TextStyle(Color.Gray, 13.sp, FontWeight.Bold))
            ClassicSlider(
                (state.labelSize - 10f) / 8f,
                onChange = { state.updateLabelSize(10f + Math.round(it * 8f)) },
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
            )
            BasicText("A", style = TextStyle(Color.Gray, 22.sp, FontWeight.Bold))
        }
    }
    Group {
        SettingsRow("Akku in Prozent", trailing = { ClassicSwitch(state.batteryPercent) { state.updateBatteryPercent(it) } })
    }
    Group(footer = "Schwarzer Rand oben und unten mit runder Home-Taste. Lange oder doppelt drücken öffnet die zuletzt benutzten Apps.") {
        SettingsRow("Rahmen & Home-Taste", trailing = { ClassicSwitch(state.frameEnabled) { state.updateFrameEnabled(it) } })
    }
    val badgesOn = remember { de.touch6.springboard.system.Badges.enabled(ctx) }
    val usageOn = remember { de.touch6.springboard.system.Recents.hasAccess(ctx) }
    Group {
        SettingsRow("App-Kennzeichen", value = if (badgesOn) "Ein" else "Aus", chevron = true,
            onClick = { ctx.open(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) })
        Divider()
        SettingsRow("Zuletzt benutzte Apps", value = if (usageOn) "Ein" else "Aus", chevron = true,
            onClick = { ctx.open(Settings.ACTION_USAGE_ACCESS_SETTINGS) })
    }
    var needOverlay by remember { mutableStateOf(false) }
    Group(
        footer = if (needOverlay) "Bitte erlaube „Über anderen Apps einblenden“ und schalte dann erneut ein."
        else "Mit PIN oder Muster fragt Android nach dem Streichen zusätzlich danach.",
    ) {
        SettingsRow("Sperrbildschirm", trailing = {
            ClassicSwitch(state.lockEnabled) { on ->
                if (on && !de.touch6.springboard.lock.LockControl.canShow(ctx)) {
                    needOverlay = true
                    ctx.open(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, data = Uri.parse("package:${ctx.packageName}"))
                } else {
                    needOverlay = false
                    state.updateLockEnabled(on)
                    if (on) de.touch6.springboard.lock.LockControl.start(ctx) else de.touch6.springboard.lock.LockControl.stop(ctx)
                }
            }
        })
    }
    Group {
        SettingsRow("Datum & Uhrzeit", chevron = true, onClick = { ctx.open(Settings.ACTION_DATE_SETTINGS) })
        Divider()
        SettingsRow("Tastaturen", chevron = true, onClick = { ctx.open(Settings.ACTION_INPUT_METHOD_SETTINGS) })
        Divider()
        SettingsRow("Tastatur wählen", chevron = true, onClick = {
            ctx.getSystemService(android.view.inputmethod.InputMethodManager::class.java).showInputMethodPicker()
        })
        Divider()
        SettingsRow("Landeseinstellungen", chevron = true, onClick = { ctx.open(Settings.ACTION_LOCALE_SETTINGS) })
    }
    Group {
        SettingsRow("Android-Einstellungen", chevron = true, onClick = { ctx.open(Settings.ACTION_SETTINGS) })
    }
}

@Composable
private fun AboutScreen(state: LauncherState) {
    val ctx = LocalContext.current
    val stat = remember { StatFs(Environment.getDataDirectory().path) }
    fun gb(bytes: Long) = String.format("%.1f GB", bytes / 1_000_000_000.0)
    val name = remember {
        Settings.Global.getString(ctx.contentResolver, Settings.Global.DEVICE_NAME) ?: Build.MODEL
    }
    val version = remember {
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    Group {
        SettingsRow("Name", value = name)
    }
    Group {
        SettingsRow("Apps", value = state.apps.size.toString())
        Divider()
        SettingsRow("Kapazität", value = gb(stat.totalBytes))
        Divider()
        SettingsRow("Verfügbar", value = gb(stat.availableBytes))
        Divider()
        SettingsRow("Version", value = "Android ${Build.VERSION.RELEASE}")
        Divider()
        SettingsRow("Modell", value = Build.MODEL)
        Divider()
        SettingsRow("SpringBoard", value = version)
    }
}

@Composable
private fun ThemeScreen(state: LauncherState, push: (Screen) -> Unit, onPickFolder: () -> Unit) {
    val scope = rememberCoroutineScope()
    var confirmReset by remember { mutableStateOf(false) }
    Group(footer = "Der Theme-Ordner enthält wallpaper.jpg, weitere Hintergründe und einen Ordner „icons“.") {
        SettingsRow("Theme-Ordner", value = state.theme.folderName ?: "Keiner", chevron = true, onClick = onPickFolder)
        Divider()
        SettingsRow("Icon-Pack", value = state.theme.iconPackLabel ?: "Keins", chevron = true, onClick = { push(Screen.IconPacks) })
    }
    Group {
        SettingsRow("Theme entfernen", centered = true, onClick = { scope.launch { state.clearTheme() } })
    }
    Group {
        SettingsRow("Home-Bildschirm zurücksetzen", labelColor = Color(0xFFB0281E), centered = true, onClick = { confirmReset = true })
    }
    if (confirmReset) {
        ClassicAlert(
            title = "Home-Bildschirm zurücksetzen?",
            message = "Ordner werden aufgelöst und alle Apps neu angeordnet.",
            buttons = listOf(
                AlertButton("Zurücksetzen") { state.resetLayout(); confirmReset = false },
                AlertButton("Abbrechen") { confirmReset = false },
            ),
            onDismiss = { confirmReset = false },
        )
    }
}

@Composable
private fun IconPackScreen(state: LauncherState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val packs = remember { IconPack.installed(ctx) }
    val current = state.themeManager.iconPackPackage
    Group(footer = if (packs.isEmpty()) "Kein Icon-Pack installiert. Icon-Packs im ADW/Nova-Format werden erkannt." else null) {
        SettingsRow("Keins", onClick = { scope.launch { state.setIconPack(null) } },
            trailing = { if (current == null) Checkmark() })
        packs.forEach { (pkg, label) ->
            Divider()
            SettingsRow(label, onClick = { scope.launch { state.setIconPack(pkg) } },
                trailing = { if (current == pkg) Checkmark() })
        }
    }
}
