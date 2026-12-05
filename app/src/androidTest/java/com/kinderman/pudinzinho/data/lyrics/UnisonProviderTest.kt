package com.kinderman.pudinzinho.data.lyrics

import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class UnisonProviderTest {
    private val requests = mutableListOf<Request>()
    private val replies = ArrayDeque<Pair<Int, String>>()
    private var retryAfter: String? = null
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        requests += chain.request()
        val (status, body) = replies.removeFirst()
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("fixture")
            .code(status).apply { if (status == 503) retryAfter?.let { header("Retry-After", it) } }
            .body(body.toResponseBody()).build()
    }.build()
    private val track = MusicTrack("spotify:track:${"a".repeat(22)}", "Song", "Artist", "Album", 60_000)
    private val xml = """<tt xmlns="http://www.w3.org/ns/ttml"><body><div><p begin="0:10.000" end="0:12.000"><span begin="0:10.000" end="0:11.000">Our </span><span begin="0:11.500" end="0:12.000">song</span></p></div></body></tt>"""
    private fun payload(format: String = "ttml", lyrics: String = xml) = JSONObject()
        .put("success", true).put("data", JSONObject().put("format", format)
            .put("syncType", "richsync").put("matchedBy", "isrc").put("videoId", "abcDEF123_-")
            .put("submitter", JSONObject().put("displayName", "Curator").put("keyId", "key-123"))
            .put("lyrics", lyrics)).toString()

    @Test fun queriesSpotifyIdWithoutCredentialsAndPreservesRealEndsAndCredits() = runBlocking {
        replies += 200 to payload()
        val doc = requireNotNull(UnisonProvider(http).find(track))
        assertEquals("Unison", doc.source)
        assertEquals(11_000L, doc.lines.first().spans.first().endMs)
        assertEquals("Our song", doc.lines.first().text)
        assertEquals("Curator", doc.credit?.contributorName)
        assertEquals("https://unison.betterlyrics.org/song/abcDEF123_-", doc.credit?.providerUrl)
        assertEquals("https://unison.betterlyrics.org/curator/key-123", doc.credit?.contributorUrl)
        assertEquals("a".repeat(22), requests.single().url.queryParameter("spotify"))
        assertNull(requests.single().header("Authorization"))
        assertNull(requests.single().header("Cookie"))
    }

    @Test fun missesUnsupportedFormatsAndMalformedTimingFallBackToLrclib() = runBlocking {
        for ((status, body) in listOf(404 to "", 503 to "", 429 to "",
            200 to payload("lrc"), 200 to payload(lyrics = "<broken>"),
            200 to payload(lyrics = xml.replace("0:11.000", "0:09.000")))) {
            replies += status to body
            if (status == 503) replies += status to body
            val unison = UnisonProvider(http)
            var fallbackCalls = 0
            val fallback = object : LyricsProvider {
                override val name = "LRCLIB"
                override suspend fun find(track: MusicTrack): LyricsDocument {
                    fallbackCalls++
                    return LyricsDocument(name, "Line fallback")
                }
            }
            val result = LyricsRepository(listOf(unison, fallback)).find(track)
            assertEquals("LRCLIB", result?.source)
            assertEquals(1, fallbackCalls)
        }
    }

    @Test fun richResultStopsFallbackAndUsesExistingRepositoryCache() = runBlocking {
        replies += 200 to payload()
        val fallback = object : LyricsProvider {
            override val name = "LRCLIB"
            override suspend fun find(track: MusicTrack): LyricsDocument? = error("Unexpected fallback")
        }
        val repository = LyricsRepository(listOf(UnisonProvider(http), fallback))
        assertEquals("Unison", repository.find(track)?.source)
        assertEquals("Unison", repository.find(track)?.source)
        assertEquals(1, requests.size)
    }

    @Test fun invalidTrackIdDoesNotMakeARequestAndCancellationIsPreserved() = runBlocking {
        assertNull(UnisonProvider(http).find(track.copy(uri = "spotify:track:not-an-id")))
        assertTrue(requests.isEmpty())
        val provider = object : LyricsProvider {
            override val name = "cancel"
            override suspend fun find(track: MusicTrack): LyricsDocument? = throw CancellationException()
        }
        try { LyricsRepository(listOf(provider)).find(track); fail() }
        catch (_: CancellationException) { }
    }

    @Test fun pendingLookupRetriesOnceWithinTheBudgetWhenRetryAfterIsShort() = runBlocking {
        retryAfter = "0"
        replies += 503 to ""
        replies += 200 to payload()
        assertEquals("Unison", UnisonProvider(http).find(track)?.source)
        assertEquals(2, requests.size)
    }

    @Test fun lrclibUsesWordSyncedLyricsfileAndFallsBackIfYamlIsInvalid() = runBlocking {
        val yaml = """
            version: '1.0'
            metadata: {title: Song, artist: Artist}
            lines:
              - text: 'Our song'
                start_ms: 10000
                end_ms: 14000
                words:
                  - {text: 'Our ', start_ms: 10000, end_ms: 11000}
                  - {text: 'song', start_ms: 13000, end_ms: 14000}
        """.trimIndent()
        fun response(file: String) = JSONObject().put("hasWordSync", true).put("lyricsfile", file)
            .put("plainLyrics", "Legacy").put("syncedLyrics", "[00:10.00]Legacy").toString()
        replies += 200 to response(yaml)
        val rich = requireNotNull(LrclibProvider(http).find(track))
        assertEquals("Our song", rich.lines.first().text)
        assertEquals(11_000L, rich.lines.first().spans.first().endMs)
        replies += 200 to response("version: broken")
        val fallback = requireNotNull(LrclibProvider(http).find(track))
        assertEquals("Legacy", fallback.lines.first().text)
        assertFalse(fallback.lines.first().hasWordTiming)
    }
}
