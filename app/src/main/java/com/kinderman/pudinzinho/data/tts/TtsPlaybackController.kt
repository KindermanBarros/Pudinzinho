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

data class NarratableSentence(
    val chapterIndex: Int,
    val paragraphIndex: Int,
    val globalIndex: Int,
    val chunkIndex: Int,
    val text: String,
    val pauseMs: Int,
)

object AudiobookSentencePlanner {
    private const val MAX_CHUNK_CHARS = 160
    private const val FIRST_CLAUSE_MAX_CHARS = 80
    private const val INTRA_PARAGRAPH_PAUSE_MS = 180
    private const val PARAGRAPH_END_PAUSE_MS = 450
    private val conjunctions = listOf(" and ", " but ", " or ", " nor ", " e ", " mas ", " ou ", " que ")

    fun flattenChapter(chapter: BookChapter, startGlobalSentenceIndex: Int? = null): List<NarratableSentence> {
        val out = ArrayList<NarratableSentence>()
        var markedFirst = false
        for (paragraph in chapter.paragraphs) {
            val nonBlank = paragraph.sentences.filter { s -> s.text.any { it.isLetterOrDigit() } }
            nonBlank.forEachIndexed { idx, sentence ->
                val finalPauseMs = if (idx == nonBlank.lastIndex) PARAGRAPH_END_PAUSE_MS else INTRA_PARAGRAPH_PAUSE_MS
                val isFirstSpoken = !markedFirst &&
                    (startGlobalSentenceIndex == null || sentence.globalIndex >= startGlobalSentenceIndex)
                if (isFirstSpoken) markedFirst = true
                val clauses = if (isFirstSpoken && sentence.text.trim().length > FIRST_CLAUSE_MAX_CHARS) {
                    val firstOnly = splitSentenceIntoClauses(sentence.text, FIRST_CLAUSE_MAX_CHARS, finalPauseMs)
                    if (firstOnly.size > 1) {
                        val rest = sentence.text.trim().substring(firstOnly.first().first.length).trimStart()
                        listOf(firstOnly.first()) + splitSentenceIntoClauses(rest, MAX_CHUNK_CHARS, finalPauseMs)
                    } else firstOnly
                } else {
                    splitSentenceIntoClauses(sentence.text, MAX_CHUNK_CHARS, finalPauseMs)
                }
                clauses.forEachIndexed { chunkIdx, (clauseText, pauseMs) ->
                    out.add(
                        NarratableSentence(
                            chapterIndex = chapter.index,
                            paragraphIndex = paragraph.index,
                            globalIndex = sentence.globalIndex,
                            chunkIndex = chunkIdx,
                            text = clauseText,
                            pauseMs = pauseMs,
                        )
                    )
                }
            }
        }
        return out
    }

    fun splitSentenceIntoClauses(
        text: String,
        maxChars: Int = MAX_CHUNK_CHARS,
        finalPauseMs: Int = INTRA_PARAGRAPH_PAUSE_MS,
    ): List<Pair<String, Int>> {
        val clean = text.trim()
        if (clean.isEmpty() || clean.none { it.isLetterOrDigit() }) return emptyList()
        if (clean.length <= maxChars) return listOf(clean to finalPauseMs)

        val result = ArrayList<Pair<String, Int>>()
        var remaining = clean
        val minCut = (maxChars / 3).coerceAtLeast(16)
        while (remaining.length > maxChars) {
            val window = remaining.substring(0, maxChars)
            var cutIdx = -1
            var pause = 40

            val primaryIdx = window.lastIndexOfAny(charArrayOf(';', ':', '—', '–'))
            if (primaryIdx >= minCut) {
                cutIdx = primaryIdx + 1
                pause = 120
            } else {
                val commaIdx = window.lastIndexOf(',')
                if (commaIdx >= minCut) {
                    cutIdx = commaIdx + 1
                    pause = 90
                } else {
                    val lowerWin = window.lowercase()
                    var bestConj = -1
                    for (conj in conjunctions) {
                        val pos = lowerWin.lastIndexOf(conj)
                        if (pos >= minCut && pos > bestConj) bestConj = pos
                    }
                    if (bestConj >= minCut) {
                        cutIdx = bestConj
                        pause = 60
                    } else {
                        val spaceIdx = window.lastIndexOf(' ')
                        cutIdx = if (spaceIdx >= minCut) spaceIdx else maxChars
                        pause = 40
                    }
                }
            }

            val piece = remaining.substring(0, cutIdx).trim()
            if (piece.any { it.isLetterOrDigit() }) {
                result.add(piece to pause)
            }
            remaining = remaining.substring(cutIdx).trimStart()
        }
        if (remaining.any { it.isLetterOrDigit() }) {
            result.add(remaining to finalPauseMs)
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
    val isPlaying: Boolean = false,
    val activeBookId: String? = null,
    val activeChapterIndex: Int = 0,
    val activeSentenceGlobalIndex: Int = -1,
    val lastMetrics: SynthesisMetrics? = null,
    val error: String? = null,
)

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

    private val audioManager = context.getSystemService(AudioManager::class.java)
    private var exoPlayer: ExoPlayer? = null
    private var kokoroHandle: Long = 0L
    private var orpheusHandle: Long = 0L
    private var loadedKokoroPkg: String? = null
    private var loadedOrpheusPkg: String? = null
    private var synthJob: Job? = null

    private var currentBook: StoredBook? = null
    private var currentScope: CoroutineScope? = null
    private var lookaheadCompletedChapter: Boolean = false
    private var bookmarkListener: ((String, Int, Int) -> Unit)? = null
    private val synthDispatcher = Dispatchers.Default.limitedParallelism(1)
    private val engineMutex = kotlinx.coroutines.sync.Mutex()
    private var warmUpJob: Job? = null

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
                            mutableState.update {
                                it.copy(
                                    activeBookId = bookId,
                                    activeChapterIndex = chIdx,
                                    activeSentenceGlobalIndex = sentIdx,
                                )
                            }
                            bookmarkListener?.invoke(bookId, chIdx, sentIdx)
                        }
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        mutableState.update { it.copy(isPlaying = isPlaying) }
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED && lookaheadCompletedChapter) {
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
                                mutableState.update { it.copy(isPlaying = false) }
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
        val chapter = book.chapters.getOrNull(chapterIndex) ?: return
        val sentences = AudiobookSentencePlanner.flattenChapter(chapter, startGlobalSentenceIndex)
        if (sentences.isEmpty()) return
        val startIdx = startGlobalSentenceIndex?.let { target ->
            sentences.indexOfFirst { it.globalIndex >= target }.takeIf { it >= 0 }
        } ?: 0

        synthJob?.cancel()
        currentBook = book
        currentScope = scope
        bookmarkListener = onBookmark
        lookaheadCompletedChapter = false

        val language = book.summary.language.ifBlank { "pt-br" }
        val pkgEngine = modelManager.listPackages().firstOrNull { it.id == packageId }?.engine ?: TtsEngineType.KOKORO

        synthJob = scope.launch {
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
                    activeSentenceGlobalIndex = sentences[startIdx].globalIndex,
                    isSynthesizing = true,
                    error = null,
                )
            }
            runCatching {
                val token = SessionToken(context, ComponentName(context, AudiobookMediaService::class.java))
                MediaController.Builder(context, token).buildAsync()
            }
            try {
                withContext(Dispatchers.Main) {
                    requestFocusAndPauseSpotify()
                    val player = getOrCreatePlayer()
                    player.stop()
                    player.clearMediaItems()
                }

                for (i in startIdx until sentences.size) {
                    var schedule = thermalScheduler.schedule(preferGpu = useGpu)
                    val maxAhead = if (thermalScheduler.currentThermalLevel() >= 3) 1 else 2
                    if (i > startIdx) {
                        while (true) {
                            val (unplayedAhead, isPausedBuffered) = withContext(Dispatchers.Main) {
                                val player = getOrCreatePlayer()
                                val ahead = (player.mediaItemCount - 1 - player.currentMediaItemIndex.coerceAtLeast(0)).coerceAtLeast(0)
                                val pausedWithBuffer = !player.playWhenReady && ahead >= maxAhead
                                ahead to pausedWithBuffer
                            }
                            if (unplayedAhead < maxAhead && !isPausedBuffered) break
                            delay(if (isPausedBuffered) 250L else 120L)
                            schedule = thermalScheduler.schedule(preferGpu = useGpu)
                        }
                        if (schedule.cooldownMs > 0L) delay(schedule.cooldownMs)
                    }

                    val sent = sentences[i]
                    val (audioFile, metrics) = withContext(synthDispatcher) {
                        engineMutex.withLock {
                            synthesizeOrOverride(
                                packageId = packageId,
                                voiceId = voiceId,
                                language = language,
                                speed = speed,
                                useGpu = schedule.preferGpu,
                                text = sent.text,
                                pauseMs = sent.pauseMs,
                                preferFastWav = (i == startIdx),
                            )
                        }
                    }
                    android.util.Log.i(
                        "EdgeTTS",
                        "pkg=$packageId idx=${i - startIdx} len=${sent.text.length} load=${metrics.loadMs}ms synth=${metrics.synthMs}ms audio=${metrics.audioDurationMs}ms rtf=${"%.2f".format(Locale.ROOT, metrics.rtf)}",
                    )
                    val item = MediaItem.Builder()
                        .setMediaId("book|${book.summary.id}|$chapterIndex|${sent.globalIndex}|${sent.chunkIndex}")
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
                        player.addMediaItem(item)
                        if (i == startIdx) {
                            player.prepare()
                            player.play()
                        }
                    }
                    if (i == startIdx) {
                        mutableState.update { it.copy(isSynthesizing = false, lastMetrics = metrics) }
                        onBookmark(book.summary.id, chapterIndex, sent.globalIndex)
                    }
                }
                lookaheadCompletedChapter = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.update {
                    it.copy(
                        isSynthesizing = false,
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
                player.pause()
            } else if (player.mediaItemCount > 0) {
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
        val sentences = AudiobookSentencePlanner.flattenChapter(chapter)
        val curIdx = sentences.indexOfFirst { it.globalIndex == st.activeSentenceGlobalIndex }
        if (curIdx >= 0 && curIdx + 1 < sentences.size) {
            narrateBook(
                scope = scope,
                book = book,
                chapterIndex = st.activeChapterIndex,
                startGlobalSentenceIndex = sentences[curIdx + 1].globalIndex,
                packageId = st.activePackageId,
                voiceId = st.voiceId,
                speed = st.speed,
                useGpu = st.useGpu,
                onBookmark = bookmarkListener ?: { _, _, _ -> },
            )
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
        val sentences = AudiobookSentencePlanner.flattenChapter(chapter)
        val curIdx = sentences.indexOfFirst { it.globalIndex == st.activeSentenceGlobalIndex }
        if (curIdx > 0) {
            narrateBook(
                scope = scope,
                book = book,
                chapterIndex = st.activeChapterIndex,
                startGlobalSentenceIndex = sentences[curIdx - 1].globalIndex,
                packageId = st.activePackageId,
                voiceId = st.voiceId,
                speed = st.speed,
                useGpu = st.useGpu,
                onBookmark = bookmarkListener ?: { _, _, _ -> },
            )
        } else if (st.activeChapterIndex > 0) {
            val prevChapter = book.chapters[st.activeChapterIndex - 1]
            val prevLast = AudiobookSentencePlanner.flattenChapter(prevChapter).lastOrNull()?.globalIndex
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

        val paddedPcm = PcmAudioEncoder.appendSilence(rawPcm, pauseMs, 24_000)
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
        synthJob?.cancel()
        exoPlayer?.pause()
        mutableState.update { it.copy(isSynthesizing = false, isPlaying = false) }
    }

    fun release() {
        stop()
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
}