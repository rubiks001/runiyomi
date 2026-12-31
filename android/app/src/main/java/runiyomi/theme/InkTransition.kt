package runiyomi.theme

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import androidx.compose.ui.geometry.Offset
import androidx.core.animation.doOnEnd
import androidx.core.content.getSystemService
import androidx.core.graphics.createBitmap
import eu.kanade.domain.ui.model.ThemeMode
import eu.kanade.domain.ui.model.setAppCompatDelegateThemeMode
import mihon.app.di.appGraph
import kotlin.math.abs
import kotlin.math.max
import kotlin.random.Random

/**
 * Ink that runs down from the box and turns what it passes dark, or runs back up into it.
 *
 * Android starts the activity again for new colours. A picture of the screen from before lies on top of the new one
 * meanwhile, and the ink decides how much of it is left.
 */
object InkTransition {

    private class Pending(val before: Bitmap, val from: Offset, val toDark: Boolean, val time: Long)

    private var pending: Pending? = null

    fun switchTheme(activity: Activity, toDark: Boolean, from: Offset) {
        val apply = {
            val mode = if (toDark) ThemeMode.DARK else ThemeMode.LIGHT
            activity.appGraph.uiPreferences.themeMode.set(mode)
            setAppCompatDelegateThemeMode(mode)
        }
        val view = activity.window.decorView
        val isStill = !ValueAnimator.areAnimatorsEnabled() ||
            activity.getSystemService<ActivityManager>()?.isLowRamDevice != false
        if (isStill || view.width == 0 || view.height == 0) {
            apply()
            return
        }
        try {
            val picture = createBitmap(view.width, view.height)
            PixelCopy.request(
                activity.window,
                picture,
                { result ->
                    if (result == PixelCopy.SUCCESS) {
                        pending = Pending(picture, from, toDark, System.currentTimeMillis())
                    }
                    apply()
                },
                Handler(Looper.getMainLooper()),
            )
        } catch (_: IllegalArgumentException) {
            // The window has nothing to copy yet
            apply()
        }
    }

    /** Call when the activity has its new colours. */
    fun continueIn(activity: Activity) {
        val ink = pending ?: return
        pending = null
        if (System.currentTimeMillis() - ink.time > MAX_AGE_MILLIS) return
        val root = activity.window.decorView as? ViewGroup ?: return
        val view = InkView(activity, ink.before, ink.from, ink.toDark)
        root.addView(view, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        // Wait for the first picture of the new screen, so it's there when the ink starts
        view.postOnAnimation { view.start { root.removeView(view) } }
    }

    private const val MAX_AGE_MILLIS = 3000
}

@SuppressLint("ViewConstructor")
private class InkView(
    activity: Activity,
    private val before: Bitmap,
    private val from: Offset,
    private val toDark: Boolean,
) : View(activity) {

    private val density = resources.displayMetrics.density
    private val drips = List(max(9, (before.width / density / 40).toInt())) {
        (if (it % 2 == 1) 0.55f else 0f) + Random.nextFloat() * 0.45f
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(0x7C, 0x3A, 0xED)
        style = Paint.Style.STROKE
        strokeWidth = 6 * density
        strokeJoin = Paint.Join.ROUND
    }
    private val ink = Path()
    private var progress = 0f

    fun start(onEnd: () -> Unit) {
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (toDark) 1300 else 1000
            interpolator = LinearInterpolator()
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            doOnEnd { onEnd() }
        }.start()
    }

    override fun onDraw(canvas: Canvas) {
        updateInk(if (toDark) progress else 1f - progress)
        canvas.save()
        // The picture from before is the light part while the ink falls, and the dark one while it goes back
        if (toDark) canvas.clipOutPath(ink) else canvas.clipPath(ink)
        canvas.drawBitmap(before, 0f, 0f, null)
        canvas.restore()
        canvas.drawPath(ink, line)
    }

    private fun updateInk(time: Float) {
        val edge = 20 * density
        val step = width.toFloat() / (drips.size - 1)
        val reach = max(from.x, width - from.x).coerceAtLeast(1f)
        val start = from.y * minOf(1f, time * 8)
        fun yAt(index: Int): Float {
            val late = abs(index * step - from.x) / reach * 0.38f + drips[index] * 0.16f
            return max(-edge, start + (time * 1.62f - late) / 1.06f * (height + 2 * edge - from.y))
        }
        ink.rewind()
        ink.moveTo(-edge, -edge)
        var x = 0f
        var y = yAt(0)
        ink.lineTo(-edge, y)
        ink.lineTo(x, y)
        for (index in 1..drips.lastIndex) {
            val nextX = index * step
            val nextY = yAt(index)
            val middle = (x + nextX) / 2
            ink.cubicTo(middle, y, middle, nextY, nextX, nextY)
            x = nextX
            y = nextY
        }
        ink.lineTo(width + edge, y)
        ink.lineTo(width + edge, -edge)
        ink.close()
    }

    /** Taps in this second would hit something that can't be seen well. */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent) = true
}
