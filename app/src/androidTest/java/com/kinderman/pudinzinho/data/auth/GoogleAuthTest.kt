package com.kinderman.pudinzinho.data.auth

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.json.JSONObject

class GoogleAuthTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = SecureStore(context, "firebase-auth-test")
    private val replies = ArrayDeque<Pair<Int, String>>()
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val (status, body) = replies.removeFirst()
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
            .code(status).message("fixture").body(body.toResponseBody()).build()
    }.build()

    @After fun clear() { store.clear() }

    @Test fun exchangesGoogleTokenAndRestoresOnlyVerifiedAllowedIdentity() = runBlocking {
        store.clear()
        replies += 200 to """{"idToken":"firebase-token","refreshToken":"refresh","expiresIn":"3600"}"""
        replies += 200 to """{"users":[{"localId":"uid","email":"member-a@example.invalid","emailVerified":true,"providerUserInfo":[{"providerId":"google.com"}]}]}"""
        val auth = GoogleAuth(store, http, "key", "client")
        auth.exchangeGoogleToken("google-token")
        assertEquals("member-a@example.invalid", auth.session.value?.email)
        assertEquals("firebase-token", auth.accessToken())
        assertEquals("member-a@example.invalid", GoogleAuth(store, http, "key", "client").session.value?.email)
        auth.signOut()
        assertNull(auth.session.value)
        assertNull(store.read("session"))
    }

    @Test fun rejectsUnverifiedOrUnlistedAccountsWithoutPersistingTheirSession() = runBlocking {
        for ((email, verified) in listOf("denied2@example.invalid" to true, "member-a@example.invalid" to false)) {
            store.clear()
            replies += 200 to """{"idToken":"firebase-token","refreshToken":"refresh","expiresIn":"3600"}"""
            replies += 200 to """{"users":[{"localId":"uid","email":"$email","emailVerified":$verified,"providerUserInfo":[{"providerId":"google.com"}]}]}"""
            val auth = GoogleAuth(store, http, "key", "client")
            try { auth.exchangeGoogleToken("google-token"); fail() }
            catch (_: IllegalArgumentException) { }
            assertNull(auth.session.value)
            assertNull(store.read("session"))
        }
        assertTrue(replies.isEmpty())
    }

    @Test fun refreshChecksIdentityAndRejectsAnUnexpectedAccountChange() = runBlocking {
        store.clear()
        store.write("session", JSONObject().put("uid", "original-uid")
            .put("email", "member-a@example.invalid").put("idToken", "expired")
            .put("refreshToken", "refresh").put("expiresAtMs", 0).toString())
        replies += 200 to """{"id_token":"new-token","refresh_token":"new-refresh","expires_in":"3600"}"""
        replies += 200 to """{"users":[{"localId":"different-uid","email":"member-b@example.invalid","emailVerified":true,"providerUserInfo":[{"providerId":"google.com"}]}]}"""
        val auth = GoogleAuth(store, http, "key", "client")
        try { auth.accessToken(); fail() }
        catch (_: IllegalArgumentException) { }
        assertNull(auth.session.value)
        assertNull(store.read("session"))
    }
}
