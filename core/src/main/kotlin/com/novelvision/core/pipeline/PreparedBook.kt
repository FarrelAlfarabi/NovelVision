package com.novelvision.core.pipeline

import com.novelvision.core.cards.Card
import com.novelvision.core.cards.CardBuilder
import com.novelvision.core.extract.CharacterIndex
import com.novelvision.core.extract.RuleBasedSceneExtractor
import com.novelvision.core.extract.SceneDescriptor
import com.novelvision.core.extract.SceneExtractor
import com.novelvision.core.model.Book
import com.novelvision.core.prompt.BuiltPrompt
import com.novelvision.core.prompt.ImageStyle
import com.novelvision.core.prompt.PromptBuilder
import com.novelvision.core.scenes.ScenePlan
import com.novelvision.core.scenes.ScenePlanner
import java.util.concurrent.ConcurrentHashMap

/**
 * Everything the reader and the picture worker need, derived from one parsed book.
 * Deterministic: re-preparing the same file gives the same cards and scenes, so stored
 * reading positions and cached pictures stay valid.
 */
class PreparedBook private constructor(
    val title: String,
    val author: String?,
    val cards: List<Card>,
    val scenes: List<ScenePlan>,
    val cast: CharacterIndex,
    val chapterTitles: List<String>,
    private val extractor: SceneExtractor
) {
    private val descriptors = ConcurrentHashMap<Int, SceneDescriptor>()
    private val sceneByCard: IntArray = IntArray(cards.size).also { arr ->
        scenes.forEach { s -> for (c in s.firstCard..s.lastCard) arr[c] = s.index }
    }

    fun sceneOfCard(cardIndex: Int): ScenePlan? = scenes.getOrNull(sceneByCard.getOrElse(cardIndex) { -1 })

    fun sceneText(sceneIndex: Int): String {
        val s = scenes[sceneIndex]
        return (s.firstCard..s.lastCard).joinToString("\n\n") { cards[it].text }
    }

    fun descriptor(sceneIndex: Int): SceneDescriptor =
        descriptors.getOrPut(sceneIndex) { extractor.extract(sceneText(sceneIndex), cast) }

    fun promptFor(sceneIndex: Int, style: ImageStyle): BuiltPrompt? =
        PromptBuilder.build(descriptor(sceneIndex), style, sceneText(sceneIndex))

    /** Applies the reader's corrections to character looks. Prompts change, so new pictures follow. */
    fun withLooks(overrides: Map<String, String>): PreparedBook =
        if (overrides.isEmpty()) this
        else PreparedBook(title, author, cards, scenes, cast.withLooks(overrides), chapterTitles, extractor)

    companion object {
        fun from(
            book: Book,
            wordsPerImage: Int = ScenePlanner.DEFAULT_WORDS_PER_IMAGE,
            extractor: SceneExtractor = RuleBasedSceneExtractor
        ): PreparedBook {
            val cards = CardBuilder.build(book)
            return PreparedBook(
                title = book.title,
                author = book.author,
                cards = cards,
                scenes = ScenePlanner.plan(cards, wordsPerImage),
                cast = CharacterIndex.build(cards.map { it.text }),
                chapterTitles = book.chapters.mapIndexed { i, c -> c.title ?: "Chapter ${i + 1}" },
                extractor = extractor
            )
        }
    }
}
