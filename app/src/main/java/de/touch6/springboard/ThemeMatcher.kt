package de.touch6.springboard

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/** Eine App, der ein Theme-Icon (über ihre iOS-Rolle) zugeordnet wurde. */
data class ThemeMatch(val iconUri: Uri, val label: String?, val order: Int)

/**
 * Ordnet Theme-Icons, die nach iOS-Apps benannt sind ("Music.png", "Settings.png" …),
 * den passenden Android-Apps zu – über bekannte Paketnamen, Android-Kategorien
 * und Stichwörter im App-Namen. Jede Rolle bekommt höchstens eine App.
 */
class ThemeMatcher(private val context: Context) {

    private data class Role(
        val label: String,
        val files: List<String>,
        val packages: List<String> = emptyList(),
        val category: String? = null,
        val keywords: List<String> = emptyList(),
    )

    private val roles = listOf(
        Role("Nachrichten", listOf("messages", "sms"),
            listOf("com.android.messaging", "com.samsung.android.messaging", "org.fossify.messages",
                "com.google.android.apps.messaging", "org.thoughtcrime.securesms"),
            Intent.CATEGORY_APP_MESSAGING, listOf("nachrichten", "messages", "messaging", "sms")),
        Role("Kalender", listOf("calendar"),
            listOf("de.touch6.springboard/.calendar.CalendarActivity", "org.lineageos.etar", "com.android.calendar", "com.samsung.android.calendar",
                "org.fossify.calendar", "com.google.android.calendar"),
            Intent.CATEGORY_APP_CALENDAR, listOf("kalender", "calendar", "etar")),
        Role("Fotos", listOf("photos"),
            listOf("de.touch6.springboard/.photos.PhotosActivity", "org.lineageos.glimpse", "com.sec.android.gallery3d", "com.android.gallery3d",
                "org.fossify.gallery", "com.google.android.apps.photos"),
            Intent.CATEGORY_APP_GALLERY, listOf("galerie", "gallery", "fotos", "photos", "glimpse")),
        Role("Kamera", listOf("camera"),
            listOf("de.touch6.springboard/.camera.CameraActivity", "org.lineageos.aperture", "com.android.camera2", "com.sec.android.app.camera",
                "org.lineageos.snap", "org.fossify.camera"),
            null, listOf("kamera", "camera", "aperture")),
        Role("Videos", listOf("videos"),
            listOf("de.touch6.springboard/.videos.VideosActivity", "org.videolan.vlc", "is.xyz.mpv", "com.samsung.android.video"),
            null, listOf("videos", "video", "vlc")),
        Role("Karten", listOf("maps"),
            listOf("app.organicmaps", "net.osmand", "net.osmand.plus", "com.google.android.apps.maps"),
            Intent.CATEGORY_APP_MAPS, listOf("karten", "maps", "osmand")),
        Role("Wetter", listOf("weather celsius", "weather"),
            listOf("de.touch6.springboard/.weather.WeatherActivity", "org.breezyweather", "com.sec.android.daemonapp"),
            null, listOf("wetter", "weather")),
        Role("Notizen", listOf("notes"),
            listOf("de.touch6.springboard/.notes.NotesActivity", "org.fossify.notes", "com.samsung.android.app.notes", "net.gsantner.markor",
                "com.google.android.keep"),
            null, listOf("notizen", "notes", "notiz")),
        Role("Erinnerungen", listOf("reminders"),
            listOf("de.touch6.springboard/.reminders.RemindersActivity", "org.tasks", "com.samsung.android.app.reminder", "com.google.android.apps.tasks"),
            null, listOf("erinnerungen", "reminders", "reminder", "aufgaben", "tasks")),
        Role("Uhr", listOf("clock"),
            listOf("de.touch6.springboard/.clock.ClockActivity", "com.android.deskclock", "com.sec.android.app.clockpackage", "org.fossify.clock",
                "com.google.android.deskclock"),
            null, listOf("uhr", "clock", "wecker")),
        Role("Game Center", listOf("game center"),
            listOf("com.samsung.android.game.gamehome"), null, listOf("game", "spiele")),
        Role("Zeitungskiosk", listOf("newsstand"),
            listOf("com.nononsenseapps.feeder", "com.readrops.app"), null, listOf("feeder", "rss", "news")),
        Role("App Store", listOf("app store"),
            listOf("com.aurora.store", "org.fdroid.fdroid", "com.looker.droidify",
                "com.machiav3lli.fdroid", "com.sec.android.app.samsungapps", "com.android.vending"),
            null, listOf("store", "f-droid", "droid-ify")),
        Role("Passbook", listOf("passbook"),
            listOf("protect.card_locker", "nz.eloque.foss_wallet", "com.samsung.android.spay",
                "com.google.android.apps.walletnfcrel"),
            null, listOf("wallet", "catima")),
        Role("Einstellungen", listOf("settings"),
            listOf("de.touch6.springboard/.settings.SettingsActivity", "com.android.settings"), null, listOf("einstellungen", "settings")),
        Role("Rechner", listOf("calculator"),
            listOf("de.touch6.springboard/.calculator.CalculatorActivity", "com.android.calculator2", "com.sec.android.app.popupcalculator",
                "org.fossify.calculator", "com.google.android.calculator"),
            Intent.CATEGORY_APP_CALCULATOR, listOf("rechner", "calculator", "taschenrechner")),
        Role("Sprachmemos", listOf("voice memos"),
            listOf("de.touch6.springboard/.memos.VoiceMemosActivity", "org.lineageos.recorder", "com.sec.android.app.voicenote", "org.fossify.voicerecorder"),
            null, listOf("recorder", "rekorder", "sprachaufnahme", "diktiergerät")),
        Role("Kontakte", listOf("contacts"),
            listOf("de.touch6.springboard/.contacts.ContactsActivity", "com.android.contacts", "com.samsung.android.app.contacts", "org.fossify.contacts",
                "com.google.android.contacts"),
            Intent.CATEGORY_APP_CONTACTS, listOf("kontakte", "contacts")),
        Role("Kompass", listOf("compass"), listOf("de.touch6.springboard/.compass.CompassActivity"), null, listOf("kompass", "compass")),
        Role("Aktien", listOf("stocks"), listOf("de.touch6.springboard/.stocks.StocksActivity"), null, listOf("aktien", "stocks", "börse")),
        Role("FaceTime", listOf("facetime"),
            listOf("org.jitsi.meet", "com.google.android.apps.tachyon"), null, listOf("facetime")),
        Role("Podcasts", listOf("podcasts"),
            listOf("de.danoeh.antennapod", "com.google.android.apps.podcasts"), null, listOf("podcast", "podcasts")),
        Role("iBooks", listOf("ibooks"),
            listOf("org.koreader.launcher"), null, listOf("bücher", "books", "reader")),
        Role("Telefon", listOf("phone"),
            listOf("com.android.dialer", "com.samsung.android.dialer", "org.fossify.phone",
                "com.google.android.dialer"),
            null, listOf("telefon", "phone")),
        Role("Musik", listOf("music", "ipod"),
            listOf("de.touch6.springboard/.music.MusicActivity", "org.lineageos.twelve", "org.lineageos.eleven", "com.sec.android.app.music",
                "org.fossify.musicplayer", "code.name.monkey.retromusic", "com.maxmpz.audioplayer",
                "com.google.android.apps.youtube.music"),
            Intent.CATEGORY_APP_MUSIC, listOf("musik", "music", "twelve")),
        Role("Safari", listOf("safari"),
            listOf("org.lineageos.jelly", "org.mozilla.firefox", "org.mozilla.fennec_fdroid",
                "org.ironfoxoss.ironfox", "com.brave.browser", "com.sec.android.app.sbrowser",
                "com.android.chrome"),
            Intent.CATEGORY_APP_BROWSER, listOf("browser", "internet", "firefox", "jelly")),
        Role("Mail", listOf("mail"),
            listOf("net.thunderbird.android", "com.fsck.k9", "eu.faircode.email", "com.android.email",
                "com.samsung.android.email.provider", "com.google.android.gm"),
            Intent.CATEGORY_APP_EMAIL, listOf("mail", "e-mail", "email")),
    )

    /** Ergebnis: App-Key → Treffer. */
    fun match(apps: List<AppEntry>, iconFiles: Map<String, Uri>): Map<String, ThemeMatch> {
        if (iconFiles.isEmpty()) return emptyMap()
        val result = HashMap<String, ThemeMatch>()
        val used = HashSet<String>()
        val pm = context.packageManager

        roles.forEachIndexed { index, role ->
            val uri = role.files.firstNotNullOfOrNull { iconFiles[it] } ?: return@forEachIndexed
            val free = apps.filter { it.key !in used }

            // Eigene Nachbauten (als Komponente angegeben) haben immer Vorrang
            val byOwn = free.firstOrNull { it.component.flattenToShortString() in role.packages }
            // Die als Standard eingestellte App (z. B. Standard-Browser) hat Vorrang.
            val byDefault = role.category?.let { cat ->
                pm.resolveActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, cat), PackageManager.MATCH_DEFAULT_ONLY)
                    ?.activityInfo?.packageName
                    ?.let { pkg -> free.firstOrNull { it.packageName == pkg } }
            }
            val byPackage = role.packages.firstNotNullOfOrNull { pkg -> free.firstOrNull { it.packageName == pkg } }
            val byCategory = role.category?.let { cat ->
                val pkgs = pm.queryIntentActivities(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, cat), 0)
                    .map { it.activityInfo.packageName }
                pkgs.firstNotNullOfOrNull { pkg -> free.firstOrNull { it.packageName == pkg } }
            }
            val byKeyword = free.firstOrNull { app -> labelMatches(app.label, role.keywords) }

            val app = byOwn ?: byDefault ?: byPackage ?: byCategory ?: byKeyword ?: return@forEachIndexed
            used += app.key
            result[app.key] = ThemeMatch(uri, role.label, index)
        }

        // Direkte Treffer (icons/<paketname>.png oder icons/<App-Name>.png) gewinnen immer.
        apps.forEach { app ->
            val direct = iconFiles[app.packageName.lowercase()] ?: iconFiles[app.label.lowercase()]
            if (direct != null) {
                result[app.key] = ThemeMatch(direct, result[app.key]?.label, result[app.key]?.order ?: Int.MAX_VALUE)
            }
        }
        return result
    }

    private fun labelMatches(label: String, keywords: List<String>): Boolean {
        val l = label.lowercase()
        val words = l.split(Regex("[^\\p{L}\\p{N}+-]+")).filter { it.isNotEmpty() }
        return keywords.any { kw -> l == kw || kw in words || (kw.length >= 6 && l.contains(kw)) }
    }
}
