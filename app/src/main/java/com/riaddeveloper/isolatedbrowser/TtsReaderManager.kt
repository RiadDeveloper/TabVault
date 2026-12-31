package com.riaddeveloper.isolatedbrowser

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Text-to-Speech manager for "Read Aloud" of web articles and reader mode.
 */
object TtsReaderManager {
    private var tts: TextToSpeech? = null
    private var ready = false
    var isSpeaking = false
        private set
    var speechRate = 1.0f
        private set
    private var chunks = listOf<String>()
    private var chunkIndex = 0
    private var stateListener: ((Boolean) -> Unit)? = null

    fun setStateListener(listener: ((Boolean) -> Unit)?) {
        stateListener = listener
    }

    fun speak(context: Context, fullText: String, rate: Float = speechRate) {
        speechRate = rate
        val clean = fullText.replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return

        // Split into ~1800 char chunks at sentence boundaries
        chunks = splitChunks(clean, 1800)
        chunkIndex = 0

        if (tts == null) {
            tts = TextToSpeech(context.applicationContext) { status ->
                ready = (status == TextToSpeech.SUCCESS)
                if (ready) {
                    tts?.language = Locale.getDefault()
                    tts?.setSpeechRate(speechRate)
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) {
                            chunkIndex++
                            if (chunkIndex < chunks.size && isSpeaking) {
                                speakCurrentChunk()
                            } else {
                                isSpeaking = false
                                stateListener?.invoke(false)
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            isSpeaking = false
                            stateListener?.invoke(false)
                        }
                    })
                    isSpeaking = true
                    stateListener?.invoke(true)
                    speakCurrentChunk()
                }
            }
        } else if (ready) {
            tts?.setSpeechRate(speechRate)
            isSpeaking = true
            stateListener?.invoke(true)
            speakCurrentChunk()
        }
    }

    private fun speakCurrentChunk() {
        val chunk = chunks.getOrNull(chunkIndex) ?: return
        tts?.speak(chunk, TextToSpeech.QUEUE_FLUSH, null, "tv_tts_$chunkIndex")
    }

    fun setRate(rate: Float) {
        speechRate = rate
        tts?.setSpeechRate(rate)
    }

    fun stop() {
        isSpeaking = false
        tts?.stop()
        stateListener?.invoke(false)
    }

    fun shutdown() {
        isSpeaking = false
        tts?.stop()
        tts?.shutdown()
        tts = null
        ready = false
    }

    private fun splitChunks(text: String, maxLen: Int): List<String> {
        if (text.length <= maxLen) return listOf(text)
        val result = mutableListOf<String>()
        var start = 0
        while (start < text.length) {
            var end = minOf(start + maxLen, text.length)
            if (end < text.length) {
                val period = text.lastIndexOf('.', end)
                if (period > start + maxLen / 2) end = period + 1
            }
            result.add(text.substring(start, end).trim())
            start = end
        }
        return result
    }
}
