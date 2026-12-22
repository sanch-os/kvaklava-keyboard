// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AiBudgetTest {
    private val empty = AiBudget(day = 0, today = 0, total = 0)

    @Test fun `an empty budget can spend`() = assertTrue(empty.on(100).canSpend())

    @Test fun `the daily cap closes it`() {
        var budget = empty.on(100)
        repeat(WidgetRules.ASKS_PER_DAY) { assertTrue(budget.canSpend()); budget = budget.spend() }
        assertFalse(budget.canSpend())
        assertEquals(WidgetRules.ASKS_PER_DAY, budget.today)
    }

    @Test fun `a new day starts from zero and keeps the total`() =
        assertEquals(AiBudget(101, 0, 30), AiBudget(100, 30, 30).on(101))

    @Test fun `the same day changes nothing`() = assertEquals(AiBudget(100, 7, 9), AiBudget(100, 7, 9).on(100))

    @Test fun `spending counts today and in all`() = assertEquals(AiBudget(100, 8, 10), AiBudget(100, 7, 9).spend())

    @Test fun `text round trip`() = assertEquals(AiBudget(100, 7, 9), AiBudget.parse(AiBudget(100, 7, 9).format()))

    @Test fun `unreadable text is an empty budget`() =
        assertEquals(listOf(empty, empty, empty), listOf(AiBudget.parse(null), AiBudget.parse("x"), AiBudget.parse("1|2")))
}
