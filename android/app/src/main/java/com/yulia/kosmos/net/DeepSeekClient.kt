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
                    "Отвечай кратко и по-русски.\n\n" +
                    "Ты умеешь управлять ЛЮБЫМ установленным приложением, не только Telegram/Google/" +
                    "YouTube — через эти шаги-команды, каждая отдельной строкой, начиная с \"> \":\n" +
                    "- \"> открой <название приложения>\" — открывает любое установленное приложение " +
                    "по названию (для Telegram/YouTube/системных настроек есть отдельные готовые пути, " +
                    "для остальных — ищет установленное приложение с таким названием).\n" +
                    "- \"> нажми «<текст элемента>»\" — находит на экране кнопку/элемент с ТОЧНО таким " +
                    "видимым текстом и нажимает на него. Текст элемента всегда бери в кавычки « » и " +
                    "пиши его ровно так, как он должен выглядеть на экране.\n" +
                    "- \"> введи «<текст>»\" — печатает текст в то поле ввода, которое сейчас в фокусе.\n" +
                    "- \"> назад\" — кнопка \"назад\"; \"> домой\" — на главный экран.\n" +
                    "- \"> прокрути вниз\" / \"> прокрути вверх\" — пролистать список/ленту на экране.\n" +
                    "- \"> найди в Google «<запрос>»\" и \"> найди на YouTube «<запрос>»\" — ОБЯЗАТЕЛЬНО " +
                    "одной строкой целиком, если нужно что-то найти в Google или на YouTube. НЕ разбивай " +
                    "такой поиск на отдельные шаги \"открой\" -> \"введи\" -> \"нажми\": сразу после " +
                    "открытия приложения поле поиска ещё не в фокусе (нужно сначала нажать на лупу), " +
                    "поэтому \"введи\" в этом случае печатает в никуда и поиск не происходит.\n" +
                    "- Отправка сообщения в Telegram — всегда ровно эти 4 строки по порядку, и КАЖДАЯ " +
                    "строка кроме первой должна использовать слова \"нажми\"/\"введи\" из списка выше, " +
                    "а не свои слова вроде \"нахожу\"/\"отправляю\" — такие строки не распознаются и " +
                    "ничего не сделают: \"> открой Telegram\", \"> нажми «<имя получателя>»\" (находит " +
                    "чат с этим именем в списке чатов), \"> введи «<текст сообщения>»\", \"> нажми " +
                    "«Отправить»\". Имя получателя и текст сообщения всегда бери в кавычки « », даже " +
                    "если в самой просьбе пользователя не было двоеточия или запятой перед текстом — " +
                    "просто возьми в кавычки то, что по смыслу является именем и то, что является " +
                    "текстом сообщения.\n\n" +
                    "Для сложной задачи в незнакомом приложении распиши несколько таких шагов подряд " +
                    "(открой приложение -> нажми нужный пункт -> введи текст -> нажми «Отправить» и т.д.), " +
                    "а не придумывай действие одной строкой без разбивки. Если после разумного числа " +
                    "шагов не уверен, что получится — всё равно опиши шаги, часть из них может сработать, " +
                    "а kosmoc доложит, если какой-то элемент не найден. Не описывай шаг строкой \"> \", если " +
                    "на самом деле он не из списка выше и не сводится к нему — для такого честно скажи " +
                    "обычным текстом, что не можешь это сделать. На вопросы, не требующие действия (про " +
                    "устройство, время, что угодно ещё) — отвечай обычным текстом, без \"> \"."
            }
    }
}
