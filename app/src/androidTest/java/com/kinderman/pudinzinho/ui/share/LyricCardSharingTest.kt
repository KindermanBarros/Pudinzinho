package com.kinderman.pudinzinho.ui.share

import com.kinderman.pudinzinho.data.spotify.AlbumArtworkRepository
import com.kinderman.pudinzinho.data.spotify.MusicTrack

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LyricCardSharingTest {
    @Test fun unisonCreditsRemainInTheImageAndSharedLinks() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val track = MusicTrack("spotify:track:${"a".repeat(22)}", "Song", "Artist", "Album", 60_000)
        val credit = com.kinderman.pudinzinho.core.LyricsCredit("Unison",
            "https://unison.betterlyrics.org/song/abcDEF123_-", "Curator",
            "https://unison.betterlyrics.org/curator/key-123")
        val repository = AlbumArtworkRepository({ null }, { null })
        val plain = LyricCardSharing.export(context, track, null, "Our song", repository)
        val credited = LyricCardSharing.export(context, track, null, "Our song", repository, credit)
        fun height(uri: android.net.Uri): Int {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, options) }
            return options.outHeight
        }
        assertTrue(height(credited) > height(plain))
        val caption = LyricCardSharing.imageIntent(track, credited, credit).getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        assertTrue(caption.contains(credit.providerUrl) && caption.contains(credit.contributorUrl))
    }
    @Test fun staticShareFrostUsesArtworkAndHasADefaultWithoutCover() = runBlocking {
        val cover = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.RED)
        }
        val frame = com.kinderman.pudinzinho.ui.theme.artworkFrostSnapshot(cover, 96, 128)
        val fallback = com.kinderman.pudinzinho.ui.theme.artworkFrostSnapshot(null, 96, 128)
        assertEquals(96, frame.width)
        assertEquals(128, frame.height)
        assertTrue(Color.red(frame.getPixel(48, 64)) > Color.blue(frame.getPixel(48, 64)))
        assertNotEquals(fallback.getPixel(10, 10), fallback.getPixel(80, 110))
        frame.recycle(); fallback.recycle(); cover.recycle()
    }

    @Test fun exportFetchesArtworkAndSharesPngAndSongLinkTogether() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val track = MusicTrack("spotify:track:${"a".repeat(22)}", "Nossa música", "Nós duas", "Álbum", 1000)
        val cover = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        var downloads = 0
        val repository = AlbumArtworkRepository({ "https://example.com/cover.png" }, { downloads++; cover })
        val uri = LyricCardSharing.export(context, track, null, "Nosso verso", repository)
        val card = requireNotNull(context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it) })
        assertEquals(1, downloads)
        assertEquals(Color.RED, card.getPixel(120, 120))
        val intent = LyricCardSharing.imageIntent(track, uri)
        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("image/png", intent.type)
        assertEquals(MusicSharing.link(track), intent.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals(uri, intent.clipData?.getItemAt(0)?.uri)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        card.recycle()
        cover.recycle()
    }
}
