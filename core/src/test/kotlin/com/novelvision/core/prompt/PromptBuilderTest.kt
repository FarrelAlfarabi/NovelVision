package com.novelvision.core.prompt

import com.novelvision.core.extract.BookCharacter
import com.novelvision.core.extract.SceneDescriptor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VerbatimGuardTest {
    private val source = "The old captain climbed the creaking stairs toward the lantern room, muttering."

    @Test
    fun `six words in a row from the book are caught, ignoring case and punctuation`() {
        assertTrue(VerbatimGuard.sharesRun("captain CLIMBED the creaking stairs, toward a door", source))
    }

    @Test
    fun `five words in a row are allowed`() {
        assertFalse(VerbatimGuard.sharesRun("captain climbed the creaking stairs at dusk", source))
    }
}

class PromptBuilderTest {
    private val marcus = BookCharacter("Marcus", 10, "tall, grey beard, red cloak")
    private val unknown = BookCharacter("Elena", 5, null)

    private fun descriptor(
        characters: List<BookCharacter> = listOf(marcus),
        setting: String? = "lighthouse"
    ) = SceneDescriptor(
        setting = setting, timeOfDay = "night", weather = "storm", mood = "tense",
        characters = characters, objects = listOf("lantern")
    )

    @Test
    fun `prompt holds style, place, time, weather, looks, objects and mood`() {
        val p = PromptBuilder.build(descriptor(), ImageStyle.STORYBOOK, sourceText = "")!!.prompt
        for (part in listOf(ImageStyle.STORYBOOK.promptText, "lighthouse", "night", "storm", "tall, grey beard, red cloak", "lantern", "tense"))
            assertTrue(part in p, "missing '$part' in: $p")
    }

    @Test
    fun `character names never go into the prompt`() {
        val p = PromptBuilder.build(descriptor(listOf(marcus, unknown)), ImageStyle.CINEMATIC, "")!!.prompt
        assertFalse("Marcus" in p || "Elena" in p, p)
        assertTrue("a person" in p, p)
    }

    @Test
    fun `pictures are asked to contain no text`() {
        val p = PromptBuilder.build(descriptor(), ImageStyle.INK, "")!!.prompt
        assertTrue(p.endsWith("No text, no letters, no captions, no watermark."), p)
    }

    @Test
    fun `prompts stay short`() {
        val many = List(10) { BookCharacter("C$it", 1, "a very long description of clothing and face number $it") }
        val p = PromptBuilder.build(descriptor(many), ImageStyle.ANIME, "")!!.prompt
        assertTrue(p.length <= PromptBuilder.MAX_PROMPT_CHARS, "${p.length}")
    }

    @Test
    fun `a field that copies the book is dropped before anything is sent`() {
        val source = "He wore a long coat stitched with silver thread from the old country."
        val copying = BookCharacter("Marcus", 3, "a long coat stitched with silver thread from the old")
        val result = PromptBuilder.build(descriptor(listOf(copying)), ImageStyle.STORYBOOK, source)!!

        assertFalse(VerbatimGuard.sharesRun(result.prompt, source))
        assertEquals(listOf("looks of character 1"), result.droppedFields)
    }

    @Test
    fun `nothing to draw gives no prompt`() {
        val empty = SceneDescriptor(null, null, null, null, emptyList(), emptyList())
        assertNull(PromptBuilder.build(empty, ImageStyle.STORYBOOK, ""))
    }

    @Test
    fun `the same scene always gives the same prompt hash, and a new style a new one`() {
        val a = PromptBuilder.build(descriptor(), ImageStyle.STORYBOOK, "")!!
        val b = PromptBuilder.build(descriptor(), ImageStyle.STORYBOOK, "")!!
        val c = PromptBuilder.build(descriptor(), ImageStyle.ANIME, "")!!
        assertEquals(a.hash, b.hash)
        assertTrue(a.hash != c.hash)
        assertEquals(64, a.hash.length)
    }
}
