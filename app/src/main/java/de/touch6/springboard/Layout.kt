package de.touch6.springboard

import android.content.pm.ApplicationInfo
import org.json.JSONArray
import org.json.JSONObject

/** Ein Platz auf dem Homescreen: eine App, ein Ordner oder (beim Ziehen) eine Lücke. */
sealed interface Item {
    val id: String
}

data class AppItem(val key: String) : Item {
    override val id: String get() = key
}

data class FolderItem(override val id: String, val name: String, val apps: List<String>) : Item

data object Placeholder : Item {
    override val id: String = "__placeholder__"
}

const val PAGE_SIZE = 20

/** Seiten auffüllen: Zu volle Seiten schieben ihre letzten Icons auf die nächste. */
fun normalizePages(pages: List<List<Item>>, dropEmpty: Boolean = true): List<List<Item>> {
    val out = mutableListOf<List<Item>>()
    var carry = emptyList<Item>()
    for (p in pages) {
        val cur = carry + p
        out += cur.take(PAGE_SIZE)
        carry = cur.drop(PAGE_SIZE)
    }
    while (carry.isNotEmpty()) { out += carry.take(PAGE_SIZE); carry = carry.drop(PAGE_SIZE) }
    val result = if (dropEmpty) out.filter { it.isNotEmpty() } else out
    return result.ifEmpty { listOf(emptyList()) }
}

fun List<List<Item>>.cleanedPages(): List<List<Item>> = normalizePages(map { it.cleaned() })

fun List<List<Item>>.withoutAppInPages(key: String): List<List<Item>> = map { it.withoutApp(key) }

object PageCodec {
    fun encode(pages: List<List<Item>>): String =
        JSONArray().apply { pages.forEach { put(JSONArray(LayoutCodec.encode(it))) } }.toString()

    /** Liest das Seitenformat – oder die frühere flache Liste (wird in 20er-Seiten geteilt). */
    fun decode(json: String): List<List<Item>> = runCatching {
        val arr = JSONArray(json)
        if (arr.length() > 0 && arr.get(0) is JSONArray) {
            (0 until arr.length()).map { LayoutCodec.decode(arr.getJSONArray(it).toString()) }
        } else LayoutCodec.decode(json).chunked(PAGE_SIZE)
    }.getOrDefault(emptyList())
}

object LayoutCodec {
    fun encode(items: List<Item>): String {
        val arr = JSONArray()
        items.forEach { item ->
            when (item) {
                is AppItem -> arr.put(JSONObject().put("a", item.key))
                is FolderItem -> arr.put(
                    JSONObject().put("f", item.id).put("n", item.name).put("apps", JSONArray(item.apps))
                )
                Placeholder -> Unit
            }
        }
        return arr.toString()
    }

    fun decode(json: String): List<Item> = runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            when {
                o.has("a") -> AppItem(o.getString("a"))
                o.has("f") -> {
                    val apps = o.getJSONArray("apps")
                    FolderItem(o.getString("f"), o.optString("n", "Ordner"), (0 until apps.length()).map { apps.getString(it) })
                }
                else -> null
            }
        }
    }.getOrDefault(emptyList())
}

/** Entfernt eine App aus Raster und Ordnern; leere Ordner verschwinden. */
fun List<Item>.withoutApp(key: String): List<Item> = mapNotNull { item ->
    when (item) {
        is AppItem -> item.takeIf { it.key != key }
        is FolderItem -> item.copy(apps = item.apps - key).takeIf { it.apps.isNotEmpty() }
        Placeholder -> null
    }
}

fun List<Item>.cleaned(): List<Item> = mapNotNull { item ->
    when (item) {
        is FolderItem -> item.takeIf { it.apps.isNotEmpty() }
        Placeholder -> null
        else -> item
    }
}

/** Ordnername wie früher aus der App-Kategorie. */
fun folderNameFor(app: AppEntry?): String = when (app?.info?.applicationInfo?.category) {
    ApplicationInfo.CATEGORY_GAME -> "Spiele"
    ApplicationInfo.CATEGORY_AUDIO -> "Musik"
    ApplicationInfo.CATEGORY_VIDEO -> "Unterhaltung"
    ApplicationInfo.CATEGORY_IMAGE -> "Fotografie"
    ApplicationInfo.CATEGORY_SOCIAL -> "Soziale Netze"
    ApplicationInfo.CATEGORY_NEWS -> "Nachrichten"
    ApplicationInfo.CATEGORY_MAPS -> "Navigation"
    ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Produktivität"
    ApplicationInfo.CATEGORY_ACCESSIBILITY -> "Bedienungshilfen"
    else -> "Dienstprogramme"
}
