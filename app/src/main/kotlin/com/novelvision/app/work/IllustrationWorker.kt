package com.novelvision.app.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.novelvision.app.NovelVisionApp
import com.novelvision.app.PictureBlock
import com.novelvision.app.data.RoomIllustrationStore
import com.novelvision.app.data.db.ImageStatus
import com.novelvision.core.pipeline.IllustrationService
import com.novelvision.core.pipeline.Outcome
import com.novelvision.core.spend.IllustrationScheduler
import com.novelvision.core.spend.ImageState
import com.novelvision.core.spend.SceneImage
import com.novelvision.core.spend.SpendState
import java.util.Calendar

/**
 * Makes the pictures for the scenes around the reader's position. Re-reads the position each
 * round, so it follows the reader without being restarted. Every paid call is first approved
 * by IllustrationScheduler (caps, Wi-Fi rule, look-ahead).
 */
class IllustrationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as NovelVisionApp).container
        val bookId = inputData.getLong(KEY_BOOK_ID, -1)
        if (bookId < 0) return Result.failure()

        repeat(MAX_ROUNDS) {
            val settings = container.settings.current()
            if (!settings.picturesEnabled) return Result.success()
            val entity = container.books.get(bookId) ?: return Result.success()
            val book = container.books.prepared(bookId)
            val dao = container.db.sceneImageDao()
            val generator = container.imageGenerator(settings.falApiKey)

            val rows = dao.forBook(bookId, settings.style.id).associateBy { it.sceneIndex }
            val images = rows.mapValues { (_, r) -> SceneImage(r.status.toCore(), r.attempts) }
            val decision = IllustrationScheduler.decide(
                currentCard = entity.lastCard,
                scenes = book.scenes,
                images = images,
                costPerImageMicros = generator.estimateCostMicros(IllustrationService.WIDTH, IllustrationService.HEIGHT, 0),
                limits = settings.spendLimits(),
                state = SpendState(
                    bookSpentMicros = dao.spentOnBook(bookId),
                    todaySpentMicros = dao.spentSince(startOfToday()),
                    onWifi = container.network.isUnmetered(),
                    hasApiKey = settings.hasApiKey
                )
            )
            container.status.set(bookId, decision.blocked?.let { PictureBlock.Spend(it) })
            if (decision.generate.isEmpty()) return Result.success()

            val service = IllustrationService(book, RoomIllustrationStore(bookId, dao, container.files), generator, entity.seed)
            var failed = false
            for (scene in decision.generate) {
                when (service.illustrate(scene, settings.style, variant = rows[scene]?.variant ?: 0)) {
                    Outcome.STOP_INVALID_KEY -> {
                        container.status.set(bookId, PictureBlock.InvalidKey)
                        return Result.failure()
                    }
                    Outcome.FAILED -> failed = true
                    else -> Unit
                }
            }
            // Back off on errors (rate limits, network) instead of hammering the API.
            if (failed) return Result.retry()
        }
        return Result.success()
    }

    private fun ImageStatus.toCore() = when (this) {
        ImageStatus.PENDING -> ImageState.PENDING
        ImageStatus.GENERATING -> ImageState.GENERATING
        ImageStatus.READY -> ImageState.READY
        ImageStatus.FAILED -> ImageState.FAILED
    }

    private fun startOfToday(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    companion object {
        const val KEY_BOOK_ID = "bookId"
        private const val MAX_ROUNDS = 25
    }
}

class IllustrationQueue(private val context: Context) {
    /** Ask for pictures around the reader's current card. Cheap to call on every page turn. */
    fun request(bookId: Long, wifiOnly: Boolean) {
        val request = OneTimeWorkRequestBuilder<IllustrationWorker>()
            .setInputData(workDataOf(IllustrationWorker.KEY_BOOK_ID to bookId))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                    .build()
            )
            .build()
        // APPEND_OR_REPLACE: if a run is going, one more run follows it to pick up the new position.
        WorkManager.getInstance(context)
            .enqueueUniqueWork("illustrate-$bookId", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    fun cancel(bookId: Long) {
        WorkManager.getInstance(context).cancelUniqueWork("illustrate-$bookId")
    }
}
