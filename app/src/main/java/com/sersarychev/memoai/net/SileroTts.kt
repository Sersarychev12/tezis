package com.sersarychev.memoai.net

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

object SileroTts {
    private const val URL = "https://185.149.145.82:3001/tts"
    private const val TOKEN = "0909d559e9ad41eca3b4cd4b6a63bbeb"
    private val JSON = "application/json; charset=utf-8".toMediaType()

    @Volatile
    private var player: MediaPlayer? = null

    suspend fun speak(context: Context, text: String, speaker: String): String? {
        val bytes = withContext(Dispatchers.IO) {
            runCatching { synthesize(context, text, speaker) }.getOrNull()
        } ?: return "Silero недоступен"
        withContext(Dispatchers.Main) {
            play(context, bytes)
        }
        return null
    }

    private fun synthesize(context: Context, text: String, speaker: String): ByteArray {
        val payload = JSONObject()
            .put("text", text.take(600))
            .put("speaker", speaker)
        val request = Request.Builder()
            .url(URL)
            .header("X-TTS-Token", TOKEN)
            .post(payload.toString().toRequestBody(JSON))
            .build()
        return client(context).newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            response.body?.bytes() ?: error("empty body")
        }
    }

    private fun client(context: Context): OkHttpClient {
        val factory = CertificateFactory.getInstance("X.509")
        val certificate = context.resources.openRawResource(
            com.sersarychev.memoai.R.raw.owui
        ).use { factory.generateCertificate(it) }
        val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setCertificateEntry("owui", certificate)
        }
        val trustManagerFactory = TrustManagerFactory
            .getInstance(TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(keyStore) }
        val trustManager = trustManagerFactory.trustManagers
            .first { it is X509TrustManager } as X509TrustManager
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(trustManager), null)
        }
        return OkHttpClient.Builder()
            .sslSocketFactory(sslContext.socketFactory, trustManager)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build()
    }

    private fun play(context: Context, bytes: ByteArray) {
        val file = File.createTempFile("tts_", ".wav", context.cacheDir)
        file.writeBytes(bytes)
        player?.release()
        player = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            setDataSource(file.absolutePath)
            setOnCompletionListener {
                it.release()
                if (player === it) player = null
                file.delete()
            }
            prepare()
            start()
        }
    }
}
