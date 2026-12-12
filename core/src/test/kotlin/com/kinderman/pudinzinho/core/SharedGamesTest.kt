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
