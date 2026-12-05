package com.kinderman.pudinzinho.data.lyrics

import android.content.SharedPreferences
import androidx.core.content.edit
import com.kinderman.pudinzinho.core.LyricsCredit
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.core.LyricsfileParser
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Private, bounded seven-day cache of verified word timing; excluded from Android backups. */
class LyricsCache(private val preferences: SharedPreferences) {
    suspend fun get(track: MusicTrack): LyricsDocument? = withContext(Dispatchers.IO) {
        runCatching {
            val raw = preferences.getString(key(track), null) ?: return@withContext null
            require(raw.length <= 1_100_000)
            val record = JSONObject(raw)
            require(System.currentTimeMillis() - record.getLong("savedAt") in 0L..604_800_000L)
            val file = record.getString("lyricsfile")
            val source = JSONObject(file).getJSONObject("metadata").getJSONObject("source")
            val name = source.getString("name")
            val credit = if (source.has("url") && source.has("contributor_url")) {
                LyricsCredit(name, source.getString("url"), source.getString("contributor"),
                    source.getString("contributor_url"))
            } else null
            LyricsfileParser.parse(file, name).copy(credit = credit)
        }.getOrNull()
    }

    suspend fun put(track: MusicTrack, document: LyricsDocument) = withContext(Dispatchers.IO) {
        if (document.lines.none { it.hasWordTiming }) return@withContext
        runCatching {
            val file = LyricsPublisher.lyricsfile(track, document)
            val value = JSONObject().put("savedAt", System.currentTimeMillis()).put("lyricsfile", file).toString()
            require(value.length <= 1_100_000)
            val key = key(track)
            preferences.edit(commit = true) {
                preferences.all.entries.filter { it.key != key }.sortedByDescending {
                    runCatching { JSONObject(it.value as String).optLong("savedAt") }.getOrDefault(0)
                }.drop(31).forEach { remove(it.key) }
                putString(key, value)
            }
        }
        Unit
    }

    private fun key(track: MusicTrack) = "${track.uri}:${track.durationMs}"
}
