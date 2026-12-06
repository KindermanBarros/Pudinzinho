package com.kinderman.pudinzinho.data.lyrics

import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.BuildConfig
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
import org.junit.Test

class MProviderTest {
    private val requests = mutableListOf<Request>()
    private val track = MusicTrack("spotify:track:${"a".repeat(22)}", "Song", "Artist", "Album", 60_000)

    private fun provider(rich: String): MProvider {
        fun message(body: JSONObject) = JSONObject().put("message", JSONObject()
            .put("header", JSONObject().put("status_code", 200)).put("body", body))
        val calls = JSONObject()
            .put("track.richsync.get", message(JSONObject().put("richsync",
                JSONObject().put("richsync_body", rich))))
            .put("track.subtitles.get", message(JSONObject().put("subtitle_list",
                org.json.JSONArray().put(JSONObject().put("subtitle",
                    JSONObject().put("subtitle_body", "[00:10.00]Our song"))))))
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            requests += chain.request()
            val body = if (chain.request().url.encodedPath.endsWith("token.get")) {
                message(JSONObject().put("user_token", "fixture-token"))
            } else message(JSONObject().put("macro_calls", calls))
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("fixture").body(body.toString().toResponseBody()).build()
        }.build()
        return MProvider(http)
    }

    @Test fun lineOnlyOrMalformedRichsyncContinuesToNextProvider() = runBlocking {
        for (rich in listOf("", "broken", "[]")) {
            val fallback = object : LyricsProvider {
                override val name = "NetEase"
                override suspend fun find(track: MusicTrack) = LyricsDocument(name, "Fallback")
            }
            val result = LyricsRepository(listOf(provider(rich), fallback)).find(track)
            assertEquals("NetEase", result?.source)
        }
    }

    @Test fun wordSyncedResultStopsFallback() = runBlocking {
        val rich = """[{"ts":10,"te":12,"l":[{"c":"Our ","o":0},{"c":"song","o":1}]}]"""
        val fallback = object : LyricsProvider {
            override val name = "NetEase"
            override suspend fun find(track: MusicTrack): LyricsDocument? = error("Unexpected fallback")
        }
        val result = requireNotNull(LyricsRepository(listOf(provider(rich), fallback)).find(track))
        assertEquals("M-Provider", result.source)
        assertTrue(result.lines.first().hasWordTiming)
        assertEquals("Our song", result.lines.first().text)
        assertEquals(2, requests.size)
        requests.forEach {
            assertEquals("https", it.url.scheme)
            assertEquals("apic-appmobile.\u006d\u0075\u0073\u0069\u0078\u006d\u0061\u0074\u0063\u0068.com", it.url.host)
            assertEquals(BuildConfig.M_PROVIDER_APP_ID, it.url.queryParameter("app_id"))
            assertEquals(BuildConfig.M_PROVIDER_APP_VERSION, it.header("x-mxm-app-version"))
            assertEquals(BuildConfig.M_PROVIDER_USER_AGENT, it.header("X-User-Agent"))
        }
        val query = requests.last().url
        assertEquals("a".repeat(22), query.queryParameter("track_spotify_id"))
        assertEquals("lyrics_richsynched", query.queryParameter("namespace"))
        assertEquals("60", query.queryParameter("q_duration"))
        assertEquals("Album", query.queryParameter("q_album"))
    }
}
