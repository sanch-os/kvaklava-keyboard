// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import helium314.keyboard.widgets.WidgetCalendar.Event
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals

class WidgetCalendarTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val day = LocalDate.of(2026, 12, 24)
    private val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
    private val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    private fun at(h: Int, m: Int = 0) = start + h * 3_600_000L + m * 60_000L

    @Test fun `meetings that overlap or touch become one busy time, in order`() = assertEquals(
        listOf(at(9) to at(11), at(15) to at(17, 30)),
        WidgetCalendar.merge(listOf(Event(at(15), at(16), false), Event(at(9), at(10), false), Event(at(10), at(11), false),
            Event(at(15, 30), at(17, 30), false)), start, end))

    @Test fun `a meeting from yesterday or into tomorrow is cut to the day`() = assertEquals(
        listOf(start to at(1), at(23) to end),
        WidgetCalendar.merge(listOf(Event(start - 3_600_000, at(1), false), Event(at(23), end + 7_200_000, false)), start, end))

    @Test fun `an all-day event fills the day, and nothing outside the day counts`() {
        assertEquals(listOf(start to end), WidgetCalendar.merge(listOf(Event(0, 1, true), Event(at(9), at(10), false)), start, end))
        assertEquals(emptyList(), WidgetCalendar.merge(listOf(Event(end, end + 1, false), Event(at(5), at(5), false)), start, end))
    }

    @Test fun `busy times read as hours and minutes, the day's end as 24 00`() = assertEquals(
        """[{"start":"09:00","end":"11:15"},{"start":"23:00","end":"24:00"}]""",
        WidgetCalendar.json(listOf(at(9) to at(11, 15), at(23) to end), start, end, zone))
}
