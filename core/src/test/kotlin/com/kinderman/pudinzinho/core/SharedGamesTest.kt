package com.kinderman.pudinzinho.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SharedGamesTest {
    private val k = Couple.kinderman.spotifyId
    private val l = Couple.lyndsay.spotifyId
    private val uri = "spotify:track:" + "a".repeat(22)

    @Test
    fun twoSidesKeepsSubmissionPrivateUntilBothSubmitAndDetectsOverlap() {
        val initial = TwoSidesRound(
            id = "round-1",
            trackUri = uri,
            trackTitle = "No One Noticed",
            trackArtist = "The Marías",
            createdAtMs = 1_000L,
        )
        val afterFirst = initial.submit(MomentSelection(k, 30_000L, 60_000L, "Parte favorita"))
        assertEquals(TwoSidesStatus.WAITING_PARTNER, afterFirst.status)
        assertEquals(setOf(k), afterFirst.visibleSelectionsFor(k).keys)
        assertTrue(afterFirst.visibleSelectionsFor(l).isEmpty())

        val withdrawn = afterFirst.withdraw(k)
        assertEquals(TwoSidesStatus.DRAFT, withdrawn.status)
        assertTrue(withdrawn.selections.isEmpty())

        val revealed = afterFirst.submit(MomentSelection(l, 45_000L, 90_000L, "Eu também!"))
        assertEquals(TwoSidesStatus.REVEALED, revealed.status)
        assertEquals(setOf(k, l), revealed.visibleSelectionsFor(k).keys)
        assertEquals(setOf(k, l), revealed.visibleSelectionsFor(l).keys)
        assertEquals(15_000L, revealed.overlapMs())
        assertTrue(revealed.inSync)
        assertEquals(revealed, revealed.withdraw(k))
        assertEquals(revealed, revealed.submit(MomentSelection(k, 1_000L, 2_000L, "Tamper")))
    }

    @Test
    fun capsulePresetOpenDateIsDeterministicForMonthKey() {
        val a = SoundCapsule.presetOpenAtMs("2026-12", 1)
        val b = SoundCapsule.presetOpenAtMs("2026-12", 1)
        assertEquals(a, b)
        assertTrue(SoundCapsule.presetOpenAtMs("2026-12", 6) > a)
        assertEquals(a, SoundCapsule.monthlyUnlockAtMs("2026-12"))
    }

    @Test
    fun annualCapsulePlaylistLocksTracksForOneYearAndUnlocksUpTo24Tracks() {
        val c1 = SoundCapsule("2026-01")
            .contribute(CapsuleContribution(k, uri, "Jan K", "Artist"), SoundCapsule.monthlyUnlockAtMs("2026-01"))
            .contribute(CapsuleContribution(l, "spotify:track:" + "b".repeat(22), "Jan L", "Artist"), SoundCapsule.monthlyUnlockAtMs("2026-01"))
        val unlockAt = SoundCapsule.annualUnlockAtMs(2026)

        val locked = SoundCapsule.buildAnnualPlaylists(listOf(c1), nowMs = unlockAt - 1L).single()
        assertFalse(locked.unlocked)
        assertEquals(2, locked.trackCount)
        assertTrue(locked.tracks.isEmpty())

        val unlocked = SoundCapsule.buildAnnualPlaylists(listOf(c1), nowMs = unlockAt).single()
        assertTrue(unlocked.unlocked)
        assertEquals(2, unlocked.tracks.size)
    }

    @Test
    fun twoSidesEnginePrefersCommonWeeklyTrackAndFallsBackToEitherPartner() {
        val common = ListeningPlay(uri, "Common", listOf("A"), 1_000L, 180_000L)
        val onlyA = ListeningPlay("spotify:track:" + "b".repeat(22), "Only A", listOf("B"), 2_000L, 180_000L)
        val onlyB = ListeningPlay("spotify:track:" + "c".repeat(22), "Only B", listOf("C"), 3_000L, 180_000L)

        val pickedCommon = requireNotNull(
            TwoSidesEngine.pickWeeklyTrack(listOf(common, onlyA), listOf(common, onlyB), random = Random(1)),
        )
        assertEquals(common.trackUri, pickedCommon.first.trackUri)
        assertTrue(pickedCommon.second)

        val pickedFallback = requireNotNull(
            TwoSidesEngine.pickWeeklyTrack(listOf(onlyA), listOf(onlyB), random = Random(2)),
        )
        assertTrue(pickedFallback.first.trackUri in setOf(onlyA.trackUri, onlyB.trackUri))
        assertFalse(pickedFallback.second)

        assertNull(TwoSidesEngine.pickWeeklyTrack(emptyList(), emptyList()))
    }

    @Test
    fun twoSidesContiguousVerseSelectionRejectsGapsAndAllowsContiguousToggle() {
        val (s1, ok1) = TwoSidesEngine.toggleContiguousVerse(emptySet(), 2)
        assertTrue(ok1)
        assertEquals(setOf(2), s1)

        val (s2, ok2) = TwoSidesEngine.toggleContiguousVerse(s1, 3)
        assertTrue(ok2)
        assertEquals(setOf(2, 3), s2)

        val (s3, ok3) = TwoSidesEngine.toggleContiguousVerse(s2, 5)
        assertFalse(ok3)
        assertEquals(setOf(2, 3), s3)

        val (s4, ok4) = TwoSidesEngine.toggleContiguousVerse(setOf(2, 3, 4), 3)
        assertFalse(ok4)
        assertEquals(setOf(2, 3, 4), s4)

        val (s5, ok5) = TwoSidesEngine.toggleContiguousVerse(setOf(2, 3, 4), 4)
        assertTrue(ok5)
        assertEquals(setOf(2, 3), s5)
    }

    @Test
    fun guessPlayLeaderboardAggregatesAcrossWeeks() {
        val q1 = GuessQuestion("q1", l, "P1", listOf(GuessTrack(uri, "A", "X"), GuessTrack("spotify:track:" + "b".repeat(22), "B", "Y"), GuessTrack("spotify:track:" + "c".repeat(22), "C", "Z")), uri)
        val w1 = GuessPlayWeek("2026-W49", listOf(q1)).submitAnswer(k, "q1", uri)
        val w2 = GuessPlayWeek("2026-W50", listOf(q1)).submitAnswer(k, "q1", uri).submitAnswer(l, "q1", uri)
        val board = GuessPlayEngine.leaderboard(listOf(w1, w2))
        assertEquals(k, board.first().partnerId)
        assertEquals(200, board.first().points)
        assertEquals(100, board.last().points)
    }

    @Test(expected = IllegalArgumentException::class)
    fun twoSidesRejectsInvalidTimestampRange() {
        MomentSelection(k, 60_000L, 30_000L)
    }

    @Test
    fun soundCapsuleSealsOnAgreedDateAndEnforcesOpeningTime() {
        val openAt = 10_000_000L
        var capsule = SoundCapsule(monthKey = "2026-12")
        assertEquals(CapsuleStatus.COLLECTING, capsule.status(1_000L))

        capsule = capsule.contribute(CapsuleContribution(k, uri, "Track K", "Artist K", "Oi"), proposedOpenAtMs = openAt)
        assertEquals(CapsuleStatus.COLLECTING, capsule.status(1_000L))
        assertTrue(capsule.visibleContributionsFor(l, 1_000L).isEmpty())

        capsule = capsule.contribute(
            CapsuleContribution(l, "spotify:track:" + "b".repeat(22), "Track L", "Artist L", "Amor"),
            proposedOpenAtMs = openAt + 86_400_000L,
        )
        assertEquals(CapsuleStatus.AWAITING_DATE, capsule.status(1_000L))

        capsule = capsule.agreeDate(l, openAt, nowMs = 2_000L)
        assertEquals(CapsuleStatus.SEALED, capsule.status(2_000L))
        assertEquals(openAt, capsule.agreedOpenAtMs)
        assertNull(capsule.tryOpen(openAt - 1L))

        assertEquals(CapsuleStatus.ELIGIBLE_TO_OPEN, capsule.status(openAt))
        val opened = requireNotNull(capsule.tryOpen(openAt))
        assertEquals(CapsuleStatus.OPENED, opened.status(openAt))
        assertEquals(setOf(k, l), opened.visibleContributionsFor(k, openAt).keys)
        assertEquals(setOf(k, l), opened.visibleContributionsFor(l, openAt).keys)
    }

    @Test
    fun guessPlayGeneratesDistinctThreeChoiceQuestionsAndScoresIdempotently() {
        val pool = (1..6).map { i ->
            GuessTrack("spotify:track:" + i.toString().padStart(22, 'a'), "Song $i", "Artist $i")
        }
        val partnerPlays = pool.take(2)
        val questions = GuessPlayEngine.generateQuestions(
            weekId = "2026-W50",
            targetPartnerId = l,
            partnerPlays = partnerPlays,
            distractorPool = pool,
            maxQuestions = 5,
            random = Random(42),
        )
        assertEquals(2, questions.size)
        questions.forEach { q ->
            assertEquals(3, q.options.size)
            assertEquals(3, q.options.map { it.uri }.toSet().size)
            assertTrue(q.options.any { it.uri == q.answerUri })
        }

        var week = GuessPlayWeek(weekId = "2026-W50", questions = questions)
        val q0 = questions.first()
        week = week.submitAnswer(k, q0.id, q0.answerUri)
        week = week.submitAnswer(k, q0.id, q0.answerUri) // duplicate is idempotent
        assertEquals(100, week.scoreFor(k).points)
        assertEquals(1, week.scoreFor(k).correct)
        assertEquals(1, week.scoreFor(k).answered)
    }

    @Test
    fun showMePromptsAreDiverseAvoidRecentAndRevealOnlyWhenBothAnswer() {
        val recent = ShowMePromptBank.prompts.take(5).map { it.id }.toSet()
        val drawn = ShowMePromptBank.draw(count = 5, recentIds = recent, random = Random(7))
        assertEquals(5, drawn.size)
        assertEquals(5, drawn.map { it.id }.toSet().size)
        assertTrue(drawn.none { it.id in recent })
        assertEquals(5, drawn.map { it.category }.toSet().size)

        var session = ShowMeSession(id = "s-1", promptIds = drawn.map { it.id })
        val p0 = drawn.first().id
        session = session.answer(p0, PromptAnswer(k, uri, "Song K", "Artist K", "Lembra você"))
        assertFalse(session.isRevealed(p0))
        assertTrue(session.visibleAnswersFor(p0, l).isEmpty())

        session = session.answer(p0, PromptAnswer(l, "spotify:track:" + "c".repeat(22), "Song L", "Artist L", "Nossa cara"))
        assertTrue(session.isRevealed(p0))
        assertEquals(2, session.visibleAnswersFor(p0, k).size)
        assertEquals(2, session.playableTracks().size)

        val p1 = drawn[1].id
        session = session.voteSkip(p1, k)
        assertFalse(session.isSkipped(p1))
        session = session.voteSkip(p1, l)
        assertTrue(session.isSkipped(p1))
    }
}
