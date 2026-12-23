package com.kinderman.pudinzinho.data.spotify

import kotlinx.coroutines.sync.withLock

import android.os.SystemClock
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.Partner
import com.kinderman.pudinzinho.core.ListeningPlay
import com.kinderman.pudinzinho.data.auth.SpotifyAuth
import com.kinderman.pudinzinho.data.network.HttpFailure
import com.kinderman.pudinzinho.data.network.awaitText
import com.kinderman.pudinzinho.data.network.identify
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

internal data class LiveQueue(val current: MusicTrack?, val next: List<MusicTrack?>)

class SpotifyRepository(
    private val auth: SpotifyAuth,
    private val http: OkHttpClient,
    private val elapsedRealtime: () -> Long = SystemClock::elapsedRealtime,
) {
    private var retryAtMs = 0L
    private var rateLimitFailure: HttpFailure? = null
    private var consecutiveRateLimits = 0
    private val concurrencyCap = kotlinx.coroutines.sync.Semaphore(2)
    private val responseCache = LinkedHashMap<String, Pair<Long, String>>(64, 0.75f, true)
    private val playbackMutex = kotlinx.coroutines.sync.Mutex()
    private var lastPlaybackAtMs = Long.MIN_VALUE
    private var cachedPlayback: WebPlayback? = null

    /** Spotify exposes a bounded recent history; callers retain observations across refreshes. */
    suspend fun recentListeningHistory(afterMs: Long): List<ListeningPlay> {
        val items = get("me/player/recently-played", mapOf(
            "limit" to "50", "after" to afterMs.coerceAtLeast(0).toString(),
        )).optJSONArray("items") ?: return emptyList()
        return (0 until items.length().coerceAtMost(50)).mapNotNull { index ->
            val item = items.optJSONObject(index) ?: return@mapNotNull null
            val rawTrack = item.optJSONObject("track") ?: return@mapNotNull null
            val track = parseTrack(rawTrack) ?: return@mapNotNull null
            val playedAt = runCatching { java.time.Instant.parse(item.getString("played_at")).toEpochMilli() }
                .getOrNull() ?: return@mapNotNull null
            val artists = rawTrack.optJSONArray("artists")
            ListeningPlay(track.uri, track.title, (0 until (artists?.length() ?: 0)).mapNotNull {
                artists?.optJSONObject(it)?.optString("name")?.takeIf(String::isNotBlank)
            }, playedAt, track.durationMs, album = track.album,
                imageUrl = track.imageUrl?.takeIf { it.startsWith("https://i.scdn.co/image/") })
        }
    }

    suspend fun playback(force: Boolean = true): WebPlayback? = playbackMutex.withLock {
        val startedMs = elapsedRealtime()
        if (!force && lastPlaybackAtMs != Long.MIN_VALUE && startedMs - lastPlaybackAtMs < 2_000L) {
            return@withLock cachedPlayback
        }
        val fresh = try {
            parsePlayback(getOptional("me/player"), startedMs)
        } catch (e: HttpFailure) {
            if (e.status != 403 || !auth.hasScope("user-read-currently-playing")) throw e
            currentlyPlaying()
        }
        lastPlaybackAtMs = elapsedRealtime()
        cachedPlayback = fresh
        fresh
    }

    suspend fun track(uri: String): MusicTrack? {
        if (!SPOTIFY_TRACK_URI_REGEX.matches(uri)) return null
        val id = uri.removePrefix("spotify:track:")
        return getOptional("tracks/$id")?.let(::parseTrack)
    }

    suspend fun currentlyPlaying(): WebPlayback? {
        val startedMs = elapsedRealtime()
        return parsePlayback(getOptional("me/player/currently-playing"), startedMs)
    }

    private fun parsePlayback(item: JSONObject?, startedMs: Long): WebPlayback? = item?.let {
        val arrivedMs = elapsedRealtime()
        val rttHalfMs = ((arrivedMs - startedMs) / 2L).coerceIn(0L, 1_500L)
        val device = it.optJSONObject("device")
        val disallows = it.optJSONObject("actions")?.optJSONObject("disallows")
        val track = it.optJSONObject("item")?.let(::parseTrack)
        val playing = it.optBoolean("is_playing")
        val rawProgress = it.optLong("progress_ms", 0).coerceAtLeast(0)
        val adjustedProgress = if (playing) {
            (rawProgress + rttHalfMs).let { p -> if (track != null && track.durationMs > 0) p.coerceAtMost(track.durationMs) else p }
        } else rawProgress
        WebPlayback(
            track = track,
            playing = playing,
            progressMs = adjustedProgress,
            deviceName = device?.optString("name")?.takeIf(String::isNotBlank),
            observedAtMs = arrivedMs,
            canSeek = disallows?.optBoolean("seeking") != true,
            canSkipNext = disallows?.optBoolean("skipping_next") != true,
            canSkipPrevious = disallows?.optBoolean("skipping_prev") != true,
            deviceId = device?.optString("id")?.takeIf(String::isNotBlank),
            contextUri = it.optJSONObject("context")?.optString("uri")?.takeIf(String::isNotBlank),
            shuffle = it.optBoolean("shuffle_state"),
            repeatMode = it.optString("repeat_state", "off"),
        )
    }

    suspend fun play(uri: String, preferredDeviceId: String? = null) =
        startPlayback(uri, preferredDeviceId, null)

    suspend fun playFromPosition(uri: String, startMs: Long, preferredDeviceId: String? = null) {
        require(SPOTIFY_TRACK_URI_REGEX.matches(uri) && startMs >= 0)
        startPlayback(uri, preferredDeviceId, startMs)
    }

    suspend fun playPlaylistTrack(playlistUri: String, index: Int, deviceId: String? = null) {
        require(playlistUri.startsWith("spotify:playlist:") && index >= 0)
        startPlayback(playlistUri, deviceId, null, index)
    }

    suspend fun playContext(
        contextUri: String,
        offsetPosition: Int? = null,
        startMs: Long = 0,
        deviceId: String? = null,
    ) {
        require(contextUri.startsWith("spotify:") && !contextUri.startsWith("spotify:track:"))
        require(offsetPosition == null || offsetPosition >= 0)
        require(startMs >= 0)
        startPlayback(contextUri, deviceId, startMs, offsetPosition)
    }

    private suspend fun startPlayback(uri: String, preferredDeviceId: String?, startMs: Long?, index: Int? = null) {
        val payload = JSONObject().apply {
            if (uri.startsWith("spotify:track:")) put("uris", JSONArray().put(uri))
            else put("context_uri", uri)
            startMs?.let { put("position_ms", it) }
            index?.let { put("offset", JSONObject().put("position", it)) }
        }
        val body = payload.toString().toRequestBody(JSON_MEDIA)
        val params = preferredDeviceId?.let { mapOf("device_id" to it) }.orEmpty()
        try {
            send("PUT", "me/player/play", params, body)
        } catch (e: HttpFailure) {
            if (e.status != 404 || preferredDeviceId != null) throw mapPlaybackError(e)
            val fallbackDevice = availableDeviceId()
                ?: throw IllegalStateException("Abra o Spotify em algum aparelho para iniciar a reprodução.", e)
            try {
                send("PUT", "me/player/play", mapOf("device_id" to fallbackDevice), body)
            } catch (retryError: HttpFailure) {
                throw mapPlaybackError(retryError)
            }
        }
    }

    suspend fun addToQueue(uri: String, deviceId: String? = null) {
        require(SPOTIFY_TRACK_URI_REGEX.matches(uri))
        control(
            "POST",
            "me/player/queue",
            buildMap {
                put("uri", uri)
                deviceId?.let { put("device_id", it) }
            },
            EMPTY_BODY,
        )
    }

    internal suspend fun liveQueue(): LiveQueue {
        val data = checkNotNull(getOptional("me/player/queue"))
        val items = data.getJSONArray("queue")
        require(items.length() < 10_000 && data.has("currently_playing"))
        return LiveQueue(
            data.optJSONObject("currently_playing")?.let(::parseTrack),
            List(items.length()) { items.optJSONObject(it)?.let(::parseTrack) },
        )
    }

    /** Never use the library cache for ownership or concurrency checks. */
    internal suspend fun managedVersion(id: String, owner: String): String {
        require(PLAYLIST_ID_REGEX.matches(id))
        val data = JSONObject(checkNotNull(send("GET", "playlists/$id",
            mapOf("fields" to "id,owner(id),public,collaborative,snapshot_id"))))
        check(data.getString("id") == id && data.getJSONObject("owner").getString("id") == owner)
        check(!data.getBoolean("public") && !data.optBoolean("collaborative"))
        return data.getString("snapshot_id").also { check(it.isNotBlank() && it != "null") }
    }

    internal suspend fun managedTracks(id: String): List<MusicTrack> {
        require(PLAYLIST_ID_REGEX.matches(id))
        val tracks = mutableListOf<MusicTrack>()
        do {
            val page = JSONObject(checkNotNull(send("GET", "playlists/$id/items",
                mapOf("offset" to tracks.size.toString(), "limit" to "50"))))
            val items = page.getJSONArray("items")
            val total = page.getInt("total")
            check(total in 0..10_000 && tracks.size + items.length() <= total)
            repeat(items.length()) { index ->
                val row = items.getJSONObject(index)
                val song = row.optJSONObject("item") ?: row.getJSONObject("track")
                tracks += checkNotNull(parseTrack(song))
            }
            if (tracks.size == total) return tracks
            check(items.length() > 0)
        } while (true)
    }

    internal suspend fun removeManagedTracks(id: String, version: String, uris: List<String>) {
        require(PLAYLIST_ID_REGEX.matches(id) && uris.size in 1..100)
        val items = JSONArray(uris.map { JSONObject().put("uri", it) })
        val body = JSONObject().put("snapshot_id", version).put("items", items)
        send("DELETE", "playlists/$id/items", body = body.toString().toRequestBody(JSON_MEDIA))
        synchronized(responseCache) { responseCache.clear() }
    }

    internal suspend fun insertManagedTracks(id: String, insertion: Pair<Int, List<String>>) {
        require(PLAYLIST_ID_REGEX.matches(id) && insertion.second.size in 1..100)
        val body = JSONObject().put("position", insertion.first).put("uris", JSONArray(insertion.second))
        send("POST", "playlists/$id/items", body = body.toString().toRequestBody(JSON_MEDIA))
        synchronized(responseCache) { responseCache.clear() }
    }

    internal suspend fun moveManagedTrack(id: String, version: String, move: Pair<Int, Int>) {
        require(PLAYLIST_ID_REGEX.matches(id))
        val body = JSONObject().put("snapshot_id", version).put("range_start", move.first)
            .put("insert_before", move.second).put("range_length", 1)
        send("PUT", "playlists/$id/items", body = body.toString().toRequestBody(JSON_MEDIA))
        synchronized(responseCache) { responseCache.clear() }
    }

    /** Keep unrecognized queue items visible to order checks, even if the UI cannot render them. */
    internal suspend fun observedQueueUris(): List<String?>? {
        val items = getOptional("me/player/queue")?.optJSONArray("queue") ?: return null
        return List(items.length()) { index ->
            items.optJSONObject(index)?.optString("uri")?.takeIf(String::isNotBlank)
        }
    }

    /** Start a new ordered playback context; Spotify has no native queue reorder endpoint. */
    suspend fun playSequence(uris: List<String>, deviceId: String? = null, startMs: Long = 0) {
        require(uris.isNotEmpty() && uris.size <= MAX_PLAYBACK_SEQUENCE &&
            uris.all { SPOTIFY_TRACK_URI_REGEX.matches(it) })
        require(startMs >= 0)
        val body = JSONObject().put("uris", JSONArray(uris)).put("position_ms", startMs)
            .toString().toRequestBody(JSON_MEDIA)
        control("PUT", "me/player/play", deviceId?.let { mapOf("device_id" to it) }.orEmpty(), body)
    }

    suspend fun createPrivatePlaylist(name: String, description: String = ""): MusicPlaylist {
        require(name.isNotBlank() && name.length <= 100)
        val body = JSONObject()
            .put("name", name)
            .put("public", false)
            .put("description", description)
            .toString().toRequestBody(JSON_MEDIA)
        val created = JSONObject(send("POST", "me/playlists", body = body) ?: "{}")
        return MusicPlaylist(
            id = created.getString("id"),
            uri = created.getString("uri"),
            name = created.optString("name", name),
            imageUrl = created.optJSONArray("images")?.optJSONObject(0)?.optString("url"),
            collaborative = created.optBoolean("collaborative"),
            owner = created.optJSONObject("owner")?.optString("display_name").orEmpty(),
        )
    }

    /** Replace all items in an owned playlist using documented 100-URI batches. */
    suspend fun replacePlaylistTracks(
        playlistId: String,
        uris: List<String>,
        beforeBatch: suspend (Int) -> Unit = {},
    ) {
        require(PLAYLIST_ID_REGEX.matches(playlistId))
        require(uris.all { SPOTIFY_TRACK_URI_REGEX.matches(it) })
        val chunks = if (uris.isEmpty()) listOf(emptyList()) else uris.chunked(100)
        chunks.forEachIndexed { index, batch ->
            beforeBatch(index)
            val body = JSONObject().put("uris", JSONArray(batch)).toString().toRequestBody(JSON_MEDIA)
            send(if (index == 0) "PUT" else "POST", "playlists/$playlistId/items", body = body)
            synchronized(responseCache) { responseCache.clear() }
        }
    }

    /** Materialize playlist or album tracks for automatic queue hydration, bounded to [limit]. */
    suspend fun contextTracks(contextUri: String, limit: Int = 500): Pair<String?, List<MusicTrack>>? {
        require(limit in 1..10_000)
        if (contextUri.startsWith("spotify:playlist:")) {
            val playlistId = contextUri.removePrefix("spotify:playlist:")
            if (!PLAYLIST_ID_REGEX.matches(playlistId)) return null
            val result = mutableListOf<MusicTrack>()
            var cursor: String? = null
            val seen = mutableSetOf<String>()
            while (result.size < limit) {
                val page = tracks(MusicCollection.Playlist, cursor, playlistId = playlistId)
                result += page.tracks
                cursor = page.nextCursor
                if (cursor == null || !seen.add(cursor)) break
            }
            return null to result.take(limit)
        }
        if (contextUri.startsWith("spotify:album:")) {
            val albumId = contextUri.removePrefix("spotify:album:")
            if (!PLAYLIST_ID_REGEX.matches(albumId)) return null
            val album = getOptional("albums/$albumId") ?: return null
            val albumName = album.optString("name").takeIf(String::isNotBlank)
            val imageUrl = album.optJSONArray("images")?.optJSONObject(0)?.optString("url")
            val result = mutableListOf<MusicTrack>()
            var page = album.optJSONObject("tracks")
            var offset = 0
            while (page != null && result.size < limit) {
                val items = page.optJSONArray("items")?.objects().orEmpty()
                result += items.mapNotNull { parseSimplifiedTrack(it, albumName.orEmpty(), imageUrl) }
                if (page.isNull("next") || items.isEmpty()) break
                offset += items.size
                page = getOptional("albums/$albumId/tracks", mapOf("limit" to "50", "offset" to offset.toString()))
            }
            return albumName to result.take(limit)
        }
        return null
    }

    suspend fun allSavedTracks(): List<MusicTrack> {
        val result = mutableListOf<MusicTrack>()
        var cursor: String? = null
        val seen = mutableSetOf<String>()
        do {
            val page = tracks(MusicCollection.Saved, cursor)
            result += page.tracks
            cursor = page.nextCursor
        } while (cursor != null && seen.add(cursor))
        return result.distinctBy { it.uri }
    }

    suspend fun pause(deviceId: String? = null) = control(
        "PUT",
        "me/player/pause",
        deviceId?.let { mapOf("device_id" to it) }.orEmpty(),
        EMPTY_BODY,
    )

    suspend fun resume(deviceId: String? = null) = control(
        "PUT",
        "me/player/play",
        deviceId?.let { mapOf("device_id" to it) }.orEmpty(),
        EMPTY_BODY,
    )

    suspend fun next(deviceId: String? = null) = control(
        "POST",
        "me/player/next",
        deviceId?.let { mapOf("device_id" to it) }.orEmpty(),
        EMPTY_BODY,
    )

    suspend fun previous(deviceId: String? = null) = control(
        "POST",
        "me/player/previous",
        deviceId?.let { mapOf("device_id" to it) }.orEmpty(),
        EMPTY_BODY,
    )

    suspend fun seek(positionMs: Long, deviceId: String? = null) {
        val params = buildMap {
            put("position_ms", positionMs.coerceAtLeast(0).toString())
            deviceId?.let { put("device_id", it) }
        }
        control("PUT", "me/player/seek", params, EMPTY_BODY)
    }

    private suspend fun control(method: String, path: String, params: Map<String, String>, body: RequestBody) {
        try {
            send(method, path, params, body)
        } catch (e: HttpFailure) {
            throw mapPlaybackError(e)
        }
    }

    private suspend fun availableDeviceId(): String? {
        if (!auth.hasScope("user-read-playback-state")) return null
        val devices = getOptional("me/player/devices")?.optJSONArray("devices")?.objects().orEmpty()
        val chosen = devices.firstOrNull { it.optBoolean("is_active") && !it.optBoolean("is_restricted") }
            ?: devices.firstOrNull { !it.optBoolean("is_restricted") }
        return chosen?.optString("id")?.takeIf(String::isNotBlank)
    }

    private fun mapPlaybackError(e: HttpFailure): Exception = when (e.status) {
        404 -> IllegalStateException("Abra o Spotify em algum aparelho para controlar a reprodução.", e)
        403 -> IllegalStateException(
            if (!auth.hasScope("user-modify-playback-state"))
                "Atualize o acesso ao Spotify nas configurações para controlar a reprodução."
            else "O Spotify recusou o comando de reprodução nesta conta ou aparelho.",
            e,
        )
        else -> e
    }

    suspend fun tracks(
        source: MusicCollection,
        cursor: String? = null,
        query: String = "",
        playlistId: String? = null,
    ): TrackPage {
        val offset = cursor?.toLongOrNull()?.coerceAtLeast(0) ?: 0L
        val parameters = mutableMapOf("limit" to if (source == MusicCollection.Search) "10" else "50")
        val path = when (source) {
            MusicCollection.Search -> {
                parameters["q"] = query
                parameters["type"] = "track"
                "search"
            }
            MusicCollection.Saved -> "me/tracks"
            MusicCollection.Top -> {
                parameters["time_range"] = "medium_term"
                "me/top/tracks"
            }
            MusicCollection.Recent -> "me/player/recently-played"
            MusicCollection.Queue -> "me/player/queue"
            MusicCollection.Playlist -> {
                require(playlistId?.matches(Regex("[A-Za-z0-9]{22}")) == true) { "Playlist inválida." }
                "playlists/$playlistId/items"
            }
        }
        if (source == MusicCollection.Recent) {
            if (cursor != null) parameters["before"] = offset.toString()
        } else if (source == MusicCollection.Queue) {
            parameters.clear()
        } else {
            parameters["offset"] = offset.toString()
        }
        val response = get(path, parameters)
        val page = if (source == MusicCollection.Search) response.getJSONObject("tracks") else response
        val items = page.optJSONArray(if (source == MusicCollection.Queue) "queue" else "items") ?: JSONArray()
        val tracks = items.objects().mapNotNull { item ->
            val track = when (source) {
                MusicCollection.Saved, MusicCollection.Recent -> item.optJSONObject("track") ?: item.optJSONObject("item")
                MusicCollection.Playlist -> item.optJSONObject("item") ?: item.optJSONObject("track")
                else -> item
            }
            track?.let(::parseTrack)
        }
        val next = when {
            source == MusicCollection.Queue || page.isNull("next") || items.length() == 0 -> null
            source == MusicCollection.Recent -> page.optJSONObject("cursors")?.optString("before")
                ?.takeIf { it.toLongOrNull() != null && it != cursor }
            else -> (offset + items.length()).toString()
        }
        return TrackPage(tracks, next)
    }

    suspend fun currentPartner(): Partner {
        val profile = try {
            get("me")
        } catch (e: HttpFailure) {
            if (e.status == 429) throw e
            val guidance = if (e.status == 403)
                "Conecte novamente para autorizar o acesso ao perfil e confira se sua conta está autorizada no aplicativo Spotify."
            else "Tente conectar novamente."
            throw IllegalStateException("Não foi possível identificar sua conta Spotify (perfil, HTTP ${e.status}). $guidance", e)
        }
        val partner = Couple.identify(profile.getString("id")) ?: run {
            auth.logout()
            error("Este Pudinzinho é exclusivo para Kinderman e Lyndsay. Conecte uma das duas contas.")
        }
        auth.rememberPartner(partner)
        return partner
    }

    suspend fun search(query: String): List<MusicTrack> =
        tracks(MusicCollection.Search, query = query).tracks

    suspend fun searchCatalogue(query: String): CatalogueSearchResult {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return CatalogueSearchResult()
        val response = get(
            "search",
            mapOf("q" to trimmed, "type" to "track,album,artist", "limit" to "10"),
        )
        val trackPage = response.optJSONObject("tracks")
        val tracks = trackPage?.optJSONArray("items")?.objects().orEmpty().mapNotNull(::parseTrack)
        val nextTrackCursor = if (trackPage != null && !trackPage.isNull("next") && tracks.isNotEmpty()) {
            tracks.size.toString()
        } else null
        val albums = response.optJSONObject("albums")?.optJSONArray("items")?.objects().orEmpty()
            .mapNotNull(::parseAlbum)
        val artists = response.optJSONObject("artists")?.optJSONArray("items")?.objects().orEmpty()
            .mapNotNull(::parseArtist)
        return CatalogueSearchResult(tracks, albums, artists, nextTrackCursor)
    }

    suspend fun savedAlbums(limit: Int = 50): List<MusicAlbum> {
        val page = get("me/albums", mapOf("limit" to limit.coerceIn(1, 50).toString()))
        return page.optJSONArray("items")?.objects().orEmpty()
            .mapNotNull { it.optJSONObject("album")?.let(::parseAlbum) }
    }

    suspend fun followedArtists(limit: Int = 50): List<MusicArtist> {
        val page = get("me/following", mapOf("type" to "artist", "limit" to limit.coerceIn(1, 50).toString()))
        return page.optJSONObject("artists")?.optJSONArray("items")?.objects().orEmpty()
            .mapNotNull(::parseArtist)
    }

    suspend fun artistTopTracks(artistId: String): List<MusicTrack> {
        require(PLAYLIST_ID_REGEX.matches(artistId)) { "Artista inválido." }
        val response = get("artists/$artistId/top-tracks")
        return response.optJSONArray("tracks")?.objects().orEmpty().mapNotNull(::parseTrack)
    }

    suspend fun playlists(): List<MusicPlaylist> {
        val result = mutableListOf<MusicPlaylist>()
        var offset = 0
        while (true) {
            val page = get("me/playlists", mapOf("limit" to "50", "offset" to offset.toString()))
            val items = page.getJSONArray("items").objects()
            result += items.map { item ->
                MusicPlaylist(
                    item.getString("id"),
                    item.getString("uri"),
                    item.getString("name"),
                    item.optJSONArray("images")?.optJSONObject(0)?.optString("url"),
                    item.optBoolean("collaborative"),
                    item.optJSONObject("owner")?.optString("display_name").orEmpty(),
                )
            }
            if (page.isNull("next") || items.isEmpty()) break
            offset += items.size
        }
        return result.distinctBy { it.id }
    }

    private suspend fun get(path: String, parameters: Map<String, String> = emptyMap()): JSONObject =
        getOptional(path, parameters) ?: JSONObject()

    private suspend fun getOptional(path: String, parameters: Map<String, String> = emptyMap()): JSONObject? {
        val cacheable = !path.startsWith("me/player")
        val cacheKey = if (cacheable) "$path?${parameters.entries.sortedBy { it.key }.joinToString("&") { "${it.key}=${it.value}" }}" else null
        if (cacheKey != null) {
            val now = elapsedRealtime()
            synchronized(responseCache) {
                responseCache[cacheKey]?.let { (cachedAt, payload) ->
                    if (now - cachedAt < 120_000L) return JSONObject(payload)
                }
            }
        }
        val text = send("GET", path, parameters, null) ?: return null
        if (cacheKey != null) {
            synchronized(responseCache) {
                if (responseCache.size >= 64) responseCache.remove(responseCache.keys.first())
                responseCache[cacheKey] = elapsedRealtime() to text
            }
        }
        return JSONObject(text)
    }

    private suspend fun send(
        method: String,
        path: String,
        parameters: Map<String, String> = emptyMap(),
        body: RequestBody? = null,
    ): String? {
        fun checkRateLimit() {
            val remainingMs = retryAtMs - elapsedRealtime()
            if (remainingMs > 0) throw HttpFailure(
                429, ((remainingMs + 999) / 1000).toString(), rateLimitFailure?.reason,
            )
        }
        checkRateLimit()

        val url = "https://api.spotify.com/v1/$path".toHttpUrl().newBuilder().apply {
            parameters.forEach { (key, value) -> addQueryParameter(key, value) }
        }.build()
        suspend fun request(token: String) = http.newCall(
            Request.Builder().url(url).method(method, body)
                .header("Authorization", "Bearer $token").identify().build()
        ).awaitText()
        concurrencyCap.acquire()
        try {
            checkRateLimit()
        } catch (e: HttpFailure) {
            concurrencyCap.release()
            throw e
        }
        val response = try {
            try {
                request(auth.accessToken())
            } catch (e: HttpFailure) {
                if (e.status != 401) throw e
                request(auth.accessToken(forceRefresh = true))
            }
        } catch (e: HttpFailure) {
            if (e.status == 429) {
                rateLimitFailure = e
                val retryAfterMs = (e.retryAfter?.toLongOrNull() ?: 30L).coerceIn(1, 86_400) * 1000L
                val backoffMs = (30_000L shl consecutiveRateLimits.coerceAtMost(4)).coerceAtMost(300_000L)
                consecutiveRateLimits++
                retryAtMs = elapsedRealtime() + maxOf(retryAfterMs, backoffMs)
            }
            throw e
        } finally {
            concurrencyCap.release()
        }
        consecutiveRateLimits = 0
        rateLimitFailure = null
        return response.takeIf { it.isNotBlank() }
    }

    private fun parseTrack(item: JSONObject): MusicTrack? {
        if (item.optString("type", "track") != "track" || item.optBoolean("is_local") ||
            (item.has("is_playable") && !item.optBoolean("is_playable"))
        ) return null
        val uri = item.optString("uri").takeIf { it.startsWith("spotify:track:") } ?: return null
        val album = item.optJSONObject("album") ?: return null
        val artistsArray = (item.optJSONArray("artists") ?: JSONArray()).objects()
        return MusicTrack(
            uri = uri,
            title = item.optString("name"),
            artist = artistsArray.joinToString(", ") { it.getString("name") },
            album = album.optString("name"),
            durationMs = item.optLong("duration_ms").coerceAtLeast(0),
            imageUrl = album.optJSONArray("images")?.optJSONObject(0)?.optString("url"),
            artists = artistsArray.map { it.getString("name") },
            albumId = album.optString("id").takeIf { PLAYLIST_ID_REGEX.matches(it) },
            artistId = artistsArray.firstOrNull()?.optString("id")?.takeIf { PLAYLIST_ID_REGEX.matches(it) },
        )
    }

    private fun parseSimplifiedTrack(item: JSONObject, albumName: String, imageUrl: String?): MusicTrack? {
        if (item.optString("type", "track") != "track" || item.optBoolean("is_local") ||
            (item.has("is_playable") && !item.optBoolean("is_playable"))
        ) return null
        val uri = item.optString("uri").takeIf { it.startsWith("spotify:track:") } ?: return null
        return MusicTrack(
            uri = uri,
            title = item.optString("name"),
            artist = (item.optJSONArray("artists") ?: JSONArray()).objects().joinToString(", ") { it.getString("name") },
            album = albumName,
            durationMs = item.optLong("duration_ms").coerceAtLeast(0),
            imageUrl = imageUrl,
        )
    }

    private fun parseAlbum(item: JSONObject): MusicAlbum? {
        val id = item.optString("id").takeIf { PLAYLIST_ID_REGEX.matches(it) } ?: return null
        val uri = item.optString("uri").takeIf { it.startsWith("spotify:album:") } ?: return null
        return MusicAlbum(
            id = id,
            uri = uri,
            name = item.optString("name"),
            artist = (item.optJSONArray("artists") ?: JSONArray()).objects().joinToString(", ") { it.optString("name") },
            imageUrl = item.optJSONArray("images")?.optJSONObject(0)?.optString("url"),
            totalTracks = item.optInt("total_tracks", 0).coerceAtLeast(0),
        )
    }

    private fun parseArtist(item: JSONObject): MusicArtist? {
        val id = item.optString("id").takeIf { PLAYLIST_ID_REGEX.matches(it) } ?: return null
        val uri = item.optString("uri").takeIf { it.startsWith("spotify:artist:") } ?: return null
        return MusicArtist(
            id = id,
            uri = uri,
            name = item.optString("name"),
            imageUrl = item.optJSONArray("images")?.optJSONObject(0)?.optString("url"),
        )
    }

    private companion object {
        val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        val EMPTY_BODY = ByteArray(0).toRequestBody(null)
        val PLAYLIST_ID_REGEX = Regex("[A-Za-z0-9]{22}")
    }
}

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
