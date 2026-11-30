package com.kinderman.pudinzinho.data

import com.kinderman.pudinzinho.core.EpubParser
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookRepositoryTest {
    @Test fun importsMarkdownAndEpubAtomicallyAndRestoresBookmarks() {
        val root = Files.createTempDirectory("books-test").toFile()
        try {
            val repo = BookRepository(root)
            val mdBook = repo.importStream(
                displayName = "cartas.md",
                mimeType = "text/markdown",
                input = "# Primeiro Capítulo\n\nNão há distância que apague o coração. Tudo fica bem.\n\n# Segundo\n\nAté breve.".byteInputStream(),
            )
            assertEquals("Primeiro Capítulo", mdBook.title)
            assertEquals("pt-br", mdBook.language)
            assertEquals(2, mdBook.chapterCount)
            assertEquals(3, mdBook.sentenceCount)

            val epubBytes = ByteArrayOutputStream().also { out ->
                ZipOutputStream(out).use { zip ->
                    mapOf(
                        "META-INF/container.xml" to "<container><rootfiles><rootfile full-path='OPS/book.opf'/></rootfiles></container>",
                        "OPS/book.opf" to "<package xmlns:dc='http://purl.org/dc/elements/1.1/'><metadata><dc:title>Our Story</dc:title><dc:creator>Pessoa B</dc:creator><dc:language>en</dc:language></metadata><manifest><item id='c1' href='c1.xhtml' media-type='application/xhtml+xml'/></manifest><spine><itemref idref='c1'/></spine></package>",
                        "OPS/c1.xhtml" to "<html><body><h1>Chapter One</h1><p>Hello my love. How are you?</p></body></html>",
                    ).forEach { (name, body) ->
                        zip.putNextEntry(ZipEntry(name))
                        zip.write(body.toByteArray())
                        zip.closeEntry()
                    }
                }
            }.toByteArray()

            val epubBook = repo.importStream(
                displayName = "story.epub",
                mimeType = "application/epub+zip",
                input = epubBytes.inputStream(),
            )
            assertEquals("Our Story", epubBook.title)
            assertEquals("Pessoa B", epubBook.author)
            assertEquals("en-us", epubBook.language)
            assertEquals(2, repo.listBooks().size)

            repo.saveBookmark(BookBookmark(mdBook.id, chapterIndex = 1, sentenceIndex = 2, scrollIndex = 1, scrollOffset = 42))
            val restored = BookRepository(root)
            val bookmark = restored.getBookmark(mdBook.id)
            assertNotNull(bookmark)
            assertEquals(1, bookmark?.chapterIndex)
            assertEquals(2, bookmark?.sentenceIndex)
            assertEquals(42, bookmark?.scrollOffset)

            val loaded = restored.loadBook(epubBook.id)
            assertNotNull(loaded)
            assertEquals(listOf("Hello my love.", "How are you?"),
                loaded!!.chapters.single().paragraphs.single().sentences.map { it.text })

            assertTrue(restored.deleteBook(mdBook.id))
            assertEquals(listOf(epubBook.id), restored.listBooks().map { it.id })
        } finally {
            root.deleteRecursively()
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmptyOrCorruptBookWithoutLeavingTempDirectories() {
        val root = Files.createTempDirectory("books-corrupt-test").toFile()
        try {
            val repo = BookRepository(root)
            try {
                repo.importStream("broken.epub", "application/epub+zip", byteArrayOf(1, 2, 3).inputStream())
            } finally {
                assertTrue(root.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun decodesWindows1252PortugueseTextAndRejectsPdfCleanly() {
        val root = Files.createTempDirectory("books-encoding-test").toFile()
        try {
            val repo = BookRepository(root)
            val latin1Bytes = "Coração de maçã.".toByteArray(java.nio.charset.Charset.forName("windows-1252"))
            val summary = repo.importStream("poema.txt", "text/plain", latin1Bytes.inputStream())
            val loaded = repo.loadBook(summary.id)!!
            assertEquals("Coração de maçã.", loaded.chapters.single().paragraphs.single().sentences.single().text)

            val pdfErr = runCatching {
                repo.importStream("livro.pdf", "application/pdf", "%PDF-1.7\n...".toByteArray().inputStream())
            }.exceptionOrNull()
            assertTrue(pdfErr is IllegalArgumentException)
            assertTrue(pdfErr?.message?.contains("PDF") == true)
        } finally {
            root.deleteRecursively()
        }
    }
}
