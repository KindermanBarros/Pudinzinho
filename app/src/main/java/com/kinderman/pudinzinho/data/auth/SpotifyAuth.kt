package com.kinderman.pudinzinho.data.auth

import android.net.Uri
import androidx.core.net.toUri
import com.kinderman.pudinzinho.BuildConfig
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.Partner
import com.kinderman.pudinzinho.core.Pkce
import com.kinderman.pudinzinho.data.network.HttpFailure
import com.kinderman.pudinzinho.data.network.awaitText
import com.kinderman.pudinzinho.data.network.identify
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

data class AuthState(
    val hasToken: Boolean = false,
    val partner: Partner? = null,
    val scopes: Set<String> = emptySet(),
) {
    val canReadPlayback: Boolean
        get() = scopes.contains("user-read-playback-state") || scopes.contains("user-read-currently-playing")
    val canControlPlayback: Boolean
        get() = scopes.contains("user-modify-playback-state")
}

class SpotifyAuth(
    private val store: SecureStore,
    private val http: OkHttpClient,
    private val clientId: String = BuildConfig.SPOTIFY_CLIENT_ID,
) {
    private val mutex = Mutex()
    private val mutableState = MutableStateFlow(readAuthState())
    val state: StateFlow<AuthState> = mutableState.asStateFlow()
    val configured get() = clientId.isNotBlank()

    fun syncState(): AuthState = readAuthState().also { mutableState.value = it }

    fun authorizationUri(): Uri {
        check(configured) { "Configure o Client ID Spotify para conectar sua conta." }
        val verifier = Pkce.randomValue()
        val state = Pkce.randomValue()
        store.write(
            "pending",
            JSONObject().put("verifier", verifier).put("state", state)
                .put("scope", SCOPES).put("created", System.currentTimeMillis()).toString(),
        )
        return "https://accounts.spotify.com/authorize".toUri().buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", BuildConfig.SPOTIFY_REDIRECT_URI)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", Pkce.challenge(verifier))
            .appendQueryParameter("state", state)
            .appendQueryParameter("scope", SCOPES)
            .appendQueryParameter("show_dialog", "true")
            .build()
    }

    suspend fun complete(uri: Uri): String = mutex.withLock {
        require(isSpotifyCallback(uri)) {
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
            .add("client_id", clientId)
            .add("code_verifier", pending.getString("verifier")).build()
        val previousPartnerId = store.read("token")?.let(::JSONObject)?.optString("partner_id")
            ?.takeIf { it.isNotBlank() }
        withContext(NonCancellable) {
            try {
                saveToken(tokenRequest(body), null, pending.optString("scope").ifBlank { SCOPES }, previousPartnerId)
            } catch (e: HttpFailure) {
                throw IllegalStateException("O Spotify recusou a conclusão do login (HTTP ${e.status}). Inicie a conexão novamente.", e)
            }
        }
    }

    suspend fun accessToken(forceRefresh: Boolean = false): String = mutex.withLock {
        val token = store.read("token")?.let(::JSONObject) ?: run {
            mutableState.value = AuthState()
            error("Conecte seu Spotify primeiro.")
        }
        if (!forceRefresh && token.getLong("expires_at") > System.currentTimeMillis() + 60_000) {
            mutableState.value = parseAuthState(token)
            return@withLock token.getString("access_token")
        }
        val refresh = token.optString("refresh_token").takeIf { it.isNotBlank() } ?: run {
            store.remove("token")
            mutableState.value = AuthState()
            error("Conecte seu Spotify novamente.")
        }
        val body = FormBody.Builder().add("grant_type", "refresh_token").add("refresh_token", refresh)
            .add("client_id", clientId).build()
        withContext(NonCancellable) {
            try {
                saveToken(
                    tokenRequest(body),
                    refresh,
                    token.optString("scope"),
                    token.optString("partner_id").takeIf { it.isNotBlank() },
                )
            } catch (e: HttpFailure) {
                if (e.status == 400 || e.status == 401) {
                    // Remove only the invalidated session token so an in-progress pending PKCE login is preserved.
                    store.remove("token")
                    mutableState.value = AuthState()
                }
                throw e
            }
        }
    }

    fun rememberPartner(partner: Partner) {
        val current = store.read("token")?.let(::JSONObject) ?: return
        current.put("partner_id", partner.spotifyId)
        store.write("token", current.toString())
        mutableState.value = parseAuthState(current)
    }

    @Volatile private var rateLimitedUntilMs: Long = 0L

    private suspend fun tokenRequest(body: FormBody): JSONObject {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now < rateLimitedUntilMs) {
            val remainingSec = ((rateLimitedUntilMs - now) / 1000L).coerceAtLeast(1L)
            throw HttpFailure(429, retryAfter = remainingSec.toString())
        }
        return try {
            JSONObject(
                http.newCall(
                    Request.Builder().url("https://accounts.spotify.com/api/token").post(body).identify().build()
                ).awaitText()
            )
        } catch (e: HttpFailure) {
            if (e.status == 429) {
                val waitMs = (e.retryAfter?.toLongOrNull() ?: 30L).coerceIn(1L, 86_400L) * 1000L
                rateLimitedUntilMs = android.os.SystemClock.elapsedRealtime() + waitMs
            }
            throw e
        }
    }

    private fun saveToken(
        response: JSONObject,
        existingRefresh: String?,
        existingScope: String,
        existingPartnerId: String?,
    ): String {
        val access = response.getString("access_token")
        val refresh = response.optString("refresh_token").takeIf { it.isNotBlank() } ?: existingRefresh
        val resolvedScope = response.optString("scope").takeIf { response.has("scope") } ?: existingScope
        val token = JSONObject().put("access_token", access)
            .put("expires_at", System.currentTimeMillis() + response.getLong("expires_in") * 1000)
            .put("scope", resolvedScope)
        refresh?.let { token.put("refresh_token", it) }
        existingPartnerId?.let { token.put("partner_id", it) }
        store.write("token", token.toString())
        mutableState.value = parseAuthState(token)
        return access
    }

    private fun readAuthState(): AuthState = store.read("token")?.let(::JSONObject)?.let(::parseAuthState) ?: AuthState()

    private fun parseAuthState(token: JSONObject): AuthState = AuthState(
        hasToken = token.optString("access_token").isNotBlank(),
        partner = token.optString("partner_id").takeIf { it.isNotBlank() }?.let(Couple::identify),
        scopes = token.optString("scope").split(" ").filter { it.isNotBlank() }.toSet(),
    )

    fun hasScope(scope: String): Boolean = syncState().scopes.contains(scope)

    fun needsMusicAuthorization(): Boolean {
        val scopes = syncState().scopes
        return MUSIC_SCOPES.any { !scopes.contains(it) }
    }

    companion object {
        val MUSIC_SCOPES = listOf(
            "user-read-playback-state",
            "user-modify-playback-state",
            "user-read-currently-playing",
            "user-library-read",
            "user-top-read",
            "user-read-recently-played",
        )
        val SCOPES = (listOf(
            "user-read-private",
            "app-remote-control",
            "playlist-read-private",
            "playlist-read-collaborative",
            "playlist-modify-private",
            "user-follow-read",
        ) + MUSIC_SCOPES).joinToString(" ")
    }

    fun hasSession(): Boolean = syncState().hasToken
    fun logout() {
        store.clear()
        mutableState.value = AuthState()
    }
}
