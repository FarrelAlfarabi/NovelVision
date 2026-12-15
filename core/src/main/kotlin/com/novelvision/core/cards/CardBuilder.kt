package com.novelvision.core.cards

import com.novelvision.core.model.Book
import com.novelvision.core.model.SCENE_BREAK

/** One swipe card in the Story Cards reader: a short chunk of text read in one go. */
data class Card(
    val index: Int,
    val chapterIndex: Int,
    val text: String,
    val wordCount: Int,
    /** True when the card follows an explicit "* * *" break. Scene planning starts a new scene here. */
    val afterSceneBreak: Boolean
)

/**
 * Turns paragraphs into cards of about [MIN_WORDS] to [MAX_WORDS] words.
 * Pure and deterministic: the same book always gives the same cards, so card indexes are a
 * stable reading position and a stable cache key.
 */
object CardBuilder {
    const val MIN_WORDS = 60
    const val MAX_WORDS = 120

    private val sentenceEnd = Regex("(?<=[.!?…][\"'”’)\\]]?)\\s+")

    fun build(book: Book): List<Card> {
        val cards = mutableListOf<Card>()
        book.chapters.forEachIndexed { chapterIndex, chapter ->
            val pending = mutableListOf<String>()
            var pendingWords = 0
            var nextAfterBreak = false

            fun flush() {
                if (pending.isEmpty()) return
                cards += Card(cards.size, chapterIndex, pending.joinToString("\n\n"), pendingWords, nextAfterBreak)
                pending.clear()
                pendingWords = 0
                nextAfterBreak = false
            }

            for (paragraph in chapter.paragraphs) {
                if (paragraph == SCENE_BREAK) {
                    flush()
                    nextAfterBreak = cards.isNotEmpty() && cards.last().chapterIndex == chapterIndex
                    continue
                }
                for (piece in splitToMax(paragraph)) {
                    val n = wordCount(piece)
                    if (pending.isNotEmpty() && (pendingWords >= MIN_WORDS || pendingWords + n > MAX_WORDS)) flush()
                    pending += piece
                    pendingWords += n
                }
            }
            flush()
        }
        return cards
    }

    fun wordCount(text: String): Int = text.split(' ', '\n', '\t').count { it.isNotBlank() }

    /** Splits a paragraph longer than MAX_WORDS into sentence groups that each fit. */
    private fun splitToMax(paragraph: String): List<String> {
        if (wordCount(paragraph) <= MAX_WORDS) return listOf(paragraph)
        val sentences = paragraph.split(sentenceEnd).flatMap { s ->
            if (wordCount(s) <= MAX_WORDS) listOf(s)
            else s.split(' ').chunked(MAX_WORDS).map { it.joinToString(" ") }
        }
        // Greedy fill, then balance: avoid a tiny last card by aiming for equal-size pieces.
        val total = wordCount(paragraph)
        val pieces = (total + MAX_WORDS - 1) / MAX_WORDS
        val target = (total + pieces - 1) / pieces
        val out = mutableListOf<String>()
        val current = mutableListOf<String>()
        var words = 0
        for (s in sentences) {
            val n = wordCount(s)
            if (current.isNotEmpty() && (words + n > MAX_WORDS || words >= target)) {
                out += current.joinToString(" "); current.clear(); words = 0
            }
            current += s; words += n
        }
        if (current.isNotEmpty()) out += current.joinToString(" ")
        return out
    }
}
