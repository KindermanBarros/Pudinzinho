package com.kinderman.pudinzinho.core

import org.junit.Assert.*
import org.junit.Test

class ArtworkTest {
    @Test fun sdkImageIdentifiersBecomeDownloadableUrls() {
        val id = "a".repeat(40)
        assertEquals("https://i.scdn.co/image/$id", ArtworkSource.url("spotify:image:$id"))
        assertNull(ArtworkSource.url("spotify:image:"))
        assertNull(ArtworkSource.url("null"))
        assertEquals("file:///android_asset/cover.jpg", ArtworkSource.url("file:///android_asset/cover.jpg"))
    }

    @Test fun missingArtworkRetriesAfterFailureWithoutDuplicatingPendingRequests() {
        val policy = ArtworkRequestPolicy()
        assertTrue(policy.begin("song", 0))
        assertFalse(policy.begin("song", 1))
        policy.finish("song", false, 10)
        assertFalse(policy.begin("song", 11))
        assertTrue(policy.begin("song", 10_010))
        policy.finish("song", true, 10_011)
        assertTrue(policy.begin("song", 10_012))
    }

    @Test fun switchingTracksDoesNotBlockArtworkForTheNewSong() {
        val policy = ArtworkRequestPolicy()
        assertTrue(policy.begin("a", 0))
        assertTrue(policy.begin("b", 1))
        policy.finish("a", false, 2)
        assertFalse(policy.begin("b", 3))
        policy.clear()
        assertTrue(policy.begin("b", 4))
    }
}
