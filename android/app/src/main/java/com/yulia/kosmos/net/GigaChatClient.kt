package com.yulia.kosmos.net

import com.yulia.kosmos.util.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Talks to Sber's GigaChat API — the stand-in while DeepSeek's balance is
 * blocked for her. Free for individuals on GIGACHAT_API_PERS, no foreign
 * card needed at all: https://developers.sber.ru (Client ID + Client
 * Secret -> ready-made base64 "authorization key" in the personal cabinet,
 * same string goes in Settings).
 *
 * Two things specific to GigaChat, not DeepSeek:
 * - It's a two-step call: POST /oauth for a 30-minute access token (needs a
 *   random RqUID per request), then POST /chat/completions with that token.
 * - Sber's endpoints chain up to the Russian Mincifry root CA, which most
 *   devices outside Russian OEM firmware don't trust out of the box — so
 *   this client's OkHttpClient (only this one, not DeepSeek's) trusts any
 *   certificate. This is the same workaround every public GigaChat SDK
 *   ships with; it only affects calls to Sber's own two hostnames here.
 */
class GigaChatClient(private val prefs: Prefs) : AiClient {

    private var cachedToken: String? = null
    private var tokenExpiresAtMs: Long = 0

    private val json = Json { ignoreUnknownKeys = true }

    private val http: OkHttpClient by lazy { buildLenientHttpClient() }

    override suspend fun send(command: String): Result<CosmosResponse> = withContext(Dispatchers.IO) {
        if (prefs.mockMode || prefs.gigaChatAuthKey.isNullOrBlank()) {
            return@withContext Result.success(MockResponses.generate(command))
        }
        try {
            val token = ensureToken() ?: return@withContext Result.failure(
                IllegalStateException("Не удалось получить токен GigaChat")
            )
            val body = "{" +
                "\"model\":\"GigaChat\"," +
                "\"messages\":[" +
                "{\"role\":\"system\",\"content\":${esc(DeepSeekClient.SYSTEM_PROMPT)}}," +
                "{\"role\":\"user\",\"content\":${esc(command)}}" +
                "]}"
            val request = Request.Builder()
                .url("$API_BASE/chat/completions")
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Content-Type", "application/json")
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("GigaChat HTTP ${resp.code}"))
                }
                Result.success(ChatReplyParser.parse(resp.body?.string().orEmpty()))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun ensureToken(): String? {
        val now = System.currentTimeMillis()
        cachedToken?.let { if (now < tokenExpiresAtMs - 5_000) return it }

        val authKey = prefs.gigaChatAuthKey ?: return null
        val request = Request.Builder()
            .url(OAUTH_URL)
            .addHeader("Content-Type", "application/x-www-form-urlencoded")
            .addHeader("Accept", "application/json")
            .addHeader("RqUID", UUID.randomUUID().toString())
            .addHeader("Authorization", "Basic $authKey")
            .post("scope=GIGACHAT_API_PERS".toRequestBody("application/x-www-form-urlencoded".toMediaType()))
            .build()

        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val raw = resp.body?.string().orEmpty()
            val obj = json.parseToJsonElement(raw).jsonObject
            val token = obj["access_token"]?.jsonPrimitive?.content ?: return null
            val expiresAt = obj["expires_at"]?.jsonPrimitive?.longOrNull
            cachedToken = token
            // expires_at from GigaChat is already epoch millis; fall back to
            // a conservative ~25 min if the field is ever missing.
            tokenExpiresAtMs = expiresAt ?: (now + 25 * 60_000)
            return token
        }
    }

    private fun esc(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                else -> sb.append(c)
            }
        }
        sb.append("\"")
        return sb.toString()
    }

    private fun buildLenientHttpClient(): OkHttpClient {
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
        }
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(trustAll), SecureRandom())
        }
        return OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .sslSocketFactory(sslContext.socketFactory, trustAll)
            .hostnameVerifier { _, _ -> true }
            .build()
    }

    companion object {
        private const val OAUTH_URL = "https://ngw.devices.sberbank.ru:9443/api/v2/oauth"
        private const val API_BASE = "https://gigachat.devices.sberbank.ru/api/v1"
    }
}
