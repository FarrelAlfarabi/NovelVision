package com.novelvision.core.model

/** A parsed book: plain text only, in reading order. Never leaves the phone. */
data class Book(
    val title: String,
    val author: String?,
    val chapters: List<Chapter>
)

data class Chapter(
    val title: String?,
    val paragraphs: List<String>
)

/** Paragraph value that marks an explicit scene break ("* * *", "***", "#"). */
const val SCENE_BREAK = "⁂"
