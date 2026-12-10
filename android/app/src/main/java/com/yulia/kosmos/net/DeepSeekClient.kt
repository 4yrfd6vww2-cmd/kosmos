package com.yulia.kosmos.net

import android.os.Build
import com.yulia.kosmos.util.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
class DeepSeekClient(private val prefs: Prefs) : AiClient {

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    override suspend fun send(command: String): Result<CosmosResponse> = withContext(Dispatchers.IO) {
        if (prefs.mockMode || prefs.apiKey.isNullOrBlank()) {
            return@withContext Result.success(MockResponses.generate(command))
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
                Result.success(ChatReplyParser.parse(resp.body?.string().orEmpty()))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun buildRequestJson(command: String): String = "{" +
        "\"model\":\"deepseek-chat\"," +
        "\"messages\":[" +
        "{\"role\":\"system\",\"content\":${esc(SYSTEM_PROMPT)}}," +
        "{\"role\":\"user\",\"content\":${esc(command)}}" +
        "]}"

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

    companion object {
        // Build.* fields are static, so this is cheap to compute per call —
        // no Context needed. Included so kosmoc can actually answer "какое у
        // меня устройство" in plain text instead of claiming it can't find
        // out (it had no device info at all before this).
        val SYSTEM_PROMPT: String
            get() {
                val device = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}"
                return "Ты — kosmoc, голосовой ассистент на устройстве пользователя ($device). " +
                    "Отвечай кратко и по-русски. " +
                    "Сейчас реально выполняются только эти шаги: открыть Telegram и отправить в нём " +
                    "сообщение, найти запрос в Google, открыть YouTube, открыть системные настройки, " +
                    "открыть установленное приложение по названию. Для них опиши каждый шаг отдельной " +
                    "строкой, начиная с \"> \". Если просят что-то другое, чего нет в этом списке — " +
                    "не описывай это как действие со строкой \"> \", а прямо скажи обычным текстом, что " +
                    "это пока не реализовано. На вопросы, не требующие действия (про устройство, время, " +
                    "что угодно ещё) — отвечай обычным текстом, без \"> \"."
            }
    }
}
