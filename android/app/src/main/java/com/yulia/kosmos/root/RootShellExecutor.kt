package com.yulia.kosmos.root

import java.io.DataOutputStream

/**
 * Runs commands as root via `su -c`, for the cases Accessibility can't
 * reach: apps that block AccessibilityService input injection, or actions
 * that are just more reliable done straight through the shell.
 *
 * This is deliberately narrow — "input tap/text/keyevent" and "am start" —
 * because that is what's actually safe and general-purpose to drive blind
 * from text commands. It is NOT a replacement for the no-root Accessibility
 * path; CosmosAccessibilityService stays the default, and this only kicks
 * in when root mode is on in Settings and an action needs it.
 *
 * Two things explicitly NOT implemented here, to be upfront about it:
 * - Direct reads/writes of other apps' databases (e.g. Telegram's) — current
 *   Telegram versions keep that store encrypted, so a raw sqlite copy isn't
 *   usable without the app's own in-memory keys; this would need per-app
 *   reverse engineering, not a generic root helper.
 * - LSPosed/Zygisk hook modules — that's a separate Xposed module project
 *   (its own APK, loaded through LSPosed) rather than something this app's
 *   root shell calls into. Worth doing as its own follow-up once the
 *   shell + Accessibility combo proves not to be enough for some app.
 */
object RootShellExecutor {

    /** Runs [command] as root. Returns true if `su` accepted it (exit code 0). */
    fun run(command: String): Boolean = runAll(listOf(command))

    fun runAll(commands: List<String>): Boolean {
        return try {
            val process = ProcessBuilder("su").redirectErrorStream(true).start()
            DataOutputStream(process.outputStream).use { out ->
                commands.forEach { cmd ->
                    out.writeBytes("$cmd\n")
                    out.flush()
                }
                out.writeBytes("exit\n")
                out.flush()
            }
            process.waitFor() == 0
        } catch (e: Exception) {
            false
        }
    }

    fun tap(x: Int, y: Int): Boolean = run("input tap $x $y")

    /** Types [text] via the shell. Shell-escaped and spaces turned into
     *  %s the way `input text` expects. */
    fun typeText(text: String): Boolean {
        val escaped = text
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace(" ", "%s")
        return run("input text \"$escaped\"")
    }

    fun pressKeyEvent(keyCode: Int): Boolean = run("input keyevent $keyCode")

    fun launchApp(packageName: String): Boolean =
        run("monkey -p $packageName -c android.intent.category.LAUNCHER 1")
}
