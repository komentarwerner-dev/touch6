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
    private val prefs = context.getSharedPreferences("springboard", Context.MODE_PRIVATE)
    private val repo = AppRepository(context)
    val themeManager = ThemeManager(context)
    val icons = IconLoader(context, themeManager)

    var apps by mutableStateOf<List<AppEntry>>(emptyList()); private set
    var theme by mutableStateOf(ThemeData.EMPTY); private set
    var dock by mutableStateOf<List<String>>(emptyList()); private set
    var homePresses by mutableIntStateOf(0)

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
    }

    suspend fun reloadTheme() {
        val (pack, data) = withContext(Dispatchers.IO) {
            val p = themeManager.loadIconPack()
            p to themeManager.load(p)
        }
        icons.configure(data, pack)
        theme = data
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
