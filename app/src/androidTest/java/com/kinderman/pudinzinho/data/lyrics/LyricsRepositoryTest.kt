package com.kinderman.pudinzinho.data.lyrics

import com.kinderman.pudinzinho.core.LyricLine
import com.kinderman.pudinzinho.core.LyricWordSpan
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class LyricsRepositoryTest {
    private val track = MusicTrack("spotify:track:${"a".repeat(22)}", "Song", "Artist", "Album", 60_000)
    private val line = LyricsDocument("early", "Our song", listOf(LyricLine(1000, "Our song")))
    private val word = LyricsDocument("later", "Our song", listOf(LyricLine(1000, "Our song",
        listOf(LyricWordSpan(1000, 0, 4), LyricWordSpan(2000, 4, 8)), 3000)))

    private fun provider(name: String, find: suspend () -> LyricsDocument?) = object : LyricsProvider {
        override val name = name
        override suspend fun find(track: MusicTrack) = find()
    }

    @Test fun laterWordsBeatEarlierLineOrPlainAndSelectedResultIsCached() = runBlocking {
        for (early in listOf(line, line.copy(lines = emptyList()))) {
            var calls = 0
            val repository = LyricsRepository(listOf(
                provider("early") { calls++; early }, provider("later") { calls++; word },
                provider("unused") { error("Already found word sync") },
            ))
            assertEquals(word, repository.find(track))
            assertEquals(word, repository.find(track))
            assertEquals(2, calls)
            assertEquals(word, repository.find(track, refresh = true))
            assertEquals(4, calls)
        }
    }

    @Test fun earliestFallbackSurvivesLaterMissesInstrumentalClaimsAndErrors() = runBlocking {
        val repository = LyricsRepository(listOf(provider("early") { line },
            provider("miss") { null },
            provider("instrumental") { LyricsDocument("later", "", instrumental = true) },
            provider("error") { error("Unavailable") }))
        assertEquals(line, repository.find(track))
    }

    @Test fun editorialCleanupPreservesWordTimingAndCachesTheCleanDocument() = runBlocking {
        var calls = 0
        val credit = "Lyrics by: Someone"
        val supplied = word.copy(
            plainText = "$credit\n${word.plainText}",
            lines = listOf(LyricLine(0, credit)) + word.lines,
        )
        val repository = LyricsRepository(listOf(provider("words") { calls++; supplied }))
        assertEquals(word, repository.find(track))
        assertEquals(word, repository.find(track))
        assertEquals(1, calls)
    }

    @Test fun cancellationStillPropagatesAfterFallbackWasFound() = runBlocking {
        val repository = LyricsRepository(listOf(provider("early") { line },
            provider("cancel") { throw CancellationException("cancelled") }))
        try {
            repository.find(track)
            fail("Expected cancellation")
        } catch (error: CancellationException) {
            assertEquals("cancelled", error.message)
        }
    }

    @Test fun lineSyncBeatsPlainRegardlessOfProviderOrderAndKeepsFirstLineResult() = runBlocking {
        val plain = line.copy(source = "plain", lines = emptyList())
        val secondLine = line.copy(source = "second line")
        for (documents in listOf(listOf(plain, line, secondLine), listOf(line, plain, secondLine))) {
            val repository = LyricsRepository(documents.map { doc -> provider(doc.source) { doc } })
            assertEquals(line, repository.find(track))
        }
    }

    @Test fun instrumentalResultStopsFallback() = runBlocking {
        val instrumental = LyricsDocument("early", "", instrumental = true)
        val repository = LyricsRepository(listOf(provider("early") { instrumental },
            provider("unused") { error("Instrumental is definitive") }))
        assertTrue(repository.find(track)?.instrumental == true)
    }

    @Test fun providersOverlapWithoutChangingPriority() = runBlocking {
        val laterStarted = CompletableDeferred<Unit>()
        val repository = LyricsRepository(listOf(
            provider("early") { laterStarted.await(); line },
            provider("later") { laterStarted.complete(Unit); word },
        ))
        assertEquals(word, withTimeout(1000) { repository.find(track) })
    }

    @Test fun stalledProviderTimesOutWithoutHidingLaterWords() = runBlocking {
        var cancelled = false
        val repository = LyricsRepository(listOf(
            provider("stalled") { try { delay(10_000); null } finally { cancelled = true } },
            provider("later") { word },
        ), providerTimeoutMs = 50)
        assertEquals(word, withTimeout(1000) { repository.find(track) })
        assertTrue(cancelled)
    }

    @Test fun simultaneousActivityAndOverlayLookupsShareCachedResult() = runBlocking {
        var calls = 0
        val repository = LyricsRepository(listOf(provider("words") { calls++; delay(30); word }))
        val first = async { repository.find(track) }
        val second = async { repository.find(track) }
        assertEquals(word, first.await())
        assertEquals(word, second.await())
        assertEquals(1, calls)
    }
}
