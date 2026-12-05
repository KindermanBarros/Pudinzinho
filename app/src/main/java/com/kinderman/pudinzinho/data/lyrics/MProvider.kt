package com.kinderman.pudinzinho.data.lyrics

import com.kinderman.pudinzinho.BuildConfig
import com.kinderman.pudinzinho.core.LyricLine
import com.kinderman.pudinzinho.core.LyricWordSpan
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.data.auth.SecureStore
import com.kinderman.pudinzinho.data.network.HttpFailure
import com.kinderman.pudinzinho.data.network.awaitText
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.data.spotify.SPOTIFY_TRACK_URI_REGEX
import java.io.IOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/** Reuses private encrypted sessions for at most 24 hours, with bounded recovery and server cooldowns. */
class MProvider(
    http: OkHttpClient,
    private val store: SecureStore? = null,
    private val nowMs: () -> Long = System::currentTimeMillis,
) : LyricsProvider {
    override val name = "M-Provider"
    private val http = http.newBuilder().callTimeout(4, TimeUnit.SECONDS)
        .connectTimeout(3, TimeUnit.SECONDS).build()

    @Volatile private var cachedToken: String? = null
    @Volatile private var tokenExpiresAt: Long = 0L
    @Volatile private var retryAt: Long = 0L
    private val tokenMutex = Mutex()
    private var loaded = false

    override suspend fun find(track: MusicTrack): LyricsDocument? = withContext(Dispatchers.IO) {
        try {
            withTimeoutOrNull(6_000) {
                repeat(2) { attempt ->
                    val token = getToken() ?: return@withTimeoutOrNull null
                    try {
                        return@withTimeoutOrNull findWithToken(track, token)
                    } catch (error: HttpFailure) {
                        if (error.status != 401) throw error
                        tokenMutex.withLock {
                            if (cachedToken == token) {
                                cachedToken = null
                                tokenExpiresAt = 0L
                                saveSession()
                            }
                        }
                        if (attempt == 1) throw error
                    }
                }
                null
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (error !is HttpFailure || error.status != 404) {
                tokenMutex.withLock { backOff(error) }
            }
            null
        }
    }

    private suspend fun findWithToken(track: MusicTrack, token: String): LyricsDocument? {
        val builder = "$BASE/macro.subtitles.get".toHttpUrl().newBuilder()
            .addQueryParameter("format", "json")
            .addQueryParameter("namespace", "lyrics_richsynched")
            .addQueryParameter("optional_calls", "track.richsync")
            .addQueryParameter("subtitle_format", "lrc")
            .addQueryParameter("q_artist", track.artist)
            .addQueryParameter("q_track", track.title)
            .addQueryParameter("usertoken", token)
            .addQueryParameter("app_id", APP_ID)
            .addQueryParameter("t", nowMs().toString())
        if (track.durationMs > 0L) {
            builder.addQueryParameter("q_duration", (track.durationMs / 1000.0).roundToInt().toString())
        }
        if (track.album.isNotBlank()) builder.addQueryParameter("q_album", track.album)
        if (SPOTIFY_TRACK_URI_REGEX.matches(track.uri)) {
            builder.addQueryParameter("track_spotify_id", track.uri.substringAfterLast(':'))
        }
        val json = getJson(builder.build()) ?: return null
        val calls = json.optJSONObject("message")?.optJSONObject("body")?.optJSONObject("macro_calls")
            ?: return null

        val richBody = calls.optJSONObject("track.richsync.get")
            ?.optJSONObject("message")?.optJSONObject("body")
            ?.optJSONObject("richsync")?.optString("richsync_body").orEmpty()
        val richLines = withContext(Dispatchers.Default) { parseRichsync(richBody) }
        if (richLines.any { it.hasWordTiming }) {
            return LyricsDocument(
                name,
                richLines.joinToString("\n") { it.text },
                richLines,
            )
        }

        return null
    }

    private suspend fun getToken(): String? = tokenMutex.withLock {
        val now = nowMs()
        if (!loaded) {
            val session = store?.read("state")?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (session?.optString("appId") == APP_ID) {
                cachedToken = session.optString("token").takeIf { validToken(it) }
                tokenExpiresAt = session.optLong("expiresAt")
                retryAt = session.optLong("retryAt")
            }
            loaded = true
        }
        if (now < retryAt) return null
        cachedToken?.takeIf { now < tokenExpiresAt }?.let { return it }
        val url = "$BASE/token.get".toHttpUrl().newBuilder()
            .addQueryParameter("user_language", "en")
            .addQueryParameter("app_id", APP_ID)
            .addQueryParameter("t", now.toString())
            .build()
        val json = try {
            getJson(url) ?: return null
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            backOff(error)
            return null
        }
        val token = json.optJSONObject("message")?.optJSONObject("body")?.optString("user_token")
            ?.takeIf { validToken(it) }
        if (token == null) {
            retryAt = now + 60_000
            saveSession()
            return null
        }
        cachedToken = token
        tokenExpiresAt = now + 86_400_000L
        retryAt = 0L
        saveSession()
        token
    }

    private fun validToken(value: String) = value.isNotBlank() && !value.startsWith("UpgradeOnly") &&
        !value.all { it == '0' }

    private fun saveSession() {
        store?.write("state", JSONObject().put("appId", APP_ID).put("token", cachedToken.orEmpty())
            .put("expiresAt", tokenExpiresAt).put("retryAt", retryAt).toString())
    }

    private fun backOff(error: Exception) {
        val now = nowMs()
        val failure = error as? HttpFailure
        val defaultMs = if (failure?.status in listOf(401, 403, 429)) 60_000L else 10_000L
        val seconds = failure?.retryAfter?.toLongOrNull()?.coerceIn(0, (Long.MAX_VALUE - now) / 1000)
        val serverAt = seconds?.let { now + it * 1000 } ?: failure?.retryAfter?.let {
            runCatching { ZonedDateTime.parse(it, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }.getOrNull()
        } ?: 0L
        retryAt = maxOf(retryAt, now + defaultMs, serverAt)
        saveSession()
    }

    private suspend fun getJson(url: okhttp3.HttpUrl): JSONObject? {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("x-mxm-app-version", BuildConfig.M_PROVIDER_APP_VERSION)
            .header("X-User-Agent", BuildConfig.M_PROVIDER_USER_AGENT)
            .build()
        val text = try {
            http.newCall(request).awaitText(maxBytes = 1024 * 1024)
        } catch (error: IOException) {
            if (error is HttpFailure && error.status !in 500..599) throw error
            delay(150)
            http.newCall(request).awaitText(maxBytes = 1024 * 1024)
        }
        val json = JSONObject(text)
        val status = json.optJSONObject("message")?.optJSONObject("header")?.optInt("status_code", 0) ?: 0
        if (status == 401 || status == 429 || status == 403) throw HttpFailure(status)
        val calls = json.optJSONObject("message")?.optJSONObject("body")?.optJSONObject("macro_calls")
        listOf("matcher.track.get", "track.richsync.get").forEach { key ->
            val nested = calls?.optJSONObject(key)?.optJSONObject("message")?.optJSONObject("header")
                ?.optInt("status_code", 0)
            if (nested == 401 || nested == 429) throw HttpFailure(nested)
        }
        return if (status == 200) json else null
    }

    companion object {
        private const val BASE = "https://apic-appmobile.\u006d\u0075\u0073\u0069\u0078\u006d\u0061\u0074\u0063\u0068.com/ws/1.1"
        private val APP_ID = BuildConfig.M_PROVIDER_APP_ID

        internal fun parseRichsync(body: String): List<LyricLine> {
            if (body.isBlank()) return emptyList()
            val array = runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()
            return (0 until array.length()).mapNotNull { i ->
                val item = array.optJSONObject(i) ?: return@mapNotNull null
                val startMs = (item.optDouble("ts", -1.0) * 1000.0).roundToLong()
                if (startMs < 0L) return@mapNotNull null
                val endMs = (item.optDouble("te", -1.0) * 1000.0).roundToLong().takeIf { it >= startMs }
                val words = item.optJSONArray("l") ?: return@mapNotNull null
                val text = StringBuilder()
                val spans = mutableListOf<LyricWordSpan>()
                for (w in 0 until words.length()) {
                    val wordObj = words.optJSONObject(w) ?: continue
                    val segment = wordObj.optString("c", "")
                    if (segment.isEmpty()) continue
                    val offsetMs = (wordObj.optDouble("o", 0.0) * 1000.0).roundToLong().coerceAtLeast(0L)
                    val wStart = (startMs + offsetMs).let { if (endMs != null) it.coerceIn(startMs, endMs) else it }
                    val first = text.length
                    text.append(segment)
                    spans += LyricWordSpan(wStart, first, text.length, null)
                }
                val lineText = text.toString().ifBlank { item.optString("x", "") }
                if (lineText.isBlank()) null else LyricLine(startMs, lineText, spans.sortedBy { it.startMs }, endMs)
            }.sortedBy { it.startMs }
        }
    }
}
