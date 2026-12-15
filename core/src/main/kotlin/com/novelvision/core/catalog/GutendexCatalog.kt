package com.novelvision.core.catalog

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

data class CatalogBook(
    val id: Int,
    val title: String,
    val author: String?,
    val epubUrl: String,
    val coverUrl: String?,
    val downloads: Int
)

class CatalogException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Public domain books from Project Gutenberg through the Gutendex API. These are the books
 * NovelVision can illustrate with no copyright risk (see the copyright guide).
 */
class GutendexCatalog(
    private val http: OkHttpClient,
    private val baseUrl: String = "https://gutendex.com"
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun search(query: String): List<CatalogBook> = withContext(Dispatchers.IO) {
        val url = "$baseUrl/books".toHttpUrl().newBuilder().apply {
            if (query.isNotBlank()) addQueryParameter("search", query.trim())
            addQueryParameter("languages", "en")
            addQueryParameter("copyright", "false")
            if (query.isBlank()) addQueryParameter("sort", "popular")
        }.build()
        val text = get(url.toString()).toString(Charsets.UTF_8)
        val page = try {
            json.decodeFromString(Page.serializer(), text)
        } catch (e: Exception) {
            throw CatalogException("The book catalog sent an unreadable answer.", e)
        }
        page.results.mapNotNull { b ->
            if (b.copyright == true) return@mapNotNull null
            val epub = b.formats["application/epub+zip"] ?: return@mapNotNull null
            CatalogBook(
                id = b.id,
                title = b.title,
                author = displayName(b.authors.firstOrNull()?.name),
                epubUrl = epub,
                coverUrl = b.formats["image/jpeg"],
                downloads = b.downloadCount ?: 0
            )
        }
    }

    suspend fun download(book: CatalogBook): ByteArray = withContext(Dispatchers.IO) { get(book.epubUrl) }

    private fun get(url: String): ByteArray = try {
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw CatalogException("The book catalog answered ${r.code}.")
            r.body?.bytes() ?: throw CatalogException("The book catalog sent nothing.")
        }
    } catch (e: IOException) {
        throw CatalogException("No connection to the book catalog.", e)
    }

    @Serializable
    private data class Page(val results: List<GBook> = emptyList())

    @Serializable
    private data class GBook(
        val id: Int,
        val title: String,
        val authors: List<GAuthor> = emptyList(),
        val copyright: Boolean? = null,
        val formats: Map<String, String> = emptyMap(),
        @SerialName("download_count") val downloadCount: Int? = null
    )

    @Serializable
    private data class GAuthor(val name: String)

    companion object {
        /** Gutenberg stores "Carroll, Lewis". Readers expect "Lewis Carroll". */
        fun displayName(name: String?): String? {
            if (name == null) return null
            val parts = name.split(", ", limit = 2)
            return if (parts.size == 2) "${parts[1]} ${parts[0]}" else name
        }
    }
}
