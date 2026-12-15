package com.kinderman.pudinzinho.data.spotify

import android.content.SharedPreferences
import androidx.core.content.edit
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.ListeningInsights
import com.kinderman.pudinzinho.core.ListeningPlay
import com.kinderman.pudinzinho.core.ListeningSyncPolicy
import com.kinderman.pudinzinho.core.WeeklyRecap
import com.kinderman.pudinzinho.data.network.HttpFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class ListeningInsightsState(
    val ownerId: String = "device",
    val histories: Map<String, List<ListeningPlay>> = emptyMap(),
    val recaps: Map<String, WeeklyRecap> = emptyMap(),
    val localCounts: Map<String, Int> = emptyMap(),
    val spotifyCounts: Map<String, Int> = emptyMap(),
    val artwork: Map<String, String> = emptyMap(),
    val spotifySyncedAtMs: Long = 0,
    val nextSpotifyAtMs: Long = 0,
    val refreshing: Boolean = false,
    val queued: Boolean = false,
    val failed: Boolean = false,
    val rateLimited: Boolean = false,
)

/** Cached, owner-scoped projections; rendering never requests Spotify metadata. */
class ListeningInsightsRepository(
    private val history: ListeningHistoryStore,
    private val preferences: SharedPreferences,
    private val observations: () -> SdkListeningState,
    private val spotifyAccount: () -> String?,
    private val googleAccount: () -> String?,
    private val fetchRecent: suspend (Long) -> List<ListeningPlay>,
    private val syncCloud: suspend (String, Long) -> Unit,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val canReadSpotify: () -> Boolean = { true },
) {
    private val _state = MutableStateFlow(ListeningInsightsState())
    val state = _state.asStateFlow()
    private val syncMutex = Mutex()
    private val localMutex = Mutex()
    private var cacheKey: List<Pair<String, Long>>? = null
    private var webCache: Map<String, List<ListeningPlay>> = emptyMap()

    private fun paired(value: String?) = value?.takeIf { Couple.identify(it) != null }
    private fun accounts() = paired(spotifyAccount()) to paired(googleAccount())
    private fun due(kind: String, account: String, manual: Boolean) = ListeningSyncPolicy.canSync(
        nowMs(), preferences.getLong("insights-$kind-at:$account", 0),
        preferences.getLong("insights-$kind-retry:$account", 0), manual,
    )

    fun shouldSync(manual: Boolean = false): Boolean {
        val (web, google) = accounts()
        return (web != null && canReadSpotify() && due("spotify", web, manual)) ||
            (google != null && google == web && due("cloud", google, manual))
    }

    fun markQueued(queued: Boolean, failed: Boolean = false) {
        _state.update { it.copy(queued = queued, failed = it.failed || failed) }
    }

    suspend fun refreshLocal(reloadWeb: Boolean = false) = withContext(Dispatchers.IO) {
        localMutex.withLock {
            val identities = accounts()
            val (web, google) = identities
            val owner = google ?: web ?: "device"
            val now = nowMs()
            val allowed = if (owner == "device") emptyList() else Couple.members.map { it.spotifyId }
            val key = allowed.map { it to history.lastSync(it) }
            if (reloadWeb || key != cacheKey) {
                webCache = allowed.associateWith { history.read(it, now) }
                cacheKey = key
            }
            val sdk = observations()
            val local = sdk.histories.ifEmpty { mapOf(sdk.ownerId to sdk.history) }
                .filterKeys { it == "device" || it in allowed }
            val merged = (allowed + local.keys).distinct().associateWith { account ->
                ListeningInsights.merge(local[account].orEmpty(), webCache[account].orEmpty(), now)
            }
            val artwork = sdk.artwork + merged.values.flatten().mapNotNull { play ->
                play.imageUrl?.let { play.trackUri to it }
            }.toMap()
            if (accounts() == identities) _state.update {
                it.copy(ownerId = owner, histories = merged,
                    recaps = merged.mapValues { (_, plays) -> WeeklyRecap.from(plays, now) },
                    localCounts = local.mapValues { (_, plays) -> plays.size },
                    spotifyCounts = webCache.mapValues { (_, plays) ->
                        plays.count { play -> play.playedAtMs in (now - WeeklyRecap.WINDOW_MS)..now }
                    }, artwork = artwork,
                    spotifySyncedAtMs = preferences.getLong("insights-success:$owner", 0),
                    nextSpotifyAtMs = web?.let { account -> maxOf(
                        preferences.getLong("insights-spotify-at:$account", 0) + ListeningSyncPolicy.MANUAL_MIN_MS,
                        preferences.getLong("insights-spotify-retry:$account", 0),
                    ) } ?: 0,
                    failed = preferences.getBoolean("insights-failed:$owner", false),
                    rateLimited = web?.let { account ->
                        now < preferences.getLong("insights-spotify-retry:$account", 0)
                    } == true)
            }
        }
    }

    /** One bounded recent-history batch, with attempt gates recorded before any HTTP request. */
    suspend fun sync(manual: Boolean = false) = withContext(Dispatchers.IO) {
        if (!syncMutex.tryLock()) return@withContext
        try {
            if (!shouldSync(manual)) {
                refreshLocal()
                _state.update { it.copy(queued = false) }
                return@withContext
            }
            _state.update { it.copy(refreshing = true, queued = false) }
            val identities = accounts()
            val (web, google) = identities
            val now = nowMs()
            var failed = false
            if (web != null && canReadSpotify() && due("spotify", web, manual)) {
                preferences.edit(commit = true) { putLong("insights-spotify-at:$web", now) }
                try {
                    val since = maxOf(now - WeeklyRecap.WINDOW_MS,
                        history.read(web, now).maxOfOrNull { it.playedAtMs }?.minus(60_000) ?: 0)
                    val incoming = fetchRecent(since).take(50)
                    if (accounts() != identities) {
                        refreshLocal(reloadWeb = true)
                        return@withContext
                    }
                    history.merge(web, incoming, now)
                    preferences.edit {
                        putLong("insights-success:$web", now)
                        remove("insights-spotify-retry:$web")
                    }
                } catch (error: CancellationException) { throw error }
                catch (error: Exception) {
                    failed = true
                    preferences.edit {
                        putLong("insights-spotify-retry:$web",
                            ListeningSyncPolicy.retryAt(now, (error as? HttpFailure)?.retryAfter))
                    }
                }
            }
            if (accounts() == identities && google != null && google == web && due("cloud", google, manual)) {
                preferences.edit(commit = true) { putLong("insights-cloud-at:$google", now) }
                try { syncCloud(google, now) }
                catch (error: CancellationException) { throw error }
                catch (error: Exception) {
                    failed = true
                    preferences.edit { putLong("insights-cloud-retry:$google",
                        ListeningSyncPolicy.retryAt(now, (error as? HttpFailure)?.retryAfter)) }
                }
            }
            val owner = google ?: web ?: "device"
            preferences.edit { putBoolean("insights-failed:$owner", failed) }
            refreshLocal(reloadWeb = true)
        } finally {
            _state.update { it.copy(refreshing = false, queued = false) }
            syncMutex.unlock()
        }
    }
}
