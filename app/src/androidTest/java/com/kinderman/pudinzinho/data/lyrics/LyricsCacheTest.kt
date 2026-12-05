package com.kinderman.pudinzinho.data.lyrics

import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.core.LyricLine
import com.kinderman.pudinzinho.core.LyricWordSpan
import com.kinderman.pudinzinho.core.LyricsCredit
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LyricsCacheTest {
    private val prefs = InstrumentationRegistry.getInstrumentation().targetContext
        .getSharedPreferences("lyrics_cache_test", 0)
    private val track = MusicTrack("spotify:track:${"a".repeat(22)}", "Song", "Artist", "Album", 60_000)
    private val credit = LyricsCredit("Unison", "https://unison.betterlyrics.org/song/abcDEF123_-",
        "Curator", "https://unison.betterlyrics.org/curator/key-123")
    private val word = LyricsDocument("Unison", "Our song", listOf(LyricLine(1000, "Our song",
        listOf(LyricWordSpan(1000, 0, 4), LyricWordSpan(2000, 4, 8)), 3000)), credit = credit)

    @Before fun reset() { prefs.edit().clear().commit() }
    @After fun clear() { prefs.edit().clear().commit() }

    @Test fun cacheSurvivesRecreationPreservesCreditsAndAvoidsNetworkWithoutDowngrading() = runBlocking {
        LyricsCache(prefs).put(track, word)
        LyricsCache(prefs).put(track, word.copy(lines = emptyList()))
        val cache = LyricsCache(prefs)
        val read = requireNotNull(cache.get(track))
        assertEquals(word.lines.first(), read.lines.first())
        assertEquals(credit, read.credit)
        var requests = 0
        val provider = object : LyricsProvider {
            override val name = "unused"
            override suspend fun find(track: MusicTrack): LyricsDocument? { requests++; return null }
        }
        val repository = LyricsRepository(listOf(provider), persistentCache = cache)
        assertTrue(repository.find(track)
            ?.lines?.any { it.hasWordTiming } == true)
        assertEquals(0, requests)
        assertTrue(repository.find(track, refresh = true)?.lines?.any { it.hasWordTiming } == true)
        assertEquals(1, requests)
    }

    @Test fun expiredOrCorruptCacheMissesAndStorageIsBounded() = runBlocking {
        val cache = LyricsCache(prefs)
        cache.put(track, word)
        val key = "${track.uri}:${track.durationMs}"
        val stale = JSONObject(prefs.getString(key, "").orEmpty()).put("savedAt", 0)
        prefs.edit().putString(key, stale.toString()).commit()
        assertNull(cache.get(track))
        prefs.edit().putString(key, "corrupt").commit()
        assertNull(cache.get(track))
        for (index in 0..33) {
            cache.put(track.copy(uri = "spotify:track:${index.toString().padStart(22, '0')}"), word)
        }
        assertTrue(prefs.all.size <= 32)
    }
}
