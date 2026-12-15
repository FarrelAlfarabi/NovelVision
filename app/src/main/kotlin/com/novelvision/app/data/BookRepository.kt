package com.novelvision.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.LruCache
import com.novelvision.app.data.db.BookEntity
import com.novelvision.app.data.db.BookSource
import com.novelvision.app.data.db.CharacterLookEntity
import com.novelvision.app.data.db.NovelVisionDb
import com.novelvision.core.parser.BookImportException
import com.novelvision.core.parser.BookImporter
import com.novelvision.core.pipeline.PreparedBook
import com.novelvision.core.prompt.PromptBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class BookRepository(
    private val context: Context,
    private val db: NovelVisionDb,
    private val files: BookFiles
) {
    private val prepared = LruCache<Long, PreparedBook>(3)
    private val prepareLock = Mutex()

    val library = db.bookDao().observeLibrary()

    /** Opens a file the user picked. Throws [BookImportException] with a message for the user. */
    suspend fun importUri(uri: Uri): Long = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var name = "book"
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getString(0)?.let { name = it }
                if (!c.isNull(1)) size = c.getLong(1)
            }
        }
        if (size > MAX_FILE_BYTES) throw BookImportException.TooLarge()
        val bytes = resolver.openInputStream(uri)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > MAX_FILE_BYTES) throw BookImportException.TooLarge()
                out.write(buf, 0, n)
            }
            out.toByteArray()
        } ?: throw BookImportException.NotABook("could not open the file")
        importBytes(bytes, name, BookSource.USER_FILE)
    }

    suspend fun importSample(): Long = withContext(Dispatchers.IO) {
        val bytes = context.assets.open("alice.txt").use { it.readBytes() }
        importBytes(bytes, "Alice's Adventures in Wonderland.txt", BookSource.SAMPLE)
    }

    suspend fun importBytes(bytes: ByteArray, fileName: String, source: BookSource): Long = withContext(Dispatchers.Default) {
        val hash = PromptBuilder.sha256Bytes(bytes)
        db.bookDao().findIdByHash(hash)?.let { return@withContext it }

        val book = BookImporter.parse(bytes, fileName)
        val ready = PreparedBook.from(book)
        val ext = if (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) "epub" else "txt"
        val relative = withContext(Dispatchers.IO) { files.saveBook(hash, ext, bytes) }
        val id = db.bookDao().insert(
            BookEntity(
                title = ready.title,
                author = ready.author,
                filePath = relative,
                fileName = fileName,
                contentHash = hash,
                source = source,
                cardCount = ready.cards.size,
                sceneCount = ready.scenes.size,
                // Small positive number: safe for any API seed field.
                seed = hash.take(7).toLong(16),,
                addedAt = System.currentTimeMillis()
            )
        )
        prepared.put(id, ready)
        id
    }

    /** Parsed, carded and scene-planned book, with the reader's character looks applied. */
    suspend fun prepared(bookId: Long): PreparedBook = prepareLock.withLock {
        val looks = db.characterLookDao().forBook(bookId).associate { it.name to it.looks }
        val base = prepared.get(bookId) ?: withContext(Dispatchers.Default) {
            val entity = db.bookDao().get(bookId) ?: throw BookImportException.NotABook("book was removed")
            val bytes = withContext(Dispatchers.IO) { files.bookFile(entity.filePath).readBytes() }
            PreparedBook.from(BookImporter.parse(bytes, entity.fileName))
        }.also { prepared.put(bookId, it) }
        base.withLooks(looks)
    }

    suspend fun get(bookId: Long): BookEntity? = db.bookDao().get(bookId)

    suspend fun saveProgress(bookId: Long, card: Int) =
        db.bookDao().updateProgress(bookId, card, System.currentTimeMillis())

    suspend fun setLooks(bookId: Long, name: String, looks: String) =
        db.characterLookDao().upsert(CharacterLookEntity(bookId, name, looks.trim()))

    fun observeLooks(bookId: Long) = db.characterLookDao().observeForBook(bookId)

    suspend fun delete(bookId: Long) = withContext(Dispatchers.IO) {
        val entity = db.bookDao().get(bookId) ?: return@withContext
        db.bookDao().delete(bookId) // cascades to pictures and looks
        prepared.remove(bookId)
        files.deleteBook(bookId, entity.filePath)
    }

    companion object {
        const val MAX_FILE_BYTES = 100L * 1024 * 1024
    }
}
