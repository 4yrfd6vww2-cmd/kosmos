package com.yulia.kosmos.net

/** Fake replies shared by every AiClient while mock mode is on — same
 *  canned flows regardless of which real provider is selected underneath,
 *  so switching providers never changes what free testing looks like. */
object MockResponses {
    fun generate(command: String): CosmosResponse {
        val lower = command.lowercase()
        return when {
            listOf("напиши", "telegram", "телеграм").any { it in lower } -> {
                // Best-effort so mock mode exercises the same quoted format
                // real replies are now told to use, instead of the old
                // name-less canned lines that only ever worked by accident
                // (via a colon-only fallback that real phrasing rarely has).
                val name = Regex("(?i)напиши\\s+(\\S+)").find(command)?.groupValues?.get(1)
                    ?.trim(':', ',', '.', '!', '?') ?: "адресата"
                val rest = Regex("(?i)напиши\\s+\\S+[:,]?\\s*(.+)").find(command)?.groupValues?.get(1)
                    ?.trim()?.takeIf { it.isNotBlank() } ?: "сообщение"
                CosmosResponse(
                    listOf(
                        CosmosLine("открываю Telegram", isAction = true),
                        // "нажми"/"введи" are what actually dispatch — lines
                        // like the old "нахожу чат"/"отправляю сообщение"
                        // never matched anything (see ActionExecutor).
                        CosmosLine("нажми «$name»", isAction = true),
                        CosmosLine("введи «$rest»", isAction = true),
                        CosmosLine("нажми «Отправить»", isAction = true),
                        CosmosLine("Готово, сообщение отправлено.", isAction = false)
                    )
                )
            }
            listOf("найди", "google", "гугл").any { it in lower } -> {
                val query = Regex("(?i)найди\\s+(?:в\\s+(?:google|гугл(?:е)?)\\s+)?(.+)").find(command)
                    ?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() } ?: command
                CosmosResponse(
                    listOf(
                        CosmosLine("открываю Google", isAction = true),
                        CosmosLine("ищу «$query»", isAction = true),
                        CosmosLine("Готово, результаты на экране.", isAction = false)
                    )
                )
            }
            else -> CosmosResponse(
                listOf(CosmosLine("(заглушка) Ты сказал: \"$command\"", isAction = false))
            )
        }
    }
}
