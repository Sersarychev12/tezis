package com.sersarychev.memoai.net

import com.sersarychev.memoai.data.ChatMessage
import com.sersarychev.memoai.data.Provider
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

object LlmClient {
    private val JSON = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    fun chat(
        provider: Provider,
        messages: List<ChatMessage>,
        onDelta: ((String) -> Unit)? = null,
        temperature: Double = 0.6
    ): String {
        if (provider.apiKey.isBlank()) throw IOException("Не задан API-ключ")
        if (provider.model.isBlank()) throw IOException("Не задана модель")
        requireHttps(provider)

        val msgs = JSONArray()
        messages.forEach { m ->
            msgs.put(JSONObject().put("role", m.role).put("content", m.content))
        }
        val payload = JSONObject()
            .put("model", provider.model)
            .put("messages", msgs)
            .put("temperature", temperature)
            .put("stream", onDelta != null)

        val request = Request.Builder()
            .url(chatUrl(provider.baseUrl))
            .addHeader("Authorization", "Bearer ${provider.apiKey}")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON))
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body ?: throw IOException("Пустой ответ сервера")
            if (!response.isSuccessful) {
                throw IOException(httpError(response.code, body.string()))
            }
            if (onDelta == null) {
                return parseFull(body.string())
            }
            return parseStream(body.source(), onDelta)
        }
    }

    fun json(provider: Provider, system: String, user: String): String {
        val messages = listOf(
            ChatMessage(role = "system", content = system),
            ChatMessage(role = "user", content = user)
        )
        val raw = chat(provider, messages, onDelta = null, temperature = 0.0)
        return extractJson(raw)
    }

    private fun extractJson(raw: String): String {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        return if (start >= 0 && end > start) raw.substring(start, end + 1) else raw.trim()
    }

    fun test(provider: Provider): String {
        if (provider.apiKey.isBlank()) throw IOException("Не задан API-ключ")
        requireHttps(provider)
        val request = Request.Builder()
            .url(modelsUrl(provider.baseUrl))
            .addHeader("Authorization", "Bearer ${provider.apiKey}")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException(httpError(response.code, body))
            }
            val data = runCatching { JSONObject(body).optJSONArray("data") }.getOrNull()
            return "OK, моделей: ${data?.length() ?: 0}"
        }
    }

    private fun parseFull(text: String): String {
        val obj = JSONObject(text)
        val choices = obj.optJSONArray("choices")
            ?: throw IOException("В ответе нет choices: ${text.take(300)}")
        if (choices.length() == 0) throw IOException("Пустой ответ модели")
        val message = choices.getJSONObject(0).optJSONObject("message")
        return message?.optString("content").orEmpty()
    }

    private fun parseStream(
        source: okio.BufferedSource,
        onDelta: (String) -> Unit
    ): String {
        val sb = StringBuilder()
        var sawSse = false
        while (true) {
            val line = source.readUtf8Line() ?: break
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue

            if (!trimmed.startsWith("data:")) {
                if (!sawSse && trimmed.startsWith("{")) {
                    // Provider ignored stream=true and returned a normal JSON body.
                    val full = sb.toString() + trimmed
                    if (full.trimEnd().endsWith("}")) {
                        return parseFull(full)
                    }
                    sb.append(trimmed)
                }
                continue
            }

            sawSse = true
            val data = trimmed.removePrefix("data:").trim()
            if (data == "[DONE]") break
            val delta = runCatching {
                val obj = JSONObject(data)
                val choice = obj.optJSONArray("choices")?.optJSONObject(0)
                choice?.optJSONObject("delta")?.optString("content").orEmpty()
            }.getOrDefault("")
            if (delta.isNotEmpty()) {
                sb.append(delta)
                onDelta(delta)
            }
        }
        return sb.toString()
    }

    private fun chatUrl(baseUrl: String): String {
        val b = baseUrl.trim().trimEnd('/')
        return when {
            b.endsWith("/chat/completions") -> b
            b.endsWith("/v1") || b.endsWith("/api") -> "$b/chat/completions"
            else -> "$b/v1/chat/completions"
        }
    }

    private fun modelsUrl(baseUrl: String): String {
        val b = baseUrl.trim().trimEnd('/')
        return when {
            b.endsWith("/chat/completions") -> b.removeSuffix("/chat/completions") + "/models"
            b.endsWith("/v1") || b.endsWith("/api") -> "$b/models"
            else -> "$b/v1/models"
        }
    }

    private fun requireHttps(provider: Provider) {
        if (!provider.baseUrl.trim().startsWith("https://", ignoreCase = true)) {
            throw IOException(
                "Разрешён только https://. Для локального WebUI используйте HTTPS-адрес."
            )
        }
    }

    private fun httpError(code: Int, raw: String): String = when {
        code == 401 || code == 403 ->
            "Неверный API-ключ или нет доступа к модели (HTTP $code)."

        code == 429 ->
            "Слишком много запросов (HTTP 429). Попробуйте позже."

        code in 500..599 ->
            "Провайдер временно недоступен (HTTP $code)."

        else -> "HTTP $code: ${errorMessage(raw)}"
    }

    private fun errorMessage(raw: String): String {
        val text = raw.trim()
        return runCatching {
            val obj = JSONObject(text)
            obj.optJSONObject("error")?.optString("message")
                ?: obj.optString("detail")
                ?: obj.optString("message")
                ?: text.take(300)
        }.getOrDefault(text.take(300)).ifBlank { "неизвестная ошибка" }
    }
}
