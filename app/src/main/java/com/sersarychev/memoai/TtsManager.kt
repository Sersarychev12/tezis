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
            Log.d(TAG, "not ready yet, pending")
            return null
        }
        if (!languageOk) {
            Log.w(TAG, "language not available")
            return "Русский голос не установлен"
        }
        engine.setPitch(this.pitch)
        engine.setSpeechRate(this.rate)
        val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "memo")
        Log.d(TAG, "speak result=$result pitch=$pitch text=${text.take(40)}")
        return if (result == TextToSpeech.SUCCESS) null else "Ошибка синтеза речи"
    }

    fun status(context: Context): String {
        val engine = ensureEngine(context)
        if (engine == null) return "Движок не найден"
        val engines = runCatching { engine.getEngines() }
            .getOrNull()
            ?.joinToString { it.name }
        Log.d(TAG, "engines=$engines ready=$ready lang=$languageOk")
        return when {
            !ready -> "Инициализация..."
            !languageOk -> "Русский голос не найден"
            else -> "OK"
        }
    }

    private fun ensureEngine(context: Context): TextToSpeech? {
        tts?.let { return it }
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            Log.d(TAG, "init status=$status")
            if (ready) {
                val result = engine?.setLanguage(Locale("ru", "RU"))
                languageOk = result != TextToSpeech.LANG_MISSING_DATA &&
                    result != TextToSpeech.LANG_NOT_SUPPORTED
                Log.d(TAG, "setLanguage=$result languageOk=$languageOk")
                engine?.setPitch(pitch)
                engine?.setSpeechRate(rate)
                pending?.let {
                    if (languageOk) {
                        engine?.speak(it, TextToSpeech.QUEUE_FLUSH, null, "memo")
                    }
                }
                pending = null
            }
        }
        tts = engine
        return engine
    }
}
