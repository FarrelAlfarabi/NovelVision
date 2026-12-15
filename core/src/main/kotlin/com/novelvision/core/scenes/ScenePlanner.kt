package com.novelvision.core.scenes

import com.novelvision.core.cards.Card

/** A run of cards that share one picture. */
data class ScenePlan(
    val index: Int,
    val chapterIndex: Int,
    val firstCard: Int,
    val lastCard: Int,
    val wordCount: Int
) {
    operator fun contains(cardIndex: Int) = cardIndex in firstCard..lastCard
}

/**
 * Decides where pictures change. This is the main cost lever: one picture per [wordsPerImage]
 * words (default 1,000, about 90 pictures for a 90,000-word novel), plus a new picture at every
 * chapter and every explicit scene break, so a picture never shows a place the text has left.
 */
object ScenePlanner {
    const val DEFAULT_WORDS_PER_IMAGE = 1_000

    /** A leftover below this share of the budget joins the scene before it. */
    private const val MIN_TAIL_SHARE = 0.3

    fun plan(cards: List<Card>, wordsPerImage: Int = DEFAULT_WORDS_PER_IMAGE): List<ScenePlan> {
        require(wordsPerImage > 0)
        val raw = mutableListOf<MutableScene>()
        for (card in cards) {
            val current = raw.lastOrNull()
            val startNew = current == null ||
                card.chapterIndex != current.chapterIndex ||
                card.afterSceneBreak ||
                current.words >= wordsPerImage
            if (startNew) {
                val tailMerge = current != null && !card.afterSceneBreak && card.chapterIndex == current.chapterIndex
                raw += MutableScene(card.chapterIndex, card.index, card.index, card.wordCount, mergeable = tailMerge)
            } else {
                current!!.last = card.index
                current.words += card.wordCount
            }
        }
        // Fold tiny leftovers at the end of a chapter (or before a break) into the previous scene.
        val merged = mutableListOf<MutableScene>()
        for ((i, scene) in raw.withIndex()) {
            val next = raw.getOrNull(i + 1)
            val endsRun = next == null || !next.mergeable
            val prev = merged.lastOrNull()
            if (endsRun && scene.mergeable && prev != null && scene.words < wordsPerImage * MIN_TAIL_SHARE) {
                prev.last = scene.last
                prev.words += scene.words
            } else {
                merged += scene
            }
        }
        return merged.mapIndexed { i, s -> ScenePlan(i, s.chapterIndex, s.first, s.last, s.words) }
    }

    private class MutableScene(
        val chapterIndex: Int,
        val first: Int,
        var last: Int,
        var words: Int,
        val mergeable: Boolean
    )
}
