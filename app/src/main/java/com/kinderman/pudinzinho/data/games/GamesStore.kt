package com.kinderman.pudinzinho.data.games

import android.content.SharedPreferences
import com.kinderman.pudinzinho.core.CapsuleContribution
import com.kinderman.pudinzinho.core.GuessPlayWeek
import com.kinderman.pudinzinho.core.GuessQuestion
import com.kinderman.pudinzinho.core.GuessTrack
import com.kinderman.pudinzinho.core.MomentSelection
import com.kinderman.pudinzinho.core.PromptAnswer
import com.kinderman.pudinzinho.core.ShowMeSession
import com.kinderman.pudinzinho.core.SoundCapsule
import com.kinderman.pudinzinho.core.TwoSidesRound
import com.kinderman.pudinzinho.core.TwoSidesStatus
import org.json.JSONArray
import org.json.JSONObject

data class GamesState(
    val twoSidesRounds: List<TwoSidesRound> = emptyList(),
    val capsules: List<SoundCapsule> = emptyList(),
    val guessWeeks: List<GuessPlayWeek> = emptyList(),
    val showMeSessions: List<ShowMeSession> = emptyList(),
    val recentPromptIds: Set<String> = emptySet(),
)

/** Local durable store for Nossos Jogos state and offline drafts; call disk I/O off main thread. */
class GamesStore(private val preferences: SharedPreferences) {
    fun read(): GamesState {
        val raw = preferences.getString(KEY_STATE, null) ?: return GamesState()
        return runCatching { decode(JSONObject(raw)) }.getOrElse { GamesState() }
    }

    fun save(state: GamesState): Boolean {
        val encoded = encode(state).toString()
        return preferences.edit().putString(KEY_STATE, encoded).commit()
    }

    private fun encode(state: GamesState): JSONObject = JSONObject().apply {
        put("version", 1)
        put("twoSides", JSONArray().apply {
            state.twoSidesRounds.forEach { round ->
                put(JSONObject()
                    .put("id", round.id)
                    .put("trackUri", round.trackUri)
                    .put("trackTitle", round.trackTitle)
                    .put("trackArtist", round.trackArtist)
                    .put("imageUrl", round.imageUrl ?: JSONObject.NULL)
                    .put("durationMs", round.durationMs)
                    .put("status", round.status.name)
                    .put("createdAtMs", round.createdAtMs)
                    .put("selections", JSONArray().apply {
                        round.selections.values.forEach { sel ->
                            put(JSONObject()
                                .put("authorId", sel.authorId)
                                .put("startMs", sel.startMs)
                                .put("endMs", sel.endMs)
                                .put("note", sel.note))
                        }
                    }))
            }
        })
        put("capsules", JSONArray().apply {
            state.capsules.forEach { cap ->
                put(JSONObject()
                    .put("monthKey", cap.monthKey)
                    .put("agreedOpenAtMs", cap.agreedOpenAtMs ?: JSONObject.NULL)
                    .put("sealedAtMs", cap.sealedAtMs ?: JSONObject.NULL)
                    .put("openedAtMs", cap.openedAtMs ?: JSONObject.NULL)
                    .put("archived", cap.archived)
                    .put("contributions", JSONArray().apply {
                        cap.contributions.values.forEach { c ->
                            put(JSONObject()
                                .put("authorId", c.authorId)
                                .put("trackUri", c.trackUri)
                                .put("trackTitle", c.trackTitle)
                                .put("trackArtist", c.trackArtist)
                                .put("note", c.note)
                                .put("imageUrl", c.imageUrl ?: JSONObject.NULL))
                        }
                    })
                    .put("proposedDates", JSONObject().apply {
                        cap.proposedOpenAtMs.forEach { (k, v) -> put(k, v) }
                    }))
            }
        })
        put("guessWeeks", JSONArray().apply {
            state.guessWeeks.forEach { week ->
                put(JSONObject()
                    .put("weekId", week.weekId)
                    .put("questions", JSONArray().apply {
                        week.questions.forEach { q ->
                            put(JSONObject()
                                .put("id", q.id)
                                .put("targetPartnerId", q.targetPartnerId)
                                .put("prompt", q.prompt)
                                .put("answerUri", q.answerUri)
                                .put("options", JSONArray().apply {
                                    q.options.forEach { o ->
                                        put(JSONObject()
                                            .put("uri", o.uri)
                                            .put("title", o.title)
                                            .put("artist", o.artist)
                                            .put("imageUrl", o.imageUrl ?: JSONObject.NULL))
                                    }
                                }))
                        }
                    })
                    .put("answers", JSONObject().apply {
                        week.answers.forEach { (player, map) ->
                            put(player, JSONObject().apply { map.forEach { (qId, uri) -> put(qId, uri) } })
                        }
                    }))
            }
        })
        put("showMe", JSONArray().apply {
            state.showMeSessions.forEach { session ->
                put(JSONObject()
                    .put("id", session.id)
                    .put("version", session.version)
                    .put("promptIds", JSONArray(session.promptIds))
                    .put("answers", JSONObject().apply {
                        session.answers.forEach { (pid, map) ->
                            put(pid, JSONArray().apply {
                                map.values.forEach { a ->
                                    put(JSONObject()
                                        .put("authorId", a.authorId)
                                        .put("trackUri", a.trackUri)
                                        .put("trackTitle", a.trackTitle)
                                        .put("trackArtist", a.trackArtist)
                                        .put("note", a.note)
                                        .put("imageUrl", a.imageUrl ?: JSONObject.NULL))
                                }
                            })
                        }
                    })
                    .put("skips", JSONObject().apply {
                        session.skipVotes.forEach { (pid, set) -> put(pid, JSONArray(set.toList())) }
                    }))
            }
        })
        put("recentPrompts", JSONArray(state.recentPromptIds.toList()))
    }

    private fun decode(json: JSONObject): GamesState {
        val twoSides = json.optJSONArray("twoSides")?.let { arr ->
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                val sels = obj.optJSONArray("selections")?.let { sArr ->
                    (0 until sArr.length()).map { j ->
                        val s = sArr.getJSONObject(j)
                        MomentSelection(s.getString("authorId"), s.getLong("startMs"), s.getLong("endMs"), s.optString("note"))
                    }.associateBy { it.authorId }
                }.orEmpty()
                TwoSidesRound(
                    id = obj.getString("id"),
                    trackUri = obj.getString("trackUri"),
                    trackTitle = obj.getString("trackTitle"),
                    trackArtist = obj.optString("trackArtist"),
                    imageUrl = obj.optString("imageUrl").takeIf { it.isNotBlank() && it != "null" },
                    durationMs = obj.optLong("durationMs", 0L),
                    selections = sels,
                    status = runCatching { TwoSidesStatus.valueOf(obj.getString("status")) }.getOrDefault(TwoSidesStatus.DRAFT),
                    createdAtMs = obj.optLong("createdAtMs"),
                )
            }
        }.orEmpty()

        val capsules = json.optJSONArray("capsules")?.let { arr ->
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                val contribs = obj.optJSONArray("contributions")?.let { cArr ->
                    (0 until cArr.length()).map { j ->
                        val c = cArr.getJSONObject(j)
                        CapsuleContribution(c.getString("authorId"), c.getString("trackUri"),
                            c.getString("trackTitle"), c.optString("trackArtist"), c.optString("note"),
                            c.optString("imageUrl").takeIf { it.isNotBlank() && it != "null" })
                    }.associateBy { it.authorId }
                }.orEmpty()
                val datesObj = obj.optJSONObject("proposedDates")
                val dates = buildMap {
                    datesObj?.keys()?.forEach { k -> put(k, datesObj.getLong(k)) }
                }
                SoundCapsule(
                    monthKey = obj.getString("monthKey"),
                    contributions = contribs,
                    proposedOpenAtMs = dates,
                    agreedOpenAtMs = if (obj.isNull("agreedOpenAtMs")) null else obj.optLong("agreedOpenAtMs"),
                    sealedAtMs = if (obj.isNull("sealedAtMs")) null else obj.optLong("sealedAtMs"),
                    openedAtMs = if (obj.isNull("openedAtMs")) null else obj.optLong("openedAtMs"),
                    archived = obj.optBoolean("archived"),
                )
            }
        }.orEmpty()

        val guessWeeks = json.optJSONArray("guessWeeks")?.let { arr ->
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                val qs = obj.optJSONArray("questions")?.let { qArr ->
                    (0 until qArr.length()).map { j ->
                        val q = qArr.getJSONObject(j)
                        val opts = q.getJSONArray("options").let { oArr ->
                            (0 until oArr.length()).map { k ->
                                val o = oArr.getJSONObject(k)
                                GuessTrack(o.getString("uri"), o.getString("title"), o.optString("artist"),
                                    o.optString("imageUrl").takeIf { it.isNotBlank() && it != "null" })
                            }
                        }
                        GuessQuestion(q.getString("id"), q.getString("targetPartnerId"),
                            q.getString("prompt"), opts, q.getString("answerUri"))
                    }
                }.orEmpty()
                val ansObj = obj.optJSONObject("answers")
                val ans = buildMap<String, Map<String, String>> {
                    ansObj?.keys()?.forEach { player ->
                        val pObj = ansObj.getJSONObject(player)
                        put(player, buildMap { pObj.keys().forEach { qId -> put(qId, pObj.getString(qId)) } })
                    }
                }
                GuessPlayWeek(obj.getString("weekId"), qs, ans)
            }
        }.orEmpty()

        val showMe = json.optJSONArray("showMe")?.let { arr ->
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                val pIds = obj.getJSONArray("promptIds").let { pArr ->
                    (0 until pArr.length()).map { pArr.getString(it) }
                }
                val ansObj = obj.optJSONObject("answers")
                val ans = buildMap<String, Map<String, PromptAnswer>> {
                    ansObj?.keys()?.forEach { pid ->
                        val aArr = ansObj.getJSONArray(pid)
                        put(pid, (0 until aArr.length()).map { k ->
                            val a = aArr.getJSONObject(k)
                            PromptAnswer(a.getString("authorId"), a.getString("trackUri"),
                                a.getString("trackTitle"), a.optString("trackArtist"), a.optString("note"),
                                a.optString("imageUrl").takeIf { it.isNotBlank() && it != "null" })
                        }.associateBy { it.authorId })
                    }
                }
                val skipObj = obj.optJSONObject("skips")
                val skips = buildMap<String, Set<String>> {
                    skipObj?.keys()?.forEach { pid ->
                        val sArr = skipObj.getJSONArray(pid)
                        put(pid, (0 until sArr.length()).map { sArr.getString(it) }.toSet())
                    }
                }
                ShowMeSession(obj.getString("id"), obj.optInt("version", 1), pIds, ans, skips)
            }
        }.orEmpty()

        val recent = json.optJSONArray("recentPrompts")?.let { arr ->
            (0 until arr.length()).map { arr.getString(it) }.toSet()
        }.orEmpty()

        return GamesState(twoSides, capsules, guessWeeks, showMe, recent)
    }

    private companion object {
        const val KEY_STATE = "games_state_v1"
    }
}
