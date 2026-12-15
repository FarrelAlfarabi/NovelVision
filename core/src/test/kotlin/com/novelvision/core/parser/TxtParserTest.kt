package com.novelvision.core.parser

import com.novelvision.core.model.SCENE_BREAK
import kotlin.test.Test
import kotlin.test.assertEquals

class TxtParserTest {

    private fun parse(text: String, name: String = "my-book.txt") =
        TxtParser.parse(text.toByteArray(Charsets.UTF_8), name)

    @Test
    fun `blank lines separate paragraphs`() {
        val book = parse("First paragraph here.\n\nSecond one\ncontinues here.\n\n\nThird.")

        assertEquals(
            listOf("First paragraph here.", "Second one continues here.", "Third."),
            book.chapters.single().paragraphs
        )
    }
}

class TxtParserChapterTest {
    private fun parse(text: String) = TxtParser.parse(text.toByteArray(), "x.txt")

    @Test
    fun `chapter headings start new chapters and become titles`() {
        val book = parse(
            "CHAPTER I.\nDown the Rabbit-Hole\n\nAlice was tired.\n\nShe peeped.\n\n" +
                "CHAPTER II.\nThe Pool of Tears\n\nCuriouser and curiouser!"
        )

        assertEquals(
            listOf("CHAPTER I. Down the Rabbit-Hole", "CHAPTER II. The Pool of Tears"),
            book.chapters.map { it.title }
        )
        assertEquals(listOf("Alice was tired.", "She peeped."), book.chapters[0].paragraphs)
        assertEquals(listOf("Curiouser and curiouser!"), book.chapters[1].paragraphs)
    }

    @Test
    fun `a real preface before the first chapter is kept as an untitled chapter`() {
        val preface = List(80) { "word" }.joinToString(" ") + "."
        val book = parse("$preface\n\nChapter 1\n\nStory starts.")
        assertEquals(listOf(null, "Chapter 1"), book.chapters.map { it.title })
    }
}

class TxtParserCleanupTest {
    private fun parse(text: String, charset: java.nio.charset.Charset = Charsets.UTF_8) =
        TxtParser.parse(text.toByteArray(charset), "fallback-name.txt")

    @Test
    fun `ordinary sentences that start with Part or Book are not headings`() {
        val book = parse("Part of me wanted to leave.\n\nBook after book fell.")
        assertEquals(listOf<String?>(null), book.chapters.map { it.title })
        assertEquals(2, book.chapters.single().paragraphs.size)
    }

    @Test
    fun `Project Gutenberg header and licence are removed and give title and author`() {
        val book = parse(
            "The Project Gutenberg eBook of Alice, by Lewis Carroll\n\n" +
                "Title: Alice's Adventures in Wonderland\n\nAuthor: Lewis Carroll\n\n" +
                "*** START OF THE PROJECT GUTENBERG EBOOK ALICE ***\n\n" +
                "Alice was tired.\n\n" +
                "*** END OF THE PROJECT GUTENBERG EBOOK ALICE ***\n\nLicence text here."
        )
        assertEquals("Alice's Adventures in Wonderland", book.title)
        assertEquals("Lewis Carroll", book.author)
        assertEquals(listOf("Alice was tired."), book.chapters.single().paragraphs)
    }

    @Test
    fun `without metadata the file name is the title`() {
        assertEquals("fallback-name", parse("Hello.").title)
    }

    @Test
    fun `files without blank lines split on single newlines`() {
        val book = parse("One line paragraph.\nAnother paragraph.\nA third.")
        assertEquals(3, book.chapters.single().paragraphs.size)
    }

    @Test
    fun `giant paragraphs are split at sentence ends below the size cap`() {
        val sentence = "This is a sentence that goes on for a while. "
        val giant = sentence.repeat(100).trim() // about 4,500 characters
        val paragraphs = parse(giant).chapters.single().paragraphs

        assert(paragraphs.size > 1)
        assert(paragraphs.all { it.length <= TxtParser.MAX_PARAGRAPH_CHARS }) { paragraphs.map { it.length } }
        assert(paragraphs.all { it.endsWith(".") })
        assertEquals(giant, paragraphs.joinToString(" "))
    }

    @Test
    fun `non UTF-8 files are read as Windows-1252`() {
        val book = parse("Café “quoted”.", java.nio.charset.Charset.forName("windows-1252"))
        assertEquals("Café “quoted”.", book.chapters.single().paragraphs.single())
    }

    @Test
    fun `UTF-8 byte order mark is dropped`() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "Hi.".toByteArray()
        assertEquals("Hi.", TxtParser.parse(bytes, "a.txt").chapters.single().paragraphs.single())
    }

    @Test
    fun `scene break markers are kept as a single marker paragraph`() {
        val book = parse("Before.\n\n* * *\n\nAfter.")
        assertEquals(listOf("Before.", SCENE_BREAK, "After."), book.chapters.single().paragraphs)
    }
}

class TxtParserFrontMatterTest {
    @Test
    fun `a tiny untitled bit before the first chapter is front matter and is dropped`() {
        val book = TxtParser.parse("[A Book by Someone 1865]\n\nCHAPTER I.\n\nStory.".toByteArray(), "a.txt")
        assertEquals(listOf<String?>("CHAPTER I."), book.chapters.map { it.title })
    }
}
