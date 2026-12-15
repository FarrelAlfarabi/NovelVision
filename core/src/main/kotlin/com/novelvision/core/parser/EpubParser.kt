package com.novelvision.core.parser

import com.novelvision.core.model.Book
import com.novelvision.core.model.Chapter
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.io.ByteArrayInputStream
import java.net.URLDecoder
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/**
 * EPUB 2 and 3 (reflowable). Reads the whole zip in memory with hard caps, so a zip bomb
 * cannot fill the phone and no entry is ever written to disk (no path traversal possible).
 */
object EpubParser {
    const val DEFAULT_MAX_UNPACKED_BYTES = 200L * 1024 * 1024
    private const val MAX_ENTRIES = 10_000

    /** Font obfuscation (IDPF and Adobe) is not DRM: the text stays readable. */
    private val fontObfuscation = setOf(
        "http://www.idpf.org/2008/embedding",
        "http://ns.adobe.com/pdf/enc#RC"
    )
    private val headingTags = setOf("h1", "h2", "h3")
    private val blockTags = setOf("p", "div", "blockquote", "li", "pre")

    fun parse(bytes: ByteArray, maxUnpackedBytes: Long = DEFAULT_MAX_UNPACKED_BYTES): Book {
        val files = unzip(bytes, maxUnpackedBytes)
        if (files.isEmpty()) throw BookImportException.NotABook("not an EPUB")

        files["META-INF/encryption.xml"]?.let { checkNotDrm(String(it)) }
        files["META-INF/rights.xml"]?.let { throw BookImportException.DrmProtected() }

        val container = files["META-INF/container.xml"]
            ?: throw BookImportException.NotABook("container.xml missing")
        val opfPath = xml(String(container)).selectFirst("rootfile")?.attr("full-path")
            ?: throw BookImportException.NotABook("no package file")
        val opf = xml(String(files[opfPath] ?: throw BookImportException.NotABook("package file missing")))
        val baseDir = opfPath.substringBeforeLast('/', "")

        val title = opf.selectFirst("dc|title, title")?.text()?.trim()?.ifEmpty { null }
        val author = opf.selectFirst("dc|creator, creator")?.text()?.trim()?.ifEmpty { null }

        val manifest = opf.select("manifest > item").associate { it.attr("id") to it.attr("href") }
        val chapters = opf.select("spine > itemref").mapNotNull { ref ->
            val href = manifest[ref.attr("idref")] ?: return@mapNotNull null
            val path = resolve(baseDir, href)
            val html = files[path] ?: return@mapNotNull null
            chapterFrom(Jsoup.parse(String(html, Charsets.UTF_8)))
        }
        if (chapters.isEmpty()) throw BookImportException.Empty()
        return Book(title ?: "Untitled", author, chapters)
    }

    private fun unzip(bytes: ByteArray, maxUnpackedBytes: Long): Map<String, ByteArray> {
        val files = HashMap<String, ByteArray>()
        var total = 0L
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (files.size >= MAX_ENTRIES) throw BookImportException.TooLarge()
                    if (entry.isDirectory) continue
                    val out = java.io.ByteArrayOutputStream()
                    while (true) {
                        val n = zip.read(buffer)
                        if (n < 0) break
                        total += n
                        if (total > maxUnpackedBytes) throw BookImportException.TooLarge()
                        out.write(buffer, 0, n)
                    }
                    files[entry.name.trimStart('/')] = out.toByteArray()
                }
            }
        } catch (e: ZipException) {
            throw BookImportException.NotABook("damaged zip")
        }
        return files
    }

    private fun checkNotDrm(encryptionXml: String) {
        val algorithms = xml(encryptionXml).select("EncryptionMethod, enc|EncryptionMethod").map { it.attr("Algorithm") }
        if (algorithms.any { it !in fontObfuscation }) throw BookImportException.DrmProtected()
    }

    private fun chapterFrom(doc: Document): Chapter? {
        val body = doc.body()
        val title = body.select(headingTags.joinToString(",")).firstOrNull()?.text()?.trim()?.ifEmpty { null }
        val paragraphs = leafBlocks(body)
            .flatMap { Paragraphs.clean(it.text()) }
        if (paragraphs.isEmpty()) return null
        return Chapter(title, paragraphs)
    }

    /** Block elements that hold text and contain no other block element (so text is never doubled). */
    private fun leafBlocks(root: Element): List<Element> =
        root.getAllElements().filter { el ->
            el.tagName() in blockTags &&
                el.getAllElements().drop(1).none { it.tagName() in blockTags || it.tagName() in headingTags }
        }

    private fun xml(text: String): Document = Jsoup.parse(text, "", Parser.xmlParser())

    private fun resolve(baseDir: String, href: String): String {
        val decoded = URLDecoder.decode(href.substringBefore('#'), "UTF-8")
        val parts = ArrayDeque<String>()
        (if (baseDir.isEmpty()) decoded else "$baseDir/$decoded").split('/').forEach {
            when (it) {
                "", "." -> Unit
                ".." -> parts.removeLastOrNull()
                else -> parts.addLast(it)
            }
        }
        return parts.joinToString("/")
    }
}
