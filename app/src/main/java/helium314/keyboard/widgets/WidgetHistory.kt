// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: the versions of a person's widget from before the frog's last changes
package helium314.keyboard.widgets

import java.io.File

/**
 * Up to [MAX] older versions of one widget file, kept beside it: "верни виджет как был" goes back one step
 * each time it is said. Step 1 is the newest. Going back drops the version it replaces: there is no "forward".
 */
class WidgetHistory(private val file: File) {
    // step 1 keeps the name the single step had before there were five, so that one is not lost
    private fun step(n: Int) = File(file.path + if (n == 1) FIRST else "$FIRST$n")

    fun steps(): Int = (1..MAX).takeWhile { step(it).exists() }.size

    /** Call before writing a new version: the file as it is now becomes step 1, the oldest step falls off. */
    fun push() {
        if (!file.exists()) return
        for (n in minOf(steps(), MAX - 1) downTo 1) step(n).copyTo(step(n + 1), overwrite = true)
        file.copyTo(step(1), overwrite = true)
    }

    /** Puts step 1 back into the file. False, with nothing touched, when there is no older version. */
    fun pop(): Boolean {
        val count = steps()
        if (count == 0) return false
        step(1).copyTo(file, overwrite = true)
        for (n in 2..count) step(n).copyTo(step(n - 1), overwrite = true)
        step(count).delete()
        return true
    }

    fun clear() = (1..MAX).forEach { step(it).delete() }

    companion object {
        const val MAX = 5
        private const val FIRST = ".prev"
    }
}
