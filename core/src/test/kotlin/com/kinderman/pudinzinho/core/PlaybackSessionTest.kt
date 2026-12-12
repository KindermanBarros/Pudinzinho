package com.kinderman.pudinzinho.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PlaybackSessionTest {
    private fun entry(id: String, uri: String = "song:$id", priority: Boolean = false) =
        QueueEntry(id, uri, "collection", priority)

    private fun session() = PlaybackSession(
        entries = listOf(entry("a"), entry("b"), entry("c"), entry("d")),
        currentId = "a",
        originalOrder = listOf("a", "b", "c", "d"),
    )

    @Test
    fun repeatedTracksHaveIndependentOccurrences() {
        val first = entry("first", "same:track")
        val second = entry("second", "same:track")
        val queue = PlaybackSession(entries = listOf(first, second)).remove("first")
        assertEquals(listOf(second), queue.upcoming)
        assertNotEquals(first.id, second.id)
    }

    @Test(expected = IllegalArgumentException::class)
    fun duplicateOccurrenceIdsAreRejected() {
        PlaybackSession(entries = listOf(entry("a"), entry("a")))
    }

    @Test
    fun editProtectsCurrentAndHistory() {
        val queue = session().jumpTo("b")
        assertEquals(listOf(entry("a")), queue.played)
        assertEquals(entry("b"), queue.current)
        assertEquals(queue, queue.remove("a"))
        assertEquals(queue, queue.remove("b"))
        assertEquals(queue, queue.move("c", -1))
        assertEquals(listOf("d", "c"), queue.move("c", 1).upcoming.map { it.id })
    }

    @Test
    fun priorityInsertionsResumeTheOriginalContext() {
        val queue = session().append(entry("x"), playNext = true)
            .append(entry("y"), playNext = true)
        assertEquals(listOf("x", "y", "b", "c", "d"), queue.upcoming.map { it.id })
        assertEquals(listOf("x", "y"), queue.upcoming.filter { it.priority }.map { it.id })
        assertEquals(listOf("y", "b", "c", "d"), queue.jumpTo("x").upcoming.map { it.id })
    }

    @Test
    fun movingCannotCrossPrioritySections() {
        val queue = session().append(entry("x"), playNext = true)
        assertEquals(queue, queue.move("x", 1))
        assertEquals(queue, queue.move("b", -1))
    }

    @Test
    fun undoAndRestoreKeepOccurrencesAndCurrentTrack() {
        val queue = session()
        val moved = queue.move("b", 1)
        assertEquals(queue.entries, moved.undo().entries)
        assertEquals(queue.entries, moved.restoreOriginalOrder().entries)
        assertEquals(queue.entries, queue.clearUpcoming().undo().entries)
        assertEquals(listOf("a"), queue.clearUpcoming().entries.map { it.id })
        assertEquals("a", moved.restoreOriginalOrder().currentId)
        assertEquals(queue, queue.remove("missing"))
        assertEquals(queue, queue.move("missing", 1))
    }

    @Test
    fun shuffleChangesOnlyUpcomingRegularTracks() {
        val queue = session().append(entry("x"), playNext = true)
        val shuffled = queue.shuffle(Random(7))
        assertEquals("a", shuffled.currentId)
        assertEquals("x", shuffled.upcoming.first().id)
        assertEquals(queue.entries.map { it.id }.toSet(), shuffled.entries.map { it.id }.toSet())
        assertEquals(queue.entries, shuffled.restoreOriginalOrder().entries)
    }

    @Test
    fun inFlightEditsStayPendingAfterAcknowledgingOlderRevision() {
        val original = session().beginApply()
        val edited = original.remove("b")
        val confirmed = edited.acknowledge(original.revision)
        assertEquals(original.revision, confirmed.confirmedRevision)
        assertTrue(confirmed.hasPendingChanges)
        assertNull(confirmed.applyingRevision)
        assertEquals(edited.entries, confirmed.entries)
        assertEquals(confirmed, confirmed.acknowledge(edited.revision))
    }

    @Test
    fun unchangedConfirmedRevisionDoesNotApplyAgain() {
        val applying = session().beginApply()
        val confirmed = applying.acknowledge(applying.revision)
        assertFalse(confirmed.hasPendingChanges)
        assertEquals(confirmed, confirmed.beginApply())
    }

    @Test
    fun failureRetainsEditsAndExternalConflictRejectsLateAcknowledgment() {
        val applying = session().beginApply()
        val failed = applying.failApply(applying.revision, "offline")
        assertEquals(applying.entries, failed.entries)
        assertEquals("offline", failed.error)
        assertTrue(failed.hasPendingChanges)
        val conflicted = applying.externalChange()
        assertTrue(conflicted.conflict)
        assertEquals(conflicted, conflicted.acknowledge(applying.revision))
        assertEquals(conflicted, conflicted.beginApply())
    }

    @Test
    fun lateFailureDoesNotReplaceNewerApply() {
        val first = session().beginApply()
        val second = first.acknowledge(first.revision).remove("b").beginApply()
        assertEquals(second, second.failApply(first.revision, "late failure"))
    }

    @Test
    fun cursorChangesInvalidateUndoAndDoNotFabricateAPosition() {
        val queue = session().remove("d").jumpTo("c")
        assertEquals(listOf("a", "b"), queue.played.map { it.id })
        assertEquals(queue, queue.undo())
        assertEquals(0L, queue.positionMs)
        assertEquals(queue, queue.jumpTo("missing"))
        assertEquals(12_000L, queue.checkpoint(12_000, paused = true).positionMs)
        assertTrue(queue.checkpoint(12_000, paused = true).paused)
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidCurrentOccurrenceIsRejected() {
        PlaybackSession(entries = listOf(entry("a")), currentId = "missing")
    }

    @Test(expected = IllegalArgumentException::class)
    fun negativePlaybackPositionIsRejected() {
        session().checkpoint(-1, paused = true)
    }

    @Test
    fun originalOrderKeepsAddedTracksAndDoesNotResurrectRemovedTracks() {
        val queue = session().append(entry("extra")).remove("c").move("extra", -1)
        assertEquals(listOf("a", "b", "d", "extra"),
            queue.restoreOriginalOrder().entries.map { it.id })
    }

    @Test
    fun jumpToMarksPendingWhileNaturalAdvanceDoesNot() {
        val synced = session().beginApply().acknowledge(0)
        assertFalse(synced.hasPendingChanges)
        val jumped = synced.jumpTo("c")
        assertTrue(jumped.hasPendingChanges)
        assertEquals("c", jumped.currentId)
        val advanced = synced.advanceTo("b")
        assertFalse(advanced.hasPendingChanges)
        assertEquals("b", advanced.currentId)
    }

    @Test
    fun reconcileObservedTrackHandlesNextPreviousAndNearbySkipWithoutConflict() {
        val synced = session().advanceTo("b").let { it.copy(confirmedRevision = it.revision) }
        assertEquals("b", synced.reconcileObservedTrack("song:b")?.currentId)
        assertEquals("c", synced.reconcileObservedTrack("song:c")?.currentId)
        assertEquals("a", synced.reconcileObservedTrack("song:a")?.currentId)
        assertEquals("d", synced.reconcileObservedTrack("song:d")?.currentId)
        assertNull(synced.reconcileObservedTrack("song:unrelated"))
    }
}
