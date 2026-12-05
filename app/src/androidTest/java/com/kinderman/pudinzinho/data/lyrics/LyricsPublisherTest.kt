package com.kinderman.pudinzinho.data.lyrics

import com.kinderman.pudinzinho.core.LyricsContribution
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.core.LyricLine
import com.kinderman.pudinzinho.core.LyricWordSpan
import com.kinderman.pudinzinho.core.LyricsfileParser
import com.kinderman.pudinzinho.data.network.HttpFailure
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class LyricsPublisherTest {
    private val requests = mutableListOf<Request>()
    private var publishStatus = 201
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        requests += request
        val challenge = request.url.encodedPath.endsWith("request-challenge")
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("fixture")
            .code(if (challenge) 200 else publishStatus)
            .body((if (challenge) """{"prefix":"test","target":"${"F".repeat(64)}"}"""
                else "").toResponseBody()).build()
    }.build()
    private val publisher = LyricsPublisher(http)
    private val track = MusicTrack("spotify:track:test", "Song", "Artist", "Album", 10_000)

    @Test fun publishesReviewedMetadataAndFreshProofAndPreservesGaps() = runBlocking {
        publisher.publish(track, LyricsContribution("", "[00:01.00]One\n[00:02.00]"))
        assertEquals("test:0", requests.last().header("X-Publish-Token"))
        val body = okio.Buffer().also { requests.last().body!!.writeTo(it) }.readUtf8()
        val json = JSONObject(body)
        assertEquals("Song", json.getString("trackName"))
        assertEquals("One\n", json.getString("plainLyrics"))
        assertEquals(10.0, json.getDouble("duration"), 0.0)
        publisher.publish(track, LyricsContribution("Words"))
        assertEquals(2, requests.count { it.url.encodedPath.endsWith("request-challenge") })
    }

    @Test fun rejectsInvalidInputWithoutNetworkAndSurfacesPublishFailure() = runBlocking {
        try { publisher.publish(track, LyricsContribution()); fail() }
        catch (_: IllegalArgumentException) { }
        assertTrue(requests.isEmpty())
        publishStatus = 429
        try { publisher.publish(track, LyricsContribution("Words")); fail() }
        catch (error: HttpFailure) { assertEquals(429, error.status) }
    }

    @Test fun publishesActualWordBoundariesAsLyricsfileWithFreshChallenge() = runBlocking {
        val document = LyricsDocument("Other", "Our song", listOf(LyricLine(1000, "Our song",
            listOf(LyricWordSpan(1000, 0, 4, 1500), LyricWordSpan(2000, 4, 8, 2500)), 3000)))
        publisher.publish(track, document)
        assertEquals(listOf("/api/request-challenge", "/api/publish"), requests.map { it.url.encodedPath })
        assertEquals("POST", requests.last().method)
        val body = okio.Buffer().also { requests.last().body!!.writeTo(it) }.readUtf8()
        val parsed = LyricsfileParser.parse(JSONObject(body).getString("lyricsfile"), "LRCLIB")
        assertEquals(document.lines.first(), parsed.lines.first())
        assertEquals("test:0", requests.last().header("X-Publish-Token"))
    }
}
