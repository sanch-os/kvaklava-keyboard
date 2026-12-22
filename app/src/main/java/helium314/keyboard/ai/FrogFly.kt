// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.animation.doOnEnd
import androidx.core.content.ContextCompat
import helium314.keyboard.latin.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The fly that stands for a request on its way (Ж4). It circles over the frog's head while the model works; when
 * the answer comes the frog's tongue shoots out and the fly is gone; when the request fails the fly makes off.
 * The answer is already in the field by then: the fly never holds the text back. Drawn on the recording screen's
 * canvas in two passes: the far half of the round under the screen's own views, so the fly slips behind the label
 * over the frog's head, the near half over them, in front of the frog. The fly is the user's own drawing, its wings
 * beating ([R.drawable.ai_fly_flutter]).
 */
internal class FrogFly(private val host: View) {
    private enum class Act { NONE, CIRCLING, CATCHING, LEAVING }

    private val density = host.resources.displayMetrics.density
    private val fly: Drawable = ContextCompat.getDrawable(host.context, R.drawable.ai_fly_flutter)!!.mutate()
        .also { it.callback = host }
    private val halfWidth = FLY_WIDTH_DP * density / 2
    private val halfHeight = FLY_HEIGHT_DP * density / 2
    private val tonguePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = TONGUE_COLOUR
        strokeWidth = TONGUE_DP * density
        strokeCap = Paint.Cap.ROUND
    }

    private var act = Act.NONE
    /** without animations the fly sits still on the frog's head and simply goes when the request ends */
    private var still = false
    private val at = FloatArray(2)
    private var appear = 1f
    private var reach = 0f
    private var caught = false
    private var away = 0f

    private val circling = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = ORBIT_MS
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { host.invalidate() }
    }
    /** the fly coming in, the tongue, or the flight away: one at a time */
    private var move: ValueAnimator? = null

    val isFlying: Boolean get() = act == Act.CIRCLING

    fun owns(who: Drawable): Boolean = who === fly

    fun circle(still: Boolean) {
        stop()
        act = Act.CIRCLING
        this.still = still
        if (still) return host.invalidate()
        (fly as? Animatable)?.start()
        circling.start()
        appear = 0f
        move = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = Motion.SHORT
            addUpdateListener { appear = it.animatedValue as Float }
            start()
        }
    }

    /** The tongue goes out to the fly and back; the fly is gone at its tip. [then] runs once it is swallowed. */
    fun catchIt(then: () -> Unit) {
        if (act != Act.CIRCLING || still) {
            stop()
            return then()
        }
        settle(Act.CATCHING)
        move = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = Motion.Frog.TONGUE
            addUpdateListener {
                val t = it.animatedValue as Float
                reach = if (t < 0.5f) t * 2 else (1f - t) * 2
                if (t >= 0.5f) caught = true
                host.invalidate()
            }
            // a catch cut short by a closing screen does not cheer
            doOnEnd { if (act == Act.CATCHING) { stop(); then() } }
            start()
        }
    }

    /** The request failed: the fly darts up and away and melts. */
    fun flyAway() {
        if (act != Act.CIRCLING) return
        if (still) return stop()
        settle(Act.LEAVING)
        move = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = Motion.LONG
            interpolator = Motion.exit()
            addUpdateListener { away = it.animatedValue as Float; host.invalidate() }
            doOnEnd { if (act == Act.LEAVING) stop() }
            start()
        }
    }

    fun stop() {
        act = Act.NONE
        circling.cancel()
        move?.cancel()
        move = null
        (fly as? Animatable)?.stop()
        appear = 1f
        reach = 0f
        caught = false
        away = 0f
        host.invalidate()
    }

    /** The fly stops where it is for what comes next; it has fully arrived by then. */
    private fun settle(next: Act) {
        act = next
        move?.cancel()
        appear = 1f
        circling.pause()
    }

    /**
     * Draws the fly, and the tongue reaching for it, if they are on the [behind] side of the frog this frame.
     * [frogCx], [frogTop], [frogSize]: the frog's place at rest; [mouthY]: where the tongue comes from.
     */
    fun draw(canvas: Canvas, frogCx: Float, frogTop: Float, frogSize: Float, mouthY: Float, behind: Boolean) {
        if (act == Act.NONE) return
        // a catch or a flight away starts where the round stopped, so the fly keeps the side it was on
        val t = if (still) ON_THE_HEAD else circling.animatedFraction
        if (isBehind(t) != behind) return
        orbit(t, frogCx, frogTop, frogSize, at)
        var x = at[0]
        var y = at[1]
        if (act == Act.LEAVING) {
            x += away * host.width * 0.6f
            y -= away * (y + 2 * halfHeight)
        }
        if (act == Act.CATCHING && reach > 0f)
            canvas.drawLine(frogCx, mouthY, frogCx + (x - frogCx) * reach, mouthY + (y - mouthY) * reach, tonguePaint)
        if (caught) return
        fly.alpha = (255 * appear * (1f - away)).toInt()
        fly.setBounds((x - halfWidth).toInt(), (y - halfHeight).toInt(), (x + halfWidth).toInt(), (y + halfHeight).toInt())
        fly.draw(canvas)
    }

    companion object {
        /**
         * Where the fly is at [t] (0..1 of one round) over a frog whose resting frame has its middle at [cx], its top
         * edge at [top] and is [size] wide: a flat loop over the head, low enough to be seen with the frog and high
         * enough to pass above its eyes, with a little bobbing on the way. Puts x and y into [out].
         */
        fun orbit(t: Float, cx: Float, top: Float, size: Float, out: FloatArray) {
            val angle = 2 * PI * t
            out[0] = cx + 0.62f * size * cos(angle).toFloat()
            out[1] = top - 0.02f * size + 0.08f * size * sin(angle).toFloat() + 0.03f * size * sin(3 * angle).toFloat()
        }

        /** Whether the fly is on the far side of the frog at [t]: the upper half of the round, above the head. */
        fun isBehind(t: Float): Boolean = sin(2 * PI * t) < 0

        /** the nearest point of the round, low over the frog's head, between its eyes */
        private const val ON_THE_HEAD = 0.25f
        private const val ORBIT_MS = 1600L
        private const val FLY_WIDTH_DP = 30f
        private const val FLY_HEIGHT_DP = 20f
        private const val TONGUE_DP = 4f
        private const val TONGUE_COLOUR = 0xFFE57373.toInt()
    }
}
