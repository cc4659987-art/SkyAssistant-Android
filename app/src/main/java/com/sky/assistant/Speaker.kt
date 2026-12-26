package com.sky.assistant

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.sky.assistant.core.Cancellable
import com.sky.assistant.core.Scheduler
import com.sky.assistant.core.Voice
import com.sky.assistant.core.VoiceEngine
import java.util.Locale

/** The app's one voice: Android TextToSpeech under the rules in [Voice]. Main thread only. */
internal object Speaker {
    private val main = Handler(Looper.getMainLooper())
    private var app: Context? = null

    private val clock = object : Scheduler {
        override fun now() = SystemClock.elapsedRealtime()
        override fun after(millis: Long, run: () -> Unit): Cancellable {
            val task = Runnable { run() }
            main.postDelayed(task, millis)
            return object : Cancellable { override fun cancel() { main.removeCallbacks(task) } }
        }
    }
    private val voice = Voice({ AndroidVoice(app!!) }, clock)

    val status get() = voice.status
    val problem get() = voice.problem

    fun say(context: Context, text: String, language: String, then: (spoken: Boolean) -> Unit) {
        app = context.applicationContext
        voice.rate = Prefs.speechRate(context)
        voice.say(text, language, then)
    }

    fun stop() = voice.stop()

    private class AndroidVoice(private val context: Context) : VoiceEngine {
        private var tts: TextToSpeech? = null
        private var closed = false

        override fun init(ready: (Boolean) -> Unit, finished: (String, Boolean) -> Unit) {
            tts = TextToSpeech(context) { result ->
                // Posted: Android can call this before the constructor has returned.
                main.post {
                    val engine = tts
                    if (closed || engine == null) return@post
                    if (result == TextToSpeech.SUCCESS) engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) { main.post { finished(utteranceId ?: "", true) } }
                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) { main.post { finished(utteranceId ?: "", false) } }
                    })
                    ready(result == TextToSpeech.SUCCESS)
                }
            }
        }

        override fun setLanguage(tag: String): Boolean {
            val engine = tts ?: return false
            val result = engine.setLanguage(Locale.forLanguageTag(tag))
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) return false
            // Some engines accept a language whose voice still has to be downloaded.
            return engine.voice?.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true
        }

        override fun speak(text: String, id: String, rate: Float): Boolean {
            val engine = tts ?: return false
            engine.setSpeechRate(rate)
            return engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.SUCCESS
        }

        override fun muted() =
            context.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_MUSIC) == 0

        override fun stop() { tts?.stop() }

        override fun shutdown() {
            closed = true
            tts?.shutdown()
            tts = null
        }
    }
}
