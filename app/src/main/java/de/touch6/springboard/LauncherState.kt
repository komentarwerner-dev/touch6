package de.touch6.springboard

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LauncherState private constructor(context: Context) {
    private val matcher = ThemeMatcher(context)
    private var pack: IconPack? = null
    private val prefs = context.getSharedPreferences("springboard", Context.MODE_PRIVATE)
    private val repo = AppRepository(context)
    val themeManager = ThemeManager(context)
    val icons = IconLoader(context, themeManager)

    var apps by mutableStateOf<List<AppEntry>>(emptyList()); private set
    var theme by mutableStateOf(ThemeData.EMPTY); private set
    var dock by mutableStateOf<List<String>>(emptyList()); private set
    /** Homescreen-Anordnung, Seite für Seite. */
    var pages by mutableStateOf<List<List<Item>>>(emptyList()); private set
    val allItems: List<Item> get() = pages.flatten()
    var homePresses by mutableIntStateOf(0)

    /** Theme-Zuordnungen (App-Key → iOS-Icon/-Name). */
    var matches by mutableStateOf<Map<String, ThemeMatch>>(emptyMap()); private set
    /** Wird erhöht, wenn Icons neu geladen werden müssen. */
    var iconVersion by mutableIntStateOf(0); private set

    /** Schriftgröße der App-Namen in sp. */
    var labelSize by mutableFloatStateOf(prefs.getFloat("labelSize", 13f)); private set
    var batteryPercent by mutableStateOf(prefs.getBoolean("batteryPercent", true)); private set
    var lockEnabled by mutableStateOf(prefs.getBoolean("lockEnabled", false)); private set
    var frameEnabled by mutableStateOf(prefs.getBoolean("frameEnabled", true)); private set

    fun updateFrameEnabled(value: Boolean) {
        frameEnabled = value
        prefs.edit().putBoolean("frameEnabled", value).apply()
    }

    fun updateLockEnabled(value: Boolean) {
        lockEnabled = value
        prefs.edit().putBoolean("lockEnabled", value).apply()
    }

    fun updateLabelSize(value: Float) {
        labelSize = value
        prefs.edit().putFloat("labelSize", value).apply()
    }

    fun updateBatteryPercent(value: Boolean) {
        batteryPercent = value
        prefs.edit().putBoolean("batteryPercent", value).apply()
    }

    suspend fun setWallpaper(name: String) {
        themeManager.wallpaperName = name
        reloadTheme()
    }

    /** Für Einstellungen, falls die App direkt dort gestartet wurde. */
    suspend fun ensureLoaded() {
        if (apps.isEmpty()) { reloadTheme(); reloadApps() }
    }

    fun labelOf(app: AppEntry): String = matches[app.key]?.label ?: app.label

    init {
        prefs.getString("dock", null)?.let { saved ->
            dock = saved.split('|').filter { it.isNotBlank() }
        }
        prefs.getString("layout", null)?.let { pages = PageCodec.decode(it) }
    }

    suspend fun reloadApps() {
        val loaded = withContext(Dispatchers.IO) { repo.load() }
        apps = loaded
        if (!prefs.contains("dock") && loaded.isNotEmpty()) {
            saveDock(withContext(Dispatchers.IO) { repo.defaultDock(loaded) })
        }
        rematch()
        sync()
    }

    private var day = today()
    private fun today() = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_YEAR)

    /** Neuer Tag → Kalender-Icon neu zeichnen. */
    suspend fun refreshIfNewDay() {
        if (today() != day) { day = today(); rematch() }
    }

    private suspend fun rematch() {
        val m = withContext(Dispatchers.IO) { matcher.match(apps, theme.iconFiles) }
        icons.configure(theme, pack, m)
        matches = m
        iconVersion++
    }

    /** Gelöschte Apps entfernen, neue hinten anhängen. Beim ersten Start: iOS-Apps zuerst. */
    private fun sync() {
        if (apps.isEmpty()) return
        val installed = apps.map { it.key }.toSet()
        val newDock = dock.filter { it in installed }
        val kept = pages.map { page ->
            page.mapNotNull { item ->
                when (item) {
                    is AppItem -> item.takeIf { it.key in installed && it.key !in newDock }
                    is FolderItem -> item.copy(apps = item.apps.filter { it in installed && it !in newDock })
                        .takeIf { it.apps.isNotEmpty() }
                    Placeholder -> null
                }
            }
        }
        val placed = HashSet<String>().apply {
            addAll(newDock)
            kept.flatten().forEach { if (it is AppItem) add(it.key) else if (it is FolderItem) addAll(it.apps) }
        }
        val fresh = apps.filter { it.key !in placed }
            .sortedWith(compareBy({ matches[it.key]?.order ?: Int.MAX_VALUE }, { labelOf(it).lowercase() }))
            .map { AppItem(it.key) }
        // Neue Apps hinten auf die letzte Seite (und ggf. weitere)
        val withNew = if (fresh.isEmpty()) kept else kept.dropLast(1) + listOf((kept.lastOrNull() ?: emptyList()) + fresh)
        val result = normalizePages(withNew)
        if (result != pages || newDock != dock) commitLayout(result, newDock)
    }

    fun commitLayout(newPages: List<List<Item>>, newDock: List<String>) {
        pages = newPages.cleanedPages()
        prefs.edit().putString("layout", PageCodec.encode(pages)).apply()
        saveDock(newDock)
    }

    fun resetLayout() {
        pages = emptyList()
        prefs.edit().remove("layout").apply()
        sync()
    }

    fun renameFolder(id: String, name: String) {
        commitLayout(pages.map { p -> p.map { if (it is FolderItem && it.id == id) it.copy(name = name) else it } }, dock)
    }

    suspend fun reloadTheme() {
        val (pack, data) = withContext(Dispatchers.IO) {
            val p = themeManager.loadIconPack()
            p to themeManager.load(p)
        }
        this.pack = pack
        theme = data
        rematch()
    }

    suspend fun setThemeFolder(uri: Uri) {
        themeManager.setFolder(uri)
        reloadTheme()
    }

    suspend fun clearTheme() {
        themeManager.clearFolder()
        reloadTheme()
    }

    suspend fun setIconPack(pkg: String?) {
        themeManager.iconPackPackage = pkg
        reloadTheme()
    }

    fun isInDock(entry: AppEntry) = entry.key in dock
    fun dockFull() = dock.size >= 4

    fun toggleDock(entry: AppEntry) {
        if (isInDock(entry)) commitLayout(pages.dropLast(1) + listOf((pages.lastOrNull() ?: emptyList()) + AppItem(entry.key)), dock - entry.key)
        else if (!dockFull()) commitLayout(pages.withoutAppInPages(entry.key), dock + entry.key)
    }

    private fun saveDock(keys: List<String>) {
        dock = keys
        prefs.edit().putString("dock", keys.joinToString("|")).apply()
    }

    companion object {
        @Volatile private var instance: LauncherState? = null

        /** Eine gemeinsame Instanz für Homescreen und Einstellungen. */
        fun get(context: Context): LauncherState =
            instance ?: synchronized(this) {
                instance ?: LauncherState(context.applicationContext).also { instance = it }
            }
    }
}
