package com.novelvision.core.pipeline

import com.novelvision.core.image.GeneratedImage
import com.novelvision.core.image.ImageApiException
import com.novelvision.core.image.ImageGenerator
import com.novelvision.core.image.ImageRequest
import com.novelvision.core.model.Book
import com.novelvision.core.model.Chapter
import com.novelvision.core.prompt.ImageStyle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** In-memory store with the same claim rules as the Room DAO. */
class FakeStore : IllustrationStore {
    data class Row(var status: String, var promptHash: String?, var bytes: ByteArray? = null, var cost: Long = 0, var error: String? = null)
    val rows = HashMap<Pair<Int, String>, Row>()

    override suspend fun claim(sceneIndex: Int, styleId: String, promptHash: String): Claim {
        val key = sceneIndex to styleId
        val row = rows.getOrPut(key) { Row("PENDING", null) }
        if (row.status == "READY") return Claim.AlreadyReady
        rows.values.firstOrNull { it.status == "READY" && it.promptHash == promptHash }?.let { donor ->
            row.status = "READY"; row.promptHash = promptHash; row.bytes = donor.bytes
            return Claim.Reused
        }
        if (row.status == "GENERATING") return Claim.Lost
        row.status = "GENERATING"; row.promptHash = promptHash
        return Claim.Won
    }

    override suspend fun saveReady(sceneIndex: Int, styleId: String, image: GeneratedImage) {
        rows.getValue(sceneIndex to styleId).apply { status = "READY"; bytes = image.bytes; cost = image.costMicros }
    }

    override suspend fun saveFailed(sceneIndex: Int, styleId: String, error: String) {
        rows.getOrPut(sceneIndex to styleId) { Row("PENDING", null) }.apply { status = "FAILED"; this.error = error }
    }
}

class FakeGenerator(var fail: Exception? = null) : ImageGenerator {
    val requests = mutableListOf<ImageRequest>()
    override fun estimateCostMicros(width: Int, height: Int, references: Int) = 30_000L
    override suspend fun generate(request: ImageRequest): GeneratedImage {
        requests += request
        fail?.let { throw it }
        return GeneratedImage(byteArrayOf(1, 2, 3), request.width, request.height, 30_000)
    }
}

class IllustrationServiceTest {
    private val secret = "The lighthouse keeper whispered his secret to the gulls at midnight"
    private val book = Book(
        "T", null,
        listOf(
            Chapter("One", listOf(""""Go," said Mara. Mara ran to the forest. The trees were tall in the wood. $secret.""")),
            Chapter("Two", listOf("It was so. Indeed it was."))
        )
    )
    private val prepared = PreparedBook.from(book)

    @Test
    fun `makes the picture once and stores it with its cost`() = runTest {
        val store = FakeStore(); val gen = FakeGenerator()
        val service = IllustrationService(prepared, store, gen, bookSeed = 99)

        assertEquals(Outcome.GENERATED, service.illustrate(0, ImageStyle.STORYBOOK))
        assertEquals(Outcome.ALREADY_READY, service.illustrate(0, ImageStyle.STORYBOOK))

        assertEquals(1, gen.requests.size)
        assertEquals(30_000, store.rows.getValue(0 to "storybook").cost)
    }

    @Test
    fun `only the prompt is sent, never the book text`() = runTest {
        val gen = FakeGenerator()
        IllustrationService(prepared, FakeStore(), gen, bookSeed = 1).illustrate(0, ImageStyle.STORYBOOK)
        val prompt = gen.requests.single().prompt
        assertTrue("forest" in prompt, prompt)
        assertTrue("lighthouse keeper whispered" !in prompt && "Mara" !in prompt, prompt)
    }

    @Test
    fun `the same seed is used across a book so the look stays steady`() = runTest {
        val gen = FakeGenerator()
        val service = IllustrationService(prepared, FakeStore(), gen, bookSeed = 1234)
        service.illustrate(0, ImageStyle.STORYBOOK)
        assertEquals(1234L, gen.requests.single().seed)
    }

    @Test
    fun `a redraw asks for a different picture of the same scene`() = runTest {
        val gen = FakeGenerator()
        val service = IllustrationService(prepared, FakeStore(), gen, bookSeed = 1234)
        service.illustrate(0, ImageStyle.STORYBOOK, variant = 2)
        assertEquals(1236L, gen.requests.single().seed)
    }

    @Test
    fun `pictures are portrait shaped for phones and under one megapixel`() = runTest {
        val gen = FakeGenerator()
        IllustrationService(prepared, FakeStore(), gen, bookSeed = 1).illustrate(0, ImageStyle.STORYBOOK)
        val r = gen.requests.single()
        assertTrue(r.height > r.width && r.width * r.height <= 1024 * 1024, "${r.width}x${r.height}")
    }

    @Test
    fun `a scene with nothing to draw is marked failed without paying`() = runTest {
        val store = FakeStore(); val gen = FakeGenerator()
        assertEquals(Outcome.NOTHING_TO_DRAW, IllustrationService(prepared, store, gen, 1).illustrate(1, ImageStyle.STORYBOOK))
        assertEquals(0, gen.requests.size)
        assertEquals("FAILED", store.rows.getValue(1 to "storybook").status)
    }

    @Test
    fun `an API error marks the picture failed so it can be retried later`() = runTest {
        val store = FakeStore()
        val gen = FakeGenerator(fail = ImageApiException.RateLimited())
        assertEquals(Outcome.FAILED, IllustrationService(prepared, store, gen, 1).illustrate(0, ImageStyle.STORYBOOK))
        assertEquals("FAILED", store.rows.getValue(0 to "storybook").status)
    }

    @Test
    fun `a bad key stops the run instead of failing every picture`() = runTest {
        val gen = FakeGenerator(fail = ImageApiException.InvalidKey())
        assertEquals(Outcome.STOP_INVALID_KEY, IllustrationService(prepared, FakeStore(), gen, 1).illustrate(0, ImageStyle.STORYBOOK))
    }
}
