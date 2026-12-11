package com.ipod.player.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.ipod.player.data.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

object ArtworkCache {

    private val cache = HashMap<String, ImageBitmap?>()
    private val loaded = HashSet<String>()

    suspend fun load(context: Context, song: Song): ImageBitmap? {
        val key = song.artworkUrl?.takeIf { it.isNotBlank() }
            ?: "song:${song.id}"
        if (loaded.contains(key)) return cache[key]
        val bitmap = withContext(Dispatchers.IO) { loadBlocking(context, song) }
        cache[key] = bitmap
        loaded.add(key)
        return bitmap
    }

    private fun loadBlocking(context: Context, song: Song): ImageBitmap? {
        if (song.isRemote) {
            loadRemoteArtwork(song)?.let { return it }
        }

        if (!song.isRemote) {
            // 1. Artwork embedded in the file
            try {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, song.uri)
                    val bytes: ByteArray? = retriever.embeddedPicture
                    if (bytes != null) {
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let {
                            return it.asImageBitmap()
                        }
                    }
                } finally {
                    retriever.release()
                }
            } catch (_: Exception) {
            }

            // 2. System album art provider
            try {
                val artUri = android.content.ContentUris.withAppendedId(
                    android.net.Uri.parse("content://media/external/audio/albumart"),
                    song.albumId,
                )
                context.contentResolver.openInputStream(artUri)?.use { stream ->
                    val bytes = stream.readBytes()
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let {
                        return it.asImageBitmap()
                    }
                }
            } catch (_: Exception) {
            }
        }

        return null
    }

    private fun loadRemoteArtwork(song: Song): ImageBitmap? {
        val urls = buildList {
            song.artworkUrl?.takeIf { it.isNotBlank() }?.let(::add)
            song.videoId?.let { add("https://i.ytimg.com/vi/$it/hqdefault.jpg") }
        }
        for (url in urls) {
            try {
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    setRequestProperty(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                            "(KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36",
                    )
                }
                try {
                    if (connection.responseCode !in 200..299) continue
                    val bytes = connection.inputStream.use { it.readBytes() }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let {
                        return it.asImageBitmap()
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (_: Exception) {
            }
        }
        return null
    }
}
