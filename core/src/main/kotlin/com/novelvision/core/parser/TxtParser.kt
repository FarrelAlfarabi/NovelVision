package com.novelvision.core.parser

import com.novelvision.core.model.Book
import com.novelvision.core.model.Chapter

object TxtParser {
    const val MAX_PARAGRAPH_CHARS = Paragraphs.MAX_CHARS
    private const val FRONT_MATTER_MAX_WORDS = 60

    private val blankLines = Regex("\\n\\s*\\n")
    private val numberWords =
        "one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|" +
            "sixteen|seventeen|eighteen|nineteen|twenty|thirty|forty|fifty|first|second|third|last|the\\s+\\w+"
    private val chapterHeading = Regex(
        "^(chapter|book|part)\\s+([ivxlcdm]+|\\d+|($numberWords)(-\\w+)?)\\b[.:]?(\\s.{0,60})?$",
        RegexOption.IGNORE_CASE
    )
    private val gutenbergStart = Regex("^\\*{3}\\s*START OF (THE|THIS) PROJECT GUTENBERG.*$", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
    private val gutenbergEnd = Regex("^\\*{3}\\s*END OF (THE|THIS) PROJECT GUTENBERG.*$", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
    private val titleLine = Regex("^Title:\\s*(.+)$", RegexOption.MULTILINE)
    private val authorLine = Regex("^Author:\\s*(.+)$", RegexOption.MULTILINE)

    fun parse(bytes: ByteArray, fileName: String): Book {
        var text = TextDecoding.decode(bytes).replace("\r\n", "\n").replace('\r', '\n')
        var title: String? = null
        var author: String? = null

        gutenbergStart.find(text)?.let { start ->
            val header = text.substring(0, start.range.first)
            title = titleLine.find(header)?.groupValues?.get(1)?.trim()
            author = authorLine.find(header)?.groupValues?.get(1)?.trim()
            text = text.substring(start.range.last + 1)
        }
        gutenbergEnd.find(text)?.let { end -> text = text.substring(0, end.range.first) }

        // No blank lines at all: one paragraph per line.
        val blocks = if (blankLines.containsMatchIn(text)) text.split(blankLines) else text.split('\n')

        val chapters = mutableListOf<Chapter>()
        var chapterTitle: String? = null
        var paragraphs = mutableListOf<String>()
        fun closeChapter() {
            if (chapterTitle != null || paragraphs.isNotEmpty()) chapters += Chapter(chapterTitle, paragraphs)
        }

        for (block in blocks) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) continue
            if (isHeading(lines)) {
                closeChapter()
                chapterTitle = lines.joinToString(" ")
                paragraphs = mutableListOf()
            } else {
                paragraphs += Paragraphs.clean(lines.joinToString(" "))
            }
        }
        closeChapter()
        // A few words before the first chapter heading (a title line, a dedication) are front matter.
        val first = chapters.firstOrNull()
        if (first != null && first.title == null && chapters.size > 1 &&
            first.paragraphs.sumOf { it.split(' ').size } < FRONT_MATTER_MAX_WORDS
        ) chapters.removeAt(0)
        if (chapters.isEmpty()) chapters += Chapter(null, emptyList())

        return Book(
            title = title ?: fileName.substringBeforeLast('.'),
            author = author,
            chapters = chapters
        )
    }

    /** A heading block is "CHAPTER X" alone, or followed by one short subtitle line. */
    private fun isHeading(lines: List<String>): Boolean =
        lines.size <= 2 && chapterHeading.matches(lines[0]) && lines.all { it.length <= 80 }
}
