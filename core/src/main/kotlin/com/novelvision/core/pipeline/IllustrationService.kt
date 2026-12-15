package com.novelvision.core.pipeline

import com.novelvision.core.image.GeneratedImage
import com.novelvision.core.image.ImageApiException
import com.novelvision.core.image.ImageGenerator
import com.novelvision.core.image.ImageRequest
import com.novelvision.core.prompt.ImageStyle
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

/** Result of the atomic "who pays for this picture" step. See CachedImageDao.claimForGeneration. */
enum class Claim { AlreadyReady, Reused, Won, Lost }

/** Storage for one book's pictures. The Room implementation lives in the app. */
interface IllustrationStore {
    suspend fun claim(sceneIndex: Int, styleId: String, promptHash: String): Claim
    suspend fun saveReady(sceneIndex: Int, styleId: String, image: GeneratedImage)
    suspend fun saveFailed(sceneIndex: Int, styleId: String, error: String)
}

enum class Outcome { GENERATED, ALREADY_READY, REUSED, BUSY, NOTHING_TO_DRAW, FAILED, STOP_INVALID_KEY }

/**
 * Makes one scene's picture: prompt on the phone, claim the row so nobody pays twice,
 * call the API, store the result. Callers must ask IllustrationScheduler first (spend caps).
 */
class IllustrationService(
    private val book: PreparedBook,
    private val store: IllustrationStore,
    private val generator: ImageGenerator,
    private val bookSeed: Long
) {
    /** [variant] > 0 means the reader asked for a redraw: same prompt, new seed, new picture. */
    suspend fun illustrate(sceneIndex: Int, style: ImageStyle, variant: Int = 0): Outcome {
        val prompt = book.promptFor(sceneIndex, style)
        if (prompt == null) {
            store.saveFailed(sceneIndex, style.id, "Nothing in this scene to draw.")
            return Outcome.NOTHING_TO_DRAW
        }
        when (store.claim(sceneIndex, style.id, prompt.hash)) {
            Claim.AlreadyReady -> return Outcome.ALREADY_READY
            Claim.Reused -> return Outcome.REUSED
            Claim.Lost -> return Outcome.BUSY
            Claim.Won -> Unit
        }
        return try {
            val image = generator.generate(ImageRequest(prompt.prompt, WIDTH, HEIGHT, bookSeed + variant))
            store.saveReady(sceneIndex, style.id, image)
            Outcome.GENERATED
        } catch (e: CancellationException) {
            withContext(NonCancellable) { store.saveFailed(sceneIndex, style.id, "Stopped before finishing.") }
            throw e
        } catch (e: ImageApiException.InvalidKey) {
            store.saveFailed(sceneIndex, style.id, e.message ?: "Invalid key")
            Outcome.STOP_INVALID_KEY
        } catch (e: Exception) {
            store.saveFailed(sceneIndex, style.id, e.message ?: e.javaClass.simpleName)
            Outcome.FAILED
        }
    }

    companion object {
        /** 9:16 portrait, 0.56 megapixel: fills a phone card and stays in fal's cheapest price step. */
        const val WIDTH = 576
        const val HEIGHT = 1024
    }
}
