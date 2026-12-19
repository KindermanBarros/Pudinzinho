package com.kinderman.pudinzinho.data.games

import com.kinderman.pudinzinho.core.CapsuleContribution
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.GuessPlayWeek
import com.kinderman.pudinzinho.core.MomentSelection
import com.kinderman.pudinzinho.core.ShowMeSession
import com.kinderman.pudinzinho.core.SoundCapsule
import com.kinderman.pudinzinho.core.TwoSidesRound
import com.kinderman.pudinzinho.core.TwoSidesStatus
import com.kinderman.pudinzinho.data.auth.GoogleAuth
import com.kinderman.pudinzinho.data.network.HttpFailure
import com.kinderman.pudinzinho.data.network.awaitText
import com.kinderman.pudinzinho.data.network.identify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/** Practical Firestore REST sync for Nossos Jogos using verified Google identity. */
class GamesCloudStore(
    private val auth: GoogleAuth,
    private val http: OkHttpClient,
    private val local: GamesStore,
    projectId: String,
) {
    private val mutex = Mutex()
    private val root = "projects/$projectId/databases/(default)/documents"
    private val base = "https://firestore.googleapis.com/v1/$root"

    suspend fun sync(current: GamesState): GamesState = mutex.withLock {
        val partner = auth.session.value?.partner ?: return current
        val token = auth.accessToken()
        val myId = partner.spotifyId

        pushLocal(current, myId, token)
        val merged = pullAndMerge(current, myId, token)
        local.save(merged)
        merged
    }

    private suspend fun pushLocal(state: GamesState, myId: String, token: String) {
        val nowIso = Instant.now().toString()
        state.twoSidesRounds.forEach { round ->
            val fields = JSONObject()
                .put("trackUri", str(round.trackUri))
                .put("trackTitle", str(round.trackTitle.take(200)))
                .put("trackArtist", str(round.trackArtist.take(200)))
                .put("status", str(round.status.name))
                .put("createdAt", ts(Instant.ofEpochMilli(round.createdAtMs.coerceAtLeast(1L)).toString()))
                .put("updatedAt", ts(nowIso))
            runSafely { patch("twoSidesRounds/${round.id}", fields, token) }
            round.selections[myId]?.let { sel ->
                val sub = JSONObject()
                    .put("startMs", intVal(sel.startMs))
                    .put("endMs", intVal(sel.endMs))
                    .put("note", str(sel.note.take(500)))
                    .put("updatedAt", ts(nowIso))
                runSafely { patch("twoSidesRounds/${round.id}/submissions/$myId", sub, token) }
            }
        }
        state.capsules.forEach { cap ->
            val statusStr = when {
                cap.archived -> "ARCHIVED"
                cap.openedAtMs != null -> "OPENED"
                cap.sealedAtMs != null -> "SEALED"
                cap.contributions.size >= 2 -> "AWAITING_DATE"
                else -> "COLLECTING"
            }
            val fields = JSONObject()
                .put("status", str(statusStr))
                .put("updatedAt", ts(nowIso))
            cap.agreedOpenAtMs?.let { fields.put("agreedOpenAt", ts(Instant.ofEpochMilli(it).toString())) }
            cap.sealedAtMs?.let { fields.put("sealedAt", ts(Instant.ofEpochMilli(it).toString())) }
            cap.openedAtMs?.let { fields.put("openedAt", ts(Instant.ofEpochMilli(it).toString())) }
            runSafely { patch("soundCapsules/${cap.monthKey}", fields, token) }
            cap.contributions[myId]?.let { c ->
                val proposed = cap.proposedOpenAtMs[myId] ?: SoundCapsule.presetOpenAtMs(cap.monthKey, 1)
                val sub = JSONObject()
                    .put("trackUri", str(c.trackUri))
                    .put("trackTitle", str(c.trackTitle.take(200)))
                    .put("trackArtist", str(c.trackArtist.take(200)))
                    .put("note", str(c.note.take(1000)))
                    .put("proposedOpenAt", ts(Instant.ofEpochMilli(proposed).toString()))
                    .put("updatedAt", ts(nowIso))
                runSafely { patch("soundCapsules/${cap.monthKey}/contributions/$myId", sub, token) }
            }
        }
        state.guessWeeks.forEach { week ->
            val payload = local.encodeGuessWeek(week).toString()
            if (payload.length <= 20_000) {
                val fields = JSONObject().put("payloadJson", str(payload)).put("updatedAt", ts(nowIso))
                runSafely { patch("guessPlayWeeks/${week.weekId}", fields, token) }
            }
        }
        state.showMeSessions.forEach { session ->
            val payload = local.encodeShowMeSession(session).toString()
            if (payload.length <= 20_000) {
                val fields = JSONObject().put("payloadJson", str(payload)).put("updatedAt", ts(nowIso))
                runSafely { patch("showMeSessions/${session.id}", fields, token) }
            }
        }
    }

    private suspend fun pullAndMerge(current: GamesState, myId: String, token: String): GamesState {
        val roundsById = current.twoSidesRounds.associateBy { it.id }.toMutableMap()
        listDocs("twoSidesRounds", token).forEach { doc ->
            val id = docId(doc) ?: return@forEach
            val f = doc.optJSONObject("fields") ?: return@forEach
            val remoteStatus = runCatching { TwoSidesStatus.valueOf(f.strVal("status")) }.getOrDefault(TwoSidesStatus.DRAFT)
            val existing = roundsById[id]
            val mergedSelections = existing?.selections.orEmpty().toMutableMap()
            Couple.members.forEach { member ->
                val sub = getDocOrNull("twoSidesRounds/$id/submissions/${member.spotifyId}", token)?.optJSONObject("fields")
                if (sub != null) {
                    mergedSelections[member.spotifyId] = MomentSelection(
                        authorId = member.spotifyId,
                        startMs = sub.intVal("startMs"),
                        endMs = sub.intVal("endMs"),
                        note = sub.strVal("note"),
                    )
                }
            }
            val effectiveStatus = when {
                remoteStatus == TwoSidesStatus.ARCHIVED || existing?.status == TwoSidesStatus.ARCHIVED -> TwoSidesStatus.ARCHIVED
                mergedSelections.size >= 2 -> TwoSidesStatus.REVEALED
                mergedSelections.isNotEmpty() -> TwoSidesStatus.WAITING_PARTNER
                else -> remoteStatus
            }
            roundsById[id] = TwoSidesRound(
                id = id,
                trackUri = f.strVal("trackUri"),
                trackTitle = f.strVal("trackTitle"),
                trackArtist = f.strVal("trackArtist"),
                imageUrl = existing?.imageUrl,
                durationMs = existing?.durationMs ?: 0L,
                selections = mergedSelections,
                status = effectiveStatus,
                createdAtMs = f.tsVal("createdAt") ?: existing?.createdAtMs ?: 0L,
            )
        }

        val capsulesByMonth = current.capsules.associateBy { it.monthKey }.toMutableMap()
        listDocs("soundCapsules", token).forEach { doc ->
            val monthKey = docId(doc) ?: return@forEach
            val f = doc.optJSONObject("fields") ?: return@forEach
            val existing = capsulesByMonth[monthKey]
            val contribs = existing?.contributions.orEmpty().toMutableMap()
            val dates = existing?.proposedOpenAtMs.orEmpty().toMutableMap()
            Couple.members.forEach { member ->
                val sub = getDocOrNull("soundCapsules/$monthKey/contributions/${member.spotifyId}", token)?.optJSONObject("fields")
                if (sub != null) {
                    contribs[member.spotifyId] = CapsuleContribution(
                        authorId = member.spotifyId,
                        trackUri = sub.strVal("trackUri"),
                        trackTitle = sub.strVal("trackTitle"),
                        trackArtist = sub.strVal("trackArtist"),
                        note = sub.strVal("note"),
                        imageUrl = existing?.contributions?.get(member.spotifyId)?.imageUrl,
                    )
                    sub.tsVal("proposedOpenAt")?.let { dates[member.spotifyId] = it }
                }
            }
            val merged = SoundCapsule(
                monthKey = monthKey,
                contributions = contribs,
                proposedOpenAtMs = dates,
                agreedOpenAtMs = f.tsVal("agreedOpenAt") ?: existing?.agreedOpenAtMs,
                sealedAtMs = f.tsVal("sealedAt") ?: existing?.sealedAtMs,
                openedAtMs = f.tsVal("openedAt") ?: existing?.openedAtMs,
                archived = f.strVal("status") == "ARCHIVED" || (existing?.archived == true),
            )
            capsulesByMonth[monthKey] = merged
        }

        val weeksById = current.guessWeeks.associateBy { it.weekId }.toMutableMap()
        listDocs("guessPlayWeeks", token).forEach { doc ->
            val f = doc.optJSONObject("fields") ?: return@forEach
            val remote = runCatching { local.decodeGuessWeek(JSONObject(f.strVal("payloadJson"))) }.getOrNull() ?: return@forEach
            val existing = weeksById[remote.weekId]
            if (existing == null) {
                weeksById[remote.weekId] = remote
            } else {
                val mergedQs = (existing.questions + remote.questions).distinctBy { it.id }
                val mergedAns = buildMap {
                    (existing.answers.keys + remote.answers.keys).forEach { player ->
                        put(player, existing.answers[player].orEmpty() + remote.answers[player].orEmpty())
                    }
                }
                weeksById[remote.weekId] = GuessPlayWeek(remote.weekId, mergedQs, mergedAns)
            }
        }

        val showMeById = current.showMeSessions.associateBy { it.id }.toMutableMap()
        listDocs("showMeSessions", token).forEach { doc ->
            val f = doc.optJSONObject("fields") ?: return@forEach
            val remote = runCatching { local.decodeShowMeSession(JSONObject(f.strVal("payloadJson"))) }.getOrNull() ?: return@forEach
            val existing = showMeById[remote.id]
            if (existing == null) {
                showMeById[remote.id] = remote
            } else {
                val mergedAnswers = buildMap {
                    (existing.answers.keys + remote.answers.keys).forEach { pid ->
                        put(pid, existing.answers[pid].orEmpty() + remote.answers[pid].orEmpty())
                    }
                }
                val mergedSkips = buildMap {
                    (existing.skipVotes.keys + remote.skipVotes.keys).forEach { pid ->
                        put(pid, existing.skipVotes[pid].orEmpty() + remote.skipVotes[pid].orEmpty())
                    }
                }
                showMeById[remote.id] = ShowMeSession(remote.id, remote.version, remote.promptIds, mergedAnswers, mergedSkips)
            }
        }

        return current.copy(
            twoSidesRounds = roundsById.values.sortedByDescending { it.createdAtMs },
            capsules = capsulesByMonth.values.sortedByDescending { it.monthKey },
            guessWeeks = weeksById.values.sortedByDescending { it.weekId },
            showMeSessions = showMeById.values.toList(),
        )
    }

    private suspend fun listDocs(collection: String, token: String): List<JSONObject> =
        runSafely {
            val body = request("$base/$collection?pageSize=50", "GET", null, token)
            val arr = JSONObject(body).optJSONArray("documents") ?: JSONArray()
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        }.orEmpty()

    private suspend fun getDocOrNull(path: String, token: String): JSONObject? =
        try {
            JSONObject(request("$base/$path", "GET", null, token))
        } catch (e: HttpFailure) {
            if (e.status == 404 || e.status == 403) null else throw e
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    private suspend fun patch(path: String, fields: JSONObject, token: String) {
        request("$base/$path", "PATCH", JSONObject().put("fields", fields), token)
    }

    private suspend fun request(url: String, method: String, body: JSONObject?, token: String): String {
        val builder = Request.Builder().url(url).header("Authorization", "Bearer $token").identify()
        val req = if (body == null) builder.method(method, null).build()
        else builder.method(method, body.toString().toRequestBody(JSON_MEDIA)).build()
        return http.newCall(req).awaitText()
    }

    private inline fun <T> runSafely(block: () -> T): T? =
        try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

    private fun docId(doc: JSONObject): String? = doc.optString("name").substringAfterLast('/').takeIf { it.isNotBlank() }
    private fun str(v: String) = JSONObject().put("stringValue", v)
    private fun intVal(v: Long) = JSONObject().put("integerValue", v.toString())
    private fun ts(iso: String) = JSONObject().put("timestampValue", iso)
    private fun JSONObject.strVal(key: String) = optJSONObject(key)?.optString("stringValue").orEmpty()
    private fun JSONObject.intVal(key: String) = optJSONObject(key)?.optString("integerValue")?.toLongOrNull() ?: 0L
    private fun JSONObject.tsVal(key: String) = optJSONObject(key)?.optString("timestampValue")
        ?.takeIf { it.isNotBlank() }?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

    private companion object {
        val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }
}
