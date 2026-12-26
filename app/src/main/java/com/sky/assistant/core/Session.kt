package com.sky.assistant.core

/**
 * One START..STOP span. The panel, agent, network client and screen control all hold the
 * same object, and nothing may act once it has ended. Only a new START makes a new one.
 */
class Session {
    @Volatile var live = true
        private set

    fun end() { live = false }
}

/**
 * Gestures Android is still performing. Android has no call that recalls a gesture already
 * sent, so after STOP its callback is dropped and can never lead to another action.
 */
class PendingGestures {
    private var generation = 0

    fun track(session: Session, done: (Outcome) -> Unit): (Outcome) -> Unit {
        val mine = generation
        var delivered = false
        return { outcome ->
            if (!delivered && mine == generation && session.live) {
                delivered = true
                done(outcome)
            }
        }
    }

    fun cancelAll() { generation++ }
}
