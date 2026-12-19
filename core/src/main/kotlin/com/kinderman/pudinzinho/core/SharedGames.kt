package com.kinderman.pudinzinho.core

import kotlin.random.Random

private val REQUIRED_PARTNERS = Couple.members.map { it.spotifyId }.toSet()

// ---------------------------------------------------------------------------
// Feature 01 — Dois Lados da Mesma Música
// ---------------------------------------------------------------------------

enum class TwoSidesStatus { DRAFT, WAITING_PARTNER, REVEALED, ARCHIVED }

data class MomentSelection(
    val authorId: String,
    val startMs: Long,
    val endMs: Long,
    val note: String = "",
) {
    init {
        require(authorId.isNotBlank() && authorId.length <= 128)
        require(startMs >= 0 && endMs >= startMs)
        require(note.length <= 500)
    }
}

data class TwoSidesRound(
    val id: String,
    val trackUri: String,
    val trackTitle: String,
    val trackArtist: String,
    val imageUrl: String? = null,
    val durationMs: Long = 0L,
    val selections: Map<String, MomentSelection> = emptyMap(),
    val status: TwoSidesStatus = TwoSidesStatus.DRAFT,
    val createdAtMs: Long = 0L,
) {
    val inSync: Boolean get() = status == TwoSidesStatus.REVEALED && overlapMs() > 0L

    fun submit(selection: MomentSelection): TwoSidesRound {
        if (status == TwoSidesStatus.REVEALED || status == TwoSidesStatus.ARCHIVED) return this
        val updated = selections + (selection.authorId to selection)
        val nextStatus = if (REQUIRED_PARTNERS.all { it in updated }) {
            TwoSidesStatus.REVEALED
        } else {
            TwoSidesStatus.WAITING_PARTNER
        }
        return copy(selections = updated, status = nextStatus)
    }

    fun withdraw(authorId: String): TwoSidesRound {
        if (status == TwoSidesStatus.REVEALED || status == TwoSidesStatus.ARCHIVED) return this
        val updated = selections - authorId
        val nextStatus = if (updated.isEmpty()) TwoSidesStatus.DRAFT else TwoSidesStatus.WAITING_PARTNER
        return copy(selections = updated, status = nextStatus)
    }

    fun archive(): TwoSidesRound = copy(status = TwoSidesStatus.ARCHIVED)

    fun visibleSelectionsFor(viewerId: String): Map<String, MomentSelection> =
        if (status == TwoSidesStatus.REVEALED || status == TwoSidesStatus.ARCHIVED) selections
        else selections.filterKeys { it == viewerId }

    fun overlapMs(): Long {
        val values = selections.values.toList()
        if (values.size < 2) return 0L
        val a = values[0]
        val b = values[1]
        val start = maxOf(a.startMs, b.startMs)
        val end = minOf(a.endMs, b.endMs)
        return (end - start).coerceAtLeast(0L)
    }
}

object TwoSidesEngine {
    /**
     * Picks a random weekly track heard by both partners first (`second == true`),
     * falling back to a random track heard by either partner (`second == false`).
     */
    fun pickWeeklyTrack(
        playsA: List<ListeningPlay>,
        playsB: List<ListeningPlay>,
        excludeUris: Set<String> = emptySet(),
        random: Random = Random.Default,
    ): Pair<ListeningPlay, Boolean>? {
        val byUriA = playsA.associateBy { it.trackUri }
        val byUriB = playsB.associateBy { it.trackUri }
        val commonUris = byUriA.keys.intersect(byUriB.keys)
        if (commonUris.isNotEmpty()) {
            val fresh = commonUris - excludeUris
            val pool = (if (fresh.isNotEmpty()) fresh else commonUris).toList()
            val chosenUri = pool[random.nextInt(pool.size)]
            val track = byUriA[chosenUri] ?: byUriB[chosenUri] ?: return null
            return track to true
        }
        val allByUri = byUriA + byUriB
        if (allByUri.isEmpty()) return null
        val fresh = allByUri.keys - excludeUris
        val pool = (if (fresh.isNotEmpty()) fresh else allByUri.keys).toList()
        val chosenUri = pool[random.nextInt(pool.size)]
        return (allByUri[chosenUri] ?: return null) to false
    }

    /**
     * Toggles [index] in [selected] only if the resulting selection remains contiguous.
     * Returns `(updatedSelection, valid)` so the UI can show error feedback on gaps.
     */
    fun toggleContiguousVerse(selected: Set<Int>, index: Int): Pair<Set<Int>, Boolean> {
        if (index < 0) return selected to false
        val candidate = if (index in selected) selected - index else selected + index
        if (candidate.size <= 1) return candidate to true
        val min = candidate.min()
        val max = candidate.max()
        return if (max - min + 1 == candidate.size) candidate to true else selected to false
    }
}

// ---------------------------------------------------------------------------
// Feature 03 — Cápsula de Som
// ---------------------------------------------------------------------------

enum class CapsuleStatus { COLLECTING, AWAITING_DATE, SEALED, ELIGIBLE_TO_OPEN, OPENED, ARCHIVED }

data class CapsuleContribution(
    val authorId: String,
    val trackUri: String,
    val trackTitle: String,
    val trackArtist: String,
    val note: String = "",
    val imageUrl: String? = null,
) {
    init {
        require(authorId.isNotBlank() && authorId.length <= 128)
        require(trackUri.isNotBlank() && trackUri.length <= 256)
        require(note.length <= 1000)
    }
}

data class SoundCapsule(
    val monthKey: String,
    val contributions: Map<String, CapsuleContribution> = emptyMap(),
    val proposedOpenAtMs: Map<String, Long> = emptyMap(),
    val agreedOpenAtMs: Long? = null,
    val sealedAtMs: Long? = null,
    val openedAtMs: Long? = null,
    val archived: Boolean = false,
) {
    fun status(nowMs: Long): CapsuleStatus = when {
        archived -> CapsuleStatus.ARCHIVED
        openedAtMs != null -> CapsuleStatus.OPENED
        sealedAtMs != null && agreedOpenAtMs != null -> {
            if (nowMs >= agreedOpenAtMs) CapsuleStatus.ELIGIBLE_TO_OPEN else CapsuleStatus.SEALED
        }
        REQUIRED_PARTNERS.all { it in contributions } -> CapsuleStatus.AWAITING_DATE
        else -> CapsuleStatus.COLLECTING
    }

    fun contribute(
        contribution: CapsuleContribution,
        proposedOpenAtMs: Long,
        nowMs: Long = 0L,
    ): SoundCapsule {
        if (sealedAtMs != null || openedAtMs != null || archived) return this
        val nextContrib = contributions + (contribution.authorId to contribution)
        val nextDates = this.proposedOpenAtMs + (contribution.authorId to proposedOpenAtMs)
        return trySeal(copy(contributions = nextContrib, proposedOpenAtMs = nextDates), nowMs)
    }

    fun agreeDate(authorId: String, openAtMs: Long, nowMs: Long): SoundCapsule {
        if (sealedAtMs != null || openedAtMs != null || archived) return this
        val nextDates = proposedOpenAtMs + (authorId to openAtMs)
        return trySeal(copy(proposedOpenAtMs = nextDates), nowMs)
    }

    fun tryOpen(nowMs: Long): SoundCapsule? {
        val openAt = agreedOpenAtMs ?: return null
        if (sealedAtMs == null || nowMs < openAt) return null
        return if (openedAtMs != null) this else copy(openedAtMs = nowMs)
    }

    fun visibleContributionsFor(viewerId: String, nowMs: Long): Map<String, CapsuleContribution> =
        if (status(nowMs) == CapsuleStatus.OPENED || archived) contributions
        else contributions.filterKeys { it == viewerId }

    private fun trySeal(candidate: SoundCapsule, nowMs: Long): SoundCapsule {
        val allContributed = REQUIRED_PARTNERS.all { it in candidate.contributions }
        val dates = REQUIRED_PARTNERS.mapNotNull { candidate.proposedOpenAtMs[it] }
        return if (allContributed && dates.size == REQUIRED_PARTNERS.size && dates.toSet().size == 1) {
            candidate.copy(agreedOpenAtMs = dates.first(), sealedAtMs = nowMs.coerceAtLeast(1L))
        } else {
            candidate
        }
    }

    companion object {
        const val MAX_ANNUAL_TRACKS = 24

        /** Deterministic UTC epoch ms from the 1st of [monthKey] so both partners match on presets. */
        fun presetOpenAtMs(monthKey: String, monthsAhead: Int): Long {
            val base = java.time.YearMonth.parse(monthKey).atDay(1).plusMonths(monthsAhead.toLong())
            return base.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        }

        /** Monthly capsule unlocks 1 month later. */
        fun monthlyUnlockAtMs(monthKey: String): Long = presetOpenAtMs(monthKey, 1)

        /** Annual 24-song capsule playlist unlocks after 1 full year (Jan 1 of year + 1). */
        fun annualUnlockAtMs(year: Int): Long =
            java.time.LocalDate.of(year + 1, 1, 1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()

        fun buildAnnualPlaylists(capsules: List<SoundCapsule>, nowMs: Long): List<AnnualCapsulePlaylist> =
            capsules.groupBy { it.monthKey.substringBefore("-").toIntOrNull() }
                .entries
                .mapNotNull { (year, list) ->
                    if (year == null) return@mapNotNull null
                    val ordered = list.sortedBy { it.monthKey }
                    val allTracks = ordered.flatMap { cap ->
                        cap.contributions.entries.sortedBy { it.key }.map { it.value }
                    }.take(MAX_ANNUAL_TRACKS)
                    val unlockAt = annualUnlockAtMs(year)
                    val unlocked = nowMs >= unlockAt
                    AnnualCapsulePlaylist(
                        year = year,
                        monthCount = ordered.size,
                        trackCount = allTracks.size,
                        unlockAtMs = unlockAt,
                        unlocked = unlocked,
                        tracks = if (unlocked) allTracks else emptyList(),
                    )
                }
                .sortedByDescending { it.year }
    }
}

data class AnnualCapsulePlaylist(
    val year: Int,
    val monthCount: Int,
    val trackCount: Int,
    val unlockAtMs: Long,
    val unlocked: Boolean,
    val tracks: List<CapsuleContribution>,
)

// ---------------------------------------------------------------------------
// Feature 04 — Adivinha Quem Deu Play
// ---------------------------------------------------------------------------

data class GuessTrack(
    val uri: String,
    val title: String,
    val artist: String,
    val imageUrl: String? = null,
)

data class GuessQuestion(
    val id: String,
    val targetPartnerId: String,
    val prompt: String,
    val options: List<GuessTrack>,
    val answerUri: String,
) {
    init {
        require(options.size == 3 && options.map { it.uri }.toSet().size == 3)
        require(options.any { it.uri == answerUri })
    }
}

data class GuessScore(val points: Int, val correct: Int, val answered: Int) {
    val accuracyPercent: Int get() = if (answered == 0) 0 else (correct * 100) / answered
}

data class GuessPlayWeek(
    val weekId: String,
    val questions: List<GuessQuestion>,
    val answers: Map<String, Map<String, String>> = emptyMap(),
) {
    fun submitAnswer(playerId: String, questionId: String, chosenUri: String): GuessPlayWeek {
        if (questions.none { it.id == questionId }) return this
        val existing = answers[playerId].orEmpty()
        if (questionId in existing) return this
        return copy(answers = answers + (playerId to (existing + (questionId to chosenUri))))
    }

    fun scoreFor(playerId: String): GuessScore {
        val submitted = answers[playerId].orEmpty()
        var correct = 0
        questions.forEach { q ->
            if (submitted[q.id] == q.answerUri) correct++
        }
        return GuessScore(points = correct * 100, correct = correct, answered = submitted.size)
    }
}

object GuessPlayEngine {
    fun generateQuestions(
        weekId: String,
        targetPartnerId: String,
        partnerPlays: List<GuessTrack>,
        distractorPool: List<GuessTrack>,
        maxQuestions: Int = 5,
        random: Random = Random.Default,
    ): List<GuessQuestion> {
        val uniquePlays = partnerPlays.distinctBy { it.uri }
        val pool = distractorPool.distinctBy { it.uri }
        val targetName = Couple.identify(targetPartnerId)?.name ?: "Ela"
        val questions = mutableListOf<GuessQuestion>()
        for ((idx, answer) in uniquePlays.shuffled(random).take(maxQuestions).withIndex()) {
            val distractors = pool.filter { it.uri != answer.uri }.shuffled(random).take(2)
            if (distractors.size < 2) continue
            val options = (listOf(answer) + distractors).shuffled(random)
            questions += GuessQuestion(
                id = "$weekId-$targetPartnerId-$idx",
                targetPartnerId = targetPartnerId,
                prompt = "Qual destas músicas $targetName ouviu nesta semana?",
                options = options,
                answerUri = answer.uri,
            )
        }
        return questions
    }

    fun leaderboard(weeks: List<GuessPlayWeek>): List<GuessLeaderboardEntry> =
        Couple.members.map { partner ->
            var points = 0
            var correct = 0
            var answered = 0
            weeks.forEach { week ->
                val s = week.scoreFor(partner.spotifyId)
                points += s.points
                correct += s.correct
                answered += s.answered
            }
            GuessLeaderboardEntry(
                partnerId = partner.spotifyId,
                name = partner.name,
                points = points,
                correct = correct,
                answered = answered,
            )
        }.sortedWith(compareByDescending<GuessLeaderboardEntry> { it.points }.thenByDescending { it.correct })
}

data class GuessLeaderboardEntry(
    val partnerId: String,
    val name: String,
    val points: Int,
    val correct: Int,
    val answered: Int,
) {
    val accuracyPercent: Int get() = if (answered == 0) 0 else (correct * 100) / answered
}

// ---------------------------------------------------------------------------
// Feature 05 — Me Mostra Uma
// ---------------------------------------------------------------------------

data class PromptItem(val id: String, val category: String, val text: String)

data class PromptAnswer(
    val authorId: String,
    val trackUri: String,
    val trackTitle: String,
    val trackArtist: String,
    val note: String = "",
    val imageUrl: String? = null,
)

data class ShowMeSession(
    val id: String,
    val version: Int = ShowMePromptBank.VERSION,
    val promptIds: List<String>,
    val answers: Map<String, Map<String, PromptAnswer>> = emptyMap(),
    val skipVotes: Map<String, Set<String>> = emptyMap(),
) {
    fun answer(promptId: String, submission: PromptAnswer): ShowMeSession {
        if (promptId !in promptIds || isSkipped(promptId)) return this
        val current = answers[promptId].orEmpty()
        return copy(answers = answers + (promptId to (current + (submission.authorId to submission))))
    }

    fun voteSkip(promptId: String, authorId: String): ShowMeSession {
        if (promptId !in promptIds || isRevealed(promptId)) return this
        val current = skipVotes[promptId].orEmpty()
        return copy(skipVotes = skipVotes + (promptId to (current + authorId)))
    }

    fun isRevealed(promptId: String): Boolean =
        REQUIRED_PARTNERS.all { it in answers[promptId].orEmpty() }

    fun isSkipped(promptId: String): Boolean =
        REQUIRED_PARTNERS.all { it in skipVotes[promptId].orEmpty() }

    fun visibleAnswersFor(promptId: String, viewerId: String): Map<String, PromptAnswer> {
        val map = answers[promptId].orEmpty()
        return if (isRevealed(promptId)) map else map.filterKeys { it == viewerId }
    }

    fun playableTracks(): List<PromptAnswer> =
        promptIds.filter(::isRevealed).flatMap { answers[it].orEmpty().values }
}

/** ponytail: curated 26-prompt v1 bank covering all 13 categories; expandable without code changes. */
object ShowMePromptBank {
    const val VERSION = 1

    val prompts: List<PromptItem> = listOf(
        PromptItem("mem-1", "memories", "Qual música te lembra do nosso primeiro encontro?"),
        PromptItem("mem-2", "memories", "Qual música te lembra de um abraço nosso?"),
        PromptItem("rel-1", "relationship", "Qual música parece contar a nossa história?"),
        PromptItem("rel-2", "relationship", "Qual música te faz sentir em casa comigo?"),
        PromptItem("fut-1", "future", "Qual música deveria tocar em uma viagem nossa?"),
        PromptItem("fut-2", "future", "Qual música combina com a casa que queremos ter?"),
        PromptItem("emo-1", "emotions", "Qual música diz algo que você não consegue explicar?"),
        PromptItem("emo-2", "emotions", "Qual música você escolheria para um dia em que tudo deu errado?"),
        PromptItem("hum-1", "humor", "Qual música tocaria se nós duas fôssemos vilãs de um filme?"),
        PromptItem("hum-2", "humor", "Qual música te faz rir só de ouvir os primeiros segundos?"),
        PromptItem("nos-1", "nostalgia", "Qual música da infância você quer compartilhar comigo?"),
        PromptItem("nos-2", "nostalgia", "Qual música marcou sua adolescência?"),
        PromptItem("dis-1", "discoveries", "Qual música você gostaria de ter me apresentado?"),
        PromptItem("dis-2", "discoveries", "Qual descoberta recente você não para de ouvir?"),
        PromptItem("int-1", "intimacy", "Qual música combina com uma noite tranquila nós duas?"),
        PromptItem("int-2", "intimacy", "Qual letra parece ter sido escrita para nós?"),
        PromptItem("cin-1", "cinema", "Qual música tocaria nos créditos da nossa história?"),
        PromptItem("cin-2", "cinema", "Qual música seria a abertura da nossa série?"),
        PromptItem("day-1", "everyday", "Qual música combina com uma manhã preguiçosa juntas?"),
        PromptItem("day-2", "everyday", "Qual música é perfeita para cozinhar juntas?"),
        PromptItem("sea-1", "seasons", "Qual música tem cheiro de chuva e cobertor?"),
        PromptItem("sea-2", "seasons", "Qual música tem cara de fim de tarde de verão?"),
        PromptItem("pla-1", "places", "Qual música te lembra de um lugar que ainda queremos conhecer?"),
        PromptItem("pla-2", "places", "Qual música combina com pegar a estrada sem pressa?"),
        PromptItem("idn-1", "identity", "Qual música descreve quem você é hoje?"),
        PromptItem("idn-2", "identity", "Qual música tem a minha cara na sua opinião?"),
    )

    private val byId = prompts.associateBy { it.id }

    fun find(id: String): PromptItem? = byId[id]

    fun draw(
        count: Int = 5,
        recentIds: Set<String> = emptySet(),
        random: Random = Random.Default,
    ): List<PromptItem> {
        val eligible = prompts.filterNot { it.id in recentIds }.ifEmpty { prompts }
        val byCategory = eligible.groupBy { it.category }.values.shuffled(random)
        val picked = mutableListOf<PromptItem>()
        for (group in byCategory) {
            if (picked.size >= count) break
            picked += group.random(random)
        }
        if (picked.size < count) {
            val used = picked.map { it.id }.toSet()
            picked += eligible.filterNot { it.id in used }.shuffled(random).take(count - picked.size)
        }
        return picked.take(count)
    }
}
