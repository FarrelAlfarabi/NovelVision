package com.novelvision.core.parser

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Builds small EPUB files in memory so each test shows exactly what the file holds. */
internal object TestEpub {
    fun zip(entries: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, body) in entries) {
                z.putNextEntry(ZipEntry(name))
                z.write(body.toByteArray())
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    val container = """<?xml version="1.0"?>
        <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
          <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
        </container>"""

    fun opf(spine: List<String>, title: String = "The Book", author: String = "A. Writer") = """<?xml version="1.0"?>
        <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
          <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
            <dc:title>$title</dc:title><dc:creator>$author</dc:creator>
          </metadata>
          <manifest>
            ${spine.joinToString("\n") { """<item id="$it" href="text/$it.xhtml" media-type="application/xhtml+xml"/>""" }}
          </manifest>
          <spine>${spine.joinToString("") { """<itemref idref="$it"/>""" }}</spine>
        </package>"""

    fun xhtml(body: String) =
        """<?xml version="1.0"?><html xmlns="http://www.w3.org/1999/xhtml"><head><title>x</title></head><body>$body</body></html>"""

    fun book(vararg chapters: Pair<String, String>, extra: Map<String, String> = emptyMap()): ByteArray =
        zip(
            mapOf(
                "mimetype" to "application/epub+zip",
                "META-INF/container.xml" to container,
                "OEBPS/content.opf" to opf(chapters.map { it.first })
            ) + chapters.associate { (id, body) -> "OEBPS/text/$id.xhtml" to xhtml(body) } + extra
        )
}

class EpubParserTest {

    @Test
    fun `reads title, author and chapters in spine order`() {
        val book = EpubParser.parse(
            TestEpub.book(
                "c1" to "<h1>Chapter One</h1><p>It was dark.</p><p>Very dark.</p>",
                "c2" to "<h2>Chapter Two</h2><p>Morning came.</p>"
            )
        )

        assertEquals("The Book", book.title)
        assertEquals("A. Writer", book.author)
        assertEquals(listOf("Chapter One", "Chapter Two"), book.chapters.map { it.title })
        assertEquals(listOf("It was dark.", "Very dark."), book.chapters[0].paragraphs)
        assertEquals(listOf("Morning came."), book.chapters[1].paragraphs)
    }

    @Test
    fun `HTML entities and inline tags become plain text`() {
        val book = EpubParser.parse(
            TestEpub.book("c1" to "<p>Tom&nbsp;said, &ldquo;<em>Hello</em>&rdquo; &amp; left.</p>")
        )
        assertEquals("Tom said, “Hello” & left.", book.chapters.single().paragraphs.single())
    }

    @Test
    fun `div based books without p tags still give paragraphs`() {
        val book = EpubParser.parse(TestEpub.book("c1" to "<div>First line.</div><div>Second line.</div>"))
        assertEquals(listOf("First line.", "Second line."), book.chapters.single().paragraphs)
    }

    @Test
    fun `spine documents without text are skipped`() {
        val book = EpubParser.parse(
            TestEpub.book("cover" to "<img src='c.jpg'/>", "c1" to "<p>Text.</p>")
        )
        assertEquals(1, book.chapters.size)
    }

    @Test
    fun `DRM protected books are refused with a clear error`() {
        val encryption = """<encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container"
              xmlns:enc="http://www.w3.org/2001/04/xmlenc#">
              <enc:EncryptedData><enc:EncryptionMethod Algorithm="http://www.w3.org/2001/04/xmlenc#aes128-cbc"/>
              <enc:CipherData><enc:CipherReference URI="OEBPS/text/c1.xhtml"/></enc:CipherData></enc:EncryptedData>
            </encryption>"""
        assertFailsWith<BookImportException.DrmProtected> {
            EpubParser.parse(TestEpub.book("c1" to "<p>x</p>", extra = mapOf("META-INF/encryption.xml" to encryption)))
        }
    }

    @Test
    fun `font obfuscation alone is not DRM`() {
        val encryption = """<encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container"
              xmlns:enc="http://www.w3.org/2001/04/xmlenc#">
              <enc:EncryptedData><enc:EncryptionMethod Algorithm="http://www.idpf.org/2008/embedding"/>
              <enc:CipherData><enc:CipherReference URI="OEBPS/fonts/a.otf"/></enc:CipherData></enc:EncryptedData>
            </encryption>"""
        val book = EpubParser.parse(TestEpub.book("c1" to "<p>Fine.</p>", extra = mapOf("META-INF/encryption.xml" to encryption)))
        assertEquals("Fine.", book.chapters.single().paragraphs.single())
    }

    @Test
    fun `a file that is not a zip is refused as not an EPUB`() {
        assertFailsWith<BookImportException.NotABook> { EpubParser.parse("hello".toByteArray()) }
    }

    @Test
    fun `an EPUB that would unpack to a huge size is refused`() {
        val huge = "a".repeat(2_000_000)
        assertFailsWith<BookImportException.TooLarge> {
            EpubParser.parse(TestEpub.book("c1" to "<p>$huge</p>"), maxUnpackedBytes = 1_000_000)
        }
    }
}
