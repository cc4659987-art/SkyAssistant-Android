package com.sky.assistant.core

import java.util.Locale

data class Node(
    val id: Int, val role: String, val text: String = "", val desc: String = "", val viewId: String = "",
    val clickable: Boolean = false, val editable: Boolean = false, val scrollable: Boolean = false,
    val password: Boolean = false, val checkable: Boolean = false, val checked: Boolean = false
) {
    val signature get() = "$role|$text|$desc|$viewId|$checked"
}

data class Screen(val id: String, val pkg: String, val nodes: List<Node>) {
    /** Everything visible that matters, without the snapshot number. */
    val fingerprint get() = pkg + "\n" + nodes.joinToString("\n") { "${it.id}|${it.signature}" }
}

/** Words that are handled on the phone, never sent to the model. */
object Words {
    private val STOP = setOf("stop", "cancel", "స్టాప్", "ఆపు", "ఆపండి", "ఆపేయ్", "ఆపేయి", "ఆపేయండి",
        "ఆగు", "ఆగండి", "క్యాన్సల్", "aapu", "aagu", "aapandi", "aagandi", "aapeyandi")
    // Words that may surround STOP without changing its meaning. Anything else ("stop the music",
    // "cancel my order", "don't stop") is an ordinary request.
    private val FILLER = setOf("please", "now", "assistant", "sky", "skyassistant", "hey", "ok", "okay",
        "no", "wait", "this", "the", "that", "it", "task", "action", "everything", "all", "current",
        "listening", "talking", "speaking", "right", "just", "can", "could", "would", "you", "you're",
        "are", "what", "doing", "i", "said", "immediately", "stopped",
        "దయచేసి", "ఇక", "ఇప్పుడు", "అసిస్టెంట్", "స్కై", "అన్నీ", "ఇది", "అది", "దాన్ని", "ఈ", "పని",
        "ప్లీజ్", "వెంటనే", "చేయి", "చేయ్", "చేయండి", "ఓకే")
    private val YES = setOf("yes", "yes please", "confirm", "yes do it", "do it", "అవును")

    private fun words(s: String) = s.lowercase(Locale.ROOT).replace('’', '\'').replace("\u200c", "")
        .split(Regex("[^\\p{L}\\p{M}\\p{N}']+")).filter { it.isNotEmpty() }

    /** The whole phrase is a STOP command. */
    fun isStop(s: String): Boolean {
        val w = words(s)
        return w.any { it in STOP } && w.all { it in STOP || it in FILLER }
    }

    /** A stop word anywhere, for when the assistant's own voice may be mixed into the phrase. */
    fun hasStop(s: String) = words(s).any { it in STOP }

    fun isYes(s: String) = words(s).joinToString(" ") in YES
}

object Privacy {
    private val SENSITIVE = Regex("bank|wallet|paytm|phonepe|bhim|upi|nbu\\.paisa|paypal|authenticator|" +
        "authy|password|keepass|bitwarden|lastpass|onepassword|agilebits|dashlane|nordpass|enpass|" +
        "samsungpay|securid|otp|yono|imobile|payzapp|mobikwik|cred\\.club|dreamplug|zerodha|groww|" +
        "upstox|aadhaar|digilocker|sbi|hdfc|icici|kotak|axis\\.", RegexOption.IGNORE_CASE)
    private val CODE_WORDS = Regex("otp|code|verification|one.time|password|passcode|\\bpin\\b|cvv|కోడ్",
        RegexOption.IGNORE_CASE)
    private val LONG_NUMBER = Regex("\\b(?:\\d[ -]?){11,18}\\d\\b")
    private val SHORT_CODE = Regex("(?<!\\d)\\d(?:[ -]?\\d){3,7}(?!\\d)")

    fun sensitiveApp(pkg: String) = SENSITIVE.containsMatchIn(pkg)

    /** What may leave the phone. Sensitive apps send no screen content at all. */
    fun screenForCloud(s: Screen): Map<String, Any?> {
        if (sensitiveApp(s.pkg)) return mapOf("id" to s.id, "app" to "protected app", "blocked" to true)
        val codes = s.nodes.any { CODE_WORDS.containsMatchIn("${it.text} ${it.desc}") }
        fun clean(t: String): String {
            val a = LONG_NUMBER.replace(t, "[hidden]")
            return if (codes) SHORT_CODE.replace(a, "[hidden]") else a
        }
        val nodes = s.nodes.filter { !it.password }.map { n ->
            val m = LinkedHashMap<String, Any?>()
            m["n"] = n.id
            m["role"] = n.role
            // Typed field contents stay on the phone.
            if (!n.editable && n.text.isNotEmpty()) m["text"] = clean(n.text).take(120)
            if (n.desc.isNotEmpty()) m["desc"] = clean(n.desc).take(120)
            if (n.viewId.isNotEmpty()) m["vid"] = n.viewId
            if (n.clickable) m["tap"] = true
            if (n.editable) m["edit"] = true
            if (n.scrollable) m["scroll"] = true
            if (n.checkable) m["checked"] = n.checked
            m
        }
        return mapOf("id" to s.id, "app" to s.pkg, "nodes" to nodes)
    }
}

/** The phone decides what needs a yes. The model can ask for more confirmation, never less. */
object Confirm {
    private val RISKY = Regex("\\b(?:send|reply|forward|submit|post|tweet|publish|share|upload|delete|remove|" +
        "erase|discard|trash|archive|clear(?! (?:search|text|query|input))|pay|payment|buy|purchase|order|" +
        "checkout|check out|subscribe|unsubscribe|donate|transfer|withdraw|recharge|book|install|uninstall|" +
        "update|allow|grant|permit|while using the app|only this time|reset|format|wipe|block|unblock|report|" +
        "unfollow|leave|deactivate|disable|enable|turn on|turn off|force stop|sign out|log out|logout|" +
        "sign in|log in|sign up|register|save|change|apply|confirm|accept|agree|call|dial|join)\\b|" +
        "పంపు|పంపండి|తొలగించు|చెల్లించు|కొను|ఇన్‌స్టాల్|అనుమతించు|షేర్|సమర్పించు|నిర్ధారించు",
        RegexOption.IGNORE_CASE)
    private val SECURITY = Regex("security|password|screen lock|lock screen|privacy|permission|accessibility|" +
        "account|device admin|developer|biometric|fingerprint|భద్రత|గోప్యత", RegexOption.IGNORE_CASE)
    private val MESSAGING = Regex("whatsapp|messag|mms|telegram|signal|mail|\\.gm$|outlook|instagram|" +
        "facebook|snapchat|twitter|slack|discord", RegexOption.IGNORE_CASE)
    private val SYSTEM = Regex("settings|safecenter|securitycenter|systemui", RegexOption.IGNORE_CASE)
    private val INSTALLER = Regex("packageinstaller|permissioncontroller|securitypermission|permissionmanager",
        RegexOption.IGNORE_CASE)
    private val SEARCH = Regex("search|find|url|address bar|query|వెతక|శోధ", RegexOption.IGNORE_CASE)
    private val PRICE = Regex("^\\s*[₹$€£]\\s?[\\d,.]+\\s*$")
    private val AGREE = setOf("ok", "okay", "yes", "continue", "proceed", "సరే", "అవును")

    private fun label(n: Node) = "${n.text} ${n.desc} ${n.viewId.replace('_', ' ')}"

    fun needed(a: Action, screen: Screen?, node: Node?): Boolean {
        if (a.sensitive || a.type == "set_alarm") return true
        val pkg = screen?.pkg ?: ""
        val system = SYSTEM.containsMatchIn(pkg)
        val installer = INSTALLER.containsMatchIn(pkg)
        // A sideways swipe can flip a switch or delete a list row.
        if (a.type == "swipe" || a.type == "scroll")
            return (a.direction == "left" || a.direction == "right") &&
                (system || installer || MESSAGING.containsMatchIn(pkg))
        if (a.type != "tap" && a.type != "type_text") return false
        if (installer) return true
        if (system && screen != null) {
            if (node != null && (node.checkable || SECURITY.containsMatchIn(label(node)))) return true
            if (screen.nodes.take(3).any { SECURITY.containsMatchIn(it.text) }) return true
        }
        // Pressing Enter submits something, unless the field is plainly a search box.
        if (a.type == "type_text")
            return a.submit && !(node != null && SEARCH.containsMatchIn("${node.desc} ${node.viewId}"))
        if (node == null) return false
        if (RISKY.containsMatchIn(label(node)) || PRICE.matches(node.text)) return true
        // An icon without a name could be anything, including Send.
        if (node.text.isBlank() && node.desc.isBlank()) return system || MESSAGING.containsMatchIn(pkg)
        // "OK" in a dialog that talks about deleting, paying and so on.
        val word = node.text.ifEmpty { node.desc }.trim().lowercase(Locale.ROOT)
        return word in AGREE && screen != null && screen.nodes.any { RISKY.containsMatchIn(it.text) }
    }
}
