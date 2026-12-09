package dev.quiet.phone.application

import dev.quiet.phone.domain.Allowance
import dev.quiet.phone.domain.App
import dev.quiet.phone.domain.AppId
import dev.quiet.phone.domain.AppSearch
import dev.quiet.phone.domain.Clock
import dev.quiet.phone.domain.HomeRepository
import dev.quiet.phone.domain.Intention
import dev.quiet.phone.domain.Mode
import dev.quiet.phone.domain.NightSchedule
import dev.quiet.phone.domain.RulesRepository
import dev.quiet.phone.domain.UsageRepository

/** Everything the home screen can ask for or change. */
class Launcher(
    private val rules: RulesRepository,
    private val home: HomeRepository,
    private val usage: UsageRepository,
    private val clock: Clock
) {
    var quietMode: Boolean
        get() = rules.quietMode
        set(value) {
            rules.quietMode = value
        }

    var night: NightSchedule?
        get() = rules.night
        set(value) {
            rules.night = value
        }

    var fractal: Boolean
        get() = home.fractal
        set(value) {
            home.fractal = value
        }

    var look: String?
        get() = home.look
        set(value) {
            home.look = value
        }

    var intentionStays: Boolean
        get() = home.intentionStays
        set(value) {
            home.intentionStays = value
        }

    val unlocksToday: Int get() = usage.unlocksToday

    fun mode(): Mode = rules.rules().mode(clock.now())

    // ---- first run ----

    fun needsSetup(): Boolean = rules.basic == null || rules.nightPackages == null

    /** Chooses the basic and night apps from what the phone itself uses. */
    fun setUp(all: List<App>, basicPackages: Set<String>, nightPackages: Set<String>) {
        if (rules.basic == null) {
            rules.basic = all.filter { it.id.packageName in basicPackages }.map { it.id }.toSet()
        }
        if (rules.nightPackages == null) {
            rules.nightPackages = nightPackages
        }
    }

    // ---- which apps ----

    fun available(all: List<App>): List<App> = rules.rules().available(all, clock.now())

    fun search(all: List<App>, query: String): List<App> = AppSearch.find(available(all), query)

    /** The apps on the home screen: the favourites, or at night simply the night apps. */
    fun onHome(all: List<App>): List<App> {
        val now = available(all)
        if (mode() == Mode.NIGHT) {
            return now
        }
        val byId = now.associateBy { it.id }
        return home.favourites.mapNotNull { byId[it] }
    }

    // ---- home screen ----

    fun isOnHome(app: App): Boolean = app.id in home.favourites

    fun homeIsFull(): Boolean = home.favourites.size >= MAX_ON_HOME

    fun addToHome(app: App) {
        if (!isOnHome(app) && !homeIsFull()) {
            home.favourites = home.favourites + app.id
        }
    }

    fun removeFromHome(app: App) {
        home.favourites = home.favourites - app.id
    }

    fun moveOnHome(app: App, by: Int) {
        val order = home.favourites.toMutableList()
        val from = order.indexOf(app.id)
        val to = from + by
        if (from >= 0 && to in order.indices) {
            order.removeAt(from)
            order.add(to, app.id)
            home.favourites = order
        }
    }

    fun rename(app: App, name: String?) = home.rename(app.id, name)

    // ---- intention ----

    /** The line of intent to show now, or null: none written, or yesterday's and it does not stay. */
    fun intention(): String? = home.intention?.takeIf { it.shows(clock.now(), home.intentionStays) }?.text

    /** Writes the line of intent for today. An empty line takes it away. */
    fun intend(text: String) {
        val line = text.replace('\n', ' ').trim()
        home.intention = when {
            line.isEmpty() -> null
            else -> Intention(line, clock.nextMidnight())
        }
    }

    // ---- friction ----

    fun opensAfterPause(app: App): Boolean = app.id in home.paused

    fun setPause(app: App, on: Boolean) {
        home.paused = when {
            on -> home.paused + app.id
            else -> home.paused - app.id
        }
    }

    fun allowanceOf(app: App): Allowance? = usage.allowanceOf(app.id)

    fun setAllowance(app: App, allowance: Allowance?) = usage.setAllowance(app.id, allowance)

    fun isBlocked(app: App): Boolean = app.id in blocks()

    /** The running blocks and when each ends. */
    fun blocks(): Map<AppId, Long> = rules.rules().blocks(clock.now())

    fun blockFor(app: App, hours: Int) = rules.block(app.id, clock.now().millis + hours * MILLIS_PER_HOUR)

    // ---- quiet mode ----

    fun basic(): Set<AppId> = rules.basic.orEmpty()

    fun isBasic(app: App): Boolean = app.id in basic()

    fun chooseBasic(apps: Set<AppId>) {
        rules.basic = apps
    }

    fun setBasic(app: App, on: Boolean) {
        rules.basic = when {
            on -> basic() + app.id
            else -> basic() - app.id
        }
    }

    companion object {
        const val MAX_ON_HOME = 6
        private const val MILLIS_PER_HOUR = 3_600_000L
    }
}
