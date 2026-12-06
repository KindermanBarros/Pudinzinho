package com.kinderman.pudinzinho.data.lyrics

import com.kinderman.pudinzinho.data.auth.GoogleAuth
import com.kinderman.pudinzinho.data.network.HttpFailure
import com.kinderman.pudinzinho.data.network.awaitText
import com.kinderman.pudinzinho.data.network.identify
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Locale

interface LyricsPublicationGate {
    suspend fun reserve(track: MusicTrack, fingerprint: String): String?
    suspend fun finish(key: String, submitted: Boolean, retryAfterSeconds: Long? = null)
}

/** Atomic, server-validated daily quota and immutable recording reservations shared by both phones. */
class LyricsPublicationStore(
    private val auth: GoogleAuth,
    private val http: OkHttpClient,
    projectId: String,
    private val nowMs: () -> Long = System::currentTimeMillis,
) : LyricsPublicationGate {
    private val root = "projects/$projectId/databases/(default)/documents"
    private val base = "https://firestore.googleapis.com/v1/$root"
    private val quotaPath = "lyricsPublicationQuota/global"

    override suspend fun reserve(track: MusicTrack, fingerprint: String): String? {
        if (auth.session.value == null) return null
        require(fingerprint.matches(Regex("[a-f0-9]{64}")))
        val identity = "${track.title.trim().lowercase(Locale.ROOT)}|${track.artist.trim().lowercase(Locale.ROOT)}|" +
            "${track.album.trim().lowercase(Locale.ROOT)}|${(track.durationMs + 500) / 1000}"
        val key = MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(Charsets.UTF_8))
            .joinToString("") { String.format(Locale.ROOT, "%02x", it) }
        val token = auth.accessToken()
        if (get("lyricsPublications/$key", token) != null) return null
        val quota = get(quotaPath, token)
        val old = quota?.getJSONObject("fields")
        val now = Instant.ofEpochMilli(nowMs())
        val day = now.truncatedTo(ChronoUnit.DAYS)
        val count = if (old?.getJSONObject("dayStart")?.getString("timestampValue")?.let(Instant::parse) == day) {
            old.getJSONObject("count").getInt("integerValue")
        } else 0
        val blocked = old?.getJSONObject("blockedUntil")?.getString("timestampValue")?.let(Instant::parse) ?: day
        if (count >= 10 || now < blocked || (old != null &&
            now < Instant.parse(old.getJSONObject("lastAt").getString("timestampValue")).plusSeconds(300))) return null
        val fields = JSONObject().put("dayStart", stamp(day)).put("count", number(count + 1L))
            .put("lastKey", text(key)).put("blockedUntil", stamp(blocked))
        val quotaWrite = write(quotaPath, fields, "lastAt").put("currentDocument", if (quota == null) {
            JSONObject().put("exists", false)
        } else JSONObject().put("updateTime", quota.getString("updateTime")))
        val publication = JSONObject().put("trackUri", text(track.uri)).put("title", text(track.title))
            .put("artist", text(track.artist)).put("album", text(track.album))
            .put("durationMs", number(track.durationMs)).put("fingerprint", text(fingerprint))
            .put("status", text("reserved"))
        val claim = write("lyricsPublications/$key", publication, "reservedAt")
            .put("currentDocument", JSONObject().put("exists", false))
        return try {
            commit(JSONArray().put(quotaWrite).put(claim), token)
            key
        } catch (error: HttpFailure) {
            if (error.status !in setOf(409, 412)) throw error
            null
        }
    }

    override suspend fun finish(key: String, submitted: Boolean, retryAfterSeconds: Long?) {
        require(key.matches(Regex("[a-f0-9]{64}")))
        val token = auth.accessToken()
        val result = write("lyricsPublications/$key", JSONObject()
            .put("status", text(if (submitted) "submitted" else "failed")), "finishedAt")
            .put("updateMask", JSONObject().put("fieldPaths", JSONArray().put("status")))
            .put("currentDocument", JSONObject().put("exists", true))
        val writes = JSONArray().put(result)
        if (retryAfterSeconds != null) {
            val until = Instant.ofEpochMilli(nowMs()).plusSeconds(retryAfterSeconds.coerceIn(300, 604_800))
            writes.put(JSONObject().put("update", JSONObject().put("name", "$root/$quotaPath")
                .put("fields", JSONObject().put("blockedUntil", stamp(until))))
                .put("updateMask", JSONObject().put("fieldPaths", JSONArray().put("blockedUntil")))
                .put("currentDocument", JSONObject().put("exists", true)))
        }
        commit(writes, token)
    }

    private fun write(path: String, fields: JSONObject, timestamp: String) = JSONObject()
        .put("update", JSONObject().put("name", "$root/$path").put("fields", fields))
        .put("updateTransforms", JSONArray().put(JSONObject()
            .put("fieldPath", timestamp).put("setToServerValue", "REQUEST_TIME")))

    private suspend fun get(path: String, token: String): JSONObject? = try {
        JSONObject(http.newCall(Request.Builder().url("$base/$path").identify()
            .header("Authorization", "Bearer $token").build()).awaitText(maxBytes = 32_768))
    } catch (error: HttpFailure) {
        if (error.status != 404) throw error
        null
    }

    private suspend fun commit(writes: JSONArray, token: String) {
        http.newCall(Request.Builder().url("$base:commit").identify().header("Authorization", "Bearer $token")
            .post(JSONObject().put("writes", writes).toString().toRequestBody("application/json".toMediaType()))
            .build()).awaitText(maxBytes = 32_768)
    }

    private fun text(value: String) = JSONObject().put("stringValue", value)
    private fun number(value: Long) = JSONObject().put("integerValue", value.toString())
    private fun stamp(value: Instant) = JSONObject().put("timestampValue", value.toString())
}
