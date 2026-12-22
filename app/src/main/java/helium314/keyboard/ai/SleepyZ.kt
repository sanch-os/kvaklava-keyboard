// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import android.view.animation.LinearInterpolator

/**
 * "Heard nothing": three letters z float up from the sleeping frog and melt away (Ж5). Drawn on the recording
 * screen's canvas, beside the frog's head; they stay below its top edge, clear of the label over it. Without
 * animations they stand still, one above the other.
 */
internal class SleepyZ(private val host: View, color: Int) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    private val at = FloatArray(3)
    private var shown = false
    private var still = false
    private val drift = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = LOOP_MS
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { host.invalidate() }
    }

    fun start(still: Boolean) {
        drift.cancel()
        shown = true
        this.still = still
        if (!still) drift.start()
        host.invalidate()
    }

    fun stop() {
        if (!shown) return
        shown = false
        drift.cancel()
        host.invalidate()
    }

    /** [frogCx], [frogTop], [frogSize]: the frog's place at rest. */
    fun draw(canvas: Canvas, frogCx: Float, frogTop: Float, frogSize: Float) {
        if (!shown) return
        for (i in 0 until COUNT) {
            val phase = if (still) STILL_PHASES[i] else (drift.animatedFraction + i.toFloat() / COUNT) % 1f
            place(phase, frogCx, frogTop, frogSize, at)
            paint.textSize = at[2]
            // each comes up quickly and fades slowly as it rises
            val opacity = if (still) STILL_OPACITY else if (phase < 0.2f) phase / 0.2f else (1f - phase) / 0.8f
            paint.alpha = (255 * opacity).toInt()
            canvas.drawText("z", at[0], at[1], paint)
        }
    }

    companion object {
        /**
         * Where a letter is at [phase] (0..1 of its way) beside a frog whose resting frame has its middle at [cx], its
         * top edge at [top] and is [size] wide: it leaves the right side of the head at eye level and drifts up and
         * outwards, growing. Puts x, the baseline's y and the letter's size into [out]. The size follows the frog,
         * not the reading font: the letters are part of the picture, and a large font would push them into the label.
         */
        fun place(phase: Float, cx: Float, top: Float, size: Float, out: FloatArray) {
            out[0] = cx + size * (0.42f + 0.40f * phase)
            out[1] = top + size * (0.34f - 0.22f * phase)
            out[2] = size * (0.125f + 0.085f * phase)
        }

        private const val COUNT = 3
        private const val LOOP_MS = 2400L
        private val STILL_PHASES = floatArrayOf(0.25f, 0.5f, 0.75f)
        private const val STILL_OPACITY = 0.8f
    }
}
