package com.kinderman.pudinzinho.data.spotify

import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.data.auth.GoogleAuth
import com.kinderman.pudinzinho.data.network.awaitText
import com.kinderman.pudinzinho.data.network.identify
import com.kinderman.pudinzinho.data.network.HttpFailure
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CancellationException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.security.MessageDigest

/** URI-only snapshots committed atomically; incomplete downloads never replace the local cache. */
class SharedLikesCloudStore(
    private val auth: GoogleAuth,
    private val http: OkHttpClient,
    private val local: SharedLikesStore,
    projectId: String,
) {
    private val mutex = Mutex()
    private val root = "projects/$projectId/databases/(default)/documents"
    private val base = "https://firestore.googleapis.com/v1/$root"

    suspend fun sync(accountId: String): Boolean = mutex.withLock {
        require(auth.session.value?.partner?.spotifyId == accountId)
        val peer = requireNotNull(Couple.other(accountId)).spotifyId
        val token = auth.accessToken()
        var uploadFailure: Exception? = null
        try { local.read(accountId)?.let { upload(accountId, it, token) } }
        catch (error: CancellationException) { throw error }
        catch (error: Exception) { uploadFailure = error }
        val peerManifest = manifest(peer, token)
        if (peerManifest == null) {
            uploadFailure?.let { throw it }
            return@withLock false
        }
        val cached = local.read(peer)
        if (cached != null && fingerprint(cached) == peerManifest.getJSONObject("revision").getString("stringValue")) {
            uploadFailure?.let { throw it }
            return@withLock local.read(accountId) != null
        }
        val query = JSONObject().put("structuredQuery", JSONObject()
            .put("from", JSONArray().put(JSONObject().put("collectionId", "parts")))
            .put("limit", 101))
        val response = JSONArray(post("$base/sharedLikes/$peer:runQuery", query, token))
        val documents = (0 until response.length()).mapNotNull {
            response.getJSONObject(it).optJSONObject("document")
        }.associateBy { it.getString("name").substringAfterLast('/') }
        val manifest = documents["manifest"]?.getJSONObject("fields") ?: run {
            uploadFailure?.let { throw it }
            return@withLock false
        }
        val revision = manifest.getJSONObject("revision").getString("stringValue")
        val count = manifest.getJSONObject("count").getInt("integerValue")
        require(count in 0..100)
        val uris = (0 until count).flatMap { index ->
            val fields = requireNotNull(documents[partId(index)]).getJSONObject("fields")
            require(fields.getJSONObject("revision").getString("stringValue") == revision)
            val payload = fields.getJSONObject("uris").getString("stringValue")
            require(payload.length <= 18_499)
            payload.split('\n').also { tracks ->
                require(tracks.size in 1..500 && tracks.all { SPOTIFY_TRACK_URI_REGEX.matches(it) })
            }
        }
        local.save(peer, uris)
        uploadFailure?.let { throw it }
        local.read(accountId) != null
    }

    private suspend fun upload(accountId: String, uris: Set<String>, token: String) {
        require(uris.size <= 50_000 && uris.all { SPOTIFY_TRACK_URI_REGEX.matches(it) })
        val revision = fingerprint(uris)
        val previous = manifest(accountId, token)
        val previousCount = previous?.getJSONObject("count")?.getInt("integerValue") ?: 0
        require(previousCount in 0..100)
        if (previous?.getJSONObject("revision")?.getString("stringValue") == revision) return
        val chunks = uris.sorted().chunked(500)
        val writes = JSONArray()
        fun write(id: String, fields: JSONObject) = JSONObject().put("update", JSONObject()
            .put("name", "$root/sharedLikes/$accountId/parts/$id")
            .put("fields", fields.put("revision", text(revision))))
        chunks.forEachIndexed { index, tracks ->
            writes.put(write(partId(index), JSONObject().put("uris", text(tracks.joinToString("\n")))))
        }
        for (index in chunks.size until previousCount) {
            writes.put(JSONObject().put("delete", "$root/sharedLikes/$accountId/parts/${partId(index)}"))
        }
        writes.put(write("manifest", JSONObject()
            .put("count", JSONObject().put("integerValue", chunks.size.toString())))
            .put("updateTransforms", JSONArray().put(JSONObject()
                .put("fieldPath", "updatedAt").put("setToServerValue", "REQUEST_TIME"))))
        post("$base:commit", JSONObject().put("writes", writes), token)
    }

    private fun text(value: String) = JSONObject().put("stringValue", value)
    private fun partId(index: Int) = String.format(Locale.ROOT, "%03d", index)

    private fun fingerprint(uris: Set<String>) = MessageDigest.getInstance("SHA-256")
        .digest(uris.sorted().joinToString("\n").toByteArray(Charsets.UTF_8))
        .joinToString("") { String.format(Locale.ROOT, "%02x", it) }

    private suspend fun manifest(accountId: String, token: String): JSONObject? = try {
        JSONObject(http.newCall(Request.Builder().url("$base/sharedLikes/$accountId/parts/manifest")
            .identify().header("Authorization", "Bearer $token").build()).awaitText())
            .getJSONObject("fields")
    } catch (error: HttpFailure) {
        if (error.status != 404) throw error
        null
    }

    private suspend fun post(url: String, body: JSONObject, token: String): String =
        http.newCall(Request.Builder().url(url).identify().header("Authorization", "Bearer $token")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()).awaitText()
}
