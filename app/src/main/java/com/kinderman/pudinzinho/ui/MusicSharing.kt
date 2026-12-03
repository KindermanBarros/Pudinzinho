package com.kinderman.pudinzinho.ui

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.kinderman.pudinzinho.data.MusicTrack

object MusicSharing {
    fun link(track: MusicTrack) = "https://open.spotify.com/track/${track.uri.substringAfterLast(':')}"

    fun openSpotify(context: Context, uri: String) {
        val url = "https://open.spotify.com/${uri.substringAfter("spotify:").replace(':', '/')}"
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Toast.makeText(context, "Não foi possível abrir o Spotify.", Toast.LENGTH_SHORT).show() }
    }

    fun shareTrack(context: Context, track: MusicTrack) {
        val owner = generateSequence(context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<ComponentActivity>().firstOrNull()
        if (owner == null) {
            Toast.makeText(context, "Não foi possível compartilhar.", Toast.LENGTH_SHORT).show()
            return
        }
        owner.lifecycleScope.launch {
            try {
                LyricCardSharing.share(context, track, null, "")
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Toast.makeText(context, "Não foi possível compartilhar.", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
