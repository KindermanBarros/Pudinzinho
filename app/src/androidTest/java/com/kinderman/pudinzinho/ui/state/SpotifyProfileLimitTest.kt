package com.kinderman.pudinzinho.ui.state

import android.app.Application
import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.AppContainer
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.data.auth.SecureStore
import com.kinderman.pudinzinho.data.auth.SpotifyAuth
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class SpotifyProfileLimitTest {
    @Test fun retryUsesSavedSessionAndDisplaysWaitWithoutCreatingPkceLogin() = verifyRetry(false)

    @Test fun cachedPartnerAlsoRetriesProfileWithoutCreatingPkceLogin() = verifyRetry(true)

    @Test fun missingProfileScopeStillStartsAuthorization() = verifyRetry(false, true)

    private fun verifyRetry(cachedPartner: Boolean, missingProfileScope: Boolean = false) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as Application
        val store = SecureStore(app)
        val requests = AtomicInteger()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            assertEquals("/v1/me", chain.request().url.encodedPath)
            assertEquals("Bearer profile-fixture", chain.request().header("Authorization"))
            requests.incrementAndGet()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(429).message("limited").header("Retry-After", "120")
                .body("""{"error":{"reason":"QUOTA_EXCEEDED"}}""".toResponseBody()).build()
        }.build()
        store.clear()
        store.write("token", JSONObject().put("access_token", "profile-fixture")
            .put("expires_at", System.currentTimeMillis() + 3_600_000)
            .apply { if (cachedPartner) put("partner_id", Couple.kinderman.spotifyId) }
            .put("scope", if (missingProfileScope) SpotifyAuth.SCOPES.split(" ")
                .filter { it != "user-read-private" }.joinToString(" ") else SpotifyAuth.SCOPES).toString())
        val container = AppContainer(app, http, "0".repeat(32), enableStatisticsJobs = false)
        lateinit var model: PudinzinhoViewModel
        fun awaitSession() {
            val deadline = System.currentTimeMillis() + 5000
            do { Thread.sleep(20) } while ((model.state.value.restoring || model.state.value.busy) &&
                System.currentTimeMillis() < deadline)
            assertFalse(model.state.value.restoring)
            assertFalse(model.state.value.busy)
        }
        try {
            instrumentation.runOnMainSync { model = PudinzinhoViewModel(container) }
            awaitSession()
            assertTrue(model.state.value.error.orEmpty().contains("120"))
            instrumentation.runOnMainSync {
                if (missingProfileScope) assertNotNull(model.authorizationUri())
                else assertNull(model.authorizationUri())
            }
            awaitSession()
            if (missingProfileScope) assertNotNull(store.read("pending")) else assertNull(store.read("pending"))
            assertTrue(container.auth.hasSession())
            assertEquals(if (cachedPartner) Couple.kinderman else null, model.state.value.partner)
            assertEquals(1, requests.get())
            assertTrue(model.state.value.error.orEmpty().contains("Retry-After"))
            assertFalse(model.state.value.error.orEmpty().contains("conectar novamente"))
        } finally {
            instrumentation.runOnMainSync { model.logout() }
            store.clear()
        }
    }
}
