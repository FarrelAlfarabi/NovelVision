package com.novelvision.core.extract

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SceneExtractorTest {
    private val cast = CharacterIndex.build(
        listOf(""""Go," said Mara. "No," said Tom. "Why," said Mara. Tom sat. "Yes," said Tom. "Hm," said Lena. "Ok," said Lena.""")
    )

    private fun extract(text: String) = RuleBasedSceneExtractor.extract(text, cast)

    @Test
    fun `setting comes from the most mentioned place words`() {
        val d = extract("Mara walked along the river. The river bank was muddy. She sat by the river under a tree.")
        assertEquals("riverbank", d.setting)
    }

    @Test
    fun `candles and moonlight mean night`() {
        assertEquals("night", extract("The candle flickered. Moonlight fell on the floor.").timeOfDay)
        assertEquals("dawn", extract("At dawn the sky turned pink with the sunrise.").timeOfDay)
    }

    @Test
    fun `weather words are picked up`() {
        assertEquals("rain", extract("Rain hammered the roof. The rain did not stop.").weather)
    }

    @Test
    fun `mood follows the feeling words`() {
        assertEquals("tense, fearful", extract("She trembled with fear. A scream. Terror filled the dark hall. She was afraid.").mood)
        assertEquals("cheerful, playful", extract("They laughed and laughed. What a merry, happy game! Everyone giggled.").mood)
    }

    @Test
    fun `the three most mentioned characters in the scene are kept`() {
        val d = extract("Tom saw Mara. Mara saw Tom. Tom waved. Lena watched. Tom left.")
        assertEquals(listOf("Tom", "Mara", "Lena"), d.characters.map { it.name })
    }

    @Test
    fun `visible objects are listed`() {
        val d = extract("On the table lay a golden key and a little bottle. The key was tiny.")
        assertTrue("key" in d.objects && "bottle" in d.objects && "table" in d.objects, d.objects.toString())
    }

    @Test
    fun `nothing recognisable gives empty fields, not guesses`() {
        val d = extract("It was so. Indeed it was.")
        assertNull(d.setting); assertNull(d.timeOfDay); assertNull(d.weather); assertNull(d.mood)
        assertTrue(d.characters.isEmpty() && d.objects.isEmpty())
    }
}
