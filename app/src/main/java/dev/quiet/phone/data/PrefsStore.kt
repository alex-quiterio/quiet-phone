package dev.quiet.phone.data

import android.content.Context
import android.content.SharedPreferences
import android.text.format.DateFormat
import dev.quiet.phone.domain.Allowance
import dev.quiet.phone.domain.AppId
import dev.quiet.phone.domain.Clock
import dev.quiet.phone.domain.HomeRepository
import dev.quiet.phone.domain.Intention
import dev.quiet.phone.domain.NightSchedule
import dev.quiet.phone.domain.NotesRepository
import dev.quiet.phone.domain.Rules
import dev.quiet.phone.domain.RulesRepository
import dev.quiet.phone.domain.SilencedLog
import dev.quiet.phone.domain.UsageRepository

/** Everything Quiet remembers, kept on the phone in SharedPreferences. */
class PrefsStore(context: Context, private val clock: Clock) :
    RulesRepository,
    HomeRepository,
    UsageRepository,
    NotesRepository,
    SilencedLog {
    private val prefs = context.getSharedPreferences("quiet", Context.MODE_PRIVATE)
    private val names = context.getSharedPreferences("quiet_names", Context.MODE_PRIVATE)
    private val allowances = context.getSharedPreferences("quiet_allowance", Context.MODE_PRIVATE)
    private val today = context.getSharedPreferences("quiet_today", Context.MODE_PRIVATE)

    // SharedPreferences keeps only weak references to its listeners.
    private val listeners = mutableSetOf<SharedPreferences.OnSharedPreferenceChangeListener>()

    private fun ids(key: String): Set<AppId>? = prefs.getStringSet(key, null)?.map { AppId(it) }?.toSet()

    private fun putIds(key: String, ids: Set<AppId>?) =
        prefs.edit().putStringSet(key, ids?.map { it.value }?.toSet()).apply()

    // ---- rules ----

    override var quietMode: Boolean
        get() = prefs.getBoolean(QUIET, true)
        set(value) = prefs.edit().putBoolean(QUIET, value).apply()

    override var basic: Set<AppId>?
        get() = ids(BASIC)
        set(value) = putIds(BASIC, value)

    override var night: NightSchedule?
        get() {
            val start = prefs.getInt(NIGHT_START, -1)
            if (start < 0) {
                return null
            }
            return NightSchedule(start, prefs.getInt(NIGHT_END, DEFAULT_NIGHT_END))
        }
        set(value) = prefs.edit()
            .putInt(NIGHT_START, value?.startHour ?: -1)
            .putInt(NIGHT_END, value?.endHour ?: DEFAULT_NIGHT_END)
            .apply()

    override var nightPackages: Set<String>?
        get() = prefs.getStringSet(NIGHT_PACKAGES, null)?.toSet()
        set(value) = prefs.edit().putStringSet(NIGHT_PACKAGES, value).apply()

    /** Each block is stored as "until|app". */
    private fun blockedUntil(): Map<AppId, Long> = prefs.getStringSet(BLOCKED, null).orEmpty()
        .mapNotNull { entry ->
            entry.substringBefore('|').toLongOrNull()?.let { AppId(entry.substringAfter('|')) to it }
        }
        .toMap()

    override fun block(app: AppId, until: Long) {
        val running = blockedUntil().filterValues { it > clock.now().millis } + (app to until)
        prefs.edit().putStringSet(BLOCKED, running.map { "${it.value}|${it.key.value}" }.toSet()).apply()
    }

    override fun rules() = Rules(quietMode, basic.orEmpty(), night, nightPackages.orEmpty(), blockedUntil())

    override fun onRulesChanged(listener: () -> Unit): () -> Unit {
        val watcher = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key in RULE_KEYS) {
                listener()
            }
        }
        listeners += watcher
        prefs.registerOnSharedPreferenceChangeListener(watcher)
        return {
            prefs.unregisterOnSharedPreferenceChangeListener(watcher)
            listeners -= watcher
        }
    }

    // ---- home ----

    override var favourites: List<AppId>
        get() = prefs.getString(FAVOURITES, null).orEmpty().split('\n').filter { it.isNotEmpty() }.map { AppId(it) }
        set(value) = prefs.edit().putString(FAVOURITES, value.joinToString("\n") { it.value }).apply()

    override var paused: Set<AppId>
        get() = ids(PAUSED).orEmpty()
        set(value) = putIds(PAUSED, value)

    override var look: String?
        get() = prefs.getString(LOOK, null)
        set(value) = prefs.edit().putString(LOOK, value).apply()

    override var fractal: Boolean
        get() = prefs.getBoolean(FRACTAL, true)
        set(value) = prefs.edit().putBoolean(FRACTAL, value).apply()

    override var intention: Intention?
        get() = prefs.getString(INTENTION, null)?.let { Intention(it, prefs.getLong(INTENTION_UNTIL, 0)) }
        set(value) = prefs.edit()
            .putString(INTENTION, value?.text)
            .putLong(INTENTION_UNTIL, value?.until ?: 0)
            .apply()

    override var intentionStays: Boolean
        get() = prefs.getBoolean(INTENTION_STAYS, false)
        set(value) = prefs.edit().putBoolean(INTENTION_STAYS, value).apply()

    override fun nameOf(app: AppId): String? = names.getString(app.value, null)

    override fun rename(app: AppId, name: String?) {
        if (name.isNullOrBlank()) {
            names.edit().remove(app.value).apply()
        } else {
            names.edit().putString(app.value, name.trim()).apply()
        }
    }

    // ---- usage ----

    /** Today's counters start again when the date changes. */
    private fun todayPrefs(): SharedPreferences {
        val date = DateFormat.format("yyyyMMdd", clock.now().millis).toString()
        if (today.getString(DATE, null) != date) {
            today.edit().clear().putString(DATE, date).apply()
        }
        return today
    }

    override val unlocksToday: Int get() = todayPrefs().getInt(UNLOCKS, 0)

    override fun countUnlock() {
        val counters = todayPrefs()
        counters.edit().putInt(UNLOCKS, counters.getInt(UNLOCKS, 0) + 1).apply()
    }

    override fun allowanceOf(app: AppId): Allowance? =
        allowances.getInt(app.value, 0).takeIf { it > 0 }?.let { Allowance(it) }

    override fun setAllowance(app: AppId, allowance: Allowance?) {
        if (allowance == null) {
            allowances.edit().remove(app.value).apply()
        } else {
            allowances.edit().putInt(app.value, allowance.minutesPerDay).apply()
        }
    }

    override fun appsWithAllowance(packageName: String): List<AppId> =
        allowances.all.keys.filter { it.startsWith("$packageName/") }.map { AppId(it) }

    override fun usedToday(packageName: String): Long = todayPrefs().getLong(USED + packageName, 0)

    override fun addUsage(packageName: String, millis: Long) {
        if (millis > 0) {
            todayPrefs().edit().putLong(USED + packageName, usedToday(packageName) + millis).apply()
        }
    }

    // ---- notes ----

    override fun notes(): List<String> = prefs.getString(NOTES, null).orEmpty().split('\n').filter { it.isNotEmpty() }

    private fun putNotes(notes: List<String>) = prefs.edit().putString(NOTES, notes.joinToString("\n")).apply()

    override fun keep(note: String) {
        val clean = note.replace('\n', ' ').trim()
        if (clean.isNotEmpty()) {
            putNotes(listOf(clean) + notes())
        }
    }

    override fun drop(index: Int) = putNotes(notes().filterIndexed { place, _ -> place != index })

    // ---- silenced notifications ----

    override fun all(): List<String> = prefs.getString(SILENCED, null).orEmpty().split('\n').filter { it.isNotEmpty() }

    override fun add(line: String) {
        val clean = line.replace('\n', ' ').trim()
        val current = all()
        if (clean.isNotEmpty() && current.firstOrNull() != clean) {
            val kept = (listOf(clean) + current).take(MAX_SILENCED)
            prefs.edit().putString(SILENCED, kept.joinToString("\n")).apply()
        }
    }

    override fun clear() = prefs.edit().remove(SILENCED).apply()

    private companion object {
        const val QUIET = "quietMode"
        const val BASIC = "basic"
        const val BLOCKED = "blocked"
        const val NIGHT_START = "nightStart"
        const val NIGHT_END = "nightEnd"
        const val NIGHT_PACKAGES = "nightPackages"
        const val FAVOURITES = "favourites"
        const val PAUSED = "paused"
        const val LOOK = "look"
        const val FRACTAL = "fractal"
        const val INTENTION = "intention"
        const val INTENTION_UNTIL = "intentionUntil"
        const val INTENTION_STAYS = "intentionStays"
        const val NOTES = "notes"
        const val SILENCED = "filtered"
        const val DATE = "date"
        const val UNLOCKS = "unlocks"
        const val USED = "used:"
        const val DEFAULT_NIGHT_END = 7
const val QUIET_START = "quietStart"
const val QUIET_END = "quietEnd"
const val QUIET_DAYS = "quietDays"
        const val MAX_SILENCED = 50
        val RULE_KEYS = setOf(QUIET, BASIC, BLOCKED, NIGHT_START, NIGHT_END)
    }
}
