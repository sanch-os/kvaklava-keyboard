// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WidgetPickTest {
    @AfterTest fun clear() = WidgetPick.clear()

    @Test fun `what was picked goes only into the app it was picked for, and only for two minutes`() {
        assertTrue(WidgetPick.mayDeliver("org.telegram", "org.telegram", 1_000))
        assertFalse(WidgetPick.mayDeliver("org.telegram", "com.whatsapp", 1_000))
        assertFalse(WidgetPick.mayDeliver(null, null, 1_000))
        assertFalse(WidgetPick.mayDeliver("org.telegram", "org.telegram", WidgetRules.PICK_WAIT_MS + 1))
        assertFalse(WidgetPick.mayDeliver("org.telegram", "org.telegram", -1))
    }

    @Test fun `a picked number waits through another app and goes in once`() {
        WidgetPick.put(WidgetPick.Found.Text("+49 170 1234567"), app = "org.telegram", at = 0)
        assertNull(WidgetPick.takeFor("com.whatsapp", now = 5_000))
        assertTrue(WidgetPick.isWaiting)
        assertEquals(WidgetPick.Found.Text("+49 170 1234567"), WidgetPick.takeFor("org.telegram", now = 9_000))
        assertNull(WidgetPick.takeFor("org.telegram", now = 9_500))
    }

    @Test fun `what waited too long is forgotten`() {
        WidgetPick.put(WidgetPick.Found.Text("a@b.de"), app = "org.telegram", at = 0)
        assertNull(WidgetPick.takeFor("org.telegram", now = WidgetRules.PICK_WAIT_MS + 1))
        assertFalse(WidgetPick.isWaiting)
    }

    @Test fun `a widget names the kind of contact it wants`() {
        assertEquals(listOf(WidgetPick.Kind.PHONE, WidgetPick.Kind.EMAIL, WidgetPick.Kind.PHONE, null, null),
            listOf("phone", " EMAIL ", "Phone", "address", "").map { WidgetPick.contactKind(it) })
    }

    @Test fun `a picked number stands apart from the word before it`() {
        assertEquals(" +49 170", WidgetPick.spaced("Звони", "+49 170"))
        assertEquals("+49 170", WidgetPick.spaced("Звони ", "+49 170"))
        assertEquals("+49 170", WidgetPick.spaced("", "+49 170"))
        assertEquals("+49 170", WidgetPick.spaced(null, "+49 170"))
        assertEquals("a@b.de", WidgetPick.spaced("(", "a@b.de"))
        assertEquals(" a@b.de", WidgetPick.spaced("почта:", "a@b.de"))
    }
}
