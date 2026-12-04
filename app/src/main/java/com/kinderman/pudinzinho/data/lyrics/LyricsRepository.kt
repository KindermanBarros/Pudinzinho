package com.kinderman.pudinzinho.data.lyrics

import com.kinderman.pudinzinho.core.LrcParser
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.core.LyricsfileParser
import com.kinderman.pudinzinho.data.network.HttpFailure
import com.kinderman.pudinzinho.data.network.awaitText
import com.kinderman.pudinzinho.data.network.identify
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

interface LyricsProvider {
    val name: String
    suspend fun find(track: MusicTrack): LyricsDocument?
}

class LrclibProvider(private val http: OkHttpClient) : LyricsProvider {
    override val name = "LRCLIB"

    override suspend fun find(track: MusicTrack): LyricsDocument? {
        val url = "https://lrclib.net/api/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", track.title)
            .addQueryParameter("artist_name", track.artist)
            .addQueryParameter("album_name", track.album)
            .addQueryParameter("duration", (track.durationMs / 1000.0).toString())
            .build()
        val data = try {
            JSONObject(http.newCall(Request.Builder().url(url).identify().build()).awaitText(maxBytes = 2 * 1024 * 1024))
        } catch (e: HttpFailure) {
            if (e.status == 404) return null
            throw e
        }
        val instrumental = data.optBoolean("instrumental")
        if (data.optBoolean("hasWordSync")) {
            val yaml = data.optString("lyricsfile").takeUnless { it.isBlank() || it == "null" }
            if (yaml != null) {
                val rich = withContext(Dispatchers.Default) {
                    try { LyricsfileParser.parse(yaml, name) }
                    catch (error: CancellationException) { throw error }
                    catch (_: Exception) { null }
                }
                if (rich != null && rich.lines.any { it.hasWordTiming }) return rich
            }
        }
        val plain = data.optString("plainLyrics", "").takeUnless { it == "null" }.orEmpty()
        val timed = data.optString("syncedLyrics", "").takeUnless { it == "null" }.orEmpty()
        val lines = LrcParser.parse(timed)
        if (!instrumental && plain.isBlank() && lines.isEmpty()) return null
        return LyricsDocument(name, plain.ifBlank { lines.joinToString("\n") { it.text } }, lines, instrumental)
    }
}

class LyricsOvhProvider(private val http: OkHttpClient) : LyricsProvider {
    override val name = "lyrics.ovh"

    override suspend fun find(track: MusicTrack): LyricsDocument? {
        val url = "https://api.lyrics.ovh/v1".toHttpUrl().newBuilder()
            .addPathSegment(track.artist)
            .addPathSegment(track.title)
            .build()
        val data = try {
            JSONObject(http.newCall(Request.Builder().url(url).identify().build()).awaitText())
        } catch (e: HttpFailure) {
            if (e.status == 404) return null
            throw e
        }
        return data.optString("lyrics").takeIf { it.isNotBlank() }?.let { LyricsDocument(name, it) }
    }
}

class LyricsRepository(private val providers: List<LyricsProvider>) {
    private data class Cached(val document: LyricsDocument?, val expiresAt: Long)

    private val cache = object : LinkedHashMap<String, Cached>(32, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Cached>?) = size > 32
    }

    suspend fun find(track: MusicTrack, refresh: Boolean = false): LyricsDocument? {
        val key = "${track.uri}:${track.durationMs}"
        if (!refresh) {
            synchronized(cache) { cache[key] }
                ?.takeIf { it.expiresAt > System.currentTimeMillis() }
                ?.let { return it.document }
        }
        var failure: Exception? = null
        for (provider in providers) {
            val document = try {
                provider.find(track)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = e
                null
            }
            if (document != null) {
                synchronized(cache) { cache[key] = Cached(document, System.currentTimeMillis() + 3_600_000) }
                return document
            }
        }
        failure?.let { throw it }
        synchronized(cache) { cache[key] = Cached(null, System.currentTimeMillis() + 300_000) }
        return null
    }
}
