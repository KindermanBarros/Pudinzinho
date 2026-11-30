package com.kinderman.pudinzinho

import android.app.Application
import com.kinderman.pudinzinho.data.*
import com.kinderman.pudinzinho.data.tts.*
import java.io.File
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class PudinzinhoApplication : Application() {
    val container by lazy { AppContainer(this) }
}

class AppContainer(application: Application) {
    val applicationContext = application.applicationContext
    val resources = application.resources
    private val http = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS)
        .connectTimeout(10, TimeUnit.SECONDS).build()
    private val downloadHttp = http.newBuilder()
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
    val auth = SpotifyAuth(SecureStore(application), http)
    val spotify = SpotifyRepository(auth, http)
    val lyrics = LyricsRepository(listOf(LrclibProvider(http), LyricsOvhProvider(http)))
    val player = SpotifyPlayer(application)
    val preferences = application.getSharedPreferences("pudinzinho_preferences", 0)
    val books = BookRepository(File(application.filesDir, "books"))
    val ttsModels = TtsModelManager(
        modelsDir = File(application.filesDir, "tts"),
        http = downloadHttp,
        r2BaseUrl = preferences.getString("tts_r2_base_url", "").orEmpty(),
    )
    val thermalScheduler = ThermalScheduler(application)
    val opusCache = OpusAudioCache(File(application.cacheDir, "tts_opus"))
    val ttsController = TtsPlaybackController(application, ttsModels, thermalScheduler, opusCache, player)
    val ttsBenchmark = TtsBenchmarkRunner(application, ttsController, thermalScheduler)
}
