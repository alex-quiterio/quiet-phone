package dev.quiet.phone

import android.app.Activity
import android.content.ComponentName
import android.graphics.Typeface
import android.os.Bundle
import android.os.CountDownTimer
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

/**
 * A plain screen that counts down before an app opens, for apps marked
 * "wait before opening". When the count ends the choice is still the user's.
 */
class PauseActivity : Activity() {
    private var timer: CountDownTimer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        val look = Store(this).look
        setTheme(look.style)
        super.onCreate(savedInstanceState)
        val component = intent.getStringExtra(EXTRA_COMPONENT)
            ?.let { ComponentName.unflattenFromString(it) }
        if (component == null) {
            finish()
            return
        }
        val pad = (24 * resources.displayMetrics.density).toInt()

        fun text(size: Float, color: Int, font: String = "sans-serif-light") =
            TextView(this).apply {
                textSize = size
                setTextColor(color)
                typeface = Typeface.create(font, Typeface.NORMAL)
                gravity = Gravity.CENTER
                setPadding(pad, pad / 2, pad, pad / 2)
            }

        val name = text(12f, look.dim, "sans-serif-medium").apply {
            text = intent.getStringExtra(EXTRA_LABEL)
            isAllCaps = true
            letterSpacing = 0.18f
        }
        val count = text(96f, look.fg, "sans-serif-thin")
        val open = text(24f, look.fg).apply {
            text = "open"
            visibility = View.INVISIBLE
            setOnClickListener {
                launch(component)
                finish()
            }
        }
        val leave = text(24f, look.dim).apply {
            text = "not now"
            setOnClickListener { finish() }
        }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(look.bg)
            fitsSystemWindows = true
        }
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        for (view in listOf(name, count, open, leave)) column.addView(view, wrap, wrap)
        setContentView(column)

        timer = object : CountDownTimer(Store.PAUSE_SECONDS * 1000L, 250) {
            override fun onTick(left: Long) {
                val now = ((left + 999) / 1000).toString()
                if (count.text.toString() == now) return
                // Each number breathes in.
                count.text = now
                count.alpha = 0.25f
                count.animate().alpha(1f).setDuration(600)
            }

            override fun onFinish() {
                count.text = "0"
                open.alpha = 0f
                open.visibility = View.VISIBLE
                open.animate().alpha(1f).setDuration(500)
            }
        }.start()
    }

    override fun onDestroy() {
        timer?.cancel()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_COMPONENT = "component"
        const val EXTRA_LABEL = "label"
    }
}
