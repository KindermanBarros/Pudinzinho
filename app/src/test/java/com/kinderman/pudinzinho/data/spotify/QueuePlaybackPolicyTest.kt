package com.kinderman.pudinzinho.data.spotify

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueuePlaybackPolicyTest {
    @Test fun keepsTheNativeQueueWhenTheEntireObservedOrderMatches() {
        assertTrue(observedQueueMatches(listOf("a", "a", "b"), listOf("a", "a", "b")))
        assertTrue(observedQueueMatches(emptyList(), emptyList()))
        assertFalse(observedQueueMatches(listOf("a", "b"), listOf("b", "a")))
    }

    @Test fun removalAndClearCannotBeAcknowledgedUsingAnObservedPrefix() {
        assertFalse(observedQueueMatches(listOf("a"), listOf("a", "removed")))
        assertFalse(observedQueueMatches(emptyList(), listOf("removed")))
        assertFalse(observedQueueMatches(emptyList(), null))
        assertFalse(observedQueueMatches(listOf("a"), listOf("a", null)))
        val possiblyTruncated = List(20) { "track-$it" }
        assertFalse(observedQueueMatches(possiblyTruncated, possiblyTruncated))
    }

    @Test fun identifiesOnlyAnUnambiguousLivePlaylistPosition() {
        val songs = listOf("A", "B", "A", "C")
        assertTrue(managedCursor(songs, "A", listOf("C")) == 2)
        assertTrue(managedCursor(songs, "A", listOf("B", "A", "C")) == 0)
        assertTrue(managedCursor(songs, "A", listOf("manual")) == null)
        assertTrue(managedCursor(songs, "A", emptyList()) == null)
        assertTrue(managedCursor(songs, "C", emptyList()) == 3)
        val long = List(125) { it.toString() }
        assertTrue(managedCursor(long, "0", long.drop(1).take(20)) == 0)
    }

    @Test fun convertsSingleMovesToSpotifyPositionsAndRejectsReplacements() {
        val ids = listOf("a", "b", "c", "d")
        assertTrue(singleMove(ids, listOf("a", "c", "d", "b")) == (1 to 4))
        assertTrue(singleMove(ids, listOf("d", "a", "b", "c")) == (3 to 0))
        assertTrue(singleMove(ids, ids.dropLast(1)) == null)
        assertTrue(singleMove(ids, ids.reversed()) == null)
    }

    @Test fun incrementalEditsRespectDuplicatesAndOffsets() {
        val before = listOf("a", "b", "a", "c")
        assertTrue(removableUris(before, listOf("a", "b", "c")) == null)
        assertTrue(removableUris(before, listOf("a", "a")) == listOf("b", "c"))
        assertTrue(removableUris(before, listOf("c", "b")) == null)
        assertTrue(insertedUris(before, listOf("a", "d", "b", "a", "c")) == (1 to listOf("d")))
        assertTrue(insertedUris(before, before + "c") == (4 to listOf("c")))
        assertTrue(insertedUris(before, before.reversed() + "d") == null)
    }
}
