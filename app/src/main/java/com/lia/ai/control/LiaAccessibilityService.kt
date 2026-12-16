package com.lia.ai.control

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * User-enabled AccessibilityService. It does nothing on its own: actions run only when
 * the app calls them after the user approved the action in the LIA AI interface.
 * The user must enable it manually in Android Settings > Accessibility.
 */
class LiaAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { /* passive; we read on demand */ }

    override fun onInterrupt() {}

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    // ---------- Gestures ----------

    private fun screenSize(): Pair<Int, Int> {
        val m = resources.displayMetrics
        return m.widthPixels to m.heightPixels
    }

    fun tap(x: Float, y: Float): Boolean = gesture(x, y, x, y, 60)

    fun longPress(x: Float, y: Float): Boolean = gesture(x, y, x, y, 900)

    /** direction: "up", "down", "left", "right" — the direction the *content* moves for scroll, finger for swipe. */
    fun swipe(direction: String): Boolean {
        val (w, h) = screenSize()
        val cx = w / 2f
        val cy = h / 2f
        return when (direction) {
            "left" -> gesture(w * 0.8f, cy, w * 0.2f, cy, 300)
            "right" -> gesture(w * 0.2f, cy, w * 0.8f, cy, 300)
            "up" -> gesture(cx, h * 0.75f, cx, h * 0.25f, 350)
            "down" -> gesture(cx, h * 0.25f, cx, h * 0.75f, 350)
            else -> false
        }
    }

    /** Scroll the page down (reveal content below) or up. */
    fun scroll(down: Boolean): Boolean {
        val node = findScrollable(rootInActiveWindow)
        val action = if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        if (node != null && node.performAction(action)) return true
        return swipe(if (down) "up" else "down")
    }

    private fun findScrollable(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (n == null) return null
        if (n.isScrollable) return n
        for (i in 0 until n.childCount) findScrollable(n.getChild(i))?.let { return it }
        return null
    }

    private fun gesture(x1: Float, y1: Float, x2: Float, y2: Float, duration: Long): Boolean {
        val path = Path().apply {
            moveTo(x1, y1)
            if (x1 != x2 || y1 != y2) lineTo(x2, y2)
        }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, duration))
            .build()
        return dispatchGesture(g, null, null)
    }

    fun back(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun home(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
    fun recents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)

    /** Clicks the first visible element whose text or content description contains [label]. */
    fun clickByText(label: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = findByLabel(root, label.lowercase()) ?: return false
        var n: AccessibilityNodeInfo? = target
        while (n != null) {
            if (n.isClickable && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            n = n.parent
        }
        val r = Rect()
        target.getBoundsInScreen(r)
        return tap(r.exactCenterX(), r.exactCenterY())
    }

    private fun findByLabel(n: AccessibilityNodeInfo, label: String): AccessibilityNodeInfo? {
        if (!n.isPassword && n.isVisibleToUser) {
            val t = n.text?.toString()?.lowercase().orEmpty()
            val d = n.contentDescription?.toString()?.lowercase().orEmpty()
            if (t.contains(label) || d.contains(label)) return n
        }
        for (i in 0 until n.childCount) {
            val c = n.getChild(i) ?: continue
            findByLabel(c, label)?.let { return it }
        }
        return null
    }

    // ---------- Reading the screen ----------

    /** Returns visible on-screen text and interactive elements. Password fields are never read. */
    fun describeScreen(maxChars: Int = 6000): String {
        val root = rootInActiveWindow ?: return "I can't read the current screen (no accessible window)."
        val sb = StringBuilder()
        sb.append("App: ").append(root.packageName ?: "unknown").append('\n')
        val buttons = mutableListOf<String>()
        collect(root, sb, buttons)
        if (buttons.isNotEmpty()) {
            sb.append("\nTappable elements:\n")
            buttons.distinct().take(60).forEach { sb.append("- ").append(it).append('\n') }
        }
        return sb.toString().take(maxChars)
    }

    private fun collect(n: AccessibilityNodeInfo, sb: StringBuilder, buttons: MutableList<String>) {
        if (n.isPassword || !n.isVisibleToUser) return
        val text = n.text?.toString()?.trim().orEmpty()
        val desc = n.contentDescription?.toString()?.trim().orEmpty()
        val label = text.ifEmpty { desc }
        if (label.isNotEmpty()) {
            if (n.isClickable || n.isCheckable) {
                val r = Rect()
                n.getBoundsInScreen(r)
                buttons += "$label (${n.className?.toString()?.substringAfterLast('.')}, at ${r.centerX()},${r.centerY()})"
            } else {
                sb.append(label).append('\n')
            }
        }
        for (i in 0 until n.childCount) n.getChild(i)?.let { collect(it, sb, buttons) }
    }

    companion object {
        @Volatile
        var instance: LiaAccessibilityService? = null
            private set

        fun isEnabled(): Boolean = instance != null
    }
}
