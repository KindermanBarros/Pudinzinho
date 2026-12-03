package com.kinderman.pudinzinho.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.google.gson.Gson
import com.kinderman.pudinzinho.core.BookChapter
import com.kinderman.pudinzinho.core.BookSegmenter
import com.kinderman.pudinzinho.core.EpubParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Locale

data class BookSummary(
    val id: String,
    val title: String,
    val author: String,
    val format: String,
    val language: String,
    val chapterCount: Int,
    val sentenceCount: Int,
    val coverPath: String? = null,
    val addedAtMs: Long = 0L,
)

data class BookBookmark(
    val bookId: String,
    val chapterIndex: Int = 0,
    val sentenceIndex: Int = 0,
    val scrollIndex: Int = 0,
    val scrollOffset: Int = 0,
    val updatedAtMs: Long = System.currentTimeMillis(),
)

data class StoredBook(
    val summary: BookSummary,
    val chapters: List<BookChapter>,
)

/**
 * Private library storage under `filesDir/books/<bookId>/`.
 * Imports SAF streams atomically via `.tmp` directories and persists parsed chapters + bookmarks.
 */
class BookRepository(private val booksDir: File) {
    private val gson = Gson()

    init {
        booksDir.mkdirs()
    }

    fun importUri(context: Context, uri: Uri): BookSummary {
        val resolver = context.contentResolver
        val displayName = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull().orEmpty()
        val mimeType = runCatching { resolver.getType(uri) }.getOrNull()
        val input = requireNotNull(resolver.openInputStream(uri)) { "Não foi possível abrir o arquivo selecionado." }
        return input.use { importStream(displayName, mimeType, it) }
    }

    fun importStream(displayName: String, mimeType: String?, input: InputStream): BookSummary {
        val rawBytes = readBounded(input, MAX_IMPORT_BYTES)
        require(rawBytes.isNotEmpty()) { "O arquivo selecionado está vazio." }
        val bookId = sha256Hex(rawBytes).take(16)
        val ext = detectExtension(displayName, mimeType, rawBytes)
        val tmpDir = File(booksDir, "$bookId.${System.nanoTime()}.tmp")
        val targetDir = File(booksDir, bookId)
        try {
            tmpDir.mkdirs()
            val sourceFile = File(tmpDir, "source.$ext")
            sourceFile.writeBytes(rawBytes)

            val fallbackTitle = displayName.substringBeforeLast('.').trim().ifBlank { "Leitura" }
            val chapters: List<BookChapter>
            val title: String
            val author: String
            val language: String
            var coverFile: File? = null

            if (ext == "epub") {
                val parsed = EpubParser.parseBook(rawBytes.inputStream())
                require(parsed.chapters.isNotEmpty()) { "Nenhum capítulo legível encontrado no EPUB." }
                chapters = parsed.chapters
                title = parsed.title.ifBlank {
                    parsed.chapters.firstOrNull()?.title?.takeIf { it.isNotBlank() } ?: fallbackTitle
                }
                author = parsed.author
                language = parsed.language
                if (parsed.coverBytes != null && parsed.coverExtension != null) {
                    val outCover = File(tmpDir, "cover.${parsed.coverExtension}")
                    outCover.writeBytes(parsed.coverBytes!!)
                    coverFile = outCover
                }
            } else {
                val text = decodeTextSmart(rawBytes)
                val segmented = BookSegmenter.segment(text)
                require(segmented.isNotEmpty()) { "Nenhum texto legível encontrado no arquivo." }
                chapters = segmented
                title = segmented.firstOrNull()?.title?.takeIf { it.isNotBlank() } ?: fallbackTitle
                author = ""
                language = BookSegmenter.detectLanguage(text)
            }

            val sentenceCount = chapters.sumOf { ch -> ch.paragraphs.sumOf { it.sentences.size } }
            require(sentenceCount > 0) { "O livro não contém frases para leitura." }

            val finalCoverPath = coverFile?.let { File(targetDir, it.name).absolutePath }
            val summary = BookSummary(
                id = bookId,
                title = title,
                author = author,
                format = ext,
                language = language,
                chapterCount = chapters.size,
                sentenceCount = sentenceCount,
                coverPath = finalCoverPath,
                addedAtMs = System.currentTimeMillis(),
            )
            val existingBookmark = getBookmark(bookId)
            File(tmpDir, "book.json").writeText(gson.toJson(StoredBook(summary, chapters)), Charsets.UTF_8)
            File(tmpDir, "summary.json").writeText(gson.toJson(summary), Charsets.UTF_8)
            if (existingBookmark != null) {
                File(tmpDir, "bookmark.json").writeText(gson.toJson(existingBookmark), Charsets.UTF_8)
            }

            if (targetDir.exists()) targetDir.deleteRecursively()
            try {
                Files.move(tmpDir.toPath(), targetDir.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } catch (_: Exception) {
                check(tmpDir.renameTo(targetDir)) { "Falha ao salvar o livro." }
            }
            return summary
        } finally {
            if (tmpDir.exists()) tmpDir.deleteRecursively()
        }
    }

    fun listBooks(): List<BookSummary> =
        booksDir.listFiles()
            .orEmpty()
            .filter { it.isDirectory && !it.name.endsWith(".tmp") }
            .mapNotNull { dir ->
                val summaryFile = File(dir, "summary.json")
                if (!summaryFile.isFile) return@mapNotNull null
                runCatching { gson.fromJson(summaryFile.readText(Charsets.UTF_8), BookSummary::class.java) }.getOrNull()
            }
            .sortedByDescending { it.addedAtMs }

    fun loadBook(bookId: String): StoredBook? {
        if (!SAFE_ID.matches(bookId)) return null
        val file = File(File(booksDir, bookId), "book.json")
        if (!file.isFile) return null
        return runCatching { gson.fromJson(file.readText(Charsets.UTF_8), StoredBook::class.java) }.getOrNull()
    }

    fun getBookmark(bookId: String): BookBookmark? {
        if (!SAFE_ID.matches(bookId)) return null
        val file = File(File(booksDir, bookId), "bookmark.json")
        if (!file.isFile) return null
        return runCatching { gson.fromJson(file.readText(Charsets.UTF_8), BookBookmark::class.java) }.getOrNull()
    }

    fun saveBookmark(bookmark: BookBookmark) {
        if (!SAFE_ID.matches(bookmark.bookId)) return
        val dir = File(booksDir, bookmark.bookId)
        if (!dir.isDirectory) return
        val tmp = File(dir, "bookmark.json.tmp")
        val target = File(dir, "bookmark.json")
        tmp.writeText(gson.toJson(bookmark), Charsets.UTF_8)
        try {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (_: Exception) {
            target.delete()
            tmp.renameTo(target)
        }
    }

    fun deleteBook(bookId: String): Boolean {
        if (!SAFE_ID.matches(bookId)) return false
        val dir = File(booksDir, bookId)
        return dir.exists() && dir.deleteRecursively()
    }

    private fun detectExtension(displayName: String, mimeType: String?, rawBytes: ByteArray): String {
        val lower = displayName.lowercase(Locale.ROOT)
        val isPdf = lower.endsWith(".pdf") ||
            mimeType == "application/pdf" ||
            (rawBytes.size >= 5 && String(rawBytes, 0, 5, Charsets.US_ASCII) == "%PDF-")
        require(!isPdf) { "Arquivos PDF ainda não são suportados. Escolha um arquivo .epub, .md ou .txt." }
        val hasZipMagic = rawBytes.size >= 4 &&
            rawBytes[0] == 0x50.toByte() && rawBytes[1] == 0x4B.toByte() &&
            rawBytes[2] == 0x03.toByte() && rawBytes[3] == 0x04.toByte()
        return when {
            lower.endsWith(".epub") || mimeType == "application/epub+zip" || hasZipMagic -> "epub"
            lower.endsWith(".md") || lower.endsWith(".markdown") || mimeType == "text/markdown" -> "md"
            else -> "txt"
        }
    }

    private fun decodeTextSmart(rawBytes: ByteArray): String {
        val offset = if (rawBytes.size >= 3 &&
            rawBytes[0] == 0xEF.toByte() && rawBytes[1] == 0xBB.toByte() && rawBytes[2] == 0xBF.toByte()
        ) 3 else 0
        val utf8Decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return runCatching {
            utf8Decoder.decode(ByteBuffer.wrap(rawBytes, offset, rawBytes.size - offset)).toString()
        }.getOrElse {
            String(rawBytes, offset, rawBytes.size - offset, Charset.forName("windows-1252"))
        }
    }

    private fun readBounded(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(out.size() + count <= maxBytes) { "Arquivo excede o limite de 32 MB." }
            out.write(buffer, 0, count)
        }
        return out.toByteArray()
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(Locale.ROOT, it) }

    companion object {
        private const val MAX_IMPORT_BYTES = 64 * 1024 * 1024
        private val SAFE_ID = Regex("[a-f0-9]{16}")
    }
}
