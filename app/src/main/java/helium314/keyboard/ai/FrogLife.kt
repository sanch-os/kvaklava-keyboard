// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.animation.ValueAnimator
import android.graphics.drawable.Animatable
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.AccelerateInterpolator
import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.core.animation.doOnEnd
import kotlin.random.Random

/** When the frog blinks, and the blink itself (design of 2026-12-18, Ж1). */
object FrogBlink {
    /** A random wait before the next blink, so the frog never blinks like a clock. */
    fun nextDelay(random: Random = Random.Default): Long =
        random.nextLong(Motion.Frog.BLINK_EVERY_MIN, Motion.Frog.BLINK_EVERY_MAX + 1)

    /**
     * Shows one blink of [skin] in [face] and returns after how many milliseconds the caller puts the open eyes
     * back. The line frog's blink moves its own eyes; the pixel frog has a single frame with them shut.
     */
    fun start(face: ImageView, skin: FrogSkin): Long {
        face.setImageResource(skin.blink)
        val moving = face.drawable as? Animatable ?: return Motion.Frog.BLINK_OPEN
        moving.start()
        return Motion.Frog.BLINK_CLOSE + Motion.Frog.BLINK_OPEN
    }
}

/** The strip's frog blinks hello as the keyboard opens in a field (Ж8). */
object FrogHello {
    /** when it last did, on the phone's uptime clock; one for the whole keyboard */
    var lastAt: Long? = null

    /** Whether to blink hello now: never in a password field or without animations, and only once in a while. */
    fun isDue(now: Long, last: Long?, passwordField: Boolean, animations: Boolean): Boolean =
        !passwordField && animations && (last == null || now - last >= Motion.Frog.HELLO_GAP)
}

/**
 * The big frog's body language on the recording screen (Ж1, Ж2, Ж6): it breathes, blinks now and then, squats as
 * its face changes and hops after a catch. Breathing and squatting scale [frame] from the middle of its bottom
 * edge, so the frog stays on the ground. [face] itself is left alone: the leap out of the key moves it.
 */
class FrogActor(private val frame: View, private val face: ImageView, private val random: Random = Random.Default) {
    var skin: FrogSkin = FrogSkin.DEFAULT

    /** the face on show; a blink passes over it without changing it */
    @DrawableRes var shownFace: Int = 0
        private set

    private var breath = 0f
    private var squashX = 1f
    private var squashY = 1f
    private var blinking = false

    private val breathing = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = Motion.Frog.BREATH
        repeatMode = ValueAnimator.REVERSE
        repeatCount = ValueAnimator.INFINITE
        interpolator = AccelerateDecelerateInterpolator()
        addUpdateListener { breath = it.animatedValue as Float; applyScale() }
    }
    private var squat: ValueAnimator? = null
    private val down = AccelerateInterpolator()
    private val up = Motion.spring(2f)

    private val eyesOpen = Runnable { if (shownFace == skin.closed) face.setImageResource(skin.closed) }
    private val nextBlink = object : Runnable {
        override fun run() {
            if (!blinking) return
            // only open eyes can blink: not a smile, not a sad or a sleeping face
            if (shownFace == skin.closed && frame.isShown) face.postDelayed(eyesOpen, FrogBlink.start(face, skin))
            face.postDelayed(this, FrogBlink.nextDelay(random))
        }
    }

    /**
     * Puts [res] on the face. With [squash] the frog first squats, lower and wider; the face changes at the
     * bottom and the frog springs back up. Without animations, or for the face already shown, it just changes.
     */
    fun setFace(@DrawableRes res: Int, squash: Boolean) {
        face.removeCallbacks(eyesOpen)
        squat?.cancel()
        if (!squash || res == shownFace || !animationsEnabled(face.context) || !frame.isShown) {
            show(res)
            return
        }
        var swapped = false
        squat = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = Motion.Frog.SQUASH
            interpolator = null // linear time: the curve is drawn below
            addUpdateListener {
                val t = it.animatedValue as Float
                val depth = if (t < SQUAT_DOWN) down.getInterpolation(t / SQUAT_DOWN)
                    else 1f - up.getInterpolation((t - SQUAT_DOWN) / (1f - SQUAT_DOWN))
                squashX = 1f + (Motion.Frog.SQUASH_X - 1f) * depth
                squashY = 1f - (1f - Motion.Frog.SQUASH_Y) * depth
                applyScale()
                if (!swapped && t >= SQUAT_DOWN) { swapped = true; show(res) }
            }
            doOnEnd {
                if (!swapped) { swapped = true; show(res) }
                squashX = 1f
                squashY = 1f
                applyScale()
            }
            start()
        }
    }

    /** Breathing, and with [blinking] a blink every few seconds while the eyes are open. Still without animations. */
    fun live(blinking: Boolean) {
        this.blinking = blinking
        face.removeCallbacks(nextBlink)
        if (!animationsEnabled(face.context)) return
        if (!breathing.isStarted) breathing.start()
        if (blinking) face.postDelayed(nextBlink, FrogBlink.nextDelay(random))
    }

    /** A small hop for joy, after the fly is caught. */
    fun hop() {
        if (!animationsEnabled(face.context)) return
        val height = -HOP_DP * frame.resources.displayMetrics.density
        frame.animate().cancel()
        frame.animate().translationY(height).setDuration(Motion.MEDIUM / 2).setInterpolator(Motion.enter()).withEndAction {
            frame.animate().translationY(0f).setDuration(Motion.MEDIUM / 2).setInterpolator(AccelerateInterpolator()).start()
        }.start()
    }

    /** Everything stops and the frog sits as drawn; the face is the caller's to set. */
    fun rest() {
        blinking = false
        face.removeCallbacks(nextBlink)
        face.removeCallbacks(eyesOpen)
        breathing.cancel()
        squat?.cancel()
        squat = null
        frame.animate().cancel()
        breath = 0f
        squashX = 1f
        squashY = 1f
        applyScale()
        frame.translationY = 0f
    }

    private fun show(@DrawableRes res: Int) {
        shownFace = res
        face.setImageResource(res)
    }

    private fun applyScale() {
        frame.pivotX = frame.width / 2f
        frame.pivotY = frame.height.toFloat()
        val grow = 1f + (Motion.Frog.BREATH_SCALE - 1f) * breath
        frame.scaleX = grow * squashX
        frame.scaleY = grow * squashY
    }

    private companion object {
        /** the share of the squat spent going down; the rest is the spring back up */
        const val SQUAT_DOWN = 0.4f
        const val HOP_DP = 12f
    }
}
