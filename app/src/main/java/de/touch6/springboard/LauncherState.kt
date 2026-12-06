package de.touch6.springboard

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LauncherState(context: Context) {
    private val matcher = ThemeMatcher(context)
    private var pack: IconPack? = null
    private val prefs = context.getSharedPreferences("springboard", Context.MODE_PRIVATE)
    private val repo = AppRepository(context)
    val themeManager = ThemeManager(context)
    val icons = IconLoader(context, themeManager)

    var apps by mutableStateOf<List<AppEntry>>(emptyList()); private set
    var theme by mutableStateOf(ThemeData.EMPTY); private set
    var dock by mutableStateOf<List<String>>(emptyList()); private set
    var homePresses by mutableIntStateOf(0)

    /** Theme-Zuordnungen (App-Key → iOS-Icon/-Name). */
    var matches by mutableStateOf<Map<String, ThemeMatch>>(emptyMap()); private set
    /** Wird erhöht, wenn Icons neu geladen werden müssen. */
    var iconVersion by mutableIntStateOf(0); private set

    fun labelOf(app: AppEntry): String = matches[app.key]?.label ?: app.label

    init {
        prefs.getString("dock", null)?.let { saved ->
            dock = saved.split('|').filter { it.isNotBlank() }
        }
    }

    suspend fun reloadApps() {
        val loaded = withContext(Dispatchers.IO) { repo.load() }
        apps = loaded
        if (!prefs.contains("dock") && loaded.isNotEmpty()) {
            saveDock(withContext(Dispatchers.IO) { repo.defaultDock(loaded) })
        }
        rematch()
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
        if (isInDock(entry)) saveDock(dock - entry.key)
        else if (!dockFull()) saveDock(dock + entry.key)
    }

    private fun saveDock(keys: List<String>) {
        dock = keys
        prefs.edit().putString("dock", keys.joinToString("|")).apply()
    }
}
