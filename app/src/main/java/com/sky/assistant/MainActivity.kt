package com.sky.assistant

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    companion object {
        /** Set only by our own floating panel's START button; other apps cannot reach it. */
        @Volatile var startRequested = false
    }

    private val white = 0xFFFFFFFF.toInt()
    private val cyan = 0xFF22CCFF.toInt()
    private val grey = 0xFFAAB0DD.toInt()
    private lateinit var content: FrameLayout
    private lateinit var nav: LinearLayout
    private var tab = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = column()
        root.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xFF050B2A.toInt(), 0xFF02041A.toInt(), 0xFF070B30.toInt()))
        root.setFitsSystemWindows(true)
        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        nav = LinearLayout(this)
        nav.background = Ui.box(this, 26f, 0xFF2A2F66.toInt(), 0xFF0A0E30.toInt())
        root.addView(nav, Ui.lp(this, -1, 68, 0))
        setContentView(root)
        show(0)
    }

    override fun onResume() {
        super.onResume()
        show(tab)
        if (startRequested) { startRequested = false; start() }
    }

    private fun column(): LinearLayout {
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        return l
    }

    private fun show(which: Int) {
        tab = which
        content.removeAllViews()
        content.addView(if (which == 0) home() else if (which == 1) history() else settings())
        nav.removeAllViews()
        val names = listOf("Home", "History", "Settings")
        val icons = listOf(Icon.HOME, Icon.CHART, Icon.GEAR)
        for (i in 0..2) {
            val color = if (i == which) cyan else grey
            val item = column()
            item.setGravity(Gravity.CENTER)
            item.addView(Icon(this, icons[i], color), Ui.lp(this, 24, 24, 0))
            item.addView(Ui.text(this, names[i], 12f, color), Ui.lp(this, -2, -2, 2))
            item.setOnClickListener { show(i) }
            nav.addView(item, LinearLayout.LayoutParams(0, -1, 1f))
        }
    }

    private fun home(): View {
        val l = column()
        l.setGravity(Gravity.CENTER_HORIZONTAL)
        val pad = Ui.dp(this, 28f)
        l.setPadding(pad, Ui.dp(this, 16f), pad, pad)

        val top = FrameLayout(this)
        top.addView(Icon(this, Icon.SPARK, 0xFF2A8CFF.toInt()),
            FrameLayout.LayoutParams(Ui.dp(this, 32f), Ui.dp(this, 32f), Gravity.START))
        val gear = Icon(this, Icon.GEAR, white)
        gear.setOnClickListener { show(2) }
        top.addView(gear, FrameLayout.LayoutParams(Ui.dp(this, 30f), Ui.dp(this, 30f), Gravity.END))
        l.addView(top, Ui.lp(this, -1, -2, 0))

        val title = SpannableString("Sky Assistant")
        title.setSpan(ForegroundColorSpan(0xFF5BB8FF.toInt()), 4, title.length, 0)
        val h = Ui.text(this, title, 38f, white)
        h.typeface = Typeface.DEFAULT_BOLD
        l.addView(h, Ui.lp(this, -2, -2, 44))
        l.addView(Ui.text(this, "Your AI Phone Agent", 18f, white), Ui.lp(this, -2, -2, 6))
        l.addView(Ui.text(this, mode(), 13f, grey), Ui.lp(this, -2, -2, 6))
        l.addView(WaveView(this), LinearLayout.LayoutParams(-1, 0, 1f))

        val start = button(Icon.PLAY, "Start",
            Ui.box(this, 40f, 0, 0xFF14C8FF.toInt(), 0xFF1550FF.toInt(), 0xFF7A1FFF.toInt()))
        start.setOnClickListener { start() }
        l.addView(start, Ui.lp(this, -1, 80, 8))
        val stop = button(Icon.SQUARE, "Stop", Ui.box(this, 36f, 0xFF34386A.toInt(), 0xFF0B0E2C.toInt()))
        stop.setOnClickListener { stop() }
        l.addView(stop, Ui.lp(this, -1, 66, 18))

        val hint = LinearLayout(this)
        hint.setGravity(Gravity.CENTER_VERTICAL)
        hint.setPadding(Ui.dp(this, 24f), 0, Ui.dp(this, 16f), 0)
        hint.background = Ui.box(this, 22f, 0xFF34386A.toInt(), 0xFF12163C.toInt())
        hint.addView(Icon(this, Icon.SPARK, 0xFF2A8CFF.toInt()), Ui.lp(this, 34, 34, 0))
        val words = Ui.text(this, "Tap Start and\nspeak naturally...", 16f, white)
        words.setPadding(Ui.dp(this, 20f), 0, 0, 0)
        hint.addView(words)
        l.addView(hint, Ui.lp(this, -1, 82, 22))
        return l
    }

    private fun mode() = when {
        Prefs.cloudReady(this) -> "Mode: AI agent"
        Prefs.configured(this) -> "Mode: basic (cloud AI not allowed)"
        else -> "Mode: basic (AI server not set up)"
    }

    private fun button(icon: Int, name: String, bg: GradientDrawable): View {
        val b = LinearLayout(this)
        b.setGravity(Gravity.CENTER)
        b.background = bg
        b.addView(Icon(this, icon, white), Ui.lp(this, 28, 28, 0))
        val t = Ui.text(this, name, 24f, white)
        t.typeface = Typeface.DEFAULT_BOLD
        t.setPadding(Ui.dp(this, 20f), 0, 0, 0)
        b.addView(t)
        return b
    }

    private fun page(heading: String, body: LinearLayout): View {
        val pad = Ui.dp(this, 24f)
        body.setPadding(pad, pad, pad, pad)
        body.addView(Ui.text(this, heading, 26f, white), 0)
        val s = ScrollView(this)
        s.addView(body)
        return s
    }

    private fun card(body: LinearLayout, text: String, onTap: (() -> Unit)? = null) {
        val t: TextView = Ui.text(this, text, 16f, white)
        val pad = Ui.dp(this, 18f)
        t.setPadding(pad, pad, pad, pad)
        t.background = Ui.box(this, 18f, 0xFF34386A.toInt(), 0xFF12163C.toInt())
        if (onTap != null) t.setOnClickListener { onTap() }
        body.addView(t, Ui.lp(this, -1, -2, 12))
    }

    private fun history(): View {
        val l = column()
        val saved = Prefs.history(this)
        if (saved.isEmpty()) card(l, "No commands yet")
        else {
            card(l, "Clear history") { Prefs.clearHistory(this); show(1) }
            for (line in saved) card(l, line)
        }
        return page("History", l)
    }

    private fun onOff(value: Boolean) = if (value) "On" else "Off"

    private fun settings(): View {
        val l = column()
        card(l, "Floating panel permission: " + onOff(Settings.canDrawOverlays(this))) { askOverlay() }
        card(l, "Microphone permission: " + onOff(hasMic())) { openAppDetails() }
        card(l, "Screen control (Accessibility): " + onOff(ScreenService.instance != null)) { explainAccessibility() }
        card(l, "Battery: allow background use") { open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        val telugu = Prefs.language(this) == "te-IN"
        card(l, "Voice language: " + if (telugu) "Telugu" else "English") {
            Prefs.put(this, "language", if (telugu) "en-IN" else "te-IN")
            PanelService.running?.shutdown()
            show(2)
        }
        val barge = Prefs.stopWhileSpeaking(this)
        card(l, "Voice STOP while speaking: " + onOff(barge) + "\nTurn off if replies sound cut or quiet.") {
            Prefs.setStopWhileSpeaking(this, !barge)
            show(2)
        }
        card(l, "AI server address: " + Prefs.url(this).ifEmpty { "not set" }) {
            edit("AI server address (https://...)", "backendUrl", Prefs.url(this), false)
        }
        card(l, "Device token: " + if (Prefs.token(this).isEmpty()) "not set" else "set") {
            edit("Device token", "deviceToken", "", true)
        }
        card(l, "Cloud AI allowed: " + onOff(Prefs.consent(this))) {
            if (Prefs.consent(this)) {
                Prefs.setConsent(this, false)
                PanelService.running?.shutdown()
                show(2)
            } else askConsent { show(2) }
        }
        val rate = Prefs.speechRate(this)
        card(l, "Speech speed: " + if (rate < 0.8f) "slow" else if (rate < 0.95f) "clear (default)" else "phone normal") {
            Prefs.setSpeechRate(this, if (rate < 0.8f) 0.85f else if (rate < 0.95f) 1.0f else 0.7f)
            show(2)
        }
        card(l, "Install voice data (for Telugu or English)") {
            open(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
        }
        card(l, "Test voice. Status: " + Speaker.status) {
            PanelService.running?.shutdown() // the test would cut into a running session
            val language = Prefs.language(this)
            val words = if (language == "te-IN") "నా గొంతు వినిపిస్తోందా?" else "Can you hear me?"
            Speaker.say(this, words, language) { if (tab == 2) show(2) }
        }
        return page("Settings", l)
    }

    private fun edit(title: String, key: String, value: String, secret: Boolean) {
        val field = EditText(this)
        field.setText(value)
        field.inputType = InputType.TYPE_CLASS_TEXT or
            (if (secret) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_VARIATION_URI)
        AlertDialog.Builder(this).setTitle(title).setView(field)
            .setPositiveButton("Save") { _, _ ->
                Prefs.put(this, key, field.text.toString().trim())
                // A new server or token needs a new permission to send data.
                Prefs.setConsent(this, false)
                PanelService.running?.shutdown()
                show(2)
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun askConsent(then: () -> Unit) {
        AlertDialog.Builder(this).setTitle("Use cloud AI?")
            .setMessage("While the assistant is started, it sends to your AI server, and on to its AI provider: " +
                "what you say (as text), the names of your installed apps, and the text on your screen " +
                "while it works on a task.\n\nPasswords, one-time codes, typed field contents, and banking " +
                "and password apps are filtered out on the phone. Filtering cannot catch everything, and " +
                "messages visible on screen may be sent.")
            .setPositiveButton("Allow") { _, _ -> Prefs.setConsent(this, true); then() }
            .setNegativeButton("Use basic mode") { _, _ -> then() }
            .show()
    }

    private fun explainAccessibility() {
        AlertDialog.Builder(this).setTitle("Turn on screen control")
            .setMessage("This lets Sky Assistant read the screen and tap, type and scroll for you while it is " +
                "started. On the next page choose Sky Assistant and switch it on. You can switch it off " +
                "there at any time.")
            .setPositiveButton("Open settings") { _, _ -> open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .setNegativeButton("Cancel", null).show()
    }

    private fun open(intent: Intent) {
        try { startActivity(intent) } catch (e: Exception) { openAppDetails() }
    }

    private fun hasMic() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun openAppDetails() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    private fun askOverlay() {
        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
    }

    private fun stop() {
        PanelService.running?.shutdown()
    }

    private fun start() {
        if (!hasMic()) {
            val wanted = if (Build.VERSION.SDK_INT >= 33)
                arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
            else arrayOf(Manifest.permission.RECORD_AUDIO)
            requestPermissions(wanted, 1)
        } else if (!Settings.canDrawOverlays(this)) {
            askOverlay()
        } else if (Prefs.configured(this) && !Prefs.consent(this)) {
            askConsent { launchService() }
        } else {
            launchService()
        }
    }

    private fun launchService() {
        if (PanelService.running == null) Speaker.stop()
        startForegroundService(Intent(this, PanelService::class.java))
        moveTaskToBack(true)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (hasMic()) start()
    }
}
