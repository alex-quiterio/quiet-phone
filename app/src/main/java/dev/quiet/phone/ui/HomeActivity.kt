package dev.quiet.phone.ui

import android.animation.ObjectAnimator
import android.animation.StateListAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Typeface
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.text.format.DateFormat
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
import android.widget.Toast
import dev.quiet.phone.application.Launcher
import dev.quiet.phone.application.Notebook
import dev.quiet.phone.domain.Allowance
import dev.quiet.phone.domain.App
import dev.quiet.phone.domain.Mode
import dev.quiet.phone.domain.NightSchedule
import dev.quiet.phone.quiet
import dev.quiet.phone.system.QuietAccess
import kotlin.concurrent.thread
import kotlin.math.abs

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

/** One line of a menu: what it says and what it does. */
private class Entry(val text: String, val action: () -> Unit)

/**
 * The home screen. Two pages in one activity: the home page (clock and a few
 * chosen apps) and the app list (search and the other apps). Text only.
 */
class HomeActivity : Activity() {
    private lateinit var launcher: Launcher
    private lateinit var notebook: Notebook
    private lateinit var look: Look
    private lateinit var home: LinearLayout
    private lateinit var status: TextView
    private lateinit var intention: TextView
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
    private var mode = Mode.OPEN
    private var drawerOpen = false
    private lateinit var fractal: FractalView

    /** Each minute: the battery, the unlock count, and whether night has begun or ended. */
    private val minute = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            fractal.refresh()
            if (launcher.mode() != mode) {
                refresh()
            } else {
                renderStatus()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        launcher = quiet.launcher
        notebook = quiet.notebook
        look = Look.chosen(this)
        setTheme(look.style)
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this)
        root.setBackgroundColor(look.bg)
        root.setOnApplyWindowInsetsListener { view, insets ->
            padForSystemBars(view, insets)
            insets
        }
        buildHome()
        buildDrawer()
        fractal = FractalView(this, look.fg)
        root.addView(fractal, MATCH, MATCH)
        root.addView(home, MATCH, MATCH)
        root.addView(drawer, MATCH, MATCH)
        setContentView(root)
        listenForGestures()
    }

    private fun padForSystemBars(view: View, insets: WindowInsets) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bars = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
        } else {
            @Suppress("DEPRECATION")
            view.setPadding(
                insets.systemWindowInsetLeft,
                insets.systemWindowInsetTop,
                insets.systemWindowInsetRight,
                insets.systemWindowInsetBottom
            )
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun listenForGestures() {
        // Swipes anywhere on the home page: up for apps, down for
        // notifications, left for the camera, right for the phone.
        gestures = GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                    if (e1 == null) {
                        return false
                    }
                    val dx = e2.x - e1.x
                    val dy = e2.y - e1.y
                    val vertical = abs(dy) > abs(dx) * 1.5f
                    val horizontal = abs(dx) > abs(dy) * 1.5f
                    if (maxOf(abs(dx), abs(dy)) < dp(80) || !(vertical || horizontal)) {
                        return false
                    }
                    ignoreClicksUntil = SystemClock.uptimeMillis() + 300
                    when {
                        vertical && dy < 0 -> showDrawer()
                        vertical -> expandNotifications()
                        dx < 0 -> start(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
                        else -> start(Intent(Intent.ACTION_DIAL))
                    }
                    return true
                }
            }
        )

        // Two taps on the empty part of the home page lock the phone. The
        // listener sits on the page itself, so taps on the clock or on an
        // app never reach it.
        val taps = GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDoubleTap(e: MotionEvent): Boolean {
                    val access = QuietAccess.instance
                    if (access == null) {
                        askForAccess()
                    } else if (!access.lock()) {
                        note("Not on this phone", "Locking with two taps needs Android 9 or newer.")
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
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
        if (!drawerOpen) {
            gestures.onTouchEvent(ev)
        }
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
            setOnClickListener { start(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
            soften()
        }
        val date = TextClock(this).apply {
            format12Hour = "EEEE d MMMM"
            format24Hour = "EEEE d MMMM"
            caps(look.fg)
            setPadding(dp(4), dp(8), 0, 0)
            setOnClickListener {
                val calendar = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR)
                start(calendar.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            soften()
        }
        status = TextView(this).apply {
            caps(look.dim)
            setPadding(dp(4), dp(6), 0, 0)
        }
        // The line of intent. Tap it to change it.
        intention = TextView(this).apply {
            style(18f, look.fg)
            setPadding(dp(4), dp(20), 0, 0)
            visibility = View.GONE
            setOnClickListener {
                if (SystemClock.uptimeMillis() > ignoreClicksUntil) {
                    writeIntention()
                }
            }
            soften()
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
        home.addView(intention, WRAP, WRAP)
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
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
                    // Only the finished text matters.
                }

                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    // Only the finished text matters.
                }

                override fun afterTextChanged(s: Editable?) = filter()
            })
            // Enter opens the first match, or keeps the line as a note.
            setOnEditorActionListener { _, _, _ ->
                if (notebook.isNote(text.toString())) {
                    writeNote(text.toString())
                } else {
                    shown.firstOrNull()?.let { open(it) }
                }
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
        if (drawerOpen) {
            drawerOpen = false
            keyboard().hideSoftInputFromWindow(search.windowToken, 0)
            swap(show = home, hide = drawer, upwards = false)
            fractal.animate().alpha(1f).setDuration(300)
            search.text.clear()
        }
    }

    private fun showDrawer() {
        if (!drawerOpen) {
            drawerOpen = true
            list.setSelection(0)
            swap(show = drawer, hide = home, upwards = true)
            // Fainter behind the list, which has more to read.
            fractal.animate().alpha(0.35f).setDuration(300)
            search.requestFocus()
            // A moment later, once the list is on screen and has focus:
            // asked for too early, the keyboard sometimes does not come.
            search.postDelayed({ showKeyboard() }, 150)
        }
    }

    private fun showKeyboard() {
        if (drawerOpen) {
            search.requestFocus()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                search.windowInsetsController?.show(WindowInsets.Type.ime())
            } else {
                keyboard().showSoftInput(search, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    /**
     * One page slides a little and fades out while the other fades in from
     * the opposite side: the app list rises from below, home comes back down.
     */
    private fun swap(show: View, hide: View, upwards: Boolean) {
        val shift = when {
            upwards -> dp(32).toFloat()
            else -> -dp(32).toFloat()
        }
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

    /**
     * The small line under the date: the mode, the battery and today's
     * unlocks. Under it the line of intent, which is gone after midnight
     * unless it stays.
     */
    private fun renderStatus() {
        val line = launcher.intention()
        intention.text = line
        intention.setTextColor(
            when (launcher.mode()) {
                Mode.NIGHT -> look.dim
                else -> look.fg
            }
        )
        intention.visibility = when (line) {
            null -> View.GONE
            else -> View.VISIBLE
        }
        val parts = mutableListOf(
            when (launcher.mode()) {
                Mode.NIGHT -> "night"
                Mode.QUIET -> "quiet"
                Mode.OPEN -> "all apps"
            }
        )
        val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        if (level >= 0 && scale > 0) {
            parts += "${level * 100 / scale}%"
        }
        if (QuietAccess.instance != null) {
            val unlocks = launcher.unlocksToday
            parts += when (unlocks) {
                1 -> "1 unlock"
                else -> "$unlocks unlocks"
            }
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
            val found = quiet.installed.all()
            if (launcher.needsSetup()) {
                launcher.setUp(found, quiet.installed.basicPackages(), quiet.installed.nightPackages())
            }
            runOnUiThread {
                apps = found
                renderHome()
                filter()
            }
        }
    }

    private fun renderHome() {
        mode = launcher.mode()
        val night = mode == Mode.NIGHT
        fractal.visibility = when {
            night || !launcher.fractal -> View.GONE
            else -> View.VISIBLE
        }
        // At night the screen is as dark as it goes while Quiet is in front.
        window.attributes = window.attributes.apply {
            screenBrightness = when {
                night -> 0.01f
                else -> -1f
            }
        }
        val present = launcher.onHome(apps)
        favourites.removeAllViews()
        for (app in present) {
            val row = TextView(this).apply {
                val colour = when {
                    night -> look.dim
                    else -> look.fg
                }
                style(30f, colour)
                text = app.label.lowercase()
                isSingleLine = true
                setPadding(0, dp(10), 0, dp(10))
                setOnClickListener {
                    if (SystemClock.uptimeMillis() > ignoreClicksUntil) {
                        open(app)
                    }
                }
                setOnLongClickListener {
                    showFavouriteMenu(app)
                    true
                }
                soften()
            }
            favourites.addView(row, WRAP, WRAP)
        }
        hint.visibility = when {
            present.isEmpty() -> View.VISIBLE
            else -> View.INVISIBLE
        }
    }

    private fun filter() {
        val query = search.text.toString()
        // A line that starts with a full stop is a note, not a search.
        shown = when {
            notebook.isNote(query) -> emptyList()
            else -> launcher.search(apps, query)
        }
        adapter.notifyDataSetChanged()
        // One match left: there is nothing more to choose, so open it.
        if (query.isNotBlank() && shown.size == 1 && drawerOpen) {
            open(shown[0])
        }
    }

    private fun open(app: App) {
        showHome()
        when {
            launcher.isBlocked(app) -> refresh()
            launcher.opensAfterPause(app) -> startActivity(
                Intent(this, PauseActivity::class.java)
                    .putExtra(PauseActivity.EXTRA_APP, app.id.value)
                    .putExtra(PauseActivity.EXTRA_LABEL, app.label),
                fade()
            )
            else -> open(app.id)
        }
    }

    // ---- intention and notes ----

    private fun writeIntention() {
        val field = EditText(this).apply {
            setText(launcher.intention().orEmpty())
            setSelection(text.length)
            isSingleLine = true
            hint = "finish the report"
        }
        val box = FrameLayout(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(field, MATCH, WRAP)
        }
        AlertDialog.Builder(this)
            .setTitle("One line of intent")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                launcher.intend(field.text.toString())
                renderStatus()
            }
            .setNeutralButton("Clear") { _, _ ->
                launcher.intend("")
                renderStatus()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun writeNote(line: String) {
        if (notebook.write(line)) {
            Toast.makeText(this, "Note kept", Toast.LENGTH_SHORT).show()
            showHome()
        }
    }

    /** Every note, newest first. Tap one to delete it. */
    private fun showNotes() {
        val notes = notebook.all()
        AlertDialog.Builder(this)
            .setTitle("Notes")
            .setItems(notes.toTypedArray()) { _, index ->
                menu(
                    notes[index],
                    listOf(
                        Entry("Delete") {
                            notebook.delete(index)
                            if (notebook.all().isNotEmpty()) {
                                showNotes()
                            }
                        }
                    )
                )
            }
            .setNegativeButton("Close", null)
            .show()
    }

    // ---- menus ----

    private fun menu(title: String?, entries: List<Entry>) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(entries.map { it.text }.toTypedArray()) { _, index -> entries[index].action() }
            .show()
    }

    private fun note(title: String, message: String) {
        AlertDialog.Builder(this).setTitle(title).setMessage(message).setPositiveButton("OK", null).show()
    }

    private fun homeEntry(app: App): Entry = when {
        launcher.isOnHome(app) -> Entry("Remove from home") {
            launcher.removeFromHome(app)
            renderHome()
        }
        launcher.homeIsFull() -> Entry("Home is full (${Launcher.MAX_ON_HOME} apps)") {
            note("Home is full", "Remove an app from the home screen first.")
        }
        else -> Entry("Add to home") {
            launcher.addToHome(app)
            renderHome()
        }
    }

    private fun renameEntry(app: App) = Entry("Rename") {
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
                launcher.rename(app, field.text.toString())
                loadApps()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun pauseEntry(app: App): Entry {
        val on = launcher.opensAfterPause(app)
        val text = when {
            on -> "Open straight away"
            else -> "Wait ${PauseActivity.SECONDS}s before opening"
        }
        return Entry(text) { launcher.setPause(app, !on) }
    }

    private fun allowanceEntry(app: App): Entry {
        val now = launcher.allowanceOf(app)
        val text = when (now) {
            null -> "Daily allowance…"
            else -> "Daily allowance: ${now.minutesPerDay} min…"
        }
        return Entry(text) {
            val choices = Allowance.CHOICES.map { minutes ->
                Entry("$minutes minutes") {
                    launcher.setAllowance(app, Allowance(minutes))
                    if (QuietAccess.instance == null) {
                        askForAccess()
                    }
                }
            }
            val noLimit = Entry("No limit") { launcher.setAllowance(app, null) }
            menu("${app.label}: time allowed each day", choices + noLimit)
        }
    }

    private fun blockEntry(app: App) = Entry("Block for…") {
        val choices = listOf("1 hour" to 1, "2 hours" to 2, "24 hours" to 24, "7 days" to 24 * 7)
        menu(
            "Block ${app.label} — this cannot be undone",
            choices.map { (text, hours) ->
                Entry(text) {
                    launcher.blockFor(app, hours)
                    refresh()
                }
            }
        )
    }

    private fun basicEntry(app: App): Entry {
        val on = launcher.isBasic(app)
        val text = when {
            on -> "Leave out of quiet mode"
            else -> "Keep in quiet mode"
        }
        return Entry(text) {
            launcher.setBasic(app, !on)
            refresh()
        }
    }

    private fun infoEntry(app: App) = Entry("App info") {
        start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(packageUri(app)))
    }

    private fun showAppMenu(app: App) {
        menu(
            app.label,
            listOf(
                homeEntry(app),
                renameEntry(app),
                pauseEntry(app),
                allowanceEntry(app),
                blockEntry(app),
                basicEntry(app),
                infoEntry(app),
                Entry("Uninstall") {
                    start(Intent(Intent.ACTION_DELETE).setData(packageUri(app)))
                }
            )
        )
    }

    private fun showFavouriteMenu(app: App) {
        fun move(by: Int) {
            launcher.moveOnHome(app, by)
            renderHome()
        }
        menu(
            app.label,
            listOf(
                homeEntry(app),
                Entry("Move up") { move(-1) },
                Entry("Move down") { move(1) },
                renameEntry(app),
                pauseEntry(app),
                allowanceEntry(app),
                blockEntry(app),
                infoEntry(app)
            )
        )
    }

    private fun showOptions() {
        val quietOn = launcher.quietMode
        val entries = mutableListOf(
            Entry(
                when {
                    quietOn -> "Turn quiet mode off"
                    else -> "Turn quiet mode on"
                }
            ) {
                launcher.quietMode = !quietOn
                refresh()
                if (!quietOn && !canSilence()) {
                    askToSilence()
                }
            },
            Entry("Choose basic apps") { chooseBasic() }
        )
        if (!canSilence()) {
            entries += Entry("Let Quiet silence notifications") { askToSilence() }
        }
        val silenced = quiet.notifications.silenced().size
        if (silenced > 0) {
            entries += Entry("Silenced notifications ($silenced)") { showSilenced() }
        }
        if (launcher.blocks().isNotEmpty()) {
            entries += Entry("Blocked apps") { showBlocked() }
        }
        val notes = notebook.all().size
        if (notes > 0) {
            entries += Entry("Notes ($notes)") { showNotes() }
        }
        entries += Entry(
            when (launcher.intention()) {
                null -> "Write a line of intent"
                else -> "Change the line of intent"
            }
        ) { writeIntention() }
        val stays = launcher.intentionStays
        entries += Entry(
            when {
                stays -> "Intent: stays until changed"
                else -> "Intent: clears at midnight"
            }
        ) {
            launcher.intentionStays = !stays
            renderStatus()
        }
        val night = launcher.night
        entries += Entry(
            when (night) {
                null -> "Night mode: off"
                else -> "Night mode: ${hour(night.startHour)} to ${hour(night.endHour)}"
            }
        ) { chooseNight() }
        if (QuietAccess.instance == null) {
            entries += Entry("Turn on lock, unlock count and allowances") { askForAccess() }
        }
        entries += Entry("Look: ${look.title.lowercase()}") { chooseLook() }
        val fractalOn = launcher.fractal
        entries += Entry(
            when {
                fractalOn -> "Background: fractal"
                else -> "Background: plain"
            }
        ) {
            launcher.fractal = !fractalOn
            renderHome()
        }
        val grey = isGreyscale()
        entries += Entry(
            when {
                grey -> "Give the phone its colours back"
                else -> "Make the whole phone black and white"
            }
        ) { setGreyscale(!grey) }
        entries += Entry("Make Quiet the home app") { start(Intent(Settings.ACTION_HOME_SETTINGS)) }
        entries += Entry("Phone settings") { start(Intent(Settings.ACTION_SETTINGS)) }
        val title = when (launcher.mode()) {
            Mode.NIGHT -> "Night mode is on"
            Mode.QUIET -> "Quiet mode is on"
            Mode.OPEN -> "Quiet mode is off"
        }
        menu(title, entries)
    }

    private fun hour(hour: Int): String = hour.toString().padStart(2, '0') + ":00"

    private fun packageUri(app: App): Uri = Uri.parse("package:${app.id.packageName}")

    private fun chooseLook() {
        menu(
            "Look",
            Look.entries.map { choice ->
                Entry(choice.title) {
                    launcher.look = choice.name
                    recreate()
                }
            }
        )
    }

    /** Night mode: when it starts, then when it ends. */
    private fun chooseNight() {
        val off = Entry("Off") {
            launcher.night = null
            refresh()
        }
        val starts = listOf(20, 21, 22, 23, 0).map { start ->
            Entry("From ${hour(start)}") {
                menu(
                    "Until",
                    listOf(5, 6, 7, 8, 9).map { end ->
                        Entry(hour(end)) {
                            launcher.night = NightSchedule(start, end)
                            refresh()
                        }
                    }
                )
            }
        }
        menu("Night mode: only the phone and the clock", listOf(off) + starts)
    }

    /** Tick list of every app: the ticked ones stay in quiet mode. */
    private fun chooseBasic() {
        val all = apps
        val chosen = launcher.basic().toMutableSet()
        val checked = BooleanArray(all.size) { all[it].id in chosen }
        AlertDialog.Builder(this)
            .setTitle("Basic apps")
            .setMultiChoiceItems(all.map { it.label }.toTypedArray(), checked) { _, index, on ->
                if (on) {
                    chosen += all[index].id
                } else {
                    chosen -= all[index].id
                }
            }
            .setPositiveButton("Done") { _, _ ->
                launcher.chooseBasic(chosen)
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSilenced() {
        AlertDialog.Builder(this)
            .setTitle("Silenced notifications")
            .setItems(quiet.notifications.silenced().toTypedArray(), null)
            .setPositiveButton("Clear") { _, _ -> quiet.notifications.forget() }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showBlocked() {
        val byId = apps.associateBy { it.id }
        val lines = launcher.blocks().entries.sortedBy { it.value }.map { (id, until) ->
            val name = byId[id]?.label ?: id.packageName
            "$name — until ${DateFormat.format("EEE d MMM, HH:mm", until)}"
        }
        AlertDialog.Builder(this)
            .setTitle("Blocked apps")
            .setItems(lines.toTypedArray(), null)
            .setNegativeButton("Close", null)
            .show()
    }

    /** True once the user gave Quiet notification access. */
    private fun canSilence(): Boolean =
        Settings.Secure.getString(contentResolver, "enabled_notification_listeners")?.contains(packageName) == true

    private fun askToSilence() {
        AlertDialog.Builder(this)
            .setTitle("Silence the other apps")
            .setMessage(
                "To dismiss notifications from apps outside your basic set, " +
                    "Quiet needs notification access. Switch Quiet on in the next screen.\n\n" +
                    RESTRICTED_SETTINGS
            )
            .setPositiveButton("Open settings") { _, _ ->
                start(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
            .setNegativeButton("Not now", null)
            .show()
    }

    private fun askForAccess() {
        AlertDialog.Builder(this)
            .setTitle("One switch for three things")
            .setMessage(
                "Locking with two taps, the unlock count and daily allowances " +
                    "all need Quiet switched on under Accessibility. Quiet uses it " +
                    "only to lock the phone and to see which app is open. It does " +
                    "not read the screen.\n\n" + RESTRICTED_SETTINGS
            )
            .setPositiveButton("Open settings") { _, _ -> start(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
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
            val (kind, enabled) = when {
                on -> 0 to 1
                else -> -1 to 0
            }
            Settings.Secure.putInt(contentResolver, DALTONIZER, kind)
            Settings.Secure.putInt(contentResolver, DALTONIZER_ENABLED, enabled)
        } catch (e: SecurityException) {
            note(
                "One step on a computer",
                "Android needs this permission granted once over USB:\n\n" +
                    "adb shell pm grant $packageName android.permission.WRITE_SECURE_SETTINGS\n\n" +
                    "Or do it by hand: Settings › Accessibility › Colour correction › Greyscale."
            )
        }
    }

    @SuppressLint("WrongConstant", "PrivateApi")
    private fun expandNotifications() {
        try {
            val service = getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(service)
        } catch (e: ReflectiveOperationException) {
            // Not available on this phone: the status bar still pulls down by hand.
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
        const val RESTRICTED_SETTINGS = "If the switch is greyed out: open App info for Quiet, tap the " +
            "three dots, and choose Allow restricted settings."
    }
}
