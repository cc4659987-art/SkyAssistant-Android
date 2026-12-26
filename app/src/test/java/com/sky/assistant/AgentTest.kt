package com.sky.assistant

import com.sky.assistant.core.*
import org.junit.Assert.*
import org.junit.Test

class AgentTest {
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
        val pending get() = jobs.size
    }

    private class Model : Llm {
        val requests = ArrayList<String>()
        val replies = ArrayList<(Result<String>) -> Unit>()
        var cancelled = 0
        override fun next(request: String, done: (Result<String>) -> Unit): Cancellable {
            requests.add(request); replies.add(done)
            return object : Cancellable { override fun cancel() { cancelled++ } }
        }
        fun reply(json: String) = replies.last()(Result.success(json))
    }

    private class Phone : Device {
        var screen = Screen("s1", "com.google.android.youtube",
            listOf(Node(1, "Button", "Search", clickable = true), Node(2, "Button", "Send", clickable = true)))
        val ran = ArrayList<Action>()
        var succeed = true
        var hold = false
        var finish: (() -> Unit)? = null
        override fun observe() = screen
        override fun appNames() = listOf("YouTube", "Chrome")
        override fun execute(action: Action, screen: Screen?, done: (Outcome) -> Unit) {
            ran.add(action)
            val expect = if (action.type == "launch_app" && action.app == "YouTube") "com.google.android.youtube" else ""
            val f = { done(Outcome(succeed, "", expect)) }
            if (hold) finish = f else f()
        }
    }

    private class Screenless : AgentUi {
        val said = ArrayList<String>()
        var last = State.STOPPED
        var speaking: (() -> Unit)? = null
        var holdSpeech = false
        override fun state(state: State, detail: String) { last = state }
        override fun say(text: String, then: () -> Unit) { said.add(text); if (holdSpeech) speaking = then else then() }
        override fun sendingScreen(on: Boolean) {}
        override fun taskEnded(command: String, usedText: Boolean) {}
    }

    private val clock = Clock()
    private val model = Model()
    private val phone = Phone()
    private val ui = Screenless()
    private val session = Session()
    private val agent = Agent(model, phone, clock, ui, session).also { it.start() }

    private val scroll = """{"type":"scroll","direction":"down"}"""
    private val open = """{"type":"launch_app","app":"YouTube"}"""
    private val done = """{"type":"done","summary":"Opened","verified":true}"""

    @Test fun rejectsInvalidActions() {
        val bad = listOf("hello", "[]", """{"type":"shell","cmd":"rm"}""", """{"type":"tap","node":1}""",
            """{"type":"tap","node":1.5,"screen":"s1"}""", """{"type":"scroll","direction":"sideways"}""",
            """{"type":"launch_app","app":"x","code":"run"}""", """{"type":"set_alarm","hour":25,"minute":0}""",
            """{"type":"type_text","node":1,"screen":"s1","text":5}""", """{"type":"open_settings","page":"root"}""")
        for (b in bad) assertThrows(b, InvalidAction::class.java) { Actions.parse(b) }
        assertEquals("tap", Actions.parse("""{"type":"tap","node":1,"screen":"s1"}""").type)
    }

    @Test fun repeatedInvalidRepliesEndTheTask() {
        agent.hear("do it"); repeat(3) { model.reply("""{"type":"shell"}""") }
        assertFalse(agent.busy); assertTrue(phone.ran.isEmpty())
    }

    @Test fun keepsContextForFollowUps() {
        agent.hear("open youtube"); model.reply(open); clock.advance(2000); model.reply(done)
        agent.hear("search Salaar")
        assertTrue(model.requests.last().contains("\"targetApp\":\"YouTube\""))
        assertTrue(model.requests.last().contains("open youtube"))
    }

    @Test fun sensitiveTapNeedsYes() {
        agent.hear("send it"); model.reply("""{"type":"tap","node":2,"screen":"s1"}""")
        assertTrue(agent.waitingForUser); assertTrue(phone.ran.isEmpty())
        agent.hear("yes"); assertEquals(1, phone.ran.size)
    }

    @Test fun sensitiveTapCancelledByAnythingElse() {
        agent.hear("send it"); model.reply("""{"type":"tap","node":2,"screen":"s1"}""")
        agent.hear("maybe"); assertTrue(phone.ran.isEmpty()); assertFalse(agent.busy)
    }

    @Test fun changedScreenCancelsConfirmedTap() {
        agent.hear("send it"); model.reply("""{"type":"tap","node":2,"screen":"s1"}""")
        phone.screen = Screen("s2", "com.other", emptyList())
        agent.hear("yes"); assertTrue(phone.ran.isEmpty())
    }

    @Test fun staleScreenIdIsNotTapped() {
        agent.hear("tap"); model.reply("""{"type":"tap","node":1,"screen":"old"}""")
        assertTrue(phone.ran.isEmpty())
    }

    @Test fun stopsAtTwelveActions() {
        agent.hear("scroll forever")
        repeat(12) { model.reply(scroll); clock.advance(1200) }
        model.reply(scroll)
        assertEquals(12, phone.ran.size); assertFalse(agent.busy)
    }

    @Test fun timesOutAfterSixtySeconds() {
        agent.hear("slow"); clock.advance(59_999); assertTrue(agent.busy)
        clock.advance(1); assertFalse(agent.busy); assertEquals(1, model.cancelled)
        model.reply(open); assertTrue(phone.ran.isEmpty())
    }

    @Test fun retriesOnlyRepeatableActionsTwice() {
        phone.succeed = false
        agent.hear("scroll"); model.reply(scroll); clock.advance(1400)
        assertEquals(3, phone.ran.size)
    }

    @Test fun neverRetriesATap() {
        phone.succeed = false
        agent.hear("tap"); model.reply("""{"type":"tap","node":1,"screen":"s1"}"""); clock.advance(700)
        assertEquals(1, phone.ran.size)
    }

    @Test fun stopWhileListening() {
        agent.hear("Stop!"); assertFalse(agent.active); assertEquals(State.STOPPED, ui.last)
        agent.hear("open youtube"); assertTrue(model.requests.isEmpty())
    }

    @Test fun stopDuringModelRequestIgnoresLateReply() {
        agent.hear("open youtube"); agent.hear("stop")
        assertEquals(1, model.cancelled)
        model.reply(open)
        assertTrue(phone.ran.isEmpty()); assertEquals(0, clock.pending); assertEquals(State.STOPPED, ui.last)
    }

    @Test fun stopDuringActionCancelsQueuedSteps() {
        phone.hold = true
        agent.hear("open youtube"); model.reply(open); agent.stop()
        phone.finish!!(); clock.advance(10_000)
        assertEquals(1, model.requests.size); assertEquals(1, phone.ran.size); assertEquals(0, clock.pending)
    }

    @Test fun stopCancelsPendingRetry() {
        phone.succeed = false
        agent.hear("scroll"); model.reply(scroll); agent.stop(); clock.advance(10_000)
        assertEquals(1, phone.ran.size)
    }

    @Test fun stopDuringSpeechNeverResumes() {
        ui.holdSpeech = true
        agent.hear("send it"); model.reply("""{"type":"tap","node":2,"screen":"s1"}""")
        agent.stop(); ui.speaking!!()
        assertFalse(agent.waitingForUser); assertEquals(State.STOPPED, ui.last); assertEquals(0, clock.pending)
    }

    @Test fun onlyANewStartBeginsANewSession() {
        agent.hear("open youtube"); model.reply(open); agent.stop()
        agent.start(); agent.hear("open youtube"); clock.advance(100_000)
        assertFalse(agent.active); assertEquals(1, model.requests.size) // the old session stays dead
        val fresh = Agent(model, phone, clock, ui, Session()).also { it.start() }
        assertEquals("", fresh.targetApp)
        fresh.hear("hello")
        assertTrue(model.requests.last().contains("\"recent\":[]"))
        model.replies.first()(Result.success(scroll)) // reply from the old session
        assertEquals(1, phone.ran.size)
    }

    @Test fun modelFailureIsReportedHonestly() {
        agent.hear("x"); model.replies.last()(Result.failure(Exception("Daily limit reached")))
        assertTrue(ui.said.last().contains("unavailable")); assertTrue(phone.ran.isEmpty())
    }

    @Test fun unverifiedResultIsNotClaimed() {
        agent.hear("x"); model.reply("""{"type":"done","summary":"Sent","verified":false}""")
        assertTrue(ui.said.last().contains("could not confirm"))
    }

    @Test fun protectsPrivateContent() {
        val s = Screen("s", "com.example", listOf(
            Node(1, "EditText", "my secret", editable = true),
            Node(2, "EditText", "hunter2", password = true),
            Node(3, "TextView", "Your OTP code is 482913"),
            Node(4, "TextView", "Card 4111 1111 1111 1111")))
        val out = Json.write(Privacy.screenForCloud(s))
        for (secret in listOf("my secret", "hunter2", "482913", "4111")) assertFalse(secret, out.contains(secret))
        val bank = Screen("b", "com.sbi.yono.bank", listOf(Node(1, "TextView", "Balance 500")))
        assertFalse(Json.write(Privacy.screenForCloud(bank)).contains("Balance"))
    }

    @Test fun blocksControlOfBankingApps() {
        phone.screen = Screen("s1", "net.one97.paytm", listOf(Node(1, "Button", "Next", clickable = true)))
        agent.hear("tap next"); model.reply("""{"type":"tap","node":1,"screen":"s1"}""")
        assertTrue(phone.ran.isEmpty()); assertFalse(agent.busy)
    }

    @Test fun followUpRunsInTheSameApp() {
        agent.hear("open youtube"); model.reply(open); clock.advance(2000); model.reply(done)
        agent.hear("scroll down"); model.reply(scroll)
        assertEquals("scroll", phone.ran.last().type); assertEquals("YouTube", agent.targetApp)
        assertTrue(model.requests.last().contains("com.google.android.youtube"))
    }

    @Test fun confirmationRules() {
        fun tap(pkg: String, vararg texts: String): Boolean {
            val nodes = texts.mapIndexed { i, t -> Node(i, "Button", t, clickable = true) }
            return Confirm.needed(Action("tap"), Screen("s", pkg, nodes), nodes.last())
        }
        assertTrue(tap("com.whatsapp", "Send"))
        assertTrue(tap("com.gallery", "Delete this photo?", "OK"))
        assertTrue(tap("com.android.settings", "Settings", "Display", "Sound", "Security"))
        assertFalse(tap("com.android.settings", "Settings", "Wi-Fi", "Bluetooth", "Display"))
        assertFalse(tap("com.recorder", "Voice recorder"))
        assertFalse(tap("com.google.android.youtube", "Salaar trailer"))
    }

    @Test fun stopIsFoundInsideOverheardSpeech() {
        assertTrue(Words.hasStop("Opening YouTube stop"))
        assertTrue(Words.hasStop("searching, cancel!"))
        assertTrue(Words.hasStop("యూట్యూబ్ ఆపు"))
        assertFalse(Words.hasStop("Assistant stopped"))
        assertFalse(Words.hasStop("Opening the bus stopwatch"))
        assertFalse(Words.isStop("Opening YouTube stop"))
    }

    // ---- STOP ----

    @Test fun recognisesStopPhrases() {
        for (p in listOf("Stop", "Please stop now", "Assistant, stop", "Stop this task", "Cancel everything",
            "can you stop it please", "stop what you're doing", "ఇక ఆపు", "దయచేసి ఆపండి", "క్యాన్సల్ చేయి"))
            assertTrue(p, Words.isStop(p))
        for (p in listOf("stop the music", "cancel my subscription", "don't stop", "do not cancel",
            "search for the bus stop", "stopwatch", "unstoppable", "వీడియో ఆపు", "please", "open youtube"))
            assertFalse(p, Words.isStop(p))
    }

    @Test fun politeStopEndsABusyTaskAndIsNotSentToTheModel() {
        agent.hear("open youtube"); agent.hear("Please stop now")
        assertFalse(agent.active); assertFalse(session.live)
        assertEquals(1, model.requests.size); assertFalse(model.requests[0].contains("stop now"))
    }

    @Test fun stopWhileWaitingForConfirmation() {
        agent.hear("send it"); model.reply("""{"type":"tap","node":2,"screen":"s1"}""")
        agent.hear("cancel everything"); agent.hear("yes"); clock.advance(100_000)
        assertTrue(phone.ran.isEmpty()); assertFalse(agent.active); assertEquals(0, clock.pending)
    }

    @Test fun endedSessionBlocksCallbacksEvenBeforeAgentStop() {
        agent.hear("open youtube"); session.end(); model.reply(open); clock.advance(100_000)
        assertTrue(phone.ran.isEmpty())
    }

    @Test fun gestureCallbackAfterStopIsDropped() {
        val gestures = PendingGestures()
        var calls = 0
        val first = gestures.track(session) { calls++ }
        first(Outcome(true, "")); first(Outcome(true, ""))
        assertEquals(1, calls)
        val running = gestures.track(session) { calls++ }
        session.end(); running(Outcome(true, ""))
        assertEquals(1, calls)
        val other = Session()
        val cancelled = gestures.track(other) { calls++ }
        gestures.cancelAll(); cancelled(Outcome(true, ""))
        assertEquals(1, calls)
    }

    // ---- confirmation and safety ----

    private val tapSend = """{"type":"tap","node":2,"screen":"s1","sensitive":false}"""

    @Test fun modelCannotSwitchConfirmationOff() {
        agent.hear("x"); model.reply(tapSend)
        assertTrue(agent.waitingForUser); assertTrue(phone.ran.isEmpty())
        assertTrue(ui.said.last().contains("tap Send"))
    }

    @Test fun ambiguousRepliesAreNotConsent() {
        for (reply in listOf("ok", "సరే", "yes but no", "yes send it to mom", "sure maybe")) {
            agent.hear("x"); model.reply(tapSend); agent.hear(reply)
            assertTrue(reply, phone.ran.isEmpty()); assertFalse(agent.busy)
        }
    }

    @Test fun anyScreenChangeCancelsAConfirmedAction() {
        agent.hear("x"); model.reply(tapSend)
        // Same app and same button, but something else on screen is different.
        phone.screen = phone.screen.copy(id = "s2", nodes = phone.screen.nodes + Node(3, "TextView", "To: someone else"))
        agent.hear("yes")
        assertTrue(phone.ran.isEmpty()); assertTrue(ui.said.last().contains("screen changed"))
    }

    @Test fun sidewaysSwipeAsksWhereItCanChangeThings() {
        fun swipe(pkg: String, direction: String) =
            Confirm.needed(Action("swipe", direction = direction), Screen("s", pkg, emptyList()), null)
        assertTrue(swipe("com.android.settings", "left"))
        assertTrue(swipe("com.google.android.gm", "right"))
        assertFalse(swipe("com.android.settings", "down"))
        assertFalse(swipe("com.google.android.youtube", "left"))
    }

    @Test fun consequentialControlsNeedConfirmation() {
        fun tap(pkg: String, node: Node) = Confirm.needed(Action("tap"), Screen("s", pkg, listOf(node)), node)
        for (label in listOf("Submit", "Delete", "Pay", "Place order", "Subscribe", "Share", "Install",
            "Uninstall", "Allow", "While using the app", "Turn off", "Sign out", "₹499"))
            assertTrue(label, tap("com.example.app", Node(1, "Button", label, clickable = true)))
        assertTrue(tap("com.android.settings", Node(1, "LinearLayout", "Mobile data", clickable = true, checkable = true)))
        assertTrue(tap("com.whatsapp", Node(1, "ImageButton", clickable = true)))
        for (label in listOf("Home", "Next video", "Search", "Clear search"))
            assertFalse(label, tap("com.example.app", Node(1, "Button", label, clickable = true)))
        fun submit(desc: String) = Node(1, "EditText", desc = desc, editable = true).let {
            Confirm.needed(Action("type_text", submit = true), Screen("s", "com.example.app", listOf(it)), it)
        }
        assertFalse(submit("Search YouTube"))
        assertTrue(submit("Add a comment"))
    }

    @Test fun passwordFieldIsNeverTypedInto() {
        phone.screen = Screen("s1", "com.example", listOf(Node(1, "EditText", password = true, editable = true)))
        agent.hear("x"); model.reply("""{"type":"type_text","node":1,"screen":"s1","text":"abc"}""")
        assertTrue(phone.ran.isEmpty())
    }

    @Test fun alarmIsConfirmedAndNotClaimedAsSaved() {
        agent.hear("alarm at seven thirty")
        model.reply("""{"type":"set_alarm","hour":7,"minute":30}""")
        assertTrue(phone.ran.isEmpty()); assertTrue(ui.said.last().contains("07:30"))
        phone.screen = Screen("s2", "com.other", emptyList()) // unrelated to the alarm
        agent.hear("yes")
        assertEquals("set_alarm", phone.ran.single().type)
        assertTrue(ui.said.last().contains("check it there")); assertFalse(agent.busy)
    }

    // ---- verification and context ----

    @Test fun launchThatDidNotComeToFrontIsNotClaimed() {
        phone.screen = Screen("s1", "com.other", emptyList())
        agent.hear("open youtube"); model.reply(open); clock.advance(2000)
        assertEquals("", agent.targetApp)
        model.reply(done)
        assertTrue(ui.said.last().contains("could not confirm"))
    }

    @Test fun launchWithoutScreenAccessSaysItCannotSee() {
        val blind = object : Device by phone { override fun observe(): Screen? = null }
        val a = Agent(model, blind, clock, ui, Session()).also { it.start() }
        a.hear("open youtube"); model.reply(open); clock.advance(2000); model.reply(done)
        assertTrue(ui.said.last().contains("cannot see"))
    }

    @Test fun tapThatChangesNothingIsNotClaimed() {
        agent.hear("x"); model.reply("""{"type":"tap","node":1,"screen":"s1"}"""); clock.advance(1200)
        assertTrue(model.requests.last().contains("no visible change"))
        model.reply(done)
        assertTrue(ui.said.last().contains("could not confirm"))
    }

    @Test fun searchStaysInTheAppUnlessGoogleIsNamed() {
        agent.hear("open youtube"); model.reply(open); clock.advance(2000); model.reply(done)
        val web = """{"type":"web_search","query":"Salaar"}"""
        agent.hear("search Salaar movie"); model.reply(web)
        assertEquals(1, phone.ran.size) // refused: only the launch has run
        assertTrue(model.requests.last().contains("search inside YouTube"))
        model.reply("""{"type":"fail","reason":"x"}""")
        agent.hear("search Salaar on Google"); model.reply(web)
        assertEquals("web_search", phone.ran.last().type); assertEquals("web browser", agent.targetApp)
    }

    @Test fun namingAnotherAppSwitchesContext() {
        agent.hear("open youtube"); model.reply(open); clock.advance(2000); model.reply(done)
        phone.screen = Screen("s2", "com.android.chrome", emptyList())
        agent.hear("open chrome"); model.reply("""{"type":"launch_app","app":"Chrome"}""")
        assertEquals("Chrome", agent.targetApp)
    }

    @Test fun limitsCannotBeRaised() {
        val l = Limits(100, 999_999, 9)
        assertEquals(12, l.maxActions); assertEquals(60_000L, l.maxMillis); assertEquals(2, l.maxRetries)
    }
}
