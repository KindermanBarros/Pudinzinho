package com.kinderman.pudinzinho.data.lyrics

import com.kinderman.pudinzinho.core.LrcParser
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.core.LyricsfileParser
import com.kinderman.pudinzinho.core.withoutEditorialCredits
import com.kinderman.pudinzinho.data.network.HttpFailure
import com.kinderman.pudinzinho.data.network.awaitText
import com.kinderman.pudinzinho.data.network.identify
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
        val primary = try {
            JSONObject(http.newCall(Request.Builder().url(url).identify().build()).awaitText(maxBytes = 2 * 1024 * 1024))
        } catch (e: HttpFailure) {
            if (e.status != 404) throw e
            null
        }
        val data = if (primary != null && primary.optBoolean("hasWordSync")) {
            primary
        } else {
            val searchUrl = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
                .addQueryParameter("track_name", track.title)
                .addQueryParameter("artist_name", track.artist)
                .build()
            val results = try {
                org.json.JSONArray(
                    http.newCall(Request.Builder().url(searchUrl).identify().build()).awaitText(maxBytes = 2 * 1024 * 1024)
                )
            } catch (error: CancellationException) { throw error }
            catch (_: Exception) { null }
            val candidates = if (results != null) (0 until results.length()).map { results.getJSONObject(it) } else emptyList()
            val durationSec = track.durationMs / 1000.0
            fun matchesDuration(item: JSONObject): Boolean {
                if (track.durationMs <= 0L) return true
                val d = item.optDouble("duration", -1.0)
                return d <= 0.0 || kotlin.math.abs(d - durationSec) <= 5.0
            }
            candidates.firstOrNull { it.optBoolean("hasWordSync") && matchesDuration(it) }
                ?: primary
                ?: candidates.firstOrNull { it.optString("syncedLyrics").isNotBlank() && matchesDuration(it) }
                ?: candidates.firstOrNull { it.optString("syncedLyrics").isNotBlank() }
                ?: candidates.firstOrNull()
                ?: return null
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

class LyricsRepository(
    private val providers: List<LyricsProvider>,
    private val providerTimeoutMs: Long = 6000,
    private val persistentCache: LyricsCache? = null,
) {
    private data class Cached(val document: LyricsDocument?, val expiresAt: Long)
    private data class LookupLock(val mutex: Mutex = Mutex(), var users: Int = 0)
    private val lookupLocks = LinkedHashMap<String, LookupLock>()

    private val cache = object : LinkedHashMap<String, Cached>(32, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Cached>?) = size > 32
    }

    suspend fun find(track: MusicTrack, refresh: Boolean = false): LyricsDocument? {
        val entry = synchronized(lookupLocks) {
            lookupLocks.getOrPut("${track.uri}:${track.durationMs}") { LookupLock() }.also { it.users++ }
        }
        try {
            return entry.mutex.withLock {
                findLocked(track, refresh)?.let { document ->
                    if (document.source == "\u004d\u0075\u0073\u0069\u0078\u006d\u0061\u0074\u0063\u0068") document.copy(source = "M-Provider")
                    else document
                }
            }
        } finally {
            synchronized(lookupLocks) {
                entry.users--
                lookupLocks.entries.filter { it.value.users == 0 }.take((lookupLocks.size - 32).coerceAtLeast(0))
                    .map { it.key }.forEach(lookupLocks::remove)
            }
        }
    }

    private suspend fun findLocked(track: MusicTrack, refresh: Boolean): LyricsDocument? {
        val key = "${track.uri}:${track.durationMs}"
        if (!refresh) {
            synchronized(cache) { cache[key] }
                ?.takeIf { it.expiresAt > System.currentTimeMillis() }
                ?.let { return it.document?.withoutEditorialCredits() }
        }
        val saved = persistentCache?.get(track)?.withoutEditorialCredits()
        if (!refresh && saved != null) return saved
        return coroutineScope {
            val lookups = providers.map { provider ->
                async {
                    try {
                        Result.success(withTimeoutOrNull(providerTimeoutMs) { provider.find(track) })
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Result.failure<LyricsDocument?>(error)
                    }
                }
            }
            try {
                var failure: Throwable? = null
                var fallback: LyricsDocument? = saved
                for (lookup in lookups) {
                    val result = lookup.await()
                    result.exceptionOrNull()?.let { failure = it }
                    val document = result.getOrNull()?.withoutEditorialCredits() ?: continue
                    if ((document.instrumental && fallback == null) || document.lines.any { it.hasWordTiming }) {
                        persistentCache?.put(track, document)
                        synchronized(cache) { cache[key] = Cached(document, System.currentTimeMillis() + 3_600_000) }
                        return@coroutineScope document
                    }
                    if (fallback == null ||
                        (fallback.lines.none { it.text.isNotBlank() } &&
                            document.lines.any { it.text.isNotBlank() })
                    ) fallback = document
                }
                fallback?.let {
                    val ttl = if (it.lines.any { line -> line.hasWordTiming }) 3_600_000 else 60_000
                    synchronized(cache) { cache[key] = Cached(it, System.currentTimeMillis() + ttl) }
                    return@coroutineScope it
                }
                failure?.let { throw it }
                synchronized(cache) { cache[key] = Cached(null, System.currentTimeMillis() + 300_000) }
                null
            } finally {
                lookups.forEach { it.cancel() }
            }
        }
    }
}
