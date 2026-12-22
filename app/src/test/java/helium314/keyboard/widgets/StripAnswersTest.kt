// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import java.time.LocalDate
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StripAnswersTest {
    @Test fun `a sum before an equals sign gets its answer`() {
        assertEquals("4", StripAnswers.arithmetic("2+2="))
        assertEquals("25", StripAnswers.arithmetic("Итого 12,5*2="))
        assertEquals("9", StripAnswers.arithmetic("(1+2)*3 ="))
        assertEquals("2,5", StripAnswers.arithmetic("10/4="))
        assertEquals("2.5", StripAnswers.arithmetic("10.0/4="))
        assertEquals("-3", StripAnswers.arithmetic("2-5="))
        assertEquals("12", StripAnswers.arithmetic("3×4="))
        assertEquals("0,33", StripAnswers.arithmetic("1:3="))
    }

    @Test fun `what is no sum gets no answer`() {
        assertNull(StripAnswers.arithmetic("2/0="))
        assertNull(StripAnswers.arithmetic("abc="))
        assertNull(StripAnswers.arithmetic("2+="))
        assertNull(StripAnswers.arithmetic("="))
        assertNull(StripAnswers.arithmetic("5="))
        assertNull(StripAnswers.arithmetic("2+2"))
        assertNull(StripAnswers.arithmetic("1e999*1e999="))
        assertNull(StripAnswers.arithmetic("9".repeat(41) + "+1="))
        assertNull(StripAnswers.arithmetic("10:30="))
    }

    @Test fun `the word for date gets today's date`() {
        val day = LocalDate.of(2026, 12, 20)
        assertEquals("20.12.2026", StripAnswers.date("дата", day, Locale("ru")))
        assertEquals("20.12.2026", StripAnswers.date("Datum", day, Locale.GERMAN))
        assertEquals("2026-12-20", StripAnswers.date("date", day, Locale.US))
        assertNull(StripAnswers.date("дача", day, Locale("ru")))
    }
}
