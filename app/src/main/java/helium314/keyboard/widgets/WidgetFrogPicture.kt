// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: a picture the person picked for the frog's next widget
package helium314.keyboard.widgets

import android.content.Context
import java.io.File

/**
 * «Виджет по картинке»: the person picks a screenshot or a photo first, then asks the frog for a widget. The
 * picture (already made small by [WidgetPickActivity]) waits in the cache for [WidgetRules.PICTURE_WAIT_MS] and
 * goes with the next request for a new widget, once.
 */
object WidgetFrogPicture {
    private fun file(context: Context) = File(context.cacheDir, "frog_picture.jpg")

    fun set(context: Context, picked: File) {
        picked.copyTo(file(context), overwrite = true)
        file(context).setLastModified(System.currentTimeMillis())
        picked.delete()
    }

    fun isWaiting(context: Context): Boolean = file(context).let { it.exists() && fresh(it) }

    /** The picture and its type, taken once; null when there is none or it waited too long. */
    fun take(context: Context): Pair<ByteArray, String>? {
        val f = file(context)
        if (!f.exists()) return null
        val bytes = if (fresh(f)) f.readBytes() else null
        f.delete()
        return bytes?.let { it to "image/jpeg" }
    }

    private fun fresh(f: File) = System.currentTimeMillis() - f.lastModified() in 0..WidgetRules.PICTURE_WAIT_MS
}
