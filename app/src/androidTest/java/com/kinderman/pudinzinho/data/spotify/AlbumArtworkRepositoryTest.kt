package com.kinderman.pudinzinho.data.spotify

import android.graphics.Bitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AlbumArtworkRepositoryTest {
    private val track = MusicTrack("spotify:track:${"a".repeat(22)}", "Faixa", "Artista", "Álbum", 1000)

    @Test fun exportFindsMissingArtworkUsingTrackMetadata() = runBlocking {
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        var lookedUp: String? = null
        val repository = AlbumArtworkRepository({ uri -> lookedUp = uri; "https://example.com/cover.png" },
            { source -> assertEquals("https://example.com/cover.png", source); bitmap })
        assertSame(bitmap, repository.load(track))
        assertEquals(track.uri, lookedUp)
    }

    @Test fun failedImageFetchFallsBackToFreshMetadataAndCachesSuccessfulBitmap() = runBlocking {
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        val fetched = mutableListOf<String>()
        val repository = AlbumArtworkRepository({ "https://example.com/fresh.png" }, { source ->
            fetched += source
            if (source.endsWith("missing.png")) null else bitmap
        })
        val missing = track.copy(imageUrl = "https://example.com/missing.png")
        assertSame(bitmap, repository.load(missing))
        assertSame(bitmap, repository.load(missing))
        assertEquals(listOf("https://example.com/missing.png",
            "https://example.com/fresh.png"), fetched)
    }

    @Test fun repeatedExportsReuseSuccessfullyResolvedArtworkMetadata() = runBlocking {
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        var lookups = 0
        val repository = AlbumArtworkRepository({ lookups++; "https://example.com/cover.png" }, { bitmap })
        assertSame(bitmap, repository.load(track))
        assertSame(bitmap, repository.load(track))
        assertEquals(1, lookups)
    }

    @Test fun validCachedArtworkDoesNotRequireNetwork() = runBlocking {
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        val repository = AlbumArtworkRepository({ fail("No metadata fetch expected"); null },
            { fail("No download expected"); null })
        assertSame(bitmap, repository.load(track, bitmap))
    }

    @Test fun missingAlbumCoverIsSharedAcrossTracksWithoutSpotifyMetadata() = runBlocking {
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        var albumLookups = 0
        val repository = AlbumArtworkRepository({ fail("No Spotify metadata expected"); null },
            { bitmap }, albumArtwork = { albumLookups++; "https://archive.org/cover.jpg" })
        assertSame(bitmap, repository.load(track))
        assertSame(bitmap, repository.load(track.copy(uri = "spotify:track:${"b".repeat(22)}")))
        assertEquals(1, albumLookups)
    }

    @Test fun cancellationDoesNotBecomeMissingArtwork() = runBlocking {
        val repository = AlbumArtworkRepository({ throw CancellationException("cancelled") }, { null })
        try {
            repository.load(track)
            fail("Expected cancellation")
        } catch (expected: CancellationException) {
            assertEquals("cancelled", expected.message)
        }
    }
}
