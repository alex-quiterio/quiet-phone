package dev.quiet.phone.application

import dev.quiet.phone.domain.Allowance
import dev.quiet.phone.domain.Clock
import dev.quiet.phone.domain.RulesRepository
import dev.quiet.phone.domain.UsageRepository

/** What should happen to the app in front. */
sealed interface Verdict {
    /** Nothing changed: leave any running timer alone. */
    data object Unchanged : Verdict

    /** The app may stay and has no allowance to watch. */
    data object Stay : Verdict

    /** The app is blocked or its allowance is used up. */
    data object SendHome : Verdict

    /** The app may stay; ask again when its allowance would run out. */
    data class CheckIn(val millis: Long) : Verdict
}

/**
 * Follows which app is in front, counts its time against its daily
 * allowance, blocks it until midnight when the allowance is used up, and
 * counts unlocks. It is told what happens on the phone and answers with a
 * [Verdict]; it touches nothing itself.
 *
 * @param uptime a clock that only moves forward, in milliseconds.
 */
class AllowanceTracker(
    private val usage: UsageRepository,
    private val rules: RulesRepository,
    private val clock: Clock,
    private val uptime: () -> Long
) {
    private var inFront: String? = null
    private var since = 0L
    private var beforeScreenOff: String? = null

    fun appCameToFront(packageName: String): Verdict {
        if (packageName == inFront) {
            return Verdict.Unchanged
        }
        return switchTo(packageName)
    }

    fun screenWentOff(): Verdict {
        beforeScreenOff = inFront
        return switchTo(null)
    }

    /** The same app is usually still in front after unlocking, and nothing says so. */
    fun phoneWasUnlocked(): Verdict {
        usage.countUnlock()
        if (inFront != null) {
            return Verdict.Unchanged
        }
        return switchTo(beforeScreenOff)
    }

    /** The time asked for by [Verdict.CheckIn] has passed. */
    fun checkIn(): Verdict {
        count()
        val packageName = inFront ?: return Verdict.Stay
        return judge(packageName)
    }

    private fun switchTo(packageName: String?): Verdict {
        count()
        inFront = packageName
        since = uptime()
        if (packageName == null) {
            return Verdict.Stay
        }
        if (rules.rules().isBlocked(packageName, clock.now())) {
            return Verdict.SendHome
        }
        return judge(packageName)
    }

    private fun judge(packageName: String): Verdict {
        val allowance = allowanceFor(packageName) ?: return Verdict.Stay
        val left = allowance.left(usage.usedToday(packageName))
        if (left > 0) {
            return Verdict.CheckIn(left)
        }
        for (app in usage.appsWithAllowance(packageName)) {
            rules.block(app, clock.nextMidnight())
        }
        return Verdict.SendHome
    }

    /** Adds the time since the last count to the app in front. */
    private fun count() {
        val packageName = inFront ?: return
        val now = uptime()
        if (allowanceFor(packageName) != null) {
            usage.addUsage(packageName, now - since)
        }
        since = now
    }

    /** The strictest allowance among the package's apps. */
    private fun allowanceFor(packageName: String): Allowance? = usage.appsWithAllowance(packageName)
        .mapNotNull { usage.allowanceOf(it) }
        .minByOrNull { it.minutesPerDay }
}
