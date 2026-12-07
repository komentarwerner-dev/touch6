package de.touch6.springboard

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.documentfile.provider.DocumentFile

/**
 * Ein Theme ist ein Ordner, den du selbst auf dem Gerät anlegst:
 *
 *   Theme/
 *     wallpaper.png     Homescreen-Hintergrund
 *     lockscreen.png    (optional) eigener Sperrbildschirm-Hintergrund
 *     dock.png          (optional) eigenes Dock-Bild
 *     linen.png         (optional) Stoff-Hintergrund für Ordner (wird gekachelt)
 *     icons/            Icons, benannt nach Paketname oder App-Name,
 *                       z. B. org.lineageos.etar.png oder Kalender.png
 */
data class WallpaperFile(val name: String, val uri: Uri)

data class ThemeData(
    val folderName: String?,
    val wallpapers: List<WallpaperFile>,
    val wallpaperName: String?,
    val wallpaper: ImageBitmap?,
    val lockWallpaper: ImageBitmap?,
    val dock: ImageBitmap?,
    val linen: ImageBitmap?,
    val iconFiles: Map<String, Uri>,
    val iconPackLabel: String?,
) {
    companion object {
        val EMPTY = ThemeData(null, emptyList(), null, null, null, null, null, emptyMap(), null)
    }
}

class ThemeManager(private val context: Context) {
    private val prefs = context.getSharedPreferences("theme", Context.MODE_PRIVATE)

    var treeUri: Uri?
        get() = prefs.getString("tree", null)?.let(Uri::parse)
        set(value) = prefs.edit().putString("tree", value?.toString()).apply()

    var wallpaperName: String?
        get() = prefs.getString("wallpaper", null)
        set(value) = prefs.edit().putString("wallpaper", value).apply()

    var iconPackPackage: String?
        get() = prefs.getString("iconpack", null)
        set(value) = prefs.edit().putString("iconpack", value).apply()

    fun setFolder(uri: Uri) {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        treeUri = uri
    }

    fun clearFolder() {
        treeUri?.let {
            runCatching {
                context.contentResolver.releasePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        treeUri = null
    }

    fun loadIconPack(): IconPack? = iconPackPackage?.let { runCatching { IconPack(context, it) }.getOrNull() }

    /** Blockierend – im Hintergrund aufrufen. */
    fun load(iconPack: IconPack?): ThemeData {
        val tree = treeUri ?: return ThemeData.EMPTY.copy(iconPackLabel = iconPack?.label)
        return try {
            val root = listChildren(tree, DocumentsContract.getTreeDocumentId(tree))
            fun find(name: String) = root.firstOrNull { !it.isDir && it.baseName == name }
            val screen = context.resources.displayMetrics
            val maxDim = maxOf(screen.widthPixels, screen.heightPixels)

            val iconsDir = root.firstOrNull { it.isDir && it.name.equals("icons", ignoreCase = true) }
            val icons = iconsDir?.let { dir -> listChildren(tree, dir.docId) }
                ?.filter { !it.isDir }
                ?.associate { it.baseName to it.uri }
                ?: emptyMap()

            val images = root.filter {
                !it.isDir && it.name.substringAfterLast('.').lowercase() in setOf("jpg", "jpeg", "png", "webp") &&
                    it.baseName !in setOf("dock", "linen", "lockscreen")
            }.sortedBy { if (it.baseName == "wallpaper") "" else it.name.lowercase() }
            val chosen = images.firstOrNull { it.name == wallpaperName } ?: find("wallpaper")

            ThemeData(
                folderName = DocumentFile.fromTreeUri(context, tree)?.name,
                wallpapers = images.map { WallpaperFile(it.name, it.uri) },
                wallpaperName = chosen?.name,
                wallpaper = chosen?.let { decode(it.uri, maxDim, software = false)?.asImageBitmap() },
                lockWallpaper = find("lockscreen")?.let { decode(it.uri, maxDim, software = false)?.asImageBitmap() },
                dock = find("dock")?.let { decode(it.uri, maxDim, software = false)?.asImageBitmap() },
                linen = find("linen")?.let { decode(it.uri, 1024, software = true)?.asImageBitmap() },
                iconFiles = icons,
                iconPackLabel = iconPack?.label,
            )
        } catch (e: Exception) {
            ThemeData.EMPTY.copy(iconPackLabel = iconPack?.label)
        }
    }

    fun decode(uri: Uri, maxDim: Int, software: Boolean): Bitmap? = runCatching {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            if (software) decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val largest = maxOf(info.size.width, info.size.height)
            if (largest > maxDim) {
                val scale = maxDim.toFloat() / largest
                decoder.setTargetSize(
                    (info.size.width * scale).toInt().coerceAtLeast(1),
                    (info.size.height * scale).toInt().coerceAtLeast(1),
                )
            }
        }
    }.getOrNull()

    private data class Child(val name: String, val uri: Uri, val docId: String, val isDir: Boolean) {
        val baseName: String get() = name.substringBeforeLast('.').lowercase()
    }

    private fun listChildren(tree: Uri, docId: String): List<Child> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        val out = mutableListOf<Child>()
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                val isDir = c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR
                out += Child(name, DocumentsContract.buildDocumentUriUsingTree(tree, id), id, isDir)
            }
        }
        return out
    }
}
