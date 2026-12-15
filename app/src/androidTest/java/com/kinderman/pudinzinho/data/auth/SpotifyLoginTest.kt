package com.kinderman.pudinzinho.data.auth

import com.kinderman.pudinzinho.data.network.HttpFailure
import com.kinderman.pudinzinho.data.spotify.SpotifyRepository

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.Pkce
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.FormBody
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Exercises the real PKCE/session/profile code with local responses, never personal accounts. */
class SpotifyLoginTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = SecureStore(context)
    private val clientId = "0".repeat(32)

    @Before fun resetSession() = store.clear()
    @After fun clearSession() = store.clear()

    @Test fun callbackExchangesPkceCodeAndLoadsBothProfilesAfterAuthRecreation() = runBlocking {
        withTimeout(10_000) {
            for (partner in Couple.members) {
                store.clear()
                val fixture = OAuthFixture(partner.spotifyId)
                val http = OkHttpClient.Builder().addInterceptor(fixture).build()
                val first = SpotifyAuth(store, http, clientId)
                val authorization = first.authorizationUri()
                assertTrue(authorization.getQueryParameter("scope")!!.split(" ").contains("user-read-private"))
                assertEquals("true", authorization.getQueryParameter("show_dialog"))
                fixture.authorization = authorization
                val callback = callback(authorization)

                // The Activity/process may have been replaced while the browser was open.
                val restored = SpotifyAuth(SecureStore(context), http, clientId)
                restored.complete(callback)
                assertEquals(partner, SpotifyRepository(restored, http).currentPartner())
                assertEquals(partner, restored.state.value.partner)
                assertTrue(restored.hasSession())
                val reopenedOffline = SpotifyAuth(SecureStore(context), OkHttpClient(), clientId)
                assertTrue(reopenedOffline.state.value.hasToken)
                assertEquals(partner, reopenedOffline.state.value.partner)
                assertEquals(1, fixture.tokenRequests)
                assertEquals(1, fixture.profileRequests)
                assertNull(store.read("pending"))

                assertNotNull(runCatching { restored.complete(callback) }.exceptionOrNull())
                assertEquals("A callback must not exchange the code twice", 1, fixture.tokenRequests)
            }
        }
    }

    @Test fun newAuthorizationDoesNotRetainThePreviousAccountsIdentity() = runBlocking {
        val fixture = OAuthFixture(Couple.lyndsay.spotifyId)
        val http = OkHttpClient.Builder().addInterceptor(fixture).build()
        val auth = SpotifyAuth(store, http, clientId)
        fixture.authorization = auth.authorizationUri()
        auth.complete(callback(fixture.authorization))
        auth.rememberPartner(Couple.kinderman)
        fixture.authorization = auth.authorizationUri()
        auth.complete(callback(fixture.authorization))
        assertNull(auth.state.value.partner)
        assertEquals(Couple.lyndsay, SpotifyRepository(auth, http).currentPartner())
    }

    @Test fun mismatchedStateNeverSendsTheCodeToSpotify() = runBlocking {
        val fixture = OAuthFixture(Couple.kinderman.spotifyId)
        val auth = SpotifyAuth(store, OkHttpClient.Builder().addInterceptor(fixture).build(), clientId)
        fixture.authorization = auth.authorizationUri()
        val error = runCatching {
            auth.complete(Uri.parse("pudinzinho://callback?code=test-code&state=wrong-state"))
        }.exceptionOrNull()
        assertNotNull(error)
        assertEquals(0, fixture.tokenRequests)
        assertFalse(auth.hasSession())
    }

    @Test fun deniedConsentDoesNotCreateASession() = runBlocking {
        val fixture = OAuthFixture(Couple.kinderman.spotifyId)
        val auth = SpotifyAuth(store, OkHttpClient.Builder().addInterceptor(fixture).build(), clientId)
        val authorization = auth.authorizationUri()
        val uri = Uri.parse("pudinzinho://callback").buildUpon()
            .appendQueryParameter("state", authorization.getQueryParameter("state"))
            .appendQueryParameter("error", "access_denied").build()
        val error = runCatching { auth.complete(uri) }.exceptionOrNull()
        assertEquals("Conexão Spotify cancelada.", error?.message)
        assertEquals(0, fixture.tokenRequests)
        assertFalse(auth.hasSession())
    }

    @Test fun profileFailureNamesTheFailedStep() = runBlocking {
        withTimeout(10_000) {
            val fixture = OAuthFixture(Couple.kinderman.spotifyId, profileStatus = 403)
            val http = OkHttpClient.Builder().addInterceptor(fixture).build()
            val auth = SpotifyAuth(store, http, clientId)
            fixture.authorization = auth.authorizationUri()
            auth.complete(callback(fixture.authorization))
            val error = runCatching { SpotifyRepository(auth, http).currentPartner() }.exceptionOrNull()
            assertTrue(error?.message.orEmpty().contains("perfil, HTTP 403"))
            assertTrue(error?.message.orEmpty().contains("Conecte novamente"))
            assertEquals(1, fixture.profileRequests)
        }
    }

    @Test fun tokenFailureNamesTheFailedStep() = runBlocking {
        withTimeout(10_000) {
            val fixture = OAuthFixture(Couple.kinderman.spotifyId, tokenStatus = 400)
            val http = OkHttpClient.Builder().addInterceptor(fixture).build()
            val auth = SpotifyAuth(store, http, clientId)
            fixture.authorization = auth.authorizationUri()
            val error = runCatching { auth.complete(callback(fixture.authorization)) }.exceptionOrNull()
            assertTrue(error?.message.orEmpty().contains("conclusão do login (HTTP 400)"))
            assertEquals(0, fixture.profileRequests)
            assertFalse(auth.hasSession())
        }
    }

    @Test fun profileRateLimitPreservesSessionAndRetriesWithoutAnotherCodeExchange() = runBlocking {
        val fixture = OAuthFixture(Couple.kinderman.spotifyId, profileStatus = 429)
        val http = OkHttpClient.Builder().addInterceptor(fixture).build()
        val auth = SpotifyAuth(store, http, clientId)
        fixture.authorization = auth.authorizationUri()
        auth.complete(callback(fixture.authorization))
        var clock = 1000L
        val repository = SpotifyRepository(auth, http) { clock }
        val failure = runCatching { repository.currentPartner() }.exceptionOrNull()
        assertTrue(failure is HttpFailure)
        failure as HttpFailure
        assertEquals(429, failure.status)
        assertEquals("120", failure.retryAfter)
        assertEquals("QUOTA_EXCEEDED", failure.reason)
        assertTrue(auth.hasSession())
        assertNull(auth.state.value.partner)
        assertNotNull(runCatching { repository.currentPartner() }.exceptionOrNull())
        assertEquals(1, fixture.profileRequests)
        clock += 120_001
        fixture.profileStatus = 200
        assertEquals(Couple.kinderman, repository.currentPartner())
        assertEquals(1, fixture.tokenRequests)
        assertEquals(2, fixture.profileRequests)
    }

    @Test fun rejectedRefreshClearsAuthStateWithoutErasingPendingLogin() = runBlocking {
        withTimeout(10_000) {
            val http = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(400).message("Revoked")
                    .body("""{"error":"invalid_grant"}""".toResponseBody("application/json".toMediaType())).build()
            }).build()
            val auth = SpotifyAuth(store, http, clientId)
            store.write("token", org.json.JSONObject().put("access_token", "expired")
                .put("refresh_token", "revoked").put("partner_id", Couple.kinderman.spotifyId)
                .put("scope", SpotifyAuth.SCOPES).put("expires_at", 0L).toString())
            assertEquals(Couple.kinderman, auth.syncState().partner)
            val pendingAuth = auth.authorizationUri()
            assertNotNull(store.read("pending"))
            val error = runCatching { auth.accessToken(forceRefresh = true) }.exceptionOrNull()
            assertTrue(error is HttpFailure)
            assertFalse(auth.state.value.hasToken)
            assertNull(auth.state.value.partner)
            assertNotNull("Pending PKCE state must survive background refresh failure", store.read("pending"))
            assertEquals(pendingAuth.getQueryParameter("state"), org.json.JSONObject(store.read("pending")!!).getString("state"))
        }
    }

    private fun callback(authorization: Uri): Uri = Uri.parse("pudinzinho://callback").buildUpon()
        .appendQueryParameter("code", "test-code")
        .appendQueryParameter("state", authorization.getQueryParameter("state")).build()

    private class OAuthFixture(
        private val spotifyId: String,
        var profileStatus: Int = 200,
        private val tokenStatus: Int = 200,
    ) : Interceptor {
        lateinit var authorization: Uri
        var tokenRequests = 0
        var profileRequests = 0

        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            val (status, json) = when (request.url.toString()) {
                "https://accounts.spotify.com/api/token" -> {
                    tokenRequests++
                    val form = request.body as FormBody
                    val fields = (0 until form.size).associate { form.name(it) to form.value(it) }
                    check(fields["grant_type"] == "authorization_code")
                    check(fields["client_id"] == "0".repeat(32))
                    check(fields["code"] == "test-code")
                    check(fields["redirect_uri"] == "pudinzinho://callback")
                    check(Pkce.challenge(fields.getValue("code_verifier")) == authorization.getQueryParameter("code_challenge"))
                    if (tokenStatus == 200) 200 to
                        """{"access_token":"fixture-access","refresh_token":"fixture-refresh","expires_in":3600}"""
                    else tokenStatus to """{"error":"invalid_grant"}"""
                }
                "https://api.spotify.com/v1/me" -> {
                    profileRequests++
                    check(request.header("Authorization") == "Bearer fixture-access")
                    val hasScope = authorization.getQueryParameter("scope")!!.split(" ").contains("user-read-private")
                    if (hasScope && profileStatus == 200) 200 to """{"id":"$spotifyId"}"""
                    else profileStatus to """{"error":{"status":$profileStatus,"reason":"QUOTA_EXCEEDED"}}"""
                }
                else -> error("Unexpected network request in login test")
            }
            return Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(status).message("Fixture")
                .apply { if (status == 429) header("Retry-After", "120") }
                .body(json.toResponseBody("application/json".toMediaType())).build()
        }
    }
}
