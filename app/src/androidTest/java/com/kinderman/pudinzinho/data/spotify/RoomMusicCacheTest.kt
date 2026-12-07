package com.kinderman.pudinzinho.data.spotify

import android.graphics.Bitmap
import android.graphics.Color
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class RoomMusicCacheTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "room-music-cache-test.db"
    private val directory = File(context.cacheDir, "room-music-cache-test")
    private lateinit var database: MusicCacheDatabase
    private var clock = 1000L
    private val track = MusicTrack("spotify:track:${"a".repeat(22)}", "Song", "Artist", "Album",
        180_000, artists = listOf("Artist", "Guest"))
    private val bitmap get() = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply {
        eraseColor(Color.RED)
    }
    private fun open() = Room.databaseBuilder<MusicCacheDatabase>(context, name)
        .setDriver(AndroidSQLiteDriver()).build()
    private fun cache(maxCovers: Int = 1000, maxBytes: Long = 300L * 1024 * 1024) =
        RoomMusicCache(database, directory, { ++clock }, maxCovers, maxBytes)

    @Before fun setup() {
        context.deleteDatabase(name)
        directory.deleteRecursively()
        database = open()
    }

    @After fun cleanup() {
        database.close()
        context.deleteDatabase(name)
        directory.deleteRecursively()
    }

    @Test fun oneThousandTracksSurviveReopeningAndLeastUsedIsEvicted() = runBlocking {
        val cache = cache()
        repeat(1000) { cache.remember(track.copy(uri = "track:$it")) }
        assertEquals(1000, database.entries().trackCount())
        assertNotNull(cache.track("track:0"))
        cache.remember(track.copy(uri = "track:1000"))
        assertEquals(1000, database.entries().trackCount())
        assertNull(cache.track("track:1"))
        database.close()
        database = open()
        assertEquals(track.copy(uri = "track:0"), cache().track("track:0"))
    }

    @Test fun coverFilesAndIndexSurviveReopeningAndEvictLeastUsed() = runBlocking {
        val cache = cache(maxCovers = 2)
        cache.saveCover("album:a", bitmap)
        cache.saveCover("album:b", bitmap)
        assertNotNull(cache.cover("album:a"))
        cache.saveCover("album:c", bitmap)
        assertNull(cache.cover("album:b"))
        assertEquals(2, directory.listFiles().orEmpty().size)
        database.close()
        database = open()
        assertNotNull(cache().cover("album:a"))
        assertEquals(2, database.entries().covers().size)
    }

    @Test fun oneThousandAlbumEntriesAreRetainedAndTheNextEvictsOne() = runBlocking {
        val cache = cache()
        val image = bitmap
        repeat(1000) { cache.saveCover("album:$it", image) }
        assertEquals(1000, database.entries().covers().size)
        assertNotNull(cache.cover("album:0"))
        cache.saveCover("album:1000", image)
        assertEquals(1000, database.entries().covers().size)
        assertNull(cache.cover("album:1"))
        assertNotNull(cache.cover("album:0"))
    }

    @Test fun byteBudgetAndMissingOrCorruptFilesRecoverWithoutStaleIndex() = runBlocking {
        val cache = cache(maxBytes = 1000)
        cache.saveCover("album:a", bitmap)
        cache.saveCover("album:b", bitmap)
        assertTrue(directory.listFiles().orEmpty().sumOf { it.length() } <= 1000)
        assertNull(cache.cover("album:a"))
        directory.listFiles().orEmpty().forEach { it.writeText("corrupt") }
        assertNull(cache.cover("album:b"))
        assertTrue(database.entries().covers().isEmpty())
        cache.saveCover("album:c", bitmap)
        directory.listFiles().orEmpty().forEach { it.delete() }
        assertNull(cache.cover("album:c"))
        assertTrue(database.entries().covers().isEmpty())
    }

    @Test fun repositoryRecreationUsesSavedCoverBeforeSdkOrNetwork() = runBlocking {
        val first = AlbumArtworkRepository({ null }, { bitmap },
            albumArtwork = { "https://archive.org/test.jpg" }, persistentCache = cache())
        assertNotNull(first.load(track))
        database.close()
        database = open()
        val second = AlbumArtworkRepository({ fail("No metadata call"); null },
            { fail("No download"); null }, sdkArtwork = { fail("No SDK call"); null },
            persistentCache = cache())
        val next = track.copy(uri = "another-track")
        val result = second.load(next)
        assertNotNull(result)
        assertTrue(Color.red(requireNotNull(result).getPixel(0, 0)) > 240)
        assertEquals(next, cache().track(next.uri))
        assertEquals(1, database.entries().covers().size)
    }

    @Test fun largeImagesAreDownscaledAndOrphanFilesAreRemovedOnReopening() = runBlocking {
        val large = Bitmap.createBitmap(1024, 768, Bitmap.Config.ARGB_8888)
        try {
            cache().saveCover("album:large", large)
        } finally { large.recycle() }
        File(directory, "interrupted-write.jpg").writeText("orphan")
        val restored = requireNotNull(cache().cover("album:large"))
        assertEquals(512, restored.width)
        assertEquals(384, restored.height)
        assertEquals(1, directory.listFiles().orEmpty().size)
    }

    @Test fun unavailableStorageDoesNotPreventDisplayingAnSdkCover() = runBlocking {
        directory.writeText("not a directory")
        val repository = AlbumArtworkRepository({ fail("No metadata call"); null },
            { fail("No download"); null }, sdkArtwork = { bitmap }, persistentCache = cache())
        assertNotNull(repository.load(track))
        assertEquals(track, cache().track(track.uri))
    }

    @Test fun incompleteTrackReusesPersistedMetadataWithoutErasingIt() = runBlocking {
        cache().remember(track)
        cache().saveCover(requireNotNull(MusicBrainzArtworkRepository.albumKey(track)), bitmap)
        val repository = AlbumArtworkRepository({ fail("No metadata call"); null },
            { fail("No download"); null }, persistentCache = cache())
        val incomplete = MusicTrack(track.uri, "", "", "", 0)
        assertNotNull(repository.load(incomplete))
        assertEquals(track, cache().track(track.uri))
    }
}
