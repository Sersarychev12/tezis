package com.sersarychev.memoai

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

object TtsManager {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null

    fun speak(context: Context, text: String) {
        val current = tts
        if (current == null) {
            pending = text
            tts = TextToSpeech(context.applicationContext) { status ->
                ready = status == TextToSpeech.SUCCESS
                if (ready) {
                    tts?.language = Locale("ru", "RU")
                    pending?.let {
                        tts?.speak(it, TextToSpeech.QUEUE_FLUSH, null, "memo")
                    }
                    pending = null
                }
            }
            return
        }
        if (ready) {
            current.language = Locale("ru", "RU")
            current.speak(text, TextToSpeech.QUEUE_FLUSH, null, "memo")
        }
    }
}
