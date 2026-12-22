// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: the subscription that unlocks making widgets with the frog
package helium314.keyboard.widgets

import android.content.Context
import java.util.Calendar

/**
 * A DEMO: picking a plan here costs nothing and nothing is checked.
 * Real money goes the way the project already chose (audit item A11, docs/superpowers/specs/2026-12-18-subscription-design.md):
 * bought on the site, a code entered in the keyboard, never Google's billing library inside a GPL keyboard.
 * The count has to live on that subscription's gateway, because a number kept on the phone can be rewritten by its owner.
 * How many widgets each plan gives a month is a placeholder until the owner decides.
 */
enum class WidgetPlan(val euros: Int, val perMonth: Int) {
    NONE(0, 0),
    SMALL(1, 5),
    MEDIUM(2, 15),
    LARGE(5, Int.MAX_VALUE);

    companion object {
        /**
         * Who may make widgets with the frog (the owner's decision of 2026-12-20): everyone with Ква+ or an own key,
         * nobody else. There is no monthly count yet: limits are stage М10.4, still open. The demo plans above are
         * no longer asked or shown.
         */
        fun mayMake(kvaOn: Boolean, ownKey: Boolean): Boolean = kvaOn || ownKey

        // its own file: the frog's settings file holds the person's key and is left alone
        private const val FILE = "kvaklava_widget_plan"

        fun current(context: Context): WidgetPlan =
            prefs(context).getString("plan", null)?.let { name -> entries.firstOrNull { it.name == name } } ?: NONE

        fun choose(context: Context, plan: WidgetPlan) = prefs(context).edit().putString("plan", plan.name).apply()

        /** widgets made this calendar month */
        fun usedThisMonth(context: Context): Int = prefs(context).let { usedIn(it.getInt("month", -1), month(), it.getInt("used", 0)) }

        /** [used] counts only if it was counted in this [month]: a new month starts from nothing. */
        internal fun usedIn(storedMonth: Int, month: Int, used: Int): Int = if (storedMonth == month) used else 0

        fun left(context: Context): Int = leftOf(current(context), usedThisMonth(context))

        /** Widgets still to make this month on [plan] after [used] were made; the largest plan has no count. */
        internal fun leftOf(plan: WidgetPlan, used: Int): Int =
            if (plan.perMonth == Int.MAX_VALUE) Int.MAX_VALUE else (plan.perMonth - used).coerceAtLeast(0)

        fun spend(context: Context) {
            prefs(context).edit().putInt("month", month()).putInt("used", usedThisMonth(context) + 1).apply()
        }

        private fun month(): Int = Calendar.getInstance().let { it.get(Calendar.YEAR) * 12 + it.get(Calendar.MONTH) }

        private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    }
}
