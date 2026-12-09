package dev.quiet.phone

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.text.format.DateFormat
import java.util.Calendar

/** One launchable app: the name shown and the activity that opens it. */
data class App(val label: String, val component: ComponentName) {
    val key: String get() = component.flattenToString()
}

/** The three looks. Each is a background, a text colour and a dimmed text colour. */
enum class Look(val title: String, val style: Int, val bg: Int, val fg: Int, val dim: Int) {
    BLACK("Black", R.style.Quiet, 0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFF8A8A8A.toInt()),
    WHITE("White", R.style.Quiet_White, 0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFF8A8A8A.toInt()),
    PURPLE("Purple", R.style.Quiet_Purple, 0xFF120A21.toInt(), 0xFFE9DFFF.toInt(), 0xFF8F7BB8.toInt())
}

/** Everything the launcher remembers, kept in SharedPreferences. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("quiet", Context.MODE_PRIVATE)

    var look: Look
        get() = Look.entries.firstOrNull { it.name == prefs.getString("look", null) } ?: Look.BLACK
        set(value) = prefs.edit().putString("look", value.name).apply()

    /** Apps on the home screen, in the order shown. */
    var favourites: List<String>
        get() = prefs.getString("favourites", "")!!.split('\n').filter { it.isNotEmpty() }
        set(value) = prefs.edit().putString("favourites", value.joinToString("\n")).apply()

    /**
     * Quiet mode: only the basic apps are shown, and notifications from
     * every other app are dismissed as they arrive.
     */
    var quietMode: Boolean
        get() = prefs.getBoolean(KEY_QUIET, true)
        set(value) = prefs.edit().putBoolean(KEY_QUIET, value).apply()

    /** The apps that stay available in quiet mode. Null until first chosen. */
    var basic: Set<String>?
        get() = prefs.getStringSet(KEY_BASIC, null)?.toSet()
        set(value) = prefs.edit().putStringSet(KEY_BASIC, value).apply()

    /** Packages of the basic apps, for matching notifications. */
    val basicPackages: Set<String>
        get() = basic.orEmpty().map { it.substringBefore('/') }.toSet()

    /** Apps that open only after a short wait. */
    var paused: Set<String>
        get() = prefs.getStringSet("paused", emptySet())!!.toSet()
        set(value) = prefs.edit().putStringSet("paused", value).apply()

    /**
     * Apps blocked for a while, with the time each block ends. A blocked app
     * is not shown and its notifications are dismissed, in or out of quiet
     * mode. There is no way to end a block early.
     */
    val blocked: Map<String, Long>
        get() {
            val now = System.currentTimeMillis()
            return prefs.getStringSet(KEY_BLOCKED, emptySet())!!
                .mapNotNull {
                    val until = it.substringBefore('|').toLongOrNull() ?: return@mapNotNull null
                    it.substringAfter('|') to until
                }
                .filter { it.second > now }
                .toMap()
        }

    val blockedPackages: Set<String>
        get() = blocked.keys.map { it.substringBefore('/') }.toSet()

    fun block(key: String, until: Long) {
        val entries = (blocked + (key to until)).map { "${it.value}|${it.key}" }.toSet()
        prefs.edit().putStringSet(KEY_BLOCKED, entries).apply()
    }

    /** The last notifications Quiet dismissed, newest first: "app — title". */
    var filtered: List<String>
        get() = prefs.getString("filtered", "")!!.split('\n').filter { it.isNotEmpty() }
        set(value) = prefs.edit().putString("filtered", value.joinToString("\n")).apply()

    fun addFiltered(line: String) {
        val clean = line.replace('\n', ' ').trim()
        val current = filtered
        if (clean.isEmpty() || current.firstOrNull() == clean) return
        filtered = (listOf(clean) + current).take(MAX_FILTERED)
    }

    fun onChange(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.registerOnSharedPreferenceChangeListener(listener)

    // ---- names ----

    private val names = context.getSharedPreferences("quiet_names", Context.MODE_PRIVATE)

    /** The user's own name for an app, or null to use the app's. */
    fun nameOf(key: String): String? = names.getString(key, null)

    fun rename(key: String, name: String?) {
        if (name.isNullOrBlank()) {
            names.edit().remove(key).apply()
        } else {
            names.edit().putString(key, name.trim()).apply()
        }
    }

    // ---- night mode ----

    /** Hour of day night mode starts, or -1 when night mode is off. */
    var nightStart: Int
        get() = prefs.getInt("nightStart", -1)
        set(value) = prefs.edit().putInt("nightStart", value).apply()

    /** Hour of day night mode ends. */
    var nightEnd: Int
        get() = prefs.getInt("nightEnd", 7)
        set(value) = prefs.edit().putInt("nightEnd", value).apply()

    /** Packages that stay at night: the phone and the clock. Null until detected. */
    var nightPackages: Set<String>?
        get() = prefs.getStringSet("nightPackages", null)?.toSet()
        set(value) = prefs.edit().putStringSet("nightPackages", value).apply()

    fun isNight(): Boolean {
        val start = nightStart
        if (start < 0) return false
        val end = nightEnd
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return if (start <= end) hour in start until end else hour >= start || hour < end
    }

    /**
     * The packages whose notifications may show right now, or null when
     * nothing is being filtered.
     */
    fun allowedPackages(): Set<String>? = when {
        isNight() -> nightPackages.orEmpty()
        quietMode -> basicPackages
        else -> null
    }

    // ---- daily allowance and unlock count ----

    private val allowances = context.getSharedPreferences("quiet_allowance", Context.MODE_PRIVATE)
    private val today = context.getSharedPreferences("quiet_today", Context.MODE_PRIVATE)

    /** Minutes a day the app may be used, or null for no limit. */
    fun allowanceOf(key: String): Int? = allowances.getInt(key, 0).takeIf { it > 0 }

    fun setAllowance(key: String, minutes: Int?) {
        if (minutes == null) {
            allowances.edit().remove(key).apply()
        } else {
            allowances.edit().putInt(key, minutes).apply()
        }
    }

    private fun allowanceKeys(pkg: String) = allowances.all.keys.filter { it.startsWith("$pkg/") }

    /** Today's counters start again when the date changes. */
    private fun todayPrefs(): SharedPreferences {
        val date = DateFormat.format("yyyyMMdd", System.currentTimeMillis()).toString()
        if (today.getString("date", null) != date) {
            today.edit().clear().putString("date", date).apply()
        }
        return today
    }

    val unlocks: Int get() = todayPrefs().getInt("unlocks", 0)

    fun countUnlock() {
        val t = todayPrefs()
        t.edit().putInt("unlocks", t.getInt("unlocks", 0) + 1).apply()
    }

    fun addUsage(pkg: String, millis: Long) {
        if (millis <= 0) return
        val t = todayPrefs()
        t.edit().putLong("used:$pkg", t.getLong("used:$pkg", 0) + millis).apply()
    }

    /** Milliseconds of today's allowance left for a package, or null if it has none. */
    fun allowanceLeft(pkg: String): Long? {
        val minutes = allowanceKeys(pkg).mapNotNull { allowanceOf(it) }.minOrNull() ?: return null
        return minutes * 60_000L - todayPrefs().getLong("used:$pkg", 0)
    }

    /** Allowance used up: the app is blocked until midnight. */
    fun blockUntilTomorrow(pkg: String) {
        val midnight = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        for (key in allowanceKeys(pkg)) block(key, midnight)
    }

    companion object {
        const val MAX_FAVOURITES = 6
        const val MAX_FILTERED = 50
        const val PAUSE_SECONDS = 10
        const val KEY_QUIET = "quietMode"
        const val KEY_BASIC = "basic"
        const val KEY_BLOCKED = "blocked"
    }
}

fun Context.launch(component: ComponentName) {
    val intent = Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(component)
        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    try {
        startActivity(intent, fade())
    } catch (e: Exception) {
        // The app was removed or disabled since the list was read.
    }
}

/** Screens open with a plain fade instead of the system's zoom. */
fun Context.fade(): Bundle = ActivityOptions
    .makeCustomAnimation(this, android.R.anim.fade_in, android.R.anim.fade_out)
    .toBundle()
