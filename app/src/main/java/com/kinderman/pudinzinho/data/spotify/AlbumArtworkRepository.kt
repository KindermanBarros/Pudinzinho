package com.kinderman.pudinzinho.data.spotify

import android.graphics.Bitmap
import com.kinderman.pudinzinho.core.ArtworkSource
import kotlinx.coroutines.CancellationException

/** Resolves artwork at export time, including tracks missing a cached SDK bitmap or image URL. */
class AlbumArtworkRepository(
    private val trackArtwork: suspend (String) -> String?,
    private val fetch: suspend (String) -> Bitmap?,
) {
    private val sources = object : LinkedHashMap<String, String>(32, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 32
    }

    suspend fun load(track: MusicTrack, cover: Bitmap? = null): Bitmap? {
        cover?.takeUnless { it.isRecycled }?.let { return it }
        val initial = ArtworkSource.url(track.imageUrl) ?: synchronized(sources) { sources[track.uri] }
        initial?.let { source ->
            attempt { fetch(source) }?.let {
                synchronized(sources) { sources[track.uri] = source }
                return it
            }
        }
        val resolved = ArtworkSource.url(attempt { trackArtwork(track.uri) })
        return resolved?.takeUnless { it == initial }?.let { source ->
            attempt { fetch(source) }?.also { synchronized(sources) { sources[track.uri] = source } }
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
