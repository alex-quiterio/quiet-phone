package dev.quiet.phone.domain

/** The rules the user has set. */
interface RulesRepository {
    var quietMode: Boolean

    /** The apps that stay in quiet mode. Null until first chosen. */
    var basic: Set<AppId>?

    /** Null when night mode is off. */
    var night: NightSchedule?

    /** The packages that stay at night. Null until first detected. */
    var nightPackages: Set<String>?

    fun block(app: AppId, until: Long)

    fun rules(): Rules

    /** Calls the listener when a rule changes. Returns a function that stops it. */
    fun onRulesChanged(listener: () -> Unit): () -> Unit
}

/** What the home screen shows and how apps open from it. */
interface HomeRepository {
    var favourites: List<AppId>

    /** Apps that open only after a short wait. */
    var paused: Set<AppId>

    /** The name of the chosen look, or null for the default. */
    var look: String?

    /** Whether the home screen has its fractal background. */
    var fractal: Boolean

    /** The line of intent under the clock, or null when there is none. */
    var intention: Intention?

    /** Whether the intention stays until changed. Otherwise it clears itself at midnight. */
    var intentionStays: Boolean

    /** The user's own name for an app, or null to use the app's. */
    fun nameOf(app: AppId): String?

    fun rename(app: AppId, name: String?)
}

/** Daily allowances, the time used against them today, and today's unlock count. */
interface UsageRepository {
    val unlocksToday: Int

    fun countUnlock()

    fun allowanceOf(app: AppId): Allowance?

    fun setAllowance(app: AppId, allowance: Allowance?)

    /** The apps of one package that have an allowance. */
    fun appsWithAllowance(packageName: String): List<AppId>

    fun usedToday(packageName: String): Long

    fun addUsage(packageName: String, millis: Long)
}

/** The notes written in the search field, newest first. */
interface NotesRepository {
    fun notes(): List<String>

    fun keep(note: String)

    /** Deletes the note at this place in the list. */
    fun drop(index: Int)
}

/** The notifications Quiet dismissed, newest first. */
interface SilencedLog {
    fun add(line: String)

    fun all(): List<String>

    fun clear()
}
