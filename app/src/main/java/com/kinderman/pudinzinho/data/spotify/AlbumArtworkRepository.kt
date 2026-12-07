package com.kinderman.pudinzinho.data.spotify

import android.graphics.Bitmap
import com.kinderman.pudinzinho.core.ArtworkSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Resolves visible/export artwork, sharing successful bitmaps across tracks on the same album.
 * ponytail: 32 lock stripes bound memory; rare album collisions share a queue.
 */
class AlbumArtworkRepository(
    private val trackArtwork: suspend (String) -> String?,
    private val fetch: suspend (String) -> Bitmap?,
    private val sdkArtwork: suspend (String) -> Bitmap? = { null },
    private val albumArtwork: suspend (MusicTrack) -> String? = { null },
) {
    private val locks = Array(32) { Mutex() }
    private val bitmaps = object : android.util.LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    private val lastLookup = object : LinkedHashMap<String, Long>(128, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?) = size > 128
    }
    private val sources = object : LinkedHashMap<String, String>(32, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 32
    }

    suspend fun load(track: MusicTrack, cover: Bitmap? = null): Bitmap? {
        val key = MusicBrainzArtworkRepository.albumKey(track) ?: track.uri
        cover?.takeUnless { it.isRecycled }?.let {
            bitmaps.put(key, it)
            return it
        }
        bitmaps.get(key)?.takeUnless { it.isRecycled }?.let { return it }
        return locks[(key.hashCode() and Int.MAX_VALUE) % locks.size].withLock {
            bitmaps.get(key)?.takeUnless { it.isRecycled }?.let { return@withLock it }
            attempt { sdkArtwork(track.uri) }?.let {
                bitmaps.put(key, it)
                return@withLock it
            }
            val initial = ArtworkSource.url(track.imageUrl) ?: synchronized(sources) { sources[key] }
            initial?.let { source ->
                attempt { fetch(source) }?.let {
                    synchronized(sources) { sources[key] = source }
                    bitmaps.put(key, it)
                    return@withLock it
                }
            }
            val now = android.os.SystemClock.elapsedRealtime()
            val recent = synchronized(lastLookup) {
                if (lastLookup[key]?.let { now - it < 60_000 } == true) true
                else { lastLookup[key] = now; false }
            }
            if (recent) return@withLock null
            val resolved = ArtworkSource.url(attempt { albumArtwork(track) })
                ?: ArtworkSource.url(attempt { trackArtwork(track.uri) })
            resolved?.takeUnless { it == initial }?.let { source ->
                attempt { fetch(source) }?.also {
                    synchronized(sources) { sources[key] = source }
                    bitmaps.put(key, it)
                }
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
