package com.novelvision.app.ui.reader

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

/** Reads cards aloud with the phone's own voice (free, offline on most phones). */
class Narrator(context: Context) {
    private val ready = CompletableDeferred<Boolean>()
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        ready.complete(status == TextToSpeech.SUCCESS)
    }
    private val waiting = HashMap<String, () -> Unit>()

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) = Unit
            override fun onDone(utteranceId: String) = finish(utteranceId)
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String) = finish(utteranceId)
            override fun onError(utteranceId: String, errorCode: Int) = finish(utteranceId)
            override fun onStop(utteranceId: String, interrupted: Boolean) = finish(utteranceId)
        })
    }

    private fun finish(id: String) {
        synchronized(waiting) { waiting.remove(id) }?.invoke()
    }

    /** Speaks [text] and returns when it is finished (or stopped). Returns false if no voice is available. */
    suspend fun speak(text: String, wordsPerMinute: Int): Boolean {
        if (!ready.await()) return false
        tts.language = Locale.getDefault()
        // 180 wpm is about normal speech rate.
        tts.setSpeechRate((wordsPerMinute / 180f).coerceIn(0.6f, 2.2f))
        val id = UUID.randomUUID().toString()
        return suspendCancellableCoroutine { cont ->
            synchronized(waiting) { waiting[id] = { if (cont.isActive) cont.resume(true) } }
            cont.invokeOnCancellation {
                synchronized(waiting) { waiting.remove(id) }
                tts.stop()
            }
            tts.speak(text.replace("\n\n", " "), TextToSpeech.QUEUE_FLUSH, null, id)
        }
    }

    fun stop() = tts.stop()

    fun shutdown() {
        tts.stop()
        tts.shutdown()
    }
}
