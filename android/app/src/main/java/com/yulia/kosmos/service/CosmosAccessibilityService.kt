package com.yulia.kosmos.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * No-root device-control surface: everything Kosmos can do without root goes
 * through here — open an app, find an on-screen element by its visible text
 * and tap it, or type text into whatever currently has focus. This is what
 * lets the no-root mode "squeeze out everything possible" (her words) before
 * root-mode's shell/db fallbacks kick in for apps that resist Accessibility.
 */
class CosmosAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile var instance: CosmosAccessibilityService? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Reserved for future use (e.g. reacting to incoming-notification events).
    }

    override fun onInterrupt() {}

    /** Launches an app by package name via its normal launch intent. */
    fun openApp(packageName: String): Boolean {
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
        return true
    }

    /** Depth-first search of the current window(s) for a node whose text or
     *  content description contains [text], then performs a click on it. */
    fun clickNodeWithText(text: String): Boolean {
        for (window in windows) {
            val root = window.root ?: continue
            val match = findNodeByText(root, text)
            if (match != null) {
                val clicked = match.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (clicked) return true
            }
        }
        return false
    }

    /** Types [text] into whichever editable field is currently focused. */
    fun typeIntoFocusedField(text: String): Boolean {
        val focused = findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        val args = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                text
            )
        }
        return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    /** The app-agnostic controls below are what let kosmoc drive *any* app,
     *  not just the ones with a named flow in ActionExecutor: go back, go
     *  home, or scroll whatever list/feed is currently on screen. */
    fun pressBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    fun pressHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

    fun scrollForward(): Boolean = scrollFirstScrollable(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)

    fun scrollBackward(): Boolean = scrollFirstScrollable(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)

    private fun scrollFirstScrollable(action: Int): Boolean {
        for (window in windows) {
            val root = window.root ?: continue
            val scrollable = findScrollableNode(root) ?: continue
            if (scrollable.performAction(action)) return true
        }
        return false
    }

    private fun findScrollableNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isScrollable) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findScrollableNode(child)
            if (found != null) return found
        }
        return null
    }

    private fun findNodeByText(node: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
        val nodeText = node.text?.toString().orEmpty()
        val nodeDesc = node.contentDescription?.toString().orEmpty()
        if (nodeText.contains(text, ignoreCase = true) || nodeDesc.contains(text, ignoreCase = true)) {
            return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findNodeByText(child, text)
            if (found != null) return found
        }
        return null
    }
}
