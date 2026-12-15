package com.novelvision.core.catalog

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GutendexCatalogTest {
    private val server = MockWebServer()
    @BeforeTest fun start() = server.start()
    @AfterTest fun stop() = server.shutdown()

    private fun catalog() = GutendexCatalog(OkHttpClient(), server.url("/").toString().trimEnd('/'))

    @Test
    fun `search returns public domain books that have an EPUB`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"count":2,"next":null,"results":[
                  {"id":11,"title":"Alice's Adventures in Wonderland","authors":[{"name":"Carroll, Lewis"}],
                   "copyright":false,"download_count":5000,
                   "formats":{"application/epub+zip":"https://www.gutenberg.org/ebooks/11.epub3.images",
                              "image/jpeg":"https://www.gutenberg.org/cache/epub/11/pg11.cover.medium.jpg"}},
                  {"id":99,"title":"No Epub","authors":[],"copyright":false,"download_count":1,"formats":{"text/html":"x"}}
                ]}"""
            )
        )

        val results = catalog().search("alice")

        val request = server.takeRequest()
        assertEquals("/books?search=alice&languages=en&copyright=false", request.path)
        assertEquals(1, results.size)
        val alice = results.single()
        assertEquals(11, alice.id)
        assertEquals("Alice's Adventures in Wonderland", alice.title)
        assertEquals("Lewis Carroll", alice.author)
        assertEquals("https://www.gutenberg.org/ebooks/11.epub3.images", alice.epubUrl)
        assertEquals("https://www.gutenberg.org/cache/epub/11/pg11.cover.medium.jpg", alice.coverUrl)
    }

    @Test
    fun `books still under copyright are left out`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"results":[{"id":1,"title":"T","authors":[],"copyright":true,"formats":{"application/epub+zip":"u"}}]}"""
            )
        )
        assertEquals(emptyList(), catalog().search("t"))
    }

    @Test
    fun `an empty query lists popular books`() = runTest {
        server.enqueue(MockResponse().setBody("""{"results":[]}"""))
        catalog().search("  ")
        assertEquals("/books?languages=en&copyright=false&sort=popular", server.takeRequest().path)
    }

    @Test
    fun `authors are shown first name first`() {
        assertEquals("Lewis Carroll", GutendexCatalog.displayName("Carroll, Lewis"))
        assertEquals("Homer", GutendexCatalog.displayName("Homer"))
        assertNull(GutendexCatalog.displayName(null))
    }
}
