// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import helium314.keyboard.latin.R

/**
 * The small frog: a dark glass pill with a green glow, shown under the toolbar while the frog key is held,
 * instead of the screen over the whole keyboard. The keys stay in sight around it.
 *
 * It only draws; [AiPanelView] decides what it says. Its glow is painted inside its own padding, so nothing
 * around it has to stop clipping.
 */
class MiniFrogCard(context: Context) : LinearLayout(context) {
    private val green = ContextCompat.getColor(context, R.color.ai_frog)
    private val glowPad = dp(14).toFloat()
    private val pill = RectF()

    /** the frog itself, white on a green coin */
    val frog = ImageView(context)
    private val coin = FrameLayout(context)
    /** what was heard, or what the frog is doing: one large line, its end in sight */
    val text = TextView(context)
    /** the time spoken and the mode, small and green */
    val line = TextView(context)

    /** 0..1, how loud the voice is now; the glow follows it */
    var level = 0f

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(1.5f) }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = green }
    private val shine = Matrix()
    private val clip = android.graphics.Path()

    /** one slow turn: the edge's light runs round, the rings spread from the coin */
    private val clock = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2400
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { invalidate() }
    }
    private var listening = false

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setWillNotDraw(false)
        val pad = glowPad.toInt()
        setPadding(pad + dp(8), pad + dp(7), pad + dp(20), pad + dp(7))
        minimumWidth = dp(280)

        coin.background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(LIGHT_GREEN, green),
        ).apply { shape = android.graphics.drawable.GradientDrawable.OVAL }
        frog.setColorFilter(Color.WHITE) // a green frog would vanish on its green coin
        coin.addView(frog, FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER))
        addView(coin, LayoutParams(dp(46), dp(46)))

        addView(LinearLayout(context).apply {
            orientation = VERTICAL
            text.apply {
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                maxLines = 1
                // the newest words matter while speaking: the start gives way
                ellipsize = TextUtils.TruncateAt.START
            }
            addView(text, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
            line.apply {
                setTextColor(LIGHT_GREEN)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                maxLines = 1
            }
            addView(line, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(12) })
    }

    /** Rings and a breathing glow while listening; a calm glow otherwise. */
    fun setListening(on: Boolean) {
        listening = on
        if (!clock.isRunning && animationsEnabled(context)) clock.start()
        invalidate()
    }

    fun stopAnimations() {
        clock.cancel()
        level = 0f
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        pill.set(glowPad, glowPad, w - glowPad, h - glowPad)
        // deep green glass, a little lighter at the top like light falling on it
        fill.shader = LinearGradient(0f, pill.top, 0f, pill.bottom, GLASS_TOP, GLASS_BOTTOM, Shader.TileMode.CLAMP)
        edge.shader = LinearGradient(0f, 0f, w * 0.6f, 0f,
            intArrayOf(withAlpha(green, 70), withAlpha(LIGHT_GREEN, 255), withAlpha(green, 70)), null, Shader.TileMode.MIRROR)
    }

    override fun onDraw(canvas: Canvas) {
        val radius = pill.height() / 2
        val t = if (clock.isRunning) clock.animatedFraction else 0f
        val breath = if (listening) 0.55f + 0.45f * level else 0.4f
        // the outer glow: a few widening, fading outlines read as a soft light without a blur
        for (i in GLOW_STEPS downTo 1) {
            val spread = glowPad * i / GLOW_STEPS
            glow.color = withAlpha(green, (GLOW_ALPHA * breath * (1f - i.toFloat() / (GLOW_STEPS + 1))).toInt())
            canvas.drawRoundRect(pill.left - spread, pill.top - spread, pill.right + spread, pill.bottom + spread,
                radius + spread, radius + spread, glow)
        }
        canvas.drawRoundRect(pill, radius, radius, fill)
        // the light on the edge runs round slowly
        shine.setTranslate(width * 1.2f * t, 0f)
        edge.shader?.setLocalMatrix(shine)
        canvas.drawRoundRect(pill, radius, radius, edge)

        // behind the coin: a green halo that swells with the voice, and rings spreading from it
        val cx = coin.left + coin.width / 2f
        val cy = coin.top + coin.height / 2f
        val r = coin.width / 2f
        if (r > 0) {
            // the light stays inside the glass, like a ripple in it
            canvas.save()
            clip.reset()
            clip.addRoundRect(pill, radius, radius, android.graphics.Path.Direction.CW)
            canvas.clipPath(clip)
            val haloR = r * (1.5f + (if (listening) 0.5f * level else 0f))
            halo.shader = RadialGradient(cx, cy, haloR, withAlpha(green, 150), withAlpha(green, 0), Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, haloR, halo)
            if (listening && clock.isRunning) for (i in 0 until RINGS) {
                val phase = (t * 2 + i.toFloat() / RINGS) % 1f
                ring.alpha = ((90 + 140 * level) * (1f - phase)).toInt()
                ring.strokeWidth = dp(1.5f) * (1f + level)
                canvas.drawCircle(cx, cy, r + r * (0.25f + 0.6f * level) * phase * 2, ring)
            }
            canvas.restore()
        }
        super.onDraw(canvas)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stopAnimations()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun dp(value: Float) = value * resources.displayMetrics.density
    private fun withAlpha(color: Int, alpha: Int) = (color and 0xFFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    private companion object {
        const val LIGHT_GREEN = 0xFF8CF5A6.toInt()
        const val GLASS_TOP = 0xF2213328.toInt()
        const val GLASS_BOTTOM = 0xF20E1611.toInt()
        const val GLOW_STEPS = 6
        const val GLOW_ALPHA = 90
        const val RINGS = 2
    }
}
