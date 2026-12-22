// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import helium314.keyboard.ai.AiController.Exchange
import org.junit.Assert.assertEquals
import org.junit.Test

/** A complaint about an answer: what leaves the phone with it. */
class KvaReportTest {
    @Test fun `without the tick no text leaves the phone`() {
        assertEquals(null to null, reportTexts(false, Exchange("секрет", "ответ")))
    }

    @Test fun `with the tick both texts go, cut to what the server takes`() {
        val (request, answer) = reportTexts(true, Exchange("я".repeat(30_000), "ответ"))
        assertEquals(20_000, request!!.length)
        assertEquals("ответ", answer)
    }

    @Test fun `nothing to attach is nothing attached`() {
        assertEquals(null to null, reportTexts(true, null))
    }

    @Test fun `the kinds of complaint are the ones the server knows`() {
        assertEquals(listOf("inaccurate", "offensive", "harmful", "other"), REPORT_KINDS.map { it.first })
    }
}
