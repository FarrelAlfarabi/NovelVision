package com.novelvision.core.pace

import com.novelvision.core.cards.Card
import kotlin.test.Test
import kotlin.test.assertEquals

class ReadingPaceTest {
    private fun card(i: Int, chapter: Int, words: Int) = Card(i, chapter, "x", words, false)

    @Test
    fun `autoplay gives each card its reading time plus a moment for the picture`() {
        val pace = ReadingPace(wordsPerMinute = 200)
        assertEquals(31_500, pace.millisFor(card(0, 0, 100))) // 30 s reading + 1.5 s look
    }

    @Test
    fun `very short cards still stay up long enough to see`() {
        assertEquals(ReadingPace.MIN_CARD_MILLIS, ReadingPace(300).millisFor(card(0, 0, 3)))
    }

    @Test
    fun `minutes left counts the rest of the chapter including this card, rounded up`() {
        val cards = listOf(card(0, 0, 100), card(1, 0, 150), card(2, 0, 160), card(3, 1, 999))
        val pace = ReadingPace(wordsPerMinute = 200)
        assertEquals(3, pace.minutesLeftInChapter(cards, current = 0)) // 410 words
        assertEquals(1, pace.minutesLeftInChapter(cards, current = 2)) // 160 words
    }

    @Test
    fun `speed is kept in a sane range`() {
        assertEquals(ReadingPace.MIN_WPM, ReadingPace(10).wordsPerMinute)
        assertEquals(ReadingPace.MAX_WPM, ReadingPace(5000).wordsPerMinute)
    }
}
