package com.novelvision.core.cards

import com.novelvision.core.model.Book
import com.novelvision.core.model.Chapter
import com.novelvision.core.model.SCENE_BREAK
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CardBuilderTest {
    private fun words(n: Int, word: String = "word") = List(n) { word }.joinToString(" ") + "."
    private fun book(vararg chapters: List<String>) = Book("t", null, chapters.map { Chapter(null, it) })

    @Test
    fun `short paragraphs are merged into one card, keeping the paragraph break`() {
        val cards = CardBuilder.build(book(listOf(words(30), words(30), words(30))))

        assertEquals(2, cards.size)
        assertEquals(words(30) + "\n\n" + words(30), cards[0].text)
        assertEquals(60, cards[0].wordCount)
    }

    @Test
    fun `a card never grows past the maximum by merging`() {
        val cards = CardBuilder.build(book(listOf(words(50), words(80))))
        assertEquals(listOf(50, 80), cards.map { it.wordCount })
    }

    @Test
    fun `long paragraphs split at sentence ends into cards within the limit`() {
        val sentence = "The quick brown fox jumps over the lazy dog again." // 10 words
        val paragraph = List(30) { sentence }.joinToString(" ") // 300 words
        val cards = CardBuilder.build(book(listOf(paragraph)))

        assertTrue(cards.all { it.wordCount <= CardBuilder.MAX_WORDS }, cards.map { it.wordCount }.toString())
        assertTrue(cards.all { it.text.endsWith("again.") })
        assertEquals(300, cards.sumOf { it.wordCount })
    }

    @Test
    fun `cards never cross chapters or scene breaks`() {
        val cards = CardBuilder.build(
            book(
                listOf(words(10), SCENE_BREAK, words(10)),
                listOf(words(10))
            )
        )
        assertEquals(3, cards.size)
        assertEquals(listOf(0, 0, 1), cards.map { it.chapterIndex })
        assertEquals(listOf(false, true, false), cards.map { it.afterSceneBreak })
        assertTrue(cards.none { SCENE_BREAK in it.text })
    }

    @Test
    fun `card indexes run from zero in reading order`() {
        val cards = CardBuilder.build(book(listOf(words(100), words(100)), listOf(words(100))))
        assertEquals(listOf(0, 1, 2), cards.map { it.index })
    }
}
