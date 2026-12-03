package com.kinderman.pudinzinho

import android.app.Application
import com.kinderman.pudinzinho.data.*
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class PudinzinhoApplication : Application() {
    val container by lazy { AppContainer(this) }
}

class AppContainer(application: Application) {
    val resources = application.resources
    private val http = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS)
        .connectTimeout(10, TimeUnit.SECONDS).build()
    val auth = SpotifyAuth(SecureStore(application), http)
    val spotify = SpotifyRepository(auth, http)
    val lyrics = LyricsRepository(listOf(LrclibProvider(http), LyricsOvhProvider(http)))
    val artwork = AlbumArtworkRepository(
        trackArtwork = { uri -> spotify.track(uri)?.imageUrl },
        fetch = { url ->
            val result = application.imageLoader.execute(ImageRequest.Builder(application)
                .data(url).size(512).allowHardware(false).build())
            (result as? SuccessResult)?.drawable?.toBitmap()
        },
    )
    val player = SpotifyPlayer(application)
    val preferences = application.getSharedPreferences("pudinzinho_preferences", 0)
}
