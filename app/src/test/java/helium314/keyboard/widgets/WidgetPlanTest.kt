// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class WidgetPlanTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private fun prefs() = context.getSharedPreferences("kvaklava_widget_plan", Context.MODE_PRIVATE)

    @Test fun `what is left is the month's count less what was made, never below zero`() = assertEquals(
        listOf(11, 0, 0, 0),
        listOf(WidgetPlan.MEDIUM to 4, WidgetPlan.SMALL to 5, WidgetPlan.SMALL to 9, WidgetPlan.NONE to 0).map { WidgetPlan.leftOf(it.first, it.second) })

    @Test fun `the largest plan has no count`() = assertEquals(Int.MAX_VALUE, WidgetPlan.leftOf(WidgetPlan.LARGE, 1000))

    @Test fun `widgets made in another month count for nothing`() =
        assertEquals(listOf(7, 0), listOf(WidgetPlan.usedIn(24323, 24323, 7), WidgetPlan.usedIn(24322, 24323, 7)))

    @Test fun `with nothing chosen there is no plan`() {
        prefs().edit().clear().commit()
        assertEquals(WidgetPlan.NONE, WidgetPlan.current(context))
        assertEquals(0, WidgetPlan.left(context))
    }

    @Test fun `a plan name nobody knows is no plan`() {
        prefs().edit().clear().putString("plan", "GIANT").commit()
        assertEquals(WidgetPlan.NONE, WidgetPlan.current(context))
    }

    @Test fun `each widget made takes one from the month`() {
        prefs().edit().clear().commit()
        WidgetPlan.choose(context, WidgetPlan.MEDIUM)
        WidgetPlan.spend(context)
        WidgetPlan.spend(context)
        assertEquals(listOf(2, 13), listOf(WidgetPlan.usedThisMonth(context), WidgetPlan.left(context)))
    }

    @Test fun `a new month starts from the full count`() {
        prefs().edit().clear().putString("plan", "SMALL").putInt("month", 1).putInt("used", 5).commit()
        assertEquals(listOf(0, 5), listOf(WidgetPlan.usedThisMonth(context), WidgetPlan.left(context)))
        WidgetPlan.spend(context)
        assertEquals(listOf(1, 4), listOf(WidgetPlan.usedThisMonth(context), WidgetPlan.left(context)))
    }

    @Test fun `widgets come with Kva+ or an own key, not with dictation alone`() {
        assertEquals(listOf(true, true, true, false),
            listOf(WidgetPlan.mayMake(true, false), WidgetPlan.mayMake(false, true), WidgetPlan.mayMake(true, true), WidgetPlan.mayMake(false, false)))
    }
}
