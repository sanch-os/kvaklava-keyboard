// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.view.animation.Interpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator

/**
 * How long things move and how round they are, in one place (design of 2026-12-18, rule 4). The frog's screen
 * and the strip take their numbers from here; nothing on them moves longer than [LONG] before the text.
 */
object Motion {
    /** a small change: a button, a word, a blink of the strip's frog */
    const val SHORT = 150L
    /** a change of state on the screen */
    const val MEDIUM = 300L
    /** the frog's leap out of its key and back: the biggest move there is */
    const val LONG = 450L

    /** what comes in slows down as it arrives (Material's emphasized deceleration) */
    fun enter(): Interpolator = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)

    /** what leaves speeds up as it goes (Material's emphasized acceleration) */
    fun exit(): Interpolator = PathInterpolator(0.3f, 0f, 0.8f, 0.15f)

    /** the frog itself moves on a spring: a little past the mark and back */
    fun spring(tension: Float = 1.6f): Interpolator = OvershootInterpolator(tension)

    // corner radii, in dp
    const val RADIUS_SMALL = 8
    const val RADIUS_MEDIUM = 16
    const val RADIUS_LARGE = 24
    /** larger than any button here: a GradientDrawable rounds it down to half the height, which makes a pill */
    const val RADIUS_PILL = 999

    /** The frog's own beats, as the design gives them. */
    object Frog {
        /** the eyes close quickly and open a little slower, like real ones */
        const val BLINK_CLOSE = 90L
        const val BLINK_OPEN = 120L
        /** a blink comes at a random moment in this span, so it never ticks like a clock */
        const val BLINK_EVERY_MIN = 3000L
        const val BLINK_EVERY_MAX = 6000L
        /** one breath in (or out) and how much the frog grows with it */
        const val BREATH = 2400L
        const val BREATH_SCALE = 1.03f
        /** a squat as the face changes: lower and wider, then up on a spring */
        const val SQUASH = 200L
        const val SQUASH_X = 1.06f
        const val SQUASH_Y = 0.92f
        /** the tongue out to the fly and back */
        const val TONGUE = 120L
        /** the squeeze when the frog is poked */
        const val SQUISH = 90L
        /** the strip's frog says hello at most this often */
        const val HELLO_GAP = 30_000L
    }
}
