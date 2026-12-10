package com.yulia.kosmos.core

import android.content.Context
import com.yulia.kosmos.net.AiClient
import com.yulia.kosmos.net.CosmosLine
import com.yulia.kosmos.net.DeepSeekClient
import com.yulia.kosmos.net.GigaChatClient
import com.yulia.kosmos.ui.bubble.BubbleState
import com.yulia.kosmos.util.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * The single source of truth for the bubble's state and chat log, shared by
 * the floating overlay, the voice wake-word path and the in-app chat screen —
 * so tap, voice and in-app all drive the exact same icon→listening→chat flow
 * and the same conversation, per Yulia's requirement that the chat stays
 * reachable from inside the app even when the floating icon is hidden.
 */
object CosmosController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var appContext: Context
    private lateinit var prefs: Prefs
    private lateinit var deepSeekClient: DeepSeekClient
    private lateinit var gigaChatClient: GigaChatClient
    private var initialized = false

    /** Picked fresh on every send so a Settings change (switching provider,
     *  pasting a key) takes effect on the very next message. */
    private fun currentClient(): AiClient =
        if (prefs.provider == Prefs.PROVIDER_GIGACHAT) gigaChatClient else deepSeekClient

    val state: MutableStateFlow<BubbleState> = MutableStateFlow(BubbleState.COLLAPSED)
    val messages: MutableStateFlow<List<CosmosLine>> = MutableStateFlow(emptyList())
    val listeningError: MutableStateFlow<String?> = MutableStateFlow(null)

    fun init(context: Context) {
        if (initialized) return
        appContext = context.applicationContext
        prefs = Prefs(appContext)
        deepSeekClient = DeepSeekClient(prefs)
        gigaChatClient = GigaChatClient(prefs)
        initialized = true
    }

    /** Tap on the bubble, or "Космос, сюда" heard, or the in-app "Открыть чат"
     *  entry — all three call this and get the same animated listening→chat
     *  sequence. [spokenCommand] is non-null only for the voice path, where
     *  the wake-word listener already captured the command that followed the
     *  phrase; otherwise the listening state waits for typed input in chat. */
    fun requestOpen(spokenCommand: String? = null) {
        state.value = BubbleState.LISTENING
        if (spokenCommand != null) {
            scope.launch {
                kotlinx.coroutines.delay(650) // let the listening animation play briefly
                state.value = BubbleState.CHAT
                send(spokenCommand)
            }
        } else {
            scope.launch {
                kotlinx.coroutines.delay(650)
                state.value = BubbleState.CHAT
            }
        }
    }

    fun collapse() {
        state.value = BubbleState.COLLAPSED
    }

    fun send(command: String) {
        if (!initialized) return
        messages.value = messages.value + CosmosLine(command, isAction = false)
        scope.launch {
            currentClient().send(command).fold(
                onSuccess = { response ->
                    messages.value = messages.value + response.lines
                    val actionLines = response.lines.filter { it.isAction }
                    if (actionLines.isNotEmpty()) {
                        // One background coroutine running the steps IN
                        // ORDER, not one coroutine per line — launching them
                        // independently (as a previous fix for ANRs did) let
                        // them race/interleave, e.g. "ищу чат" and "печатаю
                        // сообщение" firing before "открываю Telegram" had
                        // actually finished opening the app, so neither the
                        // chat nor the message field was there yet to find.
                        // A short delay between steps gives the just-opened
                        // app/chat time to actually render before the next
                        // accessibility search runs against it.
                        launch(Dispatchers.Default) {
                            for (line in actionLines) {
                                runCatching { ActionExecutor.execute(appContext, prefs, command, line.text) }
                                kotlinx.coroutines.delay(700)
                            }
                        }
                    }
                },
                onFailure = { e ->
                    messages.value = messages.value + CosmosLine(
                        "Ошибка связи с kosmoc: ${e.message ?: "неизвестная ошибка"}",
                        isAction = false
                    )
                }
            )
        }
    }
}
