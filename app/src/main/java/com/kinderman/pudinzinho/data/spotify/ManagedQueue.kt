package com.kinderman.pudinzinho.data.spotify

import com.kinderman.pudinzinho.core.PlaybackSession
import com.kinderman.pudinzinho.core.QueueEntry
import com.kinderman.pudinzinho.data.auth.SpotifyAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

internal data class QueueSnapshot(
    val owner: String,
    val player: WebPlayback?,
    val live: LiveQueue,
    val playlistId: String?,
    val version: String?,
    val playlist: List<MusicTrack>,
    val cursor: Int?,
) {
    val managed get() = version != null
    val editable get() = live.current != null && live.next.none { it == null } &&
        (!managed || cursor != null)

    fun samePlayback(other: WebPlayback?): Boolean =
        player?.deviceId == other?.deviceId && player?.track?.uri == other?.track?.uri &&
            player?.contextUri == other?.contextUri && player?.shuffle == other?.shuffle &&
            player?.repeatMode == other?.repeatMode

    fun matches(other: LiveQueue): Boolean =
        live.current?.uri == other.current?.uri && live.next.map { it?.uri } == other.next.map { it?.uri }

    fun session(previous: PlaybackSession?, unavailable: String): Pair<PlaybackSession, Map<String, MusicTrack>> {
        val tracks = if (cursor != null) playlist else listOfNotNull(live.current) +
            live.next.mapIndexed { i, song ->
                song ?: MusicTrack("missing:$i", unavailable, "", "", 0L)
            }
        val index = cursor ?: if (live.current == null) -1 else 0
        val same = previous?.takeIf {
            it.contextUri == player?.contextUri && it.entries.map { entry -> entry.uri } == tracks.map { t -> t.uri }
        }
        val entries = same?.entries?.map { if (it.priority) it.copy(priority = false) else it }
            ?: tracks.map { QueueEntry(UUID.randomUUID().toString(), it.uri) }
        val current = entries.getOrNull(index)?.id
        val session = same?.takeIf { it.currentId == current }?.copy(entries = entries) ?: PlaybackSession(
            entries = entries, currentId = current, confirmedRevision = 0,
            source = if (managed) MANAGED_NAME else "Spotify", contextUri = player?.contextUri,
        )
        return session.checkpoint(player?.progressMs ?: 0L, player?.playing != true) to
            tracks.associateBy { it.uri }
    }
}

private const val MANAGED_NAME = "Fila - Pudinzinho"

/** Playlist writes never constitute confirmation of the player's live queue. */
internal class ManagedQueue(
    private val api: SpotifyRepository,
    private val auth: SpotifyAuth,
    private val store: QueueSessionStore,
) {
    private fun verify(owner: String) {
        check(auth.state.value.partner?.spotifyId == owner && auth.state.value.hasToken)
    }

    suspend fun read(owner: String, previous: QueueSnapshot?): QueueSnapshot {
        verify(owner)
        val player = api.playback()
        val live = api.liveQueue()
        check(player?.track?.uri == live.current?.uri)
        val id = withContext(Dispatchers.IO) { store.managedPlaylistId(owner) }
        val active = id != null && player?.contextUri == "spotify:playlist:$id"
        val version = if (active) api.managedVersion(checkNotNull(id), owner) else null
        val tracks = when {
            version == null -> emptyList()
            previous?.version == version && previous.playlistId == id && previous.owner == owner ->
                previous.playlist
            else -> api.managedTracks(checkNotNull(id)).also {
                check(api.managedVersion(id, owner) == version)
            }
        }
        verify(owner)
        val cursor = if (live.current != null && active && !player.shuffle) {
            managedCursor(tracks.map { it.uri }, live.current.uri, live.next.map { it?.uri.orEmpty() })
        } else null
        return QueueSnapshot(owner, player, live, id, version, tracks, cursor)
    }

    suspend fun apply(
        base: QueueSnapshot,
        before: PlaybackSession,
        desired: PlaybackSession,
        activate: Boolean,
        reactivate: Boolean,
    ): String {
        val owner = base.owner
        verify(owner)
        check(auth.hasScope("playlist-modify-private") && auth.hasScope("playlist-read-private"))
        check(base.editable || reactivate)
        check(base.managed || activate)
        val uris = desired.entries.map { it.uri }
        require(uris.isNotEmpty() && uris.all { SPOTIFY_TRACK_URI_REGEX.matches(it) })
        val initial = api.playback()
        check(base.samePlayback(initial) && base.matches(api.liveQueue()))
        if (activate) {
            check(initial?.deviceId != null && auth.hasScope("user-modify-playback-state"))
        }
        verify(owner)
        val storedId = withContext(Dispatchers.IO) { store.managedPlaylistId(owner) }
        check(base.playlistId == null || base.playlistId == storedId)
        verify(owner)
        val id = storedId ?: api.createPrivatePlaylist(MANAGED_NAME).id.also { created ->
            withContext(Dispatchers.IO) { check(store.saveManagedPlaylistId(owner, created)) }
        }
        val version = api.managedVersion(id, owner)
        check(base.version == null || base.version == version)
        verify(owner)
        val expected = if (reactivate) base.playlist.map { it.uri } else uris
        if (!reactivate && (!base.managed || base.playlist.map { it.uri } != uris)) {
            val move = if (base.managed) singleMove(before.entries.map { it.id },
                desired.entries.map { it.id }) else null
            val original = base.playlist.map { it.uri }
            val remove = if (base.managed) removableUris(original, uris) else null
            val insert = if (base.managed) insertedUris(original, uris) else null
            when {
                move != null -> api.moveManagedTrack(id, version, move)
                remove != null -> api.removeManagedTracks(id, version, remove)
                insert != null -> api.insertManagedTracks(id, insert)
                else -> api.replacePlaylistTracks(id, uris) { batch ->
                    verify(owner)
                    if (batch > 0) {
                        check(api.managedTracks(id).map { it.uri } == uris.take(batch * 100))
                        verify(owner)
                    }
                }
            }
        }
        check(api.managedTracks(id).map { it.uri } == expected)
        if (!activate) return id
        val latest = checkNotNull(api.playback())
        check(base.samePlayback(latest))
        val jump = !reactivate && desired.currentId != before.currentId
        val offset = if (reactivate) {
            expected.indices.single { expected[it] == latest.track?.uri }
        } else desired.played.size
        verify(owner)
        api.playContext("spotify:playlist:$id", offset, if (jump) 0L else latest.progressMs,
            checkNotNull(latest.deviceId))
        return id
    }
}
