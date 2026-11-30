package com.kinderman.pudinzinho

import android.app.Application
import com.kinderman.pudinzinho.data.*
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
    val player = SpotifyPlayer(application)
    val preferences = application.getSharedPreferences("pudinzinho_preferences", 0)
}
