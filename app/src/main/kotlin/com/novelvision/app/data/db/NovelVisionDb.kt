package com.novelvision.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** How a book got here. Only public domain books may ever share pictures beyond this phone. */
enum class BookSource { USER_FILE, GUTENBERG, SAMPLE }

enum class ImageStatus { PENDING, GENERATING, READY, FAILED }

@Entity(tableName = "books", indices = [Index(value = ["contentHash"], unique = true)])
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val author: String?,
    /** Private copy of the original file, relative to filesDir. Never uploaded. */
    val filePath: String,
    val fileName: String,
    /** SHA-256 of the file. Stops the same book being imported twice. */
    val contentHash: String,
    val source: BookSource,
    val cardCount: Int,
    val sceneCount: Int,
    /** Reading position. Cards are rebuilt the same way every time, so the index is stable. */
    val lastCard: Int = 0,
    /** One seed per book keeps the picture style steady across scenes. */
    val seed: Long,
    val addedAt: Long,
    val lastOpenedAt: Long? = null
)

/**
 * The picture cache. One row = one picture for one scene in one style.
 * The unique index is what stops paying twice for the same picture.
 */
@Entity(
    tableName = "scene_images",
    foreignKeys = [ForeignKey(entity = BookEntity::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [
        Index(value = ["bookId", "sceneIndex", "styleId"], unique = true),
        Index(value = ["bookId", "promptHash", "status"]),
        Index(value = ["bookId", "status"])
    ]
)
data class SceneImageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val sceneIndex: Int,
    val styleId: String,
    val promptHash: String?,
    val status: ImageStatus,
    /** Relative to filesDir. Null until READY. */
    val filePath: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val attempts: Int = 0,
    /** Bumped on every reader-requested redraw, so the redraw uses a new seed. */
    val variant: Int = 0,
    val error: String? = null,
    /** Millionths of a dollar. 0 for reused pictures. */
    val costMicros: Long = 0,
    val createdAt: Long,
    val updatedAt: Long
)

/** The reader's own corrections to how a character looks. */
@Entity(
    tableName = "character_looks",
    primaryKeys = ["bookId", "name"],
    foreignKeys = [ForeignKey(entity = BookEntity::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)]
)
data class CharacterLookEntity(
    val bookId: Long,
    val name: String,
    val looks: String
)

data class LibraryRow(
    val id: Long,
    val title: String,
    val author: String?,
    val source: BookSource,
    val cardCount: Int,
    val lastCard: Int,
    @ColumnInfo(name = "coverPath") val coverPath: String?,
    val spentMicros: Long
)

@Dao
interface BookDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(book: BookEntity): Long

    @Query("SELECT id FROM books WHERE contentHash = :hash LIMIT 1")
    suspend fun findIdByHash(hash: String): Long?

    @Query(
        """SELECT b.id, b.title, b.author, b.source, b.cardCount, b.lastCard,
           (SELECT i.filePath FROM scene_images i WHERE i.bookId = b.id AND i.status = 'READY'
              AND i.filePath IS NOT NULL ORDER BY i.sceneIndex LIMIT 1) AS coverPath,
           (SELECT COALESCE(SUM(i.costMicros), 0) FROM scene_images i WHERE i.bookId = b.id) AS spentMicros
           FROM books b ORDER BY COALESCE(b.lastOpenedAt, b.addedAt) DESC"""
    )
    fun observeLibrary(): Flow<List<LibraryRow>>

    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun get(id: Long): BookEntity?

    @Query("SELECT * FROM books WHERE id = :id")
    fun observe(id: Long): Flow<BookEntity?>

    @Query("UPDATE books SET lastCard = :card, lastOpenedAt = :now WHERE id = :id")
    suspend fun updateProgress(id: Long, card: Int, now: Long)

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
abstract class SceneImageDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertIfAbsent(row: SceneImageEntity): Long

    @Query("SELECT * FROM scene_images WHERE bookId = :bookId AND sceneIndex = :scene AND styleId = :styleId LIMIT 1")
    abstract suspend fun find(bookId: Long, scene: Int, styleId: String): SceneImageEntity?

    @Query("SELECT * FROM scene_images WHERE bookId = :bookId AND styleId = :styleId")
    abstract fun observeForBook(bookId: Long, styleId: String): Flow<List<SceneImageEntity>>

    @Query("SELECT * FROM scene_images WHERE bookId = :bookId AND styleId = :styleId")
    abstract suspend fun forBook(bookId: Long, styleId: String): List<SceneImageEntity>

    @Query(
        "SELECT * FROM scene_images WHERE bookId = :bookId AND promptHash = :promptHash " +
            "AND status = 'READY' AND filePath IS NOT NULL LIMIT 1"
    )
    protected abstract suspend fun findReadyByPrompt(bookId: Long, promptHash: String): SceneImageEntity?

    /** Takes the job. Only PENDING or FAILED rows move to GENERATING; returns 1 if this caller got it. */
    @Query(
        "UPDATE scene_images SET status = 'GENERATING', attempts = attempts + 1, promptHash = :promptHash, " +
            "updatedAt = :now WHERE id = :id AND status IN ('PENDING', 'FAILED')"
    )
    protected abstract suspend fun claimRow(id: Long, promptHash: String, now: Long): Int

    @Query(
        "UPDATE scene_images SET status = 'READY', filePath = :path, width = :w, height = :h, promptHash = :promptHash, " +
            "costMicros = 0, error = NULL, updatedAt = :now WHERE id = :id AND status IN ('PENDING', 'FAILED')"
    )
    protected abstract suspend fun markReused(id: Long, path: String, w: Int, h: Int, promptHash: String, now: Long): Int

    /** Only the worker holding the claim (GENERATING) may finish the row. */
    @Query(
        "UPDATE scene_images SET status = 'READY', filePath = :path, width = :w, height = :h, costMicros = :cost, " +
            "error = NULL, updatedAt = :now WHERE bookId = :bookId AND sceneIndex = :scene AND styleId = :styleId " +
            "AND status = 'GENERATING'"
    )
    abstract suspend fun markReady(bookId: Long, scene: Int, styleId: String, path: String, w: Int, h: Int, cost: Long, now: Long): Int

    @Query(
        "UPDATE scene_images SET status = 'FAILED', error = :error, updatedAt = :now " +
            "WHERE bookId = :bookId AND sceneIndex = :scene AND styleId = :styleId AND status != 'READY'"
    )
    protected abstract suspend fun markFailedRow(bookId: Long, scene: Int, styleId: String, error: String, now: Long): Int

    /** The reader asked to try again: give the row fresh attempts. */
    @Query(
        "UPDATE scene_images SET status = 'PENDING', attempts = 0, error = NULL, updatedAt = :now " +
            "WHERE bookId = :bookId AND sceneIndex = :scene AND styleId = :styleId AND status = 'FAILED'"
    )
    abstract suspend fun resetFailed(bookId: Long, scene: Int, styleId: String, now: Long): Int

    /** Throws away a READY picture so it is drawn again (paid). Returns the old file to delete. */
    @Transaction
    open suspend fun discardForRedraw(bookId: Long, scene: Int, styleId: String, now: Long): String? {
        val row = find(bookId, scene, styleId) ?: return null
        if (row.status == ImageStatus.GENERATING) return null
        reset(row.id, now)
        return row.filePath
    }

    @Query(
        "UPDATE scene_images SET status = 'PENDING', filePath = NULL, attempts = 0, error = NULL, promptHash = NULL, " +
            "variant = variant + 1, updatedAt = :now WHERE id = :id"
    )
    protected abstract suspend fun reset(id: Long, now: Long)

    /** Call once on app start. A killed process leaves rows stuck in GENERATING. */
    @Query("UPDATE scene_images SET status = 'PENDING' WHERE status = 'GENERATING'")
    abstract suspend fun resetStuckGenerating(): Int

    @Query("UPDATE scene_images SET status = 'PENDING', filePath = NULL, updatedAt = :now WHERE filePath = :path")
    abstract suspend fun resetMissingFile(path: String, now: Long)

    @Query("SELECT COALESCE(SUM(costMicros), 0) FROM scene_images WHERE bookId = :bookId")
    abstract suspend fun spentOnBook(bookId: Long): Long

    @Query("SELECT COALESCE(SUM(costMicros), 0) FROM scene_images WHERE updatedAt >= :since AND status = 'READY'")
    abstract suspend fun spentSince(since: Long): Long

    @Query("SELECT COALESCE(SUM(costMicros), 0) FROM scene_images")
    abstract fun observeTotalSpent(): Flow<Long>

    @Query("SELECT COALESCE(SUM(costMicros), 0) FROM scene_images WHERE bookId = :bookId")
    abstract fun observeSpentOnBook(bookId: Long): Flow<Long>

    /**
     * The whole claim in ONE transaction: make sure a row exists, reuse an identical picture of the
     * same book if there is one, else take the job. Only one caller can ever get Won for a row.
     */
    @Transaction
    open suspend fun claim(bookId: Long, scene: Int, styleId: String, promptHash: String, now: Long): ClaimResult {
        insertIfAbsent(
            SceneImageEntity(
                bookId = bookId, sceneIndex = scene, styleId = styleId, promptHash = null,
                status = ImageStatus.PENDING, createdAt = now, updatedAt = now
            )
        )
        val row = requireNotNull(find(bookId, scene, styleId))
        if (row.status == ImageStatus.READY) return ClaimResult.AlreadyReady
        findReadyByPrompt(bookId, promptHash)?.let { donor ->
            if (markReused(row.id, donor.filePath!!, donor.width ?: 0, donor.height ?: 0, promptHash, now) == 1) {
                return ClaimResult.Reused
            }
        }
        return if (claimRow(row.id, promptHash, now) == 1) ClaimResult.Won else ClaimResult.Lost
    }

    open suspend fun markFailed(bookId: Long, scene: Int, styleId: String, error: String, now: Long) {
        insertIfAbsent(
            SceneImageEntity(
                bookId = bookId, sceneIndex = scene, styleId = styleId, promptHash = null,
                status = ImageStatus.PENDING, createdAt = now, updatedAt = now
            )
        )
        markFailedRow(bookId, scene, styleId, error.take(300), now)
    }
}

enum class ClaimResult { AlreadyReady, Reused, Won, Lost }

@Dao
interface CharacterLookDao {
    @Query("SELECT * FROM character_looks WHERE bookId = :bookId")
    suspend fun forBook(bookId: Long): List<CharacterLookEntity>

    @Query("SELECT * FROM character_looks WHERE bookId = :bookId")
    fun observeForBook(bookId: Long): Flow<List<CharacterLookEntity>>

    @Upsert
    suspend fun upsert(look: CharacterLookEntity)
}

/**
 * MIGRATIONS: version 1 until the first release. After that every schema change needs a real
 * Migration. Never use fallbackToDestructiveMigration: the DB is the only link between paid
 * pictures and scenes.
 */
@Database(
    entities = [BookEntity::class, SceneImageEntity::class, CharacterLookEntity::class],
    version = 1,
    exportSchema = true
)
abstract class NovelVisionDb : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun sceneImageDao(): SceneImageDao
    abstract fun characterLookDao(): CharacterLookDao
}
