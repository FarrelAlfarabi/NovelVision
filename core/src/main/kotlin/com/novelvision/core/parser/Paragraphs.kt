package com.novelvision.core.parser

import com.novelvision.core.model.SCENE_BREAK

/** Clean-up shared by every parser, so all formats produce the same paragraph shapes. */
internal object Paragraphs {
    /** Above this a single LazyColumn/pager row gets heavy, and a card becomes a wall of text. */
    const val MAX_CHARS = 1_500

    private val whitespace = Regex("\\s+")
    private val sceneBreak = Regex("^[*#~•⁂·\\-_=\\s]{1,20}$")
    private val sentenceEnd = Regex("(?<=[.!?…][\"'”’)\\]]?)\\s+")

    /** Collapses whitespace, turns break markers into [SCENE_BREAK], splits giant paragraphs. */
    fun clean(raw: String): List<String> {
        val text = raw.replace(whitespace, " ").trim()
        if (text.isEmpty()) return emptyList()
        if (sceneBreak.matches(text) && text.any { !it.isWhitespace() }) return listOf(SCENE_BREAK)
        return splitLong(text)
    }

    private fun splitLong(text: String): List<String> {
        if (text.length <= MAX_CHARS) return listOf(text)
        val out = mutableListOf<String>()
        val current = StringBuilder()
        for (sentence in text.split(sentenceEnd)) {
            if (current.isNotEmpty() && current.length + 1 + sentence.length > MAX_CHARS) {
                out += current.toString()
                current.clear()
            }
            if (sentence.length > MAX_CHARS) {
                // One enormous "sentence" (no punctuation): hard split on spaces.
                out += hardSplit(sentence)
                continue
            }
            if (current.isNotEmpty()) current.append(' ')
            current.append(sentence)
        }
        if (current.isNotEmpty()) out += current.toString()
        return out
    }

    private fun hardSplit(text: String): List<String> {
        val out = mutableListOf<String>()
        val current = StringBuilder()
        for (word in text.split(' ')) {
            if (current.isNotEmpty() && current.length + 1 + word.length > MAX_CHARS) {
                out += current.toString(); current.clear()
            }
            if (current.isNotEmpty()) current.append(' ')
            current.append(word.take(MAX_CHARS))
        }
        if (current.isNotEmpty()) out += current.toString()
        return out
    }
}
