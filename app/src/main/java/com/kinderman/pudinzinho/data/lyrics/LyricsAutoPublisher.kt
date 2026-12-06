package com.kinderman.pudinzinho.data.lyrics

import android.content.SharedPreferences
import androidx.core.content.edit
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.data.spotify.SPOTIFY_TRACK_URI_REGEX
import com.kinderman.pudinzinho.data.network.HttpFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.security.MessageDigest

/** Publishes authorized timing upgrades independently of playback, with a persistent deduplication ledger. */
class LyricsAutoPublisher(
    private val publisher: LyricsPublisher,
    private val lrclib: LrclibProvider,
    private val preferences: SharedPreferences,
    private val gate: LyricsPublicationGate,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()

    suspend fun publishIfNeeded(track: MusicTrack, document: LyricsDocument) {
        if (document.source == "LRCLIB" || document.instrumental ||
            document.lines.none { it.text.isNotBlank() } || !SPOTIFY_TRACK_URI_REGEX.matches(track.uri)
        ) return
        mutex.withLock {
            val key = hash("${track.uri}:${track.durationMs}")
            val vocals = document.lines.filter { it.text.isNotBlank() }
            val fingerprint = hash("${track.title}:${track.artist}:${track.album}:${document.plainText}:$vocals")
            if (preferences.getString("published:$key", null) == fingerprint) return
            val now = nowMs()
            if (preferences.contains("attempt:$key") &&
                now - preferences.getLong("attempt:$key", 0) in 0L..300_000L
            ) return
            preferences.edit(commit = true) {
                putLong("attempt:$key", now)
                preferences.all.filterKeys { it.startsWith("attempt:") && it != "attempt:$key" }.entries
                    .sortedByDescending { it.value as? Long ?: 0L }.drop(127).forEach {
                        remove(it.key)
                        remove(it.key.replace("attempt:", "published:"))
                    }
            }
            try {
                val existing = withTimeout(6000) { lrclib.find(track) }
                if (quality(existing) < quality(document)) {
                    val claim = withTimeout(6000) { gate.reserve(track, fingerprint) } ?: return
                    try {
                        publisher.publish(track, document)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        val retry = (error as? HttpFailure)?.takeIf { it.status == 429 }
                            ?.retryAfter?.toLongOrNull() ?: if (error is HttpFailure && error.status == 429) 300L else null
                        withTimeout(6000) { gate.finish(claim, false, retry) }
                        return
                    }
                    withTimeout(6000) { gate.finish(claim, true) }
                }
                preferences.edit(commit = true) {
                    putString("published:$key", fingerprint)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // A later lookup may retry; publishing never changes the displayed lyrics.
            }
        }
    }

    private fun quality(document: LyricsDocument?): Int = when {
        document == null -> 0
        document.lines.any { it.hasWordTiming } -> 3
        document.lines.any { it.text.isNotBlank() } -> 2
        else -> 1
    }

    private fun hash(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}
