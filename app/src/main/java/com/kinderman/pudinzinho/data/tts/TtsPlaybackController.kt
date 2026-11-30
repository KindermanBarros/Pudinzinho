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
    private const val KOKORO_SEGMENT_MAX_CHARS = 360
    private const val ORPHEUS_SEGMENT_MAX_CHARS = 240
    private const val INTRA_PARAGRAPH_PAUSE_MS = 90
    private const val PARAGRAPH_END_PAUSE_MS = 340

    fun flattenChapter(
        chapter: BookChapter,
        startGlobalSentenceIndex: Int? = null,
        engine: TtsEngineType = TtsEngineType.KOKORO,
    ): List<NarratableSentence> {
        val maxSegmentChars = if (engine == TtsEngineType.ORPHEUS) ORPHEUS_SEGMENT_MAX_CHARS else KOKORO_SEGMENT_MAX_CHARS
        val out = ArrayList<NarratableSentence>()
        for (paragraph in chapter.paragraphs) {
            val nonBlank = paragraph.sentences.filter { s -> s.text.any { it.isLetterOrDigit() } }
            if (nonBlank.isEmpty()) continue
            if (startGlobalSentenceIndex != null && nonBlank.last().globalIndex < startGlobalSentenceIndex) {
                continue
            }
            val paragraphGlobalIndex = nonBlank.first().globalIndex
            val segments = ArrayList<Pair<String, Int>>()
            val buffer = StringBuilder()

            fun flushBuffer(pauseMs: Int) {
                if (buffer.isNotEmpty()) {
                    segments.add(buffer.toString() to pauseMs)
                    buffer.clear()
                }
            }

            for (sentence in nonBlank) {
                val clean = sentence.text.trim()
                if (clean.length > maxSegmentChars) {
                    flushBuffer(INTRA_PARAGRAPH_PAUSE_MS)
                    segments.addAll(splitOversizeSentence(clean, maxSegmentChars))
                } else if (buffer.isEmpty()) {
                    buffer.append(clean)
                } else if (buffer.length + 1 + clean.length <= maxSegmentChars) {
                    buffer.append(' ').append(clean)
                } else {
                    flushBuffer(INTRA_PARAGRAPH_PAUSE_MS)
                    buffer.append(clean)
                }
            }
            flushBuffer(PARAGRAPH_END_PAUSE_MS)

            if (segments.isNotEmpty()) {
                val lastIdx = segments.lastIndex
                segments[lastIdx] = segments[lastIdx].first to PARAGRAPH_END_PAUSE_MS
                segments.forEachIndexed { chunkIdx, (segText, pauseMs) ->
                    out.add(
                        NarratableSentence(
                            chapterIndex = chapter.index,
                            paragraphIndex = paragraph.index,
                            globalIndex = paragraphGlobalIndex,
                            chunkIndex = chunkIdx,
                            text = segText,
                            pauseMs = pauseMs,
                        )
                    )
                }
            }
        }
        return out
    }

    fun splitOversizeSentence(
        text: String,
        maxChars: Int = KOKORO_SEGMENT_MAX_CHARS,
        finalPauseMs: Int = INTRA_PARAGRAPH_PAUSE_MS,
    ): List<Pair<String, Int>> {
        val clean = text.trim()
        if (clean.isEmpty() || clean.none { it.isLetterOrDigit() }) return emptyList()
        if (clean.length <= maxChars) return listOf(clean to finalPauseMs)

        val result = ArrayList<Pair<String, Int>>()
        var remaining = clean
        val minCut = (maxChars / 2).coerceAtLeast(32)
        while (remaining.length > maxChars) {
            val window = remaining.substring(0, maxChars)
            val primaryIdx = window.lastIndexOfAny(charArrayOf(';', ':', '—', '–'))
            val cutIdx = when {
                primaryIdx >= minCut -> primaryIdx + 1
                window.lastIndexOf(',') >= minCut -> window.lastIndexOf(',') + 1
                window.lastIndexOf(' ') >= minCut -> window.lastIndexOf(' ')
                else -> maxChars
            }
            val piece = remaining.substring(0, cutIdx).trim()
            if (piece.any { it.isLetterOrDigit() }) {
                result.add(piece to 40)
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
    val activeParagraphIndex: Int = -1,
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
        val pkgEngine = modelManager.listPackages().firstOrNull { it.id == packageId }?.engine ?: TtsEngineType.KOKORO
        val sentences = AudiobookSentencePlanner.flattenChapter(chapter, startGlobalSentenceIndex, pkgEngine)
        if (sentences.isEmpty()) return
        val startIdx = 0

        synthJob?.cancel()
        currentBook = book
        currentScope = scope
        bookmarkListener = onBookmark
        lookaheadCompletedChapter = false

        val language = book.summary.language.ifBlank { "pt-br" }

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
                    activeParagraphIndex = sentences[startIdx].paragraphIndex,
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
                    val maxAhead = if (thermalScheduler.currentThermalLevel() >= 3) 2 else 3
                    if (i > startIdx) {
                        while (true) {
                            val (unplayedAhead, isPausedBuffered) = withContext(Dispatchers.Main) {
                                val player = getOrCreatePlayer()
                                val ahead = (player.mediaItemCount - 1 - player.currentMediaItemIndex.coerceAtLeast(0)).coerceAtLeast(0)
                                val pausedWithBuffer = !player.playWhenReady && ahead >= maxAhead
                                ahead to pausedWithBuffer
                            }
                            if (unplayedAhead < maxAhead && !isPausedBuffered) break
                            delay(if (isPausedBuffered) 250L else 50L)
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
                                preferFastWav = true,
                            )
                        }
                    }
                    android.util.Log.i(
                        "EdgeTTS",
                        "pkg=$packageId idx=${i - startIdx} len=${sent.text.length} load=${metrics.loadMs}ms synth=${metrics.synthMs}ms audio=${metrics.audioDurationMs}ms rtf=${"%.2f".format(Locale.ROOT, metrics.rtf)}",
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