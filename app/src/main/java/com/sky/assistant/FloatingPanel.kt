package com.sky.assistant

import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The small draggable panel. It outlives a session so that it can show "stopped";
 * in that state it holds no microphone, timer or agent.
 */
internal class FloatingPanel private constructor(private val app: Context) {
    companion object {
        private var instance: FloatingPanel? = null
        fun of(context: Context) = instance ?: FloatingPanel(context.applicationContext).also { instance = it }
    }

    var onStop: () -> Unit = {}
    var onStart: () -> Unit = {}
    var onAnswer: (String) -> Unit = {}

    private val ink = 0xFF05050F.toInt()
    private val grey = 0xFF9A9AAA.toInt()
    private val windows = app.getSystemService(WindowManager::class.java)
    private val params = WindowManager.LayoutParams(Ui.dp(app, 270f), -2,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        y = Ui.dp(app, 36f)
    }
    private val box = LinearLayout(app)
    private val dot = Icon(app, Icon.DOT, ink)
    private val label: TextView = Ui.text(app, "", 15f, ink)
    private val toggle = Icon(app, Icon.STOP, ink)
    private val close: TextView = Ui.text(app, "✕", 18f, ink)
    private val indicator = Icon(app, Icon.BARS, 0xFF0A6CFF.toInt())
    private val notice: TextView = Ui.text(app, "", 12f, 0xFFB00020.toInt())
    private val answers = LinearLayout(app)
    private var attached = false
    private var active = false

    init {
        box.orientation = LinearLayout.VERTICAL
        box.setGravity(Gravity.CENTER_HORIZONTAL)
        box.background = Ui.box(app, 34f, 0x88FFFFFF.toInt(), 0xF2DCE4FF.toInt(), 0xF2B9CBFA.toInt())
        val pad = Ui.dp(app, 14f)
        box.setPadding(pad, pad, pad, pad)

        val row = LinearLayout(app)
        row.setGravity(Gravity.CENTER_VERTICAL)
        row.addView(dot, Ui.lp(app, 18, 18, 0))
        label.maxLines = 4
        label.setPadding(Ui.dp(app, 14f), 0, Ui.dp(app, 8f), 0)
        row.addView(label, LinearLayout.LayoutParams(0, -2, 1f))
        toggle.setOnClickListener { if (active) onStop() else onStart() }
        row.addView(toggle, Ui.lp(app, 40, 40, 0))
        close.setGravity(Gravity.CENTER)
        close.setOnClickListener { remove() }
        row.addView(close, Ui.lp(app, 36, 40, 0))
        box.addView(row, Ui.lp(app, -1, -2, 0))
        box.addView(indicator, Ui.lp(app, 32, 24, 4))
        box.addView(notice, Ui.lp(app, -2, -2, 4))

        answers.setGravity(Gravity.CENTER)
        for ((name, answer) in listOf("Yes / అవును" to "yes", "No / వద్దు" to "no")) {
            val b = Ui.text(app, name, 15f, ink)
            b.setGravity(Gravity.CENTER)
            b.background = Ui.box(app, 20f, ink, 0x00FFFFFF)
            b.setOnClickListener { onAnswer(answer) }
            val lp = Ui.lp(app, 104, 40, 0)
            lp.leftMargin = Ui.dp(app, 6f)
            lp.rightMargin = Ui.dp(app, 6f)
            answers.addView(b, lp)
        }
        box.addView(answers, Ui.lp(app, -2, -2, 8))

        var fromX = 0f
        var fromY = 0f
        var startX = 0
        var startY = 0
        box.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    fromX = event.rawX; fromY = event.rawY; startX = params.x; startY = params.y
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (event.rawX - fromX).toInt()
                    params.y = maxOf(0, startY + (event.rawY - fromY).toInt())
                    if (attached) windows.updateViewLayout(box, params)
                }
            }
            true
        }
    }

    private fun attach() {
        if (attached) return
        try {
            windows.addView(box, params)
            attached = true
        } catch (e: Exception) {
            attached = false // the overlay permission was withdrawn
        }
    }

    private fun content(text: String, icon: Int, color: Int) {
        label.text = text
        indicator.visibility = if (icon < 0) View.GONE else View.VISIBLE
        if (icon >= 0) indicator.set(icon, color)
    }

    /** Active: black dot and STOP button. */
    fun show(text: String, icon: Int, color: Int, asking: Boolean = false) {
        active = true
        dot.set(Icon.DOT, ink)
        toggle.set(Icon.STOP, ink)
        close.visibility = View.GONE
        answers.visibility = if (asking) View.VISIBLE else View.GONE
        content(text, icon, color)
        attach()
    }

    /** Stopped: grey dot, START button and close. */
    fun stopped(text: String) {
        active = false
        dot.set(Icon.DOT, grey)
        toggle.set(Icon.PLAY, ink)
        close.visibility = View.VISIBLE
        answers.visibility = View.GONE
        sending("")
        content(text, -1, 0)
        attach()
    }

    fun sending(text: String) {
        notice.text = text
        notice.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
    }

    fun remove() {
        if (!attached) return
        windows.removeView(box)
        attached = false
    }
}
