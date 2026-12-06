package com.kinderman.pudinzinho.data.lyrics

import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.core.LyricLine
import com.kinderman.pudinzinho.core.LyricWordSpan
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class LyricsAutoPublisherTest {
    private val prefs = InstrumentationRegistry.getInstrumentation().targetContext
        .getSharedPreferences("lyrics_auto_publisher_test", 0)
    private var publications = 0
    private var challenges = 0
    private var status = 201
    private var now = 1_000L
    private val reserved = mutableSetOf<String>()
    private val gate = object : LyricsPublicationGate {
        override suspend fun reserve(track: MusicTrack, fingerprint: String): String? =
            track.uri.takeIf { reserved.add(it) }
        override suspend fun finish(key: String, submitted: Boolean, retryAfterSeconds: Long?) = Unit
    }
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val path = chain.request().url.encodedPath
        val (code, body) = when {
            path.endsWith("request-challenge") -> {
                challenges++
                200 to """{"prefix":"fixture","target":"${"F".repeat(64)}"}"""
            }
            path.endsWith("publish") -> { publications++; status to "" }
            path.endsWith("search") -> 200 to "[]"
            else -> 404 to ""
        }
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("fixture")
            .code(code).body(body.toResponseBody()).build()
    }.build()
    private val track = MusicTrack("spotify:track:${"a".repeat(22)}", "Song", "Artist", "Album", 60_000)
    private val timed = LyricsDocument("Other", "Our song", listOf(LyricLine(1000, "Our song",
        listOf(LyricWordSpan(1000, 0, 4), LyricWordSpan(2000, 4, 8)), 3000)))
    private fun publisher() = LyricsAutoPublisher(LyricsPublisher(http), LrclibProvider(http), prefs, gate) { now }

    @Before fun reset() { prefs.edit().clear().commit() }
    @After fun clear() { prefs.edit().clear().commit() }

    @Test fun publishesTimedExternalLyricsOnceAcrossRecreationAndSkipsIneligibleData() = runBlocking {
        publisher().publishIfNeeded(track, timed.copy(source = "LRCLIB"))
        publisher().publishIfNeeded(track, timed.copy(lines = emptyList()))
        assertEquals(0, publications)
        publisher().publishIfNeeded(track, timed)
        publisher().publishIfNeeded(track, timed)
        assertEquals(1, publications)
        assertEquals(1, challenges)
    }

    @Test fun failedAttemptIsThrottledAndCloudReservationPreventsResubmission() = runBlocking {
        status = 429
        publisher().publishIfNeeded(track, timed)
        publisher().publishIfNeeded(track, timed)
        assertEquals(1, publications)
        now += 300_001
        status = 201
        publisher().publishIfNeeded(track, timed)
        assertEquals(1, publications)
        assertEquals(1, challenges)
    }
}
