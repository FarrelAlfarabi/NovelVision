package com.novelvision.app.data

import com.novelvision.app.data.db.ClaimResult
import com.novelvision.app.data.db.SceneImageDao
import com.novelvision.core.image.GeneratedImage
import com.novelvision.core.pipeline.Claim
import com.novelvision.core.pipeline.IllustrationStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Connects the core picture service to Room and the private image folder. */
class RoomIllustrationStore(
    private val bookId: Long,
    private val dao: SceneImageDao,
    private val files: BookFiles
) : IllustrationStore {

    override suspend fun claim(sceneIndex: Int, styleId: String, promptHash: String): Claim =
        when (dao.claim(bookId, sceneIndex, styleId, promptHash, System.currentTimeMillis())) {
            ClaimResult.AlreadyReady -> Claim.AlreadyReady
            ClaimResult.Reused -> Claim.Reused
            ClaimResult.Won -> Claim.Won
            ClaimResult.Lost -> Claim.Lost
        }

    override suspend fun saveReady(sceneIndex: Int, styleId: String, image: GeneratedImage) {
        val path = withContext(Dispatchers.IO) { files.saveImage(bookId, sceneIndex, styleId, image.bytes) }
        dao.markReady(bookId, sceneIndex, styleId, path, image.width, image.height, image.costMicros, System.currentTimeMillis())
    }

    override suspend fun saveFailed(sceneIndex: Int, styleId: String, error: String) {
        dao.markFailed(bookId, sceneIndex, styleId, error, System.currentTimeMillis())
    }
}
