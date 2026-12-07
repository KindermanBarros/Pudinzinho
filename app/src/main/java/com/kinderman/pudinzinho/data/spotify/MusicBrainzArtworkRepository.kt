package com.kinderman.pudinzinho.data.spotify

import android.content.SharedPreferences
import androidx.core.content.edit
import com.google.gson.JsonParser
import com.kinderman.pudinzinho.data.network.HttpFailure
import com.kinderman.pudinzinho.data.network.awaitText
import com.kinderman.pudinzinho.data.network.identify
import java.security.MessageDigest
import java.text.Normalizer
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** Exact album matches only; a shared cancellable gate spaces every provider metadata request. */
class MusicBrainzArtworkRepository(
    http: OkHttpClient,
    private val preferences: SharedPreferences,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val waitMs: suspend (Long) -> Unit = { delay(it) },
) {
    private val http = http.newBuilder().retryOnConnectionFailure(false).followRedirects(false)
        .followSslRedirects(false).callTimeout(8, java.util.concurrent.TimeUnit.SECONDS).build()

    suspend fun coverUrl(track: MusicTrack): String? = withContext(Dispatchers.IO) {
        val key = albumKey(track) ?: return@withContext null
        gate.withLock {
            val now = nowMs()
            val cached = preferences.getString(key, null)?.let {
                runCatching { JSONObject(it) }.getOrNull()
            }
            if (cached != null && now < cached.optLong("until")) {
                return@withLock imageUrl(cached.optString("url"))
            }
            if (now < preferences.getLong("retry-at", 0)) return@withLock null
            try {
                val artist = track.artists.firstOrNull()?.trim().orEmpty().ifBlank { track.artist.trim() }
                val query = "releasegroup:${quote(track.album.trim())} AND artist:${quote(artist)}"
                val search = "https://musicbrainz.org/ws/2/release-group/".toHttpUrl().newBuilder()
                    .addQueryParameter("query", query).addQueryParameter("fmt", "json")
                    .addQueryParameter("limit", "5").build().toString()
                val groups = JsonParser.parseString(request(search)).asJsonObject
                    .getAsJsonArray("release-groups")?.toList().orEmpty().take(5).mapNotNull { item ->
                        val group = item.asJsonObject
                        val id = group.get("id")?.asString.orEmpty()
                        val sameArtist = group.getAsJsonArray("artist-credit")?.toList().orEmpty().any { credit ->
                            val entry = credit.asJsonObject
                            listOfNotNull(entry.get("name")?.asString,
                                entry.getAsJsonObject("artist")?.get("name")?.asString)
                                .any { normalize(it) == normalize(artist) }
                        }
                        id.takeIf { MBID.matches(it) && sameArtist &&
                            normalize(group.get("title")?.asString.orEmpty()) == normalize(track.album) &&
                            (group.get("score")?.asString?.toIntOrNull() ?: 0) >= 95 }
                    }.distinctBy { it.lowercase(Locale.ROOT) }
                val id = groups.singleOrNull()
                val source = if (id == null) null else {
                    val art = JsonParser.parseString(request("https://coverartarchive.org/release-group/$id"))
                        .asJsonObject.getAsJsonArray("images")?.toList().orEmpty()
                    art.asSequence().filter { it.asJsonObject.get("front")?.asBoolean == true &&
                        it.asJsonObject.get("approved")?.asBoolean == true }.mapNotNull {
                        val sizes = it.asJsonObject.getAsJsonObject("thumbnails") ?: return@mapNotNull null
                        sequenceOf("500", "large", "250", "small")
                            .mapNotNull { size -> imageUrl(sizes.get(size)?.asString) }.firstOrNull()
                    }.firstOrNull()
                }
                save(key, source, nowMs() + if (source == null) DAY_MS else 30 * DAY_MS)
                source
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) {
                if (error is HttpFailure && error.status == 404) save(key, null, nowMs() + DAY_MS)
                else {
                    val now = nowMs()
                    val raw = (error as? HttpFailure)?.retryAfter
                    val server = raw?.toLongOrNull()?.coerceIn(0, 31_536_000)?.let { now + it * 1000 }
                        ?: raw?.let { runCatching { ZonedDateTime.parse(it,
                            DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }.getOrNull() }
                        ?: now
                    preferences.edit(commit = true) { putLong("retry-at", maxOf(now + 60_000, server)) }
                }
                null
            }
        }
    }

    private suspend fun request(url: String): String {
        val now = nowMs()
        val last = preferences.getLong("last-request-at", 0)
        val wait = if (last == 0L) 0 else if (now < last) 1000 else (1000 - (now - last)).coerceAtLeast(0)
        if (wait > 0) waitMs(wait)
        preferences.edit(commit = true) { putLong("last-request-at", nowMs()) }
        return http.newCall(Request.Builder().url(url).identify().header("Accept", "application/json")
            .build()).awaitText(512 * 1024)
    }

    private fun save(key: String, url: String?, until: Long) {
        val entries = preferences.all.filterKeys { it.startsWith("album:") && it != key }
            .entries.sortedBy { (_, value) -> runCatching { JSONObject(value as String)
                .optLong("until") }.getOrDefault(0) }
        preferences.edit(commit = true) {
            entries.take((entries.size - 255).coerceAtLeast(0)).forEach { remove(it.key) }
            putString(key, JSONObject().put("until", until).put("url", url).toString())
        }
    }

    companion object {
        private val gate = Mutex()
        private const val DAY_MS = 86_400_000L
        private val MBID = Regex("[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}")
        private fun normalize(value: String) = Normalizer.normalize(value, Normalizer.Form.NFKD)
            .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        private fun quote(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

        internal fun albumKey(track: MusicTrack): String? {
            val artist = track.artists.firstOrNull()?.trim().orEmpty().ifBlank { track.artist.trim() }
            if (track.album.trim().length !in 1..200 || artist.length !in 1..200) return null
            val album = normalize(track.album)
            val name = normalize(artist)
            if (album.isEmpty() || name.isEmpty()) return null
            val bytes = MessageDigest.getInstance("SHA-256").digest("$album\u0000$name".toByteArray(Charsets.UTF_8))
            return "album:" + bytes.joinToString("") { "%02x".format(Locale.ROOT, it) }
        }

        private fun imageUrl(raw: String?): String? {
            val url = raw?.toHttpUrlOrNull() ?: return null
            if (url.username.isNotEmpty() || url.password.isNotEmpty() || url.port !in listOf(80, 443)) return null
            if (url.host != "coverartarchive.org" && url.host != "archive.org" && !url.host.endsWith(".archive.org")) return null
            return url.newBuilder().scheme("https").port(443).fragment(null).build().toString()
        }
    }
}
