package de.touch6.springboard

import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import de.touch6.springboard.ui.SpringBoard
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var state: LauncherState

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) lifecycleScope.launch { state.setThemeFolder(uri) }
    }

    private val packageCallback = object : LauncherApps.Callback() {
        private fun refresh() { lifecycleScope.launch { state.reloadApps() } }
        override fun onPackageRemoved(packageName: String, user: UserHandle) = refresh()
        override fun onPackageAdded(packageName: String, user: UserHandle) = refresh()
        override fun onPackageChanged(packageName: String, user: UserHandle) = refresh()
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = refresh()
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemStatusBar()

        state = LauncherState.get(this)
        if (state.lockEnabled) de.touch6.springboard.lock.LockControl.start(this)
        getSystemService(LauncherApps::class.java)
            .registerCallback(packageCallback, Handler(Looper.getMainLooper()))

        lifecycleScope.launch {
            state.reloadTheme()
            state.reloadApps()
        }

        setContent {
            de.touch6.springboard.ui.ClassicFrame(state, isLauncher = true) {
                SpringBoard(state = state, onPickFolder = { pickFolder.launch(null) })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Nur wenn der Homescreen schon sichtbar war. Kommt man aus einer App zurück,
        // bleibt man auf der Seite, auf der man war.
        val wasVisible = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        if (intent.hasCategory(Intent.CATEGORY_HOME) && wasVisible) state.homePresses++
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { state.refreshIfNewDay() }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemStatusBar()
    }

    override fun onDestroy() {
        getSystemService(LauncherApps::class.java).unregisterCallback(packageCallback)
        super.onDestroy()
    }

    /** Android-Statusleiste ausblenden – wir zeichnen unsere eigene. */
    private fun hideSystemStatusBar() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(de.touch6.springboard.ui.barsToHide(window.context))
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}
