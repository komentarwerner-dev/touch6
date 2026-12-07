package de.touch6.springboard.system

import android.app.AppOpsManager
import android.app.Notification
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.mutableStateMapOf
import androidx.core.app.NotificationManagerCompat
import de.touch6.springboard.AppEntry
import org.json.JSONObject

/** Zahlen-Kennzeichen an den Icons: Anzahl offener Benachrichtigungen pro App. */
object Badges {
    val counts = mutableStateMapOf<String, Int>()

    fun enabled(ctx: Context) = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
}

class BadgeService : NotificationListenerService() {
    private val main = Handler(Looper.getMainLooper())

    override fun onListenerConnected() = refresh()
    override fun onNotificationPosted(sbn: StatusBarNotification?) = refresh()
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refresh()
    override fun onListenerDisconnected() { main.post { Badges.counts.clear() } }

    private fun refresh() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        val m = HashMap<String, Int>()
        active.filter {
            !it.isOngoing && it.packageName != packageName &&
                (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0
        }.forEach {
            val n = it.notification.number.takeIf { x -> x > 0 } ?: 1
            m[it.packageName] = (m[it.packageName] ?: 0) + n
        }
        main.post {
            Badges.counts.keys.retainAll(m.keys)
            Badges.counts.putAll(m)
        }
    }
}

/** Zuletzt benutzte Apps für die Multitasking-Leiste. */
object Recents {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("recents", Context.MODE_PRIVATE)

    /** Eigene Apps (alle im selben Paket) merken wir uns selbst. */
    fun record(ctx: Context, componentKey: String) {
        val o = runCatching { JSONObject(prefs(ctx).getString("own", "{}")) }.getOrDefault(JSONObject())
        o.put(componentKey, System.currentTimeMillis())
        prefs(ctx).edit().putString("own", o.toString()).apply()
    }

    /** App aus der Leiste entfernen – bis sie wieder benutzt wird. */
    fun dismiss(ctx: Context, app: AppEntry) {
        val o = runCatching { JSONObject(prefs(ctx).getString("dismissed", "{}")) }.getOrDefault(JSONObject())
        o.put(app.key, System.currentTimeMillis())
        prefs(ctx).edit().putString("dismissed", o.toString()).apply()
        if (app.packageName == ctx.packageName) {
            // Eigene App: ihre Aufgabe wirklich beenden
            val am = ctx.getSystemService(android.app.ActivityManager::class.java)
            am.appTasks.filter { t ->
                val info = runCatching { t.taskInfo }.getOrNull()
                (info?.baseIntent?.component ?: info?.baseActivity) == app.component
            }.forEach { runCatching { it.finishAndRemoveTask() } }
        } else {
            // Fremde App: Android erlaubt nur, sie im Hintergrund zu schließen
            runCatching { ctx.getSystemService(android.app.ActivityManager::class.java).killBackgroundProcesses(app.packageName) }
        }
    }

    private fun dismissedAt(ctx: Context): Map<String, Long> = runCatching {
        val o = JSONObject(prefs(ctx).getString("dismissed", "{}"))
        o.keys().asSequence().associateWith { o.getLong(it) }
    }.getOrDefault(emptyMap())

    fun hasAccess(ctx: Context): Boolean {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName) == AppOpsManager.MODE_ALLOWED
    }

    fun list(ctx: Context, apps: List<AppEntry>): List<AppEntry> {
        val now = System.currentTimeMillis()
        val result = mutableListOf<Pair<AppEntry, Long>>()
        if (hasAccess(ctx)) {
            val usm = ctx.getSystemService(UsageStatsManager::class.java)
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 3 * 86_400_000L, now)
                .filter { it.packageName != ctx.packageName && it.lastTimeUsed > 0 && it.totalTimeInForeground > 0 }
                .groupBy { it.packageName }
                .forEach { (pkg, stats) ->
                    val app = apps.firstOrNull { it.packageName == pkg } ?: return@forEach
                    result += app to stats.maxOf { it.lastTimeUsed }
                }
        }
        runCatching {
            val o = JSONObject(prefs(ctx).getString("own", "{}"))
            o.keys().forEach { key -> apps.firstOrNull { it.key == key }?.let { result += it to o.getLong(key) } }
        }
        val dismissed = dismissedAt(ctx)
        return result.sortedByDescending { it.second }
            .distinctBy { it.first.key }
            .filter { (app, used) -> used > (dismissed[app.key] ?: 0L) }
            .map { it.first }.take(16)
    }
}
