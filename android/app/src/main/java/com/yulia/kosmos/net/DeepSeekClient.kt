package com.yulia.kosmos.net

import com.yulia.kosmos.util.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** One line of a Kosmos response: either plain speech, or a logged action
 *  ("> открываю Telegram") shown in the terminal-style log in chat. */
data class CosmosLine(val text: String, val isAction: Boolean)

data class CosmosResponse(val lines: List<CosmosLine>)

/** Talks to the DeepSeek API — or, while [Prefs.mockMode] is on, fabricates a
 *  canned response so the whole app can be built and tested before a real
 *  API key exists. Turn mockMode off in Settings once a key is set. */
class DeepSeekClient(private val prefs: Prefs) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun send(command: String): Result<CosmosResponse> = withContext(Dispatchers.IO) {
        if (prefs.mockMode || prefs.apiKey.isNullOrBlank()) {
            return@withContext Result.success(mockResponse(command))
        }
        try {
            val request = Request.Builder()
                .url("https://api.deepseek.com/chat/completions")
                .addHeader("Authorization", "Bearer ${prefs.apiKey}")
                .addHeader("Content-Type", "application/json")
                .post(buildRequestJson(command).toRequestBody("application/json".toMediaType()))
                .build()

            http.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("DeepSeek HTTP ${resp.code}"))
                }
                Result.success(parseModelReply(resp.body?.string().orEmpty()))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun buildRequestJson(command: String): String {
        // The real action-executor in CosmosAccessibilityService reads lines
        // starting with "> " out of the reply as steps to perform on-device.
        val systemPrompt =
            "Ты — kosmoc, голосовой ассистент на планшете пользователя. Отвечай кратко. " +
            "Если нужно выполнить действие на устройстве (открыть приложение, напечатать " +
            "текст, нажать элемент), опиши каждый шаг отдельной строкой, начиная с \"> \"."
        return "{" +
            "\"model\":\"deepseek-chat\"," +
            "\"messages\":[" +
            "{\"role\":\"system\",\"content\":${esc(systemPrompt)}}," +
            "{\"role\":\"user\",\"content\":${esc(command)}}" +
            "]}"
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

    private fun parseModelReply(raw: String): CosmosResponse {
        val content = try {
            val root = json.parseToJsonElement(raw).jsonObject
            val first = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
            val message = first?.get("message")?.jsonObject
            message?.get("content")?.jsonPrimitive?.content ?: raw
        } catch (e: Exception) {
            raw
        }
        return textToLines(content)
    }

    private fun textToLines(content: String): CosmosResponse {
        val lines = content.lines().filter { it.isNotBlank() }.map { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith(">")) {
                CosmosLine(trimmed.removePrefix(">").trim(), isAction = true)
            } else {
                CosmosLine(trimmed, isAction = false)
            }
        }
        return CosmosResponse(lines.ifEmpty { listOf(CosmosLine(content, isAction = false)) })
    }

    /** Fake reply used until a real API key is wired in — mirrors the design
     *  mockup's "write to Dima" example so the action-log UI can be tested
     *  without spending any real tokens. */
    private fun mockResponse(command: String): CosmosResponse {
        val lower = command.lowercase()
        return when {
            listOf("напиши", "telegram", "телеграм").any { it in lower } -> CosmosResponse(
                listOf(
                    CosmosLine("открываю Telegram", isAction = true),
                    CosmosLine("нахожу нужный чат", isAction = true),
                    CosmosLine("отправляю сообщение", isAction = true),
                    CosmosLine("Готово, сообщение отправлено.", isAction = false)
                )
            )
            listOf("найди", "google", "гугл").any { it in lower } -> CosmosResponse(
                listOf(
                    CosmosLine("открываю Google", isAction = true),
                    CosmosLine("ввожу запрос: $command", isAction = true),
                    CosmosLine("Готово, результаты на экране.", isAction = false)
                )
            )
            else -> CosmosResponse(
                listOf(CosmosLine("(заглушка) Ты сказал: \"$command\"", isAction = false))
            )
        }
    }
}
