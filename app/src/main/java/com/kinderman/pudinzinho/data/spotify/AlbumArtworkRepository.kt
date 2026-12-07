package com.kinderman.pudinzinho.data.spotify

import android.graphics.Bitmap
import com.kinderman.pudinzinho.core.ArtworkSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    private val persistentCache: RoomMusicCache? = null,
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

    suspend fun load(track: MusicTrack, cover: Bitmap? = null): Bitmap? = withContext(Dispatchers.IO) {
        val cachedTrack = attempt { persistentCache?.track(track.uri) }
        val current = track.copy(
            title = track.title.ifBlank { cachedTrack?.title.orEmpty() },
            artist = track.artist.ifBlank { cachedTrack?.artist.orEmpty() },
            album = track.album.ifBlank { cachedTrack?.album.orEmpty() },
            durationMs = track.durationMs.takeIf { it > 0 } ?: cachedTrack?.durationMs ?: 0,
            imageUrl = track.imageUrl ?: cachedTrack?.imageUrl,
            artists = track.artists.ifEmpty { cachedTrack?.artists.orEmpty() },
        )
        attempt { persistentCache?.remember(current) }
        val key = MusicBrainzArtworkRepository.albumKey(current) ?: current.uri
        cover?.takeUnless { it.isRecycled }?.let {
            if (bitmaps.get(key) !== it) rememberCover(key, it)
            return@withContext it
        }
        bitmaps.get(key)?.takeUnless { it.isRecycled }?.let { return@withContext it }
        locks[(key.hashCode() and Int.MAX_VALUE) % locks.size].withLock {
            bitmaps.get(key)?.takeUnless { it.isRecycled }?.let { return@withLock it }
            attempt { persistentCache?.cover(key) }?.let {
                bitmaps.put(key, it)
                return@withLock it
            }
            attempt { sdkArtwork(current.uri) }?.let {
                return@withLock rememberCover(key, it)
            }
            val initial = ArtworkSource.url(current.imageUrl) ?: synchronized(sources) { sources[key] }
            initial?.let { source ->
                attempt { fetch(source) }?.let {
                    synchronized(sources) { sources[key] = source }
                    return@withLock rememberCover(key, it)
                }
            }
            val now = android.os.SystemClock.elapsedRealtime()
            val recent = synchronized(lastLookup) {
                if (lastLookup[key]?.let { now - it < 60_000 } == true) true
                else { lastLookup[key] = now; false }
            }
            if (recent) return@withLock null
            val resolved = ArtworkSource.url(attempt { albumArtwork(current) })
                ?: ArtworkSource.url(attempt { trackArtwork(current.uri) })
            resolved?.takeUnless { it == initial }?.let { source ->
                attempt { fetch(source) }?.let {
                    synchronized(sources) { sources[key] = source }
                    rememberCover(key, it)
                }
            }
        }
    }

    private suspend fun rememberCover(key: String, bitmap: Bitmap): Bitmap {
        bitmaps.put(key, bitmap)
        attempt { persistentCache?.saveCover(key, bitmap) }
        return bitmap
    }

    private suspend fun <T> attempt(action: suspend () -> T?): T? = try {
        action()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }
}
