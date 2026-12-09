package dev.quiet.phone.application

import dev.quiet.phone.domain.Clock
import dev.quiet.phone.domain.Incoming
import dev.quiet.phone.domain.RulesRepository
import dev.quiet.phone.domain.SilencedLog

/** Decides which notifications are dismissed, and remembers the ones that were. */
class NotificationFilter(private val rules: RulesRepository, private val log: SilencedLog, private val clock: Clock) {
    fun silences(incoming: Incoming): Boolean = rules.rules().silences(incoming, clock.now())

    /** True while any app is silenced at all. */
    fun silencesSome(): Boolean = rules.rules().silencesSome(clock.now())

    /** Notes a dismissed notification: the app, and its title when it has one. */
    fun record(app: String, title: String?) {
        val line = when {
            title.isNullOrBlank() -> app
            else -> "$app — $title"
        }
        log.add(line)
    }

    fun silenced(): List<String> = log.all()

    fun forget() = log.clear()

    /** Calls the listener when the rules change. Returns a function that stops it. */
    fun onRulesChanged(listener: () -> Unit): () -> Unit = rules.onRulesChanged(listener)
}
