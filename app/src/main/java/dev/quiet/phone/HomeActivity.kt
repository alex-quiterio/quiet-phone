package dev.quiet.phone

import android.animation.ObjectAnimator
import android.animation.StateListAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.text.format.DateFormat
import android.util.Log
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextClock
import android.widget.TextView
import kotlin.concurrent.thread
import kotlin.math.abs

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

/**
 * The home screen. Two pages in one activity: the home page (clock and a few
 * chosen apps) and the app list (search and the other apps). Text only.
 */
class HomeActivity : Activity() {
    private lateinit var store: Store
    private lateinit var look: Look
    private lateinit var home: LinearLayout
    private lateinit var status: TextView
    private lateinit var favourites: LinearLayout
    private lateinit var hint: TextView
    private lateinit var drawer: LinearLayout
    private lateinit var search: EditText
    private lateinit var list: ListView
    private lateinit var gestures: GestureDetector

    private val adapter = AppAdapter()
    private var apps: List<App> = emptyList()
    private var shown: List<App> = emptyList()
    private var ignoreClicksUntil = 0L
    private var night = false
    private var drawerOpen = false

    /** Each minute: the battery, the unlock count, and whether night has begun or ended. */
    private val minute = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (store.isNight() != night) refresh() else renderStatus()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        store = Store(this)
        look = store.look
        setTheme(look.style)
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this)
        root.setBackgroundColor(look.bg)
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val i = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or
                        WindowInsets.Type.displayCutout()
                )
                v.setPadding(i.left, i.top, i.right, i.bottom)
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(
                    insets.systemWindowInsetLeft,
                    insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight,
                    insets.systemWindowInsetBottom
                )
            }
            insets
        }
        buildHome()
        buildDrawer()
        root.addView(home, MATCH, MATCH)
        root.addView(drawer, MATCH, MATCH)
        setContentView(root)

        gestures = GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                    if (e1 == null) return false
                    val dx = e2.x - e1.x
                    val dy = e2.y - e1.y
                    Log.d(TAG, "fling dx=$dx dy=$dy")
                    val vertical = abs(dy) > abs(dx) * 1.5f
                    val horizontal = abs(dx) > abs(dy) * 1.5f
                    if (maxOf(abs(dx), abs(dy)) < dp(80) || !(vertical || horizontal)) return false
                    ignoreClicksUntil = SystemClock.uptimeMillis() + 300
                    when {
                        vertical && dy < 0 -> showDrawer()
                        vertical -> expandNotifications()
                        dx < 0 -> tryStart(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
                        else -> tryStart(Intent(Intent.ACTION_DIAL))
                    }
                    return true
                }
            }
        )

        // Two taps on the empty part of the home screen lock the phone. The
        // listener sits on the home page itself, so taps on the clock or on
        // an app never reach it.
        val taps = GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDoubleTap(e: MotionEvent): Boolean {
                    val access = QuietAccess.instance
                    when {
                        access == null -> askForAccess()
                        !access.lock() -> note("Not on this phone", "Locking with two taps needs Android 9 or newer.")
                    }
                    return true
                }
            }
        )
        home.setOnTouchListener { _, event ->
            taps.onTouchEvent(event)
            false
        }
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(Intent.ACTION_TIME_TICK)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(minute, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(minute, filter)
        }
        renderStatus()
        loadApps()
        if (!drawerOpen) {
            home.alpha = 0f
            home.animate().alpha(1f).translationY(0f).setStartDelay(0).setDuration(320)
                .setInterpolator(DecelerateInterpolator()).withEndAction(null)
        }
    }

    override fun onPause() {
        unregisterReceiver(minute)
        super.onPause()
    }

    /** The home button was pressed while the launcher was already in front. */
    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        showHome()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Home is the bottom of the stack: back only ever closes the app list.
        showHome()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!drawerOpen) gestures.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    // ---- pages ----

    private fun buildHome() {
        home = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(32), dp(56), dp(32), dp(24))
            setOnLongClickListener {
                showOptions()
                true
            }
        }
        val time = TextClock(this).apply {
            format12Hour = "h:mm"
            format24Hour = "HH:mm"
            style(84f, look.fg)
            typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
            letterSpacing = -0.03f
            setOnClickListener { tryStart(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
            soften()
        }
        val date = TextClock(this).apply {
            format12Hour = "EEEE d MMMM"
            format24Hour = "EEEE d MMMM"
            caps(look.fg)
            setPadding(dp(4), dp(8), 0, 0)
            soften()
            setOnClickListener {
                tryStart(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        status = TextView(this).apply {
            caps(look.dim)
            setPadding(dp(4), dp(6), 0, 0)
        }
        favourites = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(64), 0, 0)
        }
        hint = TextView(this).apply {
            caps(look.dim)
            text = "swipe up for apps  ·  hold for options"
        }
        home.addView(time, WRAP, WRAP)
        home.addView(date, WRAP, WRAP)
        home.addView(status, WRAP, WRAP)
        home.addView(favourites, MATCH, WRAP)
        home.addView(View(this), LinearLayout.LayoutParams(MATCH, 0, 1f))
        home.addView(hint, WRAP, WRAP)
    }

    private fun buildDrawer() {
        drawer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(36), dp(24), dp(32), 0)
            visibility = View.GONE
        }
        search = EditText(this).apply {
            style(22f, look.fg)
            hint = "search"
            setHintTextColor(look.dim)
            background = null
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setPadding(0, dp(12), 0, dp(12))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) = filter()
            })
            // Enter opens the first match.
            setOnEditorActionListener { _, _, _ ->
                shown.firstOrNull()?.let { open(it) }
                true
            }
        }
        list = ListView(this).apply {
            divider = null
            isVerticalScrollBarEnabled = false
            // The words dim themselves when pressed; no grey box behind them.
            setSelector(android.R.color.transparent)
            // Rows fade out at the top and bottom edge instead of being cut off.
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(40))
            adapter = this@HomeActivity.adapter
            setOnItemClickListener { _, _, position, _ -> open(shown[position]) }
            setOnItemLongClickListener { _, _, position, _ ->
                showAppMenu(shown[position])
                true
            }
        }
        drawer.addView(search, MATCH, WRAP)
        drawer.addView(list, LinearLayout.LayoutParams(MATCH, 0, 1f))
    }

    private fun showHome() {
        if (!drawerOpen) return
        Log.d(TAG, "showHome")
        drawerOpen = false
        keyboard().hideSoftInputFromWindow(search.windowToken, 0)
        swap(show = home, hide = drawer, upwards = false)
        search.text.clear()
    }

    private fun showDrawer() {
        if (drawerOpen) return
        Log.d(TAG, "showDrawer")
        drawerOpen = true
        list.setSelection(0)
        swap(show = drawer, hide = home, upwards = true)
        search.requestFocus()
        search.post { keyboard().showSoftInput(search, 0) }
    }

    /**
     * One page slides a little and fades out while the other fades in from
     * the opposite side: the app list rises from below, home comes back down.
     */
    private fun swap(show: View, hide: View, upwards: Boolean) {
        val shift = dp(32).toFloat() * if (upwards) 1 else -1
        hide.animate().cancel()
        show.animate().cancel()
        hide.animate()
            .alpha(0f).translationY(-shift)
            .setStartDelay(0).setDuration(140)
            .setInterpolator(AccelerateInterpolator())
            .withEndAction { hide.visibility = View.GONE }
        show.alpha = 0f
        show.translationY = shift
        show.visibility = View.VISIBLE
        show.animate()
            .alpha(1f).translationY(0f)
            .setStartDelay(70).setDuration(280)
            .setInterpolator(DecelerateInterpolator(2.2f))
            .withEndAction(null)
    }

    /** A word dims under the finger and comes back slowly when let go. */
    private fun View.soften() {
        stateListAnimator = StateListAnimator().apply {
            addState(
                intArrayOf(android.R.attr.state_pressed),
                ObjectAnimator.ofFloat(this@soften, "alpha", 0.35f).setDuration(70)
            )
            addState(intArrayOf(), ObjectAnimator.ofFloat(this@soften, "alpha", 1f).setDuration(260))
        }
    }

    /** The small line under the date: the mode and the battery. */
    private fun renderStatus() {
        val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val parts = mutableListOf(
            when {
                store.isNight() -> "night"
                store.quietMode -> "quiet"
                else -> "all apps"
            }
        )
        if (level >= 0 && scale > 0) parts += "${level * 100 / scale}%"
        if (QuietAccess.instance != null) {
            val unlocks = store.unlocks
            parts += if (unlocks == 1) "1 unlock" else "$unlocks unlocks"
        }
        status.text = parts.joinToString("  ·  ")
    }

    private fun refresh() {
        renderStatus()
        renderHome()
        filter()
    }

    // ---- apps ----

    private fun loadApps() {
        thread {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val found = packageManager.queryIntentActivities(intent, 0)
                .filter { it.activityInfo.packageName != packageName }
                .map {
                    val component = ComponentName(it.activityInfo.packageName, it.activityInfo.name)
                    val own = store.nameOf(component.flattenToString())
                    App(own ?: it.loadLabel(packageManager).toString(), component)
                }
                .sortedBy { it.label.lowercase() }
            val basicPackages = if (store.basic == null) detectBasicPackages() else null
            if (store.nightPackages == null) store.nightPackages = detectNightPackages()
            runOnUiThread {
                apps = found
                if (basicPackages != null) {
                    store.basic = found
                        .filter { it.component.packageName in basicPackages }
                        .map { it.key }.toSet()
                }
                renderHome()
                filter()
            }
        }
    }

    /**
     * First run: guess the basic apps from what the phone uses for calls,
     * texts, contacts, camera, clock, calendar, maps, sums and settings.
     */
    private fun detectBasicPackages(): Set<String> {
        val out = mutableSetOf<String>()
        try {
            (getSystemService(Context.TELECOM_SERVICE) as? TelecomManager)
                ?.defaultDialerPackage?.let { out += it }
            Telephony.Sms.getDefaultSmsPackage(this)?.let { out += it }
        } catch (e: Exception) {
            // A phone without telephony: nothing to add.
        }
        fun main(category: String) = Intent(Intent.ACTION_MAIN).addCategory(category)
        val probes = listOf(
            main(Intent.CATEGORY_APP_CONTACTS),
            main(Intent.CATEGORY_APP_CALENDAR),
            main(Intent.CATEGORY_APP_CALCULATOR),
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
            Intent(AlarmClock.ACTION_SHOW_ALARMS),
            Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0")),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (probe in probes) {
            packageManager.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName?.let { out += it }
        }
        return out
    }

    /** At night only the phone and the clock stay. */
    private fun detectNightPackages(): Set<String> {
        val out = mutableSetOf<String>()
        try {
            (getSystemService(Context.TELECOM_SERVICE) as? TelecomManager)
                ?.defaultDialerPackage?.let { out += it }
        } catch (e: Exception) {
            // A phone without telephony.
        }
        packageManager.resolveActivity(
            Intent(AlarmClock.ACTION_SHOW_ALARMS),
            PackageManager.MATCH_DEFAULT_ONLY
        )?.activityInfo?.packageName?.let { out += it }
        return out
    }

    /**
     * The apps that can be opened now: not blocked; at night only the night
     * apps; otherwise only the basic apps if quiet mode is on.
     */
    private fun available(): List<App> {
        val blocked = store.blocked
        val open = apps.filter { it.key !in blocked }
        if (store.isNight()) {
            val keep = store.nightPackages.orEmpty()
            return open.filter { it.component.packageName in keep }
        }
        if (!store.quietMode) return open
        val basic = store.basic.orEmpty()
        return open.filter { it.key in basic }
    }

    private fun renderHome() {
        night = store.isNight()
        // At night the screen is as dark as it goes while Quiet is in front.
        window.attributes = window.attributes.apply { screenBrightness = if (night) 0.01f else -1f }
        val now = available()
        val byKey = now.associateBy { it.key }
        favourites.removeAllViews()
        // At night the home screen is simply the night apps.
        val present = if (night) now else store.favourites.mapNotNull { byKey[it] }
        for (app in present) {
            val row = TextView(this).apply {
                style(30f, if (night) look.dim else look.fg)
                text = app.label.lowercase()
                isSingleLine = true
                setPadding(0, dp(10), 0, dp(10))
                setOnClickListener {
                    if (SystemClock.uptimeMillis() > ignoreClicksUntil) open(app)
                }
                setOnLongClickListener {
                    showFavouriteMenu(app)
                    true
                }
                soften()
            }
            favourites.addView(row, WRAP, WRAP)
        }
        hint.visibility = if (present.isEmpty()) View.VISIBLE else View.INVISIBLE
    }

    private fun filter() {
        val query = search.text.toString().trim().lowercase()
        val visible = available()
        shown = if (query.isEmpty()) {
            visible
        } else {
            val starts = visible.filter { it.label.lowercase().startsWith(query) }
            val contains = visible.filter {
                val l = it.label.lowercase()
                !l.startsWith(query) && l.contains(query)
            }
            starts + contains
        }
        adapter.notifyDataSetChanged()
        // One match left: there is nothing more to choose, so open it.
        if (query.isNotEmpty() && shown.size == 1 && drawerOpen) {
            open(shown[0])
        }
    }

    private fun open(app: App) {
        showHome()
        when (app.key) {
            in store.blocked -> refresh()
            in store.paused -> startActivity(
                Intent(this, PauseActivity::class.java)
                    .putExtra(PauseActivity.EXTRA_COMPONENT, app.key)
                    .putExtra(PauseActivity.EXTRA_LABEL, app.label),
                fade()
            )
            else -> launch(app.component)
        }
    }

    // ---- menus ----

    private fun menu(title: String?, vararg entries: Pair<String, () -> Unit>) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(entries.map { it.first }.toTypedArray()) { _, i -> entries[i].second() }
            .show()
    }

    private fun note(title: String, message: String) {
        AlertDialog.Builder(this).setTitle(title).setMessage(message)
            .setPositiveButton("OK", null).show()
    }

    private fun pauseEntry(app: App): Pair<String, () -> Unit> {
        val on = app.key in store.paused
        val text = if (on) "Open straight away" else "Wait ${Store.PAUSE_SECONDS}s before opening"
        return text to {
            store.paused = if (on) store.paused - app.key else store.paused + app.key
        }
    }

    private fun basicEntry(app: App): Pair<String, () -> Unit> {
        val basic = store.basic.orEmpty()
        val on = app.key in basic
        val text = if (on) "Leave out of quiet mode" else "Keep in quiet mode"
        return text to {
            store.basic = if (on) basic - app.key else basic + app.key
            refresh()
        }
    }

    private fun blockEntry(app: App): Pair<String, () -> Unit> = "Block for…" to {
        fun block(hours: Int) {
            store.block(app.key, System.currentTimeMillis() + hours * 3_600_000L)
            refresh()
        }
        menu(
            "Block ${app.label} — this cannot be undone",
            "1 hour" to { block(1) },
            "2 hours" to { block(2) },
            "24 hours" to { block(24) },
            "7 days" to { block(24 * 7) }
        )
    }

    private fun allowanceEntry(app: App): Pair<String, () -> Unit> {
        val now = store.allowanceOf(app.key)
        val text = if (now == null) "Daily allowance…" else "Daily allowance: $now min…"
        return text to {
            fun set(minutes: Int?) {
                store.setAllowance(app.key, minutes)
                if (minutes != null && QuietAccess.instance == null) askForAccess()
            }
            menu(
                "${app.label}: time allowed each day",
                "5 minutes" to { set(5) },
                "15 minutes" to { set(15) },
                "30 minutes" to { set(30) },
                "1 hour" to { set(60) },
                "No limit" to { set(null) }
            )
        }
    }

    private fun renameEntry(app: App): Pair<String, () -> Unit> = "Rename" to {
        val field = EditText(this).apply {
            setText(app.label)
            setSelection(text.length)
            isSingleLine = true
            hint = "empty for the app's own name"
        }
        val box = FrameLayout(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(field, MATCH, WRAP)
        }
        AlertDialog.Builder(this)
            .setTitle("Rename")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                store.rename(app.key, field.text.toString())
                loadApps()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun infoEntry(app: App): Pair<String, () -> Unit> = "App info" to {
        tryStart(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.parse("package:${app.component.packageName}"))
        )
    }

    private fun showAppMenu(app: App) {
        val favs = store.favourites
        val homeEntry: Pair<String, () -> Unit> = when {
            app.key in favs -> "Remove from home" to {
                store.favourites = favs - app.key
                renderHome()
            }
            favs.size >= Store.MAX_FAVOURITES ->
                "Home is full (${Store.MAX_FAVOURITES} apps)" to { }
            else -> "Add to home" to {
                store.favourites = favs + app.key
                renderHome()
            }
        }
        menu(
            app.label,
            homeEntry,
            renameEntry(app),
            pauseEntry(app),
            allowanceEntry(app),
            blockEntry(app),
            basicEntry(app),
            infoEntry(app),
            "Uninstall" to {
                tryStart(
                    Intent(Intent.ACTION_DELETE)
                        .setData(Uri.parse("package:${app.component.packageName}"))
                )
            }
        )
    }

    private fun showFavouriteMenu(app: App) {
        fun move(by: Int) {
            val favs = store.favourites.toMutableList()
            val from = favs.indexOf(app.key)
            val to = from + by
            if (from < 0 || to !in favs.indices) return
            favs.removeAt(from)
            favs.add(to, app.key)
            store.favourites = favs
            renderHome()
        }
        menu(
            app.label,
            "Remove from home" to {
                store.favourites = store.favourites - app.key
                renderHome()
            },
            "Move up" to { move(-1) },
            "Move down" to { move(1) },
            renameEntry(app),
            pauseEntry(app),
            allowanceEntry(app),
            blockEntry(app),
            infoEntry(app)
        )
    }

    private fun showOptions() {
        val quiet = store.quietMode
        val grey = isGreyscale()
        val kept = store.filtered.size
        val entries = mutableListOf<Pair<String, () -> Unit>>(
            (if (quiet) "Turn quiet mode off" else "Turn quiet mode on") to {
                store.quietMode = !quiet
                refresh()
                if (!quiet && !canSilence()) askToSilence()
            },
            "Choose basic apps" to { chooseBasic() }
        )
        if (!canSilence()) entries += "Let Quiet silence notifications" to { askToSilence() }
        if (kept > 0) entries += "Silenced notifications ($kept)" to { showFiltered() }
        if (store.blocked.isNotEmpty()) entries += "Blocked apps" to { showBlocked() }
        val start = store.nightStart
        entries += (
            if (start < 0) {
                "Night mode: off"
            } else {
                "Night mode: %02d:00 to %02d:00".format(start, store.nightEnd)
            }
            ) to { chooseNight() }
        if (QuietAccess.instance == null) {
            entries += "Turn on lock, unlock count and allowances" to { askForAccess() }
        }
        entries += "Look: ${look.title.lowercase()}" to {
            menu(
                "Look",
                *Look.entries.map { choice ->
                    choice.title to {
                        store.look = choice
                        recreate()
                    }
                }.toTypedArray()
            )
        }
        entries += (
            if (grey) {
                "Give the phone its colours back"
            } else {
                "Make the whole phone black and white"
            }
            ) to { setGreyscale(!grey) }
        entries += "Make Quiet the home app" to { tryStart(Intent(Settings.ACTION_HOME_SETTINGS)) }
        entries += "Phone settings" to { tryStart(Intent(Settings.ACTION_SETTINGS)) }
        val title = when {
            store.isNight() -> "Night mode is on"
            quiet -> "Quiet mode is on"
            else -> "Quiet mode is off"
        }
        menu(title, *entries.toTypedArray())
    }

    /** Night mode: when it starts, then when it ends. */
    private fun chooseNight() {
        fun from(hour: Int): Pair<String, () -> Unit> = "From %02d:00".format(hour) to {
            menu(
                "Until",
                *listOf(5, 6, 7, 8, 9).map { end ->
                    "%02d:00".format(end) to {
                        store.nightStart = hour
                        store.nightEnd = end
                        refresh()
                    }
                }.toTypedArray()
            )
        }
        menu(
            "Night mode: only the phone and the clock",
            "Off" to {
                store.nightStart = -1
                refresh()
            },
            from(20),
            from(21),
            from(22),
            from(23),
            from(0)
        )
    }

    private fun askForAccess() {
        AlertDialog.Builder(this)
            .setTitle("One switch for three things")
            .setMessage(
                "Locking with two taps, the unlock count and daily allowances " +
                    "all need Quiet switched on under Accessibility. Quiet uses it " +
                    "only to lock the phone and to see which app is open. It does " +
                    "not read the screen.\n\n" +
                    "If the switch is greyed out: open App info for Quiet, tap the " +
                    "three dots, and choose Allow restricted settings."
            )
            .setPositiveButton("Open settings") { _, _ ->
                tryStart(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            .setNegativeButton("Not now", null)
            .show()
    }

    /** Tick list of every app: the ticked ones stay in quiet mode. */
    private fun chooseBasic() {
        val all = apps
        val chosen = store.basic.orEmpty().toMutableSet()
        val checked = BooleanArray(all.size) { all[it].key in chosen }
        AlertDialog.Builder(this)
            .setTitle("Basic apps")
            .setMultiChoiceItems(all.map { it.label }.toTypedArray(), checked) { _, i, on ->
                if (on) chosen += all[i].key else chosen -= all[i].key
            }
            .setPositiveButton("Done") { _, _ ->
                store.basic = chosen
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showFiltered() {
        AlertDialog.Builder(this)
            .setTitle("Silenced notifications")
            .setItems(store.filtered.toTypedArray(), null)
            .setPositiveButton("Clear") { _, _ -> store.filtered = emptyList() }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showBlocked() {
        val byKey = apps.associateBy { it.key }
        val lines = store.blocked.entries.sortedBy { it.value }.map { (key, until) ->
            val name = byKey[key]?.label ?: key.substringBefore('/')
            "$name — until ${DateFormat.format("EEE d MMM, HH:mm", until)}"
        }
        AlertDialog.Builder(this)
            .setTitle("Blocked apps")
            .setItems(lines.toTypedArray(), null)
            .setNegativeButton("Close", null)
            .show()
    }

    /** True once the user gave Quiet notification access. */
    private fun canSilence(): Boolean = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        ?.contains(packageName) == true

    private fun askToSilence() {
        AlertDialog.Builder(this)
            .setTitle("Silence the other apps")
            .setMessage(
                "To dismiss notifications from apps outside your basic set, " +
                    "Quiet needs notification access. Switch Quiet on in the next screen."
            )
            .setPositiveButton("Open settings") { _, _ ->
                tryStart(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
            .setNegativeButton("Not now", null)
            .show()
    }

    // ---- system ----

    private fun isGreyscale(): Boolean = Settings.Secure.getInt(contentResolver, DALTONIZER_ENABLED, 0) == 1 &&
        Settings.Secure.getInt(contentResolver, DALTONIZER, -1) == 0

    /**
     * Turns the system colour correction to monochrome, which drains the
     * colour from every app. Android only lets an app do this after the
     * permission is granted once from a computer.
     */
    private fun setGreyscale(on: Boolean) {
        try {
            Settings.Secure.putInt(contentResolver, DALTONIZER, if (on) 0 else -1)
            Settings.Secure.putInt(contentResolver, DALTONIZER_ENABLED, if (on) 1 else 0)
        } catch (e: SecurityException) {
            note(
                "One step on a computer",
                "Android needs this permission granted once over USB:\n\n" +
                    "adb shell pm grant $packageName " +
                    "android.permission.WRITE_SECURE_SETTINGS\n\n" +
                    "Or do it by hand: Settings › Accessibility › " +
                    "Colour correction › Greyscale."
            )
        }
    }

    @SuppressLint("WrongConstant", "PrivateApi")
    private fun expandNotifications() {
        try {
            val service = getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager")
                .getMethod("expandNotificationsPanel")
                .invoke(service)
        } catch (e: Exception) {
            // Not available on this phone: the status bar still pulls down by hand.
        }
    }

    private fun tryStart(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: Exception) {
            // No app on this phone handles it.
        }
    }

    private fun keyboard() = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun TextView.style(sp: Float, color: Int) {
        textSize = sp
        setTextColor(color)
        typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        includeFontPadding = false
    }

    /** Small, spaced-out capitals: the date, the status line, the hint. */
    private fun TextView.caps(color: Int) {
        style(12f, color)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        isAllCaps = true
        letterSpacing = 0.18f
    }

    private inner class AppAdapter : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = convertView as? TextView ?: TextView(this@HomeActivity).apply {
                style(22f, look.fg)
                isSingleLine = true
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(12), 0, dp(12))
                soften()
            }
            row.text = shown[position].label.lowercase()
            return row
        }
    }

    private companion object {
        const val DALTONIZER_ENABLED = "accessibility_display_daltonizer_enabled"
        const val DALTONIZER = "accessibility_display_daltonizer"
        const val TAG = "Quiet"
    }
}
