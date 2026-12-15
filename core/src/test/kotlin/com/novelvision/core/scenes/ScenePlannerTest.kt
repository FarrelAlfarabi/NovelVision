package com.novelvision.core.scenes

import com.novelvision.core.cards.Card
import com.novelvision.core.cards.CardBuilder
import com.novelvision.core.parser.TxtParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScenePlannerTest {
    private fun card(i: Int, chapter: Int = 0, words: Int = 100, afterBreak: Boolean = false) =
        Card(i, chapter, "x", words, afterBreak)

    @Test
    fun `a new scene starts when the word budget is used up`() {
        val cards = List(25) { card(it) } // 2,500 words, one chapter
        val scenes = ScenePlanner.plan(cards, wordsPerImage = 1000)

        assertEquals(listOf(0..9, 10..19, 20..24), scenes.map { it.firstCard..it.lastCard })
    }

    @Test
    fun `every chapter starts a new scene`() {
        val cards = listOf(card(0, 0), card(1, 0), card(2, 1), card(3, 1))
        val scenes = ScenePlanner.plan(cards, wordsPerImage = 1000)
        assertEquals(listOf(0..1, 2..3), scenes.map { it.firstCard..it.lastCard })
        assertEquals(listOf(0, 1), scenes.map { it.chapterIndex })
    }

    @Test
    fun `an explicit scene break starts a new scene`() {
        val cards = listOf(card(0), card(1), card(2, afterBreak = true), card(3))
        val scenes = ScenePlanner.plan(cards, wordsPerImage = 1000)
        assertEquals(listOf(0..1, 2..3), scenes.map { it.firstCard..it.lastCard })
    }

    @Test
    fun `a tiny leftover at the end of a chapter joins the scene before it`() {
        val cards = List(11) { card(it) } // 1,000 + 100 words
        val scenes = ScenePlanner.plan(cards, wordsPerImage = 1000)
        assertEquals(listOf(0..10), scenes.map { it.firstCard..it.lastCard })
    }

    @Test
    fun `scenes cover every card exactly once and know their size`() {
        val cards = List(40) { card(it, chapter = it / 15, words = 70 + it % 50) }
        val scenes = ScenePlanner.plan(cards, wordsPerImage = 800)

        assertEquals(cards.indices.toList(), scenes.flatMap { (it.firstCard..it.lastCard).toList() })
        assertEquals(cards.sumOf { it.wordCount }, scenes.sumOf { it.wordCount })
        assertEquals(scenes.indices.toList(), scenes.map { it.index })
    }

    @Test
    fun `a real novel gets about one picture per thousand words`() {
        val text = javaClass.getResource("/alice.txt")!!.readBytes()
        val cards = CardBuilder.build(TxtParser.parse(text, "alice.txt"))
        val scenes = ScenePlanner.plan(cards, wordsPerImage = 1000)
        val words = cards.sumOf { it.wordCount }

        // 12 chapters force at least 12 scenes; the budget gives roughly words / 1000.
        assertTrue(scenes.size in 24..40, "got ${scenes.size} scenes for $words words")
    }
}
