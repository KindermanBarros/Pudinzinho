package com.kinderman.pudinzinho.data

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
                assertTrue(restored.hasSession())
                assertEquals(1, fixture.tokenRequests)
                assertEquals(1, fixture.profileRequests)
                assertNull(store.read("pending"))

                assertNotNull(runCatching { restored.complete(callback) }.exceptionOrNull())
                assertEquals("A callback must not exchange the code twice", 1, fixture.tokenRequests)
            }
        }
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

    private fun callback(authorization: Uri): Uri = Uri.parse("pudinzinho://callback").buildUpon()
        .appendQueryParameter("code", "test-code")
        .appendQueryParameter("state", authorization.getQueryParameter("state")).build()

    private class OAuthFixture(
        private val spotifyId: String,
        private val profileStatus: Int = 200,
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
                    else 403 to """{"error":{"status":403,"message":"Insufficient client scope"}}"""
                }
                else -> error("Unexpected network request in login test")
            }
            return Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(status).message("Fixture")
                .body(json.toResponseBody("application/json".toMediaType())).build()
        }
    }
}
