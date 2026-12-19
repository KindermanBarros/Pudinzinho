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
}
