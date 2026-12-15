package com.novelvision.core.image

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import java.util.Base64
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class FalImageGeneratorTest {
    private val server = MockWebServer()
    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3)
    private val dataUri = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(jpeg)

    @BeforeTest fun start() = server.start()
    @AfterTest fun stop() = server.shutdown()

    private fun generator() = FalImageGenerator(
        apiKey = "secret-key",
        http = OkHttpClient(),
        baseUrl = server.url("/").toString().trimEnd('/')
    )

    private fun ok(body: String) = MockResponse().setResponseCode(200).setBody(body)

    @Test
    fun `sends prompt, size and seed with the key, and returns the picture and its cost`() = runTest {
        server.enqueue(ok("""{"images":[{"url":"$dataUri","width":576,"height":1024}],"seed":7}"""))

        val image = generator().generate(ImageRequest("a castle at night", width = 576, height = 1024, seed = 42))

        val request = server.takeRequest()
        assertEquals("/fal-ai/flux-2-pro", request.path)
        assertEquals("Key secret-key", request.getHeader("Authorization"))
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("a castle at night", body["prompt"]!!.jsonPrimitive.content)
        assertEquals(576, body["image_size"]!!.jsonObject["width"]!!.jsonPrimitive.int)
        assertEquals(1024, body["image_size"]!!.jsonObject["height"]!!.jsonPrimitive.int)
        assertEquals(42, body["seed"]!!.jsonPrimitive.int)

        assertContentEquals(jpeg, image.bytes)
        assertEquals(576, image.width)
        assertEquals(30_000, image.costMicros)
    }

    @Test
    fun `reference pictures use the edit endpoint as data URIs and cost more`() = runTest {
        server.enqueue(ok("""{"images":[{"url":"$dataUri","width":576,"height":1024}]}"""))

        val image = generator().generate(
            ImageRequest("same hero", 576, 1024, seed = 1, references = listOf(Reference(jpeg, 576, 1024)))
        )

        val request = server.takeRequest()
        assertEquals("/fal-ai/flux-2-pro/edit", request.path)
        val urls = Json.parseToJsonElement(request.body.readUtf8()).jsonObject["image_urls"]!!.jsonArray
        assertEquals(dataUri, urls.single().jsonPrimitive.content)
        assertEquals(45_000, image.costMicros)
    }

    @Test
    fun `a hosted result URL is downloaded`() = runTest {
        server.enqueue(ok("""{"images":[{"url":"${server.url("/files/out.jpg")}","width":576,"height":1024}]}"""))
        server.enqueue(MockResponse().setBody(Buffer().write(jpeg)))

        val image = generator().generate(ImageRequest("p", 576, 1024, 1))
        assertContentEquals(jpeg, image.bytes)
    }

    @Test
    fun `a bad key is reported as such and is not worth retrying`() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"detail":"Unauthorized"}"""))
        val e = assertFailsWith<ImageApiException.InvalidKey> { generator().generate(ImageRequest("p", 576, 1024, 1)) }
        assertEquals(false, e.retryable)
    }

    @Test
    fun `a blocked prompt is reported with the reason`() = runTest {
        server.enqueue(MockResponse().setResponseCode(422).setBody("""{"detail":"content policy"}"""))
        val e = assertFailsWith<ImageApiException.Rejected> { generator().generate(ImageRequest("p", 576, 1024, 1)) }
        assertTrue("content policy" in e.message!!)
    }

    @Test
    fun `busy or broken servers are retryable`() = runTest {
        server.enqueue(MockResponse().setResponseCode(429))
        assertTrue(assertFailsWith<ImageApiException> { generator().generate(ImageRequest("p", 576, 1024, 1)) }.retryable)
        server.enqueue(MockResponse().setResponseCode(503))
        assertTrue(assertFailsWith<ImageApiException> { generator().generate(ImageRequest("p", 576, 1024, 1)) }.retryable)
    }
}

class FalPricingTest {
    @Test
    fun `first megapixel costs 3 cents, each extra input or output megapixel 1_5 cents, rounded up`() {
        assertEquals(30_000, FalPricing.flux2Pro(1024, 1024))
        assertEquals(45_000, FalPricing.flux2Pro(1920, 1080))
        assertEquals(30_000, FalPricing.flux2Pro(576, 1024))
        assertEquals(60_000, FalPricing.flux2Pro(576, 1024, inputPixels = listOf(1024 * 1024, 600 * 600)))
    }
}
