package com.example.axiom.services

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.*

class VoiceAlertService(private val context: Context) {
    private var tts: TextToSpeech? = null
    private var isInitialized = false
    
    init {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val result = tts?.setLanguage(Locale.US)
                isInitialized = result != TextToSpeech.LANG_MISSING_DATA && 
                               result != TextToSpeech.LANG_NOT_SUPPORTED
            }
        }
    }
    
    fun speak(message: String, priority: Int = TextToSpeech.QUEUE_ADD) {
        if (isInitialized) {
            tts?.speak(message, priority, null, UUID.randomUUID().toString())
        }
    }
    
    fun speakUrgent(message: String) {
        if (isInitialized) {
            // Flush queue and speak immediately for urgent alerts
            tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
        }
    }
    
    fun setOnCompleteListener(onComplete: () -> Unit) {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                onComplete()
            }
            override fun onError(utteranceId: String?) {}
        })
    }
    
    fun stop() {
        tts?.stop()
    }
    
    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
    }
}
