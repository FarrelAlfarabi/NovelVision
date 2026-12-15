package com.novelvision.app.data

import android.content.Context
import java.io.File

/**
 * Everything lives in filesDir (not cacheDir: the system may clear the cache and paid pictures
 * would be lost). Paths stored in the DB are relative, so they survive app data moves.
 */
class BookFiles(context: Context) {
    private val root: File = context.filesDir

    fun bookFile(relative: String): File = File(root, relative)

    fun saveBook(hash: String, extension: String, bytes: ByteArray): String {
        val relative = "books/$hash.$extension"
        writeAtomically(File(root, relative), bytes)
        return relative
    }

    fun saveImage(bookId: Long, sceneIndex: Int, styleId: String, bytes: ByteArray): String {
        val relative = "images/$bookId/${sceneIndex}_$styleId.jpg"
        writeAtomically(File(root, relative), bytes)
        return relative
    }

    fun absolute(relative: String): File = File(root, relative)

    fun deleteBook(bookId: Long, bookRelative: String) {
        File(root, bookRelative).delete()
        File(root, "images/$bookId").deleteRecursively()
    }

    fun delete(relative: String) {
        File(root, relative).delete()
    }

    /** Write to a temp file then rename, so a crash never leaves half a picture behind. */
    private fun writeAtomically(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }
}
