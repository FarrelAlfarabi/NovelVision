package com.novelvision.core.extract

import com.novelvision.core.cards.CardBuilder
import com.novelvision.core.parser.TxtParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CharacterIndexTest {

    private fun names(text: String) = CharacterIndex.build(listOf(text)).characters.map { it.name }

    @Test
    fun `people who speak are characters, places they go are not`() {
        val text = """
            "We must go," said Marcus. Marcus walked to London with Elena.
            "Why?" asked Elena. They reached London by night. Marcus laughed.
            Elena smiled at Marcus in London. "Fine," Elena replied.
        """.trimIndent()

        val found = names(text)
        assertTrue("Marcus" in found && "Elena" in found, found.toString())
        assertFalse("London" in found, found.toString())
    }

    @Test
    fun `words that are only capitalised because they start a sentence are ignored`() {
        val found = names("Then he left. Then she came. Suddenly it rained. Suddenly it stopped. Then again.")
        assertEquals(emptyList(), found)
    }

    @Test
    fun `titles mark people even without dialogue`() {
        val found = names("Mr. Darcy bowed. Everyone watched Mr. Darcy. Later Mr. Darcy left the room.")
        assertEquals(listOf("Mr. Darcy"), found)
    }

    @Test
    fun `characters are ranked by how often they appear`() {
        val found = names(""""Hi," said Ann. "Yo," said Bob. Bob ran. Bob sat. "Ok," said Bob. Ann ran.""")
        assertEquals(listOf("Bob", "Ann"), found)
    }

    @Test
    fun `finds the main cast of a real novel without places`() {
        val text = javaClass.getResource("/alice.txt")!!.readBytes()
        val cards = CardBuilder.build(TxtParser.parse(text, "alice.txt"))
        val found = CharacterIndex.build(cards.map { it.text }).characters.map { it.name }
        val top = found.take(10)

        assertEquals("Alice", top.first())
        for (expected in listOf("Hatter", "Queen", "King", "Gryphon")) assertTrue(top.any { expected in it }, "$expected missing from $top")
        for (place in listOf("Wonderland", "London", "Paris", "English", "Latitude")) assertFalse(found.any { place in it }, "$place in $found")
    }

    @Test
    fun `characters called by an epithet get a looks hint from it`() {
        val index = CharacterIndex.build(listOf(""""No," said the Rabbit. The Rabbit ran. "Late!" cried the Rabbit."""))
        val rabbit = index.characters.single()
        assertEquals("Rabbit", rabbit.name)
        assertEquals("a rabbit", rabbit.looks)
    }

    @Test
    fun `looks are taken from words next to the name`() {
        val index = CharacterIndex.build(
            listOf(""""Go," said Mara. Mara had red hair and green eyes. Tall Mara left. "Now," said Mara.""")
        )
        val looks = index.characters.single().looks!!
        assertTrue("red hair" in looks && "green eyes" in looks && "tall" in looks, looks)
    }
}

