package com.kinderman.pudinzinho.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.BookChapter
import com.kinderman.pudinzinho.core.BookParagraph
import com.kinderman.pudinzinho.core.BookSentence
import com.kinderman.pudinzinho.data.BookBookmark
import com.kinderman.pudinzinho.data.BookSummary
import com.kinderman.pudinzinho.data.StoredBook
import com.kinderman.pudinzinho.data.tts.BookPreRenderSummary
import com.kinderman.pudinzinho.data.tts.BookPreRenderUiState
import com.kinderman.pudinzinho.data.tts.TtsModelCatalog
import com.kinderman.pudinzinho.data.tts.TtsModelPackage
import java.io.File
import java.util.Locale

enum class ReaderPageTheme { MIDNIGHT_ROSE, SOFT_CREAM, WARM_SEPIA }
enum class ReaderMarginPreset(val horizontalDp: Int) { COMPACT(16), COMFORTABLE(26), WIDE(38) }

data class ReaderStyleState(
    val theme: ReaderPageTheme = ReaderPageTheme.MIDNIGHT_ROSE,
    val serif: Boolean = true,
    val fontSizeSp: Int = 19,
    val lineHeightMultiplier: Float = 1.55f,
    val margin: ReaderMarginPreset = ReaderMarginPreset.COMFORTABLE,
    val justified: Boolean = false,
)

@Composable
fun LibraryBooksScreen(
    books: List<BookSummary>,
    bookmarks: Map<String, BookBookmark>,
    preRenderState: BookPreRenderUiState = BookPreRenderUiState(),
    preRenderSummaries: Map<String, BookPreRenderSummary> = emptyMap(),
    isBusyGenerating: Boolean = preRenderState.isRunning,
    loading: Boolean,
    error: String?,
    onImportUri: (Uri) -> Unit,
    onOpenBook: (String) -> Unit,
    onDeleteBook: (String) -> Unit,
    onPreRenderBook: (String) -> Unit = {},
    onCancelPreRender: () -> Unit = {},
    onOpenTtsLab: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImportUri(uri)
    }
    Column(
        modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.books_heading), style = MaterialTheme.typography.headlineLarge)
        Text(
            stringResource(R.string.books_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = { picker.launch(arrayOf("application/epub+zip", "text/markdown", "text/plain", "*/*")) },
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.books_import), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(onClick = onOpenTtsLab) {
                Text(stringResource(R.string.books_voice_models))
            }
        }
        if (loading) {
            Text("Carregando estante…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (books.isEmpty() && !loading) {
            OutlinedCard(shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.AutoStories, null, tint = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.books_empty_title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.books_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(books, key = { it.id }) { book ->
                    val bookmark = bookmarks[book.id]
                    OutlinedCard(
                        onClick = { onOpenBook(book.id) },
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            if (book.coverPath != null) {
                                AsyncImage(
                                    model = File(book.coverPath),
                                    contentDescription = book.title,
                                    modifier = Modifier.size(56.dp, 76.dp).clip(RoundedCornerShape(10.dp)),
                                )
                            } else {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.size(56.dp, 76.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.AutoStories,
                                        null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(14.dp),
                                    )
                                }
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (book.author.isNotBlank()) {
                                    Text(book.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                }
                                Text(
                                    stringResource(R.string.books_stats, book.format.uppercase(Locale.ROOT), book.chapterCount, book.sentenceCount),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (bookmark != null) {
                                    Text(
                                        stringResource(R.string.books_continue_chapter, bookmark.chapterIndex + 1),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                val isPreRendering = preRenderState.isRunning && preRenderState.bookId == book.id
                                val summary = preRenderSummaries[book.id]
                                if (isPreRendering) {
                                    val pct = (preRenderState.progress.coerceIn(0f, 1f) * 100f).toInt()
                                    LinearProgressIndicator(
                                        progress = { preRenderState.progress.coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    val text = if (!preRenderState.etaText.isNullOrBlank()) {
                                        stringResource(
                                            R.string.book_prerender_progress_eta,
                                            preRenderState.completedParagraphs,
                                            preRenderState.totalParagraphs,
                                            pct,
                                            preRenderState.etaText.orEmpty(),
                                        )
                                    } else {
                                        stringResource(
                                            R.string.book_prerender_progress,
                                            preRenderState.completedParagraphs,
                                            preRenderState.totalParagraphs,
                                            pct,
                                        )
                                    }
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Text(text, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                                        TextButton(onClick = onCancelPreRender) { Text(stringResource(R.string.tts_cancel)) }
                                    }
                                } else if (summary != null && summary.isComplete) {
                                    Text(
                                        stringResource(R.string.book_prerender_ready),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                } else if (summary != null && summary.cachedParagraphs > 0) {
                                    Text(
                                        stringResource(R.string.book_prerender_resume, (summary.fraction * 100f).toInt()),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                    )
                                }
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (!preRenderState.isRunning) {
                                    val summary = preRenderSummaries[book.id]
                                    if (summary == null || !summary.isComplete) {
                                        OutlinedButton(
                                            onClick = { onPreRenderBook(book.id) },
                                            enabled = !isBusyGenerating,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        ) {
                                            Text(
                                                text = stringResource(R.string.book_prerender_button),
                                                style = MaterialTheme.typography.labelSmall,
                                                textAlign = TextAlign.Center,
                                                lineHeight = 14.sp,
                                            )
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = { onDeleteBook(book.id) },
                                    enabled = !(preRenderState.isRunning && preRenderState.bookId == book.id),
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.books_delete))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReaderScreen(
    book: StoredBook,
    chapterIndex: Int,
    style: ReaderStyleState,
    installedPackages: List<TtsModelPackage>,
    selectedPackageId: String,
    selectedVoiceId: String,
    speed: Float,
    isPlaying: Boolean,
    isSynthesizing: Boolean,
    isGenerating: Boolean = false,
    synthesisProgress: Float = 0f,
    generatedParagraphs: Int = 0,
    totalParagraphs: Int = 0,
    synthesisEtaText: String? = null,
    activeSentenceGlobalIndex: Int,
    preRenderState: BookPreRenderUiState = BookPreRenderUiState(),
    preRenderSummary: BookPreRenderSummary? = null,
    onSelectChapter: (Int) -> Unit,
    onUpdateStyle: (ReaderStyleState) -> Unit,
    onSelectPackage: (String) -> Unit,
    onSelectVoice: (String) -> Unit,
    onCycleSpeed: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrevSentence: () -> Unit,
    onNextSentence: () -> Unit,
    onTapSentence: (Int) -> Unit,
    onCancelGeneration: () -> Unit = {},
    onStartPreRender: () -> Unit = {},
    onCancelPreRender: () -> Unit = {},
    onOpenTtsLab: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isBusyGenerating = isSynthesizing || isGenerating || preRenderState.isRunning
    val chapter = book.chapters.getOrNull(chapterIndex) ?: book.chapters.firstOrNull() ?: return
    val (bgColor, textColor, highlightBg) = when (style.theme) {
        ReaderPageTheme.MIDNIGHT_ROSE -> Triple(Color(0xFF21191F), Color(0xFFF7E7ED), Color(0xFF71364D))
        ReaderPageTheme.SOFT_CREAM -> Triple(Color(0xFFFFF8F6), Color(0xFF34242C), Color(0xFFFADCE5))
        ReaderPageTheme.WARM_SEPIA -> Triple(Color(0xFFF5ECD8), Color(0xFF3B2F23), Color(0xFFE6D2B5))
    }

    var showAaPanel by rememberSaveable { mutableStateOf(false) }
    var showChapters by rememberSaveable { mutableStateOf(false) }
    var collapsed by rememberSaveable(book.summary.id, chapterIndex) { mutableStateOf(false) }
    var downwardDragPx by remember(book.summary.id, chapterIndex) { mutableFloatStateOf(0f) }
    var scrollingUp by remember(book.summary.id, chapterIndex) { mutableStateOf(false) }
    val collapseThresholdPx = with(LocalDensity.current) { 24.dp.toPx() }

    val listState = rememberSaveable(book.summary.id, chapterIndex, saver = LazyListState.Saver) { LazyListState() }
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    var following by rememberSaveable(book.summary.id, chapterIndex) { mutableStateOf(true) }
    LaunchedEffect(dragged) { if (dragged) following = false }

    val activeParagraphIdx = remember(chapter, activeSentenceGlobalIndex) {
        if (activeSentenceGlobalIndex < 0) -1
        else chapter.paragraphs.indexOfFirst { p -> p.sentences.any { it.globalIndex == activeSentenceGlobalIndex } }
    }
    LaunchedEffect(activeParagraphIdx, following) {
        if (following && activeParagraphIdx >= 0) {
            listState.animateScrollToItem(activeParagraphIdx)
        }
    }

    val isAtTop by remember(listState) {
        derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset <= 8 }
    }
    LaunchedEffect(isAtTop, scrollingUp) {
        if (collapsed && scrollingUp && isAtTop) {
            collapsed = false
            scrollingUp = false
            downwardDragPx = 0f
        }
    }

    val collapseConnection = remember(book.summary.id, chapterIndex, collapseThresholdPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) {
                    if (available.y < -1f) {
                        scrollingUp = false
                        downwardDragPx += -available.y
                        if (!collapsed && downwardDragPx >= collapseThresholdPx) {
                            collapsed = true
                            downwardDragPx = 0f
                        }
                    } else if (available.y > 1f) {
                        scrollingUp = true
                        downwardDragPx = 0f
                    }
                }
                return Offset.Zero
            }
        }
    }

    Surface(color = bgColor, contentColor = textColor, modifier = modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 840.dp
            Row(Modifier.fillMaxSize()) {
                if (wide) {
                    Column(
                        Modifier
                            .width(280.dp)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(book.summary.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        AudiobookControlStrip(
                            installedPackages = installedPackages,
                            selectedPackageId = selectedPackageId,
                            selectedVoiceId = selectedVoiceId,
                            speed = speed,
                            isPlaying = isPlaying,
                            isSynthesizing = isSynthesizing,
                            isGenerating = isGenerating,
                            synthesisProgress = synthesisProgress,
                            generatedParagraphs = generatedParagraphs,
                            totalParagraphs = totalParagraphs,
                            synthesisEtaText = synthesisEtaText,
                            isPreRendering = preRenderState.isRunning && preRenderState.bookId == book.summary.id,
                            preRenderState = preRenderState,
                            preRenderSummary = preRenderSummary,
                            onSelectPackage = onSelectPackage,
                            onSelectVoice = onSelectVoice,
                            onCycleSpeed = onCycleSpeed,
                            onTogglePlay = onTogglePlay,
                            onPrevSentence = onPrevSentence,
                            onNextSentence = onNextSentence,
                            onCancelGeneration = onCancelGeneration,
                            onStartPreRender = onStartPreRender,
                            onCancelPreRender = onCancelPreRender,
                            onOpenTtsLab = onOpenTtsLab,
                        )
                        HorizontalDivider()
                        Text(stringResource(R.string.reader_chapters_button), style = MaterialTheme.typography.titleSmall)
                        book.chapters.forEachIndexed { idx, ch ->
                            TextButton(onClick = { onSelectChapter(idx) }, enabled = !isBusyGenerating, modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    ch.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (idx == chapterIndex) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight().nestedScroll(collapseConnection)) {
                    if (!wide) {
                        AnimatedVisibility(visible = collapsed, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { collapsed = false }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    chapter.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { showAaPanel = !showAaPanel; collapsed = false }) {
                                    Text(stringResource(R.string.reader_aa_button))
                                }
                                IconButton(onClick = onTogglePlay) {
                                    Icon(
                                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        stringResource(if (isPlaying) R.string.reader_pause_audiobook else R.string.reader_play_audiobook),
                                    )
                                }
                            }
                        }
                        AnimatedVisibility(visible = !collapsed, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(book.summary.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(chapter.title, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    TextButton(onClick = { showChapters = !showChapters }, enabled = !isBusyGenerating) { Text(stringResource(R.string.reader_chapters_button)) }
                                    TextButton(onClick = { showAaPanel = !showAaPanel }) { Text(stringResource(R.string.reader_aa_button)) }
                                }
                                AudiobookControlStrip(
                                    installedPackages = installedPackages,
                                    selectedPackageId = selectedPackageId,
                                    selectedVoiceId = selectedVoiceId,
                                    speed = speed,
                                    isPlaying = isPlaying,
                                    isSynthesizing = isSynthesizing,
                                    isGenerating = isGenerating,
                                    synthesisProgress = synthesisProgress,
                                    generatedParagraphs = generatedParagraphs,
                                    totalParagraphs = totalParagraphs,
                                    synthesisEtaText = synthesisEtaText,
                                    isPreRendering = preRenderState.isRunning && preRenderState.bookId == book.summary.id,
                                    preRenderState = preRenderState,
                                    preRenderSummary = preRenderSummary,
                                    onSelectPackage = onSelectPackage,
                                    onSelectVoice = onSelectVoice,
                                    onCycleSpeed = onCycleSpeed,
                                    onTogglePlay = onTogglePlay,
                                    onPrevSentence = onPrevSentence,
                                    onNextSentence = onNextSentence,
                                    onCancelGeneration = onCancelGeneration,
                                    onStartPreRender = onStartPreRender,
                                    onCancelPreRender = onCancelPreRender,
                                    onOpenTtsLab = onOpenTtsLab,
                                )
                            }
                        }
                    } else {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(chapter.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            TextButton(onClick = { showAaPanel = !showAaPanel }) { Text(stringResource(R.string.reader_aa_button)) }
                        }
                    }

                    if (showAaPanel) {
                        ReaderTypographyPanel(style = style, onUpdateStyle = onUpdateStyle)
                    }
                    if (!wide && showChapters) {
                        OutlinedCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), shape = RoundedCornerShape(16.dp)) {
                            Column(Modifier.padding(8.dp)) {
                                book.chapters.forEachIndexed { idx, ch ->
                                    TextButton(onClick = { onSelectChapter(idx); showChapters = false }, enabled = !isBusyGenerating, modifier = Modifier.fillMaxWidth()) {
                                        Text(ch.title, fontWeight = if (idx == chapterIndex) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.fillMaxWidth())
                                    }
                                }
                            }
                        }
                    }
                    if (!following && activeParagraphIdx >= 0) {
                        TextButton(onClick = { following = true }, modifier = Modifier.align(Alignment.End).padding(horizontal = 16.dp)) {
                            Text(stringResource(R.string.reader_follow_reading))
                        }
                    }

                    val bodyFont = if (style.serif) FontFamily.Serif else FontFamily.SansSerif
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = style.margin.horizontalDp.dp, vertical = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        itemsIndexed(chapter.paragraphs, key = { _, p -> p.index }) { _, paragraph ->
                            ReaderParagraphText(
                                paragraph = paragraph,
                                isSelected = (paragraph.index == activeParagraphIdx),
                                highlightBg = highlightBg,
                                textColor = textColor,
                                fontFamily = bodyFont,
                                fontSizeSp = style.fontSizeSp,
                                lineHeightMultiplier = style.lineHeightMultiplier,
                                justified = style.justified,
                                enabled = !isBusyGenerating,
                                onTapParagraph = { firstGlobalIdx ->
                                    following = true
                                    onTapSentence(firstGlobalIdx)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudiobookControlStrip(
    installedPackages: List<TtsModelPackage>,
    selectedPackageId: String,
    selectedVoiceId: String,
    speed: Float,
    isPlaying: Boolean,
    isSynthesizing: Boolean,
    isGenerating: Boolean = false,
    synthesisProgress: Float = 0f,
    generatedParagraphs: Int = 0,
    totalParagraphs: Int = 0,
    synthesisEtaText: String? = null,
    isPreRendering: Boolean = false,
    preRenderState: BookPreRenderUiState = BookPreRenderUiState(),
    preRenderSummary: BookPreRenderSummary? = null,
    onSelectPackage: (String) -> Unit,
    onSelectVoice: (String) -> Unit,
    onCycleSpeed: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrevSentence: () -> Unit,
    onNextSentence: () -> Unit,
    onCancelGeneration: () -> Unit = {},
    onStartPreRender: () -> Unit = {},
    onCancelPreRender: () -> Unit = {},
    onOpenTtsLab: () -> Unit,
) {
    val isBusyGenerating = isSynthesizing || isGenerating || isPreRendering || preRenderState.isRunning
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (installedPackages.isEmpty()) {
            MessageBanner(
                text = stringResource(R.string.reader_download_voice_prompt),
                action = stringResource(R.string.reader_open_tts_lab),
                onAction = onOpenTtsLab,
            )
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onPrevSentence, enabled = !isBusyGenerating) {
                        Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.reader_prev_sentence))
                    }
                    FilledIconButton(onClick = onTogglePlay) {
                        Icon(
                            if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            stringResource(if (isPlaying) R.string.reader_pause_audiobook else R.string.reader_play_audiobook),
                        )
                    }
                    IconButton(onClick = onNextSentence, enabled = !isBusyGenerating) {
                        Icon(Icons.Rounded.SkipNext, stringResource(R.string.reader_next_sentence))
                    }
                    OutlinedButton(onClick = onCycleSpeed, enabled = !isBusyGenerating) {
                        Text("${"%.2f".format(Locale.ROOT, speed)}x")
                    }
                }
                Spacer(Modifier.weight(1f))
                if (!isPreRendering) {
                    if (preRenderSummary != null && preRenderSummary.isComplete) {
                        Text(
                            stringResource(R.string.book_prerender_ready),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        OutlinedButton(
                            onClick = onStartPreRender,
                            enabled = !isBusyGenerating,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.book_prerender_button),
                                style = MaterialTheme.typography.labelSmall,
                                textAlign = TextAlign.Center,
                                lineHeight = 14.sp,
                            )
                        }
                    }
                }
            }
            if (isPreRendering) {
                val pct = (preRenderState.progress.coerceIn(0f, 1f) * 100f).toInt()
                LinearProgressIndicator(
                    progress = { preRenderState.progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
                val text = if (!preRenderState.etaText.isNullOrBlank()) {
                    stringResource(
                        R.string.book_prerender_progress_eta,
                        preRenderState.completedParagraphs,
                        preRenderState.totalParagraphs,
                        pct,
                        preRenderState.etaText.orEmpty(),
                    )
                } else {
                    stringResource(
                        R.string.book_prerender_progress,
                        preRenderState.completedParagraphs,
                        preRenderState.totalParagraphs,
                        pct,
                    )
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(text, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = onCancelPreRender) { Text(stringResource(R.string.tts_cancel)) }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                installedPackages.forEach { pkg ->
                    FilterChip(
                        selected = pkg.id == selectedPackageId,
                        onClick = { onSelectPackage(pkg.id) },
                        enabled = !isBusyGenerating,
                        label = { Text(pkg.title.substringBefore(" +"), maxLines = 1) },
                    )
                }
            }
            val voices = if (selectedPackageId.startsWith("orpheus")) {
                listOf("kinderman" to "Clone Kinderman", "tara" to "Tara")
            } else {
                listOf("pf_dora" to "Dora (PT)", "pm_alex" to "Alex (PT)", "af_heart" to "Heart (EN)")
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                voices.forEach { (id, label) ->
                    FilterChip(
                        selected = selectedVoiceId == id,
                        onClick = { onSelectVoice(id) },
                        enabled = !isBusyGenerating,
                        label = { Text(label) },
                    )
                }
            }
        }
        if (isSynthesizing || isGenerating) {
            val pct = (synthesisProgress.coerceIn(0f, 1f) * 100f).toInt()
            LinearProgressIndicator(
                progress = { synthesisProgress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
            )
            val statusText = when {
                isSynthesizing -> stringResource(R.string.reader_synthesizing_pct, pct)
                !synthesisEtaText.isNullOrBlank() -> stringResource(
                    R.string.reader_generating_chapter_eta,
                    generatedParagraphs,
                    totalParagraphs.coerceAtLeast(1),
                    pct,
                    synthesisEtaText.orEmpty(),
                )
                else -> stringResource(
                    R.string.reader_generating_chapter_pct,
                    generatedParagraphs,
                    totalParagraphs.coerceAtLeast(1),
                    pct,
                )
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(statusText, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = onCancelGeneration) { Text(stringResource(R.string.tts_cancel)) }
            }
        }
    }
}

@Composable
private fun ReaderTypographyPanel(
    style: ReaderStyleState,
    onUpdateStyle: (ReaderStyleState) -> Unit,
) {
    OutlinedCard(
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = style.theme == ReaderPageTheme.MIDNIGHT_ROSE, onClick = { onUpdateStyle(style.copy(theme = ReaderPageTheme.MIDNIGHT_ROSE)) }, label = { Text(stringResource(R.string.reader_theme_midnight)) })
                FilterChip(selected = style.theme == ReaderPageTheme.SOFT_CREAM, onClick = { onUpdateStyle(style.copy(theme = ReaderPageTheme.SOFT_CREAM)) }, label = { Text(stringResource(R.string.reader_theme_cream)) })
                FilterChip(selected = style.theme == ReaderPageTheme.WARM_SEPIA, onClick = { onUpdateStyle(style.copy(theme = ReaderPageTheme.WARM_SEPIA)) }, label = { Text(stringResource(R.string.reader_theme_sepia)) })
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = style.serif, onClick = { onUpdateStyle(style.copy(serif = true)) }, label = { Text(stringResource(R.string.reader_font_serif)) })
                FilterChip(selected = !style.serif, onClick = { onUpdateStyle(style.copy(serif = false)) }, label = { Text(stringResource(R.string.reader_font_sans)) })
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { onUpdateStyle(style.copy(fontSizeSp = (style.fontSizeSp - 1).coerceIn(14, 28))) }) {
                    Icon(Icons.Rounded.Remove, null)
                }
                Text("${style.fontSizeSp} sp", style = MaterialTheme.typography.labelMedium)
                IconButton(onClick = { onUpdateStyle(style.copy(fontSizeSp = (style.fontSizeSp + 1).coerceIn(14, 28))) }) {
                    Icon(Icons.Rounded.Add, null)
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1.35f, 1.55f, 1.80f).forEach { lh ->
                    FilterChip(
                        selected = kotlin.math.abs(style.lineHeightMultiplier - lh) < 0.05f,
                        onClick = { onUpdateStyle(style.copy(lineHeightMultiplier = lh)) },
                        label = { Text("${"%.2f".format(Locale.ROOT, lh)}x") },
                    )
                }
                FilterChip(selected = style.margin == ReaderMarginPreset.COMPACT, onClick = { onUpdateStyle(style.copy(margin = ReaderMarginPreset.COMPACT)) }, label = { Text(stringResource(R.string.reader_margin_compact)) })
                FilterChip(selected = style.margin == ReaderMarginPreset.COMFORTABLE, onClick = { onUpdateStyle(style.copy(margin = ReaderMarginPreset.COMFORTABLE)) }, label = { Text(stringResource(R.string.reader_margin_comfortable)) })
                FilterChip(selected = style.margin == ReaderMarginPreset.WIDE, onClick = { onUpdateStyle(style.copy(margin = ReaderMarginPreset.WIDE)) }, label = { Text(stringResource(R.string.reader_margin_wide)) })
                FilterChip(selected = !style.justified, onClick = { onUpdateStyle(style.copy(justified = false)) }, label = { Text(stringResource(R.string.reader_align_left)) })
                FilterChip(selected = style.justified, onClick = { onUpdateStyle(style.copy(justified = true)) }, label = { Text(stringResource(R.string.reader_align_justify)) })
            }
        }
    }
}

@Composable
private fun ReaderParagraphText(
    paragraph: BookParagraph,
    isSelected: Boolean,
    highlightBg: Color,
    textColor: Color,
    fontFamily: FontFamily,
    fontSizeSp: Int,
    lineHeightMultiplier: Float,
    justified: Boolean,
    enabled: Boolean = true,
    onTapParagraph: (Int) -> Unit,
) {
    val fullText = remember(paragraph) {
        paragraph.sentences.joinToString(" ") { it.text }
    }
    val firstGlobalIndex = paragraph.sentences.firstOrNull()?.globalIndex ?: -1
    Text(
        text = fullText,
        style = MaterialTheme.typography.bodyLarge.copy(
            fontFamily = fontFamily,
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * lineHeightMultiplier).sp,
            textAlign = if (justified) TextAlign.Justify else TextAlign.Start,
            color = textColor,
            fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                if (isSelected) {
                    val padX = 8.dp.toPx()
                    val padY = 4.dp.toPx()
                    val r = 10.dp.toPx()
                    drawRoundRect(
                        color = highlightBg,
                        topLeft = androidx.compose.ui.geometry.Offset(-padX, -padY),
                        size = androidx.compose.ui.geometry.Size(size.width + padX * 2f, size.height + padY * 2f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r),
                    )
                }
            }
            .pointerInput(paragraph, enabled) {
                detectTapGestures {
                    if (enabled && firstGlobalIndex >= 0) onTapParagraph(firstGlobalIndex)
                }
            },
    )
}

@Preview(showBackground = true)
@Composable
fun LibraryBooksPreview() {
    PudinzinhoTheme {
        LibraryBooksScreen(
            books = listOf(
                BookSummary("1234567890abcdef", "Dom Casmurro", "Machado de Assis", "epub", "pt-br", 12, 340),
            ),
            bookmarks = mapOf("1234567890abcdef" to BookBookmark("1234567890abcdef", chapterIndex = 2)),
            loading = false,
            error = null,
            onImportUri = {},
            onOpenBook = {},
            onDeleteBook = {},
            onOpenTtsLab = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
fun ReaderScreenPreview() {
    val sample = StoredBook(
        summary = BookSummary("1234567890abcdef", "Dom Casmurro", "Machado de Assis", "epub", "pt-br", 1, 2),
        chapters = listOf(
            BookChapter(
                index = 0,
                title = "Capítulo I — Do título",
                paragraphs = listOf(
                    BookParagraph(
                        index = 0,
                        sentences = listOf(
                            BookSentence(0, "Uma noite destas, vindo da cidade para o Engenho Novo, encontrei no trem da Central um rapaz aqui do bairro."),
                            BookSentence(1, "Cumprimentou-me, sentou-se ao pé de mim, falou da lua e dos ministros."),
                        ),
                    ),
                ),
            ),
        ),
    )
    PudinzinhoTheme {
        ReaderScreen(
            book = sample,
            chapterIndex = 0,
            style = ReaderStyleState(),
            installedPackages = listOf(TtsModelCatalog.packages.first()),
            selectedPackageId = "kokoro-q8",
            selectedVoiceId = "pf_dora",
            speed = 1.0f,
            isPlaying = false,
            isSynthesizing = false,
            activeSentenceGlobalIndex = 0,
            onSelectChapter = {},
            onUpdateStyle = {},
            onSelectPackage = {},
            onSelectVoice = {},
            onCycleSpeed = {},
            onTogglePlay = {},
            onPrevSentence = {},
            onNextSentence = {},
            onTapSentence = {},
            onOpenTtsLab = {},
        )
    }
}
