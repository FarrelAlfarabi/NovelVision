package com.novelvision.core.image

/** A picture fed back in so the same character keeps the same face. */
class Reference(val jpeg: ByteArray, val width: Int, val height: Int)

data class ImageRequest(
    /** Built by PromptBuilder. Never contains book text. */
    val prompt: String,
    val width: Int,
    val height: Int,
    val seed: Long,
    val references: List<Reference> = emptyList()
)

class GeneratedImage(
    val bytes: ByteArray,
    val width: Int,
    val height: Int,
    val costMicros: Long
)

sealed class ImageApiException(message: String, val retryable: Boolean) : Exception(message) {
    class InvalidKey : ImageApiException("The image service did not accept the API key. Check it in Settings.", false)
    class Rejected(reason: String) : ImageApiException("The image service refused this picture: $reason", false)
    class RateLimited : ImageApiException("The image service is busy. Trying again later.", true)
    class Server(code: Int) : ImageApiException("The image service had an error ($code).", true)
    class Network(cause: Throwable) : ImageApiException("No connection to the image service.", true) {
        init { initCause(cause) }
    }
    class BadResponse(detail: String) : ImageApiException("Unexpected answer from the image service ($detail).", true)
}

/** Swappable so a server proxy (the real business setup) can replace the direct API call. */
interface ImageGenerator {
    /** Estimated price before calling, used by the spend gate. */
    fun estimateCostMicros(width: Int, height: Int, references: Int): Long
    suspend fun generate(request: ImageRequest): GeneratedImage
}
