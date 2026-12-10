package com.yulia.kosmos.net

/** Common interface so CosmosController can switch between DeepSeek and
 *  GigaChat (or whatever comes next) by swapping one object, without
 *  touching the bubble, voice capture or action-execution code at all. */
interface AiClient {
    suspend fun send(command: String): Result<CosmosResponse>
}
