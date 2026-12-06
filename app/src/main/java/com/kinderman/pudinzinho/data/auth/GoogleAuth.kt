package com.kinderman.pudinzinho.data.auth

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.kinderman.pudinzinho.core.GoogleAccountPolicy
import com.kinderman.pudinzinho.core.Partner
import com.kinderman.pudinzinho.data.network.HttpFailure
import com.kinderman.pudinzinho.data.network.awaitText
import com.kinderman.pudinzinho.data.network.identify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.UUID

data class GoogleSession(val uid: String, val email: String, val partner: Partner)

/** Firebase validates Google tokens; account lookup supplies the verified identity, never JWT parsing. */
class GoogleAuth(
    private val store: SecureStore,
    private val http: OkHttpClient,
    private val apiKey: String,
    private val webClientId: String,
) {
    private val mutex = Mutex()
    private val sessionLock = Any()
    private var generation = 0L
    private val _session = MutableStateFlow(readSession())
    val session = _session.asStateFlow()

    suspend fun signIn(context: Context) {
        check(webClientId.isNotBlank() && apiKey.isNotBlank())
        val option = GetSignInWithGoogleOption.Builder(webClientId)
            .setNonce(UUID.randomUUID().toString()).build()
        val result = CredentialManager.create(context).getCredential(context,
            GetCredentialRequest.Builder().addCredentialOption(option).build())
        val credential = result.credential
        require(credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
        val google = GoogleIdTokenCredential.createFrom(credential.data)
        require(GoogleAccountPolicy.partner(google.email, true, "google.com") != null)
        exchangeGoogleToken(google.idToken)
    }

    internal suspend fun exchangeGoogleToken(token: String) = mutex.withLock {
        val revision = synchronized(sessionLock) { generation }
        val postBody = FormBody.Builder().add("id_token", token).add("providerId", "google.com")
            .build().let { form -> okio.Buffer().also { form.writeTo(it) }.readUtf8() }
        val response = post("accounts:signInWithIdp", JSONObject()
            .put("postBody", postBody).put("requestUri", "https://pudinzinho.firebaseapp.com")
            .put("returnSecureToken", true))
        save(response.getString("idToken"), response.getString("refreshToken"),
            response.getLong("expiresIn"), revision)
    }

    suspend fun accessToken(): String = mutex.withLock {
        val revision = synchronized(sessionLock) { generation }
        val saved = store.read("session")?.let(::JSONObject) ?: error("Google login required")
        if (saved.getLong("expiresAtMs") > System.currentTimeMillis() + 60_000) {
            return@withLock saved.getString("idToken")
        }
        try {
            val reply = JSONObject(http.newCall(Request.Builder()
                .url("https://securetoken.googleapis.com/v1/token?key=$apiKey").identify()
                .post(FormBody.Builder().add("grant_type", "refresh_token")
                    .add("refresh_token", saved.getString("refreshToken")).build()).build()).awaitText())
            val token = reply.getString("id_token")
            save(token, reply.getString("refresh_token"), reply.getLong("expires_in"), revision,
                expectedUid = saved.getString("uid"))
            token
        } catch (error: HttpFailure) {
            if (error.status == 400 || error.status == 401) signOut()
            throw error
        } catch (error: IllegalArgumentException) {
            signOut()
            throw error
        }
    }

    private suspend fun save(
        idToken: String,
        refreshToken: String,
        expiresInSeconds: Long,
        revision: Long,
        expectedUid: String? = null,
    ) {
        val account = post("accounts:lookup", JSONObject().put("idToken", idToken))
            .getJSONArray("users").getJSONObject(0)
        val email = account.getString("email")
        val providers = account.optJSONArray("providerUserInfo")
        val google = (0 until (providers?.length() ?: 0)).any {
            providers?.getJSONObject(it)?.optString("providerId") == "google.com"
        }
        val partner = requireNotNull(GoogleAccountPolicy.partner(email,
            account.optBoolean("emailVerified"), if (google) "google.com" else ""))
        val uid = account.getString("localId")
        require(uid.isNotBlank() && expiresInSeconds in 1..86_400)
        require(expectedUid == null || uid == expectedUid) { "Firebase identity changed during refresh" }
        synchronized(sessionLock) {
            check(revision == generation) { "Google session was signed out" }
            store.write("session", JSONObject().put("uid", uid).put("email", email)
                .put("idToken", idToken).put("refreshToken", refreshToken)
                .put("expiresAtMs", System.currentTimeMillis() + expiresInSeconds * 1000).toString())
            _session.value = GoogleSession(uid, email, partner)
        }
    }

    fun signOut() = synchronized(sessionLock) {
        generation++
        store.remove("session")
        _session.value = null
    }

    private fun readSession(): GoogleSession? = runCatching {
        val data = store.read("session")?.let(::JSONObject) ?: return null
        val email = data.getString("email")
        GoogleSession(data.getString("uid"), email,
            requireNotNull(GoogleAccountPolicy.partner(email, true, "google.com")))
    }.getOrNull()

    private suspend fun post(endpoint: String, body: JSONObject): JSONObject = JSONObject(
        http.newCall(Request.Builder()
            .url("https://identitytoolkit.googleapis.com/v1/$endpoint?key=$apiKey").identify()
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()).awaitText(),
    )
}
