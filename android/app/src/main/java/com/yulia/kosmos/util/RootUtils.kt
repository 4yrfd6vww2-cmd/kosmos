package com.yulia.kosmos.util

import java.io.File

/** Detects whether the device currently has root access, to switch Kosmos between
 *  its no-root mode (Accessibility Service only) and its root mode (shell `input`,
 *  direct app-database access, LSPosed hooks). */
object RootUtils {

    private val knownSuPaths = listOf(
        "/system/bin/su", "/system/xbin/su", "/sbin/su",
        "/system/su", "/vendor/bin/su", "/su/bin/su"
    )

    fun isDeviceRooted(): Boolean {
        if (knownSuPaths.any { File(it).exists() }) return true
        return try {
            val process = Runtime.getRuntime().exec(arrayOf("which", "su"))
            val output = process.inputStream.bufferedReader().readText().trim()
            process.waitFor()
            output.isNotEmpty()
        } catch (e: Exception) {
            false
        }
    }
}
