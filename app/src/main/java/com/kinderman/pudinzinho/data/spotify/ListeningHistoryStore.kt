package com.kinderman.pudinzinho.data.spotify

import android.content.SharedPreferences
import androidx.core.content.edit
import com.kinderman.pudinzinho.core.ListeningPlay
import com.kinderman.pudinzinho.core.WeeklyRecap
import org.json.JSONArray
import org.json.JSONObject

/** Account-scoped rolling history; repeated Spotify observations never create additional plays. */
class ListeningHistoryStore(private val preferences: SharedPreferences) {
    fun read(accountId: String, nowMs: Long): List<ListeningPlay> =
        decode(preferences.getString("listening:$accountId", "[]").orEmpty())
            .filter { it.playedAtMs in (nowMs - WeeklyRecap.WINDOW_MS)..nowMs }

    fun merge(
        accountId: String,
        incoming: List<ListeningPlay>,
        nowMs: Long,
        syncedAtMs: Long = nowMs,
    ): List<ListeningPlay> {
        val plays = (read(accountId, nowMs) + incoming)
            .filter { it.playedAtMs in (nowMs - WeeklyRecap.WINDOW_MS)..nowMs }
            .distinctBy { it.trackUri to it.playedAtMs }.sortedBy { it.playedAtMs }.takeLast(10_000)
        preferences.edit {
            putString("listening:$accountId", encode(plays))
            putLong("listening-sync:$accountId", syncedAtMs)
        }
        return plays
    }

    fun lastSync(accountId: String) = preferences.getLong("listening-sync:$accountId", 0L)

    companion object {
        fun encode(plays: List<ListeningPlay>): String = JSONArray().apply {
            plays.forEach { play -> put(JSONObject().put("uri", play.trackUri)
                .put("title", play.title).put("artists", JSONArray(play.artists))
                .put("at", play.playedAtMs).put("duration", play.durationMs)) }
        }.toString()

        fun decode(json: String): List<ListeningPlay> = runCatching {
            val array = JSONArray(json)
            (0 until array.length().coerceAtMost(10_000)).mapNotNull { index ->
                runCatching {
                    val item = array.getJSONObject(index)
                    val artists = item.getJSONArray("artists")
                    ListeningPlay(item.getString("uri"), item.getString("title"),
                        (0 until artists.length()).map { artists.getString(it) },
                        item.getLong("at"), item.getLong("duration"))
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }
}
