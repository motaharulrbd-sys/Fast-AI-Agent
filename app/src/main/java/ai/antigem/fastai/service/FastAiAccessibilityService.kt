package ai.antigem.fastai.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Optional deeper phone control. The user enables this once in
 * Settings → Accessibility → Fast AI; after that Fast AI can, on the user's
 * spoken/typed command, read the foreground app's screen, tap a button by
 * its visible text, type into the focused field, scroll, and perform the
 * system Back / Home / Recents / Notifications actions.
 *
 * Nothing here runs on its own: every action is triggered by an explicit
 * user command parsed in PhoneCommandParser. No screen content is stored
 * or sent anywhere.
 */
class FastAiAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Event-driven behaviour is intentionally empty: actions happen only
        // on explicit user commands via the helpers below.
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    // --- Screen reading helpers -------------------------------------------

    private fun root(): AccessibilityNodeInfo? = try {
        rootInActiveWindow
    } catch (_: Exception) {
        null
    }

    /** All nodes in the active window, depth-first, capped to stay fast. */
    private fun allNodes(): List<AccessibilityNodeInfo> {
        val start = root() ?: return emptyList()
        val out = ArrayList<AccessibilityNodeInfo>()
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(start)
        while (stack.isNotEmpty() && out.size < MAX_NODES) {
            val node = stack.removeLast()
            out.add(node)
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { stack.addLast(it) }
            }
        }
        return out
    }

    private fun nodeLabel(node: AccessibilityNodeInfo): String =
        (node.text?.toString() ?: "") + " " + (node.contentDescription?.toString() ?: "")

    /** Finds a node whose visible text or content description contains any of [needles]. */
    fun findByText(needles: List<String>): AccessibilityNodeInfo? {
        val lowered = needles.map { it.lowercase() }
        // Exact-ish matches first, then substring matches.
        val nodes = allNodes()
        for (node in nodes) {
            val label = nodeLabel(node).trim().lowercase()
            if (label.isNotEmpty() && lowered.any { label == it }) return node
        }
        for (node in nodes) {
            val label = nodeLabel(node).lowercase()
            if (label.isNotBlank() && lowered.any { label.contains(it) }) return node
        }
        return null
    }

    /** Clicks [node] or its nearest clickable ancestor. */
    fun clickNode(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 8) {
            if (current.isClickable) {
                return try {
                    current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                } catch (_: Exception) {
                    false
                }
            }
            current = current.parent
            depth++
        }
        // Last resort: try the click on the node itself.
        return try {
            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        } catch (_: Exception) {
            false
        }
    }

    /** Finds a node by text/description and clicks it. */
    fun clickByText(needles: List<String>): Boolean {
        val node = findByText(needles) ?: return false
        return clickNode(node)
    }

    fun hasText(needles: List<String>): Boolean = findByText(needles) != null

    /** The currently focused editable field, or the first editable field on screen. */
    fun findEditable(): AccessibilityNodeInfo? {
        try {
            findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.let { focused ->
                if (focused.isEditable) return focused
            }
        } catch (_: Exception) {}
        return allNodes().firstOrNull { it.isEditable }
    }

    /** Types [text] into the focused (or first) editable field. */
    fun typeText(text: String): Boolean {
        val field = findEditable() ?: return false
        return try {
            field.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            val args = Bundle().apply {
                putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    text
                )
            }
            field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        } catch (_: Exception) {
            false
        }
    }

    /** Scrolls the first scrollable area forward (down) or backward (up). */
    fun scroll(forward: Boolean): Boolean {
        val action = if (forward) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        for (node in allNodes()) {
            if (node.isScrollable) {
                val ok = try {
                    node.performAction(action)
                } catch (_: Exception) {
                    false
                }
                if (ok) return true
            }
        }
        return false
    }

    fun globalBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun globalHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
    fun globalRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)
    fun globalNotifications(): Boolean = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
    fun globalQuickSettings(): Boolean = performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)

    companion object {
        private const val MAX_NODES = 600

        @Volatile
        var instance: FastAiAccessibilityService? = null
            private set

        /** True when the user has switched Fast AI on in Accessibility settings. */
        fun isEnabled(context: Context): Boolean {
            return try {
                val expected = ComponentName(context, FastAiAccessibilityService::class.java)
                    .flattenToString()
                val enabled = Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                ) ?: return false
                enabled.split(':').any { it.equals(expected, ignoreCase = true) }
            } catch (_: Exception) {
                false
            }
        }
    }
}
