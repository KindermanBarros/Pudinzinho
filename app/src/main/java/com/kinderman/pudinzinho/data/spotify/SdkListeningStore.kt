package com.kinderman.pudinzinho.data.spotify

import android.content.SharedPreferences
import android.os.SystemClock
import androidx.core.content.edit
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.LastPlayedTrack
import com.kinderman.pudinzinho.core.ListeningObservation
import com.kinderman.pudinzinho.core.ListeningPlay
import com.kinderman.pudinzinho.core.MonthlyListeningTrend
import com.kinderman.pudinzinho.core.SdkListeningTracker
import com.kinderman.pudinzinho.core.WeeklyListeningTrend
import com.kinderman.pudinzinho.core.WeeklyRecap
import com.kinderman.pudinzinho.data.auth.GoogleAuth
import com.kinderman.pudinzinho.data.network.HttpFailure
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class SdkListeningState(
    val history: List<ListeningPlay> = emptyList(),
    val recaps: Map<String, WeeklyRecap> = emptyMap(),
    val lastPlayed: Map<String, LastPlayedTrack> = emptyMap(),
    val syncedAtMs: Long = 0,
    val syncFailed: Boolean = false,
    val localRecap: WeeklyRecap? = null,
    val artwork: Map<String, String> = emptyMap(),
    val ownerId: String = "device",
    val histories: Map<String, List<ListeningPlay>> = emptyMap(),
    val monthlyTrends: Map<String, MonthlyListeningTrend> = emptyMap(),
    val weeklyTrends: Map<String, WeeklyListeningTrend> = emptyMap(),
)

/** Owned callers feed confirmed SDK snapshots; anonymous observations never migrate to a Google identity. */
class SdkListeningStore(
    private val auth: GoogleAuth,
    private val history: ListeningHistoryStore,
    private val cloud: RecapCloudStore,
    private val preferences: SharedPreferences,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val elapsedMs: () -> Long = SystemClock::elapsedRealtime,
) {
    private val mutableState = MutableStateFlow(SdkListeningState())
    val state = mutableState.asStateFlow()
    private val mutex = Mutex()
    private val cloudMutex = Mutex()
    private val tracker = SdkListeningTracker()
    private var owner: String? = null
    private var previousEvent: List<Any?>? = null
    private var pending: ListeningPlay? = null
    private var lastPersistAt = 0L
    private var lastPersisted: ListeningPlay? = null
    private var nowPlaying: LastPlayedTrack? = null

    private val observationOwners = mutableSetOf<Any>()
    private var observationScope: kotlinx.coroutines.CoroutineScope? = null

    /** One collector shared by UI and services; the last owner cancels and flushes it. */
    @Synchronized
    fun acquireObservation(owner: Any, updates: kotlinx.coroutines.flow.Flow<PlaybackState>) {
        if (!observationOwners.add(owner) || observationScope != null) return
        observationScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO).also { scope ->
            scope.launch {
                try { updates.collect { observe(it) } }
                finally {
                    withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                        mutex.withLock { persist(nowMs()) }
                    }
                }
            }
        }
    }

    @Synchronized
    fun releaseObservation(owner: Any) {
        observationOwners.remove(owner)
        if (observationOwners.isEmpty()) {
            observationScope?.cancel()
            observationScope = null
        }
    }

    private fun currentOwner() = auth.session.value?.partner?.spotifyId ?: "device"

    fun playsFor(accountId: String): List<ListeningPlay> = history.read(accountId, nowMs())

    suspend fun refresh() = withContext(Dispatchers.IO) {
        mutex.withLock { loadOwner(nowMs()); publishLocal(nowMs()) }
    }

    suspend fun observe(playback: PlaybackState) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val now = nowMs()
            loadOwner(now)
            val event = listOf(playback.sdkObservedAtMs, playback.connected, playback.track?.uri,
                playback.paused, playback.anchor.positionMs)
            if (event == previousEvent) return@withLock
            previousEvent = event
            val sdk = playback.connected && playback.sdkObservedAtMs != null
            if (!sdk) nowPlaying = nowPlaying?.copy(playing = false)
            val observedAt = now - (elapsedMs() - (playback.sdkObservedAtMs ?: 0)).coerceAtLeast(0)
            val track = playback.track?.takeIf { SPOTIFY_TRACK_URI_REGEX.matches(it.uri) }
            track?.imageUrl?.takeIf { sdk && it.startsWith("https://i.scdn.co/image/") }?.let { url ->
                val key = "sdk-art:${track.uri}"
                if (preferences.getString(key, null) != url) preferences.edit {
                    putString(key, url)
                    preferences.all.keys.filter { it.startsWith("sdk-art:") && it != key }
                        .drop(127).forEach { remove(it) }
                }
            }
            val observed = tracker.observe(ListeningObservation(track?.let {
                ListeningPlay(it.uri, it.title.take(200), it.artists.ifEmpty { listOf(it.artist) }
                    .take(20).map { name -> name.take(200) }, observedAt,
                    it.durationMs, album = it.album.take(200))
            }, playback.anchor.positionMs, !playback.paused, sdk,
                playback.sdkObservedAtMs ?: elapsedMs(), observedAt))
            if (pending != null && (observed == null || pending?.playedAtMs != observed.playedAtMs ||
                    pending?.trackUri != observed.trackUri)) persist(now)
            pending = observed
            if (track != null && (sdk || nowPlaying?.trackUri == track.uri)) {
                nowPlaying = LastPlayedTrack(track.uri, track.title, track.artist, track.album,
                    if (sdk) observedAt else now, track.durationMs,
                    playback.anchor.positionMs.coerceIn(0, track.durationMs.coerceAtLeast(0)),
                    sdk && !playback.paused, now)
            }
            if (!sdk || playback.paused || now - lastPersistAt >= 15_000) persist(now)
            publishLocal(now)
        }
    }

    private fun loadOwner(now: Long) {
        val fresh = currentOwner()
        if (owner == fresh) return
        persist(now)
        owner = fresh
        tracker.restore(history.read(fresh, now).lastOrNull {
            it.observedUntilMs?.let { until -> now - until in 0..30_000 } == true
        })
        pending = null
        previousEvent = null
        nowPlaying = null
        lastPersisted = null
        mutableState.value = SdkListeningState(syncedAtMs = history.lastSync(fresh))
    }

    private fun persist(now: Long) {
        val account = owner ?: return
        pending?.takeIf { it != lastPersisted }?.let {
            history.merge(account, listOf(it), now, history.lastSync(account))
            lastPersisted = it
        }
        lastPersistAt = now
    }

    private fun publishLocal(now: Long) {
        val account = owner ?: return
        val accounts = if (account == "device") listOf(account) else Couple.members.map { it.spotifyId }
        val snapshots = accounts.associateWith { history.snapshot(it, now) }
        val own = (snapshots.getValue(account).plays + listOfNotNull(pending))
            .groupBy { it.trackUri to it.playedAtMs }.values.map { group ->
                group.maxBy { it.listenedMs ?: 0 }
            }.sortedBy { it.playedAtMs }
        val histories = if (account == "device") mapOf(account to own) else Couple.members.associate {
            it.spotifyId to if (it.spotifyId == account) own else history.read(it.spotifyId, now)
        }
        val recaps = if (account == "device") emptyMap() else histories.mapValues {
            WeeklyRecap.from(it.value, now)
        }
        val uris = histories.values.flatten().map { it.trackUri }.toSet()
        val artwork = preferences.all.entries.filter { it.key.startsWith("sdk-art:") }
            .mapNotNull { (key, value) -> (value as? String)?.let { key.removePrefix("sdk-art:") to it } }
            .filter { it.first in uris }.toMap()
        mutableState.value = mutableState.value.copy(history = own, recaps = recaps,
            syncedAtMs = history.lastSync(account), localRecap = WeeklyRecap.from(own, now),
            artwork = artwork, ownerId = account, histories = histories)
    }

    /** At most one sync per 30 seconds, persisted across recreation; failures back off for at least a minute. */
    suspend fun sync() = withContext(Dispatchers.IO) {
        val account = auth.session.value?.partner?.spotifyId ?: return@withContext
        if (!cloudMutex.tryLock()) return@withContext
        try {
            val now = nowMs()
            if (now < preferences.getLong("sdk-cloud-retry:$account", 0) ||
                now - preferences.getLong("sdk-cloud-at:$account", 0) < 30_000) return@withContext
            preferences.edit(commit = true) { putLong("sdk-cloud-at:$account", now) }
            mutex.withLock { loadOwner(now); persist(now) }
            val completed = withTimeoutOrNull(15_000) {
                cloud.sync(account, now)
                val current = mutex.withLock { nowPlaying }
                if (current != null) {
                    val fingerprint = "${current.trackUri}:${current.playing}:${current.positionMs / 15_000}"
                    val last = preferences.getString("sdk-now:$account", null)
                    val at = preferences.getLong("sdk-now-at:$account", 0)
                    if (fingerprint != last || (current.playing && now - at >= 60_000)) {
                        cloud.uploadLastPlayed(account, current)
                        preferences.edit { putString("sdk-now:$account", fingerprint); putLong("sdk-now-at:$account", now) }
                    }
                }
                val peers = Couple.members.mapNotNull { member ->
                    cloud.fetchLastPlayed(member.spotifyId)?.let { member.spotifyId to it }
                }.toMap()
                mutex.withLock {
                    if (currentOwner() == account) {
                        publishLocal(now)
                        mutableState.value = mutableState.value.copy(lastPlayed = peers, syncFailed = false)
                    }
                }
                true
            }
            if (completed != true) throw java.io.IOException("SDK cloud synchronization timed out")
        } catch (error: CancellationException) { throw error }
        catch (error: Exception) {
            val wait = ((error as? HttpFailure)?.retryAfter?.toLongOrNull() ?: 60L).coerceIn(60, 86_400)
            preferences.edit { putLong("sdk-cloud-retry:$account", nowMs() + wait * 1000) }
            if (currentOwner() == account) mutableState.value = mutableState.value.copy(syncFailed = true)
        } finally { cloudMutex.unlock() }
    }
}
