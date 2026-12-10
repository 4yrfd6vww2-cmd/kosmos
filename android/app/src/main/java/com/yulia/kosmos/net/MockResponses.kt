package com.yulia.kosmos.net

/** Fake replies shared by every AiClient while mock mode is on — same
 *  canned flows regardless of which real provider is selected underneath,
 *  so switching providers never changes what free testing looks like. */
object MockResponses {
    fun generate(command: String): CosmosResponse {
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
