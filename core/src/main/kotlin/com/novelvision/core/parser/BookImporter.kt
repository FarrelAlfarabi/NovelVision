package com.novelvision.core.parser

import com.novelvision.core.model.Book

/** Single entry point for opening a user's file. Throws [BookImportException] with a user-facing message. */
object BookImporter {
    private val zipMagic = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    fun parse(bytes: ByteArray, fileName: String): Book {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val book = when {
            bytes.startsWith(zipMagic) -> EpubParser.parse(bytes)
            ext == "txt" || ext == "text" || ext == "" -> TxtParser.parse(bytes, fileName)
            ext == "epub" -> throw BookImportException.NotABook("not a zip file")
            looksLikeText(bytes) && ext !in setOf("pdf", "mobi", "azw", "azw3", "doc", "docx") ->
                TxtParser.parse(bytes, fileName)
            else -> throw BookImportException.Unsupported(ext)
        }
        if (book.chapters.all { it.paragraphs.isEmpty() }) throw BookImportException.Empty()
        return book
    }

    private fun ByteArray.startsWith(prefix: ByteArray) =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

    private fun looksLikeText(bytes: ByteArray): Boolean =
        bytes.take(4096).none { it == 0.toByte() }
}
