package com.sky.assistant.core

/** The phone's speech engine, kept behind an interface so the rules around it can be tested. */
interface VoiceEngine {
    /** [ready] is called once. [finished] is called when a phrase ends or fails. */
    fun init(ready: (Boolean) -> Unit, finished: (id: String, ok: Boolean) -> Unit)
    /** Selects the language; false if its voice is not installed. */
    fun setLanguage(tag: String): Boolean
    fun speak(text: String, id: String, rate: Float): Boolean
    fun muted(): Boolean
    fun stop()
    fun shutdown()
}

/** Speaks one phrase at a time. [stop] guarantees that no earlier callback runs afterwards. */
class Voice(private val factory: () -> VoiceEngine, private val clock: Scheduler) {
    companion object { const val DEFAULT_RATE = 0.85f }

    var rate = DEFAULT_RATE
        set(value) { field = value.coerceIn(0.5f, 1.5f) }
    var status = "Not used yet"; private set
    /** Why the last phrase was not heard as asked, or null. */
    var problem: String? = null; private set

    private var engine: VoiceEngine? = null
    private var ready = false
    private var counter = 0
    private var current = ""
    private var held: Pair<String, String>? = null // text, language
    private var after: ((Boolean) -> Unit)? = null
    private var timer: Cancellable? = null

    fun say(text: String, language: String, then: (spoken: Boolean) -> Unit) {
        stop()
        val id = "sky${++counter}"
        current = id
        after = then
        // Safety net if the phone never reports the end of speech.
        timer = clock.after(4000L + (text.length * 90 / rate).toLong()) {
            if (id != current) return@after
            report("Speech timed out")
            engine?.stop()
            if (!ready) release()
            finish(id, false)
        }
        if (ready) { speak(text, language); return }
        held = text to language
        if (engine == null) create()
    }

    private fun create() {
        val made = factory()
        engine = made
        made.init({ ok ->
            if (engine !== made) return@init
            if (!ok) {
                report("No speech engine. Check Text-to-speech in phone settings.")
                release()
                failLater(current, held?.first ?: "")
                return@init
            }
            ready = true
            held?.let { held = null; speak(it.first, it.second) }
        }, { id, ok ->
            if (engine !== made || id != current) return@init
            if (!ok) report("Speech failed")
            finish(id, ok)
        })
    }

    private fun speak(text: String, language: String) {
        val tts = engine ?: return
        val id = current
        var note: String? = null
        if (!tts.setLanguage(language)) {
            // English can fall back to another English voice. Telugu is never read by an English one.
            if (language.startsWith("en") && tts.setLanguage("en-US")) note = "Using US English: $language voice is missing"
            else {
                report((if (language.startsWith("te")) "Telugu" else language) + " voice data is not installed")
                failLater(id, text)
                return
            }
        }
        if (tts.muted()) note = "Media volume is 0"
        if (!tts.speak(text, id, rate)) {
            report("Speech engine stopped")
            release()
            failLater(id, text)
            return
        }
        problem = note
        status = note ?: "Working"
    }

    private fun report(what: String) { status = what; problem = what }

    /** Without sound, leave the text on screen long enough to read before carrying on. */
    private fun failLater(id: String, text: String) {
        if (id.isEmpty() || id != current) return
        timer?.cancel()
        timer = clock.after(2500L + text.length * 40L) { finish(id, false) }
    }

    private fun finish(id: String, ok: Boolean) {
        if (id.isEmpty() || id != current) return
        current = ""
        held = null
        timer?.cancel(); timer = null
        val then = after
        after = null
        then?.invoke(ok)
    }

    fun stop() {
        current = ""
        after = null
        held = null
        timer?.cancel(); timer = null
        engine?.stop()
    }

    fun release() {
        ready = false
        engine?.shutdown()
        engine = null
    }
}
