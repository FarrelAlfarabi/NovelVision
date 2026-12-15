package com.novelvision.core.extract

import java.util.Locale

/**
 * What a picture should show. Built ON THE PHONE from the scene text. Only this (turned into a
 * prompt) ever leaves the device, never the book text itself.
 */
data class SceneDescriptor(
    val setting: String?,
    val timeOfDay: String?,
    val weather: String?,
    val mood: String?,
    val characters: List<BookCharacter>,
    val objects: List<String>
) {
    val isEmpty: Boolean get() = setting == null && characters.isEmpty() && objects.isEmpty()
}

fun interface SceneExtractor {
    fun extract(sceneText: String, cast: CharacterIndex): SceneDescriptor
}

/**
 * Keyword-based extractor. Works on every phone and in milliseconds. It cannot understand
 * actions, only places, light, weather, feelings, people and things, so prompts describe a
 * moment rather than a plot beat. An on-device language model can replace it behind [SceneExtractor].
 */
object RuleBasedSceneExtractor : SceneExtractor {
    private const val MAX_CHARACTERS = 3
    private const val MAX_OBJECTS = 4

    private val settings = linkedMapOf(
        "riverbank" to "river riverbank stream brook bank",
        "forest" to "forest wood woods tree trees",
        "garden" to "garden gardens flowers roses rose lawn hedge fountain",
        "seashore" to "sea ocean waves shore beach",
        "ship deck" to "ship deck mast sail sails cabin",
        "city street" to "street streets road lane alley square crowd",
        "grand hall" to "hall corridor staircase stairs passage",
        "cosy room" to "room parlour parlor bedroom fireplace chimney armchair",
        "kitchen" to "kitchen cook soup pepper",
        "palace" to "palace castle throne crown",
        "courtroom" to "court jury judge trial witness",
        "inn" to "inn tavern bar",
        "church" to "church chapel altar",
        "mountains" to "mountain mountains cliff cliffs hill hills peak",
        "meadow" to "field fields meadow grass",
        "desert" to "desert sand dunes",
        "cave" to "cave tunnel hole well underground",
        "lighthouse" to "lighthouse",
        "tea party table" to "tea teapot teacups"
    ).mapValues { it.value.split(' ').toSet() }

    private val times = linkedMapOf(
        "night" to "night midnight moon moonlight candle candles candlelight stars lamplight",
        "dawn" to "dawn sunrise daybreak",
        "evening" to "evening dusk sunset twilight",
        "bright day" to "noon sunshine sunny afternoon midday",
        "morning" to "morning breakfast"
    ).mapValues { it.value.split(' ').toSet() }

    private val weathers = linkedMapOf(
        "rain" to "rain raining rainy drizzle downpour",
        "storm" to "storm thunder lightning tempest",
        "snow" to "snow snowing snowy frost icy",
        "fog" to "fog foggy mist misty",
        "wind" to "wind windy gale gust"
    ).mapValues { it.value.split(' ').toSet() }

    private val moods = linkedMapOf(
        "tense, fearful" to "fear afraid terror scream screamed trembled trembling frightened dread panic horror",
        "cheerful, playful" to "laughed laugh laughing merry happy giggled joy delight delighted smiled grinned",
        "sad, melancholy" to "cried tears wept weeping sorrow sad grief sobbed",
        "angry" to "angry rage furious shouted yelled fury",
        "calm, peaceful" to "quiet calm peaceful gentle still silence",
        "strange, curious" to "curious curiouser strange odd mystery wonder puzzled"
    ).mapValues { it.value.split(' ').toSet() }

    private val objectWords = (
        "key door bottle table cake cup teapot book sword letter lantern candle horse carriage crown mirror " +
            "clock watch umbrella hat chair window map knife ring flower flowers mushroom box chest basket fan " +
            "gloves tarts pig baby cards croquet flamingo hedgehog pool boat lamp gun bridge wall gate tower fire"
        ).split(' ').toSet()

    private val word = Regex("[a-zA-Z]+")

    override fun extract(sceneText: String, cast: CharacterIndex): SceneDescriptor {
        val words = word.findAll(sceneText).map { it.value.lowercase(Locale.ROOT) }.toList()
        val counts = words.groupingBy { it }.eachCount()

        fun best(groups: Map<String, Set<String>>, minHits: Int): String? =
            groups.map { (label, keys) -> label to keys.sumOf { counts[it] ?: 0 } }
                .filter { it.second >= minHits }
                .maxByOrNull { it.second }?.first

        val objects = objectWords
            .filter { (counts[it] ?: 0) > 0 }
            .sortedWith(compareByDescending<String> { counts.getValue(it) }.thenBy { words.indexOf(it) })
            .take(MAX_OBJECTS)

        return SceneDescriptor(
            setting = best(settings, minHits = 2),
            timeOfDay = best(times, minHits = 1),
            weather = best(weathers, minHits = 1),
            mood = best(moods, minHits = 2),
            characters = cast.charactersIn(sceneText).take(MAX_CHARACTERS),
            objects = objects
        )
    }
}
