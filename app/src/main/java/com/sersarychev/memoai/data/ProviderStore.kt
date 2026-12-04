package com.sersarychev.memoai.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class ProviderStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences
    val isSecure: Boolean

    init {
        val encrypted = runCatching { createEncryptedPrefs() }.getOrNull()
        isSecure = encrypted != null
        prefs = encrypted
            ?: appContext.getSharedPreferences("providers_fallback", Context.MODE_PRIVATE)
    }

    private fun createEncryptedPrefs(): SharedPreferences {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            appContext,
            "providers_secure",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun providers(): List<Provider> {
        val raw = runCatching { prefs.getString(KEY_PROVIDERS, null) }.getOrNull()
            ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                Provider(
                    id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                    name = o.optString("name", "DeepSeek"),
                    baseUrl = o.optString("baseUrl", "https://api.deepseek.com/v1"),
                    model = o.optString("model", "deepseek-chat"),
                    apiKey = o.optString("apiKey", "")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveProviders(list: List<Provider>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("baseUrl", p.baseUrl)
                    .put("model", p.model)
                    .put("apiKey", p.apiKey)
            )
        }
        runCatching {
            prefs.edit().putString(KEY_PROVIDERS, arr.toString()).apply()
        }
    }

    var activeProviderId: String?
        get() = runCatching { prefs.getString(KEY_ACTIVE, null) }.getOrNull()
        set(value) {
            runCatching {
                prefs.edit().putString(KEY_ACTIVE, value).apply()
            }
        }

    fun activeProvider(): Provider? {
        val list = providers()
        val active = list.firstOrNull { it.id == activeProviderId }
        return active ?: list.firstOrNull()
    }

    fun ensureDefault() {
        if (providers().isEmpty()) {
            val p = Provider()
            saveProviders(listOf(p))
            activeProviderId = p.id
        }
    }

    fun digestHour(): Int = runCatching { prefs.getInt(KEY_DIGEST_HOUR, 8) }.getOrDefault(8)

    fun digestMinute(): Int = runCatching { prefs.getInt(KEY_DIGEST_MINUTE, 0) }.getOrDefault(0)

    fun setDigestTime(hour: Int, minute: Int) {
        runCatching {
            prefs.edit()
                .putInt(KEY_DIGEST_HOUR, hour)
                .putInt(KEY_DIGEST_MINUTE, minute)
                .apply()
        }
    }

    fun ttsEnabled(): Boolean =
        runCatching { prefs.getBoolean(KEY_TTS, false) }.getOrDefault(false)

    fun setTtsEnabled(enabled: Boolean) {
        runCatching { prefs.edit().putBoolean(KEY_TTS, enabled).apply() }
    }

    fun ttsPitch(): Float =
        runCatching { prefs.getFloat(KEY_TTS_PITCH, 1.15f) }.getOrDefault(1.15f)

    fun setTtsPitch(value: Float) {
        runCatching {
            prefs.edit().putFloat(KEY_TTS_PITCH, value.coerceIn(0.8f, 1.5f)).apply()
        }
    }

    fun newsTopics(): Set<String> =
        runCatching { prefs.getStringSet(KEY_NEWS_TOPICS, DEFAULT_NEWS_TOPICS)?.toSet() }
            .getOrNull() ?: DEFAULT_NEWS_TOPICS

    fun setNewsTopics(ids: Set<String>) {
        runCatching { prefs.edit().putStringSet(KEY_NEWS_TOPICS, ids).apply() }
    }

    fun ttsProvider(): String =
        runCatching { prefs.getString(KEY_TTS_PROVIDER, "system") }.getOrNull() ?: "system"

    fun setTtsProvider(provider: String) {
        runCatching { prefs.edit().putString(KEY_TTS_PROVIDER, provider).apply() }
    }

    fun sileroSpeaker(): String =
        runCatching { prefs.getString(KEY_SILERO_SPEAKER, "baya") }.getOrNull() ?: "baya"

    fun setSileroSpeaker(speaker: String) {
        runCatching { prefs.edit().putString(KEY_SILERO_SPEAKER, speaker).apply() }
    }

    fun googleIcalUrl(): String =
        runCatching { prefs.getString(KEY_GOOGLE_ICAL, "") }.getOrNull().orEmpty()

    fun setGoogleIcalUrl(url: String) {
        runCatching { prefs.edit().putString(KEY_GOOGLE_ICAL, url.trim()).apply() }
    }

    companion object {
        private const val KEY_PROVIDERS = "providers_json"
        private const val KEY_ACTIVE = "active_provider"
        private const val KEY_DIGEST_HOUR = "digest_hour"
        private const val KEY_DIGEST_MINUTE = "digest_minute"
        private const val KEY_TTS = "tts_enabled"
        private const val KEY_TTS_PITCH = "tts_pitch"
        private const val KEY_NEWS_TOPICS = "news_topics"
        private const val KEY_TTS_PROVIDER = "tts_provider"
        private const val KEY_SILERO_SPEAKER = "silero_speaker"
        private const val KEY_GOOGLE_ICAL = "google_ical"
        private val DEFAULT_NEWS_TOPICS = setOf("technology", "business", "world")
    }
}
