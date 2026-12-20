// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import java.util.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals

class QuotaTest {
    private val fresh = Quota(day = 7, usedToday = 0, bonus = 0)

    @Test fun `a new day starts with the whole free allowance`() = assertEquals(Quota.DAILY, fresh.left)

    @Test fun `each request takes one`() = assertEquals(Quota.DAILY - 2, fresh.spend().spend().left)

    @Test fun `free requests go before earned ones`() {
        val q = fresh.reward().spend()
        assertEquals(Quota.PER_AD, q.bonus)
        assertEquals(Quota.DAILY - 1, q.freeLeft)
    }

    @Test fun `earned requests are spent when the free ones are gone`() {
        var q = fresh.reward()
        repeat(Quota.DAILY + 3) { q = q.spend() }
        assertEquals(Quota.PER_AD - 3, q.left)
    }

    @Test fun `the count never goes below zero`() {
        var q = fresh
        repeat(Quota.DAILY + 5) { q = q.spend() }
        assertEquals(0, q.left)
    }

    @Test fun `the next morning the free ones are back and the earned ones are kept`() {
        var q = fresh.reward()
        repeat(Quota.DAILY + 4) { q = q.spend() }
        assertEquals(Quota.DAILY + Quota.PER_AD - 4, q.on(8).left)
    }

    @Test fun `the same day changes nothing`() = assertEquals(fresh.spend(), fresh.spend().on(7))

    @Test fun `ads cannot pile up without end`() {
        var q = fresh
        repeat(50) { q = q.reward() }
        assertEquals(Quota.MAX_BONUS, q.bonus)
    }

    @Test fun `the day changes at local midnight`() {
        val moscow = TimeZone.getTimeZone("GMT+3")
        val midnightUtc = 20_000L * 86_400_000L
        assertEquals(20_000L, dayNumber(midnightUtc - 3 * 3_600_000L, moscow))
        assertEquals(19_999L, dayNumber(midnightUtc - 3 * 3_600_000L - 1, moscow))
    }
}
