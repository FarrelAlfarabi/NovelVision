package com.novelvision.core.pace

import com.novelvision.core.cards.Card
import kotlin.math.ceil

/** Autoplay timing and "minutes left" for the Story Cards reader. */
class ReadingPace(wordsPerMinute: Int) {
    val wordsPerMinute: Int = wordsPerMinute.coerceIn(MIN_WPM, MAX_WPM)

    fun millisFor(card: Card): Long =
        maxOf(MIN_CARD_MILLIS, card.wordCount * 60_000L / wordsPerMinute + PICTURE_LOOK_MILLIS)

    fun minutesLeftInChapter(cards: List<Card>, current: Int): Int {
        val chapter = cards.getOrNull(current)?.chapterIndex ?: return 0
        val words = cards.drop(current).takeWhile { it.chapterIndex == chapter }.sumOf { it.wordCount }
        return ceil(words.toDouble() / wordsPerMinute).toInt()
    }

    companion object {
        const val DEFAULT_WPM = 200
        const val MIN_WPM = 80
        const val MAX_WPM = 600
        const val MIN_CARD_MILLIS = 4_000L
        const val PICTURE_LOOK_MILLIS = 1_500L
    }
}
