package com.kinderman.pudinzinho.data.lyrics

import com.kinderman.pudinzinho.core.LyricsContribution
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
import java.math.BigInteger
import java.security.MessageDigest

/** Publishes only after review; each retry obtains a fresh single-use LRCLIB challenge. */
class LyricsPublisher(
    private val http: OkHttpClient,
    private val baseUrl: String = "https://lrclib.net/api/",
) {
    suspend fun publish(track: MusicTrack, contribution: LyricsContribution) {
        require(contribution.problem(track.durationMs) == null)
        require(track.title.isNotBlank() && track.artist.isNotBlank())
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
            val body = JSONObject().put("trackName", track.title)
                .put("artistName", track.artist).put("albumName", track.album)
                .put("duration", track.durationMs / 1000.0)
                .put("plainLyrics", contribution.plainLyrics)
                .put("syncedLyrics", contribution.synced.trim())
            http.newCall(Request.Builder().url("${baseUrl}publish").identify()
                .header("X-Publish-Token", token)
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()).awaitText()
        }
    }
}
