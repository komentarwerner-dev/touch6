package de.touch6.springboard

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.util.Xml
import org.xmlpull.v1.XmlPullParser

/** Liest Icon-Packs im verbreiteten ADW/Nova-Format (appfilter.xml). */
class IconPack(context: Context, val packageName: String) {
    private val res: Resources = context.packageManager.getResourcesForApplication(packageName)
    val label: String = context.packageManager.getApplicationInfo(packageName, 0)
        .loadLabel(context.packageManager).toString()

    private val byComponent = HashMap<String, String>()
    private val byPackage = HashMap<String, String>()

    init {
        val parser: XmlPullParser? = run {
            val id = res.getIdentifier("appfilter", "xml", packageName)
            if (id != 0) res.getXml(id)
            else runCatching {
                Xml.newPullParser().apply { setInput(res.assets.open("appfilter.xml"), "UTF-8") }
            }.getOrNull()
        }
        if (parser != null) {
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "item") {
                    val comp = parser.getAttributeValue(null, "component")
                    val drawable = parser.getAttributeValue(null, "drawable")
                    if (comp != null && drawable != null) {
                        val inner = comp.substringAfter("{", "").substringBefore("}")
                        ComponentName.unflattenFromString(inner)?.let { cn ->
                            byComponent[cn.flattenToString()] = drawable
                            byPackage.putIfAbsent(cn.packageName, drawable)
                        }
                    }
                }
                event = parser.next()
            }
        }
    }

    fun drawableFor(component: ComponentName): Drawable? {
        val name = byComponent[component.flattenToString()] ?: byPackage[component.packageName] ?: return null
        val id = res.getIdentifier(name, "drawable", packageName)
        return if (id != 0) runCatching { res.getDrawable(id, null) }.getOrNull() else null
    }

    companion object {
        private val ACTIONS = listOf(
            "org.adw.launcher.THEMES",
            "com.novalauncher.THEME",
            "com.gau.go.launcherex.theme",
            "org.adw.launcher.icons.ACTION_PICK_ICON",
        )

        /** Installierte Icon-Packs als (Paketname, Name). */
        fun installed(context: Context): List<Pair<String, String>> {
            val pm = context.packageManager
            return ACTIONS.flatMap { pm.queryIntentActivities(Intent(it), PackageManager.GET_META_DATA) }
                .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                .distinctBy { it.first }
                .sortedBy { it.second.lowercase() }
        }
    }
}
