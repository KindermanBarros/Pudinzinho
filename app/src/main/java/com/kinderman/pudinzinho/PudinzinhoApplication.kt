package com.kinderman.pudinzinho

import android.app.Application
import androidx.core.graphics.drawable.toBitmap
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.kinderman.pudinzinho.data.spotify.MusicCacheDatabase
import com.kinderman.pudinzinho.data.spotify.RoomMusicCache
import java.io.File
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
import com.kinderman.pudinzinho.data.lyrics.LyricsAutoPublisher
import com.kinderman.pudinzinho.data.lyrics.LyricsCache
import com.kinderman.pudinzinho.data.lyrics.LyricsPublicationStore
import com.kinderman.pudinzinho.data.lyrics.LyricsTranslator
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

    override fun onCreate() {
        super.onCreate()
        com.kinderman.pudinzinho.data.spotify.ListeningInsightsSyncService.schedule(this)
    }
}

class AppContainer(
    private val application: Application,
    http: OkHttpClient = OkHttpClient.Builder()
        .callTimeout(20, TimeUnit.SECONDS)
        .connectTimeout(10, TimeUnit.SECONDS)
        .build(),
    spotifyClientId: String = BuildConfig.SPOTIFY_CLIENT_ID,
    private val enableStatisticsJobs: Boolean = true,
) {
    private val http = http.newBuilder()
        .addInterceptor(com.kinderman.pudinzinho.data.network.ApiRequestGuard())
        .dispatcher(okhttp3.Dispatcher().apply { maxRequests = 12; maxRequestsPerHost = 3 })
        .build()
    val resources = application.resources
    val preferences = PreferencesStore(application)
    val queueSessions = com.kinderman.pudinzinho.data.spotify.QueueSessionStore(
        application.getSharedPreferences("playback_sessions", Application.MODE_PRIVATE))
    val gamesStore = com.kinderman.pudinzinho.data.games.GamesStore(
        application.getSharedPreferences("shared_games", Application.MODE_PRIVATE))
    val auth = SpotifyAuth(SecureStore(application), http, spotifyClientId)
    val googleAuth = GoogleAuth(SecureStore(application, "firebase_session"), http,
        resources.getString(R.string.firebase_api_key), resources.getString(R.string.google_web_client_id))
    val gamesCloud = com.kinderman.pudinzinho.data.games.GamesCloudStore(
        googleAuth, http, gamesStore, resources.getString(R.string.firebase_project_id))
    val spotify = SpotifyRepository(auth, http)
    val lyricsCache = LyricsCache(application.getSharedPreferences("lyrics_cache", Application.MODE_PRIVATE))
    val lyrics = LyricsRepository(listOf(UnisonProvider(http), LrclibProvider(http), com.kinderman.pudinzinho.data.lyrics.MProvider(http, SecureStore(application, "lyrics_provider_session")), com.kinderman.pudinzinho.data.lyrics.NetEaseProvider(http), LyricsOvhProvider(http)), persistentCache = lyricsCache)
    val lyricsTranslator = LyricsTranslator()
    val lyricsPublisher = LyricsPublisher(http)
    val lyricsPublicationStore = LyricsPublicationStore(googleAuth, http, resources.getString(R.string.firebase_project_id))
    val lyricsAutoPublisher = LyricsAutoPublisher(lyricsPublisher, LrclibProvider(http),
        application.getSharedPreferences("lyrics_contributions", Application.MODE_PRIVATE), lyricsPublicationStore)
    val player = SpotifyPlayer(application)
    private val albumCovers = com.kinderman.pudinzinho.data.spotify.MusicBrainzArtworkRepository(
        http, application.getSharedPreferences("album_covers", Application.MODE_PRIVATE))
    private val musicCacheDatabase = Room.databaseBuilder<MusicCacheDatabase>(
        application, "music_cache.db").setDriver(AndroidSQLiteDriver()).build()
    private val musicCache = RoomMusicCache(musicCacheDatabase,
        File(application.noBackupFilesDir, "album_covers"))
    val artwork = AlbumArtworkRepository(
        persistentCache = musicCache,
        trackArtwork = { null },
        albumArtwork = albumCovers::coverUrl,
        sdkArtwork = player::trackArtwork,
        publicArtwork = { uri -> com.kinderman.pudinzinho.data.spotify.spotifyTrackThumbnail(http, uri) },
        gameDiskCache = application.imageLoader.diskCache,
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
    val audioOutput = AudioOutputMonitor(application)
    val memories = MemoryCatalogRepository(application)
    val sharedLikes = SharedLikesStore(preferences.raw)
    val sharedLikesCloud = com.kinderman.pudinzinho.data.spotify.SharedLikesCloudStore(
        googleAuth, http, sharedLikes, resources.getString(R.string.firebase_project_id))
    val listeningHistory = ListeningHistoryStore(preferences.raw)
    val recapCloud = RecapCloudStore(googleAuth, http, listeningHistory, preferences.raw,
        resources.getString(R.string.firebase_project_id))
    private val sdkPreferences = application.getSharedPreferences("sdk_listening", Application.MODE_PRIVATE)
    private val sdkHistory = ListeningHistoryStore(sdkPreferences, keepDailyTotals = true)
    private val sdkCloud = RecapCloudStore(googleAuth, http, sdkHistory, sdkPreferences,
        resources.getString(R.string.firebase_project_id), "observedRecaps")
    val sdkListening = com.kinderman.pudinzinho.data.spotify.SdkListeningStore(
        googleAuth, sdkHistory, sdkCloud, sdkPreferences)
    val insights = com.kinderman.pudinzinho.data.spotify.ListeningInsightsRepository(
        listeningHistory, preferences.raw, { sdkListening.state.value },
        { auth.state.value.takeIf { it.hasToken }?.partner?.spotifyId },
        { googleAuth.session.value?.partner?.spotifyId },
        spotify::recentListeningHistory,
        { account, now -> recapCloud.sync(account, now) },
        canReadSpotify = { auth.hasScope("user-read-recently-played") },
    )

    fun requestStatisticsSync(manual: Boolean = false) {
        if (!enableStatisticsJobs || (!insights.shouldSync(manual) &&
                !(manual && googleAuth.session.value != null))) return
        insights.markQueued(true)
        val scheduled = runCatching {
            com.kinderman.pudinzinho.data.spotify.ListeningInsightsSyncService.request(application, manual)
        }.getOrDefault(false)
        if (!scheduled) insights.markQueued(false, failed = true)
    }
}
