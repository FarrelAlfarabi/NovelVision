package com.novelvision.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.novelvision.app.data.db.BookEntity
import com.novelvision.app.data.db.BookSource
import com.novelvision.app.data.db.ClaimResult
import com.novelvision.app.data.db.ImageStatus
import com.novelvision.app.data.db.NovelVisionDb
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(AndroidJUnit4::class)
class SceneImageDaoTest {
    private lateinit var db: NovelVisionDb
    private var bookId = 0L

    @Before
    fun setUp() = runTest {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), NovelVisionDb::class.java)
            .allowMainThreadQueries().build()
        bookId = db.bookDao().insert(
            BookEntity(title = "T", author = null, filePath = "books/x", fileName = "x.txt", contentHash = "h",
                source = BookSource.USER_FILE, cardCount = 10, sceneCount = 3, seed = 1, addedAt = 0)
        )
    }

    @After
    fun tearDown() = db.close()

    private val dao get() = db.sceneImageDao()

    @Test
    fun onlyOneCallerWinsTheClaim() = runTest {
        assertEquals(ClaimResult.Won, dao.claim(bookId, 0, "s", "p", 1))
        assertEquals(ClaimResult.Lost, dao.claim(bookId, 0, "s", "p", 2))
    }

    @Test
    fun readyPicturesAreNotPaidForAgain() = runTest {
        dao.claim(bookId, 0, "s", "p", 1)
        assertEquals(1, dao.markReady(bookId, 0, "s", "images/a.jpg", 576, 1024, 30_000, 2))
        assertEquals(ClaimResult.AlreadyReady, dao.claim(bookId, 0, "s", "p", 3))
        assertEquals(30_000, dao.spentOnBook(bookId))
    }

    @Test
    fun aSecondSceneWithTheSamePromptReusesTheFileForFree() = runTest {
        dao.claim(bookId, 0, "s", "same", 1)
        dao.markReady(bookId, 0, "s", "images/a.jpg", 576, 1024, 30_000, 2)

        assertEquals(ClaimResult.Reused, dao.claim(bookId, 1, "s", "same", 3))
        val reused = dao.find(bookId, 1, "s")!!
        assertEquals("images/a.jpg", reused.filePath)
        assertEquals(0, reused.costMicros)
    }

    @Test
    fun failedPicturesCanBeClaimedAgain() = runTest {
        dao.claim(bookId, 0, "s", "p", 1)
        dao.markFailed(bookId, 0, "s", "busy", 2)
        assertEquals(ImageStatus.FAILED, dao.find(bookId, 0, "s")!!.status)
        assertEquals(ClaimResult.Won, dao.claim(bookId, 0, "s", "p", 3))
        assertEquals(2, dao.find(bookId, 0, "s")!!.attempts)
    }

    @Test
    fun aLateWorkerCannotOverwriteAFinishedPicture() = runTest {
        dao.claim(bookId, 0, "s", "p", 1)
        dao.markReady(bookId, 0, "s", "images/a.jpg", 576, 1024, 30_000, 2)
        assertEquals(0, dao.markReady(bookId, 0, "s", "images/b.jpg", 576, 1024, 30_000, 3))
        dao.markFailed(bookId, 0, "s", "late", 4)
        assertEquals(ImageStatus.READY, dao.find(bookId, 0, "s")!!.status)
    }

    @Test
    fun stuckRowsAreFreedOnStart() = runTest {
        dao.claim(bookId, 0, "s", "p", 1)
        assertEquals(1, dao.resetStuckGenerating())
        assertEquals(ClaimResult.Won, dao.claim(bookId, 0, "s", "p", 2))
    }

    @Test
    fun deletingABookDeletesItsPictureRows() = runTest {
        dao.claim(bookId, 0, "s", "p", 1)
        db.bookDao().delete(bookId)
        assertNull(dao.find(bookId, 0, "s"))
    }

    @Test
    fun redrawFreesAReadyRowAndReturnsTheOldFile() = runTest {
        dao.claim(bookId, 0, "s", "p", 1)
        dao.markReady(bookId, 0, "s", "images/a.jpg", 576, 1024, 30_000, 2)
        assertEquals("images/a.jpg", dao.discardForRedraw(bookId, 0, "s", 3))
        assertEquals(ClaimResult.Won, dao.claim(bookId, 0, "s", "p", 4))
        assertEquals(1, dao.find(bookId, 0, "s")!!.variant)
    }
}
