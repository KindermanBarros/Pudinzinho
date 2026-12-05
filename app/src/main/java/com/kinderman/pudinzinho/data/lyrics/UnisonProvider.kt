package com.kinderman.pudinzinho.data.lyrics

import com.kinderman.pudinzinho.core.LyricsCredit
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.core.TtmlParser
import com.kinderman.pudinzinho.data.network.HttpFailure
import com.kinderman.pudinzinho.data.network.awaitText
import com.kinderman.pudinzinho.data.network.identify
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.data.spotify.SPOTIFY_TRACK_URI_REGEX
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Public Spotify-ID lookup; only usable rich TTML with linked community credits is accepted. */
class UnisonProvider(http: OkHttpClient) : LyricsProvider {
    override val name = "Unison"
    private val http = http.newBuilder().callTimeout(4, TimeUnit.SECONDS)
        .connectTimeout(3, TimeUnit.SECONDS).build()

    override suspend fun find(track: MusicTrack): LyricsDocument? {
        if (!SPOTIFY_TRACK_URI_REGEX.matches(track.uri)) return null
        return try {
            withTimeoutOrNull(5000) {
                val url = "https://unison.betterlyrics.org/lyrics".toHttpUrl().newBuilder()
                    .addQueryParameter("spotify", track.uri.substringAfterLast(':')).build()
                suspend fun fetch() = http.newCall(Request.Builder().url(url).identify().build())
                    .awaitText(maxBytes = 2 * 1024 * 1024)
                val payload = try { fetch() } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    val retryMs = (error as? HttpFailure)?.retryAfter?.toLongOrNull()?.times(1000)
                    if (error is HttpFailure && error.status !in setOf(502, 503, 504)) return@withTimeoutOrNull null
                    if (retryMs != null && retryMs !in 0L..1500L) return@withTimeoutOrNull null
                    delay(retryMs ?: 250L)
                    fetch()
                }
                withContext(Dispatchers.Default) {
                    val response = JSONObject(payload)
                    if (!response.optBoolean("success")) return@withContext null
                    val data = response.optJSONObject("data") ?: return@withContext null
                    if (data.optString("format") != "ttml" || data.optString("syncType") != "richsync" ||
                        data.optString("matchedBy") == "linked_video") return@withContext null
                    val video = data.optString("videoId")
                    val submitter = data.optJSONObject("submitter") ?: return@withContext null
                    val key = submitter.optString("keyId")
                    val displayName = submitter.optString("displayName").trim()
                    if (!Regex("[A-Za-z0-9_-]{11}").matches(video) ||
                        !Regex("[A-Za-z0-9_-]{1,128}").matches(key) ||
                        displayName.length !in 1..160) return@withContext null
                    val lines = TtmlParser.parse(data.getString("lyrics"))
                    val vocals = lines.filter { it.text.isNotBlank() }
                    if (vocals.isEmpty() || vocals.none { it.hasWordTiming } ||
                        (track.durationMs > 0 && vocals.any { (it.endMs ?: 0) > track.durationMs + 2000 })) {
                        return@withContext null
                    }
                    LyricsDocument(name, vocals.joinToString("\n") { it.text }, lines,
                        credit = LyricsCredit(name, "https://unison.betterlyrics.org/song/$video",
                            displayName, "https://unison.betterlyrics.org/curator/$key"))
                }
            }
        } catch (error: CancellationException) { throw error }
        catch (_: Exception) { null }
    }
}
