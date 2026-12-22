// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import kotlin.test.Test
import kotlin.test.assertEquals

class WidgetPermissionTest {
    @Test fun `words in any case and order`() =
        assertEquals(setOf(WidgetPermission.INTERNET, WidgetPermission.TEXT), WidgetPermission.parse("Text,  INTERNET", null))

    @Test fun `unknown words are dropped`() = assertEquals(setOf(WidgetPermission.AI), WidgetPermission.parse("ai camera root", null))

    @Test fun `the old internet tag still counts`() = assertEquals(setOf(WidgetPermission.INTERNET), WidgetPermission.parse(null, "Да"))

    @Test fun `nothing asked is nothing`() = assertEquals(emptySet(), WidgetPermission.parse(null, "no"))

    @Test fun `text with internet warns`() =
        assertEquals(1, WidgetPermission.warnings(setOf(WidgetPermission.TEXT, WidgetPermission.INTERNET)).size)

    @Test fun `text without internet does not warn`() = assertEquals(emptyList(), WidgetPermission.warnings(setOf(WidgetPermission.TEXT)))

    // the card for a later question shows only the new permission; the old answer still makes the pair
    @Test fun `text chosen now warns when the internet was allowed earlier`() =
        assertEquals(1, WidgetPermission.warnings(setOf(WidgetPermission.TEXT), granted = setOf(WidgetPermission.INTERNET)).size)

    @Test fun `internet chosen now warns when text was allowed earlier`() =
        assertEquals(1, WidgetPermission.warnings(setOf(WidgetPermission.INTERNET), granted = setOf(WidgetPermission.TEXT)).size)

    @Test fun `ai and microphone can be asked now`() =
        assertEquals(listOf(true, true), listOf(WidgetPermission.AI.available, WidgetPermission.MICROPHONE.available))

    @Test fun `microphone with internet warns`() =
        assertEquals(1, WidgetPermission.warnings(setOf(WidgetPermission.MICROPHONE, WidgetPermission.INTERNET)).size)

    @Test fun `ai alone does not warn`() = assertEquals(emptyList(), WidgetPermission.warnings(setOf(WidgetPermission.AI)))

    @Test fun `the model carries a note about cost, reading and sending a note that they follow a tap`() =
        assertEquals(listOf(WidgetPermission.TEXT, WidgetPermission.CLIPBOARD, WidgetPermission.AI, WidgetPermission.SEND, WidgetPermission.CALENDAR),
            WidgetPermission.entries.filter { it.note != null })

    @Test fun `text, clipboard and send can be asked now`() =
        assertEquals(listOf(true, true, true), listOf(WidgetPermission.TEXT, WidgetPermission.CLIPBOARD, WidgetPermission.SEND).map { it.available })

    @Test fun `send is a word of its own`() = assertEquals(setOf(WidgetPermission.SEND, WidgetPermission.TEXT), WidgetPermission.parse("text, send", null))

    @Test fun `internet alone does not warn`() = assertEquals(emptyList(), WidgetPermission.warnings(setOf(WidgetPermission.INTERNET)))
}
