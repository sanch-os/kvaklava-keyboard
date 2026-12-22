// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the subscription's screen shows in each state. */
class KvaViewTest {
    private val day = 86_400L
    private val works = KvaState("kvd_x", KvaLicence("active", "monthly", 30 * day), Kva(199, 200, 20 * day))
    private val ended = works.copy(licence = KvaLicence("ended", "monthly", 10 * day))
    private val site = "https://kvaklava.example"
    private fun view(state: KvaState, now: Long = 19 * day + 3600, available: Boolean = true, play: Boolean = false, site: String = this.site) =
        kvaView(state, now, available, play, site)

    @Test fun `no subscription - the form, and where to get one`() {
        val view = view(KvaState())
        assertEquals(KvaHeadline.NONE, view.headline)
        assertTrue(view.canEnterCode)
        assertTrue(view.showBuy)
        assertFalse(view.showSoldOnSite)
        assertFalse(view.deviceActions)
        assertNull(view.until)
        assertNull(view.left)
    }

    @Test fun `without a site to open the screen only says where the subscription is sold`() {
        val view = view(KvaState(), site = "")
        assertFalse(view.showBuy)
        assertTrue(view.showSoldOnSite)
        assertTrue(view.canEnterCode)
    }

    @Test fun `the Play build never shows the buy button`() {
        for (state in listOf(KvaState(), works, ended, works.copy(kva = Kva(0, 200, 20 * day)))) {
            val view = view(state, play = true)
            assertFalse(view.showBuy)
            assertEquals(!state.works, view.showSoldOnSite)
        }
    }

    @Test fun `a working subscription - the term, the count, the hours`() {
        val view = view(works)
        assertEquals(KvaHeadline.WORKS, view.headline)
        assertEquals(30 * day, view.until)
        assertEquals(199, view.left)
        assertEquals(200, view.limit)
        assertEquals(23, view.hoursToReset)
        assertTrue(view.deviceActions)
        assertFalse(view.canEnterCode)
        assertFalse(view.showBuy)
        assertFalse(view.showSoldOnSite)
    }

    @Test fun `a new day shows the full count`() {
        val view = view(works.copy(kva = Kva(0, 200, 20 * day)), now = 20 * day + 60)
        assertEquals(200, view.left)
        assertEquals(24, view.hoursToReset)
    }

    @Test fun `a subscription the server has said nothing about yet shows no count`() {
        val view = view(works.copy(kva = null))
        assertEquals(KvaHeadline.WORKS, view.headline)
        assertNull(view.left)
        assertNull(view.hoursToReset)
    }

    @Test fun `an ended subscription - when it ended, the form again, and the way out`() {
        val view = view(ended)
        assertEquals(KvaHeadline.ENDED, view.headline)
        assertEquals(10 * day, view.until)
        assertTrue(view.canEnterCode)
        assertTrue(view.deviceActions)
        assertTrue(view.showBuy)
        assertNull(view.left)
    }

    @Test fun `a build without a gateway only says later`() {
        for (state in listOf(KvaState(), works, ended))
            assertEquals(KvaView(KvaHeadline.SOON, null, null, null, null, false, false, false, false), view(state, available = false))
    }

    /** WCAG contrast of two opaque colours, 1..21. */
    private fun contrast(a: Int, b: Int): Double {
        fun channel(v: Int): Double { val c = v / 255.0; return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4) }
        fun light(c: Int) = 0.2126 * channel(c shr 16 and 0xFF) + 0.7152 * channel(c shr 8 and 0xFF) + 0.0722 * channel(c and 0xFF)
        val (hi, lo) = listOf(light(a), light(b)).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test fun `a count that warns is a filled plate one can read`() {
        assertNull(kvaWarn(left = 21, low = 20))
        val few = kvaWarn(left = 20, low = 20)!!
        val none = kvaWarn(left = 0, low = 20)!!
        assertTrue(few != none)
        // small bold figures by the frog: nothing weaker than what body text needs
        for (warn in listOf(few, none)) assertTrue("${contrast(warn.fill, warn.ink)}", contrast(warn.fill, warn.ink) >= 4.5)
        assertEquals(none, kvaWarn(left = 0, low = 0))
    }

    @Test fun `the paid-until day is written in the language of the screen, not of the process`() {
        val noon = 1_800_273_600L // 18 January 2027, 12:00 UTC: the same day in every time zone a phone is likely to be in
        assertTrue(kvaDay(noon, java.util.Locale("ru")), kvaDay(noon, java.util.Locale("ru")).contains("января"))
        assertTrue(kvaDay(noon, java.util.Locale.ENGLISH), kvaDay(noon, java.util.Locale.ENGLISH).contains("January"))
    }

    @Test fun `under the subscription one pill says both who answers and how many are left`() {
        assertEquals("Подписка · 199", subscriptionPill("Подписка", 199))
        assertEquals("Подписка · 0", subscriptionPill("Подписка", 0))
        // the count is not known yet (the first press of the day has not come back): the name alone
        assertEquals("Подписка", subscriptionPill("Подписка", null))
    }
}
