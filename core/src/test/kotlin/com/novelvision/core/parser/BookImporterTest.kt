package com.novelvision.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class BookImporterTest {
    @Test
    fun `picks the parser from the file content, not only the name`() {
        val epub = TestEpub.book("c1" to "<p>From epub.</p>")
        assertEquals("From epub.", BookImporter.parse(epub, "renamed.bin").chapters.single().paragraphs.single())
        assertEquals("Plain.", BookImporter.parse("Plain.".toByteArray(), "notes.txt").chapters.single().paragraphs.single())
    }

    @Test
    fun `PDF and other formats are refused with a clear message`() {
        val pdf = "%PDF-1.7 ...".toByteArray()
        val e = assertFailsWith<BookImportException.Unsupported> { BookImporter.parse(pdf, "book.pdf") }
        assert(e.message!!.contains(".pdf"))
    }

    @Test
    fun `a book with no text is refused`() {
        assertFailsWith<BookImportException.Empty> { BookImporter.parse("   \n\n ".toByteArray(), "a.txt") }
    }
}
