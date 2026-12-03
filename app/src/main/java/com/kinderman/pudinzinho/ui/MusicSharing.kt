package com.kinderman.pudinzinho.ui

import android.content.Context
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
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "${track.title} — ${track.artist}\n${link(track)}")
        }
        runCatching { context.startActivity(Intent.createChooser(intent, "Compartilhar música")) }
            .onFailure { Toast.makeText(context, "Não foi possível compartilhar.", Toast.LENGTH_SHORT).show() }
    }
}
