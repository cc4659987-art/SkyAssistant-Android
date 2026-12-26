package com.sky.assistant.core

data class Action(
    val type: String,
    val app: String = "", val node: Int = -1, val screen: String = "", val text: String = "",
    val submit: Boolean = false, val direction: String = "", val to: String = "", val page: String = "",
    val hour: Int = -1, val minute: Int = -1, val label: String = "", val query: String = "",
    val question: String = "", val summary: String = "", val verified: Boolean = false,
    val reason: String = "", val sensitive: Boolean = false
) {
    /** Only actions that are harmless to repeat may be retried automatically. */
    val repeatable get() = type in setOf("launch_app", "scroll", "open_settings", "web_search")
}

class InvalidAction(message: String) : Exception(message)

/** Strict allowlist. Anything the model sends that is not listed here is rejected. */
object Actions {
    val SETTINGS_PAGES = setOf("main", "wifi", "bluetooth", "display", "sound", "apps",
        "battery", "accessibility", "date", "location")
    private val DIRECTIONS = setOf("up", "down", "left", "right")

    private val FIELDS = mapOf(
        "launch_app" to setOf("app"), "tap" to setOf("node", "screen"),
        "type_text" to setOf("node", "screen", "text", "submit"),
        "scroll" to setOf("direction", "node", "screen"), "swipe" to setOf("direction"),
        "navigate" to setOf("to"), "open_settings" to setOf("page"),
        "set_alarm" to setOf("hour", "minute", "label"), "web_search" to setOf("query"),
        "ask_user" to setOf("question"), "done" to setOf("summary", "verified"), "fail" to setOf("reason")
    )

    fun parse(raw: String): Action {
        val m = try { Json.parse(raw) } catch (e: IllegalArgumentException) {
            throw InvalidAction("not JSON")
        } as? Map<*, *> ?: throw InvalidAction("not an object")
        val type = m["type"] as? String ?: throw InvalidAction("no type")
        val allowed = FIELDS[type] ?: throw InvalidAction("unknown action $type")
        for (k in m.keys) if (k != "type" && k != "sensitive" && k !in allowed) throw InvalidAction("unexpected field $k")

        fun str(k: String, max: Int = 500, required: Boolean = true): String {
            val v = m[k] ?: if (required) throw InvalidAction("missing $k") else return ""
            val s = v as? String ?: throw InvalidAction("$k must be text")
            if (required && s.isBlank()) throw InvalidAction("empty $k")
            if (s.length > max) throw InvalidAction("$k too long")
            return s
        }
        fun int(k: String, range: IntRange, required: Boolean = true): Int {
            val v = m[k] ?: if (required) throw InvalidAction("missing $k") else return -1
            val n = v as? Long ?: throw InvalidAction("$k must be a whole number")
            if (n < range.first || n > range.last) throw InvalidAction("$k out of range")
            return n.toInt()
        }
        fun bool(k: String) = m[k]?.let { it as? Boolean ?: throw InvalidAction("$k must be true or false") } ?: false
        fun oneOf(k: String, set: Set<String>) = str(k).also { if (it !in set) throw InvalidAction("bad $k") }

        val base = Action(type, sensitive = bool("sensitive"))
        return when (type) {
            "launch_app" -> base.copy(app = str("app", 80))
            "tap" -> base.copy(node = int("node", 0..999), screen = str("screen", 40))
            "type_text" -> base.copy(node = int("node", 0..999), screen = str("screen", 40),
                text = str("text"), submit = bool("submit"))
            "scroll" -> base.copy(direction = oneOf("direction", DIRECTIONS),
                node = int("node", 0..999, false), screen = str("screen", 40, false))
            "swipe" -> base.copy(direction = oneOf("direction", DIRECTIONS))
            "navigate" -> base.copy(to = oneOf("to", setOf("back", "home", "recents")))
            "open_settings" -> base.copy(page = oneOf("page", SETTINGS_PAGES))
            "set_alarm" -> base.copy(hour = int("hour", 0..23), minute = int("minute", 0..59),
                label = str("label", 80, false))
            "web_search" -> base.copy(query = str("query", 200))
            "ask_user" -> base.copy(question = str("question", 300))
            "done" -> base.copy(summary = str("summary", 300), verified = bool("verified"))
            else -> base.copy(reason = str("reason", 300))
        }
    }
}
