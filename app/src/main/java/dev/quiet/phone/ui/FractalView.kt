package dev.quiet.phone.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import java.util.Calendar
import kotlin.concurrent.thread
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin

/**
 * The home screen's background: a Julia set drawn faintly in one colour.
 * Only the edge of the set glows; its inside and the far outside stay
 * empty, so the words in front remain easy to read.
 *
 * The shape depends on the time. It turns once around in a day, so the
 * picture at noon is not the picture in the evening.
 */
class FractalView(context: Context, private val colour: Int) : View(context) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val whole = Rect()
    private var picture: Bitmap? = null
    private var drawnStep = -1
    private var asked = 0

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        whole.set(0, 0, w, h)
        drawnStep = -1
        refresh()
    }

    /** Draws the picture again if the time has moved on to the next shape. */
    fun refresh() {
        val step = minuteOfDay() / MINUTES_PER_STEP
        if (width == 0 || height == 0 || step == drawnStep) {
            return
        }
        drawnStep = step
        val request = ++asked
        val columns = width / SHRINK
        val rows = height / SHRINK
        val angle = 2 * Math.PI * step * MINUTES_PER_STEP / MINUTES_PER_DAY
        thread {
            val pixels = julia(columns, rows, RADIUS * cos(angle), RADIUS * sin(angle))
            val drawn = Bitmap.createBitmap(pixels, columns, rows, Bitmap.Config.ARGB_8888)
            post {
                // A newer request may have been made while this one was drawn.
                if (request == asked) {
                    picture = drawn
                    alpha = 0f
                    animate().alpha(1f).setDuration(FADE_MILLIS)
                    invalidate()
                }
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        picture?.let { canvas.drawBitmap(it, null, whole, paint) }
    }

    private fun minuteOfDay(): Int {
        val now = Calendar.getInstance()
        return now.get(Calendar.HOUR_OF_DAY) * MINUTES_PER_HOUR + now.get(Calendar.MINUTE)
    }

    /**
     * One pixel per point z of the plane, repeating z = z² + c and counting
     * the steps until z leaves the circle of radius 2. Points that leave
     * late are near the edge of the set and are drawn brightest.
     */
    private fun julia(columns: Int, rows: Int, cReal: Double, cImaginary: Double): IntArray {
        val pixels = IntArray(columns * rows)
        val rgb = colour and RGB_MASK
        // The set is longer than it is wide, so its long side runs down the screen.
        val scale = SPAN / rows
        for (row in 0 until rows) {
            for (column in 0 until columns) {
                var real = (row - rows * CENTRE) * scale
                var imaginary = (column - columns / 2.0) * scale
                var steps = 0
                while (steps < MAX_STEPS && real * real + imaginary * imaginary < ESCAPE) {
                    val next = real * real - imaginary * imaginary + cReal
                    imaginary = 2 * real * imaginary + cImaginary
                    real = next
                    steps++
                }
                if (steps in 1 until MAX_STEPS) {
                    // Smooth the count so the glow has no visible bands.
                    val size = ln(real * real + imaginary * imaginary) / 2
                    val smooth = (steps + 1 - ln(size) / LN_2) / MAX_STEPS
                    val glow = smooth.coerceIn(0.0, 1.0).pow(GAMMA)
                    pixels[row * columns + column] = ((glow * MAX_ALPHA).toInt() shl ALPHA_SHIFT) or rgb
                }
            }
        }
        return pixels
    }

    private companion object {
        /** The picture is drawn at a quarter of the screen's size and stretched. */
        const val SHRINK = 4
        const val MINUTES_PER_HOUR = 60
        const val MINUTES_PER_DAY = 1440
        const val MINUTES_PER_STEP = 10
        const val FADE_MILLIS = 900L

        /** c moves on a circle of this radius, where every shape is a rich one. */
        const val RADIUS = 0.7885

        /** How much of the plane the screen's height covers, and where its centre sits. */
        const val SPAN = 3.4
        const val CENTRE = 0.56
        const val MAX_STEPS = 80
        const val ESCAPE = 4.0
        const val GAMMA = 1.6

        /** The brightest pixel is about a third opaque. */
        const val MAX_ALPHA = 88
        const val ALPHA_SHIFT = 24
        const val RGB_MASK = 0x00FFFFFF
        val LN_2 = ln(2.0)
    }
}
