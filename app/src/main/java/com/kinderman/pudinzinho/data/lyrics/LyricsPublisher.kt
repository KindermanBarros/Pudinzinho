package com.kinderman.pudinzinho.data.lyrics

import com.kinderman.pudinzinho.core.LyricsContribution
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.core.LyricsfileParser
import com.kinderman.pudinzinho.data.network.awaitText
import com.kinderman.pudinzinho.data.network.identify
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.json.JSONArray
import java.math.BigInteger
import java.security.MessageDigest

/** Each publication obtains a fresh single-use LRCLIB challenge. */
class LyricsPublisher(
    private val http: OkHttpClient,
    private val baseUrl: String = "https://lrclib.net/api/",
) {
    suspend fun publish(track: MusicTrack, contribution: LyricsContribution) {
        require(contribution.problem(track.durationMs) == null)
        require(track.title.isNotBlank() && track.artist.isNotBlank())
        publish(metadata(track).put("plainLyrics", contribution.plainLyrics)
            .put("syncedLyrics", contribution.synced.trim()))
    }

    suspend fun publish(track: MusicTrack, document: LyricsDocument) {
        publish(metadata(track).put("lyricsfile", lyricsfile(track, document)))
    }

    companion object {
        internal fun lyricsfile(track: MusicTrack, document: LyricsDocument): String {
            require(!document.instrumental && document.lines.any { it.text.isNotBlank() })
            require(track.durationMs in 1000L..3_600_000L)
            val lines = JSONArray()
            for (line in document.lines) {
                val lineEnd = line.endMs
                require(line.startMs >= 0 && (lineEnd == null || lineEnd >= line.startMs))
                require(line.text.isBlank() || (lineEnd ?: line.startMs) <= track.durationMs + 2000)
                val item = JSONObject().put("text", line.text).put("start_ms", line.startMs)
                line.endMs?.let { item.put("end_ms", it) }
                if (line.spans.isNotEmpty()) {
                    require(line.spans.first().charStart == 0 && line.spans.last().charEnd == line.text.length)
                    require(line.spans.zipWithNext().all { (a, b) -> a.charEnd == b.charStart })
                    val words = JSONArray()
                    for (span in line.spans) {
                        val wordEnd = span.endMs
                        require(span.charStart in 0..line.text.length && span.charEnd in span.charStart..line.text.length)
                        require(span.startMs >= line.startMs && (lineEnd == null || span.startMs <= lineEnd))
                        require(wordEnd == null || (wordEnd >= span.startMs &&
                            (lineEnd == null || wordEnd <= lineEnd)))
                        val word = JSONObject().put("text", line.text.substring(span.charStart, span.charEnd))
                            .put("start_ms", span.startMs)
                        span.endMs?.let { word.put("end_ms", it) }
                        words.put(word)
                    }
                    item.put("words", words)
                }
                lines.put(item)
            }
            val provenance = JSONObject().put("name", document.source)
            document.credit?.let {
                provenance.put("url", it.providerUrl).put("contributor", it.contributorName)
                    .put("contributor_url", it.contributorUrl)
            }
            val file = JSONObject().put("version", "1.0")
                .put("metadata", JSONObject().put("title", track.title).put("artist", track.artist)
                    .put("album", track.album).put("duration_ms", track.durationMs).put("source", provenance))
                .put("plain", document.plainText).put("lines", lines).toString().replace("\\/", "/")
            LyricsfileParser.parse(file, "LRCLIB")
            return file
        }
    }

    private fun metadata(track: MusicTrack): JSONObject {
        require(track.title.isNotBlank() && track.artist.isNotBlank())
        return JSONObject().put("trackName", track.title).put("artistName", track.artist)
            .put("albumName", track.album).put("duration", track.durationMs / 1000.0)
    }

    private suspend fun publish(body: JSONObject) {
        withTimeout(240_000) {
            val challenge = JSONObject(http.newCall(Request.Builder()
                .url("${baseUrl}request-challenge").identify()
                .post("".toRequestBody(null)).build()).awaitText())
            val prefix = challenge.getString("prefix")
            val targetHex = challenge.getString("target")
            require(prefix.length in 1..256 && targetHex.matches(Regex("[a-fA-F0-9]{64}")))
            val token = withContext(Dispatchers.Default) {
                val target = BigInteger(targetHex, 16)
                val digest = MessageDigest.getInstance("SHA-256")
                var nonce = 0L
                while (true) {
                    if (nonce % 1024L == 0L) ensureActive()
                    val hash = digest.digest("$prefix$nonce".toByteArray(Charsets.UTF_8))
                    if (BigInteger(1, hash) <= target) break
                    nonce++
                }
                "$prefix:$nonce"
            }
            http.newCall(Request.Builder().url("${baseUrl}publish").identify()
                .header("X-Publish-Token", token)
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()).awaitText()
        }
    }
}
