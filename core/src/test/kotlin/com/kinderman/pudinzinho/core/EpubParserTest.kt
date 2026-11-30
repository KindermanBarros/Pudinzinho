package com.kinderman.pudinzinho.core

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Test

class EpubParserTest {
    @Test fun followsSpineRatherThanArchiveOrder() {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            val entries = mapOf(
                "META-INF/container.xml" to "<container><rootfiles><rootfile full-path='OPS/book.opf'/></rootfiles></container>",
                "OPS/book.opf" to "<package><manifest><item id='a' href='a.xhtml' media-type='application/xhtml+xml'/><item id='b' href='b.xhtml' media-type='application/xhtml+xml'/></manifest><spine><itemref idref='b'/><itemref idref='a'/></spine></package>",
                "OPS/a.xhtml" to "<html><body><h1>One</h1><p>First.</p></body></html>",
                "OPS/b.xhtml" to "<html><body><h1>Two</h1><p>Second.</p></body></html>",
            )
            entries.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry()
            }
        }
        val chapters = EpubParser.parse(bytes.toByteArray().inputStream())
        assertEquals(listOf("Two", "One"), chapters.map { it.title })
        assertEquals(listOf(0, 1), chapters.flatMap { it.paragraphs }
            .flatMap { it.sentences }.map { it.globalIndex })
    }

    @Test fun extractsPackageMetadataCoverAndLanguage() {
        val coverBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            val entries = mapOf(
                "META-INF/container.xml" to "<container><rootfiles><rootfile full-path='OPS/book.opf'/></rootfiles></container>",
                "OPS/book.opf" to """
                    <package xmlns:dc="http://purl.org/dc/elements/1.1/">
                      <metadata>
                        <dc:title>Cartas de Amor</dc:title>
                        <dc:creator>Marina</dc:creator>
                        <dc:language>pt-BR</dc:language>
                        <meta name="cover" content="cover-img"/>
                      </metadata>
                      <manifest>
                        <item id="cover-img" href="images/cover.png" media-type="image/png"/>
                        <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine><itemref idref="ch1"/></spine>
                    </package>
                """.trimIndent(),
                "OPS/ch1.xhtml" to "<html><body><h1>Capítulo 1</h1><p>Olá meu amor.</p></body></html>",
            )
            entries.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("OPS/images/cover.png"))
            zip.write(coverBytes)
            zip.closeEntry()
        }
        val parsed = EpubParser.parseBook(bytes.toByteArray().inputStream())
        assertEquals("Cartas de Amor", parsed.title)
        assertEquals("Marina", parsed.author)
        assertEquals("pt-br", parsed.language)
        assertEquals("png", parsed.coverExtension)
        org.junit.Assert.assertArrayEquals(coverBytes, parsed.coverBytes)
        assertEquals(listOf("Capítulo 1"), parsed.chapters.map { it.title })
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonEpubArchive() { EpubParser.parse(byteArrayOf(1, 2, 3).inputStream()) }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTraversalEntries() {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry("../outside.txt"))
            zip.write("unsafe".toByteArray())
            zip.closeEntry()
        }
        EpubParser.parse(bytes.toByteArray().inputStream())
    }

    @Test fun parsesRealWorldEpubWithDoctypeHtmlEntitiesEncodedHrefsAndDivs() {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            val entries = mapOf(
                "META-INF/container.xml" to "<container><rootfiles><rootfile full-path='OEBPS/content.opf'/></rootfiles></container>",
                "OEBPS/content.opf" to """
                    <package xmlns:dc="http://purl.org/dc/elements/1.1/">
                      <metadata><dc:title>Real Book</dc:title><dc:language>pt-BR</dc:language></metadata>
                      <manifest>
                        <item id="cover" href="cover.svg" media-type="image/svg+xml"/>
                        <item id="ch1" href="Cap%C3%ADtulo%201.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine><itemref idref="cover"/><itemref idref="ch1"/></spine>
                    </package>
                """.trimIndent(),
                "OEBPS/cover.svg" to "<svg xmlns='http://www.w3.org/2000/svg'/>",
                "OEBPS/Capítulo 1.xhtml" to """
                    <!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.1//EN" "http://www.w3.org/TR/xhtml11/DTD/xhtml11.dtd">
                    <html xmlns="http://www.w3.org/1999/xhtml">
                      <body>
                        <h1>Cap&iacute;tulo&nbsp;1</h1>
                        <div>Ol&aacute;&mdash;tudo bem?</div>
                      </body>
                    </html>
                """.trimIndent(),
            )
            entries.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry()
            }
        }
        val parsed = EpubParser.parseBook(bytes.toByteArray().inputStream())
        assertEquals("Real Book", parsed.title)
        assertEquals(1, parsed.chapters.size)
        assertEquals("Olá—tudo bem?", parsed.chapters.single().paragraphs.single().sentences.single().text)
    }
}
