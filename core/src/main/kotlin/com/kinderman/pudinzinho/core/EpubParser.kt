package com.kinderman.pudinzinho.core

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.StringReader
import java.net.URI
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource

data class ParsedEpubBook(
    val title: String,
    val author: String,
    val language: String,
    val chapters: List<BookChapter>,
    val coverBytes: ByteArray? = null,
    val coverExtension: String? = null,
)

/** Reads unencrypted EPUB spine documents with bounded decompression and no external XML entities. */
object EpubParser {
    private const val MAX_ENTRY_BYTES = 24 * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 128 * 1024 * 1024
    private const val MAX_ENTRIES = 4096

    private val skipAssetExtensions = setOf("ttf", "otf", "woff", "woff2", "mp3", "mp4", "m4a", "ogg", "wav")
    private val blockTags = setOf("p", "li", "h1", "h2", "h3", "h4", "h5", "h6", "blockquote", "div", "section", "article")
    private val doctypeRegex = Regex("<!DOCTYPE[^>]*(\\[[\\s\\S]*?\\])?\\s*>", RegexOption.IGNORE_CASE)
    private val namedEntityRegex = Regex("&([a-zA-Z][a-zA-Z0-9]+);")
    private val scriptStyleRegex = Regex("<(script|style)[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE)
    private val blockBreakRegex = Regex("<br\\s*/?>|</(p|div|li|h[1-6]|blockquote|tr)>", RegexOption.IGNORE_CASE)
    private val htmlTagRegex = Regex("<[^>]+>")

    private val htmlEntities = mapOf(
        "nbsp" to "\u00A0", "mdash" to "—", "ndash" to "–", "hellip" to "…",
        "ldquo" to "“", "rdquo" to "”", "lsquo" to "‘", "rsquo" to "’",
        "laquo" to "«", "raquo" to "»", "copy" to "©", "reg" to "®", "trade" to "™",
        "aacute" to "á", "Aacute" to "Á", "agrave" to "à", "Agrave" to "À",
        "acirc" to "â", "Acirc" to "Â", "atilde" to "ã", "Atilde" to "Ã",
        "auml" to "ä", "Auml" to "Ä", "ccedil" to "ç", "Ccedil" to "Ç",
        "eacute" to "é", "Eacute" to "É", "ecirc" to "ê", "Ecirc" to "Ê",
        "iacute" to "í", "Iacute" to "Í", "oacute" to "ó", "Oacute" to "Ó",
        "ocirc" to "ô", "Ocirc" to "Ô", "otilde" to "õ", "Otilde" to "Õ",
        "uacute" to "ú", "Uacute" to "Ú", "uuml" to "ü", "Uuml" to "Ü",
    )

    fun parse(input: InputStream): List<BookChapter> = parseBook(input).chapters

    fun parseBook(input: InputStream): ParsedEpubBook {
        val files = mutableMapOf<String, ByteArray>()
        var total = 0
        ZipInputStream(input).use { zip ->
            var count = 0
            while (true) {
                val entry = zip.nextEntry ?: break
                require(++count <= MAX_ENTRIES) { "Too many EPUB entries" }
                require(
                    !entry.name.startsWith('/') && '\\' !in entry.name &&
                        entry.name.split('/').none { it == ".." },
                ) { "Invalid EPUB path" }
                if (!entry.isDirectory) {
                    val ext = entry.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    if (ext in skipAssetExtensions) {
                        zip.closeEntry()
                        continue
                    }
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val size = zip.read(buffer)
                        if (size < 0) break
                        require(output.size() + size <= MAX_ENTRY_BYTES) { "EPUB entry too large" }
                        output.write(buffer, 0, size)
                    }
                    val bytes = output.toByteArray()
                    total += bytes.size
                    require(total <= MAX_TOTAL_BYTES) { "EPUB too large" }
                    files.putIfAbsent(entry.name, bytes)
                }
                zip.closeEntry()
            }
        }

        fun lookupFile(path: String): ByteArray? =
            files[path] ?: files.entries.firstOrNull { it.key.equals(path, ignoreCase = true) }?.value

        fun xml(path: String): Element {
            val bytes = requireNotNull(lookupFile(path)) { "Missing EPUB document: $path" }
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                isValidating = false
                isExpandEntityReferences = false
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
                runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            }
            val builder = factory.newDocumentBuilder().apply {
                setEntityResolver { _, _ -> InputSource(StringReader("")) }
            }
            return builder.parse(sanitizeXmlBytes(bytes).inputStream()).documentElement
        }

        val rootfile = xml("META-INF/container.xml").elements("rootfile").firstOrNull()
        val packagePath = requireNotNull(rootfile).getAttribute("full-path")
        val packageRoot = xml(packagePath)
        val manifest = packageRoot.elements("item").associateBy { it.getAttribute("id") }
        val metaTitle = packageRoot.elements("title").firstOrNull()?.textContent?.trim().orEmpty()
        val metaAuthor = packageRoot.elements("creator").firstOrNull()?.textContent?.trim().orEmpty()
        val rawLang = packageRoot.elements("language").firstOrNull()?.textContent?.trim()?.lowercase(Locale.ROOT).orEmpty()

        val coverId = packageRoot.elements("meta")
            .firstOrNull { it.getAttribute("name").equals("cover", ignoreCase = true) }
            ?.getAttribute("content")
            ?.takeIf { it.isNotBlank() }
        val coverItem = (coverId?.let { manifest[it] }
            ?: packageRoot.elements("item").firstOrNull {
                "cover-image" in it.getAttribute("properties").split(' ')
            })?.takeIf { it.getAttribute("media-type").startsWith("image/") }
        val coverBytes = coverItem?.let { item ->
            resolveZipPath(packagePath, item.getAttribute("href"))?.let { lookupFile(it) }
        }
        val coverExtension = coverItem?.getAttribute("media-type")?.let { mime ->
            when {
                mime.endsWith("png") -> "png"
                mime.endsWith("webp") -> "webp"
                else -> "jpg"
            }
        }

        val chapters = mutableListOf<BookChapter>()
        var sentenceIndex = 0
        packageRoot.elements("itemref").filter { it.getAttribute("linear") != "no" }.forEach { ref ->
            val item = manifest[ref.getAttribute("idref")] ?: return@forEach
            val mediaType = item.getAttribute("media-type").lowercase(Locale.ROOT)
            val href = item.getAttribute("href")
            val isHtml = mediaType in setOf("application/xhtml+xml", "text/html", "application/xml", "text/xml") ||
                href.lowercase(Locale.ROOT).let { it.endsWith(".xhtml") || it.endsWith(".html") || it.endsWith(".htm") }
            if (!isHtml || mediaType == "image/svg+xml") return@forEach

            val resolvedPath = resolveZipPath(packagePath, href) ?: return@forEach
            val rawChapterBytes = lookupFile(resolvedPath) ?: return@forEach

            var title = ""
            val blocks = mutableListOf<String>()
            val domOk = runCatching {
                val document = xml(resolvedPath)
                val body = document.elements("body").firstOrNull() ?: document
                title = (document.elements("h1").firstOrNull()
                    ?: document.elements("h2").firstOrNull()
                    ?: document.elements("title").firstOrNull())?.textContent?.trim().orEmpty()
                extractBlocks(body, blocks)
            }.isSuccess

            if (!domOk || blocks.isEmpty()) {
                val fallbackText = stripHtmlToText(rawChapterBytes.toString(Charsets.UTF_8))
                if (fallbackText.isNotBlank()) {
                    blocks.clear()
                    fallbackText.split(Regex("\\n\\s*\\n")).map { it.trim() }.filterTo(blocks) { it.isNotEmpty() }
                }
            }

            val paragraphs = BookSegmenter.segment(blocks.joinToString("\n\n"))
                .flatMap { it.paragraphs }.mapIndexed { index, paragraph ->
                    BookParagraph(index, paragraph.sentences.map { BookSentence(sentenceIndex++, it.text) })
                }
            val content = if (title.isNotBlank() && paragraphs.firstOrNull()?.sentences?.singleOrNull()?.text == title) {
                paragraphs.drop(1)
            } else {
                paragraphs
            }
            if (content.isNotEmpty()) {
                chapters += BookChapter(
                    chapters.size,
                    title,
                    content.mapIndexed { index, paragraph -> paragraph.copy(index = index) },
                )
            }
        }

        var globalIndex = 0
        val normalizedChapters = chapters.map { chapter ->
            chapter.copy(paragraphs = chapter.paragraphs.map { paragraph ->
                paragraph.copy(sentences = paragraph.sentences.map { it.copy(globalIndex = globalIndex++) })
            })
        }
        val language = when {
            rawLang.startsWith("pt") -> "pt-br"
            rawLang.startsWith("en") -> "en-us"
            else -> BookSegmenter.detectLanguage(
                normalizedChapters.asSequence().flatMap { it.paragraphs.asSequence() }
                    .flatMap { it.sentences.asSequence() }.take(30).joinToString(" ") { it.text },
            )
        }
        return ParsedEpubBook(
            title = metaTitle,
            author = metaAuthor,
            language = language,
            chapters = normalizedChapters,
            coverBytes = coverBytes,
            coverExtension = if (coverBytes != null) coverExtension else null,
        )
    }

    private fun extractBlocks(node: Node, blocks: MutableList<String>) {
        if (node is Element && node.localName in setOf("script", "style", "svg", "head")) return
        if (node is Element && node.localName in blockTags) {
            val hasNestedBlock = hasChildBlock(node)
            if (!hasNestedBlock) {
                val text = collectInlineText(node).trim()
                if (text.isNotEmpty()) blocks += text
                return
            }
        }
        val children = node.childNodes
        for (index in 0 until children.length) {
            extractBlocks(children.item(index), blocks)
        }
    }

    private fun hasChildBlock(element: Element): Boolean {
        val children = element.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child is Element && (child.localName in blockTags || hasChildBlock(child))) {
                return true
            }
        }
        return false
    }

    private fun collectInlineText(node: Node): String {
        if (node is Element && node.localName in setOf("script", "style")) return ""
        if (node is Element && node.localName == "br") return "\n"
        if (node.nodeType == Node.TEXT_NODE || node.nodeType == Node.CDATA_SECTION_NODE) {
            return node.textContent.orEmpty()
        }
        val sb = StringBuilder()
        val children = node.childNodes
        for (i in 0 until children.length) {
            sb.append(collectInlineText(children.item(i)))
        }
        return sb.toString()
    }

    private fun sanitizeXmlBytes(bytes: ByteArray): ByteArray {
        var text = bytes.toString(Charsets.UTF_8)
        if (text.startsWith("\uFEFF")) text = text.substring(1)
        text = doctypeRegex.replace(text, "")
        text = namedEntityRegex.replace(text) { match ->
            val name = match.groupValues[1]
            when (name) {
                "amp", "lt", "gt", "quot", "apos" -> match.value
                else -> htmlEntities[name] ?: " "
            }
        }
        return text.toByteArray(Charsets.UTF_8)
    }

    private fun stripHtmlToText(raw: String): String {
        val withoutScripts = scriptStyleRegex.replace(raw, "")
        val withBreaks = blockBreakRegex.replace(withoutScripts, "\n\n")
        val plain = htmlTagRegex.replace(withBreaks, "")
        return namedEntityRegex.replace(plain) { match ->
            when (val name = match.groupValues[1]) {
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                else -> htmlEntities[name] ?: " "
            }
        }.trim()
    }

    private fun resolveZipPath(baseFile: String, rawHref: String): String? {
        val cleanHref = rawHref.substringBefore('#').substringBefore('?').trim()
        if (cleanHref.isEmpty()) return null
        val decoded = percentDecodeUtf8(cleanHref)
        val baseDir = baseFile.substringBeforeLast('/', "")
        val combined = if (baseDir.isEmpty()) decoded else "$baseDir/$decoded"
        val segments = mutableListOf<String>()
        for (part in combined.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> if (segments.isEmpty()) return null else segments.removeAt(segments.lastIndex)
                else -> segments.add(part)
            }
        }
        return segments.joinToString("/")
    }

    private fun percentDecodeUtf8(input: String): String {
        if ('%' !in input) return input
        val out = ByteArrayOutputStream(input.length)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '%' && i + 2 < input.length) {
                val hex = input.substring(i + 1, i + 3).toIntOrNull(16)
                if (hex != null) {
                    out.write(hex)
                    i += 3
                    continue
                }
            }
            out.write(ch.toString().toByteArray(Charsets.UTF_8))
            i++
        }
        return out.toByteArray().toString(Charsets.UTF_8)
    }

    private fun Element.elements(name: String): List<Element> {
        val nodes = getElementsByTagNameNS("*", name)
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }
}
