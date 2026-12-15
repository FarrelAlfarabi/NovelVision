package com.novelvision.core.prompt

import com.novelvision.core.extract.SceneDescriptor
import java.security.MessageDigest
import java.util.Locale

enum class ImageStyle(val id: String, val label: String, val promptText: String) {
    STORYBOOK("storybook", "Storybook", "Soft watercolor storybook illustration, warm light, gentle textures"),
    CINEMATIC("cinematic", "Cinematic", "Cinematic film still, realistic, dramatic lighting, shallow depth of field"),
    ANIME("anime", "Anime", "Anime key visual, clean line art, vibrant colors, detailed background"),
    INK("ink", "Ink", "Detailed pen and ink illustration with muted color washes, classic book plate");

    companion object {
        fun fromId(id: String?): ImageStyle = entries.firstOrNull { it.id == id } ?: STORYBOOK
    }
}

data class BuiltPrompt(
    val prompt: String,
    /** SHA-256 of style + prompt. Same scene and style gives the same hash, so the image is reused. */
    val hash: String,
    /** Fields left out because they copied the book. Logged as counts only, never as text. */
    val droppedFields: List<String>
)

object VerbatimGuard {
    const val RUN_LENGTH = 6
    private val word = Regex("[\\p{L}\\p{N}']+")

    private fun words(text: String) = word.findAll(text.lowercase(Locale.ROOT)).map { it.value }.toList()

    /** True when [candidate] contains [RUN_LENGTH] or more words in a row that also appear in a row in [source]. */
    fun sharesRun(candidate: String, source: String, runLength: Int = RUN_LENGTH): Boolean {
        val src = words(source)
        if (src.size < runLength) return false
        val runs = HashSet<List<String>>()
        for (i in 0..src.size - runLength) runs += src.subList(i, i + runLength)
        val cand = words(candidate)
        if (cand.size < runLength) return false
        return (0..cand.size - runLength).any { cand.subList(it, it + runLength) in runs }
    }
}

object PromptBuilder {
    const val MAX_PROMPT_CHARS = 600
    private const val MAX_LOOKS_CHARS = 90
    const val NO_TEXT = "No text, no letters, no captions, no watermark."

    /**
     * Turns a scene into an image prompt. Character NAMES are never included (copyright rule:
     * describe, don't name). Any field that shares a long run of words with [sourceText] is dropped.
     * Returns null when there is nothing worth drawing.
     */
    fun build(scene: SceneDescriptor, style: ImageStyle, sourceText: String): BuiltPrompt? {
        if (scene.isEmpty) return null
        val dropped = mutableListOf<String>()

        val people = scene.characters.mapIndexed { i, c ->
            val looks = c.looks?.take(MAX_LOOKS_CHARS)?.trim()
            when {
                looks.isNullOrEmpty() -> "a person"
                VerbatimGuard.sharesRun(looks, sourceText) -> {
                    dropped += "looks of character ${i + 1}"
                    "a person"
                }
                else -> looks
            }
        }

        val place = buildString {
            append(scene.setting ?: "a scene")
            scene.timeOfDay?.let { append(", ").append(it) }
            scene.weather?.let { append(", ").append(it) }
        }
        val parts = mutableListOf("${style.promptText}.", "Setting: $place.")
        if (people.isNotEmpty()) parts += "Characters: ${people.joinToString("; ")}."
        if (scene.objects.isNotEmpty()) parts += "Visible: ${scene.objects.joinToString(", ")}."
        scene.mood?.let { parts += "Mood: $it." }
        parts += "Vertical composition for a phone screen."

        var body = parts.joinToString(" ")
        val maxBody = MAX_PROMPT_CHARS - NO_TEXT.length - 1
        if (body.length > maxBody) body = body.take(maxBody).substringBeforeLast(' ').trimEnd(',', ';', ' ') + "."
        val prompt = "$body $NO_TEXT"

        // Last line of defence: the whole prompt must not copy the book either.
        if (VerbatimGuard.sharesRun(prompt, sourceText)) return null
        return BuiltPrompt(prompt, sha256("${style.id}|$prompt"), dropped)
    }

    fun sha256(text: String): String = sha256Bytes(text.toByteArray(Charsets.UTF_8))

    fun sha256Bytes(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
