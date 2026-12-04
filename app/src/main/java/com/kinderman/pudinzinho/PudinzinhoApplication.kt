package com.kinderman.pudinzinho

import android.app.Application
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.kinderman.pudinzinho.data.auth.SecureStore
import com.kinderman.pudinzinho.data.auth.SpotifyAuth
import com.kinderman.pudinzinho.data.auth.GoogleAuth
import com.kinderman.pudinzinho.data.lyrics.LrclibProvider
import com.kinderman.pudinzinho.data.lyrics.LyricsOvhProvider
import com.kinderman.pudinzinho.data.lyrics.LyricsRepository
import com.kinderman.pudinzinho.data.lyrics.UnisonProvider
import com.kinderman.pudinzinho.data.lyrics.LyricsPublisher
import com.kinderman.pudinzinho.data.memories.MemoryCatalogRepository
import com.kinderman.pudinzinho.data.preferences.PreferencesStore
import com.kinderman.pudinzinho.data.spotify.AlbumArtworkRepository
import com.kinderman.pudinzinho.data.spotify.AudioOutputMonitor
import com.kinderman.pudinzinho.data.spotify.SharedLikesStore
import com.kinderman.pudinzinho.data.spotify.ListeningHistoryStore
import com.kinderman.pudinzinho.data.spotify.RecapCloudStore
import com.kinderman.pudinzinho.data.spotify.SpotifyPlayer
import com.kinderman.pudinzinho.data.spotify.SpotifyRepository
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class PudinzinhoApplication : Application() {
    val container by lazy { AppContainer(this) }
}

class AppContainer(application: Application) {
    val resources = application.resources
    private val http = OkHttpClient.Builder()
        .callTimeout(20, TimeUnit.SECONDS)
        .connectTimeout(10, TimeUnit.SECONDS)
        .build()
    val preferences = PreferencesStore(application)
    val auth = SpotifyAuth(SecureStore(application), http)
    val googleAuth = GoogleAuth(SecureStore(application, "firebase_session"), http,
        resources.getString(R.string.firebase_api_key), resources.getString(R.string.google_web_client_id))
    val spotify = SpotifyRepository(auth, http)
    val lyrics = LyricsRepository(listOf(UnisonProvider(http), LrclibProvider(http), LyricsOvhProvider(http)))
    val lyricsPublisher = LyricsPublisher(http)
    val artwork = AlbumArtworkRepository(
        trackArtwork = { uri -> spotify.track(uri)?.imageUrl },
        fetch = { url ->
            val result = application.imageLoader.execute(
                ImageRequest.Builder(application)
                    .data(url)
                    .size(512)
                    .allowHardware(false)
                    .build()
            )
            (result as? SuccessResult)?.drawable?.toBitmap()
        },
    )
    val player = SpotifyPlayer(application)
    val audioOutput = AudioOutputMonitor(application)
    val memories = MemoryCatalogRepository(application)
    val sharedLikes = SharedLikesStore(preferences.raw)
    val sharedLikesCloud = com.kinderman.pudinzinho.data.spotify.SharedLikesCloudStore(
        googleAuth, http, sharedLikes, resources.getString(R.string.firebase_project_id))
    val listeningHistory = ListeningHistoryStore(preferences.raw)
    val recapCloud = RecapCloudStore(googleAuth, http, listeningHistory, preferences.raw,
        resources.getString(R.string.firebase_project_id))
}
