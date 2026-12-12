package com.kinderman.pudinzinho.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

// ---------------------------------------------------------------------------
// Feature 02 — Cartinhas com Trilha
// ---------------------------------------------------------------------------

data class MusicalLetter(
    val id: String,
    val authorId: String,
    val recipientId: String,
    val trackUri: String,
    val trackTitle: String,
    val trackArtist: String,
    val imageUrl: String? = null,
    val timestampMs: Long,
    val message: String,
    val createdAtMs: Long,
    val discoveredAtMs: Long? = null,
    val repeatAllowed: Boolean = false,
) {
    init {
        require(id.isNotBlank() && id.length <= 128)
        require(timestampMs >= 0L)
        require(message.isNotBlank() && message.length <= 1000)
    }
}

object LetterDiscoveryEngine {
    /**
     * Detect letters whose target timestamp was crossed during active playback.
     * Supports forward seeks past the target while deduplicating by letter ID per occurrence.
     */
    fun findTriggered(
        letters: List<MusicalLetter>,
        recipientId: String,
        trackUri: String,
        previousPositionMs: Long,
        currentPositionMs: Long,
        paused: Boolean,
        shownIds: Set<String> = emptySet(),
    ): List<MusicalLetter> {
        if (paused || currentPositionMs < previousPositionMs) return emptyList()
        return letters.filter { letter ->
            letter.recipientId == recipientId &&
                letter.trackUri == trackUri &&
                letter.id !in shownIds &&
                (letter.discoveredAtMs == null || letter.repeatAllowed) &&
                letter.timestampMs in (previousPositionMs + 1L)..currentPositionMs
        }.sortedBy { it.timestampMs }
    }
}

// ---------------------------------------------------------------------------
// Feature 06 — Quase Juntas
// ---------------------------------------------------------------------------

data class CoincidenceHighlight(
    val uri: String,
    val title: String,
    val artist: String,
    val detail: String,
)

data class CoincidenceMetrics(
    val sameDayCount: Int = 0,
    val withinFiveMinutesCount: Int = 0,
    val overlappingCount: Int = 0,
    val sintoniaPercent: Int? = null,
    val topSharedTrack: CoincidenceHighlight? = null,
    val highlights: List<CoincidenceHighlight> = emptyList(),
)

object CoincidenceAnalyzer {
    private const val FIVE_MINUTES_MS = 300_000L

    fun analyze(
        playsA: List<ListeningPlay>,
        playsB: List<ListeningPlay>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): CoincidenceMetrics {
        val urisA = playsA.map { it.trackUri }.toSet()
        val urisB = playsB.map { it.trackUri }.toSet()
        val union = urisA + urisB
        val intersection = urisA.intersect(urisB)
        val sintonia = if (union.isEmpty()) null else (intersection.size * 100) / union.size

        var sameDay = 0
        var nearTime = 0
        var overlapping = 0
        val seenSameDay = mutableSetOf<Pair<String, LocalDate>>()
        val highlights = mutableListOf<CoincidenceHighlight>()

        val bByUri = playsB.groupBy { it.trackUri }
        for (a in playsA) {
            val dayA = Instant.ofEpochMilli(a.playedAtMs).atZone(zone).toLocalDate()
            val endA = a.playedAtMs + a.durationMs.coerceAtLeast(30_000L)
            for (b in bByUri[a.trackUri].orEmpty()) {
                val dayB = Instant.ofEpochMilli(b.playedAtMs).atZone(zone).toLocalDate()
                if (dayA == dayB && seenSameDay.add(a.trackUri to dayA)) {
                    sameDay++
                    highlights += CoincidenceHighlight(
                        a.trackUri, a.title, a.artists.joinToString(", "), "Vocês duas ouviram em $dayA",
                    )
                }
                val diff = kotlin.math.abs(a.playedAtMs - b.playedAtMs)
                if (diff <= FIVE_MINUTES_MS) nearTime++
                val endB = b.playedAtMs + b.durationMs.coerceAtLeast(30_000L)
                if (maxOf(a.playedAtMs, b.playedAtMs) < minOf(endA, endB)) overlapping++
            }
        }

        val combinedCounts = (playsA + playsB).filter { it.trackUri in intersection }.groupBy { it.trackUri }
        val top = combinedCounts.maxByOrNull { it.value.size }?.value?.firstOrNull()?.let { sample ->
            CoincidenceHighlight(
                sample.trackUri, sample.title, sample.artists.joinToString(", "),
                "${combinedCounts[sample.trackUri]?.size ?: 0} reproduções juntas",
            )
        }

        return CoincidenceMetrics(
            sameDayCount = sameDay,
            withinFiveMinutesCount = nearTime,
            overlappingCount = overlapping,
            sintoniaPercent = sintonia,
            topSharedTrack = top,
            highlights = highlights.take(10),
        )
    }
}

// ---------------------------------------------------------------------------
// Feature 07 — Mapa das Nossas Músicas (4 layers; no Nossas Viagens / no routes)
// ---------------------------------------------------------------------------

enum class MapLayer { LEMBRANCAS, NOSSA_PRESENCA, ALBUM_GEOGRAFICO, NOSSO_FUTURO }

data class PlaceMemoryEntry(
    val id: String,
    val authorId: String,
    val dateIso: String,
    val note: String,
    val trackUri: String? = null,
    val trackTitle: String? = null,
    val trackArtist: String? = null,
    val imageUrl: String? = null,
)

data class MemoryPlace(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val future: Boolean = false,
    val favorite: Boolean = false,
    val entries: List<PlaceMemoryEntry> = emptyList(),
) {
    init {
        require(name.isNotBlank() && name.length <= 120)
        require(lat in -90.0..90.0 && lon in -180.0..180.0)
    }

    fun addEntry(entry: PlaceMemoryEntry): MemoryPlace = copy(entries = entries + entry)
    fun convertToVisited(): MemoryPlace = copy(future = false)
    fun toggleFavorite(): MemoryPlace = copy(favorite = !favorite)
}

object MapPlaceEngine {
    fun filter(
        places: List<MemoryPlace>,
        layer: MapLayer,
        query: String = "",
        favoritesOnly: Boolean = false,
    ): List<MemoryPlace> {
        val needle = query.trim().lowercase()
        return places.filter { place ->
            val layerMatch = when (layer) {
                MapLayer.NOSSO_FUTURO -> place.future
                else -> !place.future
            }
            val favMatch = !favoritesOnly || place.favorite
            val textMatch = needle.isEmpty() ||
                place.name.lowercase().contains(needle) ||
                place.entries.any { it.note.lowercase().contains(needle) || (it.trackTitle?.lowercase()?.contains(needle) == true) }
            layerMatch && favMatch && textMatch
        }
    }

    fun combinedSoundtrack(places: List<MemoryPlace>): List<PlaceMemoryEntry> =
        places.flatMap { it.entries }.filter { !it.trackUri.isNullOrBlank() }
}

// ---------------------------------------------------------------------------
// Feature 08 — Créditos Finais
// ---------------------------------------------------------------------------

data class DiaryEntry(
    val id: String,
    val dateIso: String,
    val authorId: String,
    val caption: String,
    val trackUri: String? = null,
    val trackTitle: String? = null,
    val trackArtist: String? = null,
    val imageUrl: String? = null,
)

data class WeeklyCreditsChapter(
    val dateIso: String,
    val notes: List<DiaryEntry>,
    val trackUri: String?,
    val trackTitle: String?,
    val trackArtist: String?,
    val imageUrl: String?,
)

data class WeeklyCreditsSnapshot(
    val weekStartIso: String,
    val chapters: List<WeeklyCreditsChapter>,
) {
    val soundtrackUris: List<String> get() = chapters.mapNotNull { it.trackUri }
}

object WeeklyCreditsBuilder {
    fun build(
        weekStartIso: String,
        diaryEntries: List<DiaryEntry>,
        plays: List<ListeningPlay>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): WeeklyCreditsSnapshot {
        val start = LocalDate.parse(weekStartIso)
        val usedTracks = mutableSetOf<String>()
        val chapters = mutableListOf<WeeklyCreditsChapter>()

        for (offset in 0L..6L) {
            val day = start.plusDays(offset)
            val dayIso = day.toString()
            val dayNotes = diaryEntries.filter { it.dateIso == dayIso }
            val explicitTrack = dayNotes.firstOrNull { !it.trackUri.isNullOrBlank() }
            val dayPlays = plays.filter { Instant.ofEpochMilli(it.playedAtMs).atZone(zone).toLocalDate() == day }
            val rankedPlays = dayPlays.groupBy { it.trackUri }.values
                .sortedByDescending { group -> group.sumOf { it.durationMs.coerceAtLeast(30_000L) } }

            val chosenPlay = if (explicitTrack == null) {
                rankedPlays.firstOrNull { it.first().trackUri !in usedTracks }?.first()
                    ?: rankedPlays.firstOrNull()?.first()
            } else null

            val trackUri = explicitTrack?.trackUri ?: chosenPlay?.trackUri
            val trackTitle = explicitTrack?.trackTitle ?: chosenPlay?.title
            val trackArtist = explicitTrack?.trackArtist ?: chosenPlay?.artists?.joinToString(", ")
            val imageUrl = explicitTrack?.imageUrl

            if (dayNotes.isEmpty() && trackUri == null) continue // Neither -> omit day
            trackUri?.let { usedTracks += it }

            chapters += WeeklyCreditsChapter(
                dateIso = dayIso,
                notes = dayNotes,
                trackUri = trackUri,
                trackTitle = trackTitle,
                trackArtist = trackArtist,
                imageUrl = imageUrl,
            )
        }
        return WeeklyCreditsSnapshot(weekStartIso, chapters)
    }
}
