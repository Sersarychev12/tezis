package com.sersarychev.memoai

import android.content.Context
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.Locale

object TtsManager {
    private const val TAG = "MemoTTS"
    private var tts: TextToSpeech? = null
    private var ready = false
    private var languageOk = false
    private var pending: String? = null
    private var pitch = 1.15f
    private var rate = 1.0f

    @Synchronized
    fun speak(
        context: Context,
        text: String,
        pitch: Float = 1.15f,
        rate: Float = 1.0f
    ): String? {
        this.pitch = pitch.coerceIn(0.5f, 2.0f)
        this.rate = rate.coerceIn(0.5f, 2.0f)
        val engine = ensureEngine(context)
        if (engine == null) {
            Log.w(TAG, "engine is null")
            return "TTS-движок не найден"
        }
        if (!ready) {
            pending = text
            return "Инициализация движка…"
        }
        if (!languageOk) {
            pending = null
            return "Русский голос не установлен"
        }
        engine.setPitch(this.pitch)
        engine.setSpeechRate(this.rate)
        val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "memo")
        return if (result == TextToSpeech.SUCCESS) null else "Ошибка синтеза речи"
    }

    @Synchronized
    private fun ensureEngine(context: Context): TextToSpeech? {
        tts?.let { return it }
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context.applicationContext) { status ->
            synchronized(this) {
                if (status == TextToSpeech.SUCCESS) {
                    ready = true
                    val result = engine?.setLanguage(Locale("ru", "RU"))
                    languageOk = result != TextToSpeech.LANG_MISSING_DATA &&
                        result != TextToSpeech.LANG_NOT_SUPPORTED
                    engine?.setPitch(pitch)
                    engine?.setSpeechRate(rate)
                    pending?.let {
                        if (languageOk) {
                            engine?.speak(it, TextToSpeech.QUEUE_FLUSH, null, "memo")
                        }
                    }
                    pending = null
                } else {
                    ready = false
                    languageOk = false
                    pending = null
                    runCatching { engine?.shutdown() }
                    tts = null
                    Log.w(TAG, "TTS init failed, will retry")
                }
            }
        }
        tts = engine
        return engine
    }
}
