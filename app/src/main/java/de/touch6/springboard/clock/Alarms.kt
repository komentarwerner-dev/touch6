package de.touch6.springboard.clock

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

val DAY_SHORT = listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So")
val DAY_LONG = listOf("Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag", "Sonntag")

/** days: 1 = Montag … 7 = Sonntag */
data class Alarm(
    val id: Int,
    val hour: Int,
    val minute: Int,
    val days: Set<Int> = emptySet(),
    val label: String = "Wecker",
    val enabled: Boolean = true,
    val snooze: Boolean = true,
)

fun Alarm.repeatText(): String = when {
    days.isEmpty() -> "Nie"
    days == setOf(1, 2, 3, 4, 5) -> "Werktags"
    days == setOf(6, 7) -> "Wochenende"
    days.size == 7 -> "Täglich"
    else -> days.sorted().joinToString(" ") { DAY_SHORT[it - 1] }
}

object AlarmStore {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("clock", Context.MODE_PRIVATE)

    fun load(ctx: Context): List<Alarm> = runCatching {
        val arr = JSONArray(prefs(ctx).getString("alarms", "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val d = o.getJSONArray("days")
            Alarm(
                o.getInt("id"), o.getInt("h"), o.getInt("m"),
                (0 until d.length()).map { d.getInt(it) }.toSet(),
                o.optString("label", "Wecker"), o.optBoolean("on", true), o.optBoolean("snooze", true),
            )
        }.sortedWith(compareBy({ it.hour }, { it.minute }))
    }.getOrDefault(emptyList())

    fun save(ctx: Context, alarms: List<Alarm>) {
        val arr = JSONArray()
        alarms.forEach {
            arr.put(
                JSONObject().put("id", it.id).put("h", it.hour).put("m", it.minute)
                    .put("days", JSONArray(it.days.sorted())).put("label", it.label)
                    .put("on", it.enabled).put("snooze", it.snooze)
            )
        }
        prefs(ctx).edit().putString("alarms", arr.toString()).apply()
    }

    fun find(ctx: Context, id: Int) = load(ctx).firstOrNull { it.id == id }
}

object AlarmScheduler {
    const val TIMER_ID = 999_999
    const val SNOOZE_OFFSET = 500_000
    const val ACTION_FIRE = "de.touch6.clock.FIRE"
    const val ACTION_DISMISS = "de.touch6.clock.DISMISS"
    const val ACTION_SNOOZE = "de.touch6.clock.SNOOZE"

    private fun isoDow(c: Calendar) = ((c.get(Calendar.DAY_OF_WEEK) + 5) % 7) + 1

    fun next(alarm: Alarm, now: Calendar = Calendar.getInstance()): Long {
        val base = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, alarm.hour); set(Calendar.MINUTE, alarm.minute)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        if (alarm.days.isEmpty()) {
            if (!base.after(now)) base.add(Calendar.DAY_OF_YEAR, 1)
            return base.timeInMillis
        }
        for (i in 0..7) {
            val d = (base.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, i) }
            if (isoDow(d) in alarm.days && d.after(now)) return d.timeInMillis
        }
        return base.timeInMillis
    }

    private fun fireIntent(ctx: Context, id: Int, label: String) = PendingIntent.getBroadcast(
        ctx, id,
        Intent(ctx, AlarmReceiver::class.java).setAction(ACTION_FIRE).putExtra("id", id).putExtra("label", label),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun showIntent(ctx: Context) = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, ClockActivity::class.java).putExtra("tab", 1),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun scheduleAt(ctx: Context, id: Int, label: String, time: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = fireIntent(ctx, id, label)
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(time, showIntent(ctx)), pi)
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pi)
        }
    }

    fun cancel(ctx: Context, id: Int) {
        ctx.getSystemService(AlarmManager::class.java).cancel(fireIntent(ctx, id, ""))
    }

    fun apply(ctx: Context, alarm: Alarm) {
        cancel(ctx, alarm.id + SNOOZE_OFFSET)
        if (alarm.enabled) scheduleAt(ctx, alarm.id, alarm.label, next(alarm)) else cancel(ctx, alarm.id)
    }

    fun rescheduleAll(ctx: Context) = AlarmStore.load(ctx).forEach { apply(ctx, it) }
}

/** Klingeln über eine Vollbild-Benachrichtigung mit Weckton in Dauerschleife. */
object Ringer {
    private const val CHANNEL = "touch6_alarm"
    private const val NOTIF_ID = 4711

    private fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) != null) return
        val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Wecker & Timer", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(sound, AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 800, 500, 800)
            setBypassDnd(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        })
    }

    private fun action(ctx: Context, action: String, code: Int, id: Int, label: String) = PendingIntent.getBroadcast(
        ctx, code,
        Intent(ctx, AlarmReceiver::class.java).setAction(action).putExtra("id", id).putExtra("label", label),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun canSnooze(ctx: Context, id: Int): Boolean =
        id != AlarmScheduler.TIMER_ID && (AlarmStore.find(ctx, id % AlarmScheduler.SNOOZE_OFFSET)?.snooze ?: true)

    fun ring(ctx: Context, id: Int, label: String) {
        ensureChannel(ctx)
        val isTimer = id == AlarmScheduler.TIMER_ID
        val ringIntent = Intent(ctx, RingActivity::class.java)
            .putExtra("id", id).putExtra("label", label)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val full = PendingIntent.getActivity(ctx, 1, ringIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val b = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(if (isTimer) "Timer" else label)
            .setContentText(if (isTimer) "Der Timer ist abgelaufen" else "Wecker")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
            .setOngoing(true)
            .addAction(0, "Stopp", action(ctx, AlarmScheduler.ACTION_DISMISS, 2, id, label))
        if (canSnooze(ctx, id)) b.addAction(0, "Schlummern", action(ctx, AlarmScheduler.ACTION_SNOOZE, 3, id, label))
        val n = b.build().apply { flags = flags or Notification.FLAG_INSISTENT }
        runCatching { ctx.getSystemService(NotificationManager::class.java).notify(NOTIF_ID, n) }
        runCatching { ctx.startActivity(ringIntent) }
    }

    fun stop(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java).cancel(NOTIF_ID)
    }

    fun snooze(ctx: Context, id: Int, label: String) {
        stop(ctx)
        val base = id % AlarmScheduler.SNOOZE_OFFSET
        AlarmScheduler.scheduleAt(ctx, base + AlarmScheduler.SNOOZE_OFFSET, label, System.currentTimeMillis() + 9 * 60_000)
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getIntExtra("id", 0)
        val label = intent.getStringExtra("label") ?: "Wecker"
        when (intent.action) {
            AlarmScheduler.ACTION_FIRE -> {
                Ringer.ring(ctx, id, label)
                if (id == AlarmScheduler.TIMER_ID) {
                    ClockSession.timerFinished()
                } else if (id < AlarmScheduler.SNOOZE_OFFSET) {
                    val all = AlarmStore.load(ctx)
                    val alarm = all.firstOrNull { it.id == id } ?: return
                    if (alarm.days.isEmpty()) {
                        AlarmStore.save(ctx, all.map { if (it.id == id) it.copy(enabled = false) else it })
                    } else {
                        AlarmScheduler.scheduleAt(ctx, alarm.id, alarm.label, AlarmScheduler.next(alarm))
                    }
                }
            }
            AlarmScheduler.ACTION_DISMISS -> Ringer.stop(ctx)
            AlarmScheduler.ACTION_SNOOZE -> Ringer.snooze(ctx, id, label)
            else -> {
                AlarmScheduler.rescheduleAll(ctx) // Neustart, Zeitänderung
                if (intent.action == Intent.ACTION_BOOT_COMPLETED &&
                    ctx.getSharedPreferences("springboard", Context.MODE_PRIVATE).getBoolean("lockEnabled", false)
                ) de.touch6.springboard.lock.LockControl.start(ctx)
            }
        }
    }
}
