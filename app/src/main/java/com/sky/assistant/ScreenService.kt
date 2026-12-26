package com.sky.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.sky.assistant.core.Action
import com.sky.assistant.core.Node
import com.sky.assistant.core.Outcome
import com.sky.assistant.core.PendingGestures
import com.sky.assistant.core.Screen
import com.sky.assistant.core.Session

/**
 * Reads and operates the screen only when the running assistant asks.
 * It collects nothing from events, so nothing happens after STOP.
 */
class ScreenService : AccessibilityService() {
    companion object {
        @Volatile var instance: ScreenService? = null
            private set
    }

    private val main = Handler(Looper.getMainLooper())
    private var serial = 0
    private val refs = HashMap<Int, AccessibilityNodeInfo>()
    private val gestures = PendingGestures()

    /** STOP: forget the controls and drop the callback of any gesture still being performed. */
    fun cancelPending() {
        gestures.cancelAll()
        refs.clear()
    }

    private fun locked() = getSystemService(KeyguardManager::class.java).isKeyguardLocked

    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onUnbind(intent: Intent?): Boolean { instance = null; return super.onUnbind(intent) }
    override fun onDestroy() { instance = null; super.onDestroy() }

    fun snapshot(): Screen? {
        refs.clear()
        if (locked()) return null
        val root = rootInActiveWindow ?: return null
        val pkg = root.packageName?.toString() ?: return null
        val nodes = ArrayList<Node>()
        // The assistant never operates its own screens.
        if (pkg != packageName) collect(root, nodes, 0, false)
        return Screen("s${++serial}", pkg, nodes)
    }

    private fun collect(n: AccessibilityNodeInfo, out: MutableList<Node>, depth: Int, insideLabelled: Boolean) {
        if (out.size >= 80 || depth > 40 || !n.isVisibleToUser) return
        var labelled = insideLabelled
        val node = describe(n, out.size)
        val interactive = node.clickable || node.editable || node.scrollable || node.password
        if (interactive || (!insideLabelled && (node.text.isNotEmpty() || node.desc.isNotEmpty()))) {
            refs[node.id] = n
            out.add(node)
            if (node.clickable && (node.text.isNotEmpty() || node.desc.isNotEmpty())) labelled = true
        }
        for (i in 0 until n.childCount) n.getChild(i)?.let { collect(it, out, depth + 1, labelled) }
    }

    private fun describe(n: AccessibilityNodeInfo, id: Int): Node {
        val password = n.isPassword
        val editable = n.isEditable
        var text = if (password) "" else n.text?.toString()?.take(200) ?: ""
        var desc = if (password) "" else n.contentDescription?.toString()?.take(200) ?: ""
        if (editable && desc.isEmpty() && !password) desc = n.hintText?.toString() ?: ""
        if (n.isClickable && !editable && !password && text.isEmpty() && desc.isEmpty()) text = childText(n, 0).trim().take(120)
        // A settings row usually holds its switch in a child.
        val toggle = if (n.isCheckable) n else if (n.isClickable) checkableChild(n, 0) else null
        return Node(id, n.className?.toString()?.substringAfterLast('.') ?: "View", text, desc,
            n.viewIdResourceName?.substringAfter("id/") ?: "", n.isClickable, editable, n.isScrollable, password,
            toggle != null, toggle?.isChecked == true)
    }

    private fun checkableChild(n: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
        if (depth > 3) return null
        for (i in 0 until n.childCount) {
            val c = n.getChild(i) ?: continue
            if (c.isCheckable) return c
            checkableChild(c, depth + 1)?.let { return it }
        }
        return null
    }

    private fun childText(n: AccessibilityNodeInfo, depth: Int): String {
        if (depth > 6) return ""
        val b = StringBuilder()
        for (i in 0 until n.childCount) {
            val c = n.getChild(i) ?: continue
            if (c.isPassword || c.isEditable || !c.isVisibleToUser) continue
            val t = c.text?.toString() ?: c.contentDescription?.toString() ?: childText(c, depth + 1)
            if (t.isNotBlank()) b.append(t).append(' ')
            if (b.length > 120) break
        }
        return b.toString()
    }

    fun perform(action: Action, screen: Screen?, session: Session, done: (Outcome) -> Unit) {
        // Checked immediately before anything is touched.
        if (!session.live) { done(Outcome(false, "stopped")); return }
        if (locked()) { done(Outcome(false, "the phone is locked")); return }
        fun finish(ok: Boolean, message: String = "") = done(Outcome(ok, message))

        if (action.type == "navigate") {
            val global = when (action.to) {
                "back" -> GLOBAL_ACTION_BACK
                "home" -> GLOBAL_ACTION_HOME
                else -> GLOBAL_ACTION_RECENTS
            }
            finish(performGlobalAction(global)); return
        }

        // The user may have changed apps while the model was thinking.
        val current = rootInActiveWindow?.packageName?.toString()
        if (screen == null || current != screen.pkg || current == packageName) { finish(false, "the screen changed"); return }

        var target: AccessibilityNodeInfo? = null
        if (action.node >= 0) {
            val ref = refs[action.node]
            val expected = screen.nodes.firstOrNull { it.id == action.node }
            if (ref == null || expected == null || !ref.refresh() || describe(ref, action.node).signature != expected.signature) {
                finish(false, "the control changed"); return
            }
            target = ref
        }

        when (action.type) {
            "tap" -> {
                val node = target ?: run { finish(false, "no control"); return }
                var p: AccessibilityNodeInfo? = node
                var levels = 0
                while (p != null && !p.isClickable && levels < 4) { p = p.parent; levels++ }
                // No blind tap on coordinates: if nothing here accepts a click, say so.
                if (p != null && p.isClickable) finish(p.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                else finish(false, "this control cannot be tapped")
            }
            "type_text" -> {
                val node = target
                if (node == null || !node.isEditable || node.isPassword) { finish(false, "not a text field"); return }
                val args = Bundle()
                args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, action.text)
                if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) { finish(false, "text not accepted"); return }
                if (!action.submit) finish(true)
                else if (Build.VERSION.SDK_INT >= 30) {
                    val entered = node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                    finish(entered, if (entered) "" else "typed, but not submitted")
                } else finish(false, "typed, but not submitted")
            }
            "scroll" -> {
                val list = target?.takeIf { it.isScrollable } ?: largestScrollable()
                val vertical = action.direction == "up" || action.direction == "down"
                if (vertical && list != null && list.performAction(
                        if (action.direction == "down") AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                        else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) finish(true)
                // Scrolling down means the finger moves up.
                else swipe(when (action.direction) { "down" -> "up"; "up" -> "down"; "left" -> "right"; else -> "left" }, gestures.track(session, done))
            }
            "swipe" -> swipe(action.direction, gestures.track(session, done))
            else -> finish(false, "not supported")
        }
    }

    private fun largestScrollable(): AccessibilityNodeInfo? = refs.values
        .filter { it.refresh() && it.isVisibleToUser && it.isScrollable && it.className?.toString()?.contains("ViewPager") != true }
        .maxByOrNull { val r = Rect(); it.getBoundsInScreen(r); r.width().toLong() * r.height() }

    private fun swipe(direction: String, done: (Outcome) -> Unit) {
        val w = resources.displayMetrics.widthPixels.toFloat()
        val h = resources.displayMetrics.heightPixels.toFloat()
        val x = w / 2
        val y = h / 2
        when (direction) {
            "up" -> gesture(x, h * 0.72f, x, h * 0.32f, 300, done)
            "down" -> gesture(x, h * 0.32f, x, h * 0.72f, 300, done)
            "left" -> gesture(w * 0.82f, y, w * 0.18f, y, 300, done)
            else -> gesture(w * 0.18f, y, w * 0.82f, y, 300, done)
        }
    }

    private fun gesture(x1: Float, y1: Float, x2: Float, y2: Float, millis: Long, done: (Outcome) -> Unit) {
        val path = Path()
        path.moveTo(x1, y1)
        path.lineTo(x2, y2)
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, millis)).build()
        val sent = dispatchGesture(g, object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) { done(Outcome(true, "")) }
            override fun onCancelled(gestureDescription: GestureDescription?) { done(Outcome(false, "gesture cancelled")) }
        }, main)
        if (!sent) done(Outcome(false, "gesture refused"))
    }
}
