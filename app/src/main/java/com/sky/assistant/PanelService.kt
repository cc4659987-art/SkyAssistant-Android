package com.sky.assistant

import android.Manifest
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.sky.assistant.core.Agent
import com.sky.assistant.core.AgentUi
import com.sky.assistant.core.Cancellable
import com.sky.assistant.core.Scheduler
import com.sky.assistant.core.Session
import com.sky.assistant.core.State
import com.sky.assistant.core.Words
import java.util.Locale

/** The active session: microphone, floating panel and agent. STOP ends all of it. */
class PanelService : Service(), AgentUi {
    companion object {
        @Volatile var running: PanelService? = null
            private set
    }

    private val main = Handler(Looper.getMainLooper())
    private var alive = false
    private var speaking = false
    private var bargeIn = false // listening for STOP while speaking
    private var session: Session? = null
    private var agent: Agent? = null
    private var language = "en-IN"
    private lateinit var panel: FloatingPanel
    private var recognizer: SpeechRecognizer? = null
    private var generation = 0
    private var failures = 0
    private val listenTask = Runnable { listen() }

    private val scheduler = object : Scheduler {
        override fun now() = SystemClock.elapsedRealtime()
        override fun after(millis: Long, run: () -> Unit): Cancellable {
            val task = Runnable { run() }
            main.postDelayed(task, millis)
            return object : Cancellable { override fun cancel() { main.removeCallbacks(task) } }
        }
    }

    private fun te(en: String, telugu: String) = if (language.startsWith("te")) telugu else en

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("sky", "Sky Assistant", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "sky")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Sky Assistant is active").build())
        if (!Settings.canDrawOverlays(this)
            || checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            stopForeground(true)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!alive) begin()
        return START_NOT_STICKY
    }

    /** Only the START button reaches here with no session running. */
    private fun begin() {
        alive = true
        running = this
        speaking = false
        failures = 0
        language = Prefs.language(this)
        Speaker.stop()
        val s = Session()
        session = s
        panel = FloatingPanel.of(this)
        val app = applicationContext
        panel.onStop = { running?.shutdown() }
        panel.onStart = {
            MainActivity.startRequested = true
            app.startActivity(Intent(app, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
        // A short wait lets the app underneath become the active window again after the tap.
        panel.onAnswer = { answer ->
            main.postDelayed({
                val a = agent
                if (s.live && a != null && a.waitingForUser) { a.hear(answer); listenAfter(300) }
            }, 400)
        }
        agent = if (Prefs.cloudReady(this))
            Agent(HttpLlm(Prefs.url(this), Prefs.token(this), s), AndroidDevice(this, s), scheduler, this, s, language = language)
        else null
        agent?.start()
        idle()
        listen()
    }

    /** STOP: everything goes off locally, without waiting for any network. */
    fun shutdown() {
        if (!alive) return
        alive = false
        running = null
        session?.end()               // first: nothing holding this session may act any more
        main.removeCallbacksAndMessages(null)
        releaseRecognizer()          // microphone off
        ScreenService.instance?.cancelPending()
        Speaker.stop()               // silence, and no speech callback will run
        agent?.stop()                // model request, queued actions, retries, confirmation, context
        agent = null
        session = null
        panel.stopped(te("Assistant stopped.", "అసిస్టెంట్ ఆగిపోయింది."))
        stopForeground(true)
        stopSelf()
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }

    private fun show(text: String, icon: Int, color: Int, asking: Boolean = false) {
        if (alive) panel.show(text, icon, color, asking)
    }

    private fun idle() {
        val words = if (agent != null) te("Listening", "వింటున్నాను") else te("Listening (basic mode)", "వింటున్నాను (బేసిక్)")
        // If the last reply could not be heard, keep saying why.
        show(words + (Speaker.problem?.let { "\n$it" } ?: ""), Icon.BARS, 0xFF0A6CFF.toInt())
    }

    // ---- agent callbacks ----

    override fun state(state: State, detail: String) {
        if (!alive) return
        when (state) {
            State.LISTENING -> idle()
            State.THINKING -> show(te("Processing. Say STOP to end.", "ప్రాసెస్ చేస్తోంది. ఆపడానికి STOP అనండి."), Icon.DOTS, 0xFF4B22E8.toInt())
            State.ACTING -> show(te("Working: ", "చేస్తోంది: ") + detail, Icon.ARC, 0xFFF59A23.toInt())
            State.SPEAKING -> show(detail, Icon.BARS, 0xFF12A53A.toInt())
            State.ASKING -> show(detail, Icon.BARS, 0xFF12A53A.toInt(), true)
            State.STOPPED -> {} // shutdown draws this
        }
    }

    override fun say(text: String, then: () -> Unit) {
        val s = session
        if (!alive || s == null) return
        speaking = true
        releaseRecognizer()          // do not hear ourselves
        main.removeCallbacks(listenTask)
        // Not when the phrase itself contains a stop word: the microphone would hear it.
        bargeIn = Prefs.stopWhileSpeaking(this) && !Words.hasStop(text)
        Speaker.say(this, text, language) {
            speaking = false
            releaseRecognizer()
            if (s.live) { then(); listenAfter(300) }
        }
        if (speaking && bargeIn) listenAfter(0)
    }

    override fun sendingScreen(on: Boolean) {
        if (alive) panel.sending(if (on) te("Sending screen to AI", "స్క్రీన్ AIకి పంపుతోంది") else "")
    }

    override fun taskEnded(command: String, usedText: Boolean) {
        Prefs.addHistory(this, command, usedText)
    }

    // ---- microphone ----

    private fun listenAfter(millis: Long) {
        main.removeCallbacks(listenTask)
        if (alive) main.postDelayed(listenTask, millis)
    }

    private fun releaseRecognizer() {
        generation++
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
    }

    private fun listen() {
        releaseRecognizer()
        if (!alive || (speaking && !bargeIn)) return
        val stopOnly = speaking      // while speaking, react to STOP and nothing else
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
            || !SpeechRecognizer.isRecognitionAvailable(this)) {
            show("Speech recognition is not available", Icon.WARN, 0xFFE0213C.toInt())
            return
        }
        val mine = generation
        val r = SpeechRecognizer.createSpeechRecognizer(this)
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (mine == generation && !stopOnly && agent?.busy != true) idle()
            }
            override fun onPartialResults(partialResults: Bundle?) {
                if (mine != generation) return
                if (heard(partialResults).any { if (stopOnly) Words.hasStop(it) else Words.isStop(it) }) shutdown()
            }
            override fun onResults(results: Bundle?) {
                if (mine != generation) return
                releaseRecognizer()
                failures = 0
                val all = heard(results)
                if (all.take(3).any { if (stopOnly) Words.hasStop(it) else Words.isStop(it) }) { shutdown(); return }
                if (stopOnly) { listenAfter(100); return }
                val said = all.firstOrNull()
                if (said != null) handle(said)
                listenAfter(300)
            }
            override fun onError(error: Int) {
                if (mine != generation) return
                releaseRecognizer()
                if (stopOnly) listenAfter(500) else recognitionError(error)
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        recognizer = r
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName))
    }

    private fun heard(b: Bundle?): List<String> =
        b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.filterNotNull() ?: emptyList()

    private fun recognitionError(code: Int) {
        if (code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
            failures = 0
            listenAfter(400)
            return
        }
        if (agent?.busy != true) show("Speech recognition error $code", Icon.WARN, 0xFFE0213C.toInt())
        if (code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) return
        listenAfter(minOf(30_000L, 1000L shl minOf(failures++, 5)))
    }

    private fun handle(said: String) {
        val a = agent
        if (a == null) { basic(said); return }
        a.hear(said)
        if (!a.active) shutdown() // whatever ended the agent ends the whole session
    }

    // ---- basic mode: the version 1.1 commands, used only when no AI server is set up ----

    private fun reply(text: String) = say(text) { idle() }

    private fun launch(words: String, intent: Intent) {
        if (session?.live != true) return
        if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) { reply("Please unlock your phone first"); return }
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            reply(words)
        } catch (e: Exception) {
            reply("I could not open that")
        }
    }

    private fun basic(said: String) {
        Prefs.addHistory(this, said)
        val s = said.lowercase(Locale.ROOT)
        val name = AppMatcher.appName(said)
        if (name != null) {
            val s = session ?: return
            val out = AndroidDevice(this, s).openApp(name)
            reply(if (out.ok) "Opening $name" else out.message)
        } else if (s.startsWith("search ")) {
            val q = said.substring(7).replaceFirst(Regex("^(on google |google )?(for )?", RegexOption.IGNORE_CASE), "")
            launch("Searching", Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q))))
        } else if (s.startsWith("send message")) {
            // Only fills the message. The user picks the contact and presses Send.
            launch("Choose a contact and press send", Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))
                .putExtra("sms_body", said.substring(12).trim()))
        } else if (s.contains("turn on wi-fi") || s.contains("turn on wifi") || s.contains("turn on wi fi")) {
            launch("Use the switch to turn on Wi-Fi", Intent(
                if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS))
        }
    }
}
