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
    private val prefs: SharedPreferences = createPrefs()

    private fun createPrefs(): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appContext,
                "providers_secure",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (t: Throwable) {
            // Keystore is broken on some ROMs; keep the app usable, but the file
            // is then protected only by app sandboxing.
            appContext.getSharedPreferences("providers_fallback", Context.MODE_PRIVATE)
        }
    }

    fun providers(): List<Provider> {
        val raw = prefs.getString(KEY_PROVIDERS, null) ?: return emptyList()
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
        prefs.edit().putString(KEY_PROVIDERS, arr.toString()).apply()
    }

    var activeProviderId: String?
        get() = prefs.getString(KEY_ACTIVE, null)
        set(value) {
            prefs.edit().putString(KEY_ACTIVE, value).apply()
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

    fun digestHour(): Int = prefs.getInt(KEY_DIGEST_HOUR, 8)

    fun digestMinute(): Int = prefs.getInt(KEY_DIGEST_MINUTE, 0)

    fun setDigestTime(hour: Int, minute: Int) {
        prefs.edit()
            .putInt(KEY_DIGEST_HOUR, hour)
            .putInt(KEY_DIGEST_MINUTE, minute)
            .apply()
    }

    fun ttsEnabled(): Boolean = prefs.getBoolean(KEY_TTS, false)

    fun setTtsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TTS, enabled).apply()
    }

    fun ttsPitch(): Float = prefs.getFloat(KEY_TTS_PITCH, 1.15f)

    fun setTtsPitch(value: Float) {
        prefs.edit().putFloat(KEY_TTS_PITCH, value.coerceIn(0.8f, 1.5f)).apply()
    }

    companion object {
        private const val KEY_PROVIDERS = "providers_json"
        private const val KEY_ACTIVE = "active_provider"
        private const val KEY_DIGEST_HOUR = "digest_hour"
        private const val KEY_DIGEST_MINUTE = "digest_minute"
        private const val KEY_TTS = "tts_enabled"
        private const val KEY_TTS_PITCH = "tts_pitch"
    }
}
