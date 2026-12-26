package com.sky.assistant

import com.sky.assistant.core.*
import org.junit.Assert.*
import org.junit.Test

class VoiceTest {
    private class Clock : Scheduler {
        var time = 0L
        private val jobs = ArrayList<Pair<Long, () -> Unit>>()
        override fun now() = time
        override fun after(millis: Long, run: () -> Unit): Cancellable {
            val job = (time + millis) to run
            jobs.add(job)
            return object : Cancellable { override fun cancel() { jobs.removeAll { it === job } } }
        }
        fun advance(ms: Long) {
            val end = time + ms
            while (true) {
                val next = jobs.filter { it.first <= end }.minByOrNull { it.first } ?: break
                jobs.removeAll { it === next }
                time = next.first
                next.second()
            }
            time = end
        }
    }

    private class Engine(val languages: Set<String>) : VoiceEngine {
        lateinit var ready: (Boolean) -> Unit
        lateinit var finished: (String, Boolean) -> Unit
        var language = ""
        var accepts = true
        var stops = 0
        var closed = false
        val spoken = ArrayList<Triple<String, String, Float>>() // text, id, rate
        override fun init(ready: (Boolean) -> Unit, finished: (String, Boolean) -> Unit) {
            this.ready = ready; this.finished = finished
        }
        override fun setLanguage(tag: String) = (tag in languages).also { if (it) language = tag }
        override fun speak(text: String, id: String, rate: Float) = accepts.also { if (it) spoken.add(Triple(text, id, rate)) }
        override fun muted() = false
        override fun stop() { stops++ }
        override fun shutdown() { closed = true }
    }

    private val clock = Clock()
    private var engine = Engine(setOf("en-IN"))
    private val voice = Voice({ engine }, clock)
    private val results = ArrayList<Boolean>()

    private fun say(text: String = "Hello", language: String = "en-IN") = voice.say(text, language) { results.add(it) }

    @Test fun usesTheSlowerDefaultAndTheChosenRate() {
        say(); engine.ready(true)
        assertEquals(0.85f, engine.spoken[0].third)
        engine.finished(engine.spoken[0].second, true)
        voice.rate = 0.7f; say()
        assertEquals(0.7f, engine.spoken[1].third)
        voice.rate = 9f; assertEquals(1.5f, voice.rate)
        assertEquals(listOf(true), results)
    }

    @Test fun missingTeluguIsReportedAndNotReadInEnglish() {
        engine = Engine(setOf("en-IN", "en-US"))
        say("నమస్కారం", "te-IN"); engine.ready(true)
        assertTrue(engine.spoken.isEmpty()); assertTrue(voice.status.contains("Telugu"))
        clock.advance(10_000)
        assertEquals(listOf(false), results); assertTrue(voice.problem!!.contains("Telugu"))
    }

    @Test fun englishFallbackIsSaidOutLoudAndReported() {
        engine = Engine(setOf("en-US"))
        say(); engine.ready(true)
        assertEquals("en-US", engine.language); assertTrue(voice.problem!!.contains("US English"))
    }

    @Test fun initialisationFailureIsReportedAndRetriedNextTime() {
        say(); engine.ready(false)
        assertTrue(engine.closed); clock.advance(10_000); assertEquals(listOf(false), results)
        engine = Engine(setOf("en-IN")); say(); engine.ready(true)
        assertEquals(1, engine.spoken.size)
    }

    @Test fun speechErrorAndTimeoutEndTheWait() {
        say(); engine.ready(true); engine.finished(engine.spoken[0].second, false)
        assertEquals(listOf(false), results); assertEquals("Speech failed", voice.status)
        say(); clock.advance(60_000)
        assertEquals(listOf(false, false), results); assertEquals("Speech timed out", voice.status)
    }

    @Test fun refusedSpeechDoesNotCountAsSpoken() {
        engine.accepts = false
        say(); engine.ready(true); clock.advance(10_000)
        assertEquals(listOf(false), results); assertTrue(engine.closed)
    }

    @Test fun stopCancelsEveryCallback() {
        say(); engine.ready(true)
        voice.stop()
        engine.finished(engine.spoken[0].second, true); clock.advance(100_000)
        assertTrue(results.isEmpty()); assertTrue(engine.stops > 0)
    }

    @Test fun stopBeforeTheEngineIsReadyMeansNothingIsSpoken() {
        say(); voice.stop(); engine.ready(true); clock.advance(100_000)
        assertTrue(engine.spoken.isEmpty()); assertTrue(results.isEmpty())
    }
}
