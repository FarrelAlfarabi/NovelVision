package com.novelvision.core.pipeline

import com.novelvision.core.parser.TxtParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PreparedBookTest {
    private val alice = PreparedBook.from(TxtParser.parse(javaClass.getResource("/alice.txt")!!.readBytes(), "alice.txt"))

    @Test
    fun `every card knows its scene`() {
        assertEquals(alice.cards.size, alice.cards.count { alice.sceneOfCard(it.index) != null })
        assertEquals(0, alice.sceneOfCard(0)!!.index)
        assertEquals(alice.scenes.last().index, alice.sceneOfCard(alice.cards.last().index)!!.index)
    }

    @Test
    fun `most scenes of a real novel give a drawable prompt`() {
        val drawable = alice.scenes.count { alice.promptFor(it.index, com.novelvision.core.prompt.ImageStyle.STORYBOOK) != null }
        assertTrue(drawable >= alice.scenes.size * 0.8, "$drawable of ${alice.scenes.size}")
    }

    @Test
    fun `chapter titles are available for the reader`() {
        assertEquals("CHAPTER I. Down the Rabbit-Hole", alice.chapterTitles.first())
        assertEquals(12, alice.chapterTitles.size)
    }
}
