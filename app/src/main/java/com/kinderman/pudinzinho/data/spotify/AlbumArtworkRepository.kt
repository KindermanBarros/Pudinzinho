package com.kinderman.pudinzinho.data.spotify

import android.graphics.Bitmap
import com.kinderman.pudinzinho.core.ArtworkSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Resolves artwork at export time, including tracks missing a cached SDK bitmap or image URL. */
class AlbumArtworkRepository(
    private val trackArtwork: suspend (String) -> String?,
    private val fetch: suspend (String) -> Bitmap?,
    private val sdkArtwork: suspend (String) -> Bitmap? = { null },
) {
    private val mutex = Mutex()
    private val bitmaps = object : android.util.LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    private val lastLookup = object : LinkedHashMap<String, Long>(128, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?) = size > 128
    }
    private val sources = object : LinkedHashMap<String, String>(32, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 32
    }

    suspend fun load(track: MusicTrack, cover: Bitmap? = null): Bitmap? = mutex.withLock {
        cover?.takeUnless { it.isRecycled }?.let {
            bitmaps.put(track.uri, it)
            return@withLock it
        }
        bitmaps.get(track.uri)?.takeUnless { it.isRecycled }?.let { return@withLock it }
        attempt { sdkArtwork(track.uri) }?.let {
            bitmaps.put(track.uri, it)
            return@withLock it
        }
        val initial = ArtworkSource.url(track.imageUrl) ?: synchronized(sources) { sources[track.uri] }
        initial?.let { source ->
            attempt { fetch(source) }?.let {
                synchronized(sources) { sources[track.uri] = source }
                bitmaps.put(track.uri, it)
                return@withLock it
            }
        }
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastLookup[track.uri]?.let { now - it < 60_000 } == true) return@withLock null
        lastLookup[track.uri] = now
        val resolved = ArtworkSource.url(attempt { trackArtwork(track.uri) })
        resolved?.takeUnless { it == initial }?.let { source ->
            attempt { fetch(source) }?.also {
                synchronized(sources) { sources[track.uri] = source }
                bitmaps.put(track.uri, it)
            }
        }
    }

    private suspend fun <T> attempt(action: suspend () -> T?): T? = try {
        action()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }
}
