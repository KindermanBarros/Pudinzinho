package com.kinderman.pudinzinho.data.spotify

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.core.PlaybackAnchor
import com.kinderman.pudinzinho.data.auth.GoogleAuth
import com.kinderman.pudinzinho.data.auth.SecureStore
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class SdkListeningStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = context.getSharedPreferences("sdk-observation-test", Context.MODE_PRIVATE)
    private val secure = SecureStore(context, "sdk-observation-auth-test")
    private var now = System.currentTimeMillis()
    private var elapsed = 1000L
    private var calls = 0
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        calls++
        assertEquals("firestore.googleapis.com", chain.request().url.host)
        assertEquals("Bearer firebase-fixture", chain.request().header("Authorization"))
        val path = chain.request().url.encodedPath
        val body = if (path.endsWith(":runQuery")) "[]" else "{}"
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("fixture")
            .code(if (chain.request().method == "GET") 404 else 200).body(body.toResponseBody()).build()
    }.build()
    private val track = MusicTrack("spotify:track:${"a".repeat(22)}", "Song", "Artist", "Album", 60_000)
    private fun store(): SdkListeningStore {
        val auth = GoogleAuth(secure, http, "key", "client")
        val history = ListeningHistoryStore(prefs)
        val cloud = RecapCloudStore(auth, http, history, prefs, "fixture", "observedRecaps")
        return SdkListeningStore(auth, history, cloud, prefs, { now }, { elapsed })
    }
    private fun snapshot(position: Long, paused: Boolean = false) = PlaybackState(connected = true,
        track = track, paused = paused, anchor = PlaybackAnchor(position, elapsed, if (paused) 0f else 1f, 60_000),
        sdkObservedAtMs = elapsed)
    private fun advance() { now += 5000; elapsed += 5000 }

    @Before fun clear() { prefs.edit().clear().commit(); secure.clear() }
    @After fun cleanup() = clear()

    @Test fun anonymousHistoryPersistsAndIgnoresWebSnapshotsDuplicateCallbacksAndPausedTime() = runBlocking {
        val local = store()
        local.observe(snapshot(0).copy(sdkObservedAtMs = null))
        assertTrue(local.state.value.history.isEmpty())
        local.observe(snapshot(0))
        advance()
        local.observe(snapshot(5000))
        local.observe(snapshot(5000))
        advance()
        local.observe(snapshot(10_000, true))
        advance()
        local.observe(snapshot(10_000, true))
        local.sync()
        assertEquals(0, calls)
        val restored = store()
        restored.refresh()
        assertEquals(1, restored.state.value.history.size)
        assertEquals(10_000L, restored.state.value.history.single().listenedMs)
        assertTrue(restored.state.value.recaps.isEmpty())
    }

    @Test fun googleOnlySyncIsBoundedAcrossRecreationAndDoesNotUploadAnonymousHistory() = runBlocking {
        val anonymous = store()
        anonymous.observe(snapshot(0))
        advance()
        anonymous.observe(snapshot(5000, true))
        secure.write("session", JSONObject().put("uid", "fixture").put("email", "member-a@example.invalid")
            .put("idToken", "firebase-fixture").put("refreshToken", "refresh")
            .put("expiresAtMs", now + 3_600_000).toString())
        val signed = store()
        signed.refresh()
        assertTrue(signed.state.value.history.isEmpty())
        signed.observe(snapshot(5000))
        advance()
        signed.observe(snapshot(10_000, true))
        signed.sync()
        assertTrue(calls > 0)
        val firstCalls = calls
        signed.sync()
        store().sync()
        assertEquals(firstCalls, calls)
        assertEquals(1, ListeningHistoryStore(prefs).read("device", now).size)
    }
    @Test fun observationLeasesShareOneCollectorAndSurviveOneOwnerLeaving() = runBlocking {
        val local = store()
        val updates = MutableSharedFlow<PlaybackState>(replay = 1)
        val activity = Any()
        val service = Any()
        local.acquireObservation(activity, updates)
        local.acquireObservation(service, updates)
        try {
            withTimeout(5000) { updates.subscriptionCount.first { it == 1 } }
            updates.emit(snapshot(0))
            withTimeout(5000) { local.state.first { it.history.size == 1 } }
            local.releaseObservation(activity)
            assertEquals(1, updates.subscriptionCount.value)
            advance()
            updates.emit(snapshot(5000, paused = true))
            withTimeout(5000) { local.state.first { it.history.singleOrNull()?.listenedMs == 5000L } }
            advance()
            val next = track.copy(uri = "spotify:track:${"b".repeat(22)}", title = "Next song")
            updates.emit(snapshot(0).copy(track = next))
            withTimeout(5000) { local.state.first { it.history.lastOrNull()?.trackUri == next.uri } }
            assertEquals(0, calls)
        } finally {
            local.releaseObservation(activity)
            local.releaseObservation(service)
        }
        withTimeout(5000) { updates.subscriptionCount.first { it == 0 } }
        local.acquireObservation(activity, updates)
        try {
            withTimeout(5000) { updates.subscriptionCount.first { it == 1 } }
        } finally { local.releaseObservation(activity) }
        withTimeout(5000) { updates.subscriptionCount.first { it == 0 } }
        Unit
    }

}
