package com.kinderman.pudinzinho.ui.share

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.net.toUri
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

object MusicSharing {
    fun link(track: MusicTrack) = "https://open.spotify.com/track/${track.uri.substringAfterLast(':')}"

    fun openSpotify(context: Context, uri: String) {
        val url = "https://open.spotify.com/${uri.substringAfter("spotify:").replace(':', '/')}"
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
            .onFailure { Toast.makeText(context, "Não foi possível abrir o Spotify.", Toast.LENGTH_SHORT).show() }
    }

    fun shareTrack(context: Context, track: MusicTrack, scope: CoroutineScope) {
        scope.launch {
            try {
                LyricCardSharing.share(context, track, null, "")
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                Toast.makeText(context, "Não foi possível compartilhar.", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
