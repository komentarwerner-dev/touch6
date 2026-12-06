package de.touch6.springboard

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.os.Process
import android.os.UserHandle

data class AppEntry(
    val key: String,
    val label: String,
    val component: ComponentName,
    val user: UserHandle,
    val info: LauncherActivityInfo,
) {
    val packageName: String get() = component.packageName
}

class AppRepository(private val context: Context) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)

    fun load(): List<AppEntry> =
        launcherApps.getActivityList(null, Process.myUserHandle())
            .filter { it.componentName.className != MainActivity::class.java.name }
            .map {
                AppEntry(
                    key = it.componentName.flattenToString(),
                    label = it.label.toString(),
                    component = it.componentName,
                    user = it.user,
                    info = it,
                )
            }
            .sortedBy { it.label.lowercase() }

    /** Standard-Dock wie beim iPod touch: Musik, Browser, Mail, Fotos/Videos. */
    fun defaultDock(apps: List<AppEntry>): List<String> {
        val categories = listOf(
            Intent.CATEGORY_APP_MUSIC,
            Intent.CATEGORY_APP_BROWSER,
            Intent.CATEGORY_APP_EMAIL,
            Intent.CATEGORY_APP_GALLERY,
        )
        val pm = context.packageManager
        return categories.mapNotNull { cat ->
            val intent = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, cat)
            val pkgs = pm.queryIntentActivities(intent, 0).map { it.activityInfo.packageName }
            pkgs.firstNotNullOfOrNull { pkg -> apps.firstOrNull { it.packageName == pkg } }?.key
        }.distinct().take(4)
    }
}
