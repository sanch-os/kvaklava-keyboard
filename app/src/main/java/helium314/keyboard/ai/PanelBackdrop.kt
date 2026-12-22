// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import helium314.keyboard.latin.R
import kotlin.math.hypot
import kotlin.math.max

/**
 * What lies under the frog on the recording screen: the screen is lighter around the frog and darker towards
 * its edges (Ж14), and a soft green glow behind the frog grows with the voice (Ж3), so "I am listening" shows
 * even in silence. Replaces the flat green wash. [base] is the keyboard's own background colour.
 */
internal class PanelBackdrop(context: Context, private val base: Int) {
    /** 0..1: how much of the glow shows. 1 while the frog listens, less once it stops, 0 with the screen closed */
    var strength = 0f
    private var fade: ValueAnimator? = null

    private val centre = ColorUtils.blendARGB(base, Color.WHITE, CENTRE_LIFT)
    private val edge = ColorUtils.blendARGB(base, Color.BLACK, EDGE_DROP)
    private val depthPaint = Paint()
    // the size and centre the depth was drawn for
    private var depthWidth = 0
    private var depthHeight = 0
    private var depthX = Float.NaN
    private var depthY = Float.NaN

    private val green = ContextCompat.getColor(context, R.color.ai_frog)
    // one glow of radius 1 at the origin, moved and stretched for each frame: nothing new is made per frame
    private val glowShader = RadialGradient(0f, 0f, 1f, ColorUtils.setAlphaComponent(green, 255),
        ColorUtils.setAlphaComponent(green, 0), Shader.TileMode.CLAMP)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = glowShader }
    private val glowMatrix = Matrix()

    /** The glow brightens or dims to [target]; at once when the phone asks for no animations. */
    fun fadeTo(target: Float, host: View) {
        fade?.cancel()
        if (!animationsEnabled(host.context)) {
            strength = target
            host.invalidate()
            return
        }
        fade = ValueAnimator.ofFloat(strength, target).apply {
            duration = Motion.MEDIUM
            addUpdateListener { strength = it.animatedValue as Float; host.invalidate() }
            start()
        }
    }

    fun cancel() {
        fade?.cancel()
        fade = null
    }

    /** [cx], [cy]: the middle of the frog; [level]: the voice, 0..1. */
    fun draw(canvas: Canvas, width: Int, height: Int, cx: Float, cy: Float, frogSize: Float, level: Float) {
        if (width == 0 || height == 0) return
        if (width != depthWidth || height != depthHeight || cx != depthX || cy != depthY) {
            val reach = hypot(max(cx, width - cx), max(cy, height - cy))
            depthPaint.shader = RadialGradient(cx, cy, reach, intArrayOf(centre, base, edge), floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP)
            depthWidth = width
            depthHeight = height
            depthX = cx
            depthY = cy
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), depthPaint)
        if (strength <= 0f) return
        val radius = frogSize * (0.95f + 0.35f * level)
        glowMatrix.setScale(radius, radius)
        glowMatrix.postTranslate(cx, cy)
        glowShader.setLocalMatrix(glowMatrix)
        glowPaint.alpha = (255 * strength * (0.16f + 0.22f * level)).toInt().coerceIn(0, 255)
        canvas.drawCircle(cx, cy, radius, glowPaint)
    }

    private companion object {
        /** how much lighter the middle is, and how much darker the edges: depth, not a spotlight */
        const val CENTRE_LIFT = 0.08f
        const val EDGE_DROP = 0.06f
    }
}
