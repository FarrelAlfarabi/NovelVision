package com.novelvision.core.image

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.Base64
import kotlin.math.ceil

/** fal.ai list prices for FLUX.2 [pro] (checked 2026-12-14 on fal.ai). */
object FalPricing {
    private const val FIRST_MP_MICROS = 30_000L
    private const val EXTRA_MP_MICROS = 15_000L
    private const val MP = 1024.0 * 1024.0

    fun flux2Pro(width: Int, height: Int, inputPixels: List<Int> = emptyList()): Long {
        val outputMp = ceil(width.toLong() * height / MP).toLong().coerceAtLeast(1)
        val inputMp = inputPixels.sumOf { ceil(it / MP).toLong() }
        return FIRST_MP_MICROS + EXTRA_MP_MICROS * (outputMp - 1 + inputMp)
    }
}

/**
 * Direct client for fal.ai FLUX.2 [pro]. Only the prompt (and optional reference pictures this
 * app made) is sent. sync_mode asks fal to return the picture inline, so there is no second
 * download and fal does not keep it in request history.
 */
class FalImageGenerator(
    private val apiKey: String,
    private val http: OkHttpClient,
    private val baseUrl: String = "https://fal.run",
    private val model: String = "fal-ai/flux-2-pro"
) : ImageGenerator {

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonType = "application/json".toMediaType()

    override fun estimateCostMicros(width: Int, height: Int, references: Int): Long =
        FalPricing.flux2Pro(width, height, List(references) { width * height })

    override suspend fun generate(request: ImageRequest): GeneratedImage = withContext(Dispatchers.IO) {
        val endpoint = if (request.references.isEmpty()) model else "$model/edit"
        val body = buildJsonObject {
            put("prompt", request.prompt)
            putJsonObject("image_size") {
                put("width", request.width)
                put("height", request.height)
            }
            put("seed", request.seed)
            put("output_format", "jpeg")
            put("sync_mode", true)
            put("safety_tolerance", "2")
            if (request.references.isNotEmpty()) putJsonArray("image_urls") {
                request.references.forEach { add("data:image/jpeg;base64," + Base64.getEncoder().encodeToString(it.jpeg)) }
            }
        }
        val call = Request.Builder()
            .url("$baseUrl/$endpoint")
            .header("Authorization", "Key $apiKey")
            .post(body.toString().toRequestBody(jsonType))
            .build()

        val text = try {
            http.newCall(call).execute().use { response ->
                val payload = response.body?.string().orEmpty()
                when {
                    response.isSuccessful -> payload
                    response.code == 401 || response.code == 403 -> throw ImageApiException.InvalidKey()
                    response.code == 400 || response.code == 422 -> throw ImageApiException.Rejected(detail(payload))
                    response.code == 429 -> throw ImageApiException.RateLimited()
                    else -> throw ImageApiException.Server(response.code)
                }
            }
        } catch (e: IOException) {
            throw ImageApiException.Network(e)
        }

        val parsed = try {
            json.decodeFromString(FalResponse.serializer(), text)
        } catch (e: Exception) {
            throw ImageApiException.BadResponse("unreadable JSON")
        }
        val first = parsed.images.firstOrNull() ?: throw ImageApiException.BadResponse("no image")
        val bytes = if (first.url.startsWith("data:")) {
            Base64.getDecoder().decode(first.url.substringAfter("base64,"))
        } else {
            download(first.url)
        }
        val w = first.width ?: request.width
        val h = first.height ?: request.height
        GeneratedImage(
            bytes = bytes,
            width = w,
            height = h,
            costMicros = FalPricing.flux2Pro(w, h, request.references.map { it.width * it.height })
        )
    }

    private fun download(url: String): ByteArray = try {
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw ImageApiException.Server(r.code)
            r.body?.bytes() ?: throw ImageApiException.BadResponse("empty download")
        }
    } catch (e: IOException) {
        throw ImageApiException.Network(e)
    }

    private fun detail(payload: String): String =
        Regex("\"detail\"\\s*:\\s*\"([^\"]{1,200})\"").find(payload)?.groupValues?.get(1) ?: "no reason given"

    @Serializable
    private data class FalResponse(val images: List<FalImage> = emptyList())

    @Serializable
    private data class FalImage(val url: String, val width: Int? = null, val height: Int? = null)
}
