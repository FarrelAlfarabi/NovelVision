package com.novelvision.core.spend

import com.novelvision.core.scenes.ScenePlan

enum class ImageState { PENDING, GENERATING, READY, FAILED }

data class SceneImage(val state: ImageState, val attempts: Int = 0)

data class SpendLimits(
    /** Max spend on one book, in millionths of a dollar. 0 = no cap. */
    val perBookCapMicros: Long,
    /** Max spend per day across all books. 0 = no cap. */
    val dailyCapMicros: Long,
    /** How many scenes past the current one to prepare. Keeps fast readers from waiting without paying for unread chapters. */
    val lookAheadScenes: Int,
    val wifiOnly: Boolean
)

data class SpendState(
    val bookSpentMicros: Long,
    val todaySpentMicros: Long,
    val onWifi: Boolean,
    val hasApiKey: Boolean
)

enum class BlockReason { NO_API_KEY, WAITING_FOR_WIFI, BOOK_CAP_REACHED, DAILY_CAP_REACHED }

/** Which scenes to pay for now, and why anything was held back. */
data class Decision(val generate: List<Int>, val blocked: BlockReason?)

/**
 * The money gate. Every paid image goes through [decide] first, so no screen or worker can
 * spend past a cap. Pure function: easy to test, and the same answer on every call.
 */
object IllustrationScheduler {
    const val MAX_ATTEMPTS = 3

    fun decide(
        currentCard: Int,
        scenes: List<ScenePlan>,
        images: Map<Int, SceneImage>,
        costPerImageMicros: Long,
        limits: SpendLimits,
        state: SpendState
    ): Decision {
        if (!state.hasApiKey) return Decision(emptyList(), BlockReason.NO_API_KEY)
        if (limits.wifiOnly && !state.onWifi) return Decision(emptyList(), BlockReason.WAITING_FOR_WIFI)

        val current = scenes.indexOfFirst { currentCard in it }.takeIf { it >= 0 } ?: 0
        val wanted = (current..minOf(current + limits.lookAheadScenes, scenes.lastIndex))
            .filter { i ->
                val img = images[i]
                img == null || img.state == ImageState.PENDING ||
                    (img.state == ImageState.FAILED && img.attempts < MAX_ATTEMPTS)
            }

        val generate = mutableListOf<Int>()
        var book = state.bookSpentMicros
        var today = state.todaySpentMicros
        for (scene in wanted) {
            if (limits.perBookCapMicros > 0 && book + costPerImageMicros > limits.perBookCapMicros) {
                return Decision(generate, BlockReason.BOOK_CAP_REACHED)
            }
            if (limits.dailyCapMicros > 0 && today + costPerImageMicros > limits.dailyCapMicros) {
                return Decision(generate, BlockReason.DAILY_CAP_REACHED)
            }
            generate += scene
            book += costPerImageMicros
            today += costPerImageMicros
        }
        return Decision(generate, null)
    }
}
