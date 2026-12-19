package com.kinderman.pudinzinho.data.spotify

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import coil.annotation.ExperimentalCoilApi
import coil.disk.DiskCache
import com.kinderman.pudinzinho.core.ArtworkSource
import com.kinderman.pudinzinho.data.network.awaitText
import com.kinderman.pudinzinho.data.network.identify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** Resolves visible/export artwork, sharing successful bitmaps across tracks on the same album.
 * ponytail: 32 lock stripes bound memory; rare album collisions share a queue.
 */
@OptIn(ExperimentalCoilApi::class)
class AlbumArtworkRepository(
    private val trackArtwork: suspend (String) -> String?,
    private val fetch: suspend (String) -> Bitmap?,
    private val sdkArtwork: suspend (String) -> Bitmap? = { null },
    private val albumArtwork: suspend (MusicTrack) -> String? = { null },
    private val persistentCache: RoomMusicCache? = null,
    private val publicArtwork: suspend (String) -> String? = { null },
    @Suppress("UNUSED_PARAMETER") private val gameDiskCache: DiskCache? = null,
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

    suspend fun loadGameCover(uri: String, imageUrl: String?): Bitmap? =
        load(MusicTrack(uri, "", "", "", 0, imageUrl), allowPublicArtwork = true)

    suspend fun load(
        track: MusicTrack,
        cover: Bitmap? = null,
        allowPublicArtwork: Boolean = false,
    ): Bitmap? = withContext(Dispatchers.IO) {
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
        val disk = gameDiskCache?.takeIf { allowPublicArtwork && SPOTIFY_TRACK_URI_REGEX.matches(current.uri) }
        val diskKey = "game-cover:${current.uri}"
        suspend fun storeGameBitmap(bitmap: Bitmap): Bitmap {
            bitmaps.put(key, bitmap)
            if (disk != null) attempt { disk.writeGameCover(diskKey, bitmap) }
            return bitmap
        }
        cover?.takeUnless { it.isRecycled }?.let {
            if (bitmaps.get(key) !== it) rememberCover(key, it)
            if (disk != null) attempt { disk.writeGameCover(diskKey, it) }
            return@withContext it
        }
        bitmaps.get(key)?.takeUnless { it.isRecycled }?.let {
            if (disk != null) attempt { disk.writeGameCover(diskKey, it) }
            return@withContext it
        }
        locks[(key.hashCode() and Int.MAX_VALUE) % locks.size].withLock {
            bitmaps.get(key)?.takeUnless { it.isRecycled }?.let { return@withLock it }
            if (disk != null) {
                attempt {
                    disk.openSnapshot(diskKey)?.use { snapshot ->
                        BitmapFactory.decodeFile(snapshot.data.toString())
                    }
                }?.let { cached ->
                    bitmaps.put(key, cached)
                    return@withLock cached
                }
            }
            attempt { persistentCache?.cover(key) }?.let {
                bitmaps.put(key, it)
                if (disk != null) attempt { disk.writeGameCover(diskKey, it) }
                return@withLock it
            }
            attempt { sdkArtwork(current.uri) }?.let {
                return@withLock if (disk != null) storeGameBitmap(it) else rememberCover(key, it)
            }
            val initial = ArtworkSource.url(current.imageUrl) ?: synchronized(sources) { sources[key] }
            initial?.let { source ->
                attempt { fetch(source) }?.let {
                    synchronized(sources) { sources[key] = source }
                    return@withLock if (disk != null) storeGameBitmap(it) else rememberCover(key, it)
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
                    return@withLock if (disk != null) storeGameBitmap(it) else rememberCover(key, it)
                }
            }
            if (!allowPublicArtwork || !SPOTIFY_TRACK_URI_REGEX.matches(current.uri)) return@withLock null
            val publicKey = "oembed:${current.uri}"
            val publicRecent = synchronized(lastLookup) {
                if (lastLookup[publicKey]?.let { now - it < 60_000 } == true) true
                else { lastLookup[publicKey] = now; false }
            }
            if (publicRecent) return@withLock null
            withTimeoutOrNull(5_000) {
                attempt { publicArtwork(current.uri) }
                    ?.takeUnless { it == initial || it == resolved }
                    ?.let { source ->
                        attempt { fetch(source) }?.let {
                            synchronized(sources) { sources[key] = source }
                            if (disk != null) storeGameBitmap(it) else rememberCover(key, it)
                        }
                    }
            }
        }
    }

    private fun DiskCache.writeGameCover(key: String, bitmap: Bitmap) {
        val editor = openEditor(key) ?: return
        val saved = try {
            // Coil stores two files per entry. Game covers have no HTTP metadata.
            editor.metadata.toFile().writeBytes(byteArrayOf())
            editor.data.toFile().outputStream().buffered().use {
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)
            }
        } catch (error: Exception) {
            editor.abort()
            throw error
        }
        if (saved) editor.commit() else editor.abort()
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

internal suspend fun spotifyTrackThumbnail(http: OkHttpClient, uri: String): String? {
    if (!SPOTIFY_TRACK_URI_REGEX.matches(uri)) return null
    val id = uri.removePrefix("spotify:track:")
    val requestUrl = "https://open.spotify.com/oembed".toHttpUrl().newBuilder()
        .addQueryParameter("url", "https://open.spotify.com/track/$id").build()
    val request = Request.Builder().url(requestUrl).identify().build()
    val payload = JSONObject(http.newCall(request).awaitText(maxBytes = 16_384))
    val thumbnail = payload.optString("thumbnail_url").toHttpUrlOrNull() ?: return null
    return thumbnail.takeIf {
        it.isHttps && (it.host == "i.scdn.co" || it.host.endsWith(".spotifycdn.com"))
    }?.toString()
}
