package com.sky.assistant

import android.content.Context
import com.sky.assistant.core.Voice

internal object Prefs {
    private fun p(c: Context) = c.getSharedPreferences("sky", 0)

    fun url(c: Context): String = p(c).getString("backendUrl", "") ?: ""
    fun token(c: Context): String = p(c).getString("deviceToken", "") ?: ""
    fun language(c: Context): String = p(c).getString("language", "en-IN") ?: "en-IN"
    fun consent(c: Context): Boolean = p(c).getBoolean("cloudConsent", false)

    fun stopWhileSpeaking(c: Context) = p(c).getBoolean("stopWhileSpeaking", true)
    fun setStopWhileSpeaking(c: Context, value: Boolean) { p(c).edit().putBoolean("stopWhileSpeaking", value).apply() }

    fun speechRate(c: Context) = p(c).getFloat("speechRate", Voice.DEFAULT_RATE)
    fun setSpeechRate(c: Context, value: Float) { p(c).edit().putFloat("speechRate", value).apply() }

    fun put(c: Context, key: String, value: String) { p(c).edit().putString(key, value).apply() }
    fun setConsent(c: Context, value: Boolean) { p(c).edit().putBoolean("cloudConsent", value).apply() }

    fun configured(c: Context) = url(c).startsWith("https://") && token(c).isNotEmpty()
    fun cloudReady(c: Context) = configured(c) && consent(c)

    // Message and typing commands are never stored.
    private val PRIVATE = Regex("\\b(message|send|type|write|reply|say|text|password|otp)\\b|సందేశం|మెసేజ్",
        RegexOption.IGNORE_CASE)
    private const val HIDDEN = "Message or typing request (content not saved)"
    private fun scrub(line: String) = if (PRIVATE.containsMatchIn(line)) HIDDEN else line

    fun history(c: Context): List<String> =
        (p(c).getString("history", "") ?: "").split("\n").filter { it.isNotBlank() }
            .map { if (it == HIDDEN) it else scrub(it) }

    fun addHistory(c: Context, command: String, usedText: Boolean = false) {
        val line = if (usedText) HIDDEN else scrub(command.replace('\n', ' ').take(120))
        put(c, "history", (listOf(line) + history(c)).take(50).joinToString("\n"))
    }

    fun clearHistory(c: Context) { p(c).edit().remove("history").apply() }
}
