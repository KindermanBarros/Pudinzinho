package com.kinderman.pudinzinho.data.auth

import android.content.Intent
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.kinderman.pudinzinho.BuildConfig

class SpotifyCallbackTest {
    @Test fun acceptsOnlyTheConfiguredCallbackEndpoint() {
        assertEquals("pudinzinho://callback", BuildConfig.SPOTIFY_REDIRECT_URI)
        assertTrue(isSpotifyCallback(Uri.parse("pudinzinho://callback?code=test&state=test")))
        assertTrue(isSpotifyCallback(Uri.parse("pudinzinho://callback/?code=test&state=test")))
        assertTrue(isSpotifyCallback(Uri.parse("pudinzinho://callback/?code=test&state=test#")))
        assertTrue(isSpotifyCallback(Uri.parse("pudinzinho://callback?error=access_denied&state=test")))
        listOf(
            "pudinzinho://spotify/callback?code=test",
            "pudinzinho://callback/other?code=test",
            "pudinzinho://callback.evil?code=test",
            "pudinzinho://user@callback?code=test",
            "https://callback?code=test",
            "pudinzinho://callback#fragment",
        ).forEach { assertFalse(it, isSpotifyCallback(Uri.parse(it))) }
    }

    @Test fun androidResolvesTheConfiguredCallbackToTheReceiver() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("pudinzinho://callback?code=test&state=test"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .setPackage(context.packageName)
        val activity = intent.resolveActivity(context.packageManager)
        assertNotNull(activity)
        assertEquals("com.kinderman.pudinzinho.SpotifyCallbackActivity", activity!!.className)
    }
}
