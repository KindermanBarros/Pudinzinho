package com.kinderman.pudinzinho.data.spotify

import android.content.SharedPreferences
import androidx.core.content.edit
import com.kinderman.pudinzinho.core.ListeningPlay
import com.kinderman.pudinzinho.core.WeeklyRecap
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

private val ListeningCalendarZone = ZoneId.of("America/La_Paz")

internal fun listeningCalendarTime(epochMs: Long): ZonedDateTime =
    Instant.ofEpochMilli(epochMs).atZone(ListeningCalendarZone)

internal data class ListeningHistorySnapshot(
    val plays: List<ListeningPlay>,
    val observedMsByDay: Map<LocalDate, Long>,
    val comparisonPlays: List<ListeningPlay>,
    val comparisonAvailableFromMs: Long,
)

/** Account-scoped rolling history; repeated Spotify observations never create additional plays. */
class ListeningHistoryStore(
    private val preferences: SharedPreferences,
    private val keepDailyTotals: Boolean = false,
) {
    fun read(accountId: String, nowMs: Long): List<ListeningPlay> =
        savedPlays(accountId)
            .filter { it.playedAtMs in (nowMs - WeeklyRecap.WINDOW_MS)..nowMs }

    @Synchronized
    internal fun snapshot(accountId: String, nowMs: Long): ListeningHistorySnapshot {
        val saved = savedPlays(accountId).filter { it.playedAtMs <= nowMs }
        val totals = if (keepDailyTotals) dailyTotals(accountId, saved, nowMs) else emptyMap()
        val syncCutoff = nowMs - WeeklyRecap.WINDOW_MS
        val historyStartKey = "listening-comparison-start:$accountId"
        val availableFrom = preferences.getLong(historyStartKey, syncCutoff)
        if (keepDailyTotals && !preferences.contains(historyStartKey)) {
            preferences.edit { putLong(historyStartKey, availableFrom) }
        }
        return ListeningHistorySnapshot(
            saved.filter { it.playedAtMs >= syncCutoff },
            totals,
            saved.filter { it.playedAtMs >= syncCutoff - WeeklyRecap.WINDOW_MS },
            maxOf(availableFrom, syncCutoff - WeeklyRecap.WINDOW_MS),
        )
    }

    @Synchronized
    fun merge(
        accountId: String,
        incoming: List<ListeningPlay>,
        nowMs: Long,
        syncedAtMs: Long = nowMs,
    ): List<ListeningPlay> {
        val saved = savedPlays(accountId)
        val cutoff = nowMs - WeeklyRecap.WINDOW_MS
        val retentionCutoff = if (keepDailyTotals) cutoff - WeeklyRecap.WINDOW_MS else cutoff
        val plays = (saved.filter { it.playedAtMs in retentionCutoff..nowMs } +
            incoming.filter { it.playedAtMs in cutoff..nowMs })
            .groupBy { it.trackUri to it.playedAtMs }.values
            .map { group -> group.maxWith(compareBy<ListeningPlay> { it.listenedMs ?: -1 }
                .thenBy { it.observedUntilMs ?: 0 }) }.sortedBy { it.playedAtMs }.takeLast(10_000)
        preferences.edit {
            putString("listening:$accountId", encode(plays))
            putLong("listening-sync:$accountId", syncedAtMs)
            if (keepDailyTotals) {
                // Age out the observations and archive their totals in the same update.
                val totals = dailyTotals(accountId, saved.filter { it.playedAtMs < retentionCutoff }, nowMs)
                val archive = JSONObject()
                totals.forEach { (day, duration) -> archive.put(day.toString(), duration) }
                val encoded = archive.toString()
                if (preferences.getString("listening-days:$accountId", null) != encoded) {
                    putString("listening-days:$accountId", encoded)
                }
            }
        }
        return plays.filter { it.playedAtMs >= cutoff }
    }

    fun lastSync(accountId: String) = preferences.getLong("listening-sync:$accountId", 0L)

    private fun savedPlays(accountId: String) =
        decode(preferences.getString("listening:$accountId", "[]").orEmpty())

    private fun dailyTotals(
        accountId: String,
        plays: List<ListeningPlay>,
        nowMs: Long,
    ): Map<LocalDate, Long> {
        val today = listeningCalendarTime(nowMs).toLocalDate()
        val firstDay = today.withDayOfYear(1).minusMonths(1)
        val json = runCatching {
            JSONObject(preferences.getString("listening-days:$accountId", "{}").orEmpty())
        }.getOrElse { JSONObject() }
        val totals = sortedMapOf<LocalDate, Long>()
        json.keys().forEach { key ->
            val day = runCatching { LocalDate.parse(key) }.getOrNull()
            val duration = json.optLong(key)
            if (day != null && day in firstDay..today && duration > 0) totals[day] = duration
        }
        plays.forEach { play ->
            val duration = play.listenedMs ?: 0
            if (duration > 0) {
                val day = listeningCalendarTime(play.playedAtMs).toLocalDate()
                if (day in firstDay..today) totals[day] = totals.getOrDefault(day, 0) + duration
            }
        }
        return totals
    }

    companion object {
        fun encode(plays: List<ListeningPlay>): String = JSONArray().apply {
            plays.forEach { play -> put(JSONObject().put("uri", play.trackUri)
                .put("title", play.title).put("artists", JSONArray(play.artists))
                .put("at", play.playedAtMs).put("duration", play.durationMs).put("album", play.album)
                .apply {
                    play.listenedMs?.let { put("listened", it) }
                    play.observedUntilMs?.let { put("until", it) }
                    play.imageUrl?.let { put("image", it) }
                }) }
        }.toString()

        fun decode(json: String): List<ListeningPlay> = runCatching {
            val array = JSONArray(json)
            (0 until array.length().coerceAtMost(10_000)).mapNotNull { index ->
                runCatching {
                    val item = array.getJSONObject(index)
                    val artists = item.getJSONArray("artists")
                    ListeningPlay(item.getString("uri"), item.getString("title"),
                        (0 until artists.length()).map { artists.getString(it) },
                        item.getLong("at"), item.getLong("duration"), item.optString("album"),
                        item.takeIf { it.has("listened") }?.getLong("listened"),
                        item.takeIf { it.has("until") }?.getLong("until"),
                        item.optString("image").takeIf { it.startsWith("https://i.scdn.co/image/") })
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }
}
