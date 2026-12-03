package com.kinderman.pudinzinho.data.tts

import android.content.ComponentName
import android.content.Context
import android.media.AudioAttributes as AndroidAudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import androidx.annotation.MainThread
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.core.content.ContextCompat
import com.google.common.util.concurrent.ListenableFuture
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import android.os.SystemClock
import com.kinderman.pudinzinho.core.EtaTracker
import com.kinderman.pudinzinho.core.computeBlendedProgress
import com.kinderman.pudinzinho.core.BookChapter
import com.kinderman.pudinzinho.core.OrpheusCodec
import com.kinderman.pudinzinho.data.SpotifyPlayer
import com.kinderman.pudinzinho.data.StoredBook
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class SynthesisSubUnit(
    val text: String,
    val pauseMs: Int,
)

data class NarratableSentence(
    val chapterIndex: Int,
    val paragraphIndex: Int,
    val globalIndex: Int,
    val chunkIndex: Int,
    val text: String,
    val pauseMs: Int,
    val units: List<SynthesisSubUnit> = listOf(SynthesisSubUnit(text, pauseMs)),
)

object AudiobookSentencePlanner {
    /** Final synthesis-unit indices for complete paragraphs in ordered chapter segments. */
    fun paragraphEndIndices(segments: List<NarratableSentence>): Set<Int> =
        segments.indices.filter { index ->
            val next = segments.getOrNull(index + 1)
            next == null || next.chapterIndex != segments[index].chapterIndex ||
                next.paragraphIndex != segments[index].paragraphIndex
        }.toSet()

    private const val KOKORO_MAX_UNIT_CHARS = 200
    private const val KOKORO_MIN_MERGE_CHARS = 65
    private const val ORPHEUS_MAX_UNIT_CHARS = 130
    private const val ORPHEUS_MIN_MERGE_CHARS = 55
    private const val SENTENCE_PAUSE_MS = 140
    private const val CLAUSE_PAUSE_MS = 80
    private const val COMMA_FALLBACK_PAUSE_MS = 45
    private const val SPACE_FALLBACK_PAUSE_MS = 25
    private const val PARAGRAPH_END_PAUSE_MS = 340

    fun flattenChapter(
        chapter: BookChapter,
        startGlobalSentenceIndex: Int? = null,
        engine: TtsEngineType = TtsEngineType.KOKORO,
    ): List<NarratableSentence> {
        val maxUnitChars = if (engine == TtsEngineType.ORPHEUS) ORPHEUS_MAX_UNIT_CHARS else KOKORO_MAX_UNIT_CHARS
        val minMergeChars = if (engine == TtsEngineType.ORPHEUS) ORPHEUS_MIN_MERGE_CHARS else KOKORO_MIN_MERGE_CHARS
        val out = ArrayList<NarratableSentence>()
        for (paragraph in chapter.paragraphs) {
            val nonBlank = paragraph.sentences.filter { s -> s.text.any { it.isLetterOrDigit() } }
            if (nonBlank.isEmpty()) continue
            if (startGlobalSentenceIndex != null && nonBlank.last().globalIndex < startGlobalSentenceIndex) {
                continue
            }
            val paragraphGlobalIndex = nonBlank.first().globalIndex
            val units = buildParagraphUnits(nonBlank.map { it.text }, maxUnitChars, minMergeChars)
            if (units.isEmpty()) continue
            if (engine == TtsEngineType.ORPHEUS) {
                units.forEachIndexed { uIdx, unit ->
                    out.add(
                        NarratableSentence(
                            chapterIndex = chapter.index,
                            paragraphIndex = paragraph.index,
                            globalIndex = paragraphGlobalIndex,
                            chunkIndex = uIdx,
                            text = unit.text,
                            pauseMs = unit.pauseMs,
                            units = listOf(unit),
                        ),
                    )
                }
            } else {
                val fullText = nonBlank.joinToString(" ") { it.text.trim() }
                out.add(
                    NarratableSentence(
                        chapterIndex = chapter.index,
                        paragraphIndex = paragraph.index,
                        globalIndex = paragraphGlobalIndex,
                        chunkIndex = 0,
                        text = fullText,
                        pauseMs = PARAGRAPH_END_PAUSE_MS,
                        units = units,
                    ),
                )
            }
        }
        return out
    }

    fun buildParagraphUnits(
        rawSentences: List<String>,
        maxUnitChars: Int = KOKORO_MAX_UNIT_CHARS,
        minMergeChars: Int = KOKORO_MIN_MERGE_CHARS,
    ): List<SynthesisSubUnit> {
        val fine = rawSentences.flatMap { splitFineSentences(it) }.filter { s -> s.any { it.isLetterOrDigit() } }
        if (fine.isEmpty()) return emptyList()

        val units = ArrayList<SynthesisSubUnit>()
        val buffer = StringBuilder()

        fun flushBuffer(pauseMs: Int) {
            if (buffer.isNotEmpty()) {
                units.add(SynthesisSubUnit(buffer.toString(), pauseMs))
                buffer.clear()
            }
        }

        for (sentence in fine) {
            val clean = sentence.trim()
            if (clean.length > maxUnitChars) {
                flushBuffer(SENTENCE_PAUSE_MS)
                units.addAll(splitOversizeSentenceBalanced(clean, maxUnitChars))
            } else if (buffer.isEmpty()) {
                buffer.append(clean)
            } else if (buffer.length < minMergeChars && buffer.length + 1 + clean.length <= maxUnitChars) {
                buffer.append(' ').append(clean)
            } else {
                flushBuffer(SENTENCE_PAUSE_MS)
                buffer.append(clean)
            }
        }
        flushBuffer(PARAGRAPH_END_PAUSE_MS)
        if (units.isNotEmpty()) {
            val last = units.last()
            units[units.lastIndex] = last.copy(pauseMs = PARAGRAPH_END_PAUSE_MS)
        }
        return units
    }

    fun splitFineSentences(raw: String): List<String> {
        val text = raw.trim()
        if (text.isEmpty()) return emptyList()
        val result = ArrayList<String>()
        var start = 0
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch !in ".!?…") {
                i++
                continue
            }
            var end = i + 1
            while (end < text.length && text[end] in ".!?…\"'”’»)—–]") end++
            if (end == text.length || text[end].isWhitespace()) {
                val piece = text.substring(start, end).trim()
                if (piece.any { it.isLetterOrDigit() }) result.add(piece)
                while (end < text.length && text[end].isWhitespace()) end++
                start = end
            }
            i = end
        }
        if (start < text.length) {
            val tail = text.substring(start).trim()
            if (tail.any { it.isLetterOrDigit() }) result.add(tail)
        }
        return result
    }

    fun splitOversizeSentenceBalanced(
        text: String,
        maxChars: Int = KOKORO_MAX_UNIT_CHARS,
        finalPauseMs: Int = SENTENCE_PAUSE_MS,
    ): List<SynthesisSubUnit> {
        val clean = text.trim()
        if (clean.isEmpty() || clean.none { it.isLetterOrDigit() }) return emptyList()
        if (clean.length <= maxChars) return listOf(SynthesisSubUnit(clean, finalPauseMs))

        val result = ArrayList<SynthesisSubUnit>()
        var remaining = clean
        val minCut = (maxChars * 2 / 5).coerceAtLeast(32)
        while (remaining.length > maxChars) {
            val window = remaining.substring(0, maxChars)
            val primaryIdx = window.lastIndexOfAny(charArrayOf(';', ':', '—', '–'))
            val commaIdx = window.lastIndexOf(',')
            val spaceIdx = window.lastIndexOf(' ')
            val (cutIdx, pauseMs) = when {
                primaryIdx >= minCut -> (primaryIdx + 1) to CLAUSE_PAUSE_MS
                commaIdx >= minCut -> (commaIdx + 1) to COMMA_FALLBACK_PAUSE_MS
                spaceIdx >= minCut -> spaceIdx to SPACE_FALLBACK_PAUSE_MS
                else -> maxChars to SPACE_FALLBACK_PAUSE_MS
            }
            val piece = remaining.substring(0, cutIdx).trim()
            if (piece.any { it.isLetterOrDigit() }) {
                result.add(SynthesisSubUnit(piece, pauseMs))
            }
            remaining = remaining.substring(cutIdx).trimStart()
        }
        if (remaining.any { it.isLetterOrDigit() }) {
            result.add(SynthesisSubUnit(remaining, finalPauseMs))
        }
        return result
    }
}

data class TtsPlaybackUiState(
    val activeEngine: TtsEngineType = TtsEngineType.KOKORO,
    val activePackageId: String = "kokoro-q8",
    val voiceId: String = "pf_dora",
    val language: String = "pt-br",
    val speed: Float = 1.0f,
    val useGpu: Boolean = false,
    val isSynthesizing: Boolean = false,
    val isGenerating: Boolean = false,
    val synthesisProgress: Float = 0f,
    val generatedParagraphs: Int = 0,
    val totalParagraphs: Int = 0,
    val synthesisEtaText: String? = null,
    val isPlaying: Boolean = false,
    val activeBookId: String? = null,
    val activeChapterIndex: Int = 0,
    val activeParagraphIndex: Int = -1,
    val activeSentenceGlobalIndex: Int = -1,
    val lastMetrics: SynthesisMetrics? = null,
    val error: String? = null,
)

data class BookPreRenderUiState(
    val bookId: String? = null,
    val bookTitle: String = "",
    val isRunning: Boolean = false,
    val completedParagraphs: Int = 0,
    val totalParagraphs: Int = 0,
    val progress: Float = 0f,
    val etaText: String? = null,
    val error: String? = null,
)

data class BookPreRenderSummary(
    val bookId: String,
    val cachedParagraphs: Int,
    val totalParagraphs: Int,
) {
    val isComplete: Boolean get() = totalParagraphs > 0 && cachedParagraphs >= totalParagraphs
    val fraction: Float get() = if (totalParagraphs > 0) cachedParagraphs.toFloat() / totalParagraphs.toFloat() else 0f
}

/**
 * Coordinates GGML synthesis (`EdgeTtsBridge`), thermal throttling (`ThermalScheduler`),
 * Opus caching (`OpusAudioCache`), `AudioFocus` (pausing Spotify), and Media3 `ExoPlayer` playback.
 */
class TtsPlaybackController(
    private val context: Context,
    private val modelManager: TtsModelManager,
    private val thermalScheduler: ThermalScheduler,
    private val opusCache: OpusAudioCache,
    private val spotifyPlayer: SpotifyPlayer,
    private val synthesisOverride: ((String, String, String, Float, Boolean, String, Int) -> Pair<File, SynthesisMetrics>)? = null,
) {
    private val mutableState = MutableStateFlow(TtsPlaybackUiState())
    val state = mutableState.asStateFlow()
    private val mutablePreRenderState = MutableStateFlow(BookPreRenderUiState())
    val preRenderState = mutablePreRenderState.asStateFlow()

    private val audioManager = context.getSystemService(AudioManager::class.java)
    private var exoPlayer: ExoPlayer? = null
    private var mediaControllerFuture: ListenableFuture<MediaController>? = null
    private var kokoroHandle: Long = 0L
    private var orpheusHandle: Long = 0L
    private var loadedKokoroPkg: String? = null
    private var loadedOrpheusPkg: String? = null
    private var synthJob: Job? = null
    private var preRenderJob: Job? = null

    private var currentBook: StoredBook? = null
    private var currentScope: CoroutineScope? = null
    private var lookaheadCompletedChapter: Boolean = false
    @Volatile private var userWantsPlay: Boolean = false
    private val itemDurationsMs = ArrayList<Long>()
    private var bookmarkListener: ((String, Int, Int) -> Unit)? = null
    private val synthDispatcher = Dispatchers.Default.limitedParallelism(1)
    private val engineMutex = kotlinx.coroutines.sync.Mutex()
    private var warmUpJob: Job? = null

    fun isBusyGenerating(): Boolean =
        state.value.isSynthesizing || state.value.isGenerating || preRenderState.value.isRunning

    fun cancelGeneration() {
        EdgeTtsBridge.abortOrpheus(orpheusHandle)
        synthJob?.cancel()
        synthJob = null
        mutableState.update {
            it.copy(
                isSynthesizing = false,
                isGenerating = false,
                synthesisProgress = 0f,
                generatedParagraphs = 0,
                totalParagraphs = 0,
                synthesisEtaText = null,
            )
        }
    }

    @MainThread
    fun getOrCreatePlayer(): ExoPlayer {
        val existing = exoPlayer
        if (existing != null) return existing
        return ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(),
                true,
            )
            .build()
            .also { player ->
                player.addListener(object : Player.Listener {
                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        val parts = mediaItem?.mediaId?.split('|') ?: return
                        if (parts.size >= 4 && parts[0] == "book") {
                            val bookId = parts[1]
                            val chIdx = parts[2].toIntOrNull() ?: return
                            val sentIdx = parts[3].toIntOrNull() ?: return
                            val paraIdx = parts.getOrNull(4)?.toIntOrNull() ?: -1
                            val prev = state.value
                            val changed = prev.activeBookId != bookId ||
                                prev.activeChapterIndex != chIdx ||
                                prev.activeSentenceGlobalIndex != sentIdx
                            mutableState.update {
                                it.copy(
                                    activeBookId = bookId,
                                    activeChapterIndex = chIdx,
                                    activeParagraphIndex = paraIdx,
                                    activeSentenceGlobalIndex = sentIdx,
                                )
                            }
                            if (changed) {
                                bookmarkListener?.invoke(bookId, chIdx, sentIdx)
                            }
                        }
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        mutableState.update { it.copy(isPlaying = isPlaying) }
                    }

                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        android.util.Log.w("EdgeTTS", "ExoPlayer error at item=${player.currentMediaItemIndex}: ${error.message}")
                        if (userWantsPlay && player.currentMediaItemIndex + 1 < player.mediaItemCount) {
                            player.seekTo(player.currentMediaItemIndex + 1, 0L)
                            player.prepare()
                            player.play()
                        } else {
                            mutableState.update { it.copy(isPlaying = false, isSynthesizing = false) }
                        }
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED) {
                            if (lookaheadCompletedChapter) {
                                val book = currentBook ?: return
                                val scope = currentScope ?: return
                                val nextChapter = state.value.activeChapterIndex + 1
                                if (nextChapter < book.chapters.size) {
                                    val st = state.value
                                    narrateBook(
                                        scope = scope,
                                        book = book,
                                        chapterIndex = nextChapter,
                                        startGlobalSentenceIndex = null,
                                        packageId = st.activePackageId,
                                        voiceId = st.voiceId,
                                        speed = st.speed,
                                        useGpu = st.useGpu,
                                        onBookmark = bookmarkListener ?: { _, _, _ -> },
                                    )
                                } else {
                                    userWantsPlay = false
                                    mutableState.update { it.copy(isPlaying = false, isSynthesizing = false) }
                                }
                            } else if (userWantsPlay) {
                                mutableState.update { it.copy(isSynthesizing = true) }
                            }
                        }
                    }
                })
                exoPlayer = player
            }
    }

    private fun requestFocusAndPauseSpotify() {
        if (!spotifyPlayer.state.value.paused && spotifyPlayer.state.value.connected) {
            spotifyPlayer.toggle()
        }
        val attrs = AndroidAudioAttributes.Builder()
            .setUsage(AndroidAudioAttributes.USAGE_MEDIA)
            .setContentType(AndroidAudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .build()
        audioManager?.requestAudioFocus(req)
    }

    fun speakSample(scope: CoroutineScope, text: String, packageId: String, voiceId: String, language: String, speed: Float, useGpu: Boolean) {
        if (isBusyGenerating()) return
        synthJob?.cancel()
        currentBook = null
        lookaheadCompletedChapter = false
        synthJob = scope.launch {
            mutableState.update {
                it.copy(
                    activePackageId = packageId,
                    voiceId = voiceId,
                    language = language,
                    speed = speed,
                    useGpu = useGpu,
                    isSynthesizing = true,
                    isGenerating = true,
                    synthesisProgress = 0f,
                    error = null,
                )
            }
            try {
                val (audioFile, metrics) = withContext(synthDispatcher) {
                    engineMutex.withLock {
                        synthesizeOrOverride(packageId, voiceId, language, speed, useGpu, text, 180, preferFastWav = true)
                    }
                }
                withContext(Dispatchers.Main) {
                    requestFocusAndPauseSpotify()
                    val player = getOrCreatePlayer()
                    player.setMediaItem(MediaItem.fromUri(Uri.fromFile(audioFile)))
                    player.prepare()
                    player.play()
                }
                mutableState.update {
                    it.copy(
                        isSynthesizing = false,
                        isGenerating = false,
                        synthesisProgress = 1f,
                        isPlaying = true,
                        lastMetrics = metrics,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.update {
                    it.copy(
                        isSynthesizing = false,
                        isGenerating = false,
                        synthesisProgress = 0f,
                        isPlaying = false,
                        error = e.message ?: "Falha na síntese neural.",
                    )
                }
            }
        }
    }

    fun narrateBook(
        scope: CoroutineScope,
        book: StoredBook,
        chapterIndex: Int,
        startGlobalSentenceIndex: Int? = null,
        packageId: String,
        voiceId: String,
        speed: Float,
        useGpu: Boolean,
        onBookmark: (bookId: String, chapterIndex: Int, sentenceGlobalIndex: Int) -> Unit = { _, _, _ -> },
    ) {
        if (isBusyGenerating()) return
        val chapter = book.chapters.getOrNull(chapterIndex) ?: return
        val pkgEngine = modelManager.listPackages().firstOrNull { it.id == packageId }?.engine ?: TtsEngineType.KOKORO
        val sentences = AudiobookSentencePlanner.flattenChapter(chapter, startGlobalSentenceIndex, pkgEngine)
        if (sentences.isEmpty()) return
        val startIdx = 0

        synthJob?.cancel()
        preRenderJob?.cancel()
        currentBook = book
        currentScope = scope
        bookmarkListener = onBookmark
        lookaheadCompletedChapter = false
        userWantsPlay = true

        val language = book.summary.language.ifBlank { "pt-br" }

        synthJob = scope.launch {
            val paragraphEnds = AudiobookSentencePlanner.paragraphEndIndices(sentences)
            val totalChapterParas = paragraphEnds.size.coerceAtLeast(1)
            val totalChapterChars = (startIdx until sentences.size).sumOf { sentences[it].text.length.coerceAtLeast(1) }.toLong()
            val chapterEta = EtaTracker().apply { reset(0L, SystemClock.elapsedRealtime()) }
            var doneChapterParas = 0
            var doneChapterChars = 0L
            mutableState.update {
                it.copy(
                    activeEngine = pkgEngine,
                    activePackageId = packageId,
                    voiceId = voiceId,
                    language = language,
                    speed = speed,
                    useGpu = useGpu,
                    activeBookId = book.summary.id,
                    activeChapterIndex = chapterIndex,
                    activeParagraphIndex = sentences[startIdx].paragraphIndex,
                    activeSentenceGlobalIndex = sentences[startIdx].globalIndex,
                    isSynthesizing = true,
                    isGenerating = true,
                    synthesisProgress = 0f,
                    generatedParagraphs = 0,
                    totalParagraphs = totalChapterParas,
                    synthesisEtaText = null,
                    error = null,
                )
            }
            try {
                connectMediaService()
                withContext(Dispatchers.Main) {
                    requestFocusAndPauseSpotify()
                    val player = getOrCreatePlayer()
                    player.stop()
                    player.clearMediaItems()
                    itemDurationsMs.clear()
                }

                val persistentDir = bookAudioDir(book.summary.id, packageId, voiceId)
                for (i in startIdx until sentences.size) {
                    var schedule = thermalScheduler.schedule(preferGpu = useGpu)
                    if (i > startIdx) {
                        while (true) {
                            val bufferedParas = withContext(Dispatchers.Main) {
                                val player = getOrCreatePlayer()
                                val curIdx = player.currentMediaItemIndex.coerceAtLeast(0)
                                val ids = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
                                countBufferedParagraphsAhead(ids, curIdx)
                            }
                            val targetPara = sentences[i].paragraphIndex
                            val playingPara = state.value.activeParagraphIndex
                            if (targetPara == playingPara || bufferedParas < LOOKAHEAD_PARAGRAPH_BUFFER) {
                                break
                            }
                            if (state.value.isGenerating) {
                                mutableState.update { it.copy(isGenerating = false) }
                            }
                            delay(200L)
                        }
                        if (!state.value.isGenerating) {
                            mutableState.update { it.copy(isGenerating = true) }
                        }
                        schedule = thermalScheduler.schedule(
                            preferGpu = useGpu,
                            isLargeLlm = pkgEngine == TtsEngineType.ORPHEUS,
                        )
                        if (schedule.cooldownMs > 0L) delay(schedule.cooldownMs)
                    }

                    val sent = sentences[i]
                    val sentChars = sent.text.length.coerceAtLeast(1).toLong()
                    val (audioFile, metrics) = withContext(synthDispatcher) {
                        engineMutex.withLock {
                            synthesizeParagraphOrOverride(
                                packageId = packageId,
                                voiceId = voiceId,
                                language = language,
                                speed = speed,
                                useGpu = schedule.preferGpu,
                                sent = sent,
                                persistentDir = persistentDir,
                                preferFastWav = true,
                                onIntraProgress = { intra ->
                                    val blended = computeBlendedProgress(doneChapterChars, sentChars, intra, totalChapterChars)
                                    val eta = chapterEta.update(
                                        doneChapterChars + (sentChars * intra).toLong(),
                                        totalChapterChars,
                                        SystemClock.elapsedRealtime(),
                                    )
                                    mutableState.update {
                                        it.copy(
                                            synthesisProgress = if (i == startIdx && it.isSynthesizing) intra else blended,
                                            synthesisEtaText = eta.formattedEta,
                                        )
                                    }
                                },
                                isCancelled = { coroutineContext[Job]?.isActive != true },
                            )
                        }
                    }
                    if (i in paragraphEnds) doneChapterParas++
                    doneChapterChars += sentChars
                    val afterEta = chapterEta.update(doneChapterChars, totalChapterChars, SystemClock.elapsedRealtime())
                    mutableState.update {
                        it.copy(
                            generatedParagraphs = doneChapterParas,
                            synthesisProgress = afterEta.fraction,
                            synthesisEtaText = afterEta.formattedEta,
                        )
                    }
                    if (!audioFile.isFile || audioFile.length() <= 44L) {
                        android.util.Log.w("EdgeTTS", "Skipping empty audio for para=${sent.paragraphIndex}")
                        continue
                    }
                    android.util.Log.i(
                        "EdgeTTS",
                        "pkg=$packageId idx=${i - startIdx} units=${sent.units.size} len=${sent.text.length} load=${metrics.loadMs}ms synth=${metrics.synthMs}ms audio=${metrics.audioDurationMs}ms rtf=${"%.2f".format(Locale.ROOT, metrics.rtf)}",
                    )
                    val item = MediaItem.Builder()
                        .setMediaId("book|${book.summary.id}|$chapterIndex|${sent.globalIndex}|${sent.paragraphIndex}|${sent.chunkIndex}")
                        .setUri(Uri.fromFile(audioFile))
                        .setMediaMetadata(
                            MediaMetadata.Builder()
                                .setTitle(book.summary.title)
                                .setArtist(chapter.title)
                                .setDisplayTitle(sent.text)
                                .build()
                        )
                        .build()

                    withContext(Dispatchers.Main) {
                        val player = getOrCreatePlayer()
                        val newIndex = player.mediaItemCount
                        itemDurationsMs.add(metrics.audioDurationMs.coerceAtLeast(250L))
                        player.addMediaItem(item)
                        if (i == startIdx) {
                            player.prepare()
                            player.play()
                        } else if (userWantsPlay && (player.playbackState == Player.STATE_ENDED || player.playbackState == Player.STATE_IDLE || !player.isPlaying)) {
                            if (player.playbackState == Player.STATE_ENDED || player.playbackState == Player.STATE_IDLE) {
                                player.seekTo(newIndex, 0L)
                                player.prepare()
                            }
                            player.play()
                        }
                    }
                    if (i == startIdx || state.value.isSynthesizing) {
                        mutableState.update { it.copy(isSynthesizing = false, lastMetrics = metrics) }
                    }
                    if (i == startIdx) {
                        onBookmark(book.summary.id, chapterIndex, sent.globalIndex)
                    }
                }
                lookaheadCompletedChapter = true
                mutableState.update {
                    it.copy(
                        isSynthesizing = false,
                        isGenerating = false,
                        synthesisProgress = 1f,
                        synthesisEtaText = null,
                    )
                }
                // Pre-warm the first 2 paragraphs of the next chapter so chapter transitions have zero wait.
                val nextChapter = book.chapters.getOrNull(chapterIndex + 1)
                if (nextChapter != null && userWantsPlay) {
                    val nextParas = AudiobookSentencePlanner.flattenChapter(nextChapter, null, pkgEngine).take(2)
                    for (np in nextParas) {
                        if (!userWantsPlay) break
                        val schedule = thermalScheduler.schedule(preferGpu = useGpu)
                        withContext(synthDispatcher) {
                            engineMutex.withLock {
                                runCatching {
                                    synthesizeParagraphOrOverride(
                                        packageId = packageId,
                                        voiceId = voiceId,
                                        language = language,
                                        speed = speed,
                                        useGpu = schedule.preferGpu,
                                        sent = np,
                                        persistentDir = persistentDir,
                                        preferFastWav = true,
                                        isCancelled = { coroutineContext[Job]?.isActive != true },
                                    )
                                }
                            }
                        }
                    }
                }
                withContext(Dispatchers.Main) {
                    val player = getOrCreatePlayer()
                    if (player.playbackState == Player.STATE_ENDED && userWantsPlay) {
                        val nextChapter = state.value.activeChapterIndex + 1
                        if (nextChapter < book.chapters.size) {
                            val st = state.value
                            narrateBook(
                                scope = scope,
                                book = book,
                                chapterIndex = nextChapter,
                                startGlobalSentenceIndex = null,
                                packageId = st.activePackageId,
                                voiceId = st.voiceId,
                                speed = st.speed,
                                useGpu = st.useGpu,
                                onBookmark = bookmarkListener ?: { _, _, _ -> },
                            )
                        } else {
                            userWantsPlay = false
                            mutableState.update { it.copy(isPlaying = false, isSynthesizing = false) }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.update {
                    it.copy(
                        isSynthesizing = false,
                        isGenerating = false,
                        isPlaying = false,
                        error = e.message ?: "Falha na narração do livro.",
                    )
                }
            }
        }
    }

    fun togglePlayPause() {
        val scope = currentScope ?: return
        scope.launch(Dispatchers.Main) {
            val player = getOrCreatePlayer()
            if (player.isPlaying) {
                userWantsPlay = false
                player.pause()
            } else if (player.mediaItemCount > 0) {
                userWantsPlay = true
                requestFocusAndPauseSpotify()
                player.play()
            }
        }
    }

    fun nextSentence() {
        val book = currentBook ?: return
        val scope = currentScope ?: return
        val st = state.value
        val chapter = book.chapters.getOrNull(st.activeChapterIndex) ?: return
        val segments = AudiobookSentencePlanner.flattenChapter(chapter, engine = st.activeEngine)
        val curSegIdx = segments.indexOfFirst { it.globalIndex == st.activeSentenceGlobalIndex }
        val curPara = if (curSegIdx >= 0) segments[curSegIdx].paragraphIndex else st.activeParagraphIndex
        val nextSeg = segments.firstOrNull { it.paragraphIndex > curPara }
        if (nextSeg != null) {
            scope.launch(Dispatchers.Main) {
                val player = getOrCreatePlayer()
                val targetMediaIdPrefix = "book|${book.summary.id}|${st.activeChapterIndex}|${nextSeg.globalIndex}|"
                val bufferedIdx = (0 until player.mediaItemCount).firstOrNull { idx ->
                    player.getMediaItemAt(idx).mediaId.startsWith(targetMediaIdPrefix)
                }
                if (bufferedIdx != null) {
                    player.seekTo(bufferedIdx, 0L)
                    player.play()
                } else {
                    narrateBook(
                        scope = scope,
                        book = book,
                        chapterIndex = st.activeChapterIndex,
                        startGlobalSentenceIndex = nextSeg.globalIndex,
                        packageId = st.activePackageId,
                        voiceId = st.voiceId,
                        speed = st.speed,
                        useGpu = st.useGpu,
                        onBookmark = bookmarkListener ?: { _, _, _ -> },
                    )
                }
            }
        } else if (st.activeChapterIndex + 1 < book.chapters.size) {
            narrateBook(
                scope = scope,
                book = book,
                chapterIndex = st.activeChapterIndex + 1,
                startGlobalSentenceIndex = null,
                packageId = st.activePackageId,
                voiceId = st.voiceId,
                speed = st.speed,
                useGpu = st.useGpu,
                onBookmark = bookmarkListener ?: { _, _, _ -> },
            )
        }
    }

    fun previousSentence() {
        val book = currentBook ?: return
        val scope = currentScope ?: return
        val st = state.value
        val chapter = book.chapters.getOrNull(st.activeChapterIndex) ?: return
        val segments = AudiobookSentencePlanner.flattenChapter(chapter, engine = st.activeEngine)
        val curSegIdx = segments.indexOfFirst { it.globalIndex == st.activeSentenceGlobalIndex }
        val curPara = if (curSegIdx >= 0) segments[curSegIdx].paragraphIndex else st.activeParagraphIndex
        val prevParaIdx = segments.lastOrNull { it.paragraphIndex < curPara }?.paragraphIndex
        val prevSeg = prevParaIdx?.let { p -> segments.firstOrNull { it.paragraphIndex == p } }
        if (prevSeg != null) {
            scope.launch(Dispatchers.Main) {
                val player = getOrCreatePlayer()
                val targetMediaIdPrefix = "book|${book.summary.id}|${st.activeChapterIndex}|${prevSeg.globalIndex}|"
                val bufferedIdx = (0 until player.mediaItemCount).firstOrNull { idx ->
                    player.getMediaItemAt(idx).mediaId.startsWith(targetMediaIdPrefix)
                }
                if (bufferedIdx != null) {
                    player.seekTo(bufferedIdx, 0L)
                    player.play()
                } else {
                    narrateBook(
                        scope = scope,
                        book = book,
                        chapterIndex = st.activeChapterIndex,
                        startGlobalSentenceIndex = prevSeg.globalIndex,
                        packageId = st.activePackageId,
                        voiceId = st.voiceId,
                        speed = st.speed,
                        useGpu = st.useGpu,
                        onBookmark = bookmarkListener ?: { _, _, _ -> },
                    )
                }
            }
        } else if (st.activeChapterIndex > 0) {
            val prevChapter = book.chapters[st.activeChapterIndex - 1]
            val prevLast = AudiobookSentencePlanner.flattenChapter(prevChapter, engine = st.activeEngine).lastOrNull()?.globalIndex
            narrateBook(
                scope = scope,
                book = book,
                chapterIndex = st.activeChapterIndex - 1,
                startGlobalSentenceIndex = prevLast,
                packageId = st.activePackageId,
                voiceId = st.voiceId,
                speed = st.speed,
                useGpu = st.useGpu,
                onBookmark = bookmarkListener ?: { _, _, _ -> },
            )
        }
    }

    fun warmUp(scope: CoroutineScope, packageId: String, voiceId: String, language: String, useGpu: Boolean) {
        if (!modelManager.isInstalled(packageId)) return
        if (isBusyGenerating()) return
        val pkg = modelManager.listPackages().firstOrNull { it.id == packageId } ?: return
        if (pkg.engine == TtsEngineType.KOKORO && kokoroHandle != 0L && loadedKokoroPkg == packageId) return
        if (pkg.engine == TtsEngineType.ORPHEUS && orpheusHandle != 0L && loadedOrpheusPkg == packageId) return
        warmUpJob?.cancel()
        warmUpJob = scope.launch(synthDispatcher) {
            engineMutex.withLock {
                val schedule = thermalScheduler.schedule(preferGpu = useGpu)
                runCatching { ensureEngineLoadedLocked(pkg, voiceId, language, schedule) }
            }
        }
    }

    fun bookAudioDir(bookId: String, packageId: String, voiceId: String): File {
        val safePkg = packageId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val safeVoice = voiceId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return File(File(File(context.filesDir, "books"), bookId), "audio/${safePkg}_$safeVoice")
    }

    fun inspectBookPreRender(
        book: StoredBook,
        packageId: String,
        voiceId: String,
        speed: Float,
    ): BookPreRenderSummary {
        val pkg = modelManager.listPackages().firstOrNull { it.id == packageId }
            ?: return BookPreRenderSummary(book.summary.id, 0, 0)
        val allParas = book.chapters.flatMap { AudiobookSentencePlanner.flattenChapter(it, null, pkg.engine) }
        if (allParas.isEmpty()) return BookPreRenderSummary(book.summary.id, 0, 0)
        val dir = bookAudioDir(book.summary.id, packageId, voiceId)
        val paragraphs = allParas.groupBy { it.chapterIndex to it.paragraphIndex }.values
        val cached = paragraphs.count { segments ->
            segments.all { para ->
                val key = opusCache.cacheKey(pkg.engine.name, packageId, voiceId, speed, para.text, para.units.lastOrNull()?.pauseMs ?: 340)
                opusCache.getCachedIfPresent(key, dir) != null
            }
        }
        return BookPreRenderSummary(book.summary.id, cached, paragraphs.size)
    }

    fun preRenderBook(
        scope: CoroutineScope,
        book: StoredBook,
        packageId: String,
        voiceId: String,
        speed: Float,
        useGpu: Boolean,
        onSummaryUpdated: (BookPreRenderSummary) -> Unit = {},
    ) {
        if (isBusyGenerating()) return
        val pkg = modelManager.listPackages().firstOrNull { it.id == packageId } ?: return
        val allParas = book.chapters.flatMap { AudiobookSentencePlanner.flattenChapter(it, null, pkg.engine) }
        if (allParas.isEmpty()) return

        preRenderJob?.cancel()
        val language = book.summary.language.ifBlank { "pt-br" }
        val persistentDir = bookAudioDir(book.summary.id, packageId, voiceId)
        persistentDir.mkdirs()

        val paragraphEnds = AudiobookSentencePlanner.paragraphEndIndices(allParas)
        val totalParas = paragraphEnds.size
        val totalChars = allParas.sumOf { it.text.length.coerceAtLeast(1) }.toLong()

        preRenderJob = scope.launch {
            TtsBackgroundTaskService.startPreRender(context, book.summary.title)
            val etaTracker = EtaTracker().apply { reset(0L, SystemClock.elapsedRealtime()) }
            var completedParas = 0
            var completedChars = 0L

            mutablePreRenderState.value = BookPreRenderUiState(
                bookId = book.summary.id,
                bookTitle = book.summary.title,
                isRunning = true,
                completedParagraphs = 0,
                totalParagraphs = totalParas,
                progress = 0f,
                etaText = null,
            )
            ProgressNotificationHelper.notifyBookPreRender(context, book.summary.title, 0, totalParas, 0f, null, force = true)

            try {
                for ((index, para) in allParas.withIndex()) {
                    val key = opusCache.cacheKey(pkg.engine.name, packageId, voiceId, speed, para.text, para.units.lastOrNull()?.pauseMs ?: 340)
                    val alreadyCached = opusCache.getCachedIfPresent(key, persistentDir) != null
                    val pChars = para.text.length.coerceAtLeast(1).toLong()
                    if (!alreadyCached) {
                        val schedule = thermalScheduler.schedule(
                            preferGpu = useGpu,
                            isLargeLlm = pkg.engine == TtsEngineType.ORPHEUS,
                        )
                        if (schedule.cooldownMs > 0L) delay(schedule.cooldownMs)
                        withContext(synthDispatcher) {
                            engineMutex.withLock {
                                synthesizeParagraphOrOverride(
                                    packageId = packageId,
                                    voiceId = voiceId,
                                    language = language,
                                    speed = speed,
                                    useGpu = schedule.preferGpu,
                                    sent = para,
                                    persistentDir = persistentDir,
                                    preferFastWav = false,
                                    onIntraProgress = { intra ->
                                        val blended = computeBlendedProgress(completedChars, pChars, intra, totalChars)
                                        val eta = etaTracker.update(
                                            completedChars + (pChars * intra).toLong(),
                                            totalChars,
                                            SystemClock.elapsedRealtime(),
                                        )
                                        mutablePreRenderState.value = BookPreRenderUiState(
                                            bookId = book.summary.id,
                                            bookTitle = book.summary.title,
                                            isRunning = true,
                                            completedParagraphs = completedParas,
                                            totalParagraphs = totalParas,
                                            progress = blended,
                                            etaText = eta.formattedEta,
                                        )
                                        ProgressNotificationHelper.notifyBookPreRender(
                                            context = context,
                                            bookTitle = book.summary.title,
                                            completedParagraphs = completedParas,
                                            totalParagraphs = totalParas,
                                            progress = blended,
                                            etaText = eta.formattedEta,
                                        )
                                    },
                                    isCancelled = { coroutineContext[Job]?.isActive != true },
                                )
                            }
                        }
                    }
                    if (index in paragraphEnds) completedParas++
                    completedChars += pChars
                    val eta = etaTracker.update(completedChars, totalChars, SystemClock.elapsedRealtime())
                    mutablePreRenderState.value = BookPreRenderUiState(
                        bookId = book.summary.id,
                        bookTitle = book.summary.title,
                        isRunning = true,
                        completedParagraphs = completedParas,
                        totalParagraphs = totalParas,
                        progress = eta.fraction,
                        etaText = eta.formattedEta,
                    )
                    ProgressNotificationHelper.notifyBookPreRender(
                        context = context,
                        bookTitle = book.summary.title,
                        completedParagraphs = completedParas,
                        totalParagraphs = totalParas,
                        progress = eta.fraction,
                        etaText = eta.formattedEta,
                    )
                    if (completedParas % 5 == 0 || completedParas == totalParas) {
                        onSummaryUpdated(BookPreRenderSummary(book.summary.id, completedParas, totalParas))
                    }
                }
                mutablePreRenderState.value = BookPreRenderUiState(
                    bookId = book.summary.id,
                    bookTitle = book.summary.title,
                    isRunning = false,
                    completedParagraphs = totalParas,
                    totalParagraphs = totalParas,
                    progress = 1f,
                    etaText = null,
                )
                onSummaryUpdated(BookPreRenderSummary(book.summary.id, totalParas, totalParas))
                ProgressNotificationHelper.notifyBookPreRenderFinished(context, book.summary.title, totalParas, success = true)
                TtsBackgroundTaskService.stop(context)
            } catch (c: CancellationException) {
                mutablePreRenderState.update { it.copy(isRunning = false, etaText = null) }
                onSummaryUpdated(BookPreRenderSummary(book.summary.id, completedParas, totalParas))
                ProgressNotificationHelper.cancelNotification(context, ProgressNotificationHelper.NOTIFICATION_ID_BOOK_PRERENDER)
                TtsBackgroundTaskService.stop(context)
                throw c
            } catch (e: Exception) {
                mutablePreRenderState.update { it.copy(isRunning = false, error = e.message ?: "Falha na pré-geração.") }
                onSummaryUpdated(BookPreRenderSummary(book.summary.id, completedParas, totalParas))
                ProgressNotificationHelper.notifyBookPreRenderFinished(context, book.summary.title, totalParas, success = false, error = e.message)
                TtsBackgroundTaskService.stop(context)
            }
        }
    }

    fun cancelPreRender() {
        EdgeTtsBridge.abortOrpheus(orpheusHandle)
        preRenderJob?.cancel()
        preRenderJob = null
        mutablePreRenderState.update { it.copy(isRunning = false, etaText = null) }
        ProgressNotificationHelper.cancelNotification(context, ProgressNotificationHelper.NOTIFICATION_ID_BOOK_PRERENDER)
        TtsBackgroundTaskService.stop(context)
    }

    private fun synthesizeParagraphOrOverride(
        packageId: String,
        voiceId: String,
        language: String,
        speed: Float,
        useGpu: Boolean,
        sent: NarratableSentence,
        persistentDir: File? = null,
        preferFastWav: Boolean = true,
        onIntraProgress: (Float) -> Unit = {},
        isCancelled: () -> Boolean,
    ): Pair<File, SynthesisMetrics> {
        synthesisOverride?.let {
            onIntraProgress(1f)
            return it(packageId, voiceId, language, speed, useGpu, sent.text, sent.pauseMs)
        }
        return synthesizeParagraphToCachedFile(
            packageId = packageId,
            voiceId = voiceId,
            language = language,
            speed = speed,
            useGpu = useGpu,
            units = sent.units,
            fullText = sent.text,
            persistentDir = persistentDir,
            preferFastWav = preferFastWav,
            onIntraProgress = onIntraProgress,
            isCancelled = isCancelled,
        )
    }

    private fun synthesizeParagraphToCachedFile(
        packageId: String,
        voiceId: String,
        language: String,
        speed: Float,
        useGpu: Boolean,
        units: List<SynthesisSubUnit>,
        fullText: String,
        persistentDir: File? = null,
        preferFastWav: Boolean = true,
        onIntraProgress: (Float) -> Unit = {},
        isCancelled: () -> Boolean,
    ): Pair<File, SynthesisMetrics> {
        val pkg = requireNotNull(modelManager.listPackages().firstOrNull { it.id == packageId }) {
            "Pacote não encontrado: $packageId"
        }
        require(modelManager.isInstalled(packageId)) { "Baixe o modelo ${pkg.title} primeiro." }
        val key = opusCache.cacheKey(pkg.engine.name, packageId, voiceId, speed, fullText, units.lastOrNull()?.pauseMs ?: 340)
        opusCache.getCachedIfPresent(key, persistentDir)?.let { cached ->
            onIntraProgress(1f)
            val estMs = ((cached.length() - 44L).coerceAtLeast(0L) * 1000L) / 48_000L
            return cached to SynthesisMetrics(0L, 0L, estMs, 0f, ((cached.length() - 44L) / 2L).toInt())
        }

        val schedule = thermalScheduler.schedule(
            preferGpu = useGpu,
            isLargeLlm = pkg.engine == TtsEngineType.ORPHEUS,
        )
        val loadMs = ensureEngineLoadedLocked(pkg, voiceId, language, schedule)
        if (pkg.engine == TtsEngineType.ORPHEUS && orpheusHandle != 0L) {
            EdgeTtsBridge.setOrpheusThreads(orpheusHandle, schedule.threads)
        }
        val tSynth0 = System.nanoTime()
        val speedFactor = speed.coerceIn(0.75f, 1.5f)
        val stitchedParts = ArrayList<Pair<FloatArray, Int>>(units.size)
        val totalUnits = units.size.coerceAtLeast(1)
        for ((unitIdx, unit) in units.withIndex()) {
            if (isCancelled()) throw CancellationException("Paragraph synthesis cancelled")
            val unitDone = java.util.concurrent.atomic.AtomicBoolean(false)
            val poller = if (pkg.engine == TtsEngineType.ORPHEUS && orpheusHandle != 0L) {
                Thread {
                    while (!unitDone.get() && !isCancelled()) {
                        val sub = EdgeTtsBridge.getOrpheusProgress(orpheusHandle)
                        val combined = ((unitIdx + sub.coerceIn(0f, 0.99f)) / totalUnits.toFloat()).coerceIn(0f, 0.99f)
                        onIntraProgress(combined)
                        try {
                            Thread.sleep(100L)
                        } catch (_: InterruptedException) {
                            break
                        }
                    }
                }.apply { isDaemon = true; start() }
            } else null
            val pcm = try {
                synthesizeRawWithBisectFallback(pkg, voiceId, language, speed, unit.text)
            } finally {
                unitDone.set(true)
                poller?.interrupt()
            }
            if (pcm.isNotEmpty()) {
                val scaledPauseMs = (unit.pauseMs / speedFactor).toInt().coerceAtLeast(20)
                stitchedParts.add(pcm to scaledPauseMs)
            }
            onIntraProgress(((unitIdx + 1).toFloat() / totalUnits.toFloat()).coerceIn(0f, 1f))
        }
        val stitchedPcm = PcmAudioEncoder.stitchSegments(stitchedParts, 24_000)
        val synthNs = System.nanoTime() - tSynth0
        thermalScheduler.reportActualWorkDuration(synthNs)
        val synthMs = synthNs / 1_000_000L
        val audioDurationMs = (stitchedPcm.size * 1000L) / 24_000L
        val rtf = if (audioDurationMs > 0L) synthMs.toFloat() / audioDurationMs.toFloat() else 0f
        val targetDir = persistentDir ?: opusCache.cacheDir
        val outFile = opusCache.getOrEncode(key, stitchedPcm, 24_000, preferFastWav = preferFastWav, outputDir = targetDir)
        return outFile to SynthesisMetrics(loadMs, synthMs, audioDurationMs, rtf, stitchedPcm.size)
    }

    private fun synthesizeRawWithBisectFallback(
        pkg: TtsModelPackage,
        voiceId: String,
        language: String,
        speed: Float,
        text: String,
    ): FloatArray {
        val raw = synthesizeRawOnce(pkg, voiceId, language, speed, text)
        if (raw.isNotEmpty() || text.length <= 48) return raw
        val mid = text.length / 2
        val spaceLeft = text.lastIndexOf(' ', mid)
        val spaceRight = text.indexOf(' ', mid)
        val splitIdx = when {
            spaceLeft > 16 -> spaceLeft
            spaceRight > 16 -> spaceRight
            else -> mid
        }
        val first = text.substring(0, splitIdx).trim()
        val second = text.substring(splitIdx).trim()
        if (first.isEmpty() || second.isEmpty()) return raw
        val a = synthesizeRawWithBisectFallback(pkg, voiceId, language, speed, first)
        val b = synthesizeRawWithBisectFallback(pkg, voiceId, language, speed, second)
        return a + b
    }

    private fun synthesizeRawOnce(
        pkg: TtsModelPackage,
        voiceId: String,
        language: String,
        speed: Float,
        text: String,
    ): FloatArray = when (pkg.engine) {
        TtsEngineType.KOKORO -> EdgeTtsBridge.synthesizeKokoro(kokoroHandle, text, speed)
        TtsEngineType.ORPHEUS -> {
            val ref = if (voiceId.equals("kinderman", ignoreCase = true)) {
                OrpheusVoiceReferenceLoader.loadFromAssets(context, language)
            } else null
            if (ref != null) {
                val tokenNums = OrpheusCodec.parseCustomTokenNumbers(ref.audioTokens)
                if (tokenNums.isNotEmpty()) {
                    EdgeTtsBridge.synthesizeOrpheusZeroShot(orpheusHandle, ref.transcript, tokenNums, text)
                } else {
                    EdgeTtsBridge.synthesizeOrpheus(orpheusHandle, text, "")
                }
            } else {
                val speaker = if (voiceId.equals("kinderman", ignoreCase = true)) "" else voiceId
                EdgeTtsBridge.synthesizeOrpheus(orpheusHandle, text, speaker)
            }
        }
    }

    private fun synthesizeOrOverride(
        packageId: String,
        voiceId: String,
        language: String,
        speed: Float,
        useGpu: Boolean,
        text: String,
        pauseMs: Int,
        preferFastWav: Boolean = false,
    ): Pair<File, SynthesisMetrics> {
        synthesisOverride?.let { return it(packageId, voiceId, language, speed, useGpu, text, pauseMs) }
        return synthesizeToCachedFile(packageId, voiceId, language, speed, useGpu, text, pauseMs, preferFastWav)
    }

    private fun ensureEngineLoadedLocked(
        pkg: TtsModelPackage,
        voiceId: String,
        language: String,
        schedule: ThermalSchedule,
    ): Long {
        val dir = modelManager.packageDir(pkg.id)
        return when (pkg.engine) {
            TtsEngineType.KOKORO -> {
                val resolvedVoice = resolveKokoroVoiceArg(dir, pkg.id, voiceId, language)
                if (kokoroHandle == 0L || loadedKokoroPkg != pkg.id) {
                    if (kokoroHandle != 0L) EdgeTtsBridge.freeKokoro(kokoroHandle)
                    val tLoad0 = System.nanoTime()
                    val modelFile = File(dir, pkg.files.first().relativePath)
                    kokoroHandle = EdgeTtsBridge.initKokoro(
                        modelFile = modelFile,
                        voiceArg = resolvedVoice,
                        language = language,
                        threads = schedule.threads,
                        useGpu = schedule.preferGpu,
                    )
                    loadedKokoroPkg = pkg.id
                    (System.nanoTime() - tLoad0) / 1_000_000L
                } else {
                    EdgeTtsBridge.setKokoroLanguage(kokoroHandle, language)
                    EdgeTtsBridge.setKokoroVoice(kokoroHandle, resolvedVoice)
                    0L
                }
            }
            TtsEngineType.ORPHEUS -> {
                if (orpheusHandle == 0L || loadedOrpheusPkg != pkg.id) {
                    if (orpheusHandle != 0L) EdgeTtsBridge.freeOrpheus(orpheusHandle)
                    val tLoad0 = System.nanoTime()
                    val modelFile = File(dir, pkg.files[0].relativePath)
                    val snacFile = File(dir, pkg.files[1].relativePath)
                    orpheusHandle = EdgeTtsBridge.initOrpheus(
                        modelFile = modelFile,
                        snacFile = snacFile,
                        threads = schedule.threads,
                        useGpu = schedule.preferGpu,
                    )
                    loadedOrpheusPkg = pkg.id
                    (System.nanoTime() - tLoad0) / 1_000_000L
                } else 0L
            }
        }
    }

    fun synthesizeToCachedFile(
        packageId: String,
        voiceId: String,
        language: String,
        speed: Float,
        useGpu: Boolean,
        text: String,
        pauseMs: Int = 180,
        preferFastWav: Boolean = false,
    ): Pair<File, SynthesisMetrics> {
        val pkg = requireNotNull(modelManager.listPackages().firstOrNull { it.id == packageId }) {
            "Pacote não encontrado: $packageId"
        }
        require(modelManager.isInstalled(packageId)) { "Baixe o modelo ${pkg.title} primeiro." }
        val schedule = thermalScheduler.schedule(preferGpu = useGpu)

        val loadMs = ensureEngineLoadedLocked(pkg, voiceId, language, schedule)
        val tSynth0 = System.nanoTime()
        val rawPcm: FloatArray = when (pkg.engine) {
            TtsEngineType.KOKORO -> EdgeTtsBridge.synthesizeKokoro(kokoroHandle, text, speed)
            TtsEngineType.ORPHEUS -> {
                val ref = if (voiceId.equals("kinderman", ignoreCase = true)) {
                    OrpheusVoiceReferenceLoader.loadFromAssets(context, language)
                } else {
                    null
                }
                if (ref != null) {
                    val tokenNums = OrpheusCodec.parseCustomTokenNumbers(ref.audioTokens)
                    if (tokenNums.isNotEmpty()) {
                        EdgeTtsBridge.synthesizeOrpheusZeroShot(orpheusHandle, ref.transcript, tokenNums, text)
                    } else {
                        EdgeTtsBridge.synthesizeOrpheus(orpheusHandle, text, "")
                    }
                } else {
                    val speaker = if (voiceId.equals("kinderman", ignoreCase = true)) "" else voiceId
                    EdgeTtsBridge.synthesizeOrpheus(orpheusHandle, text, speaker)
                }
            }
        }
        val synthNs = System.nanoTime() - tSynth0
        thermalScheduler.reportActualWorkDuration(synthNs)
        val synthMs = synthNs / 1_000_000L
        val audioDurationMs = (rawPcm.size * 1000L) / 24_000L
        val rtf = if (audioDurationMs > 0L) synthMs.toFloat() / audioDurationMs.toFloat() else 0f

        val trimmedPcm = PcmAudioEncoder.trimEdges(rawPcm, 24_000)
        val paddedPcm = PcmAudioEncoder.appendSilence(trimmedPcm, pauseMs, 24_000)
        val key = opusCache.cacheKey(pkg.engine.name, packageId, voiceId, speed, text, pauseMs)
        val outFile = opusCache.getOrEncode(key, paddedPcm, 24_000, preferFastWav = preferFastWav)
        return outFile to SynthesisMetrics(loadMs, synthMs, audioDurationMs, rtf, rawPcm.size)
    }

    private fun resolveKokoroVoiceArg(dir: File, packageId: String, voiceId: String, language: String): String {
        val requested = File(dir, "voices/$voiceId.gguf")
        if (requested.isFile) return requested.canonicalPath
        if (packageId == "kokoro-q8") {
            val fallback = if (language.startsWith("pt", ignoreCase = true)) "voices/ef_dora.gguf" else "voices/af_heart.gguf"
            val fallbackFile = File(dir, fallback)
            if (fallbackFile.isFile) return fallbackFile.canonicalPath
        }
        return voiceId
    }

    fun stop() {
        userWantsPlay = false
        cancelGeneration()
        exoPlayer?.pause()
        mutableState.update { it.copy(isSynthesizing = false, isPlaying = false) }
    }

    fun release() {
        stop()
        mediaControllerFuture?.let(MediaController::releaseFuture)
        mediaControllerFuture = null
        exoPlayer?.release()
        exoPlayer = null
        if (kokoroHandle != 0L) {
            EdgeTtsBridge.freeKokoro(kokoroHandle)
            kokoroHandle = 0L
        }
        if (orpheusHandle != 0L) {
            EdgeTtsBridge.freeOrpheus(orpheusHandle)
            orpheusHandle = 0L
        }
        thermalScheduler.close()
    }

    companion object {
        private const val LOOKAHEAD_PARAGRAPH_BUFFER = 3

        fun countBufferedParagraphsAhead(mediaIds: List<String>, currentIndex: Int): Int {
            if (mediaIds.isEmpty() || currentIndex !in mediaIds.indices) return 0
            val curPara = mediaIds[currentIndex].split('|').getOrNull(4)?.toIntOrNull()
            val ahead = HashSet<Int>()
            for (idx in (currentIndex + 1) until mediaIds.size) {
                val para = mediaIds[idx].split('|').getOrNull(4)?.toIntOrNull() ?: continue
                if (para != curPara) {
                    ahead.add(para)
                }
            }
            return ahead.size
        }
    }

    /** Keeps one service binding for reader playback; connection errors reach the reader UI. */
    private suspend fun connectMediaService() = withContext(Dispatchers.Main) {
        val future = mediaControllerFuture ?: MediaController.Builder(
            context,
            SessionToken(context, ComponentName(context, AudiobookMediaService::class.java)),
        ).setListener(object : MediaController.Listener {
            override fun onDisconnected(controller: MediaController) {
                mediaControllerFuture = null
            }
        }).buildAsync().also { mediaControllerFuture = it }
        suspendCancellableCoroutine<Unit> { continuation ->
            future.addListener({
                try {
                    future.get()
                    if (continuation.isActive) continuation.resume(Unit)
                } catch (error: Exception) {
                    if (mediaControllerFuture === future) mediaControllerFuture = null
                    MediaController.releaseFuture(future)
                    if (continuation.isActive) continuation.resumeWithException(error)
                }
            }, ContextCompat.getMainExecutor(context))
        }
    }
}
