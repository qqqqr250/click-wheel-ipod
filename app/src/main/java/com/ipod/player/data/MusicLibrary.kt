package com.ipod.player.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val albumId: Long,
    val track: Int,
    val videoId: String? = null,
    val artworkUrl: String? = null,
    val playlistId: String? = null,
) {
    val uri: Uri
        get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)

    val isRemote: Boolean
        get() = videoId != null
}

data class Album(
    val id: Long,
    val title: String,
    val artist: String,
    val songs: List<Song>,
)

object MusicLibrary {

    private val caseInsensitive = Comparator<String> { a, b -> a.compareTo(b, ignoreCase = true) }

    fun querySongs(context: Context): List<Song> {
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK,
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val sort = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        val songs = ArrayList<Song>()
        val cursor = context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            null,
            sort,
        ) ?: return songs

        cursor.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durationCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val trackCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)

            while (c.moveToNext()) {
                val duration = c.getLong(durationCol)
                if (duration < 3_000) continue
                songs += Song(
                    id = c.getLong(idCol),
                    title = c.getString(titleCol)?.takeIf { it.isNotBlank() } ?: "Unknown",
                    artist = c.getString(artistCol)
                        ?.takeIf { it.isNotBlank() && it != MediaStore.UNKNOWN_STRING }
                        ?: "Unknown Artist",
                    album = c.getString(albumCol)
                        ?.takeIf { it.isNotBlank() && it != MediaStore.UNKNOWN_STRING }
                        ?: "Unknown Album",
                    durationMs = duration,
                    albumId = c.getLong(albumIdCol),
                    track = c.getInt(trackCol),
                )
            }
        }
        return songs
    }

    fun albums(songs: List<Song>): List<Album> =
        songs.groupBy { it.albumId }
            .map { (albumId, list) ->
                val sorted = list.sortedBy { it.track }
                Album(
                    id = albumId,
                    title = sorted.first().album,
                    artist = sorted.first().artist,
                    songs = sorted,
                )
            }
            .sortedWith { a, b -> caseInsensitive.compare(a.title, b.title) }

    fun artists(songs: List<Song>): List<String> =
        songs.map { it.artist }.distinct().sortedWith(caseInsensitive)
}
