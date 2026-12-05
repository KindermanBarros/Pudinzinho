package com.kinderman.pudinzinho.data.lyrics

import com.kinderman.pudinzinho.core.LrcParser
import com.kinderman.pudinzinho.core.LyricLine
import com.kinderman.pudinzinho.core.LyricWordSpan
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.data.network.awaitText
import com.kinderman.pudinzinho.data.network.identify
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** Unofficial NetEase Cloud Music provider supporting word-synced YRC and line-synced LRC. */
class NetEaseProvider(http: OkHttpClient) : LyricsProvider {
    override val name = "NetEase"
    private val http = http.newBuilder().callTimeout(4, TimeUnit.SECONDS)
        .connectTimeout(3, TimeUnit.SECONDS).build()

    override suspend fun find(track: MusicTrack): LyricsDocument? = try {
        withTimeoutOrNull(5_000) {
            val searchUrl = "https://music.163.com/api/search/get".toHttpUrl().newBuilder()
                .addQueryParameter("s", "${track.title} ${track.artist}")
                .addQueryParameter("type", "1")
                .addQueryParameter("limit", "5")
                .build()
            val searchJson = JSONObject(
                http.newCall(Request.Builder().url(searchUrl).identify().build()).awaitText(maxBytes = 512 * 1024)
            )
            val songs = searchJson.optJSONObject("result")?.optJSONArray("songs") ?: return@withTimeoutOrNull null
            val candidates = (0 until songs.length()).map { songs.getJSONObject(it) }
            val best = candidates.firstOrNull { song ->
                val dur = song.optLong("duration", -1L)
                track.durationMs <= 0L || dur <= 0L || abs(dur - track.durationMs) <= 5_000L
            } ?: candidates.firstOrNull() ?: return@withTimeoutOrNull null
            val songId = best.optLong("id", -1L).takeIf { it > 0L } ?: return@withTimeoutOrNull null

            val lyricUrl = "https://music.163.com/api/song/lyric".toHttpUrl().newBuilder()
                .addQueryParameter("id", songId.toString())
                .addQueryParameter("lv", "1")
                .addQueryParameter("yv", "1")
                .build()
            val lyricJson = JSONObject(
                http.newCall(Request.Builder().url(lyricUrl).identify().build()).awaitText(maxBytes = 1024 * 1024)
            )
            withContext(Dispatchers.Default) {
                val yrc = lyricJson.optJSONObject("yrc")?.optString("lyric").orEmpty()
                val yrcLines = parseYrc(yrc)
                if (yrcLines.any { it.hasWordTiming }) {
                    return@withContext LyricsDocument(
                        name,
                        yrcLines.joinToString("\n") { it.text },
                        yrcLines,
                    )
                }
                val lrc = lyricJson.optJSONObject("lrc")?.optString("lyric").orEmpty()
                val lrcLines = LrcParser.parse(lrc)
                if (lrcLines.isNotEmpty()) {
                    LyricsDocument(name, lrcLines.joinToString("\n") { it.text }, lrcLines)
                } else null
            }
        }
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }

    companion object {
        private val linePattern = Regex("^\\[(\\d+),(\\d+)](.*)$")
        private val wordPattern = Regex("\\((\\d+),(\\d+),\\d+\\)([^\\(]*)")

        internal fun parseYrc(yrc: String): List<LyricLine> {
            if (yrc.isBlank()) return emptyList()
            return yrc.lineSequence().mapNotNull { raw ->
                val match = linePattern.matchEntire(raw.trim()) ?: return@mapNotNull null
                val startMs = match.groupValues[1].toLongOrNull() ?: return@mapNotNull null
                val durMs = match.groupValues[2].toLongOrNull() ?: 0L
                val endMs = startMs + durMs.coerceAtLeast(0L)
                val body = match.groupValues[3]
                val text = StringBuilder()
                val spans = mutableListOf<LyricWordSpan>()
                for (word in wordPattern.findAll(body)) {
                    val wStart = word.groupValues[1].toLongOrNull() ?: continue
                    val wDur = word.groupValues[2].toLongOrNull() ?: 0L
                    val segment = word.groupValues[3]
                    if (segment.isEmpty()) continue
                    val first = text.length
                    text.append(segment)
                    spans += LyricWordSpan(
                        startMs = wStart.coerceIn(startMs, endMs),
                        charStart = first,
                        charEnd = text.length,
                        endMs = (wStart + wDur.coerceAtLeast(0L)).coerceIn(wStart.coerceIn(startMs, endMs), endMs),
                    )
                }
                val lineText = text.toString()
                if (lineText.isBlank()) null else LyricLine(startMs, lineText, spans, endMs)
            }.sortedBy { it.startMs }.toList()
        }
    }
}
