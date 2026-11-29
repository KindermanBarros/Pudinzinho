package com.kinderman.pudinzinho.data

import android.net.Uri
import com.kinderman.pudinzinho.BuildConfig
import com.kinderman.pudinzinho.core.Pkce
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

class SpotifyAuth(private val store: SecureStore, private val http: OkHttpClient) {
    private val mutex = Mutex()
    val configured get() = BuildConfig.SPOTIFY_CLIENT_ID.isNotBlank()

    fun authorizationUri(): Uri {
        check(configured) { "Configure o Client ID Spotify para conectar sua conta." }
        val verifier = Pkce.randomValue()
        val state = Pkce.randomValue()
        store.write("pending", JSONObject().put("verifier", verifier).put("state", state)
            .put("created", System.currentTimeMillis()).toString())
        return Uri.parse("https://accounts.spotify.com/authorize").buildUpon()
            .appendQueryParameter("client_id", BuildConfig.SPOTIFY_CLIENT_ID)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", BuildConfig.SPOTIFY_REDIRECT_URI)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", Pkce.challenge(verifier))
            .appendQueryParameter("state", state)
            .appendQueryParameter("scope", "app-remote-control playlist-read-private playlist-read-collaborative")
            .build()
    }

    suspend fun complete(uri: Uri) = mutex.withLock {
        require(uri.scheme == "pudinzinho" && uri.host == "spotify" && uri.path == "/callback") {
            "Retorno de autenticação inválido."
        }
        val pending = store.read("pending")?.let(::JSONObject)
            ?: error("Inicie a conexão Spotify novamente.")
        // Consume the one-time state even on denial or invalid callbacks.
        store.remove("pending")
        require(uri.getQueryParameter("state") == pending.getString("state")) { "Retorno de autenticação inválido." }
        require(System.currentTimeMillis() - pending.getLong("created") in 0..600_000) { "A conexão expirou. Tente novamente." }
        check(uri.getQueryParameter("error") == null) { "Conexão Spotify cancelada." }
        val code = uri.getQueryParameter("code") ?: error("Código Spotify ausente.")
        val body = FormBody.Builder().add("grant_type", "authorization_code").add("code", code)
            .add("redirect_uri", BuildConfig.SPOTIFY_REDIRECT_URI)
            .add("client_id", BuildConfig.SPOTIFY_CLIENT_ID)
            .add("code_verifier", pending.getString("verifier")).build()
        saveToken(tokenRequest(body), null)
    }

    suspend fun accessToken(forceRefresh: Boolean = false): String = mutex.withLock {
        val token = store.read("token")?.let(::JSONObject) ?: error("Conecte seu Spotify primeiro.")
        if (!forceRefresh && token.getLong("expires_at") > System.currentTimeMillis() + 60_000) {
            return@withLock token.getString("access_token")
        }
        val refresh = token.optString("refresh_token").takeIf { it.isNotBlank() }
            ?: error("Conecte seu Spotify novamente.")
        val body = FormBody.Builder().add("grant_type", "refresh_token").add("refresh_token", refresh)
            .add("client_id", BuildConfig.SPOTIFY_CLIENT_ID).build()
        try {
            saveToken(tokenRequest(body), refresh)
        } catch (e: HttpFailure) {
            if (e.status == 400 || e.status == 401) store.clear()
            throw e
        }
    }

    private suspend fun tokenRequest(body: FormBody): JSONObject = JSONObject(http.newCall(
        Request.Builder().url("https://accounts.spotify.com/api/token").post(body).identify().build()
    ).awaitText())

    private fun saveToken(response: JSONObject, existingRefresh: String?): String {
        val access = response.getString("access_token")
        val refresh = response.optString("refresh_token").takeIf { it.isNotBlank() } ?: existingRefresh
        val token = JSONObject().put("access_token", access)
            .put("expires_at", System.currentTimeMillis() + response.getLong("expires_in") * 1000)
        refresh?.let { token.put("refresh_token", it) }
        store.write("token", token.toString())
        return access
    }

    fun hasSession() = store.read("token") != null
    fun logout() = store.clear()
}
