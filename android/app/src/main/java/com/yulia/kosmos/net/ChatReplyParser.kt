package com.yulia.kosmos.net

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Both DeepSeek and GigaChat speak the same OpenAI-shaped
 *  choices[0].message.content response, so the raw-JSON -> CosmosResponse
 *  step is shared instead of duplicated per provider. */
object ChatReplyParser {

    private val json = Json { ignoreUnknownKeys = true }

    fun parse(raw: String): CosmosResponse {
        val content = try {
            val root = json.parseToJsonElement(raw).jsonObject
            val first = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
            val message = first?.get("message")?.jsonObject
            message?.get("content")?.jsonPrimitive?.content ?: raw
        } catch (e: Exception) {
            raw
        }
        return toLines(content)
    }

    private fun toLines(content: String): CosmosResponse {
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
}
