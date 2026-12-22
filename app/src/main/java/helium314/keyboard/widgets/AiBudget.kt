// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: how many times a widget asked the model today
package helium314.keyboard.widgets

/**
 * How many times one widget asked the model: [today] on the day numbered [day], and [total] ever.
 * Each request is paid for by the person (their key), so a widget gets a fixed number a day and no more.
 */
data class AiBudget(val day: Long, val today: Int, val total: Int) {
    /** The budget as it stands on [day]: a new day starts from zero. */
    fun on(day: Long): AiBudget = if (day == this.day) this else copy(day = day, today = 0)

    fun canSpend(cap: Int = WidgetRules.ASKS_PER_DAY): Boolean = today < cap

    fun spend(): AiBudget = copy(today = today + 1, total = total + 1)

    fun format(): String = "$day|$today|$total"

    companion object {
        /** Anything that is not three numbers is a budget nobody has spent from. */
        fun parse(text: String?): AiBudget {
            val parts = text.orEmpty().split('|').mapNotNull { it.toLongOrNull() }
            return if (parts.size == 3) AiBudget(parts[0], parts[1].toInt(), parts[2].toInt()) else AiBudget(0, 0, 0)
        }
    }
}
