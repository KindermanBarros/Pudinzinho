package com.kinderman.pudinzinho.data.spotify

import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import coil.annotation.ExperimentalCoilApi
import coil.disk.DiskCache
import java.io.IOException
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test

@OptIn(ExperimentalCoilApi::class)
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
            fail("Expected CancellationException")
        } catch (_: CancellationException) {
            // expected
        }
    }

    @Test fun gameCoversFromEverySourceSurviveARepositoryRestartOffline() {
        val cacheDir = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val directory = createTempDirectory(cacheDir.toPath(), "game-covers").toFile()
        val cache = DiskCache.Builder().directory(directory).maxSizeBytes(1_000_000L).build()
        val (sdkUri, urlUri, publicUri) = listOf("s", "u", "p").map { "spotify:track:${it.repeat(22)}" }
        val url = "https://i.scdn.co/image/cover"
        val bitmap = Bitmap.createBitmap(32, 24, Bitmap.Config.ARGB_8888)
        try {
            runBlocking {
                val online = AlbumArtworkRepository(
                    trackArtwork = { null },
                    fetch = { if (it == url) bitmap else null },
                    sdkArtwork = { if (it == sdkUri) bitmap else null },
                    publicArtwork = { if (it == publicUri) url else null },
                    gameDiskCache = cache,
                )
                assertNotNull(online.loadGameCover(sdkUri, null))
                assertNotNull(online.loadGameCover(urlUri, url))
                assertNotNull(online.loadGameCover(publicUri, null))

                val offline = AlbumArtworkRepository(
                    trackArtwork = { throw AssertionError("Unexpected Web metadata request") },
                    fetch = { throw AssertionError("Unexpected image download") },
                    sdkArtwork = { throw AssertionError("Unexpected SDK artwork request") },
                    publicArtwork = { throw AssertionError("Unexpected oEmbed request") },
                    gameDiskCache = cache,
                )
                listOf(sdkUri, urlUri, publicUri).forEach { uri ->
                    val cover = offline.loadGameCover(uri, null)
                    assertEquals(32, cover?.width)
                    assertEquals(24, cover?.height)
                }
            }
        } finally {
            cache.clear()
            bitmap.recycle()
        }
    }

    @Test fun loadsAndCachesPublicArtworkForAnExistingGameSong() = runBlocking {
        val id = "a".repeat(22)
        val uri = "spotify:track:$id"
        val thumbnail = "https://i.scdn.co/image/cover"
        var requests = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("open.spotify.com", request.url.host)
            assertEquals("/oembed", request.url.encodedPath)
            assertEquals("https://open.spotify.com/track/$id", request.url.queryParameter("url"))
            assertNull(request.header("Authorization"))
            requests++
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK")
                .body("""{"thumbnail_url":"$thumbnail"}""".toResponseBody()).build()
        }.build()
        val bitmap = Bitmap.createBitmap(12, 12, Bitmap.Config.ARGB_8888)
        val repository = AlbumArtworkRepository(
            trackArtwork = { throw IOException("No Spotify Web session") },
            fetch = { if (it == thumbnail) bitmap else null },
            publicArtwork = { spotifyTrackThumbnail(client, it) },
        )

        assertNull(repository.load(MusicTrack(uri, "Song", "Artist", "Album", 120_000)))
        assertNull(repository.loadGameCover("opt-a:placeholder", null))
        assertEquals(0, requests)
        assertSame(bitmap, repository.loadGameCover(uri, null))
        assertSame(bitmap, repository.loadGameCover(uri, null))
        assertEquals(1, requests)
    }
}
