package com.novelvision.core.extract

import java.util.Locale

data class BookCharacter(
    val name: String,
    val mentions: Int,
    /** Short looks text used in every prompt, e.g. "red hair, green eyes, tall". Null if unknown. */
    val looks: String?
)

/**
 * Finds the cast of a book with plain rules, on the phone. Precision matters more than recall:
 * a place drawn as a person ruins a picture, a missed minor character costs little.
 *
 * Evidence that a capitalised word is a person: it speaks ("said X", "X asked"), it has a title
 * ("Mr. X"), or it does person things ("X smiled"). Words seen after "in", "into", "from"
 * (places) or only at the start of sentences are dropped.
 */
class CharacterIndex private constructor(val characters: List<BookCharacter>) {

    /** Same cast with the reader's own corrections to looks (name -> looks; blank clears). */
    fun withLooks(overrides: Map<String, String>): CharacterIndex =
        if (overrides.isEmpty()) this
        else CharacterIndex(characters.map { c -> overrides[c.name]?.let { c.copy(looks = it.trim().ifEmpty { null }) } ?: c })

    /** Characters named in [text], most mentioned first. */
    fun charactersIn(text: String): List<BookCharacter> =
        characters
            .map { c -> c to Regex("\\b${Regex.escape(c.name)}\\b").findAll(text).count() }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .map { it.first }

    companion object {
        private const val MAX_CHARACTERS = 40

        private const val TITLES = "Mr|Mrs|Ms|Miss|Dr|Lady|Sir|Lord|Captain|Professor|Madame|Monsieur|Aunt|Uncle"
        private const val SPEECH =
            "said|says|asked|cried|replied|shouted|whispered|answered|exclaimed|added|called|began|continued|" +
                "remarked|muttered|screamed|sighed|yelled|growled|repeated|interrupted|thought|sobbed|roared"
        private const val ACTS =
            "smiled|laughed|nodded|walked|ran|sat|stood|looked|turned|felt|knew|wondered|frowned|grinned|" +
                "sighed|went|came|stared|shook|took|gave|hurried|waited|whispered|wept|cried"

        private val candidate = Regex(
            "(?:\\b(?:$TITLES)\\.?\\s+)?\\b[A-Z][a-z’']+(?:\\s+[A-Z][a-z’']+)?"
        )
        private val stopwords = setOf(
            "I", "I'm", "I'll", "I've", "I'd", "The", "A", "An", "And", "But", "Or", "If", "Oh", "Ah", "Yes", "No",
            "Well", "Then", "So", "Now", "What", "Why", "How", "Who", "When", "Where", "There", "Here", "This",
            "That", "These", "Those", "It", "He", "She", "They", "We", "You", "His", "Her", "Their", "Our", "My",
            "Your", "Its", "Not", "Do", "Don't", "Did", "Come", "Let", "Please", "Sir", "Madam", "Mother", "Father",
            "God", "Lord", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday",
            "January", "February", "March", "April", "May", "June", "July", "August", "September", "October",
            "November", "December", "English", "French", "German", "Latin", "Christmas", "Chapter", "Mr", "Mrs",
            "Miss", "Dr", "Ma'am", "Nobody", "Everybody", "Somebody", "Anybody", "Very", "One", "Two", "Some",
            "All", "Just", "Only", "Even", "Still", "Once", "After", "Before", "As", "At", "In", "On", "To", "For",
            "With", "By", "From", "Of", "Up", "Down", "Out", "Off", "Is", "Are", "Was", "Were", "Be", "Have",
            "Has", "Had", "Will", "Would", "Can", "Could", "Shall", "Should", "Must", "Never", "Ever", "Perhaps",
            "Indeed", "Alas", "Hush", "Good", "Thank", "Thanks", "Hello", "Goodbye", "Ugh", "Hm", "Hmm",
            "Which", "Whose", "Whom", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten", "First",
            "Second", "Third", "Last", "Next", "Another", "Every", "Each", "Many", "Much", "More", "Most", "Such",
            "Sometimes", "Always", "Soon", "Yet", "Already", "Besides", "However", "Meanwhile", "Again"
        )
        private val placePrepositions = setOf("in", "into", "from", "near", "across", "through", "inside", "outside", "within", "towards")
        private val colours = "red|black|white|grey|gray|golden|silver|blond|blonde|brown|dark|fair|green|blue|auburn|ginger|pale|bright|long|short|curly"
        private val looksParts = Regex("\\b(?:$colours)\\s+(?:hair|eyes|beard|moustache|cloak|coat|dress|hat|skin|gown|robe|fur)\\b", RegexOption.IGNORE_CASE)
        private val looksAdjectives = setOf("tall", "short", "old", "young", "thin", "fat", "stout", "pale", "beautiful", "handsome", "little", "small", "large", "elderly", "slender", "bearded")

        fun build(texts: List<String>): CharacterIndex {
            val stats = HashMap<String, Stats>()
            for (text in texts) collect(text, stats)

            val accepted = stats.filter { (name, s) -> isPerson(name, s) }.toMutableMap()
            mergeShortForms(accepted)
            val characters = accepted.map { (name, s) ->
                BookCharacter(name, s.total, looksFor(name, s, texts))
            }
                .sortedWith(compareByDescending<BookCharacter> { it.mentions }.thenBy { it.name })
                .take(MAX_CHARACTERS)
            return CharacterIndex(characters)
        }

        private class Stats {
            var total = 0
            var midSentence = 0
            var speech = 0
            var titled = 0
            var acts = 0
            var placeLike = 0
            var afterThe = 0
        }

        private fun collect(text: String, stats: HashMap<String, Stats>) {
            for (m in candidate.findAll(text)) {
                var name = m.value.replace(Regex("\\s+"), " ").trim()
                    .replace(Regex("['\u2019]s$"), "").trimEnd('\'', '\u2019')
                val titled = ' ' in name && Regex("^(?:$TITLES)\\b").containsMatchIn(name)
                if (titled) name = name.replace(Regex("^($TITLES)\\.?\\s+"), "$1. ")
                // A capitalised pair like "Alice Then" is two words, keep only the first.
                if (!titled && ' ' in name) {
                    val second = name.substringAfter(' ')
                    if (second in stopwords) name = name.substringBefore(' ')
                }
                val first = name.substringBefore(' ')
                if (!titled && (first in stopwords || name in stopwords)) {
                    // "The Queen" at a sentence start: keep the noun after the stopword.
                    if (' ' in name && first == "The") name = name.substringAfter(' ') else continue
                    if (name in stopwords) continue
                }
                if (name.length < 2) continue

                val before = text.substring(0, m.range.first)
                val after = text.substring(m.range.last + 1)
                val s = stats.getOrPut(name) { Stats() }
                s.total++
                if (!atSentenceStart(before)) s.midSentence++
                if (titled) s.titled++
                val prevWord = Regex("([A-Za-z]+)\\s*$").find(before)?.groupValues?.get(1)?.lowercase(Locale.ROOT)
                val prevTwo = Regex("([A-Za-z]+)\\s+(?:the\\s+)?$", RegexOption.IGNORE_CASE).find(before)?.groupValues?.get(1)?.lowercase(Locale.ROOT)
                if (prevWord == "the") s.afterThe++
                if (prevWord in placePrepositions || (prevWord == "the" && prevTwo in placePrepositions)) s.placeLike++
                if (prevTwo != null && Regex("^(?:$SPEECH)$").matches(prevTwo)) s.speech++
                if (Regex("^[\\s,]*(?:$SPEECH)\\b").containsMatchIn(after)) s.speech++
                if (Regex("^\\s+(?:$ACTS)\\b").containsMatchIn(after)) s.acts++
            }
        }

        /** "White Rabbit" and "Rabbit" are one character: keep the more used name, add up the counts. */
        private fun mergeShortForms(accepted: MutableMap<String, Stats>) {
            for (long in accepted.keys.filter { ' ' in it && !Regex("^(?:$TITLES)\\.").containsMatchIn(it) }) {
                val short = long.substringAfterLast(' ')
                val a = accepted[long] ?: continue
                val b = accepted[short] ?: continue
                val (keep, drop) = if (a.total >= b.total) long to short else short to long
                val k = accepted.getValue(keep)
                val d = accepted.getValue(drop)
                k.total += d.total; k.midSentence += d.midSentence; k.speech += d.speech
                k.acts += d.acts; k.afterThe += d.afterThe; k.placeLike += d.placeLike
                accepted.remove(drop)
            }
        }

        private fun atSentenceStart(before: String): Boolean {
            val trimmed = before.trimEnd(' ', '\n', '\t', '"', '\'', '“', '‘', '(', '—', '-', '_')
            return trimmed.isEmpty() || trimmed.last() in ".!?:”\""
        }

        private fun isPerson(name: String, s: Stats): Boolean {
            if (s.total < 2 || s.midSentence == 0 && s.titled == 0 && s.speech == 0) return false
            if (s.speech == 0 && s.titled == 0 && s.acts < 2) return false
            val personEvidence = s.speech * 2 + s.titled * 2 + s.acts
            if (s.placeLike * 2 >= personEvidence + 1) return false
            return true
        }

        private fun looksFor(name: String, s: Stats, texts: List<String>): String? {
            val parts = LinkedHashSet<String>()
            if (s.afterThe * 2 >= s.total) parts += "a " + name.lowercase(Locale.ROOT)
            val nameRe = Regex("\\b${Regex.escape(name)}\\b")
            for (text in texts) {
                if (!nameRe.containsMatchIn(text)) continue
                for (sentence in text.split(Regex("(?<=[.!?])\\s+"))) {
                    if (!nameRe.containsMatchIn(sentence)) continue
                    looksParts.findAll(sentence).forEach { parts += it.value.lowercase(Locale.ROOT) }
                    Regex("\\b(\\w+)\\s+${Regex.escape(name)}\\b").findAll(sentence).forEach {
                        val adj = it.groupValues[1].lowercase(Locale.ROOT)
                        if (adj in looksAdjectives) parts += adj
                    }
                    Regex("${Regex.escape(name)}\\s+(?:was|looked|seemed)\\s+(?:very\\s+)?(\\w+)").findAll(sentence).forEach {
                        val adj = it.groupValues[1].lowercase(Locale.ROOT)
                        if (adj in looksAdjectives) parts += adj
                    }
                    if (parts.size >= 5) break
                }
                if (parts.size >= 5) break
            }
            return parts.take(5).joinToString(", ").ifEmpty { null }
        }
    }
}
