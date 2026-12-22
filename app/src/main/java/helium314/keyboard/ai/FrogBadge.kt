// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import androidx.core.content.ContextCompat
import helium314.keyboard.latin.R

/** What each frog is called and wears in its corner, so the strip shows which one a tap will use. */
object FrogBadge {
    fun name(frog: Frog): Int = when (frog) {
        Frog.KVA -> R.string.ai_frog_kva
        Frog.OWN_KEY -> R.string.ai_frog_own_key
        Frog.DICTATION -> R.string.ai_frog_dictation
    }

    fun iconOf(frog: Frog): Int = icon(frog)
    fun colorOf(frog: Frog): Int = color(frog)

    private fun icon(frog: Frog): Int = when (frog) {
        Frog.KVA -> R.drawable.ic_frog_badge_star
        Frog.OWN_KEY -> R.drawable.ic_frog_badge_key
        Frog.DICTATION -> R.drawable.ic_ai_mic
    }

    // dark enough for a white sign on them in day and night themes alike
    private fun color(frog: Frog): Int = when (frog) {
        Frog.KVA -> 0xFFB26A00.toInt()
        Frog.OWN_KEY -> 0xFF1E5AA8.toInt()
        Frog.DICTATION -> 0xFF5F6368.toInt()
    }

    /** [face] with a small round sign of [frog] in its lower right corner. */
    fun wear(context: Context, face: Drawable, frog: Frog): Drawable {
        val density = context.resources.displayMetrics.density
        val size = (face.intrinsicHeight * 0.42f).toInt().coerceAtLeast((10 * density).toInt())
        val disc = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color(frog)); setStroke((1 * density).toInt().coerceAtLeast(1), Color.WHITE) }
        val sign = ContextCompat.getDrawable(context, icon(frog))!!.mutate().apply { setTint(Color.WHITE) }
        val badge = LayerDrawable(arrayOf(disc, InsetDrawable(sign, (size * 0.2f).toInt())))
        return LayerDrawable(arrayOf(face, badge)).apply {
            setLayerSize(1, size, size)
            setLayerGravity(1, Gravity.BOTTOM or Gravity.END)
        }
    }
}
