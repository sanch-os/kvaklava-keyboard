// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import java.util.TimeZone

/**
 * A DEMO of how the free version is meant to count: so many requests a day for nothing, more for watching
 * an ad. Nothing here shows an ad or stops the frog; it only lets the idea be seen and tried. The real
 * count has to live on a server, because a number kept on the phone can be rewritten by its owner.
 */
data class Quota(val day: Long, val usedToday: Int, val bonus: Int) {
    /** what is left of today's free requests */
    val freeLeft: Int get() = (DAILY - usedToday).coerceAtLeast(0)

    /** requests left altogether: today's free ones and the earned ones */
    val left: Int get() = freeLeft + bonus

    /** The free requests come back every morning; the earned ones stay until they are spent. */
    fun on(today: Long): Quota = if (today == day) this else copy(day = today, usedToday = 0)

    /** One request: the free ones go first, so the earned ones are never lost overnight. */
    fun spend(): Quota = if (usedToday < DAILY) copy(usedToday = usedToday + 1) else copy(bonus = (bonus - 1).coerceAtLeast(0))

    fun reward(): Quota = copy(bonus = (bonus + PER_AD).coerceAtMost(MAX_BONUS))

    companion object {
        /** Shown in test builds only: a release must not carry a pretend ad button or a number nobody can explain. */
        val DEMO: Boolean = helium314.keyboard.latin.BuildConfig.DEBUG
        const val DAILY = 20
        const val PER_AD = 10
        const val MAX_BONUS = 100
        /** at this many left the number next to the frog turns into a warning */
        const val LOW = 5
    }
}

/** The number of the day where the user lives, so the free requests come back at their midnight. */
fun dayNumber(nowMs: Long = System.currentTimeMillis(), zone: TimeZone = TimeZone.getDefault()): Long =
    Math.floorDiv(nowMs + zone.getOffset(nowMs), 86_400_000L)
