package com.yulia.kosmos.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.KeyEvent
import com.yulia.kosmos.root.RootShellExecutor
import com.yulia.kosmos.service.CosmosAccessibilityService
import com.yulia.kosmos.util.Prefs
import java.net.URLEncoder

/**
 * Turns one "> " action line from kosmoc's reply into something that
 * actually happens on the tablet — this is what was missing before: the
 * chat log showed "> открываю Telegram" etc. as text, but nothing on
 * screen moved. Prefers CosmosAccessibilityService (no root needed); falls
 * back to [RootShellExecutor] only for the input-injection steps (tap/type)
 * when root mode is on and Accessibility didn't manage it — matching the
 * two-mode design (no-root does everything it can; root fills the gaps).
 *
 * This is heuristic, keyword-based parsing of free-text lines, not a
 * structured protocol — good enough for the three behaviours she described
 * (send a Telegram message, search Google, open YouTube) and a reasonable
 * base to extend once real usage shows what else comes up.
 */
object ActionExecutor {

    private const val TELEGRAM_PACKAGE = "org.telegram.messenger"
    private const val YOUTUBE_PACKAGE = "com.google.android.youtube"

    fun execute(context: Context, prefs: Prefs, originalCommand: String, actionLine: String) {
        val line = actionLine.lowercase()
        when {
            "telegram" in line || "телеграм" in line -> handleTelegram(context, prefs, originalCommand, line)
            "google" in line || "гугл" in line -> handleGoogleSearch(context, originalCommand)
            "youtube" in line || "ютуб" in line -> handleYoutube(context, originalCommand)
            "отправ" in line || "нажима" in line -> {
                // A generic "send"/"click" step with no app named yet this
                // line — try the send/confirm button on whatever's open.
                clickAnyOf(listOf("Отправить", "Send", "ОК", "OK"))
            }
        }
    }

    private fun handleTelegram(context: Context, prefs: Prefs, originalCommand: String, line: String) {
        when {
            "открыва" in line -> openApp(context, prefs, TELEGRAM_PACKAGE)
            "нахожу" in line || "чат" in line -> {
                extractRecipient(originalCommand)?.let { name ->
                    CosmosAccessibilityService.instance?.clickNodeWithText(name)
                }
            }
            "отправля" in line || "сообщение" in line -> {
                extractMessage(originalCommand)?.let { message ->
                    val typed = CosmosAccessibilityService.instance?.typeIntoFocusedField(message) == true
                    if (!typed && prefs.rootModeEnabled) RootShellExecutor.typeText(message)
                    val sent = clickAnyOf(listOf("Отправить", "Send"))
                    if (!sent && prefs.rootModeEnabled) RootShellExecutor.pressKeyEvent(KeyEvent.KEYCODE_ENTER)
                }
            }
        }
    }

    private fun handleGoogleSearch(context: Context, originalCommand: String) {
        val query = extractSearchQuery(originalCommand) ?: return
        val url = "https://www.google.com/search?q=" + URLEncoder.encode(query, "UTF-8")
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    private fun handleYoutube(context: Context, originalCommand: String) {
        val opened = CosmosAccessibilityService.instance?.openApp(YOUTUBE_PACKAGE) == true
        if (!opened) {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    private fun openApp(context: Context, prefs: Prefs, packageName: String) {
        val opened = CosmosAccessibilityService.instance?.openApp(packageName) == true
        if (!opened && prefs.rootModeEnabled) {
            RootShellExecutor.launchApp(packageName)
        }
    }

    private fun clickAnyOf(labels: List<String>): Boolean {
        val service = CosmosAccessibilityService.instance ?: return false
        return labels.any { service.clickNodeWithText(it) }
    }

    /** "Напиши Диме: во сколько придёшь?" -> "Диме". Best-effort only. */
    private fun extractRecipient(command: String): String? {
        val afterVerb = Regex("(?i)напиши\\s+(.+?)[:,]").find(command)?.groupValues?.get(1)
        return afterVerb?.trim()?.takeIf { it.isNotBlank() }
    }

    /** "Напиши Диме: во сколько придёшь?" -> "во сколько придёшь?". */
    private fun extractMessage(command: String): String? {
        val idx = command.indexOfFirst { it == ':' }
        return if (idx >= 0) command.substring(idx + 1).trim().takeIf { it.isNotBlank() } else null
    }

    /** "найди в Google информацию о..." -> "информацию о...". */
    private fun extractSearchQuery(command: String): String? {
        val match = Regex("(?i)найди\\s+(?:в\\s+(?:google|гугл(?:е)?)\\s+)?(.+)").find(command)
        return match?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() } ?: command
    }
}
