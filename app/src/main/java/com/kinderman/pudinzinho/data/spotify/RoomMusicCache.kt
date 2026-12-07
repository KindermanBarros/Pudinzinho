package com.kinderman.pudinzinho.data.spotify

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.AtomicFile
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** Private lazy cache: 1,000 tracks and up to 1,000 album covers / 300 MiB, never audio.
 * ponytail: AppContainer owns one writer; files and SQLite reconcile after interrupted writes.
 */
class RoomMusicCache(
    database: MusicCacheDatabase,
    private val directory: File,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val maxCovers: Int = 1000,
    private val maxBytes: Long = 300L * 1024 * 1024,
) {
    private val entries = database.entries()
    private val gate = Mutex()
    private var reconciled = false

    init {
        require(maxCovers in 1..1000 && maxBytes > 0)
    }

    suspend fun remember(track: MusicTrack) = withContext(Dispatchers.IO) {
        if (track.uri.length !in 1..512 || track.artists.size > 32 ||
            listOf(track.title, track.artist, track.album).any { it.length > 2000 } ||
            track.artists.any { it.length > 2000 } || (track.imageUrl?.length ?: 0) > 4096) {
            return@withContext
        }
        entries.remember(CachedMusicTrack(track.uri, track.title, track.artist, track.album,
            track.durationMs, track.imageUrl, JSONArray(track.artists).toString(), nowMs()))
    }

    suspend fun track(uri: String): MusicTrack? = withContext(Dispatchers.IO) {
        val row = entries.track(uri) ?: return@withContext null
        entries.touchTrack(uri, nowMs())
        val artists = JSONArray(row.artistsJson)
        MusicTrack(row.uri, row.title, row.artist, row.album, row.durationMs, row.imageUrl,
            (0 until artists.length()).map { artists.getString(it) })
    }

    suspend fun cover(key: String): Bitmap? = withContext(Dispatchers.IO) {
        gate.withLock {
            reconcile()
            val row = entries.cover(key) ?: return@withLock null
            val file = File(directory, fileName(key))
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            if (file.length() in 1..MAX_IMAGE_BYTES) BitmapFactory.decodeFile(file.path, options)
            val bitmap = if (options.outWidth in 1..512 && options.outHeight in 1..512) {
                BitmapFactory.decodeFile(file.path)
            } else null
            if (bitmap == null) {
                entries.removeCover(row.albumKey)
                file.delete()
            } else entries.touchCover(key, nowMs())
            bitmap
        }
    }

    suspend fun saveCover(key: String, bitmap: Bitmap) = withContext(Dispatchers.IO) {
        if (bitmap.isRecycled) return@withContext
        gate.withLock {
            reconcile()
            val factor = minOf(1.0, 512.0 / maxOf(bitmap.width, bitmap.height))
            val scaled = if (factor < 1) bitmap.scale(
                (bitmap.width * factor).toInt().coerceAtLeast(1),
                (bitmap.height * factor).toInt().coerceAtLeast(1)) else bitmap
            val data = try {
                ByteArrayOutputStream().use { stream ->
                    if (!scaled.compress(Bitmap.CompressFormat.JPEG, 85, stream)) {
                        throw IOException("Unable to compress album cover")
                    }
                    stream.toByteArray()
                }
            } finally {
                if (scaled !== bitmap) scaled.recycle()
            }
            if (data.size > MAX_IMAGE_BYTES || data.size > maxBytes) return@withLock
            if (!directory.isDirectory && !directory.mkdirs()) throw IOException("No cover directory")
            val name = fileName(key)
            val atomic = AtomicFile(File(directory, name))
            val output = atomic.startWrite()
            try {
                output.write(data)
                atomic.finishWrite(output)
            } catch (error: Exception) {
                atomic.failWrite(output)
                throw error
            }
            entries.storeCover(CachedAlbumCover(key, name, data.size.toLong(), nowMs()),
                maxCovers, maxBytes).forEach { File(directory, fileName(it.albumKey)).delete() }
        }
    }

    private suspend fun reconcile() {
        if (reconciled) return
        val retained = entries.covers().map { fileName(it.albumKey) }.toSet()
        directory.listFiles().orEmpty().filter { it.name !in retained }.forEach { it.delete() }
        reconciled = true
    }

    private fun fileName(key: String): String = MessageDigest.getInstance("SHA-256")
        .digest(key.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(Locale.ROOT, it) } + ".jpg"

    private companion object {
        const val MAX_IMAGE_BYTES = 512 * 1024L
    }
}
