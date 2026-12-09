package dev.quiet.phone

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences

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
        startActivity(intent)
    } catch (e: Exception) {
        // The app was removed or disabled since the list was read.
    }
}
