package com.ipod.player.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.ipod.player.data.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object ArtworkCache {

    private val cache = HashMap<Long, ImageBitmap?>()
    private val loaded = HashSet<Long>()

    suspend fun load(context: Context, song: Song): ImageBitmap? {
        if (loaded.contains(song.id)) return cache[song.id]
        val bitmap = withContext(Dispatchers.IO) { loadBlocking(context, song) }
        cache[song.id] = bitmap
        loaded.add(song.id)
        return bitmap
    }

    private fun loadBlocking(context: Context, song: Song): ImageBitmap? {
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

        return null
    }
}
