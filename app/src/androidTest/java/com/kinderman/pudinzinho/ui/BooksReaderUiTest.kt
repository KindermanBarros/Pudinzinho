package com.kinderman.pudinzinho.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.platform.io.PlatformTestStorageRegistry
import com.kinderman.pudinzinho.core.BookChapter
import com.kinderman.pudinzinho.core.BookParagraph
import com.kinderman.pudinzinho.core.BookSentence
import com.kinderman.pudinzinho.data.BookBookmark
import com.kinderman.pudinzinho.data.BookSummary
import com.kinderman.pudinzinho.data.StoredBook
import com.kinderman.pudinzinho.data.tts.TtsModelCatalog
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class BooksReaderUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun booksLibraryAndReaderSupportKindleControlsHighlightAndCollapse() {
        val paragraphs = (0 until 30).map { idx ->
            BookParagraph(
                index = idx,
                sentences = listOf(
                    BookSentence(idx * 2, "Parágrafo $idx, primeira frase de leitura."),
                    BookSentence(idx * 2 + 1, "Segunda frase sincronizada para narração."),
                ),
            )
        }
        val book = StoredBook(
            summary = BookSummary("0123456789abcdef", "Dom Casmurro", "Machado de Assis", "epub", "pt-br", 2, 60),
            chapters = listOf(
                BookChapter(0, "Capítulo I — Do título", paragraphs),
                BookChapter(1, "Capítulo II — Do livro", emptyList()),
            ),
        )
        var style by mutableStateOf(ReaderStyleState())
        var tappedSentence = -1

        compose.setContent {
            PudinzinhoTheme(dark = true) {
                Surface(Modifier.fillMaxSize()) {
                    ReaderScreen(
                        book = book,
                        chapterIndex = 0,
                        style = style,
                        installedPackages = listOf(TtsModelCatalog.packages.first()),
                        selectedPackageId = "kokoro-q8",
                        selectedVoiceId = "pf_dora",
                        speed = 1.0f,
                        isPlaying = false,
                        isSynthesizing = false,
                        activeSentenceGlobalIndex = 0,
                        onSelectChapter = {},
                        onUpdateStyle = { style = it },
                        onSelectPackage = {},
                        onSelectVoice = {},
                        onCycleSpeed = {},
                        onTogglePlay = {},
                        onPrevSentence = {},
                        onNextSentence = {},
                        onTapSentence = { tappedSentence = it },
                        onOpenTtsLab = {},
                    )
                }
            }
        }

        compose.onNodeWithText("Capítulo I — Do título").assertIsDisplayed()
        screenshot("reader-midnight")

        compose.onNodeWithText("Aa").performClick()
        compose.onNodeWithText("Sépia").performClick()
        compose.waitForIdle()
        assertEquals(ReaderPageTheme.WARM_SEPIA, style.theme)
        screenshot("reader-sepia-aa")

        compose.onNodeWithText("Parágrafo 0, primeira frase de leitura. Segunda frase sincronizada para narração.")
            .performTouchInput { click(topLeft + Offset(24f, 24f)) }
        compose.runOnIdle { assertEquals(0, tappedSentence) }

        compose.onNodeWithText("Parágrafo 1, primeira frase de leitura. Segunda frase sincronizada para narração.")
            .performTouchInput { swipeUp() }
        compose.waitForIdle()
    }

    @Test
    fun booksLibraryAndTtsLabRenderCleanly() {
        compose.setContent {
            PudinzinhoTheme(dark = true) {
                Surface(Modifier.fillMaxSize()) {
                    LibraryBooksScreen(
                        books = listOf(
                            BookSummary("0123456789abcdef", "Dom Casmurro", "Machado de Assis", "epub", "pt-br", 12, 340),
                        ),
                        bookmarks = mapOf("0123456789abcdef" to BookBookmark("0123456789abcdef", chapterIndex = 2)),
                        loading = false,
                        error = null,
                        onImportUri = {},
                        onOpenBook = {},
                        onDeleteBook = {},
                        onOpenTtsLab = {},
                    )
                }
            }
        }
        compose.onNodeWithText("Dom Casmurro").assertIsDisplayed()
        compose.onNodeWithText("Save\nOffline").assertIsDisplayed()
        screenshot("books-library")
    }

    @Test
    fun readerLocksParametersAndParagraphTapWhileGenerating() {
        val book = StoredBook(
            summary = BookSummary("0123456789abcdef", "Dom Casmurro", "Machado de Assis", "epub", "pt-br", 1, 2),
            chapters = listOf(
                BookChapter(
                    0,
                    "Capítulo I",
                    listOf(BookParagraph(0, listOf(BookSentence(0, "Primeira frase."), BookSentence(1, "Segunda frase.")))),
                ),
            ),
        )
        var tappedSentence = -1
        compose.setContent {
            PudinzinhoTheme(dark = true) {
                Surface(Modifier.fillMaxSize()) {
                    ReaderScreen(
                        book = book,
                        chapterIndex = 0,
                        style = ReaderStyleState(),
                        installedPackages = listOf(TtsModelCatalog.packages.first()),
                        selectedPackageId = "kokoro-q8",
                        selectedVoiceId = "pf_dora",
                        speed = 1.0f,
                        isPlaying = false,
                        isSynthesizing = true,
                        synthesisProgress = 0.42f,
                        activeSentenceGlobalIndex = 0,
                        onSelectChapter = {},
                        onUpdateStyle = {},
                        onSelectPackage = {},
                        onSelectVoice = {},
                        onCycleSpeed = {},
                        onTogglePlay = {},
                        onPrevSentence = {},
                        onNextSentence = {},
                        onTapSentence = { tappedSentence = it },
                        onOpenTtsLab = {},
                    )
                }
            }
        }
        compose.onNodeWithText("Gerando voz neural… 42%").assertIsDisplayed()
        compose.onNodeWithText("1.00x").assertIsNotEnabled()
        compose.onNodeWithText("Save\nOffline").assertIsNotEnabled()
        compose.onNodeWithText("Dora (PT)").assertIsNotEnabled()
        compose.onNodeWithText("Primeira frase. Segunda frase.").performTouchInput { click(topLeft + Offset(24f, 24f)) }
        compose.runOnIdle { assertEquals(-1, tappedSentence) }
    }

    @Test
    fun ttsLabScreenRendersPackages() {
        compose.setContent {
            PudinzinhoTheme(dark = true) {
                Surface(Modifier.fillMaxSize()) {
                    TtsBenchmarkScreen(
                        packages = TtsModelCatalog.packages,
                        installedIds = setOf("kokoro-q8"),
                        downloadingId = null,
                        downloadProgress = 0f,
                        r2BaseUrl = "",
                        useGpu = false,
                        benchmarking = false,
                        lastBenchmark = null,
                        ttsError = null,
                        onSaveR2Url = {},
                        onToggleGpu = {},
                        onDownloadPackage = {},
                        onDeletePackage = {},
                        onSpeakSample = { _, _, _ -> },
                        onRunBenchmark = { _, _, _ -> },
                    )
                }
            }
        }
        compose.onNodeWithText("Kokoro-82M Q8_0").assertIsDisplayed()
        screenshot("tts-lab")
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        PlatformTestStorageRegistry.getInstance().openOutputFile("screenshots/$name.png").use { out ->
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }
}
