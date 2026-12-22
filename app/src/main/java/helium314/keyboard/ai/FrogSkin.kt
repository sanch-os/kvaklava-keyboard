// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import helium314.keyboard.latin.R

/** How the frog is drawn. A new look is one more entry here plus its drawings: the key, five faces and a blink. */
enum class FrogSkin(
    @StringRes val title: Int,
    @DrawableRes val key: Int,
    @DrawableRes val closed: Int,
    @DrawableRes val open: Int,
    @DrawableRes val happy: Int,
    @DrawableRes val sad: Int,
    @DrawableRes val asleep: Int,
    /** one blink of the resting face: moving eyes for the lines, a frame with them shut for the pixels */
    @DrawableRes val blink: Int,
) {
    // the first one is what a fresh install shows
    LINES(R.string.ai_frog_skin_lines, R.drawable.ic_frog_line,
        R.drawable.frog_line_closed, R.drawable.frog_line_open, R.drawable.frog_line_happy, R.drawable.frog_line_sad,
        R.drawable.frog_line_asleep, R.drawable.frog_line_blink),
    PIXEL(R.string.ai_frog_skin_pixel, R.drawable.ic_frog,
        R.drawable.frog_closed, R.drawable.frog_open, R.drawable.frog_happy, R.drawable.frog_sad, R.drawable.frog_asleep,
        R.drawable.frog_blink);

    companion object {
        val DEFAULT = LINES

        /** Nothing stored, or a look removed in a later version, gives the default one. */
        fun byName(name: String?): FrogSkin = entries.firstOrNull { it.name == name } ?: DEFAULT

        fun of(context: Context): FrogSkin = byName(AiPrefs.frogSkinName(context))
    }
}
