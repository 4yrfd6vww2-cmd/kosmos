package com.yulia.kosmos.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Log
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

    private const val TAG = "ActionExecutor"
    private const val TELEGRAM_PACKAGE = "org.telegram.messenger"
    private const val YOUTUBE_PACKAGE = "com.google.android.youtube"

    fun execute(context: Context, prefs: Prefs, originalCommand: String, actionLine: String) {
        val line = actionLine.lowercase()
        when {
            // Named, multi-step flows stay first and as-is — they're more
            // reliable than the generic path below for the things she uses
            // most (sending a Telegram message is more than one tap).
            "telegram" in line || "телеграм" in line -> handleTelegram(context, prefs, originalCommand, line)
            "google" in line || "гугл" in line -> handleGoogleSearch(context, originalCommand)
            "youtube" in line || "ютуб" in line -> handleYoutube(context, originalCommand)
            "настрой" in line -> openSettings(context)

            // App-agnostic controls — these are what let kosmoc work inside
            // any app, not just the ones above: tap something on screen by
            // its visible text, type into whatever's focused, go back/home,
            // or scroll. The model is told (system prompt) to quote the
            // exact on-screen text with « » or " " so extraction is exact
            // rather than a guess.
            "назад" in line || "вернись" in line -> {
                val service = CosmosAccessibilityService.instance
                if (service?.pressBack() != true && prefs.rootModeEnabled) {
                    RootShellExecutor.pressKeyEvent(KeyEvent.KEYCODE_BACK)
                }
            }
            "домой" in line || "главный экран" in line -> {
                CosmosAccessibilityService.instance?.pressHome()
            }
            "прокрути вниз" in line || "пролистай вниз" in line || "листни вниз" in line -> {
                CosmosAccessibilityService.instance?.scrollForward()
            }
            "прокрути вверх" in line || "пролистай вверх" in line || "листни вверх" in line -> {
                CosmosAccessibilityService.instance?.scrollBackward()
            }
            "нажми" in line || "нажата" in line || "тапни" in line || "выбери" in line -> {
                val target = extractTarget(line, listOf("нажми", "нажата", "тапни", "выбери"))
                if (target != null) {
                    val clicked = CosmosAccessibilityService.instance?.clickNodeWithText(target) == true
                    if (!clicked) Log.d(TAG, "Не нашёл на экране элемент: $target")
                }
            }
            "введи" in line || "напечатай" in line || "впиши" in line -> {
                val target = extractTarget(line, listOf("введи", "напечатай", "впиши"))
                if (target != null) {
                    val typed = CosmosAccessibilityService.instance?.typeIntoFocusedField(target) == true
                    if (!typed && prefs.rootModeEnabled) RootShellExecutor.typeText(target)
                }
            }
            "отправ" in line -> {
                // A generic "send" step with no app named yet this line —
                // try the send/confirm button on whatever's open.
                clickAnyOf(listOf("Отправить", "Send", "ОК", "OK"))
            }
            "открой" in line || "открыва" in line || "запусти" in line -> {
                // Nothing above matched a named flow — try to resolve
                // whatever app name is in the line against installed apps
                // instead of silently doing nothing (which looked like
                // kosmoc "pretending" to open something).
                handleGenericOpen(context, prefs, line)
            }
            else -> Log.d(TAG, "Нет обработчика для шага: $actionLine")
        }
    }

    /** Pulls the exact target text out of a step like '> нажми «Профиль»' —
     *  prefers quoted text (« » or " "), falls back to whatever follows the
     *  matched verb when the model didn't quote it. */
    private fun extractTarget(line: String, verbs: List<String>): String? {
        Regex("[\"«]([^\"»]{1,120})[\"»]").find(line)?.let {
            return it.groupValues[1].trim().takeIf { t -> t.isNotBlank() }
        }
        for (verb in verbs) {
            val idx = line.indexOf(verb)
            if (idx < 0) continue
            val rest = line.substring(idx + verb.length).trim(' ', ':', '"', '«', '»')
            if (rest.isNotBlank()) return rest
        }
        return null
    }

    private fun openSettings(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    /** Best-effort fallback for any "открой/запусти X" step that isn't one of
     *  the named flows above (Telegram/Google/YouTube/Settings): scans
     *  installed apps for one whose visible name appears in the line. Runs
     *  off the main thread — enumerating + labeling every installed app is
     *  slow enough on some devices to be felt as UI lag if done inline. */
    private fun handleGenericOpen(context: Context, prefs: Prefs, line: String) {
        Thread {
            runCatching {
                val pm = context.packageManager
                val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
                val match = apps.firstOrNull { appInfo ->
                    val label = pm.getApplicationLabel(appInfo).toString().lowercase()
                    label.length > 2 && label in line
                }
                if (match != null) {
                    openApp(context, prefs, match.packageName)
                } else {
                    Log.d(TAG, "Не нашёл установленное приложение для строки: $line")
                }
            }
        }.start()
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
