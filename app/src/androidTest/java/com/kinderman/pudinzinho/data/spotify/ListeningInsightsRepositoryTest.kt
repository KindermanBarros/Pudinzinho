package com.kinderman.pudinzinho.data.spotify

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.ListeningPlay
import com.kinderman.pudinzinho.core.ListeningSyncPolicy
import com.kinderman.pudinzinho.data.network.HttpFailure
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ListeningInsightsRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = context.getSharedPreferences("insights-repository-test", Context.MODE_PRIVATE)
    private val history = ListeningHistoryStore(prefs)
    private val own = Couple.kinderman.spotifyId
    private var now = 1_800_000_000_000L
    private var spotify: String? = own
    private var google: String? = own
    private var calls = 0
    private var cloudCalls = 0
    private var failure: Exception? = null
    private val play get() = ListeningPlay("spotify:track:${"a".repeat(22)}", "Song",
        listOf("Artist"), now - 1_000, 180_000, "Album")

    @Before fun setUp() { prefs.edit().clear().commit() }
    @After fun cleanUp() { prefs.edit().clear().commit() }

    private fun repository(observed: SdkListeningState = SdkListeningState()) = ListeningInsightsRepository(
        history, prefs, { observed }, { spotify }, { google },
        { after ->
            calls++
            assertTrue(after >= now - 7 * 86_400_000L)
            delay(30)
            failure?.let { throw it }
            listOf(play)
        },
        { account, _ -> assertEquals(own, account); cloudCalls++ },
        { now },
    )

    @Test fun concurrentAutomaticAndRepeatedManualRefreshesUseOneBatch() = runBlocking {
        val repository = repository()
        val first = async { repository.sync() }
        val second = async { repository.sync(manual = true) }
        first.await(); second.await()
        repository.sync(manual = true)
        assertEquals(1, calls)
        assertEquals(1, cloudCalls)
        assertEquals(1, repository.state.value.recaps.getValue(own).playCount)
        now += ListeningSyncPolicy.INTERVAL_MS
        repository.sync()
        assertEquals(2, calls)
    }

    @Test fun processRecreationReusesPersistedCooldownAndCachedResults() = runBlocking {
        repository().sync()
        val restored = repository()
        restored.refreshLocal()
        restored.sync()
        assertEquals(1, calls)
        assertEquals(1, restored.state.value.recaps.getValue(own).playCount)
    }

    @Test fun rateLimitKeepsCacheAndRetryAfterSurvivesRecreation() = runBlocking {
        history.merge(own, listOf(play), now)
        failure = HttpFailure(429, "3600")
        repository().sync()
        now += ListeningSyncPolicy.MANUAL_MIN_MS
        val restored = repository()
        restored.sync(manual = true)
        assertEquals(1, calls)
        assertEquals(1, restored.state.value.recaps.getValue(own).playCount)
        assertTrue(restored.state.value.rateLimited)
        failure = null
        now += 3_600_000
        restored.sync(manual = true)
        assertEquals(2, calls)
        assertFalse(restored.state.value.failed)
    }

    @Test fun anonymousObservationsAreNeverAssignedToTheSpotifyIdentity() = runBlocking {
        google = null
        val observed = SdkListeningState(history = listOf(play.copy(listenedMs = 30_000)),
            ownerId = "device", histories = mapOf("device" to listOf(play)))
        val repository = repository(observed)
        repository.refreshLocal()
        assertEquals(1, repository.state.value.histories.getValue("device").size)
        assertEquals(0, repository.state.value.histories.getValue(own).size)
        assertEquals(0, calls)
    }

    @Test fun unknownAccountsNeverSendRequestsAndMismatchesNeverUploadWebHistory() = runBlocking {
        spotify = "not-a-paired-account"
        google = null
        repository().sync(manual = true)
        assertEquals(0, calls)
        spotify = own
        google = Couple.lyndsay.spotifyId
        repository().sync(manual = true)
        assertEquals(1, calls)
        assertEquals(0, cloudCalls)
    }

    @Test fun accountChangeDuringFetchDoesNotAssignOrUploadTheNewAccountsPlays() = runBlocking {
        val repository = ListeningInsightsRepository(
            history, prefs, { SdkListeningState() }, { spotify }, { google },
            {
                spotify = Couple.lyndsay.spotifyId
                google = Couple.lyndsay.spotifyId
                listOf(play)
            },
            { _, _ -> cloudCalls++ },
            { now },
        )
        repository.sync(manual = true)
        assertTrue(history.read(own, now).isEmpty())
        assertTrue(history.read(Couple.lyndsay.spotifyId, now).isEmpty())
        assertEquals(0, cloudCalls)
        assertEquals(Couple.lyndsay.spotifyId, repository.state.value.ownerId)
    }
}
