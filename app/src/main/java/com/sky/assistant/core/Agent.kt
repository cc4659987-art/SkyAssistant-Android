package com.sky.assistant.core

interface Cancellable { fun cancel() }

/** All callbacks arrive on the same thread that drives the agent. */
interface Llm { fun next(request: String, done: (Result<String>) -> Unit): Cancellable }

/** [app] is the package that should now be in front, when a launch knows it. */
data class Outcome(val ok: Boolean, val message: String, val app: String = "")

interface Device {
    fun observe(): Screen?
    fun appNames(): List<String>
    fun execute(action: Action, screen: Screen?, done: (Outcome) -> Unit)
    fun localTime(): String = ""
    fun appLabel(pkg: String): String = pkg.substringAfterLast('.')
}

interface Scheduler {
    fun now(): Long
    fun after(millis: Long, run: () -> Unit): Cancellable
}

enum class State { LISTENING, THINKING, ACTING, SPEAKING, ASKING, STOPPED }

interface AgentUi {
    fun state(state: State, detail: String)
    fun say(text: String, then: () -> Unit)
    fun sendingScreen(on: Boolean)
    fun taskEnded(command: String, usedText: Boolean)
}

class Limits(maxActions: Int = 12, maxMillis: Long = 60_000, maxRetries: Int = 2) {
    // Configurable only downward or to these hard caps. The model has no access to them.
    val maxActions = maxActions.coerceIn(1, 12)
    val maxMillis = maxMillis.coerceIn(1_000, 60_000)
    val maxRetries = maxRetries.coerceIn(0, 2)
}

class Agent(
    private val llm: Llm, private val device: Device, private val clock: Scheduler,
    private val ui: AgentUi, private val session: Session = Session(),
    private val limits: Limits = Limits(), private val language: String = "en-IN"
) {
    private val ON_SCREEN = setOf("tap", "type_text", "scroll", "swipe", "navigate")
    private class Check(val type: String, val before: String?, val app: String, val name: String, val previous: String)

    var active = false; private set
    var busy = false; private set
    var waitingForUser = false; private set

    private var ticket = 0 // changes on every task end and STOP; old callbacks are dropped
    private var request: Cancellable? = null
    private var deadline: Cancellable? = null
    private var delayed: Cancellable? = null
    private var timeLeft = 0L
    private var startedAt = 0L
    private var actions = 0
    private var invalid = 0
    private var command = ""
    private var usedText = false
    private var verified = true
    private var unseenLaunch = ""
    private var check: Check? = null
    private var pending: Triple<Action, Screen?, Node?>? = null
    private val repeats = HashMap<String, Int>()

    // Session context: lives only until STOP.
    var targetApp = ""; private set
    private val turns = ArrayList<String>()
    private val results = ArrayList<String>()

    private fun te(en: String, telugu: String) = if (language.startsWith("te")) telugu else en
    private fun current(t: Int) = t == ticket && active && session.live

    /** Does nothing on an ended session: a restart needs a new Session and Agent. */
    fun start() {
        if (!session.live || active) return
        active = true
        ui.state(State.LISTENING, "")
    }

    /** Local and immediate. Never waits for the model or the network. */
    fun stop() {
        session.end()
        active = false
        cancelTask()
        targetApp = ""
        turns.clear()
        ui.sendingScreen(false)
        ui.state(State.STOPPED, "")
    }

    private fun cancelTask() {
        ticket++
        request?.cancel(); request = null
        deadline?.cancel(); deadline = null
        delayed?.cancel(); delayed = null
        busy = false
        waitingForUser = false
        pending = null
        check = null
        command = ""
        results.clear()
        repeats.clear()
    }

    fun hear(text: String) {
        if (!active || !session.live) return
        if (Words.isStop(text)) { stop(); return }
        if (waitingForUser) { answer(text); return }
        if (busy) return // only STOP interrupts a running task
        busy = true
        command = text.take(500)
        usedText = false
        actions = 0
        invalid = 0
        verified = true
        unseenLaunch = ""
        timeLeft = limits.maxMillis
        runClock()
        step()
    }

    private fun runClock() {
        val t = ticket
        startedAt = clock.now()
        deadline = clock.after(timeLeft) { if (current(t)) end(te("That took too long, so I stopped the task.", "ఎక్కువ సమయం పట్టింది, పని ఆపేశాను.")) }
    }

    private fun pauseClock() {
        deadline?.cancel(); deadline = null
        timeLeft = (timeLeft - (clock.now() - startedAt)).coerceAtLeast(1)
    }

    private fun answer(text: String) {
        waitingForUser = false
        delayed?.cancel()
        val p = pending
        pending = null
        if (p == null) { // answer to a question from the model
            results.add("user answered: ${text.take(300)}")
            runClock(); step(); return
        }
        if (!Words.isYes(text)) { end(te("Okay, I cancelled it.", "సరే, రద్దు చేశాను.")); return }
        var (action, screen, _) = p
        if (screen != null && action.type in ON_SCREEN) {
            // Only on exactly the screen the user was asked about.
            val fresh = device.observe()
            if (fresh == null || fresh.fingerprint != screen!!.fingerprint) {
                end(te("The screen changed, so I did not do it.", "స్క్రీన్ మారింది, అందుకే చేయలేదు.")); return
            }
            screen = fresh
            if (action.screen.isNotEmpty()) action = action.copy(screen = fresh.id)
        }
        runClock()
        // A confirmed action is done once: no automatic retry.
        run(action, screen, limits.maxRetries)
    }

    private fun step() {
        if (!active || !busy || !session.live) return
        val t = ticket
        ui.state(State.THINKING, "")
        val screen = device.observe()
        verify(screen)
        val body = Json.write(mapOf(
            "command" to command, "language" to language, "targetApp" to targetApp,
            "recent" to turns.takeLast(6), "results" to results.takeLast(12),
            "apps" to device.appNames(), "time" to device.localTime(), "screen" to screen?.let { Privacy.screenForCloud(it) },
            "actionsLeft" to limits.maxActions - actions
        ))
        if (screen != null && !Privacy.sensitiveApp(screen.pkg)) ui.sendingScreen(true)
        request = llm.next(body) { reply ->
            if (!current(t)) return@next // late response: ignore
            request = null
            ui.sendingScreen(false)
            reply.fold({ handle(it, screen) }, {
                end(te("The AI service is unavailable. ", "AI సేవ అందుబాటులో లేదు. ") + (it.message ?: ""))
            })
        }
    }

    /** What the screen shows about the last action. An accepted request is not proof. */
    private fun verify(now: Screen?) {
        val c = check ?: return
        check = null
        val launch = c.type == "launch_app"
        val seen: Boolean? = when {
            now == null -> null
            launch -> if (c.app.isEmpty()) null else now.pkg == c.app
            c.type == "open_settings" -> now.pkg.contains("settings") || now.fingerprint != c.before
            else -> c.before?.let { now.fingerprint != it }
        }
        verified = seen == true
        results.add("check: " + when {
            seen == null -> "cannot see whether it worked"
            launch -> "${c.name} is " + if (seen) "in front" else "not in front"
            seen -> "the screen changed"
            else -> "no visible change"
        })
        if (launch) {
            unseenLaunch = if (seen == null) c.name else ""
            if (seen == false) targetApp = c.previous
        }
    }

    private fun reject(why: String) {
        if (++invalid > 2) end(te("The AI sent an instruction I cannot accept.", "AI పంపిన సూచనను అంగీకరించలేను."))
        else { results.add("rejected: $why"); step() }
    }

    /** "Search X" while using an app means inside it, unless the user names Google or the web. */
    private fun leavesApp(): Boolean =
        targetApp.isNotEmpty() && !Regex("chrome|browser|google", RegexOption.IGNORE_CASE).containsMatchIn(targetApp) &&
            Regex("^\\s*(?:please )?(?:search|find|look for)\\b|వెతుకు|వెతకండి|సెర్చ్", RegexOption.IGNORE_CASE).containsMatchIn(command) &&
            !Regex("google|\\bweb\\b|internet|online|chrome|browser|గూగుల్|ఇంటర్నెట్", RegexOption.IGNORE_CASE).containsMatchIn(command)

    private fun handle(raw: String, screen: Screen?) {
        val a = try { Actions.parse(raw) } catch (e: InvalidAction) { reject(e.message ?: "invalid"); return }
        when (a.type) {
            "done" -> end(when {
                unseenLaunch.isNotEmpty() -> te("I asked Android to open $unseenLaunch, but I cannot see if it did.",
                    "$unseenLaunch తెరవమని అడిగాను, కానీ తెరుచుకుందో చూడలేను.")
                a.verified && verified -> a.summary
                else -> te("I could not confirm this worked. ", "పని జరిగిందో నిర్ధారించలేకపోయాను. ") + a.summary
            })
            "fail" -> end(a.reason)
            "ask_user" -> ask(a.question, null)
            else -> {
                if (actions >= limits.maxActions) { end(te("I reached the step limit.", "దశల పరిమితి చేరింది.")); return }
                if (a.type == "web_search" && leavesApp()) { reject("search inside $targetApp, not the web"); return }
                var node: Node? = null
                if (a.node >= 0) {
                    node = if (screen != null && a.screen == screen.id) screen.nodes.firstOrNull { it.id == a.node } else null
                    if (node == null || node.password) {
                        actions++; verified = false
                        results.add("${a.type} failed: control not available")
                        step(); return
                    }
                }
                val key = "${a.type}|${node?.signature}|${a.text}|${a.direction}|${a.app}"
                val count = (repeats[key] ?: 0) + 1
                repeats[key] = count
                if (count > 3 && a.type != "scroll" && a.type != "swipe" && a.type != "navigate") {
                    end(te("I kept repeating the same step, so I stopped.", "ఒకే దశ పునరావృతమైంది, ఆపేశాను.")); return
                }
                if (blocked(a, screen)) return
                if (Confirm.needed(a, screen, node)) ask(question(a, screen, node), Triple(a, screen, node))
                else run(a, screen, 0)
            }
        }
    }

    private fun blocked(a: Action, screen: Screen?): Boolean {
        if (a.type !in ON_SCREEN || a.type == "navigate" || screen == null || !Privacy.sensitiveApp(screen.pkg)) return false
        end(te("I do not control banking or password apps.", "బ్యాంకింగ్, పాస్‌వర్డ్ యాప్‌లను నియంత్రించను."))
        return true
    }

    /** Says exactly what would happen. */
    private fun question(a: Action, screen: Screen?, node: Node?): String {
        val app = screen?.let { device.appLabel(it.pkg) } ?: ""
        val name = node?.let { it.text.ifEmpty { it.desc }.ifEmpty { it.viewId.replace('_', ' ') } }?.trim()?.take(60)
            ?.ifEmpty { null }
        val at = "%02d:%02d".format(a.hour, a.minute)
        val en = when (a.type) {
            "set_alarm" -> "Set an alarm for $at" + (if (a.label.isEmpty()) "" else " named ${a.label}") + "?"
            "tap" -> "Should I tap " + (name ?: "an unnamed button") + " in $app?"
            "type_text" -> "Should I type \"${a.text.take(60)}\"" + (if (a.submit) " and submit it" else "") + " in $app?"
            "swipe", "scroll" -> "Should I swipe ${a.direction} in $app? It may change something."
            "launch_app" -> "Should I open ${a.app}?"
            else -> "Should I do this: ${a.type.replace('_', ' ')}?"
        }
        val telugu = when (a.type) {
            "set_alarm" -> "$at కి అలారం పెట్టాలా?"
            "tap" -> "$app లో " + (name ?: "పేరు లేని బటన్") + " నొక్కాలా?"
            "type_text" -> "$app లో \"${a.text.take(60)}\" టైప్ చేయాలా?"
            "swipe", "scroll" -> "$app లో స్వైప్ చేయాలా?"
            else -> "ఇది చేయాలా?"
        }
        return te("$en Say yes or no.", "$telugu అవును లేదా వద్దు చెప్పండి.")
    }

    private fun ask(question: String, action: Triple<Action, Screen?, Node?>?) {
        pauseClock()
        val t = ticket
        pending = action
        ui.state(State.ASKING, question)
        ui.say(question) {
            if (!current(t)) return@say
            waitingForUser = true
            ui.state(State.ASKING, question)
            delayed = clock.after(30_000) { if (current(t)) end(te("No answer, so I cancelled it.", "సమాధానం లేదు, రద్దు చేశాను.")) }
        }
    }

    private fun run(a: Action, screen: Screen?, attempt: Int) {
        if (!active || !busy || !session.live) return
        if (blocked(a, screen)) return
        if (actions >= limits.maxActions) { end(te("I reached the step limit.", "దశల పరిమితి చేరింది.")); return }
        actions++
        val t = ticket
        if (a.type == "type_text") usedText = true
        ui.state(State.ACTING, a.type.replace('_', ' '))
        device.execute(a, screen) { out ->
            if (!current(t)) return@execute
            if (!out.ok && a.repeatable && attempt < limits.maxRetries) {
                delayed = clock.after(700) {
                    if (!current(t)) return@after
                    // Fresh screen first. Old control numbers mean nothing on it.
                    val fresh = device.observe()
                    val again = a.copy(node = -1, screen = "")
                    if (Confirm.needed(again, fresh, null)) { verified = false; step() }
                    else run(again, fresh, attempt + 1)
                }
                return@execute
            }
            if (a.type == "set_alarm") {
                // The clock app owns the alarm; Android does not report whether it was saved.
                end(if (out.ok) te("I sent the alarm to your clock app. Please check it there.", "అలారం క్లాక్ యాప్‌కి పంపాను. అక్కడ సరిచూడండి.")
                    else te("I could not open the clock app.", "క్లాక్ యాప్ తెరవలేకపోయాను."))
                return@execute
            }
            verified = false
            results.add("${a.type} ${if (out.ok) "was accepted" else "failed"}: ${out.message}")
            if (out.ok) {
                check = Check(a.type, screen?.fingerprint, out.app, a.app, targetApp)
                if (a.type == "launch_app") targetApp = a.app
                if (a.type == "web_search") targetApp = "web browser"
            }
            delayed = clock.after(if (a.type == "launch_app") 2000L else 1200L) { if (current(t)) step() }
        }
    }

    private fun end(message: String) {
        val done = command
        val text = usedText
        turns.add("user: ${if (text) "(text entry task)" else done} -> ${if (text) "finished" else message}".take(300))
        if (turns.size > 6) turns.removeAt(0)
        cancelTask()
        ui.sendingScreen(false)
        ui.taskEnded(done, text)
        val t = ticket
        ui.state(State.SPEAKING, message)
        ui.say(message) { if (current(t)) ui.state(State.LISTENING, "") }
    }
}
