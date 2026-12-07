package de.touch6.springboard.music

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val duration: Long,
    val track: Int,
) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)

    fun toMediaItem(): MediaItem = MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title).setArtist(artist).setAlbumTitle(album)
                .setArtworkUri(Uri.parse("content://media/external/audio/albumart/$albumId"))
                .setExtras(android.os.Bundle().apply { putLong("albumId", albumId) })
                .build()
        )
        .build()
}

data class Album(val id: Long, val title: String, val artist: String, val songs: List<Song>)

data class Library(val songs: List<Song>, val albums: List<Album>, val artists: List<Pair<String, List<Album>>>) {
    companion object {
        val EMPTY = Library(emptyList(), emptyList(), emptyList())
    }
}

object MusicLibrary {
    private const val UNKNOWN = "<unknown>"

    fun load(ctx: Context): Library {
        val songs = mutableListOf<Song>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK,
        )
        ctx.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection,
            "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                songs += Song(
                    id = c.getLong(0),
                    title = c.getString(1) ?: "Unbekannt",
                    artist = c.getString(2)?.takeIf { it != UNKNOWN } ?: "Unbekannter Interpret",
                    album = c.getString(3) ?: "Unbekanntes Album",
                    albumId = c.getLong(4),
                    duration = c.getLong(5),
                    track = c.getInt(6) % 1000,
                )
            }
        }
        val sortedSongs = songs.sortedBy { it.title.lowercase() }
        val albums = songs.groupBy { it.albumId }.map { (id, list) ->
            val s = list.sortedWith(compareBy({ it.track }, { it.title.lowercase() }))
            Album(id, s.first().album, s.groupingBy { it.artist }.eachCount().maxBy { it.value }.key, s)
        }.sortedBy { it.title.lowercase() }
        val artists = albums.groupBy { it.artist }.toList().sortedBy { it.first.lowercase() }
        return Library(sortedSongs, albums, artists)
    }

    private val artCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val missing = HashSet<String>()

    /** Albumcover laden (blockierend), null wenn keins vorhanden. */
    fun art(ctx: Context, albumId: Long, px: Int): Bitmap? {
        val key = "$albumId@$px"
        artCache.get(key)?.let { return it }
        if (key in missing) return null
        val bmp = runCatching {
            ctx.contentResolver.loadThumbnail(
                ContentUris.withAppendedId(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, albumId), Size(px, px), null,
            )
        }.getOrNull()
        if (bmp != null) artCache.put(key, bmp) else missing += key
        return bmp
    }
}
