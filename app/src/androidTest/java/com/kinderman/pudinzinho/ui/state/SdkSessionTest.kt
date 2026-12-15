package com.kinderman.pudinzinho.ui.state

import android.app.Application
import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.AppContainer
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.data.auth.SecureStore
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.data.spotify.WebPlayback
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SdkSessionTest {
    @Test fun invalidWebSessionDoesNotClearExistingPlayerTrack() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as Application
        val store = SecureStore(app)
        val container = AppContainer(app, enableStatisticsJobs = false)
        val track = MusicTrack("spotify:track:${"a".repeat(22)}", "Song", "Artist", "Album", 60_000)
        store.write("token", JSONObject().put("access_token", "expired-fixture")
            .put("expires_at", 0).put("partner_id", Couple.kinderman.spotifyId)
            .put("scope", "user-read-private").toString())
        container.player.applyWebPlayback(WebPlayback(track, false, 0, "Fixture", 0), container.player.revision)
        lateinit var model: PudinzinhoViewModel
        try {
            instrumentation.runOnMainSync { model = PudinzinhoViewModel(container) }
            val deadline = System.currentTimeMillis() + 5_000
            while (model.state.value.restoring && System.currentTimeMillis() < deadline) {
                Thread.sleep(25)
            }
            assertFalse(model.state.value.restoring)
            assertNull(model.state.value.partner)
            assertEquals(track.uri, container.player.state.value.track?.uri)
        } finally {
            instrumentation.runOnMainSync { model.logout() }
            store.clear()
        }
    }
}
