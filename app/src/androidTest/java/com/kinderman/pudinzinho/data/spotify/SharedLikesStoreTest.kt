package com.kinderman.pudinzinho.data.spotify

import org.junit.Assert.*
import org.junit.Test

class SharedLikesStoreTest {
    @Test fun snapshotsPreserveOnlyTrackIdsAndRejectWrongAccount() {
        val uri = "spotify:track:" + "a".repeat(22)
        val payload = SharedLikesStore.encode("partner", listOf(uri, uri))
        assertEquals(listOf(uri), SharedLikesStore.decode(payload, "partner"))
        assertTrue(runCatching { SharedLikesStore.decode(payload, "another") }.isFailure)
        assertTrue(runCatching { SharedLikesStore.encode("partner", listOf("spotify:episode:bad")) }.isFailure)
        assertFalse(payload.contains("access_token"))
    }
}
